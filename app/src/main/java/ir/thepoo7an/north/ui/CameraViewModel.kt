package ir.thepoo7an.north.ui

import androidx.lifecycle.ViewModel
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.effects.Preset
import ir.thepoo7an.north.effects.Presets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CameraUiState(
    val preset: Preset = Presets.all[1],
    val layers: List<EffectLayer> = Presets.all[1].layers,
    val editing: Boolean = false,
)

class CameraViewModel : ViewModel() {
    private val _state = MutableStateFlow(CameraUiState())
    val state = _state.asStateFlow()

    fun selectPreset(p: Preset) = _state.update { it.copy(preset = p, layers = p.layers) }
    fun toggleEditor() = _state.update { it.copy(editing = !it.editing) }

    fun addLayer(t: EffectType) = _state.update { it.copy(layers = it.layers + EffectLayer(t, (t.max - t.neutral) / 3f)) }
    fun removeLayer(i: Int) = _state.update { it.copy(layers = it.layers.filterIndexed { j, _ -> j != i }) }
    fun setAmount(i: Int, v: Float) = _state.update { s ->
        s.copy(layers = s.layers.mapIndexed { j, l -> if (j == i) l.copy(amount = v) else l })
    }
    fun move(i: Int, up: Boolean) = _state.update { s ->
        val j = if (up) i - 1 else i + 1
        if (j !in s.layers.indices) s else s.copy(layers = s.layers.toMutableList().apply { add(j, removeAt(i)) })
    }
}
