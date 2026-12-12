package com.aryan.reader.agent

import android.content.Context
import android.net.Uri
import com.aryan.reader.LibraryImportOutcome
import com.aryan.reader.MainViewModel
import com.aryan.reader.opds.OpdsAcquisitionDownloader
import com.aryan.reader.opds.OpdsRepository
import com.aryan.reader.shared.agent.AgentErrorCode
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.opds.OpdsAcquisition
import com.aryan.reader.shared.opds.OpdsCatalog
import com.aryan.reader.shared.opds.OpdsEntry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * An OPDS download started by an agent.
 *
 * The catalogue screen downloads through [OpdsAcquisitionDownloader] and then hands the file to
 * the library, so an agent's download does the same: same bytes, same name, same import. The
 * difference is only what happens at the end — a person sees a banner, an agent gets the book.
 */
internal object AndroidAgentOpds {

    /**
     * Downloads [url] and imports it, returning the book id the library filed it under.
     *
     * Runs inside the job's coroutine, so it blocks on the screen's own rosters rather than
     * guessing: the id is read back from the library after the import settles.
     */
    fun download(
        context: Context,
        screen: MainViewModel,
        url: String,
        catalogId: String?,
        title: String?,
    ): JsonObject {
        val repository = OpdsRepository(context)
        val catalog: OpdsCatalog? = catalogId?.let { id ->
            repository.loadCatalogs().firstOrNull { it.id == id }
                ?: throw AgentFailure.notFound("catalog", id)
        }
        val entry = OpdsEntry(
            id = url,
            title = title ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "OPDS download" },
            summary = null,
            coverUrl = null,
            acquisitions = listOf(OpdsAcquisition(url = url, mimeType = "application/octet-stream")),
            navigationUrl = null,
        )

        val file = runBlocking {
            OpdsAcquisitionDownloader(context, repository).download(
                entry = entry,
                acquisition = entry.acquisitions.first(),
                catalog = catalog,
            )
        }

        return when (val outcome = runBlocking { screen.importIntoLibrary(listOf(Uri.fromFile(file))) }.single()) {
            is LibraryImportOutcome.Imported -> buildJsonObject {
                put("bookId", outcome.bookId)
                put("title", entry.title)
                put("bytes", file.length())
            }
            is LibraryImportOutcome.Failed -> throw AgentFailure(
                code = AgentErrorCode.Internal,
                message = "The book downloaded but the library would not take it: ${outcome.message}",
                field = "url",
            )
        }
    }
}
