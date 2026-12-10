package com.aryan.reader.shared.reader

/**
 * Percent-decodes an EPUB href. Malformed escapes are kept verbatim instead of throwing, because
 * navigation must degrade to "somewhere sensible" rather than fail on a bad NCX.
 */
internal fun String.percentDecodeMobileEpubPath(): String {
    val bytes = ArrayList<Byte>(length)
    var index = 0
    while (index < length) {
        if (this[index] == '%' && index + 2 < length) {
            val decoded = substring(index + 1, index + 3).toIntOrNull(16)
            if (decoded != null) {
                bytes += decoded.toByte()
                index += 3
                continue
            }
        }
        bytes += this[index].toString().encodeToByteArray().toList()
        index++
    }
    return bytes.toByteArray().decodeToString()
}

/**
 * Canonical resource path: forward slashes, no leading slash, no `.`/`..` segments and no
 * empty segments. Case is preserved; callers that need case-insensitive matching compare
 * the result with [String.equals] instead of lowercasing the path itself.
 */
internal fun String.normalizeMobileEpubPath(): String {
    val parts = ArrayDeque<String>()
    replace('\\', '/').split('/').forEach { part ->
        when (part) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeLast()
            else -> parts.addLast(part)
        }
    }
    return parts.joinToString("/")
}

/**
 * Comparison key for a TOC target path: everything before any fragment or query, percent-decoded
 * and normalized. Case is kept, so an exact match is preferred before a case-insensitive one —
 * EPUB archives are case-sensitive and may hold two documents that differ only by case.
 */
fun mobileEpubTocPathKey(path: String): String =
    path.substringBefore('#')
        .substringBefore('?')
        .percentDecodeMobileEpubPath()
        .normalizeMobileEpubPath()

/** Fragment comparison key. Fragment ids stay case-sensitive, exactly like `getElementById`. */
fun mobileEpubTocFragmentKey(fragmentId: String?): String? =
    fragmentId
        ?.percentDecodeMobileEpubPath()
        ?.trim()
        ?.takeIf(String::isNotEmpty)
