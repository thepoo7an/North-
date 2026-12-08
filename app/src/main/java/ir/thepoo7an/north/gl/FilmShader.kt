package ir.thepoo7an.north.gl

object FilmShader {
    const val VERTEX = """#version 300 es
in vec4 aPos;
in vec4 aTex;
uniform mat4 uTexMatrix;
out vec2 vTex;
void main() { gl_Position = aPos; vTex = (uTexMatrix * aTex).xy; }
"""

    /** [external] = camera OES texture (preview); false = regular 2D texture (captured photo). */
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
uniform float uScale; // output size / reference size, keeps grain + halation consistent from preview to full res
uniform vec2 uTexel;
uniform float uTime;
uniform float uLut, uExposure, uContrast, uSaturation, uWarmth, uTint, uFade, uHalation, uVignette, uGrain;

float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

void main() {
    vec3 c = texture(uTex, vTex).rgb;

    if (uLut > 0.0) {
        vec3 coord = clamp(c, 0.0, 1.0) * ((uLutSize - 1.0) / uLutSize) + 0.5 / uLutSize;
        c = mix(c, texture(uLutTex, coord).rgb, uLut);
    }

    // Halation: warm glow bleeding from highlights
    if (uHalation > 0.0) {
        vec3 glow = vec3(0.0);
        for (int i = 0; i < 8; i++) {
            float a = float(i) * 0.785398;
            vec2 o = vec2(cos(a), sin(a)) * uTexel * 9.0 * uScale;
            vec3 s = texture(uTex, vTex + o).rgb;
            glow += max(s - 0.7, 0.0);
        }
        c += glow / 8.0 * vec3(1.0, 0.35, 0.15) * uHalation * 2.5;
    }

    c *= exp2(uExposure * 1.5);
    c.r += uWarmth * 0.08; c.b -= uWarmth * 0.08; c.g += uTint * 0.06;
    float l = luma(c);
    c = mix(vec3(l), c, 1.0 + uSaturation);
    // S-curve contrast around mid grey
    c = clamp(c, 0.0, 1.0);
    vec3 s = c * c * (3.0 - 2.0 * c);
    c = mix(c, uContrast >= 0.0 ? s : vec3(0.5), abs(uContrast) * (uContrast >= 0.0 ? 1.0 : 0.5));
    // Fade lifts the blacks
    c = mix(c, c * (1.0 - uFade * 0.25) + uFade * 0.12, uFade);

    vec2 d = vTex - 0.5;
    c *= 1.0 - uVignette * smoothstep(0.25, 0.8, length(d) * 1.2);

    // Luminance-weighted film grain, strongest in midtones
    float n = hash(floor(gl_FragCoord.xy / max(uScale, 1.0)) + fract(uTime) * 1000.0) - 0.5;
    float w = 1.0 - abs(luma(c) - 0.5) * 1.4;
    c += n * uGrain * 0.22 * max(w, 0.2);

    outColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""
}
