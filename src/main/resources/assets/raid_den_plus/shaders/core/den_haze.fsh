#version 150

// The dens' fog, drawn over a shader pack's picture from the world's depth (compat.AfterPack). Without a pack Minecraft's own fog
// does this (compat.mixin.SvDenFogMixin).

uniform sampler2D Sampler0;   // the world's depth
uniform mat4 InverseMat;      // from screen space to camera-relative
uniform vec4 FogColor;
uniform float FogStart;
uniform float FogEnd;
uniform float GameTime;
uniform float Max;            // 1 in a Max den, whose fog colour varies with direction
uniform float Storm;

in vec2 place;

out vec4 fragColor;

// the same fog as max_den.fsh
vec3 fog(vec3 dir, float storm) {
    float t = GameTime * 6.2831853, a = atan(dir.x, dir.z), e = max(dir.y, 0.0);
    float one = 0.5 + 0.5 * sin(a + t * 9.0 + 0.6 + e * 3.0), two = 0.5 + 0.5 * sin(2.0 * a - t * 14.0 + 2.1 - e * 5.0), three = 0.5 + 0.5 * sin(3.0 * a + t * 6.0 + e * 4.0);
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
