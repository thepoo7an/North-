package ir.thepoo7an.north.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.effects.Luts
import ir.thepoo7an.north.effects.Preset
import ir.thepoo7an.north.effects.PresetStore
import ir.thepoo7an.north.effects.Presets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CameraUiState(
    val preset: Preset = Presets.all[1],
    val layers: List<EffectLayer> = Presets.all[1].layers,
    val userPresets: List<Preset> = emptyList(),
    val editing: Boolean = false,
    /** True once a layer control was touched after applying [preset]. */
    val modified: Boolean = false,
    /** Looks imported from .cube files; not persisted here, their files are (see LutStore). */
    val importedLooks: List<Preset> = emptyList(),
) {
    val presets: List<Preset> get() = Presets.all + importedLooks + userPresets
}

class CameraViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PresetStore(app)
    private val _state = MutableStateFlow(CameraUiState(userPresets = store.load()))
    val state = _state.asStateFlow()

    fun selectPreset(p: Preset) = _state.update { it.copy(preset = p, layers = p.layers, modified = false) }
    fun toggleEditor() = _state.update { it.copy(editing = !it.editing) }

    fun addLayer(t: EffectType) = _state.update {
        val layer = EffectLayer(t, lut = if (t == EffectType.Color) Luts.builtIn.first().id else null)
        it.copy(layers = it.layers + layer, modified = true)
    }
    fun clearLayers() = _state.update { it.copy(layers = emptyList(), modified = true) }
    fun removeLayer(i: Int) = _state.update { it.copy(layers = it.layers.filterIndexed { j, _ -> j != i }, modified = true) }
    fun setValue(i: Int, k: Int, v: Float) = edit(i) { l -> l.copy(values = l.type.params.indices.map { if (it == k) v else l.value(it) }) }
    fun toggleLayer(i: Int) = edit(i) { it.copy(enabled = !it.enabled) }
    /** Steps a Color layer to the next LUT in the library. */
    fun nextLut(i: Int) = edit(i) { l ->
        val all = Luts.all(); val k = all.indexOfFirst { it.id == l.lut }
        l.copy(lut = all[(k + 1).mod(all.size)].id)
    }
    fun move(i: Int, up: Boolean) = _state.update { s ->
        val j = if (up) i - 1 else i + 1
        if (j !in s.layers.indices) s else s.copy(layers = s.layers.toMutableList().apply { add(j, removeAt(i)) })
    }

    /** Adds an imported .cube look as a selectable preset at the end of the strip. */
    fun addImportedLook(lut: ir.thepoo7an.north.effects.Lut) = _state.update { s ->
        val look = Preset(lut.name, listOf(EffectLayer(EffectType.Color, lut = lut.id)))
        val presets = s.importedLooks.filterNot { it.name == look.name } + look
        s.copy(importedLooks = presets, preset = look, layers = look.layers, modified = false)
    }

    fun savePreset(name: String) = _state.update { s ->
        val p = Preset(name.trim().ifEmpty { "My preset" }, s.layers, custom = true)
        val list = s.userPresets.filterNot { it.name == p.name } + p
        store.save(list)
        s.copy(userPresets = list, preset = p)
    }
    fun deletePreset(p: Preset) = _state.update { s ->
        val list = s.userPresets - p
        store.save(list)
        s.copy(userPresets = list)
    }

    private fun edit(i: Int, f: (EffectLayer) -> EffectLayer) = _state.update { s ->
        s.copy(layers = s.layers.mapIndexed { j, l -> if (j == i) f(l) else l }, modified = true)
    }
}
