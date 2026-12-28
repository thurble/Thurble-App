#version 300 es
precision highp float;
precision highp sampler3D;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTex;
uniform sampler3D uLut;
uniform vec2 uResolution;
uniform int uMode;        // 0 exposure/gamma, 1 vignette, 2 grain, 3 LUT
uniform float uTime;
uniform float uExposure;
uniform float uGamma;
uniform float uStrength;
uniform float uAmount;
uniform float uMix;
uniform float uLutSize;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec4 s = texture(uTex, vUv);
    float a = s.a;
    vec3 c = a > 0.0001 ? s.rgb / a : vec3(0.0);
    if (uMode == 0) {
        c *= exp2(uExposure);
        c = pow(max(c, vec3(0.0)), vec3(1.0 / max(uGamma, 0.01)));
    } else if (uMode == 1) {
        float d = distance(vUv, vec2(0.5)) * 1.41421356;
        float v = smoothstep(0.35, 1.05, d);
        c *= 1.0 - uStrength * v;
    } else if (uMode == 2) {
        float g = hash(vUv * uResolution + fract(uTime) * 91.7) - 0.5;
        c += g * uAmount * 0.5;
    } else if (uMode == 3) {
        vec3 cc = clamp(c, 0.0, 1.0);
        vec3 uvw = cc * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize;
        c = mix(c, texture(uLut, uvw).rgb, uMix);
    }
    c = clamp(c, 0.0, 1.0);
    fragColor = vec4(c * a, a);
}
