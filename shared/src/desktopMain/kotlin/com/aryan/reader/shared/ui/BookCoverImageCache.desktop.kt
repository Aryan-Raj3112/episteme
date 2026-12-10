package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File

internal actual fun bookCoverFileStamp(path: String): String? {
    val file = File(path)
    if (!file.isFile) return null
    return "${file.length()}:${file.lastModified()}"
}

internal actual fun decodeBookCoverBitmap(
    path: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap? {
    val bytes = runCatching { File(path).readBytes() }.getOrNull() ?: return null
    return decodeBookCoverBytesWithSkia(bytes, targetWidthPx, targetHeightPx)
}
