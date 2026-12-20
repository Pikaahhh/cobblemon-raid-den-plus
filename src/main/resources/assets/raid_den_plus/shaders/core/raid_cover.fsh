#version 150

// Writes a raid effect's depth where it makes up at least half of the picture, so water, particles and weather drawn later don't cover
// it (compat.RaidRender). Uses raid_tex_color's vertex shader.

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform int Light;   // 0 translucent, 1 additive by alpha, 2 fully additive

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    float light = max(color.r, max(color.g, color.b));
    float counts = Light == 0 ? color.a : Light == 1 ? light * color.a : color.a == 0.0 ? 0.0 : light;
    if (counts < 0.495) {
        discard;
    }
    fragColor = vec4(1.0);
}
