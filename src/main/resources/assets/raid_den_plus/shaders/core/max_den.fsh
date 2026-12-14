#version 150

// The Max den (compat.MaxDenRenderer), after Sword's Max Raid battlefield a_btl37_wr03. All of it in whole pixels a block wide and flat
// colour steps. Vertex colour: green the part being drawn, red its shade or thickness, blue the storm's strength.
//   1 the ground past the blocks, 2 the sky, 5 the storm's blocks (solid); the rocks are real blocks in the structure
//   3 mist over the ground, 7 the light on the floor (blended)
// Everything fades by distance into fog(), smooth as Minecraft's own and several colours round the den: nothing shows where it ends.

uniform float GameTime;

uniform sampler2D Sampler0;

in vec3 rel;
in vec3 den;
in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

// hash12 from Dave Hoskins' "Hash without Sine" (MIT licence, https://www.shadertoy.com/view/4djSRW)
float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float steps(float v, float n) {
    return floor(v * n + 0.5) / n;
}

// the fog's colour along dir: violet, rose, indigo and coral, drifting slowly round the den into each other (MaxDenRenderer.fogColour
// is the same for the blocks' fog); darker overhead
vec3 fog(vec3 dir, float storm) {
    float t = GameTime * 6.2831853, a = atan(dir.x, dir.z), e = max(dir.y, 0.0);
    float one = 0.5 + 0.5 * sin(a + t * 9.0 + 0.6 + e * 3.0), two = 0.5 + 0.5 * sin(2.0 * a - t * 14.0 + 2.1 - e * 5.0), three = 0.5 + 0.5 * sin(3.0 * a + t * 6.0 + e * 4.0);
    vec3 c = mix(mix(vec3(0.45, 0.30, 0.60), vec3(0.80, 0.40, 0.64), one), mix(vec3(0.28, 0.24, 0.56), vec3(0.80, 0.34, 0.40), three), two * 0.75);
    return mix(c, vec3(0.66, 0.16, 0.30), storm * 0.4);
}

// SvDenRenderer.MAX_FOG_START and _END (the blocks' own fog)
float hidden(float dist) {
    return clamp((dist - 22.0) / 90.0, 0.0, 1.0);
}

// soft rolling cloud, smooth everywhere (waves bent by waves, no grid to show): 0 to 1
float billows(vec3 p) {
    const mat3 turn = mat3(0.0, 0.8, 0.6, -0.8, 0.36, -0.48, -0.6, -0.48, 0.64);
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) {
        p += 0.75 * sin(p.yzx * 1.1 + vec3(0.0, 1.7, 3.1));
        v += a * sin(p.x + 0.6 * sin(p.y * 1.3)) * sin(p.z * 0.9 + 0.6 * sin(p.x * 0.8));
        p = turn * p * 1.87 + 2.3;
        a *= 0.55;
    }
    return clamp(0.5 + 0.75 * v, 0.0, 1.0);
}

void main() {
    float time = GameTime * 1200.0, dist = length(rel), storm = vertexColor.b, r = length(den.xz);
    int part = int(vertexColor.g * 255.0 + 0.5);
    vec3 dir = rel / max(dist, 0.001), HORIZON = fog(dir, storm);
    if (part == 1) {
        float t = texture(Sampler0, texCoord0).g;
        vec3 c = mix(vec3(0.36, 0.13, 0.37), vec3(0.24, 0.07, 0.27), clamp((r - 44.0) / 40.0, 0.0, 1.0)) * (0.8 + 0.5 * t);
        fragColor = vec4(mix(c, HORIZON, hidden(dist)), 1.0);
        return;
    }
    if (part == 2) {
        // the fog's colours from level up, fading to the dark overhead, with soft billows of it rolling by
        float e = max(dir.y, 0.0);
        vec3 from = dir * vec3(2.6, 5.0, 2.6);
        float near = billows(from + vec3(time * 0.030, -time * 0.012, time * 0.018)), far = billows(from * 1.7 + vec3(-time * 0.018, time * 0.010, 40.0));
        float roll = smoothstep(0.2, 0.85, near), lit = smoothstep(0.45, 0.95, far), up = smoothstep(0.02, 0.22, e);
        vec3 c = HORIZON * mix(1.0, 0.55 + 0.75 * roll, up);
        c = mix(c, fog(normalize(dir.zyx * vec3(-1.0, 1.0, 1.0)), storm) * 1.25, lit * 0.55 * up);   // the colours from a quarter turn away, through the gaps
        float dark = smoothstep(0.10, 0.95, e + (0.5 - near) * 0.35 * up);
        c = mix(c, vec3(0.035, 0.008, 0.055), dark * 0.92);
        fragColor = vec4(c, 1.0);
        return;
    }
    if (part == 3) {
        // mist over the ground, soft, drifting; none on the boss's spot or at the eye
        float lift = vertexColor.r * 11.0;
        float n = billows(vec3(den.xz / 7.0 + vec2(time * 0.10 + lift * 7.0, time * 0.06 - lift * 3.0), time * 0.05));
        float a = smoothstep(0.40, 0.80, n) * vertexColor.r * 0.8 * smoothstep(11.0, 22.0, r) * smoothstep(3.0, 9.0, dist) * (1.0 - smoothstep(70.0, 112.0, dist));
        vec3 c = HORIZON * 1.15 + vec3(0.06, 0.05, 0.07);
        fragColor = vec4(mix(c, HORIZON, hidden(dist)), a);
        return;
    }
    if (part == 6) {
        // the storm's layers: Sword's cloud (eg_cmn_G_Storm's mask over its colour) twice, drifting apart, dark violet in the thin of it
        // and glowing magenta where it's thick; see-through at the middle and rim; redder as the storm grows
        float layer = vertexColor.a * 255.0 / 64.0;
        vec4 one = texture(Sampler0, texCoord0 + vec2(time * 0.0025, time * 0.0011));
        vec4 two = texture(Sampler0, texCoord0 * 1.43 + vec2(-time * 0.0018, time * 0.0023) + layer * 0.31);
        float m = clamp(one.a * 0.75 + two.a * 0.55, 0.0, 1.0);
        vec3 glow = mix(one.rgb, two.rgb, 0.5);
        vec3 c = mix(vec3(0.10, 0.02, 0.14), glow * 0.85, smoothstep(0.25, 0.9, m)) * (0.55 + 0.6 * vertexColor.r);
        c = mix(c, vec3(c.r * 1.3 + 0.06, c.g * 0.45, c.b * 0.55), 0.6 * storm);
        float a = smoothstep(0.08, 0.6, m) * smoothstep(3.0, 14.0, r) * (1.0 - smoothstep(0.7, 1.0, r / 110.0)) * 0.9;
        fragColor = vec4(mix(c, HORIZON, hidden(dist) * 0.8), a);
        return;
    }
    if (part == 5) {
        const vec3 tones[12] = vec3[](vec3(0.045, 0.012, 0.06), vec3(0.12, 0.025, 0.15), vec3(0.23, 0.04, 0.26), vec3(0.37, 0.07, 0.37), vec3(0.53, 0.13, 0.49), vec3(0.74, 0.31, 0.65),
            vec3(0.25, 0.012, 0.07), vec3(0.45, 0.03, 0.11), vec3(0.80, 0.04, 0.10), vec3(0.98, 0.22, 0.26), vec3(1.0), vec3(1.0, 0.82, 0.96));
        int n = clamp(int(texCoord0.x * 12.0), 0, 11);
        vec3 c = tones[n];
        if (n < 8) {
            c = mix(c, vec3(c.r * 1.35 + 0.05, c.g * 0.5, c.b * 0.6), 0.55 * storm);
            c *= mix(1.0, 0.42, steps(smoothstep(0.45, 1.0, texCoord0.y), 5.0));   // the rims fall into the dark
        }
        fragColor = vec4(c * (n == 11 ? 1.0 : vertexColor.r), 1.0);
        return;
    }
    // the floor: paler near the boss, deep violet further out, and the Dynamax glow under it
    vec2 p = floor(den.xz * 8.0) / 8.0;
    float q = length(p);
    float far = smoothstep(10.0, 46.0, q), near = steps(1.0 - smoothstep(3.0, 9.0, q), 4.0);
    vec3 c = mix(mix(vec3(0.47, 0.35, 0.56), vec3(0.24, 0.09, 0.29), far), vec3(0.95, 0.16, 0.42), near * 0.6);
    fragColor = vec4(mix(c, HORIZON, hidden(dist)), mix(mix(0.55, 0.68, far), 0.5, near));
}
