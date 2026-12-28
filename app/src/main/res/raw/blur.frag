#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTex;
uniform vec2 uTexel;
uniform int uMode;        // 0 gaussian, 1 motion, 2 glow, 3 bloom, 4 sharpen
uniform float uRadius;    // piksel pada resolusi tekstur
uniform float uAngle;     // radian
uniform float uIntensity;
uniform float uThreshold;
uniform float uAmount;

const float GOLDEN = 2.39996323;
const int TAPS = 28;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec4 discBlur(float radius) {
    vec4 acc = texture(uTex, vUv);
    for (int i = 0; i < TAPS; i++) {
        float fi = float(i) + 0.5;
        float r = sqrt(fi / float(TAPS));
        float a = fi * GOLDEN;
        vec2 off = vec2(cos(a), sin(a)) * r * radius * uTexel;
        acc += texture(uTex, vUv + off);
    }
    return acc / float(TAPS + 1);
}

vec4 brightBlur(float radius, float thr) {
    vec4 acc = vec4(0.0);
    for (int i = 0; i <= TAPS; i++) {
        float fi = float(i) + 0.5;
        float r = i == 0 ? 0.0 : sqrt(fi / float(TAPS));
        float a = fi * GOLDEN;
        vec2 off = vec2(cos(a), sin(a)) * r * radius * uTexel;
        vec4 s = texture(uTex, vUv + off);
        float l = luma(s.rgb / max(s.a, 0.001));
        acc += s * smoothstep(thr, thr + 0.25, l);
    }
    return acc / float(TAPS + 1);
}

vec4 motionBlur(float radius, float angle) {
    vec2 dir = vec2(cos(angle), sin(angle)) * uTexel * radius;
    vec4 acc = vec4(0.0);
    for (int i = -12; i <= 12; i++) {
        acc += texture(uTex, vUv + dir * (float(i) / 12.0));
    }
    return acc / 25.0;
}

void main() {
    vec4 src = texture(uTex, vUv);
    vec4 res = src;
    if (uMode == 0) {
        res = discBlur(uRadius);
    } else if (uMode == 1) {
        res = motionBlur(uRadius, uAngle);
    } else if (uMode == 2) {
        vec4 g = brightBlur(uRadius, uThreshold);
        res = src + g * uIntensity;
        res.a = max(src.a, clamp(g.a * uIntensity, 0.0, 1.0));
    } else if (uMode == 3) {
        vec4 g = 0.6 * brightBlur(uRadius, uThreshold * 0.6) + 0.4 * brightBlur(uRadius * 2.5, uThreshold * 0.6);
        res.rgb = 1.0 - (1.0 - src.rgb) * (1.0 - clamp(g.rgb * uIntensity, 0.0, 1.0));
        res.a = max(src.a, clamp(g.a * uIntensity, 0.0, 1.0));
    } else if (uMode == 4) {
        vec4 b = discBlur(1.6);
        res = src + (src - b) * uAmount;
    }
    res.a = clamp(res.a, 0.0, 1.0);
    res.rgb = clamp(res.rgb, 0.0, res.a);
    fragColor = res;
}
