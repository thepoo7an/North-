package ir.thepoo7an.north.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ir.thepoo7an.north.camera.CameraCaps
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt

/** Manual settings chosen in the Pro panel; null iso/shutter = auto exposure. */
data class ProSettings(val ev: Int = 0, val iso: Int? = null, val shutterNs: Long? = null)

@Composable
fun ProControls(caps: CameraCaps, settings: ProSettings, onChange: (ProSettings) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val manual = settings.iso != null
        if (caps.evRange.first < caps.evRange.last && !manual) Row("EV", "%+.1f".format(settings.ev * caps.evStep)) {
            Slider(settings.ev.toFloat(), { onChange(settings.copy(ev = it.roundToInt())) },
                valueRange = caps.evRange.first.toFloat()..caps.evRange.last.toFloat(),
                steps = (caps.evRange.last - caps.evRange.first - 1).coerceAtLeast(0))
        }
        val iso = caps.iso; val exp = caps.exposureNs
        if (iso != null && exp != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Manual", color = Color.White, modifier = Modifier.weight(1f))
                Switch(manual, { on ->
                    onChange(if (on) settings.copy(iso = 100.coerceIn(iso.lower, iso.upper),
                        shutterNs = 16_666_666L.coerceIn(exp.lower, exp.upper)) else settings.copy(iso = null, shutterNs = null))
                })
            }
            if (manual) {
                Row("ISO", "${settings.iso}") {
                    LogSlider(settings.iso!!.toDouble(), iso.lower.toDouble(), iso.upper.toDouble()) {
                        onChange(settings.copy(iso = it.roundToInt()))
                    }
                }
                // Cap the slider at 1/2 s so the preview stays usable.
                val maxNs = minOf(exp.upper, 500_000_000L)
                Row("Shutter", shutterLabel(settings.shutterNs!!)) {
                    LogSlider(settings.shutterNs.toDouble(), exp.lower.toDouble(), maxNs.toDouble()) {
                        onChange(settings.copy(shutterNs = it.toLong()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Row(label: String, value: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.width(64.dp))
        Box(Modifier.weight(1f)) { content() }
        Text(value, color = Color.White, modifier = Modifier.width(56.dp))
    }
}

@Composable
private fun LogSlider(value: Double, min: Double, max: Double, onChange: (Double) -> Unit) {
    val t = ((ln(value) - ln(min)) / (ln(max) - ln(min))).toFloat()
    Slider(t.coerceIn(0f, 1f), { onChange(exp(ln(min) + it * (ln(max) - ln(min)))) })
}

private fun shutterLabel(ns: Long): String =
    if (ns >= 500_000_000L) "%.1fs".format(ns / 1e9) else "1/${(1e9 / ns).roundToInt()}"
