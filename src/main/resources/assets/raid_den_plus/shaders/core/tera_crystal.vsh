#version 150

// The faceted crystal look of a Terastallized Pokémon.

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

out vec2 vUv;
out vec3 vNormal;
out vec3 vPos;
out float vLight;
out vec3 vSide;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    vUv = UV0;
    vNormal = Normal;
    vLight = Color.r;
    vSide = vec3(Color.rg * 255.0 / 16.0, floor(Color.b * 255.0 / 32.0 + 0.5));
    vPos = transpose(mat3(ModelViewMat)) * viewPos.xyz;
    gl_Position = ProjMat * viewPos;
}
