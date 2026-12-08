package ir.thepoo7an.north.effects

/** One adjustable effect. Each effect maps to a uniform in the film shader. */
enum class EffectType(val label: String, val min: Float, val max: Float, val neutral: Float) {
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
data class EffectLayer(val type: EffectType, val amount: Float, val enabled: Boolean = true)

data class Preset(val name: String, val layers: List<EffectLayer>)

object Presets {
    val all = listOf(
        Preset("Natural", emptyList()),
        Preset("Daylight", listOf(
            EffectLayer(EffectType.Warmth, 0.25f), EffectLayer(EffectType.Contrast, 0.2f),
            EffectLayer(EffectType.Saturation, 0.15f), EffectLayer(EffectType.Grain, 0.25f))),
        Preset("Faded", listOf(
            EffectLayer(EffectType.Fade, 0.35f), EffectLayer(EffectType.Saturation, -0.25f),
            EffectLayer(EffectType.Grain, 0.4f), EffectLayer(EffectType.Vignette, 0.3f))),
        Preset("Night Bloom", listOf(
            EffectLayer(EffectType.Halation, 0.6f), EffectLayer(EffectType.Contrast, 0.3f),
            EffectLayer(EffectType.Tint, 0.15f), EffectLayer(EffectType.Grain, 0.5f))),
        Preset("Mono", listOf(
            EffectLayer(EffectType.Saturation, -1f), EffectLayer(EffectType.Contrast, 0.35f),
            EffectLayer(EffectType.Grain, 0.55f))),
    )
}

/** Collapses the stack into one value per effect type (later layers add on top). */
fun List<EffectLayer>.resolve(): Map<EffectType, Float> =
    EffectType.entries.associateWith { t ->
        (t.neutral + filter { it.enabled && it.type == t }.sumOf { it.amount.toDouble() }.toFloat())
            .coerceIn(t.min, t.max)
    }
