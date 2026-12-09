package ir.thepoo7an.north.effects

/** One control on a layer. */
data class Param(val label: String, val min: Float, val max: Float, val default: Float)

private fun p(label: String, min: Float, max: Float, default: Float) = Param(label, min, max, default)
private fun amt(d: Float = 0.5f) = p("Amount", 0f, 1f, d)

/**
 * The layer kinds. The ordinal is the shader's uKind (0 is the internal copy pass), so only
 * append new kinds at the end. Each layer is one pass; order changes the result.
 */
enum class EffectType(val label: String, val params: List<Param>) {
    None("None", emptyList()),
    Color("Color", listOf(p("Intensity", 0f, 1f, 1f))),
    Texture("Texture", listOf(amt(0.4f), p("Scale", 0.5f, 3f, 1f), p("Midtones", 0f, 1f, 0f),
        p("Grayscale", 0f, 1f, 0f), p("Dust", 0f, 1f, 0f))),
    Light("Light", listOf(p("Exposure", -1f, 1f, 0f), p("Contrast", -1f, 1f, 0f), p("Shadows", -1f, 1f, 0f),
        p("Highlights", -1f, 1f, 0f), p("Black point", 0f, 0.3f, 0f), p("White point", 0.7f, 1f, 1f))),
    Halation("Halation", listOf(amt(), p("Threshold", 0.4f, 0.95f, 0.7f))),
    Bloom("Bloom", listOf(amt(0.4f), p("Radius", 0f, 1f, 0.5f))),
    Leak("Light Leak", listOf(amt(0.4f), p("Position", 0f, 1f, 0.2f))),
    Blur("Blur", listOf(p("Radius", 0f, 1f, 0.3f))),
    Vignette("Vignette", listOf(amt(0.4f), p("Size", 0f, 1f, 0.5f))),
    Fisheye("Fisheye", listOf(p("Amount", -1f, 1f, 0.4f))),
    Threshold("Threshold", listOf(p("Level", 0f, 1f, 0.5f))),
    Neon("Neon", listOf(amt())),
    Pixel("Pixel", listOf(p("Size", 0f, 1f, 0.3f))),
    ScanLine("Scan Line", listOf(amt(), p("Spacing", 0f, 1f, 0.3f))),
    DistortionBlur("Distortion Blur", listOf(amt())),
    Solarize("Solarize", listOf(p("Level", 0f, 1f, 0.5f))),
    UnsharpMask("Unsharp Mask", listOf(amt(), p("Radius", 0f, 1f, 0.3f))),
    Stretch("Stretch", listOf(amt(), p("Position", 0f, 1f, 0.5f))),
    Posterize("Posterize", listOf(p("Levels", 0f, 1f, 0.3f))),
    ChromaticAberration("Chromatic Aberration", listOf(amt(0.3f))),
    ColorShift("Color Shift", listOf(p("Hue", -1f, 1f, 0.2f))),
    Mirror("Mirror", listOf(p("Vertical", 0f, 1f, 0f))),
    Invert("Invert", listOf(amt(1f))),
    ChannelMixer("Channel Mixer", listOf(p("Red", -1f, 1f, 0f), p("Green", -1f, 1f, 0f), p("Blue", -1f, 1f, 0f))),
    Glitch("Glitch", listOf(amt(0.3f)));

    fun defaults() = params.map { it.default }
}

/** A layer in the stack: one effect with its control values. */
data class EffectLayer(val type: EffectType, val values: List<Float> = type.defaults(),
                       val enabled: Boolean = true, val lut: String? = null) {
    fun value(i: Int) = values.getOrElse(i) { type.params.getOrNull(i)?.default ?: 0f }
}

data class Preset(val name: String, val layers: List<EffectLayer>, val custom: Boolean = false)

private fun layer(t: EffectType, vararg v: Float, lut: String? = null) =
    EffectLayer(t, t.params.mapIndexed { i, p -> v.getOrElse(i) { p.default } }, lut = lut)

object Presets {
    /**
     * 22 looks. Each pairs a LUT with a few layers so the *stack* carries the character,
     * not just the colour: grain amount, halation, vignette and leak differ per look.
     * Order in this list is the order of the strip in the UI.
     */
    val all = listOf(
        Preset("Natural", emptyList()),
        Preset("Amber", listOf(layer(EffectType.Color, 1f, lut = "amber"), layer(EffectType.Texture, 0.35f))),
        Preset("Print", listOf(layer(EffectType.Color, 1f, lut = "print98"), layer(EffectType.Texture, 0.45f),
            layer(EffectType.Vignette, 0.3f))),
        Preset("Ember", listOf(layer(EffectType.Color, 1f, lut = "ember"), layer(EffectType.Texture, 0.4f),
            layer(EffectType.Halation, 0.3f))),
        Preset("Slide", listOf(layer(EffectType.Color, 1f, lut = "slide"), layer(EffectType.Texture, 0.3f))),
        Preset("Silver", listOf(layer(EffectType.Color, 1f, lut = "silver"), layer(EffectType.Texture, 0.55f, 1f, 0f, 1f))),
        Preset("Glow", listOf(layer(EffectType.Color, 0.8f, lut = "amber"), layer(EffectType.Texture, 0.4f),
            layer(EffectType.Leak, 0.35f), layer(EffectType.Bloom, 0.3f))),

        // ── the 15 new ones ──────────────────────────────────────────────────────────
        Preset("Clear", listOf(layer(EffectType.Color, 1f, lut = "clear"), layer(EffectType.Texture, 0.15f))),
        Preset("Golden", listOf(layer(EffectType.Color, 1f, lut = "gold"), layer(EffectType.Texture, 0.3f),
            layer(EffectType.Bloom, 0.25f))),
        Preset("Night", listOf(layer(EffectType.Color, 1f, lut = "night"), layer(EffectType.Texture, 0.5f),
            layer(EffectType.Vignette, 0.35f))),
        Preset("Sepia", listOf(layer(EffectType.Color, 1f, lut = "sepia"), layer(EffectType.Texture, 0.4f))),
        Preset("Cyan", listOf(layer(EffectType.Color, 1f, lut = "cyan"), layer(EffectType.Texture, 0.45f),
            layer(EffectType.Vignette, 0.25f))),
        Preset("Pastel", listOf(layer(EffectType.Color, 1f, lut = "pastel"), layer(EffectType.Texture, 0.2f),
            layer(EffectType.Bloom, 0.2f))),
        Preset("Noir", listOf(layer(EffectType.Color, 1f, lut = "noir"), layer(EffectType.Texture, 0.6f),
            layer(EffectType.Vignette, 0.4f))),
        Preset("Vivid", listOf(layer(EffectType.Color, 1f, lut = "vivid"), layer(EffectType.Texture, 0.2f))),
        Preset("Lomo", listOf(layer(EffectType.Color, 1f, lut = "lomo"), layer(EffectType.Texture, 0.4f),
            layer(EffectType.Vignette, 0.55f))),
        Preset("Moss", listOf(layer(EffectType.Color, 1f, lut = "moss"), layer(EffectType.Texture, 0.45f),
            layer(EffectType.Halation, 0.2f))),
        Preset("Dusk", listOf(layer(EffectType.Color, 1f, lut = "dusk"), layer(EffectType.Texture, 0.35f),
            layer(EffectType.Leak, 0.25f))),
        Preset("Bleach", listOf(layer(EffectType.Color, 1f, lut = "pastel"), layer(EffectType.Light, 0f, 0.6f),
            layer(EffectType.Texture, 0.5f))),
        Preset("Chrome", listOf(layer(EffectType.Color, 1f, lut = "vivid"), layer(EffectType.Light, 0.15f, 0.35f),
            layer(EffectType.Texture, 0.25f))),
        Preset("Retro", listOf(layer(EffectType.Color, 1f, lut = "lomo"), layer(EffectType.ScanLine, 0.2f),
            layer(EffectType.Texture, 0.3f))),
        Preset("Dream", listOf(layer(EffectType.Color, 0.85f, lut = "dusk"), layer(EffectType.Blur, 0.12f),
            layer(EffectType.Bloom, 0.45f), layer(EffectType.Texture, 0.2f))),
    )
}
