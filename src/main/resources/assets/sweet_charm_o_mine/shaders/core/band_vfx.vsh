#version 150
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec4 vertexColor;
out vec2 effectUv;
out float vertexDistance;
flat out int material;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexColor = Color;
    vertexDistance = fog_distance(ModelViewMat, Position, FogShape);
    material = int(floor(UV0.x * 0.5 + 0.01));
    effectUv = vec2(UV0.x - float(material * 2), UV0.y);
}
