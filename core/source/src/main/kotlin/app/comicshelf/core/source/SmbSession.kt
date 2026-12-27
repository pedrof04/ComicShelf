package app.comicshelf.core.source

import app.comicshelf.core.model.SmbAddress
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.NonWritableChannelException
import java.nio.channels.SeekableByteChannel
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Ligação aberta a uma partilha SMB. **Só leitura**: todos os ficheiros abrem com GENERIC_READ e
 * FILE_OPEN; não há nenhum método que escreva, mova ou apague na NAS.
 */
class SmbSession private constructor(
    private val client: SMBClient,
    private val connection: Connection,
    private val session: Session,
    private val share: DiskShare,
    private val basePath: String,
) : Closeable {

    /** Lista recursivamente os comics a partir da pasta base. Caminhos relativos à partilha, com "\". */
    fun scan(): List<RemoteFile> {
        val result = mutableListOf<RemoteFile>()
        val pending = ArrayDeque<String>()
        pending += basePath
        while (pending.isNotEmpty()) {
            val dir = pending.removeLast()
            val dirName = dir.substringAfterLast('\\').ifEmpty { share.smbPath.shareName }
            for (info in share.list(dir)) {
                val name = info.fileName
                if (name == "." || name == ".." || name.startsWith(".") || name == "__MACOSX") continue
                val path = if (dir.isEmpty()) name else "$dir\\$name"
                val isDir = info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                if (isDir) {
                    pending += path
                } else if (name.substringAfterLast('.', "").lowercase() in COMIC_EXTENSIONS) {
                    result += RemoteFile(
                        path = path,
                        name = name,
                        folder = dirName,
                        size = info.endOfFile,
                        modified = info.lastWriteTime.toEpochMillis(),
                        folderId = dir,
                        inRoot = dir == basePath,
                    )
                }
            }
        }
        return result
    }

    /** Nomes na pasta base (sem descer às subpastas): para o teste de ligação ser rápido. */
    fun listBase(): List<String> =
        share.list(basePath).map { it.fileName }.filter { it != "." && it != ".." && !it.startsWith(".") }

    /** Canal só de leitura com acesso direto (para ler uma página de um CBZ sem transferir tudo). */
    fun openChannel(path: String): SeekableByteChannel = SmbReadChannel(openRead(path))

    /** Copia o ficheiro para [out], informando os bytes copiados. */
    fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit) {
        openRead(path).use { file ->
            val buffer = ByteArray(BUFFER)
            var offset = 0L
            while (true) {
                val n = file.read(buffer, offset)
                if (n <= 0) break
                out.write(buffer, 0, n)
                offset += n
                onProgress(offset)
            }
        }
    }

    private fun openRead(path: String): File = share.openFile(
        path,
        EnumSet.of(AccessMask.GENERIC_READ),
        null,
        SMB2ShareAccess.ALL,
        SMB2CreateDisposition.FILE_OPEN,
        null,
    )

    override fun close() {
        runCatching { share.close() }
        runCatching { session.close() }
        runCatching { connection.close() }
        runCatching { client.close() }
    }

    companion object {
        private const val BUFFER = 256 * 1024
        private val COMIC_EXTENSIONS = setOf("cbz", "cbr", "cbt", "cb7", "zip", "rar", "tar", "7z", "pdf")

        /** Liga e autentica. Lança exceção em caso de erro (ver [SmbErrors.classify]). */
        fun open(params: SmbParams): SmbSession {
            val config = SmbConfig.builder()
                .withTimeout(20, TimeUnit.SECONDS)
                .withSoTimeout(20, TimeUnit.SECONDS)
                // BouncyCastle da própria biblioteca, chamado diretamente: não colide com o do Android.
                .withSecurityProvider(BCSecurityProvider())
                // Anuncia encriptação SMB3: um Samba com "server smb encrypt = required" recusa (ACCESS_DENIED)
                // clientes que não a anunciem. Com servidores sem encriptação a sessão segue sem ela.
                .withEncryptData(true)
                .build()
            val client = SMBClient(config)
            try {
                val address = SmbAddress.parse(params.host, params.share, params.path)
                val connection = address.port?.let { client.connect(address.host, it) } ?: client.connect(address.host)
                val auth = if (params.username.isBlank()) {
                    AuthenticationContext.anonymous()
                } else {
                    AuthenticationContext(params.username.trim(), params.password, params.domain.trim().ifBlank { null })
                }
                val session = try {
                    connection.authenticate(auth)
                } catch (e: SMBApiException) {
                    // Para o registo de erros: versão SMB e capacidades do servidor (sem credenciais).
                    val dialect = runCatching { connection.negotiatedProtocol.dialect.toString() }.getOrDefault("?")
                    val enc = runCatching { connection.connectionContext.supportsEncryption().toString() }.getOrDefault("?")
                    throw SMBApiException(e.statusCode, e.failedCommand, "${e.message} [dialeto $dialect; encriptação $enc]", e)
                }
                val share = session.connectShare(address.share) as? DiskShare
                    ?: throw IOException("A partilha não é uma pasta de disco")
                val base = address.path.replace('/', '\\')
                return SmbSession(client, connection, session, share, base)
            } catch (e: Exception) {
                runCatching { client.close() }
                throw e
            }
        }
    }
}

private class SmbReadChannel(private val file: File) : SeekableByteChannel {
    private var pos = 0L
    private val length = file.fileInformation.standardInformation.endOfFile
    private var open = true

    override fun read(dst: ByteBuffer): Int {
        if (pos >= length) return -1
        val want = minOf(dst.remaining().toLong(), length - pos).toInt()
        if (want == 0) return 0
        val buffer = ByteArray(want)
        val n = file.read(buffer, pos, 0, want)
        if (n <= 0) return -1
        dst.put(buffer, 0, n)
        pos += n
        return n
    }

    override fun write(src: ByteBuffer): Int = throw NonWritableChannelException()
    override fun position(): Long = pos
    override fun position(newPosition: Long): SeekableByteChannel = apply { pos = newPosition }
    override fun size(): Long = length
    override fun truncate(size: Long): SeekableByteChannel = throw NonWritableChannelException()
    override fun isOpen(): Boolean = open
    override fun close() { open = false; runCatching { file.close() } }
}
