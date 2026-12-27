package app.comicshelf.core.archive

import android.content.Context
import java.io.File

/**
 * Cache das páginas extraídas de CBR/CB7/CBT (uma pasta por comic, em `cacheDir/pages`).
 * Guarda os comics abertos mais recentemente até ao limite; apaga primeiro os abertos há mais tempo.
 */
object PageCache {
    const val DEFAULT_LIMIT = 2L * 1024 * 1024 * 1024

    private fun prefs(context: Context) = context.getSharedPreferences("cache", Context.MODE_PRIVATE)

    fun limitBytes(context: Context): Long = prefs(context).getLong("pagesLimitBytes", DEFAULT_LIMIT)

    fun setLimitBytes(context: Context, bytes: Long) {
        prefs(context).edit().putLong("pagesLimitBytes", bytes).apply()
        trim(context)
    }

    fun root(context: Context) = File(context.cacheDir, "pages")

    fun usageBytes(context: Context): Long = root(context).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** Pastas de comics abertos (com contagem): nunca se apagam enquanto estão a ser lidas. */
    private val inUse = HashMap<String, Int>()

    /** Apaga tudo menos os comics abertos. */
    @Synchronized
    fun clear(context: Context) {
        root(context).listFiles()?.filter { it.name !in inUse }?.forEach { it.deleteRecursively() }
    }

    /** Aplica o limite agora. */
    @Synchronized
    fun trim(context: Context) = trim(root(context), limitBytes(context), inUse.keys)

    /** Pasta de um comic que vai ser aberto; fica protegida até [release]. */
    @Synchronized
    internal fun acquire(context: Context, key: String): File {
        inUse[key] = (inUse[key] ?: 0) + 1
        val dir = File(root(context), key).apply { mkdirs() }
        dir.setLastModified(System.currentTimeMillis())
        trim(context)
        return dir
    }

    /** O comic fechou: deixa de estar protegido e volta a aplicar-se o limite. */
    @Synchronized
    internal fun release(context: Context, key: String) {
        val left = (inUse[key] ?: 0) - 1
        if (left > 0) inUse[key] = left else inUse.remove(key)
        trim(context)
    }

    /** Apaga as pastas usadas há mais tempo até caber em [limit]; nunca as que estão em [keep]. */
    internal fun trim(root: File, limit: Long, keep: Set<String>) {
        val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        val sizes = dirs.associateWith { d -> d.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }
        var total = sizes.values.sum()
        for (d in dirs.filter { it.name !in keep }.sortedBy { it.lastModified() }) {
            if (total <= limit) break
            if (d.deleteRecursively()) total -= sizes.getValue(d)
        }
    }
}
