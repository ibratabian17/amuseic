#version 440

layout(location = 0) in vec2 vUv;
layout(location = 1) in vec4 vTint;
layout(location = 0) out vec4 fragColor;

layout(std140, binding = 0) uniform buf {
    mat4 uMatrix;
    float uOpacity;
};

layout(binding = 1) uniform sampler2D uIcon;

// Matches MultiEffect's colorization: the tint's alpha mixes it with the icon's own colour.
void main() {
    vec4 color = texture(uIcon, vUv);
    float gray = dot(color.rgb, vec3(0.299, 0.587, 0.114));
    color.rgb = gray * vTint.rgb * vTint.a + color.rgb * (1.0 - vTint.a);
    fragColor = color * uOpacity;
}
