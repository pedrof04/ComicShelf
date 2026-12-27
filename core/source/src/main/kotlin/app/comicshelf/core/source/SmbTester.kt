package app.comicshelf.core.source

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Dados de uma partilha SMB. A palavra-passe nunca vai para logs nem para `toString()`. */
class SmbParams(
    val host: String,
    val share: String,
    val path: String,
    val username: String,
    val password: CharArray,
    val domain: String = "",
) {
    override fun toString() = "SmbParams(host=$host, share=$share, path=$path, user=$username)"
}

sealed interface ConnectionResult {
    /** Ligação aceite; [sample] são alguns nomes da pasta, [total] o número de entradas. */
    data class Ok(val sample: List<String>, val total: Int, val millis: Long) : ConnectionResult

    data class Failed(val kind: Kind, val detail: String) : ConnectionResult

    enum class Kind { HOST_NOT_FOUND, TIMEOUT, AUTH_REFUSED, SHARE_NOT_FOUND, PATH_NOT_FOUND, LOCAL_NETWORK_BLOCKED, OTHER }
}

/**
 * Teste de ligação SMB2/SMB3 só de leitura (Fase 0). Usa o [BCSecurityProvider] do smbj, que chama o
 * BouncyCastle da própria biblioteca diretamente, sem o registar como provider JCE: evita o conflito
 * com o BouncyCastle interno do Android.
 */
object SmbTester {
    /** Liga, autentica e lista a pasta base. Nunca escreve nada na NAS. */
    suspend fun test(params: SmbParams): ConnectionResult = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        try {
            SmbSession.open(params).use { session ->
                val names = session.listBase()
                ConnectionResult.Ok(names.take(8), names.size, (System.nanoTime() - start) / 1_000_000)
            }
        } catch (e: Exception) {
            SmbErrors.classify(e)
        }
    }
}

object SmbErrors {
    fun classify(e: Throwable): ConnectionResult.Failed {
        var t: Throwable? = e
        while (t != null) {
            when (t) {
                is UnknownHostException -> return failed(ConnectionResult.Kind.HOST_NOT_FOUND, t)
                is NoRouteToHostException, is ConnectException -> return failed(ConnectionResult.Kind.HOST_NOT_FOUND, t)
                is SocketTimeoutException -> return failed(ConnectionResult.Kind.TIMEOUT, t)
                is SecurityException -> return failed(ConnectionResult.Kind.LOCAL_NETWORK_BLOCKED, t)
                is SMBApiException -> return failed(
                    when (t.status) {
                        NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_ACCESS_DENIED,
                        NtStatus.STATUS_ACCOUNT_DISABLED,
                        -> ConnectionResult.Kind.AUTH_REFUSED
                        NtStatus.STATUS_BAD_NETWORK_NAME -> ConnectionResult.Kind.SHARE_NOT_FOUND
                        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
                        -> ConnectionResult.Kind.PATH_NOT_FOUND
                        else -> ConnectionResult.Kind.OTHER
                    },
                    t,
                )
            }
            t = t.cause
        }
        return failed(ConnectionResult.Kind.OTHER, e)
    }

    private fun failed(kind: ConnectionResult.Kind, t: Throwable) =
        ConnectionResult.Failed(kind, "${t.javaClass.simpleName}: ${t.message.orEmpty()}")
}
