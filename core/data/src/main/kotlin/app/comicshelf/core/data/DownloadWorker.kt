package app.comicshelf.core.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.comicshelf.core.model.ErrorLog

/** Transfere da NAS em segundo plano ("Transferir" e "Transferir coleção"). As cópias ficam fixadas. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val fingerprints = inputData.getStringArray(KEY_FINGERPRINTS).orEmpty()
        val downloads = ComicShelfData.get(applicationContext).library.downloads
        var failed = 0
        fingerprints.forEachIndexed { i, fp ->
            setProgress(workDataOf(KEY_DONE to i, KEY_TOTAL to fingerprints.size))
            try {
                downloads.download(fp)
                downloads.setPinned(fp, true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                ErrorLog.record("Transferir", e)
            }
        }
        return if (failed == 0) Result.success() else Result.failure(workDataOf(KEY_FAILED to failed))
    }

    companion object {
        const val NAME = "downloads"
        const val KEY_FINGERPRINTS = "fingerprints"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_FAILED = "failed"
    }
}
