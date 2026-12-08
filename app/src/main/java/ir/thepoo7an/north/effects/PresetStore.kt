package ir.thepoo7an.north.effects

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saves the user's own presets as JSON in SharedPreferences. */
class PresetStore(context: Context) {
    private val prefs = context.getSharedPreferences("presets", Context.MODE_PRIVATE)

    fun load(): List<Preset> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val layers = o.getJSONArray("layers")
            Preset(o.getString("name"), (0 until layers.length()).mapNotNull { j ->
                val l = layers.getJSONObject(j)
                val name = l.getString("type").let { if (it == "Lut") "Color" else if (it == "Grain") "Texture" else it }
                val type = runCatching { EffectType.valueOf(name) }.getOrNull() ?: return@mapNotNull null
                val arr = l.optJSONArray("values")
                val values = if (arr != null) (0 until arr.length()).map { arr.getDouble(it).toFloat() }
                             else listOf(l.optDouble("amount", 0.5).toFloat())
                EffectLayer(type, type.params.mapIndexed { k, p -> values.getOrElse(k) { p.default } },
                    l.optBoolean("enabled", true), l.optString("lut").ifEmpty { null })
            }, custom = true)
        }
    }.getOrDefault(emptyList())

    fun save(presets: List<Preset>) {
        val arr = JSONArray()
        presets.filter { it.custom }.forEach { p ->
            arr.put(JSONObject().put("name", p.name).put("layers", JSONArray().apply {
                p.layers.forEach { l ->
                    put(JSONObject().put("type", l.type.name)
                        .put("values", JSONArray().apply { l.values.forEach { v -> put(v.toDouble()) } })
                        .put("enabled", l.enabled).apply { l.lut?.let { put("lut", it) } })
                }
            }))
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private companion object { const val KEY = "user_presets_v1" }
}
