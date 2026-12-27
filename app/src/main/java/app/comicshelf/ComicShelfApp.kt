package app.comicshelf

import android.app.Application
import app.comicshelf.core.model.ErrorLog
import java.io.File

class ComicShelfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ErrorLog.init(File(filesDir, "logs"))
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            ErrorLog.record("Falha não tratada em ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }
}
