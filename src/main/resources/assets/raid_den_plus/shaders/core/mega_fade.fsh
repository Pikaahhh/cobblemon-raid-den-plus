#version 150

// Fades a Pokémon that is in the way of the camera in a Mega fight.

#moj_import <fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

uniform vec4 Fade;
uniform float Dot;
uniform int Glows;

in float vertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
in vec3 viewPos;

out vec4 fragColor;

const int ORDER[16] = int[16](0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5);

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.1) {
        discard;
    }
    float off = length(viewPos);
    float holes = Fade.x * clamp(Fade.y + 0.75 - off, 0.0, 1.0);
    holes = max(holes, 16.0 * clamp((Fade.z - off) / max(0.01, Fade.z - Fade.w), 0.0, 1.0));
    ivec2 at = ivec2(gl_FragCoord.xy / Dot) & 3;
    if (float(ORDER[at.y * 4 + at.x]) + 0.5 < holes) {
        discard;
    }
    color *= vertexColor * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    if (Glows == 0) {
        color *= lightMapColor;
    }
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
