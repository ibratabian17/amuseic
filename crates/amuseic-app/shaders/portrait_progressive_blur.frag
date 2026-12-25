#version 440

layout(location = 0) in vec2 qt_TexCoord0;
layout(location = 0) out vec4 fragColor;

layout(std140, binding = 0) uniform buf {
    mat4 qt_Matrix;
    float qt_Opacity;
    vec2 uTexelSize;
    float uBlurStart;
    float uBlurEnd;
    float uCurveAmount;
    float uScrimStart;
    float uScrimMaxAlpha;
};

layout(binding = 1) uniform sampler2D source;
layout(binding = 2) uniform sampler2D lightBlur;
layout(binding = 3) uniform sampler2D midBlur;
layout(binding = 4) uniform sampler2D deepBlur;

const float TWO_PI = 6.28318531;

float smootherstep(float x) {
    float c = clamp(x, 0.0, 1.0);
    return c * c * c * (c * (c * 6.0 - 15.0) + 10.0);
}

float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

vec3 sampleFineGaussian(sampler2D tex, vec2 uv, float radiusPx) {
    if (radiusPx <= 0.15) {
        return texture(tex, uv).rgb;
    }
    vec2 stepUv = uTexelSize * radiusPx;
    vec3 sum = texture(tex, uv).rgb * 4.0;
    sum += texture(tex, clamp(uv + vec2( stepUv.x, 0.0), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x, 0.0), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(0.0,  stepUv.y), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(0.0, -stepUv.y), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2( stepUv.x,  stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x,  stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2( stepUv.x, -stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x, -stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    return sum * (1.0 / 16.0);
}

vec3 sampleDeepSpread(sampler2D tex, vec2 uv, float radiusPx) {
    vec3 sum = texture(tex, uv).rgb * 2.0;
    float total = 2.0;
    if (radiusPx > 0.25) {
        const int RING = 8;
        for (int i = 0; i < RING; ++i) {
            float theta = (float(i) / float(RING)) * TWO_PI;
            vec2 off = vec2(cos(theta), sin(theta)) * radiusPx * uTexelSize;
            sum += texture(tex, clamp(uv + off, vec2(0.0), vec2(1.0))).rgb;
            total += 1.0;
        }
    }
    return sum / total;
}

void main() {
    vec2 uv = qt_TexCoord0;
    float dx = (uv.x - 0.5) * 2.0;
    float yCurved = uv.y + uCurveAmount * (dx * dx);

    float topScrim = (1.0 - smootherstep(uv.y / 0.14)) * 0.18;
    float scrimRaw = clamp((yCurved - uScrimStart) / max(0.001, 1.0 - uScrimStart), 0.0, 1.0);
    float scrimSmooth = smootherstep(scrimRaw);
    float bottomScrim = pow(scrimSmooth, 1.45) * uScrimMaxAlpha;
    float scrimAlpha = clamp(topScrim + bottomScrim, 0.0, 1.0);

    float rawT = clamp((yCurved - uBlurStart) / max(0.001, uBlurEnd - uBlurStart), 0.0, 1.0);
    if (rawT <= 0.0005) {
        fragColor = vec4(0.0, 0.0, 0.0, scrimAlpha) * qt_Opacity;
        return;
    }

    float p = pow(smootherstep(rawT), 1.25);
    float stage = p * 3.0;

    vec3 blurredRgb;
    if (stage < 1.0) {
        float w = smootherstep(stage);
        vec3 nearRgb = sampleFineGaussian(source, uv, w * 2.4);
        vec3 lightRgb = texture(lightBlur, uv).rgb;
        blurredRgb = mix(nearRgb, lightRgb, w);
    } else if (stage < 2.0) {
        float w = smootherstep(stage - 1.0);
        vec3 lightRgb = texture(lightBlur, uv).rgb;
        vec3 midRgb = texture(midBlur, uv).rgb;
        blurredRgb = mix(lightRgb, midRgb, w);
    } else {
        float w = smootherstep(stage - 2.0);
        vec3 midRgb = texture(midBlur, uv).rgb;
        vec3 deepRgb = sampleDeepSpread(deepBlur, uv, w * 14.0);
        blurredRgb = mix(midRgb, deepRgb, w);
    }

    float blurAlpha = smootherstep(rawT / 0.05);
    vec3 premulBlur = blurredRgb * blurAlpha;
    vec3 outRgb = premulBlur * (1.0 - scrimAlpha);
    float outAlpha = scrimAlpha + blurAlpha * (1.0 - scrimAlpha);

    float ign = interleavedGradientNoise(gl_FragCoord.xy);
    float dither = (ign - 0.5) / 255.0;
    outRgb = clamp(outRgb + vec3(dither * outAlpha), vec3(0.0), vec3(1.0));

    fragColor = vec4(outRgb, clamp(outAlpha, 0.0, 1.0)) * qt_Opacity;
}
