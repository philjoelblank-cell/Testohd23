#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// Testo live sky: the four steps of the cloud grain cancel each other out exactly. ColorModulator.y = 1 / size
uniform sampler2D Sampler0;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 px = vec2(ColorModulator.y), uv = gl_FragCoord.xy * px;
    vec4 sum = vec4(0.0);
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++)
        sum += texture(Sampler0, uv + vec2(x, y) * px) * (x == 0 ? 0.5 : 0.25) * (y == 0 ? 0.5 : 0.25);
    float g = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    fragColor = sum + g / 255.0;
}
