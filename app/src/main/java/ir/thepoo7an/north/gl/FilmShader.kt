package ir.thepoo7an.north.gl

/**
 * One shader for every layer kind. uKind = EffectType.ordinal (0 = plain copy), uP = the layer's controls.
 * The pipeline always runs a copy pass first, so every effect pass samples an upright 2D texture in 0..1 uv.
 */
object FilmShader {
    const val VERTEX = """#version 300 es
in vec4 aPos;
in vec4 aTex;
uniform mat4 uTexMatrix;
uniform mat4 uRot;    // sensor -> display rotation, in NDC
uniform vec2 uFit;    // aspect fit, so the frame is never stretched
uniform float uMirror;
out vec2 vTex;
void main() {
    vec4 p = uRot * aPos;
    p.xy *= uFit;
    // Mirror the *geometry*, not the texture lookup: doing it in uv space would flip the
    // wrong axis once the frame is rotated, turning a selfie flip into an upside-down image.
    if (uMirror > 0.5) p.x = -p.x;
    gl_Position = p;
    vTex = (uTexMatrix * aTex).xy;
}
"""

    /** [external] = camera OES texture (preview); false = regular 2D texture. */
    fun fragment(external: Boolean): String =
        (if (external) "#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\n"
         else "#version 300 es\n") +
        BODY.replace("SAMPLER", if (external) "samplerExternalOES" else "sampler2D")

    private const val BODY = """
precision highp float;
in vec2 vTex;
out vec4 outColor;
uniform SAMPLER uTex;
uniform highp sampler3D uLutTex;
uniform float uLutSize;
uniform float uScale; // output size / reference size, keeps pixel-sized effects consistent preview -> full res
uniform vec2 uTexel;
uniform float uTime;
uniform int uKind;
uniform float uP[6];
uniform float uMirror; // 1 = flip horizontally (selfie preview)

float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
vec3 S(vec2 uv) { return texture(uTex, clamp(uv, 0.0, 1.0)).rgb; }
vec3 blurAt(vec2 uv, float r) {
    vec3 acc = S(uv); float n = 1.0;
    for (int i = 0; i < 16; i++) {
        float a = float(i) * 2.39996; float d = sqrt(float(i + 1) / 16.0);
        acc += S(uv + vec2(cos(a), sin(a)) * d * r * uTexel * uScale); n += 1.0;
    }
    return acc / n;
}
vec3 brightBlur(vec2 uv, float r, float th) {
    vec3 acc = vec3(0.0);
    for (int i = 0; i < 16; i++) {
        float a = float(i) * 2.39996; float d = sqrt(float(i + 1) / 16.0);
        acc += max(S(uv + vec2(cos(a), sin(a)) * d * r * uTexel * uScale) - th, 0.0);
    }
    return acc / 16.0;
}

void main() {
    vec2 uv = vTex;
    vec3 c = S(uv);
    float a = uP[0];

    if (uKind == 1) { // Color (3D LUT)
        vec3 coord = clamp(c, 0.0, 1.0) * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize;
        c = mix(c, texture(uLutTex, coord).rgb, a);
    } else if (uKind == 2) { // Texture: generated grain (+ dust), new every frame
        vec2 cell = floor(gl_FragCoord.xy / max(uScale * uP[1], 0.5));
        float seed = fract(uTime) * 1000.0;
        vec3 n = vec3(hash(cell + seed), hash(cell + seed + 17.0), hash(cell + seed + 41.0)) - 0.5;
        n = mix(n, vec3(n.x), uP[3]);
        float w = mix(1.0, max(1.0 - abs(luma(c) - 0.5) * 1.8, 0.1), uP[2]);
        c += n * a * 0.25 * w;
        vec2 dc = floor(gl_FragCoord.xy / (6.0 * uScale));
        float d = hash(dc + floor(uTime * 24.0));
        if (d > 1.0 - uP[4] * 0.004) c = mix(c, vec3(hash(dc) > 0.5 ? 1.0 : 0.05), 0.8);
    } else if (uKind == 3) { // Light
        c *= exp2(a * 1.5);
        c = (c - uP[4]) / max(uP[5] - uP[4], 0.05);
        float l = clamp(luma(c), 0.0, 1.0);
        c += uP[2] * 0.35 * (1.0 - l) * (1.0 - l);
        c += uP[3] * 0.35 * l * l;
        c = clamp(c, 0.0, 1.0);
        vec3 s = c * c * (3.0 - 2.0 * c);
        float k = uP[1];
        c = k >= 0.0 ? mix(c, s, k) : mix(c, vec3(0.5), -k * 0.5);
    } else if (uKind == 4) { // Halation: red-orange glow around highlights
        c += brightBlur(uv, 14.0, uP[1]) * vec3(1.0, 0.35, 0.15) * a * 4.0;
    } else if (uKind == 5) { // Bloom
        c += brightBlur(uv, 8.0 + uP[1] * 30.0, 0.6) * a * 3.0;
    } else if (uKind == 6) { // Light leak from one edge
        vec2 o = vec2(uP[1], 1.0);
        float g = exp(-length((uv - o) * vec2(1.2, 2.0)) * 2.2);
        vec3 leak = mix(vec3(1.0, 0.25, 0.05), vec3(1.0, 0.7, 0.3), g);
        c = 1.0 - (1.0 - c) * (1.0 - leak * g * a * 1.4);
    } else if (uKind == 7) { // Blur
        c = blurAt(uv, a * 24.0);
    } else if (uKind == 8) { // Vignette
        float r = length(uv - 0.5) * 1.4;
        c *= 1.0 - a * smoothstep(0.2 + uP[1] * 0.5, 1.0, r);
    } else if (uKind == 9) { // Fisheye (negative = pincushion)
        vec2 d = uv - 0.5; float r2 = dot(d, d);
        c = S(0.5 + d * (1.0 - a * 0.6 * (r2 * 2.0 - 0.5)));
    } else if (uKind == 10) { // Threshold
        c = vec3(step(a, luma(c)));
    } else if (uKind == 11) { // Neon edges
        vec2 t = uTexel * uScale * 1.5;
        float gx = luma(S(uv + vec2(t.x, 0.0))) - luma(S(uv - vec2(t.x, 0.0)));
        float gy = luma(S(uv + vec2(0.0, t.y))) - luma(S(uv - vec2(0.0, t.y)));
        float e = clamp(length(vec2(gx, gy)) * 4.0, 0.0, 1.0);
        c = mix(c, c * 0.2 + e * normalize(c + 0.05) * 1.6, a);
    } else if (uKind == 12) { // Pixel
        vec2 px = uTexel * uScale * (2.0 + a * 40.0);
        c = S((floor(uv / px) + 0.5) * px);
    } else if (uKind == 13) { // Scan lines
        float sp = (2.0 + uP[1] * 10.0) * uScale;
        float line = step(0.5, fract(gl_FragCoord.y / sp));
        c *= 1.0 - a * 0.6 * line;
    } else if (uKind == 14) { // Distortion blur: wavy smear
        vec3 acc = vec3(0.0);
        for (int i = 0; i < 12; i++) {
            float f = float(i) / 11.0 - 0.5;
            acc += S(uv + vec2(sin(uv.y * 40.0 + f * 6.0), cos(uv.x * 30.0)) * f * a * 0.03);
        }
        c = acc / 12.0;
    } else if (uKind == 15) { // Solarize
        c = mix(c, 1.0 - c, step(vec3(a), c));
    } else if (uKind == 16) { // Unsharp mask
        c = c + (c - blurAt(uv, 2.0 + uP[1] * 10.0)) * a * 3.0;
    } else if (uKind == 17) { // Stretch: smear one column across the right side
        float x0 = uP[1];
        if (uv.x > x0) c = S(vec2(mix(uv.x, x0, a), uv.y));
    } else if (uKind == 18) { // Posterize
        float lv = 2.0 + floor(a * 10.0);
        c = floor(c * lv) / (lv - 1.0);
    } else if (uKind == 19) { // Chromatic aberration
        vec2 d = (uv - 0.5) * a * 0.02;
        c = vec3(S(uv + d).r, c.g, S(uv - d).b);
    } else if (uKind == 20) { // Color shift: hue rotation
        float h = a * 3.14159;
        mat3 toYiq = mat3(0.299, 0.596, 0.211, 0.587, -0.274, -0.523, 0.114, -0.322, 0.312);
        mat3 toRgb = mat3(1.0, 1.0, 1.0, 0.956, -0.272, -1.106, 0.621, -0.647, 1.703);
        vec3 y = toYiq * c;
        y.yz = mat2(cos(h), sin(h), -sin(h), cos(h)) * y.yz;
        c = toRgb * y;
    } else if (uKind == 21) { // Mirror
        vec2 m = uv;
        if (a < 0.5) m.x = m.x > 0.5 ? 1.0 - m.x : m.x; else m.y = m.y > 0.5 ? 1.0 - m.y : m.y;
        c = S(m);
    } else if (uKind == 22) { // Invert
        c = mix(c, 1.0 - c, a);
    } else if (uKind == 23) { // Channel mixer: each channel pulls from the next (+) or previous (-)
        vec3 o = c;
        c.r = o.r + max(uP[0], 0.0) * (o.g - o.r) + max(-uP[0], 0.0) * (o.b - o.r);
        c.g = o.g + max(uP[1], 0.0) * (o.b - o.g) + max(-uP[1], 0.0) * (o.r - o.g);
        c.b = o.b + max(uP[2], 0.0) * (o.r - o.b) + max(-uP[2], 0.0) * (o.g - o.b);
    } else if (uKind == 24) { // Glitch: shifted blocks + channel split
        float f = floor(uTime * 12.0);
        float band = floor(uv.y * 24.0);
        float r = hash(vec2(band, f));
        vec2 g = uv;
        if (r < a * 0.5) g.x += (hash(vec2(f, band)) - 0.5) * a * 0.15;
        c = vec3(S(g + vec2(a * 0.01, 0.0)).r, S(g).g, S(g - vec2(a * 0.01, 0.0)).b);
    }

    outColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""
}
