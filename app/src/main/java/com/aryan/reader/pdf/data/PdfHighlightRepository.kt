// PdfHighlightRepository.kt
package com.aryan.reader.pdf.data

import android.content.Context
import com.aryan.reader.data.AndroidBookArtifactPaths
import com.aryan.reader.logCloudAnnotationSyncTrace
import com.aryan.reader.data.writeJsonAtomically
import com.aryan.reader.data.withSidecarIoLock
import com.aryan.reader.pdf.PdfUserHighlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

class PdfHighlightRepository(private val context: Context) {

    fun getFileForSync(bookId: String): File {
        val dir = File(context.filesDir, "pdf_highlights")
        if (!dir.exists()) dir.mkdirs()
        // Length-bounded: raw titles can exceed the 255-byte filename limit.
        val name = AndroidBookArtifactPaths.sidecarName(
            prefix = "highlights_",
            sanitizedId = bookId.replace("/", "_"),
            stableKey = bookId,
        )
        return File(dir, name)
    }

    suspend fun saveHighlights(bookId: String, highlights: List<PdfUserHighlight>) {
        withContext(Dispatchers.IO) {
            try {
                val file = getFileForSync(bookId)
                file.withSidecarIoLock {
                    if (highlights.isEmpty()) {
                        if (file.exists()) file.delete()
                        return@withSidecarIoLock
                    }
                    val json = HighlightSerializer.toJson(highlights)
                    if (file.exists() && file.readText() == json) {
                        logCloudAnnotationSyncTrace {
                            "android.repository.save_highlights_noop book=$bookId count=${highlights.size} " +
                                "bytes=${file.length()} ts=${file.lastModified()}"
                        }
                        return@withSidecarIoLock
                    }
                    file.writeJsonAtomically(json)
                    logCloudAnnotationSyncTrace {
                        "android.repository.save_highlights book=$bookId count=${highlights.size} " +
                            "bytes=${file.length()} ts=${file.lastModified()}"
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to save local highlights")
                throw e
            }
        }
    }

    suspend fun loadHighlights(bookId: String): List<PdfUserHighlight> {
        return withContext(Dispatchers.IO) {
            try {
                val file = getFileForSync(bookId)
                // Read under the sidecar lock: a reader landing between the
                // writer's backup rotation and staging install would otherwise
                // see no destination and return empty state that a later save
                // persists as a wipe.
                val deletedIds = PdfAnnotationDeletionStore.read(context, bookId).keys
                file.withSidecarIoLock {
                    if (file.exists()) {
                        val highlights = HighlightSerializer.fromJson(file.readText())
                        if (deletedIds.isEmpty()) highlights else highlights.filterNot { it.id in deletedIds }
                    } else {
                        emptyList()
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to load local highlights")
                emptyList()
            }
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "pdf_highlights")
        if (dir.exists()) dir.deleteRecursively()
    }
}
