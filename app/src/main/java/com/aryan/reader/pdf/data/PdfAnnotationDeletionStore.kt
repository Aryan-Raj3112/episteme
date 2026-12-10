package com.aryan.reader.pdf.data

import android.content.Context
import com.aryan.reader.data.AndroidBookArtifactPaths
import com.aryan.reader.data.withSidecarIoLock
import com.aryan.reader.data.writeJsonAtomically
import com.aryan.reader.shared.pdf.SharedPdfAnnotationSidecarCodec
import java.io.File

/**
 * Shared tombstone store for all PDF annotation kinds.
 *
 * Ink, text boxes and highlights live in separate artifact files, but folder sync merges them as
 * one annotation collection. Keeping the tombstones in one length-bounded file lets every
 * repository record deletions without coupling the repositories to each other.
 */
internal object PdfAnnotationDeletionStore {

    fun file(context: Context, bookId: String): File {
        val dir = File(context.filesDir, "annotations")
        if (!dir.exists()) dir.mkdirs()
        // Length-bounded: raw titles can exceed the 255-byte filename limit.
        return File(
            dir,
            AndroidBookArtifactPaths.sidecarName(
                prefix = "deleted_annotation_",
                sanitizedId = bookId.replace("/", "_"),
                stableKey = bookId,
            ),
        )
    }

    fun read(context: Context, bookId: String): Map<String, Long> {
        val file = file(context, bookId)
        return file.withSidecarIoLock {
            if (file.isFile) {
                SharedPdfAnnotationSidecarCodec.annotationDeletionsFromJson(file.readText())
            } else {
                emptyMap()
            }
        }
    }

    fun record(
        context: Context,
        bookId: String,
        annotationIds: Collection<String>,
        deletedAt: Long,
    ) {
        val ids = annotationIds.mapNotNull { it.takeIf(String::isNotBlank) }.toSet()
        if (ids.isEmpty()) return
        val file = file(context, bookId)
        file.withSidecarIoLock {
            val existing = if (file.isFile) {
                SharedPdfAnnotationSidecarCodec.annotationDeletionsFromJson(file.readText())
            } else {
                emptyMap()
            }
            val next = existing.toMutableMap()
            ids.forEach { id -> next[id] = maxOf(next[id] ?: 0L, deletedAt) }
            val json = SharedPdfAnnotationSidecarCodec.annotationDeletionsJson(next)
            if (!file.isFile || file.readText() != json) {
                file.writeJsonAtomically(json)
            }
        }
    }

    fun replace(context: Context, bookId: String, deletions: Map<String, Long>, timestamp: Long?) {
        val file = file(context, bookId)
        file.withSidecarIoLock {
            if (deletions.isEmpty()) {
                if (file.exists()) file.delete()
                return@withSidecarIoLock
            }
            val json = SharedPdfAnnotationSidecarCodec.annotationDeletionsJson(deletions)
            if (!file.isFile || file.readText() != json) {
                file.writeJsonAtomically(json)
            }
            timestamp?.takeIf { it > 0L }?.let(file::setLastModified)
        }
    }
}
