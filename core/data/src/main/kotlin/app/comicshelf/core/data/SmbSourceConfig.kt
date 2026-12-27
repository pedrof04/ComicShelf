package app.comicshelf.core.data

import app.comicshelf.core.model.SmbAddress
import app.comicshelf.core.source.SmbParams
import org.json.JSONObject

/** Configuração de uma fonte SMB, guardada em JSON. A palavra-passe vai só cifrada ([SecretStore]). */
internal data class SmbSourceConfig(
    val host: String,
    val share: String,
    val path: String,
    val username: String,
    val domain: String,
    val encryptedPassword: String?,
) {
    fun toJson(): String = JSONObject()
        .put("host", host).put("share", share).put("path", path)
        .put("username", username).put("domain", domain)
        .put("password", encryptedPassword ?: JSONObject.NULL)
        .toString()

    fun toParams(): SmbParams = SmbParams(
        host = host,
        share = share,
        path = path,
        username = username,
        password = encryptedPassword?.let(SecretStore::decrypt) ?: CharArray(0),
        domain = domain,
    )

    companion object {
        fun fromJson(json: String): SmbSourceConfig {
            val o = JSONObject(json)
            return SmbSourceConfig(
                host = o.getString("host"),
                share = o.getString("share"),
                path = o.optString("path"),
                username = o.optString("username"),
                domain = o.optString("domain"),
                encryptedPassword = if (o.isNull("password")) null else o.getString("password"),
            )
        }

        fun from(params: SmbParams) = SmbAddress.parse(params.host, params.share, params.path).let { a ->
          SmbSourceConfig(
            host = if (a.port != null) "${a.host}:${a.port}" else a.host,
            share = a.share,
            path = a.path,
            username = params.username.trim(),
            domain = params.domain.trim(),
            encryptedPassword = params.password.takeIf { it.isNotEmpty() }?.let(SecretStore::encrypt),
          )
        }
    }
}
