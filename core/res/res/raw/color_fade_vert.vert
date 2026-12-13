uniform mat4 proj_matrix;
attribute vec2 position;
attribute vec2 uv;
varying vec2 vUv;

void main()
{
    vUv = uv;
    gl_Position = proj_matrix * vec4(position.x, position.y, 0.0, 1.0);
}
