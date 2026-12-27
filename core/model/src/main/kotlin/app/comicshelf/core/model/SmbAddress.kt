package app.comicshelf.core.model

/**
 * Endereço de uma partilha SMB já separado. Aceita o que as pessoas costumam colar no campo do endereço:
 * `100.64.0.1`, `smb://servidor/partilha/pasta`, `\\servidor\partilha\pasta`, `servidor:445`.
 * Partilha e pasta escritas nos campos próprios têm prioridade sobre as que vierem no endereço.
 */
data class SmbAddress(val host: String, val port: Int?, val share: String, val path: String) {
    companion object {
        fun parse(hostField: String, shareField: String = "", pathField: String = ""): SmbAddress {
            var rest = hostField.trim()
            rest = rest.replace(Regex("^(smb|cifs)://", RegexOption.IGNORE_CASE), "")
            rest = rest.replace('\\', '/').trimStart('/')
            val parts = rest.split('/').filter { it.isNotBlank() }
            var host = parts.firstOrNull().orEmpty()
            // Utilizador colado no endereço (smb://user@host): ignora-se aqui; vai no campo próprio.
            host = host.substringAfterLast('@')
            var port: Int? = null
            // host:porta (não confundir com IPv6, que tem vários ':').
            if (host.count { it == ':' } == 1) {
                host.substringAfter(':').toIntOrNull()?.let { port = it }
                host = host.substringBefore(':')
            }
            host = host.removePrefix("[").removeSuffix("]")

            val shareParts = shareField.trim().replace('\\', '/').split('/').filter { it.isNotBlank() }
            val share = shareParts.firstOrNull() ?: parts.getOrNull(1).orEmpty()
            val pathFromShare = shareParts.drop(1)
            val pathFromHost = if (shareParts.isEmpty()) parts.drop(2) else emptyList()
            val explicitPath = pathField.trim().replace('\\', '/').split('/').filter { it.isNotBlank() }
            val path = explicitPath.ifEmpty { pathFromShare.ifEmpty { pathFromHost } }.joinToString("/")
            return SmbAddress(host, port, share, path)
        }
    }
}
