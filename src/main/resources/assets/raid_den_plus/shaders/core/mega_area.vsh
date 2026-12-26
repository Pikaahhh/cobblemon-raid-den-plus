#version 150

// The Rogue Mega arenas: their sky, curtain of light, floor lights, haze and shadows.

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Place;

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec3 rel;
out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    if (Place.x > 0.5 && int(Color.g * 255.0 + 0.5) == 1) gl_Position.z = gl_Position.w * 0.99999;
    rel = Position;
    texCoord0 = UV0;
    vertexColor = Color;
}
