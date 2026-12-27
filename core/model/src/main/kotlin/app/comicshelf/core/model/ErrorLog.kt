package app.comicshelf.core.model

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Registo local de falhas, para o utilizador partilhar à mão. Nada é enviado sozinho.
 * Nunca registar palavras-passe: quem chama só passa mensagens e exceções.
 */
object ErrorLog {
    private const val MAX_BYTES = 256 * 1024
    @Volatile private var file: File? = null

    fun init(dir: File) {
        dir.mkdirs()
        file = File(dir, "erros.log")
    }

    fun file(): File? = file

    @Synchronized
    fun record(where: String, error: Throwable?) {
        val f = file ?: return
        runCatching {
            val text = buildString {
                append(Instant.now()).append(" [").append(where).append("]\n")
                if (error != null) {
                    val sw = StringWriter()
                    error.printStackTrace(PrintWriter(sw))
                    append(sw)
                }
                append('\n')
            }
            if (f.exists() && f.length() > MAX_BYTES) {
                // Mantém só a metade mais recente.
                val keep = f.readText().takeLast(MAX_BYTES / 2)
                f.writeText(keep)
            }
            f.appendText(text)
        }
    }
}
