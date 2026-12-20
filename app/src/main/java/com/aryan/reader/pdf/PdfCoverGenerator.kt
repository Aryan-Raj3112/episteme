/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import timber.log.Timber
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.net.URLDecoder

private const val TAG = "PdfCoverGenerator"

class PdfCoverGenerator(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Generates a Bitmap cover for the first page of a PDF.
     * This function is safe to call from any thread and performs its work on Dispatchers.IO.
     *
     * @param pdfUri The Uri of the PDF file.
     * @param targetHeight The desired height of the output Bitmap. Width is scaled proportionally.
     * @return A Bitmap of the first page, or null if an error occurs.
     */
    suspend fun generateCover(pdfUri: Uri, targetHeight: Int = 1200): Bitmap? {
        return withContext(Dispatchers.IO) {
            try {
                openFileDescriptor(pdfUri).use { pfd ->
                    if (pfd == null) {
                        Timber.e("Failed to open ParcelFileDescriptor for URI: $pdfUri")
                        null
                    } else {
                        PdfiumEngineProvider.withPdfiumBackground {
                            PdfiumCoreProvider.core.newDocument(pfd).use { doc ->
                                if (doc.getPageCount() == 0) {
                                    Timber.w("PDF has no pages, cannot generate cover: $pdfUri")
                                    return@withPdfiumBackground null
                                }
                                doc.openPage(0)?.use { page ->
                                    val originalWidth = page.getPageWidthPoint()
                                    val originalHeight = page.getPageHeightPoint()
                                    if (originalWidth <= 0 || originalHeight <= 0) {
                                        Timber.e("Invalid page dimensions for cover: $pdfUri")
                                        return@withPdfiumBackground null
                                    }

                                    val aspectRatio = originalWidth.toFloat() / originalHeight.toFloat()
                                    val targetWidth = (targetHeight * aspectRatio).toInt()

                                    if (targetWidth <= 0) {
                                        Timber.e("Calculated invalid bitmap width for cover: $targetWidth")
                                        return@withPdfiumBackground null
                                    }

                                    val bitmap = createBitmap(targetWidth, targetHeight)
                                    page.renderPageBitmap(
                                        bitmap = bitmap,
                                        startX = 0, startY = 0,
                                        drawSizeX = targetWidth, drawSizeY = targetHeight,
                                        renderAnnot = false
                                    )
                                    bitmap
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error generating PDF cover for URI: $pdfUri")
                null
            }
        }
    }

    private fun openFileDescriptor(uri: Uri): ParcelFileDescriptor? {
        return if (uri.scheme.equals("file", ignoreCase = true)) {
            fileFromUri(uri)?.takeIf(File::isFile)?.let {
                ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        } else {
            appContext.contentResolver.openFileDescriptor(uri, "r")
        }
    }

    private fun fileFromUri(uri: Uri): File? {
        if (!uri.scheme.equals("file", ignoreCase = true)) return null
        runCatching { File(URI(uri.toString())) }.getOrNull()?.let { return it }
        uri.path?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val rawPath = uri.toString().removePrefix("file:").takeIf { it.isNotBlank() } ?: return null
        val normalizedPath = when {
            rawPath.startsWith("///") -> rawPath.drop(3)
            rawPath.length > 2 && rawPath[0] == '/' && rawPath[2] == ':' -> rawPath.drop(1)
            else -> rawPath
        }
        return runCatching {
            File(URLDecoder.decode(normalizedPath, Charsets.UTF_8.name()))
        }.getOrNull()
    }
}
