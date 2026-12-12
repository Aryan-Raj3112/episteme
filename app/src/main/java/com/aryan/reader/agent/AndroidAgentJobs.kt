package com.aryan.reader.agent

import android.net.Uri
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentJobCatalog
import com.aryan.reader.shared.agent.AgentJobSources
import com.aryan.reader.shared.agent.AgentJobBook
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * The work the phone can run for an agent.
 *
 * Like desktop, a job is handed to code the app already has — the importer, the OPDS client,
 * folder and cloud sync — so an agent gets the banner and the bookkeeping a person gets.
 *
 * Where it differs: on the phone that work is launched by the screen's own coroutine (an
 * import) or queued in WorkManager (a sync), and nobody hands back a handle to await. So these
 * jobs are recorded through [AgentJobBook.runInScope], which shows and reports them without
 * pretending this code can wait for the end. `jobs.status` is honest about that: the work is
 * running when the app is, and the app's own banner is its final word.
 *
 * [AgentJobCatalog.Tts] is not startable here: reading aloud is driven by the phone's reader,
 * which this host cannot address yet, so starting one would be a job that never speaks.
 */
internal class AndroidAgentJobs private constructor(
    private val host: AndroidAgentJobHost,
    private val book: AgentJobBook,
) : com.aryan.reader.shared.agent.AgentJobExecutor by book {

    constructor(scope: CoroutineScope, host: AndroidAgentJobHost) : this(
        host = host,
        book = AgentJobBook(
            scope = scope,
            canStartNow = { kind -> kind in AgentJobCatalog.specs.map { it.kind } && host.canStart(kind) },
            starter = starterFor(host),
        ),
    )

    /** Stops the jobs this host started; the endpoint calls this as it goes away. */
    fun close() = book.close()

    private companion object {

        /** The one place a job kind becomes work; both constructor paths use it. */
        fun starterFor(
            host: AndroidAgentJobHost,
        ): (String, JsonObject, AgentJobBook) -> com.aryan.reader.shared.agent.AgentJob = { kind, args, book ->
            when (kind) {
            AgentJobCatalog.Import -> book.runInScope(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Import",
                args = args,
            ) {
                host.import(args.uris("paths"))
                null
            }
            AgentJobCatalog.OpdsDownload -> book.runInScope(
                kind = kind,
                source = AgentJobSources.Agent,
                label = args.stringOr("title").ifBlank { "OPDS download" },
                args = args,
                // The downloader and the import both run to the end before this returns.
                handedOff = false,
            ) {
                // The downloader answers with the book it added, which is what an agent
                // wants back from `jobs.status`.
                host.download(
                    url = args.stringOr("url"),
                    catalogId = args.stringOr("catalog").ifBlank { null },
                    title = args.stringOr("title").ifBlank { null },
                )
            }
            AgentJobCatalog.FolderSync -> book.runInScope(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Folder sync",
                args = args,
            ) {
                host.syncFolders(
                    folders = args.uris("folders"),
                    metadataOnly = args.stringOr("metadataOnly") == "true",
                )
                null
            }
            AgentJobCatalog.CloudSync -> book.runInScope(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Cloud sync",
                args = args,
            ) {
                host.syncCloud()
                null
            }
            else -> throw AgentFailure.conflict(
                "\"$kind\" cannot run on the phone yet: reading aloud needs the reader, which " +
                    "this host cannot drive.",
                field = "kind",
            )
            }
        }
    }
}

/**
 * What the app offers the job runners.
 *
 * The host answers from its own state — a screen is alive, folders are enabled, someone is
 * signed in — so `jobs.start` can say "not now" before a job exists rather than failing one an
 * agent just started.
 */
internal interface AndroidAgentJobHost {

    fun canStart(kind: String): Boolean

    /** Hands the documents to the screen's importer; only a live screen has an importer. */
    fun import(uris: List<Uri>)

    fun download(url: String, catalogId: String?, title: String?): JsonElement?

    fun syncFolders(folders: List<Uri>?, metadataOnly: Boolean)

    fun syncCloud()
}

private fun JsonObject.stringOr(name: String): String =
    (this[name] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOrEmpty().orEmpty()

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullOrEmpty(): String =
    if (this is kotlinx.serialization.json.JsonNull) "" else content

/** The documents a job named, in the order it named them; empty when it gave none. */
private fun JsonObject.uris(name: String): List<Uri> =
    (this[name] as? kotlinx.serialization.json.JsonArray)
        .orEmpty()
        .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOrEmpty() }
        .filter { it.isNotBlank() }
        .map(Uri::parse)
