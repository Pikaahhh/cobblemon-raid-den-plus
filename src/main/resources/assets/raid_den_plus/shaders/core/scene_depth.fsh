#version 150

// Scales the world's depth up to the whole window, for shader packs that render at a lower resolution (compat.AfterPack).

uniform sampler2D Sampler0;   // the depth as the pack left it
uniform float Scale;          // the share of the window the pack renders at

in vec2 place;

out vec4 fragColor;

void main() {
    gl_FragDepth = texture(Sampler0, place * Scale).r;
    fragColor = vec4(0.0);
}
