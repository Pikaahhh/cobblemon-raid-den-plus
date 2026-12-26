#version 150

// Copies the scene's depth.

uniform sampler2D Sampler0;
uniform float Scale;

in vec2 place;

out vec4 fragColor;

void main() {
    gl_FragDepth = texture(Sampler0, place * Scale).r;
    fragColor = vec4(0.0);
}
