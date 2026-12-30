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

vec3 unpack(float v) {
    return vec3(floor(v / 65536.0), mod(floor(v / 256.0), 256.0), mod(v, 256.0)) / 255.0;
}

/* the weather of the game in the sky's own colours: w.x rain (calmer, darker), w.y snow (bright haze), w.z lightning */
vec3 weather(vec3 c, vec3 d, vec3 w, vec3 deep, vec3 main, vec3 light) {
    if (w.x + w.y + w.z < 0.001) return c;
    float pk = max(c.r, max(c.g, c.b)); // behind rain clouds the sun and the moons lose their bright disc
    c *= mix(1.0, 1.0 / (1.0 + max(0.0, pk - 0.4) * 2.0), clamp(max(w.x, w.y * 0.6), 0.0, 1.0));
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 wet = mix(vec3(l), c, 0.5);
    wet = mix(wet, mix(deep, main, 0.25) * (0.35 + 0.9 * l), 0.4) * 0.6;
    c = mix(c, wet, clamp(w.x, 0.0, 1.0));
    vec3 li = mix(light, vec3(1.0), 0.55);
    float l2 = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 haze = mix(vec3(l2), c, 0.55) * 0.72 + li * (0.08 + 0.3 * smoothstep(0.05, 0.6, l2));
    c = mix(c, haze, clamp(w.y, 0.0, 1.0));
    c += mix(light, vec3(1.0), 0.5) * clamp(w.z, 0.0, 1.0) * (0.28 + 0.3 * clamp(d.y, 0.0, 1.0));
    return c;
}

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
    // ModelOffset = rain, snow, lightning; TextureMat[0] = the sky's colours
    c = weather(c, normalize(skyDir), ModelOffset, unpack(TextureMat[0].x), unpack(TextureMat[0].y), unpack(TextureMat[0].z));
    fragColor = vec4(c, ColorModulator.z);
}
