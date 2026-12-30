#version 150
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ArcView;
uniform mat4 ArcProjection;
uniform int FogShape;

out vec4 vertexColor;
out vec2 effectUv;
out float vertexDistance;
flat out int material;

void main() {
    vec4 view = ArcView * vec4(Position, 1.0);
    gl_Position = ArcProjection * view;
    vertexColor = Color;
    vertexDistance = fog_distance(ArcView, Position, FogShape);
    material = int(floor(UV0.x * 0.5 + 0.01));
    effectUv = vec2(UV0.x - float(material * 2), UV0.y);
}
