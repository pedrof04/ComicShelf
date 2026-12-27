package app.comicshelf.core.data

import android.content.Context
import java.util.UUID

/** Ponto de acesso único aos dados (uma só base de dados por processo). */
class ComicShelfData private constructor(context: Context) {
    private val db = ComicShelfDatabase.create(context)
    private val device = deviceId(context)
    val progress = ProgressRepository(db.progressDao(), device)
    val library = LibraryRepository(context, db.libraryDao(), progress)
    val backup = Backup(db.progressDao(), db.libraryDao(), device)
    val pinnedShelves = PinnedShelves(context)

    companion object {
        @Volatile private var instance: ComicShelfData? = null

        fun get(context: Context): ComicShelfData =
            instance ?: synchronized(this) { instance ?: ComicShelfData(context.applicationContext).also { instance = it } }

        /** Identificador aleatório deste aparelho, criado uma vez (não identifica a pessoa). */
        private fun deviceId(context: Context): String {
            val prefs = context.getSharedPreferences("device", Context.MODE_PRIVATE)
            prefs.getString("deviceId", null)?.let { return it }
            val id = UUID.randomUUID().toString()
            prefs.edit().putString("deviceId", id).apply()
            return id
        }
    }
}
