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

float smootherstep(float edge0, float edge1, float x) {
    float t = clamp((x - edge0) / max(0.0001, edge1 - edge0), 0.0, 1.0);
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

void main() {
    vec4 fg = texture(source, qt_TexCoord0);
    if (uEdgeFade > 0.5) {
        float fadeTop;
        float fadeBot;
        if (uFadeStops.w > 0.5) {
            // Match Apple Music Android PlayerLyricsViewFragment.W1() + k.onAnimationUpdate().
            float topFade = uFadeStops.x;
            float f12 = clamp(uFadeStops.y, 0.0, 0.70);
            float band = max(0.01, uFadeStops.z);
            float f13 = min(1.0 - topFade, f12 + band);
            float controlsVis = clamp(uFadeStops.w - 1.0, 0.0, 1.0);

            fadeTop = (topFade > 0.0001) ? smoothstep(0.0, topFade, qt_TexCoord0.y) : 1.0;

            float startY = 1.0 - f13;
            float u = clamp((qt_TexCoord0.y - startY) / max(0.0001, f13), 0.0, 1.0);

            float p1 = mix(0.30, min(0.99, 0.24 / max(0.001, f13)), controlsVis);
            float p2 = mix(0.60, min(1.00, band / max(0.001, f13)), controlsVis);
            float a1 = mix(0.60, 0.05, controlsVis);
            float a2 = mix(0.30, 0.00, controlsVis);

            if (u <= p1) {
                fadeBot = mix(1.0, a1, u / max(0.0001, p1));
            } else if (u <= p2) {
                fadeBot = mix(a1, a2, (u - p1) / max(0.0001, p2 - p1));
            } else {
                fadeBot = mix(a2, 0.0, (u - p2) / max(0.0001, 1.0 - p2));
            }
        } else {
            fadeTop = smootherstep(0.0, 0.24, qt_TexCoord0.y);
            fadeBot = pow(max(0.0, 1.0 - smootherstep(0.70, 1.0, qt_TexCoord0.y)), 1.15);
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
