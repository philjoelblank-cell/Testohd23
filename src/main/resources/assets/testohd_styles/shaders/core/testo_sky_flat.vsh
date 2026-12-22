#version 330

// one flat picture, all of it: the first side of the box fills the whole picture (UV0 says which corner this is)
in vec3 Position;
in vec2 UV0;

void main() {
    vec2 corner = step(0.5, fract(UV0 * vec2(3.0, 2.0)));
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
}
