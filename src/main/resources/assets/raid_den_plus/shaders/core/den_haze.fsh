#version 150

// The haze low over a Max den's floor.

uniform sampler2D Sampler0;
uniform mat4 InverseMat;
uniform vec4 FogColor;
uniform float FogStart;
uniform float FogEnd;
uniform float GameTime;
uniform float Max;
uniform float Storm;

in vec2 place;

out vec4 fragColor;

vec3 fog(vec3 dir, float storm) {
    float t = GameTime * 6.2831853;
    float a = atan(dir.x, dir.z);
    float e = max(dir.y, 0.0);
    float one = 0.5 + 0.5 * sin(a + t * 9.0 + 0.6 + e * 3.0);
    float two = 0.5 + 0.5 * sin(2.0 * a - t * 14.0 + 2.1 - e * 5.0);
    float three = 0.5 + 0.5 * sin(3.0 * a + t * 6.0 + e * 4.0);
    vec3 c = mix(mix(vec3(0.45, 0.30, 0.60), vec3(0.80, 0.40, 0.64), one), mix(vec3(0.28, 0.24, 0.56), vec3(0.80, 0.34, 0.40), three), two * 0.75);
    return mix(c, vec3(0.66, 0.16, 0.30), storm * 0.4);
}

void main() {
    float depth = texture(Sampler0, place).r;
    if (depth >= 1.0) discard;
    vec4 at = InverseMat * vec4(vec3(place, depth) * 2.0 - 1.0, 1.0);
    vec3 rel = at.xyz / at.w;
    float dist = length(rel);
    vec3 c = Max > 0.5 ? fog(rel / max(dist, 0.001), Storm) : FogColor.rgb;
    fragColor = vec4(c, smoothstep(FogStart, FogEnd, dist));
}
