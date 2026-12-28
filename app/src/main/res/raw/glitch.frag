#version 300 es
precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTex;
uniform vec2 uResolution;
uniform int uMode;        // 0 glitch, 1 rgb split, 2 chromatic, 3 pixelate, 4 oscillate, 5 tiles
uniform float uTime;
uniform float uAmount;
uniform float uSpeed;
uniform float uAngle;     // radian
uniform float uSize;      // piksel
uniform float uAmplitude;
uniform float uFrequency;
uniform float uCount;
uniform float uMirror;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

vec4 tex(vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return vec4(0.0);
    return texture(uTex, uv);
}

vec4 split3(vec2 uvR, vec2 uvG, vec2 uvB) {
    vec4 r = tex(uvR);
    vec4 g = tex(uvG);
    vec4 b = tex(uvB);
    return vec4(r.r, g.g, b.b, max(r.a, max(g.a, b.a)));
}

void main() {
    vec2 uv = vUv;
    vec4 res;
    if (uMode == 0) {
        float t = floor(uTime * uSpeed * 10.0);
        float band = floor(uv.y * 24.0);
        float n = hash(vec2(band, t));
        float shift = n > 1.0 - 0.35 * uAmount ? (hash(vec2(band, t + 7.0)) - 0.5) * 0.25 * uAmount : 0.0;
        float sp = 0.012 * uAmount * step(0.5, hash(vec2(t, 3.0)));
        vec2 b = uv + vec2(shift, 0.0);
        res = split3(b + vec2(sp, 0.0), b, b - vec2(sp, 0.0));
    } else if (uMode == 1) {
        vec2 off = vec2(cos(uAngle), sin(uAngle)) * 0.03 * uAmount;
        res = split3(uv + off, uv, uv - off);
    } else if (uMode == 2) {
        vec2 d = (uv - 0.5) * 0.06 * uAmount;
        res = split3(uv + d, uv, uv - d);
    } else if (uMode == 3) {
        vec2 grid = uResolution / max(uSize, 1.0);
        res = tex((floor(uv * grid) + 0.5) / grid);
    } else if (uMode == 4) {
        uv.x += uAmplitude * sin(uv.y * uFrequency * 6.2831853 + uTime * uSpeed * 6.2831853);
        res = tex(uv);
    } else {
        vec2 t = uv * uCount;
        vec2 f = fract(t);
        if (uMirror > 0.5) {
            f = mix(f, 1.0 - f, mod(floor(t), 2.0));
        }
        res = tex(f);
    }
    res.a = clamp(res.a, 0.0, 1.0);
    res.rgb = clamp(res.rgb, 0.0, res.a);
    fragColor = res;
}
