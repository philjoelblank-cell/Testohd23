#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// puts the sky picture (drawn a bit smaller) behind the world. ColorModulator = (1 / width, 1 / height, alpha, -)
uniform sampler2D Sampler0;

in vec3 skyDir;
out vec4 fragColor;

void main() {
    fragColor = vec4(texture(Sampler0, gl_FragCoord.xy * ColorModulator.xy).rgb, ColorModulator.z);
}
