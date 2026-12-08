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
        /** Parses an Adobe/Resolve .cube file (LUT_3D_SIZE, optional DOMAIN_MIN/MAX). */
        fun parseCube(id: String, name: String, text: String): Lut {
            var size = 0
            var dMin = floatArrayOf(0f, 0f, 0f); var dMax = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>()
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                val parts = line.split(Regex("\\s+"))
                when {
                    parts[0] == "LUT_3D_SIZE" -> size = parts[1].toInt()
                    parts[0] == "DOMAIN_MIN" -> dMin = parts.drop(1).map { it.toFloat() }.toFloatArray()
                    parts[0] == "DOMAIN_MAX" -> dMax = parts.drop(1).map { it.toFloat() }.toFloatArray()
                    parts[0].first().let { it.isDigit() || it == '-' || it == '.' } && parts.size >= 3 ->
                        for (c in 0..2) values += (parts[c].toFloat() - dMin[c]) / (dMax[c] - dMin[c])
                }
            }
            require(size in 2..65) { "Unsupported or missing LUT_3D_SIZE" }
            require(values.size == size * size * size * 3) { "Expected ${size * size * size} rows, got ${values.size / 3}" }
            return Lut(id, name, size, values.toFloatArray())
        }

        /** Builds a LUT from a colour function, used for North's own film looks. */
        fun build(id: String, name: String, size: Int = 33, f: (FloatArray) -> FloatArray): Lut {
            val out = FloatArray(size * size * size * 3)
            var i = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                val c = f(floatArrayOf(r / (size - 1f), g / (size - 1f), b / (size - 1f)))
                out[i++] = c[0]; out[i++] = c[1]; out[i++] = c[2]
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
    )

    private val custom = mutableMapOf<String, Lut>()

    val builtIn: List<Lut> get() = looks
    fun all(): List<Lut> = looks + custom.values
    fun get(id: String?): Lut? = id?.let { k -> looks.firstOrNull { it.id == k } ?: custom[k] }
    fun register(lut: Lut) { custom[lut.id] = lut }
}
