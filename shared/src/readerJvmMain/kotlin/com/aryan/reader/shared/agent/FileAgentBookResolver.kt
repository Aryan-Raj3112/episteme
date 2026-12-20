package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderFeatureSurface
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.reader.SharedBookLoadSemanticMode
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedJvmBookLoader
import java.io.File

/**
 * Resolves a text book from a file on disk.
 *
 * Desktop's library is a file path, so it hands the path straight to the parser. A phone's
 * library is a `content://` document, which [stage] copies out to a file the parser can read;
 * either way the pages, table of contents, and text come from the same parser the reader uses.
 */
class FileAgentBookResolver(
    private val platform: ReaderPlatform,
    /** Where the book's file is, when the item's own path is not a readable file. */
    private val locate: (suspend (BookItem) -> File?)? = null,
) : AgentBookResolver {

    override suspend fun loadBook(bookId: String, book: BookItem): SharedEpubBook {
        val surface = SharedFileCapabilities.surfaceFor(book.type, platform)
        if (surface != ReaderFeatureSurface.EPUB_READER && surface != ReaderFeatureSurface.TEXT_READER) {
            throw AgentFailure.headless(
                "${SharedFileCapabilities.displayNameFor(book.type)} books are read by their own viewer, " +
                    "which this host does not have.",
            )
        }
        val file = directFile(book) ?: locate?.invoke(book)
            ?: throw AgentFailure.uiRequired(
                "This book has no file on this device (a stream or a cloud-only book), " +
                    "so the app has to open it first.",
                field = "bookId",
            )
        return SharedJvmBookLoader.load(
            file = file,
            type = book.type,
            titleOverride = book.title?.takeIf { it.isNotBlank() },
            authorOverride = book.author?.takeIf { it.isNotBlank() },
            semanticMode = SharedBookLoadSemanticMode.FULL,
        )
    }

    private fun directFile(book: BookItem): File? {
        val path = book.path?.takeIf { it.isNotBlank() } ?: return null
        if (path.startsWith("content://") || path.startsWith("file://")) {
            // A URI is not a path; only the host knows how to open it.
            return path.removePrefix("file://").takeIf { it != path }?.let(::File)?.takeIf { it.isFile }
        }
        return File(path).takeIf { it.isFile }
    }

    companion object {
        /** Desktop: the library stores real paths. */
        fun forDesktop(): FileAgentBookResolver = FileAgentBookResolver(ReaderPlatform.DESKTOP)
    }
}
