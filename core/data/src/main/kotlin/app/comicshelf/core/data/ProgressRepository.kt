package app.comicshelf.core.data

import app.comicshelf.core.model.ReadingProgress

/** Progresso de leitura, guardado por fingerprint. */
class ProgressRepository internal constructor(
    private val dao: ProgressDao,
    val deviceId: String,
) {
    suspend fun get(fingerprint: String): ReadingProgress? = dao.get(fingerprint)?.let {
        ReadingProgress(it.fingerprint, it.page, it.total, it.finished, it.updatedAt, it.deviceId)
    }

    suspend fun save(fingerprint: String, page: Int, total: Int, finished: Boolean) {
        dao.upsert(ProgressEntity(fingerprint, page, total, finished, System.currentTimeMillis(), deviceId))
    }

    suspend fun markRead(fingerprint: String, total: Int) = save(fingerprint, (total - 1).coerceAtLeast(0), total, true)

    suspend fun markUnread(fingerprint: String) = dao.delete(fingerprint)

    /** O conteúdo mudou (ex.: tags editadas) mas é o mesmo ficheiro: o progresso passa para o novo fingerprint. */
    internal suspend fun transfer(from: String, to: String) {
        if (dao.get(to) != null) return
        val old = dao.get(from) ?: return
        dao.upsert(old.copy(fingerprint = to, updatedAt = System.currentTimeMillis(), deviceId = deviceId))
    }
}
