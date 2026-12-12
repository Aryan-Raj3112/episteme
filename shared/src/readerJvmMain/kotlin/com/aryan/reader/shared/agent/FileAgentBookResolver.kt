package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderFeatureSurface
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.reader.SharedBookLoadSemanticMode
import com.aryan.reader.shared.reader.SharedJvmBookLoader
import java.io.File

/**
 * Resolves a text book from its file. The offline path (a CLI run against a library file, or
 * an agent pointed at one) uses this: it loads the same package the windows load, so pages,
 * the table of contents, and text come from one parser.
 */
object FileAgentBookResolver : AgentBookResolver {

    override suspend fun loadBook(bookId: String, book: BookItem): SharedEpubBook {
        val path = book.path?.takeIf { it.isNotBlank() }
            ?: throw AgentFailure.uiRequired(
                "This book has no file on this device (a stream or a cloud-only book), " +
                    "so the app has to open it first.",
                field = "bookId",
            )
        val file = File(path)
        if (!file.isFile) throw AgentFailure.notFound("book file", path)
        val surface = SharedFileCapabilities.surfaceFor(book.type, ReaderPlatform.DESKTOP)
        if (surface != ReaderFeatureSurface.EPUB_READER && surface != ReaderFeatureSurface.TEXT_READER) {
            throw AgentFailure.headless(
                "${SharedFileCapabilities.displayNameFor(book.type)} books are read by their own viewer, " +
                    "which this host does not have.",
            )
        }
        return SharedJvmBookLoader.load(
            file = file,
            type = book.type,
            titleOverride = book.title?.takeIf { it.isNotBlank() },
            authorOverride = book.author?.takeIf { it.isNotBlank() },
            semanticMode = SharedBookLoadSemanticMode.FULL,
        )
    }
}
