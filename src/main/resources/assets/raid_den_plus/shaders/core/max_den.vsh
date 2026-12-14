#version 150

// The Max den's cave and fog (compat.MaxDenRenderer): position_tex_color with the place from the camera and in the den's own frame
// (its raid region's grid point, 2000 blocks apart, the boss in the middle).

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// the camera from its raid region's grid point (compat.RaidRender sets it)
uniform vec3 DenCamera;

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec3 rel;
out vec3 den;
out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    rel = Position;
    den = Position + DenCamera - vec3(0.5, 0.0, -14.5);
    texCoord0 = UV0;
    vertexColor = Color;
}
