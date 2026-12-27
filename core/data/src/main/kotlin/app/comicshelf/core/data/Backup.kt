package app.comicshelf.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

/** Resultado de uma importação: quantos registos entraram ou foram atualizados, e quantos se mantiveram. */
data class ImportResult(val progressApplied: Int, val progressKept: Int, val overridesApplied: Int, val overridesKept: Int)

class BackupFormatException(message: String) : Exception(message)

/**
 * Exporta e importa o progresso de leitura e as correções manuais num JSON com versão.
 * Tudo se liga pelo fingerprint (conteúdo do ficheiro), por isso serve noutro aparelho ou depois de reinstalar.
 * Não leva fontes, palavras-passe, capas nem comics.
 */
class Backup internal constructor(
    private val progressDao: ProgressDao,
    private val libraryDao: LibraryDao,
    private val deviceId: String,
) {
    suspend fun export(out: OutputStream): Int = withContext(Dispatchers.IO) {
        val progress = progressDao.all()
        val overrides = libraryDao.allOverrides()
        val json = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("deviceId", deviceId)
            .put(
                "progress",
                JSONArray(
                    progress.map {
                        JSONObject().put("fingerprint", it.fingerprint).put("page", it.page).put("total", it.total)
                            .put("finished", it.finished).put("updatedAt", it.updatedAt).put("deviceId", it.deviceId)
                    },
                ),
            )
            .put(
                "overrides",
                JSONArray(
                    overrides.map {
                        JSONObject().put("fingerprint", it.fingerprint).put("series", it.series)
                            .put("number", it.number ?: JSONObject.NULL).put("updatedAt", it.updatedAt)
                    },
                ),
            )
        out.writer(Charsets.UTF_8).use { it.write(json.toString(2)) }
        progress.size + overrides.size
    }

    suspend fun import(input: InputStream): ImportResult = withContext(Dispatchers.IO) {
        val json = try {
            JSONObject(input.reader(Charsets.UTF_8).use { it.readText() })
        } catch (e: Exception) {
            throw BackupFormatException("Não é um ficheiro JSON válido")
        }
        if (json.optString("format") != FORMAT) throw BackupFormatException("Não é uma cópia do ComicShelf")
        if (json.optInt("version") > VERSION) throw BackupFormatException("Cópia de uma versão mais recente da app")

        val incomingProgress = json.optJSONArray("progress").objects().map {
            ProgressEntity(
                fingerprint = it.getString("fingerprint"),
                page = it.getInt("page"),
                total = it.getInt("total"),
                finished = it.getBoolean("finished"),
                updatedAt = it.getLong("updatedAt"),
                deviceId = it.optString("deviceId"),
            )
        }
        val incomingOverrides = json.optJSONArray("overrides").objects().map {
            ManualOverrideEntity(
                fingerprint = it.getString("fingerprint"),
                series = it.getString("series"),
                number = if (it.isNull("number")) null else it.getString("number"),
                updatedAt = it.getLong("updatedAt"),
            )
        }
        val progress = Merge.newest(progressDao.all(), incomingProgress, { it.fingerprint }, { it.updatedAt })
        progress.forEach { progressDao.upsert(it) }
        val overrides = Merge.newest(libraryDao.allOverrides(), incomingOverrides, { it.fingerprint }, { it.updatedAt })
        overrides.forEach { libraryDao.upsertOverride(it) }
        ImportResult(
            progressApplied = progress.size,
            progressKept = incomingProgress.size - progress.size,
            overridesApplied = overrides.size,
            overridesKept = incomingOverrides.size - overrides.size,
        )
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    companion object {
        const val FORMAT = "comicshelf-backup"
        const val VERSION = 1
    }
}

/** Junção por data: de cada chave fica o registo mais recente (o local ganha em caso de empate). */
internal object Merge {
    fun <T> newest(existing: List<T>, incoming: List<T>, key: (T) -> String, updatedAt: (T) -> Long): List<T> {
        val current = existing.associateBy(key)
        val best = LinkedHashMap<String, T>()
        for (item in incoming) {
            val k = key(item)
            val prev = best[k]
            if (prev == null || updatedAt(item) > updatedAt(prev)) best[k] = item
        }
        return best.values.filter { item -> current[key(item)]?.let { updatedAt(item) > updatedAt(it) } ?: true }
    }
}
