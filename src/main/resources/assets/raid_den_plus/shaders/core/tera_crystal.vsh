#version 150

// The Tera crystal (mega.TeraCrystal): the place from the camera and the normal, both in the world's axes, so a facet flashes as
// the camera or the Pokemon moves.

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

// DefaultVertexFormat.NEW_ENTITY's attributes, bound by these names
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

out vec2 vUv;
out vec3 vNormal;
out vec3 vPos;
out float vLight;   // how bright the halo is here (its vertex colour)

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vUv = UV0;
    vNormal = Normal;
    vLight = Color.r;
    vPos = transpose(mat3(ModelViewMat)) * viewPos.xyz;
    gl_Position = ProjMat * viewPos;
}
