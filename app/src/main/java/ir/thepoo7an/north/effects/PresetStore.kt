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
                val type = runCatching { EffectType.valueOf(l.getString("type")) }.getOrNull() ?: return@mapNotNull null
                EffectLayer(type, l.getDouble("amount").toFloat(), l.optBoolean("enabled", true),
                    l.optString("lut").ifEmpty { null })
            }, custom = true)
        }
    }.getOrDefault(emptyList())

    fun save(presets: List<Preset>) {
        val arr = JSONArray()
        presets.filter { it.custom }.forEach { p ->
            arr.put(JSONObject().put("name", p.name).put("layers", JSONArray().apply {
                p.layers.forEach { l ->
                    put(JSONObject().put("type", l.type.name).put("amount", l.amount.toDouble())
                        .put("enabled", l.enabled).apply { l.lut?.let { put("lut", it) } })
                }
            }))
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private companion object { const val KEY = "user_presets_v1" }
}
