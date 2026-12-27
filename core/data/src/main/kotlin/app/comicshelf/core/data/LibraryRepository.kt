package app.comicshelf.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.comicshelf.core.library.IssueNumber
import app.comicshelf.core.source.ConnectionResult
import app.comicshelf.core.source.LocalFolderScanner
import app.comicshelf.core.source.SmbParams
import app.comicshelf.core.source.SmbTester
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Estado da indexação em curso (null = parada). */
data class IndexState(val done: Int, val total: Int)

/** Estado de uma fonte no menu de ligações. */
sealed interface SourceStatus {
    data object Connected : SourceStatus
    data object Offline : SourceStatus
    data class Error(val kind: ConnectionResult.Kind) : SourceStatus
    /** A palavra-passe guardada não se consegue decifrar (ex.: dados restaurados noutro aparelho). */
    data object PasswordLost : SourceStatus
}

class LibraryRepository internal constructor(
    private val context: Context,
    private val dao: LibraryDao,
    private val progress: ProgressRepository,
) {
    internal val indexer = LibraryIndexer(context, dao, progress)
    val downloads = Downloads(context, dao)

    fun sources(): Flow<List<SourceEntity>> = dao.sources()

    fun rows(): Flow<List<LibraryRow>> = dao.library()

    fun hasAccess(source: SourceEntity): Boolean =
        source.type != TYPE_LOCAL || LocalFolderScanner.hasAccess(context, Uri.parse(source.config))

    /** Para a NAS faz um teste de ligação real (só leitura). */
    suspend fun status(source: SourceEntity): SourceStatus {
        if (source.type == TYPE_LOCAL) {
            return if (hasAccess(source)) SourceStatus.Connected else SourceStatus.Error(ConnectionResult.Kind.OTHER)
        }
        val params = runCatching { SmbSourceConfig.fromJson(source.config).toParams() }.getOrNull()
            ?: return SourceStatus.PasswordLost
        return when (val r = SmbTester.test(params)) {
            is ConnectionResult.Ok -> SourceStatus.Connected
            is ConnectionResult.Failed -> when (r.kind) {
                ConnectionResult.Kind.HOST_NOT_FOUND, ConnectionResult.Kind.TIMEOUT -> SourceStatus.Offline
                else -> SourceStatus.Error(r.kind)
            }
        }
    }

    /** Guarda a NAS (palavra-passe cifrada com o Keystore) e indexa-a. */
    suspend fun addSmbSource(name: String, params: SmbParams) {
        val config = SmbSourceConfig.from(params)
        dao.insertSource(
            SourceEntity(
                type = TYPE_SMB,
                name = name.trim().ifBlank { "${config.host}/${config.share}" },
                config = config.toJson(),
                addedAt = System.currentTimeMillis(),
            ),
        )
        startIndexing()
    }

    /**
     * Uri para abrir o comic sem rede, se existir: pasta do tablet primeiro, depois a cópia transferida.
     * Null = só existe na NAS (é preciso [Downloads.download]).
     */
    suspend fun readableUri(row: LibraryRow): Uri? {
        val tree = dao.localTree(row.fingerprint)
        val path = dao.localPath(row.fingerprint)
        if (tree != null && path != null) return LocalFolderScanner.documentUri(Uri.parse(tree), path)
        return downloads.localCopy(row.fingerprint)?.let { downloads.touch(row.fingerprint); Uri.fromFile(it) }
    }

    fun coverFile(fingerprint: String): File = coverFile(context, fingerprint)

    /** Guarda o acesso à pasta escolhida (só leitura) e indexa-a. */
    suspend fun addLocalFolder(treeUri: Uri) {
        context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val name = runCatching { LocalFolderScanner.displayName(context, treeUri) }.getOrDefault(treeUri.toString())
        dao.insertSource(SourceEntity(type = TYPE_LOCAL, name = name, config = treeUri.toString(), addedAt = System.currentTimeMillis()))
        startIndexing()
    }

    /** Esquece a fonte. Nunca apaga ficheiros, progresso nem correções. */
    suspend fun removeSource(source: SourceEntity) {
        dao.deleteLocationsOf(source.id)
        dao.deleteSource(source.id)
        // Cópias transferidas de comics que deixaram de existir em qualquer fonte (só cópias da app).
        dao.orphanDownloads().forEach { downloads.remove(it) }
        if (source.type == TYPE_LOCAL) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(source.config), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    suspend fun setOverride(fingerprint: String, series: String, number: String?) {
        dao.upsertOverride(
            ManualOverrideEntity(
                fingerprint,
                series.trim(),
                number?.trim()?.ifBlank { null }?.let(IssueNumber::normalize),
                System.currentTimeMillis(),
            ),
        )
    }

    suspend fun clearOverride(fingerprint: String) = dao.deleteOverride(fingerprint)

    suspend fun markRead(fingerprint: String, total: Int) = progress.markRead(fingerprint, total)

    suspend fun markUnread(fingerprint: String) = progress.markUnread(fingerprint)

    /** Indexa em segundo plano (WorkManager). Só lê ficheiros novos ou alterados, salvo [force]. */
    fun startIndexing(force: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<IndexWorker>()
            .setInputData(workDataOf(IndexWorker.KEY_FORCE to force))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(IndexWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Transfere em segundo plano e fixa as cópias (não são apagadas para libertar espaço). */
    fun startDownloads(fingerprints: List<String>) {
        if (fingerprints.isEmpty()) return
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_FINGERPRINTS to fingerprints.toTypedArray()))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(DownloadWorker.NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun cancelDownloads() = WorkManager.getInstance(context).cancelUniqueWork(DownloadWorker.NAME)

    fun downloadState(): Flow<IndexState?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(DownloadWorker.NAME).map { infos ->
            val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
            when {
                running != null -> IndexState(
                    running.progress.getInt(DownloadWorker.KEY_DONE, 0),
                    running.progress.getInt(DownloadWorker.KEY_TOTAL, 0),
                )
                infos.any { it.state == WorkInfo.State.ENQUEUED } -> IndexState(0, 0)
                else -> null
            }
        }

    fun indexState(): Flow<IndexState?> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(IndexWorker.NAME).map { infos ->
            val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
            when {
                running != null -> IndexState(
                    running.progress.getInt(IndexWorker.KEY_DONE, 0),
                    running.progress.getInt(IndexWorker.KEY_TOTAL, 0),
                )
                infos.any { it.state == WorkInfo.State.ENQUEUED } -> IndexState(0, 0)
                else -> null
            }
        }

    companion object {
        const val TYPE_LOCAL = "local"
        const val TYPE_SMB = "smb"

        fun coverFile(context: Context, fingerprint: String): File = File(File(context.filesDir, "covers"), "$fingerprint.jpg")
    }
}
