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
package com.aryan.reader.pdf.data

import android.content.Context
import com.aryan.reader.data.AndroidBookArtifactPaths
import com.aryan.reader.logCloudAnnotationSyncTrace
import com.aryan.reader.data.writeJsonAtomically
import com.aryan.reader.data.withSidecarIoLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PdfTextBoxRepository(private val context: Context) {

    private fun getFile(bookId: String): File {
        val dir = File(context.filesDir, "textboxes")
        if (!dir.exists()) dir.mkdirs()
        // Length-bounded: raw titles can exceed the 255-byte filename limit.
        val name = AndroidBookArtifactPaths.sidecarName(
            prefix = "textboxes_",
            sanitizedId = bookId.replace("/", "_"),
            stableKey = bookId,
        )
        return File(dir, name)
    }

    suspend fun saveTextBoxes(bookId: String, textBoxes: List<PdfTextBox>) {
        withContext(Dispatchers.IO) {
            val file = getFile(bookId)
            file.withSidecarIoLock {
                if (textBoxes.isEmpty()) {
                    if (file.exists()) file.delete()
                    return@withSidecarIoLock
                }
                val json = TextBoxSerializer.toJson(textBoxes)
                if (file.exists() && file.readText() == json) {
                    logCloudAnnotationSyncTrace {
                        "android.repository.save_textboxes_noop book=$bookId count=${textBoxes.size} " +
                            "bytes=${file.length()} ts=${file.lastModified()}"
                    }
                    return@withSidecarIoLock
                }
                file.writeJsonAtomically(json)
                logCloudAnnotationSyncTrace {
                    "android.repository.save_textboxes book=$bookId count=${textBoxes.size} " +
                        "bytes=${file.length()} ts=${file.lastModified()}"
                }
            }
        }
    }

    suspend fun loadTextBoxes(bookId: String): List<PdfTextBox> {
        return withContext(Dispatchers.IO) {
            val file = getFile(bookId)
            // Read under the sidecar lock: a reader landing between the
            // writer's backup rotation and staging install would otherwise
            // see no destination and return empty state that a later save
            // persists as a wipe.
            val deletedIds = PdfAnnotationDeletionStore.read(context, bookId).keys
            file.withSidecarIoLock {
                if (file.exists()) {
                    val textBoxes = TextBoxSerializer.fromJson(file.readText())
                    if (deletedIds.isEmpty()) textBoxes else textBoxes.filterNot { it.id in deletedIds }
                } else {
                    emptyList()
                }
            }
        }
    }

    fun getFileForSync(bookId: String): File {
        return getFile(bookId)
    }

    fun clearAll() {
        val dir = File(context.filesDir, "textboxes")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    fun deleteForBook(bookId: String) {
        val file = getFile(bookId)
        file.withSidecarIoLock {
            if (file.exists()) file.delete()
        }
    }
}
