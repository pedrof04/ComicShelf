package app.comicshelf.core.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Coleção afixada no topo da biblioteca. O [name] serve para a voltar a encontrar se a [key] mudar
 * (por exemplo, quando a pasta passa do tablet para a NAS).
 */
data class PinnedShelf(val key: String, val name: String)

/** Coleções afixadas, pela ordem em que foram afixadas. */
class PinnedShelves internal constructor(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val _pins = MutableStateFlow(load())
    val pins: StateFlow<List<PinnedShelf>> = _pins.asStateFlow()

    fun set(pins: List<PinnedShelf>) {
        val json = JSONArray(pins.map { JSONObject().put("key", it.key).put("name", it.name) })
        prefs.edit().putString("pinnedShelves", json.toString()).apply()
        _pins.value = pins
    }

    private fun load(): List<PinnedShelf> = runCatching {
        val json = JSONArray(prefs.getString("pinnedShelves", "[]"))
        List(json.length()) { i -> json.getJSONObject(i).let { PinnedShelf(it.getString("key"), it.getString("name")) } }
    }.getOrDefault(emptyList())
}
