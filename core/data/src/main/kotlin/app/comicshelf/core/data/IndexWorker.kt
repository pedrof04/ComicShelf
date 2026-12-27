package app.comicshelf.core.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.comicshelf.core.model.ErrorLog

/** Indexação em segundo plano. Se for interrompida, a próxima continua: o que já está feito é saltado. */
class IndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            ComicShelfData.get(applicationContext).library.indexer.run(inputData.getBoolean(KEY_FORCE, false)) { done, total ->
                setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorLog.record("Indexação", e)
            Result.failure()
        }
    }

    companion object {
        const val NAME = "index-library"
        const val KEY_FORCE = "force"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
    }
}
