#version 150

// The walls, floor and lights of a Max den.

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 DenCamera;
uniform vec3 DenOffset;

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec3 rel;
out vec3 den;
out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    vec3 pos = Position + DenOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    rel = pos;
    den = pos + DenCamera - vec3(0.5, 0.0, -14.5);
    texCoord0 = UV0;
    vertexColor = Color;
}
