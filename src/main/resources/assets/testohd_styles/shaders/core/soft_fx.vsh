#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

// the game's particle shader, and pieces that fade out just above the ground: for them UV2.y is 4321 and UV2.x
// carries the height of the ground under the camera (8192 = the camera's height, 32 steps per block)
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in ivec2 UV2;

uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec2 texCoord0;
layout(location = 3) out vec4 vertexColor;
layout(location = 4) out float overGround;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    texCoord0 = UV0;
    if (UV2.y == 4321) {
        overGround = Position.y - float(UV2.x - 8192) / 32.0;
        vertexColor = Color * sample_lightmap(Sampler2, ivec2(240, 240));
    } else {
        overGround = 100.0;
        vertexColor = Color * sample_lightmap(Sampler2, UV2);
    }
}
