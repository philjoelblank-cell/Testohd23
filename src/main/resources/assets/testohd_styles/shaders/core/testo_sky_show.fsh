#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// puts the sky picture (drawn a bit smaller) behind the world. ColorModulator = (1 / width, 1 / height, alpha, 1 = smooth the grain of the clouds)
uniform sampler2D Sampler0;

layout(location = 0) in vec3 skyDir;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy * ColorModulator.xy;
    vec3 c = texture(Sampler0, uv).rgb;
    if (ColorModulator.w > 0.5) { // the fine grain of the clouds is smoothed, edges stay sharp
        vec2 px = 1.0 / vec2(textureSize(Sampler0, 0));
        vec3 sum = c * 1.5;
        float n = 1.5;
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
            if (x == 0 && y == 0) continue;
            vec3 o = texture(Sampler0, uv + vec2(x, y) * px).rgb;
            vec3 e = o - c;
            float k = exp(-dot(e, e) * 45.0);
            sum += o * k;
            n += k;
        }
        c = sum / n;
    }
    fragColor = vec4(c, ColorModulator.z);
}
