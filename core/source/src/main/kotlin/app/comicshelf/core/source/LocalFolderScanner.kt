package app.comicshelf.core.source

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/** Um ficheiro candidato a comic numa fonte. [path] identifica-o dentro da fonte (no SAF: o documentId). */
data class RemoteFile(
    val path: String,
    val name: String,
    /** Nome da pasta onde está. */
    val folder: String,
    val size: Long,
    val modified: Long,
    /** Identificador da pasta onde está (estável dentro da fonte). */
    val folderId: String = "",
    /** Está solto na raiz da fonte (não numa subpasta). */
    val inRoot: Boolean = false,
)

/**
 * Percorre uma pasta escolhida pelo utilizador (SAF) consultando o `DocumentsContract` diretamente:
 * o `DocumentFile` é muito lento em pastas grandes. Só lê; nunca altera nada.
 */
object LocalFolderScanner {
    /** Extensões candidatas. O formato real decide-se depois pelos primeiros bytes. */
    private val comicExtensions = setOf("cbz", "cbr", "cbt", "cb7", "zip", "rar", "tar", "7z", "pdf")

    private val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
    )

    fun hasAccess(context: Context, treeUri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission }

    fun displayName(context: Context, treeUri: Uri): String {
        val doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        return context.contentResolver.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: treeUri.lastPathSegment.orEmpty()
    }

    fun documentUri(treeUri: Uri, path: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, path)

    fun scan(context: Context, treeUri: Uri): List<RemoteFile> {
        val resolver = context.contentResolver
        val result = mutableListOf<RemoteFile>()
        val pending = ArrayDeque<Pair<String, String>>()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        pending += rootId to displayName(context, treeUri)
        while (pending.isNotEmpty()) {
            val (parentId, parentName) = pending.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            resolver.query(children, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".") || name == "__MACOSX") continue
                    val mime = c.getString(2)
                    if (mime == Document.MIME_TYPE_DIR) {
                        pending += id to name
                    } else if (name.substringAfterLast('.', "").lowercase() in comicExtensions) {
                        result += RemoteFile(
                            path = id,
                            name = name,
                            folder = parentName,
                            size = if (c.isNull(3)) -1 else c.getLong(3),
                            modified = if (c.isNull(4)) 0 else c.getLong(4),
                            folderId = parentId,
                            inRoot = parentId == rootId,
                        )
                    }
                }
            }
        }
        return result
    }
}
