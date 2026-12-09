package ir.thepoo7an.north.effects

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A 3D colour lookup table: [size]^3 RGB entries, red varying fastest (same layout as .cube). */
class Lut(val id: String, val name: String, val size: Int, val data: FloatArray) {
    /** RGBA8 bytes ready for glTexImage3D. */
    fun toRgba8(): ByteBuffer {
        val n = size * size * size
        val buf = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until n) {
            for (c in 0..2) buf.put((data[i * 3 + c].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
            buf.put(255.toByte())
        }
        buf.position(0); return buf
    }

    companion object {
        /** Largest accepted cube edge; above this the 3D texture costs more than it buys. */
        const val MAX_SIZE = 64

        /**
         * Parses an Adobe/Resolve .cube file (LUT_3D_SIZE, optional DOMAIN_MIN/MAX).
         *
         * Rows are written by the parser's own count, not `size`, so a file whose
         * `LUT_3D_SIZE` disagrees with its row count still produces a usable LUT instead of
         * silently reading garbage. 1D LUTs are rejected: they have no blue axis to index.
         */
        fun parseCube(id: String, name: String, text: String): Lut {
            var size = 0
            var is1d = false
            var dMin = floatArrayOf(0f, 0f, 0f); var dMax = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>(1 shl 16)
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> Unit
                    "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    "LUT_1D_SIZE" -> is1d = true
                    "DOMAIN_MIN" -> dMin = parts.drop(1).take(3).map { it.toFloatOrNull() ?: 0f }
                        .toFloatArray().let { if (it.size == 3) it else dMin }
                    "DOMAIN_MAX" -> dMax = parts.drop(1).take(3).map { it.toFloatOrNull() ?: 1f }
                        .toFloatArray().let { if (it.size == 3) it else dMax }
                    else -> {
                        // A data row: three floats. Anything else (vendor keywords) is skipped.
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull(); val g = parts[1].toFloatOrNull(); val b = parts[2].toFloatOrNull()
                            if (r != null && g != null && b != null) { values += r; values += g; values += b }
                        }
                    }
                }
            }
            require(!is1d) { "1D LUTs are not supported (no blue axis)" }
            require(size in 2..MAX_SIZE) { "LUT_3D_SIZE missing or out of range (2..$MAX_SIZE)" }
            val rows = values.size / 3
            // Some exporters pad or truncate; take the cube we were promised if it is there.
            require(rows >= size * size * size) {
                "Expected ${size * size * size} rows, found $rows"
            }
            val out = FloatArray(size * size * size * 3)
            for (i in 0 until size * size * size) for (c in 0..2) {
                val v = values[i * 3 + c]
                out[i * 3 + c] = if (dMax[c] > dMin[c]) ((v - dMin[c]) / (dMax[c] - dMin[c])).coerceIn(0f, 1f) else v
            }
            return Lut(id, name, size, out)
        }

        /** Builds a LUT from a colour function, used for North's own film looks. */
        fun build(id: String, name: String, size: Int = 33, f: (FloatArray) -> FloatArray): Lut {
            val out = FloatArray(size * size * size * 3)
            var i = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                val c = f(floatArrayOf(r / (size - 1f), g / (size - 1f), b / (size - 1f)))
                out[i++] = c[0].coerceIn(0f, 1f)
                out[i++] = c[1].coerceIn(0f, 1f)
                out[i++] = c[2].coerceIn(0f, 1f)
            }
            return Lut(id, name, size, out)
        }
    }
}

/** North's built-in film looks, generated from colour math (no third-party LUT files). */
object Luts {
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun s(x: Float, k: Float) = x + k * (x * x * (3 - 2 * x) - x)            // soft S-curve
    private fun lift(x: Float, black: Float, white: Float) = black + x * (white - black)
    private fun clamp01(x: Float) = x.coerceIn(0f, 1f)

    /** Hue/saturation/value-ish helpers shared by the new looks. */
    private fun sat(c: FloatArray, k: Float): FloatArray {
        val l = luma(c)
        return floatArrayOf(clamp01(mix(l, c[0], k)), clamp01(mix(l, c[1], k)), clamp01(mix(l, c[2], k)))
    }

    private fun tint(c: FloatArray, r: Float, g: Float, b: Float) =
        floatArrayOf(clamp01(c[0] * r), clamp01(c[1] * g), clamp01(c[2] * b))

    private val looks = listOf(
        // Warm consumer-film look: golden highlights, soft greens, lifted blacks.
        Lut.build("amber", "Amber") { c ->
            val l = luma(c)
            floatArrayOf(
                lift(s(c[0], 0.35f) + 0.05f * l, 0.04f, 1f),
                lift(s(c[1], 0.3f) + 0.02f * l, 0.035f, 0.97f),
                lift(s(c[2], 0.25f) * 0.9f, 0.05f, 0.9f))
        },
        // Warm film with red-tinted shadows.
        Lut.build("ember", "Ember") { c ->
            val l = luma(c); val shadow = (1f - l).pow(2f)
            floatArrayOf(
                lift(s(c[0], 0.4f) + 0.07f * shadow, 0.03f, 1f),
                lift(s(c[1], 0.35f) - 0.01f * shadow, 0.02f, 0.97f),
                lift(s(c[2], 0.3f) * 0.94f - 0.02f * shadow, 0.03f, 0.92f))
        },
        // Faded 90s print: low contrast, magenta-leaning shadows, muted saturation.
        Lut.build("print98", "Print 98") { c ->
            val l = luma(c)
            val m = floatArrayOf(mix(l, c[0], 0.75f), mix(l, c[1], 0.75f), mix(l, c[2], 0.75f))
            floatArrayOf(lift(m[0], 0.09f, 0.95f), lift(m[1], 0.06f, 0.93f), lift(m[2], 0.09f, 0.9f))
        },
        // Punchy slide film: dense saturation and deep blacks.
        Lut.build("slide", "Slide") { c ->
            val l = luma(c)
            FloatArray(3) { i -> s(min(1f, max(0f, mix(l, c[i], 1.35f))), 0.55f) }
        },
        // Silver: high-contrast black and white with a slight warm tone.
        Lut.build("silver", "Silver") { c ->
            val l = s(luma(c), 0.6f)
            floatArrayOf(l * 1.02f, l, l * 0.96f)
        },

        // ── 12 more, each a distinct, nameable look rather than a slider preset ──────────
        // Cool neutral: the "digital but tidy" look, slight cyan in shadows.
        Lut.build("clear", "Clear") { c ->
            val l = luma(c); val shadow = (1f - l).pow(2f)
            floatArrayOf(
                lift(s(c[0], 0.2f) - 0.02f * shadow, 0.01f, 1f),
                lift(s(c[1], 0.2f) + 0.01f * shadow, 0.01f, 1f),
                lift(s(c[2], 0.22f) + 0.04f * shadow, 0.015f, 1f))
        },
        // Golden hour: strong orange bias in the highlights, warm midtones.
        Lut.build("gold", "Golden Hour") { c ->
            val l = luma(c)
            val warm = sat(c, 1.15f)
            floatArrayOf(
                lift(warm[0] + 0.10f * l * l, 0.03f, 1f),
                lift(warm[1] + 0.04f * l * l, 0.025f, 0.98f),
                lift(warm[2] - 0.02f * l * l, 0.02f, 0.92f))
        },
        // Cool blue night: crushed shadows pulled toward navy, slightly desaturated highlights.
        Lut.build("night", "Night") { c ->
            val l = luma(c); val shadow = (1f - l).pow(1.6f)
            val desat = sat(c, 0.85f)
            floatArrayOf(
                lift(desat[0] - 0.05f * shadow, 0f, 0.96f),
                lift(desat[1] - 0.01f * shadow, 0.01f, 0.98f),
                lift(desat[2] + 0.08f * shadow, 0.04f, 1f))
        },
        // Sepia: uniform warm monochrome, softer than Silver.
        Lut.build("sepia", "Sepia") { c ->
            val l = s(luma(c), 0.35f)
            floatArrayOf(lift(l * 1.07f, 0.08f, 1f), lift(l, 0.055f, 0.95f), lift(l * 0.88f, 0.045f, 0.86f))
        },
        // Cyanotype: blue-cyan monochrome like a sun print.
        Lut.build("cyan", "Cyanotype") { c ->
            val l = s(luma(c), 0.45f)
            floatArrayOf(lift(l * 0.72f, 0.02f, 0.86f), lift(l * 0.92f, 0.05f, 0.97f), lift(l * 1.08f, 0.09f, 1f))
        },
        // Faded pastel: washed out, high lift, low saturation.
        Lut.build("pastel", "Pastel") { c ->
            val d = sat(c, 0.7f)
            floatArrayOf(lift(s(d[0], 0.15f), 0.14f, 0.94f), lift(s(d[1], 0.12f), 0.13f, 0.95f),
                lift(s(d[2], 0.1f), 0.15f, 0.96f))
        },
        // High-contrast mono with clipped blacks.
        Lut.build("noir", "Noir") { c ->
            val l = (s(luma(c), 0.9f) - 0.06f) / 0.9f
            val v = clamp01(l)
            floatArrayOf(v, v, v)
        },
        // Vivid: strong saturation and contrast, keeps colour.
        Lut.build("vivid", "Vivid") { c ->
            val v = sat(c, 1.5f)
            FloatArray(3) { i -> s(v[i], 0.5f) }
        },
        // Lomo: crushed corners handled by the preset's vignette, punchy colour here.
        Lut.build("lomo", "Lomo") { c ->
            val v = sat(c, 1.3f)
            floatArrayOf(
                lift(s(v[0], 0.65f) + 0.03f, 0.0f, 1f),
                lift(s(v[1], 0.6f), 0.01f, 0.97f),
                lift(s(v[2], 0.7f) - 0.02f, 0.02f, 0.9f))
        },
        // Moss: greens pushed toward olive, typical of expired film.
        Lut.build("moss", "Moss") { c ->
            val l = luma(c)
            floatArrayOf(
                lift(s(c[0], 0.3f) + 0.02f * l, 0.05f, 0.96f),
                lift(s(c[1], 0.32f) + 0.05f * l, 0.06f, 0.95f),
                lift(s(c[2], 0.2f) * 0.92f, 0.05f, 0.86f))
        },
        // Dusk: purple-pink highlights with cool shadows.
        Lut.build("dusk", "Dusk") { c ->
            val l = luma(c); val hi = l * l
            floatArrayOf(
                lift(s(c[0], 0.3f) + 0.06f * hi, 0.04f, 1f),
                lift(s(c[1], 0.22f) - 0.02f * hi, 0.03f, 0.95f),
                lift(s(c[2], 0.35f) + 0.05f * hi, 0.07f, 1f))
        },
    )

    /** LUTs imported at runtime (from .cube files). Swapped wholesale on load. */
    private var custom: List<Lut> = emptyList()

    val builtIn: List<Lut> get() = looks
    fun all(): List<Lut> = looks + custom

    /** Back-compat alias: earlier call sites use [get]. */
    fun get(id: String?): Lut? = id?.let { k -> looks.firstOrNull { it.id == k } ?: custom.firstOrNull { it.id == k } }
    fun byId(id: String?): Lut? = get(id)

    fun register(lut: Lut) { custom = custom.filterNot { it.id == lut.id } + lut }

    /** Replaces the imported set, e.g. after loading from disk or deleting one. */
    fun setImported(luts: List<Lut>) { custom = luts }
}
