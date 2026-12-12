package com.aryan.reader.agent

import android.net.Uri
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.agent.FileAgentBookResolver
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Reads a phone book's text without opening it.
 *
 * The library keeps a `content://` document URI, and the parser needs a file, so the document
 * is copied into the app's cache under a name derived from the book and its size. A different
 * library import will produce a different URI, and the size changes whenever the file does, so
 * a stale copy is not reused silently.
 */
internal object AndroidAgentBookResolver {

    /** The resolver an agent session uses on the phone. */
    fun create(): FileAgentBookResolver {
        val context = AndroidAgentHost.applicationContext()
        val cacheDir = File(context.cacheDir, "agent-books")
        return FileAgentBookResolver(platform = ReaderPlatform.ANDROID) { book ->
            stageToCache(context, cacheDir, book)
        }
    }

    private fun stageToCache(
        context: android.content.Context,
        cacheDir: File,
        book: BookItem,
    ): File? {
        val surface = SharedFileCapabilities.surfaceFor(book.type, ReaderPlatform.ANDROID)
        if (surface != com.aryan.reader.shared.ReaderFeatureSurface.EPUB_READER &&
            surface != com.aryan.reader.shared.ReaderFeatureSurface.TEXT_READER
        ) {
            return null
        }
        val uriString = book.path?.takeIf { it.startsWith("content://") } ?: return null
        val uri = Uri.parse(uriString)
        val size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        val name = "${book.id}-$size.${book.type.name.lowercase()}"
        val target = File(cacheDir, name)
        if (target.isFile && target.length() > 0L) return target
        return runCatching {
            cacheDir.mkdirs()
            val temporary = File(cacheDir, "$name.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            if (!temporary.renameTo(target)) {
                temporary.delete()
                return null
            }
            target.takeIf { it.length() > 0L }
        }.onFailure { Timber.w(it, "Could not stage ${book.id} for agent reads") }
            .getOrNull()
    }
}
