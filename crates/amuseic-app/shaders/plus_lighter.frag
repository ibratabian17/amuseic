#version 440


layout(location = 0) in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;

layout(std140, binding = 0) uniform buf {
    mat4 qt_Matrix;
    float qt_Opacity;
    float uEdgeFade;
    vec4 uRect;
    vec4 uFadeStops;
};

layout(binding = 1) uniform sampler2D source;
layout(binding = 2) uniform sampler2D bgSource;

void main() {
    vec4 fg = texture(source, qt_TexCoord0);
    if (uEdgeFade > 0.5) {
        float fadeTop;
        float fadeBot;
        if (uFadeStops.w > 0.5) {
            fadeTop = (uFadeStops.x > 0.0001) ? smoothstep(0.0, uFadeStops.x, qt_TexCoord0.y) : 1.0;
            fadeBot = (uFadeStops.z > uFadeStops.y + 0.0001)
                ? (1.0 - smoothstep(uFadeStops.y, uFadeStops.z, qt_TexCoord0.y))
                : step(qt_TexCoord0.y, uFadeStops.z);
        } else {
            fadeTop = clamp(qt_TexCoord0.y / 0.26, 0.0, 1.0);
            fadeBot = clamp((1.0 - qt_TexCoord0.y) / 0.30, 0.0, 1.0);
        }
        fg *= (fadeTop * fadeBot);
    }
    if (fg.a <= 0.0005) {
        fragColor = vec4(0.0);
        return;
    }
    vec2 bgUv = clamp(uRect.xy + qt_TexCoord0 * uRect.zw, vec2(0.0), vec2(1.0));
    vec4 bg = texture(bgSource, bgUv);
    vec3 added = min(bg.rgb + fg.rgb, vec3(1.0));
    vec3 delta = added - bg.rgb;
    vec3 outRgb = delta + bg.rgb * fg.a;
    fragColor = vec4(outRgb, fg.a) * qt_Opacity;
}
