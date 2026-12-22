#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Testo live sky: the fine grain of the clouds is smoothed, edges stay sharp. ColorModulator.y = 1 / size, z = brightness scale of the picture
uniform sampler2D Sampler0;

out vec4 fragColor;

void main() {
    vec2 px = vec2(ColorModulator.y), uv = gl_FragCoord.xy * px;
    vec4 c = texture(Sampler0, uv);
    vec4 sum = c * 1.5;
    float n = 1.5;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
        if (x == 0 && y == 0) continue;
        vec4 o = texture(Sampler0, uv + vec2(x, y) * px);
        vec3 e = (o.rgb - c.rgb) / ColorModulator.z;
        float k = exp(-dot(e, e) * 45.0);
        sum += o * k;
        n += k;
    }
    float g = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    fragColor = sum / n + g / 255.0;
}
