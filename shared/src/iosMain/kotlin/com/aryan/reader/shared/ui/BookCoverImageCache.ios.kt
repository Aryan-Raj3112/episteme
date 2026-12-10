@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.timeIntervalSince1970
import platform.posix.memcpy

internal actual fun bookCoverFileStamp(path: String): String? {
    val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
        ?: return null
    val size = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: return null
    val modified = (attributes[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970
        ?: return null
    return "$size:$modified"
}

internal actual fun decodeBookCoverBitmap(
    path: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap? {
    val data = NSFileManager.defaultManager.contentsAtPath(path) ?: return null
    val bytes = ByteArray(data.length.toInt())
    if (bytes.isEmpty()) return null
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, bytes.size.convert())
    }
    return decodeBookCoverBytesWithSkia(bytes, targetWidthPx, targetHeightPx)
}