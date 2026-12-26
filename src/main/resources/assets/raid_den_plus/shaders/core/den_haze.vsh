#version 150

// The haze low over a Max den's floor.

in vec3 Position;

out vec2 place;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    place = Position.xy * 0.5 + 0.5;
}
