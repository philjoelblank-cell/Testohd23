#version 330

// one flat picture, all of it (the corners come from the number of the vertex)
in vec3 Position;

void main() {
    int i = gl_VertexID % 4;
    gl_Position = vec4(i == 0 || i == 1 ? -1.0 : 1.0, i == 0 || i == 3 ? -1.0 : 1.0, 0.0, 1.0) + vec4(Position, 0.0) * 0.0;
}
