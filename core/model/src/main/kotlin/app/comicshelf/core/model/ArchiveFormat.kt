package app.comicshelf.core.model

/** Formato real de um arquivo, detetado pelos primeiros bytes (nunca pela extensão). */
enum class ArchiveFormat {
    ZIP, RAR4, RAR5, SEVEN_ZIP, TAR, PDF, UNKNOWN;

    companion object {
        /** Quantos bytes iniciais são precisos para [detect] (o TAR tem a assinatura no byte 257). */
        const val HEADER_SIZE = 512

        fun detect(header: ByteArray): ArchiveFormat {
            fun startsWith(vararg sig: Int, offset: Int = 0): Boolean =
                header.size >= offset + sig.size &&
                    sig.indices.all { header[offset + it] == sig[it].toByte() }

            return when {
                // PK\3\4 (normal), PK\5\6 (vazio), PK\7\8 (spanned)
                startsWith(0x50, 0x4B, 0x03, 0x04) ||
                    startsWith(0x50, 0x4B, 0x05, 0x06) ||
                    startsWith(0x50, 0x4B, 0x07, 0x08) -> ZIP
                startsWith(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00) -> RAR5
                startsWith(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00) -> RAR4
                startsWith(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> SEVEN_ZIP
                startsWith(0x25, 0x50, 0x44, 0x46) -> PDF
                startsWith(0x75, 0x73, 0x74, 0x61, 0x72, offset = 257) -> TAR
                else -> UNKNOWN
            }
        }
    }
}
