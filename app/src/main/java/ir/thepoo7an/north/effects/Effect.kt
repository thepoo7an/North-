package ir.thepoo7an.north.effects

/** One adjustable effect. Each effect maps to a uniform in the film shader. */
enum class EffectType(val label: String, val min: Float, val max: Float, val neutral: Float) {
    /** Film look from a 3D LUT; amount = blend strength, the LUT itself is [EffectLayer.lut]. */
    Lut("Film", 0f, 1f, 0f),
    Exposure("Exposure", -1f, 1f, 0f),
    Contrast("Contrast", -1f, 1f, 0f),
    Saturation("Saturation", -1f, 1f, 0f),
    Warmth("Warmth", -1f, 1f, 0f),
    Tint("Tint", -1f, 1f, 0f),
    Fade("Fade", 0f, 1f, 0f),
    Halation("Halation", 0f, 1f, 0f),
    Vignette("Vignette", 0f, 1f, 0f),
    Grain("Grain", 0f, 1f, 0f),
}

/** A layer in the stack: an effect with its strength. Order is kept for the multi-pass pipeline. */
data class EffectLayer(val type: EffectType, val amount: Float, val enabled: Boolean = true, val lut: String? = null)

data class Preset(val name: String, val layers: List<EffectLayer>, val custom: Boolean = false)

object Presets {
    val all = listOf(
        Preset("Natural", emptyList()),
        Preset("Daylight", listOf(
            EffectLayer(EffectType.Lut, 0.8f, lut = "amber"),
            EffectLayer(EffectType.Warmth, 0.25f), EffectLayer(EffectType.Contrast, 0.2f),
            EffectLayer(EffectType.Saturation, 0.15f), EffectLayer(EffectType.Grain, 0.25f))),
        Preset("Faded", listOf(
            EffectLayer(EffectType.Lut, 0.9f, lut = "print98"),
            EffectLayer(EffectType.Fade, 0.35f), EffectLayer(EffectType.Saturation, -0.25f),
            EffectLayer(EffectType.Grain, 0.4f), EffectLayer(EffectType.Vignette, 0.3f))),
        Preset("Dusk", listOf(
            EffectLayer(EffectType.Lut, 1f, lut = "dusk"), EffectLayer(EffectType.Grain, 0.3f),
            EffectLayer(EffectType.Vignette, 0.25f))),
        Preset("Slide", listOf(
            EffectLayer(EffectType.Lut, 0.85f, lut = "slide"), EffectLayer(EffectType.Grain, 0.2f))),
        Preset("Night Bloom", listOf(
            EffectLayer(EffectType.Halation, 0.6f), EffectLayer(EffectType.Contrast, 0.3f),
            EffectLayer(EffectType.Tint, 0.15f), EffectLayer(EffectType.Grain, 0.5f))),
        Preset("Silver", listOf(
            EffectLayer(EffectType.Lut, 1f, lut = "silver"), EffectLayer(EffectType.Contrast, 0.1f),
            EffectLayer(EffectType.Grain, 0.55f))),
    )
}

/** Collapses the stack into one value per effect type (later layers add on top). */
fun List<EffectLayer>.resolve(): Map<EffectType, Float> =
    EffectType.entries.associateWith { t ->
        (t.neutral + filter { it.enabled && it.type == t }.sumOf { it.amount.toDouble() }.toFloat())
            .coerceIn(t.min, t.max)
    }
