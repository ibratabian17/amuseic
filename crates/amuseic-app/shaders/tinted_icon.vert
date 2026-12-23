#version 440

layout(location = 0) in vec4 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aTint;

layout(location = 0) out vec2 vUv;
layout(location = 1) out vec4 vTint;

layout(std140, binding = 0) uniform buf {
    mat4 uMatrix;
    float uOpacity;
};

out gl_PerVertex { vec4 gl_Position; };

void main() {
    vUv = aUv;
    vTint = aTint;
    gl_Position = uMatrix * aPos;
}
