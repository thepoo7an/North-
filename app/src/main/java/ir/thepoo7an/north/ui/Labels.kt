package ir.thepoo7an.north.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ir.thepoo7an.north.R
import ir.thepoo7an.north.effects.EffectType

/**
 * Display names for the colour looks and the effect kinds.
 *
 * The domain model keeps plain English names (ids, saved presets and the preset store all
 * depend on them staying stable); only what the user reads is localised here. A missing
 * translation falls back to the model's own English name rather than showing an id.
 */
@Composable
fun presetName(english: String): String = when (english) {
    "Natural" -> stringResource(R.string.preset_natural)
    "Amber" -> stringResource(R.string.preset_amber)
    "Print" -> stringResource(R.string.preset_print)
    "Ember" -> stringResource(R.string.preset_ember)
    "Slide" -> stringResource(R.string.preset_slide)
    "Silver" -> stringResource(R.string.preset_silver)
    "Glow" -> stringResource(R.string.preset_glow)
    "Clear" -> stringResource(R.string.preset_clear)
    "Golden" -> stringResource(R.string.preset_golden)
    "Night" -> stringResource(R.string.preset_night)
    "Sepia" -> stringResource(R.string.preset_sepia)
    "Cyan" -> stringResource(R.string.preset_cyan)
    "Pastel" -> stringResource(R.string.preset_pastel)
    "Noir" -> stringResource(R.string.preset_noir)
    "Vivid" -> stringResource(R.string.preset_vivid)
    "Lomo" -> stringResource(R.string.preset_lomo)
    "Moss" -> stringResource(R.string.preset_moss)
    "Dusk" -> stringResource(R.string.preset_dusk)
    "Bleach" -> stringResource(R.string.preset_bleach)
    "Chrome" -> stringResource(R.string.preset_chrome)
    "Retro" -> stringResource(R.string.preset_retro)
    "Dream" -> stringResource(R.string.preset_dream)
    else -> english
}

/** Localised LUT name; imported LUTs keep whatever the user's file said. */
@Composable
fun lutName(english: String): String = presetName(english)

@StringRes
private fun effectLabelRes(type: EffectType): Int = when (type) {
    EffectType.None -> R.string.fx_none
    EffectType.Color -> R.string.fx_color
    EffectType.Texture -> R.string.fx_texture
    EffectType.Light -> R.string.fx_light
    EffectType.Halation -> R.string.fx_halation
    EffectType.Bloom -> R.string.fx_bloom
    EffectType.Leak -> R.string.fx_leak
    EffectType.Blur -> R.string.fx_blur
    EffectType.Vignette -> R.string.fx_vignette
    EffectType.Fisheye -> R.string.fx_fisheye
    EffectType.Threshold -> R.string.fx_threshold
    EffectType.Neon -> R.string.fx_neon
    EffectType.Pixel -> R.string.fx_pixel
    EffectType.ScanLine -> R.string.fx_scanline
    EffectType.DistortionBlur -> R.string.fx_distortion
    EffectType.Solarize -> R.string.fx_solarize
    EffectType.UnsharpMask -> R.string.fx_unsharp
    EffectType.Stretch -> R.string.fx_stretch
    EffectType.Posterize -> R.string.fx_posterize
    EffectType.ChromaticAberration -> R.string.fx_chromatic
    EffectType.ColorShift -> R.string.fx_colorshift
    EffectType.Mirror -> R.string.fx_mirror
    EffectType.Invert -> R.string.fx_invert
    EffectType.ChannelMixer -> R.string.fx_channelmixer
    EffectType.Glitch -> R.string.fx_glitch
}

@Composable
fun effectName(type: EffectType): String = stringResource(effectLabelRes(type))
