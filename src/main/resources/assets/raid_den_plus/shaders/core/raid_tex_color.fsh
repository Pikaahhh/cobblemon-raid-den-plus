#version 150

// The raid effects' position_tex_color (compat.RaidRender): vanilla's, but it drops only what is wholly clear. Vanilla drops everything
// under alpha 0.1, which would cut the faint pixel steps of the den's walls, the shield and the raid effects.

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}
