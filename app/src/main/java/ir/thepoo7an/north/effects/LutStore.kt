package ir.thepoo7an.north.effects

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists user-imported .cube LUTs.
 *
 * Stores the file text (not the parsed floats): a 33³ LUT is ~220k floats, which would bloat
 * the preferences a hundredfold, while the text is the source of truth and survives parser
 * changes. A .cube from a photo editor is typically 100 KB–2 MB, so the whole set is capped.
 */
object LutStore {
    private const val PREFS = "north_luts"
    private const val KEY = "items"
    private const val MAX_BYTES = 4 * 1024 * 1024   // total, across all imports
    private const val MAX_ONE = 2 * 1024 * 1024

    data class Entry(val id: String, val name: String, val text: String)

    fun load(context: Context): List<Entry> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Entry(o.getString("id"), o.getString("name"), o.getString("text"))
        }
    }.getOrDefault(emptyList())

    fun save(context: Context, items: List<Entry>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("text", it.text)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString()).apply()
    }

    /** Adds (or replaces) an import and returns the parsed LUT, so the caller need not re-parse. */
    fun add(context: Context, name: String, text: String): Lut {
        require(text.length <= MAX_ONE) { "LUT file is too large" }
        val id = uniqueId(context, name)
        val existing = load(context).filterNot { it.name == name }
        val kept = ArrayList<Entry>()
        var budget = MAX_BYTES
        // Keep the newest imports first when trimming, so old ones fall off the end.
        for (e in listOf(Entry(id, name, text)) + existing.reversed()) {
            if (e.text.length > budget) continue
            kept += e
            budget -= e.text.length
        }
        save(context, kept)
        return Lut.parseCube(id, name, text)
    }

    fun remove(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
    }

    private fun uniqueId(context: Context, name: String): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "lut" }
        val taken = load(context).map { it.id }.toSet()
        var candidate = "user_$slug"
        var n = 2
        while (candidate in taken || builtInIds.contains(candidate)) candidate = "user_${slug}_$n".also { n++ }
        return candidate
    }

    private val builtInIds by lazy { Luts.builtIn.map { it.id }.toSet() }

    /**
     * Parses every stored import into [Luts] so the pipeline can find them by id.
     * A corrupt entry is skipped rather than taking the whole library down.
     */
    fun refresh(context: Context) {
        Luts.setImported(load(context).mapNotNull { e ->
            runCatching { Lut.parseCube(e.id, e.name, e.text) }.getOrNull()
        })
    }

    fun imported(context: Context): List<Lut> = load(context).mapNotNull {
        runCatching { Lut.parseCube(it.id, it.name, it.text) }.getOrNull()
    }
}
