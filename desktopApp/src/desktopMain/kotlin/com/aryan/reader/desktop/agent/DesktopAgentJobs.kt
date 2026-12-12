package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentCommandSpec
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentJobBook
import com.aryan.reader.shared.agent.AgentJobCatalog
import com.aryan.reader.shared.agent.AgentJobSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The work this host can run in the background for an agent.
 *
 * Each kind is handed to code the app already has — the importer, the OPDS client, the
 * folder scanner, cloud sync, the reader's own read-aloud — so an agent gets exactly the
 * behaviour a person gets, including the banners, the cache files and the cloud bookkeeping.
 * The jobs themselves (ids, cancellation, the finished event) are shared.
 */
internal class DesktopAgentJobs(
    scope: CoroutineScope,
    private val host: DesktopAgentJobHost,
) : com.aryan.reader.shared.agent.AgentJobExecutor by AgentJobBook(
    scope = scope,
    canStartNow = { kind -> kind in AgentJobCatalog.specs.map { it.kind } && host.canStart(kind) },
    starter = { kind, args, book ->
        when (kind) {
            AgentJobCatalog.Import -> book.runJob(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Import",
                args = args,
            ) { job ->
                host.import(args) { message -> job.progress(message, null) }
            }
            AgentJobCatalog.OpdsDownload -> {
                val url = args.stringOr("url")
                book.runJob(
                    kind = kind,
                    source = AgentJobSources.Agent,
                    label = args.stringOr("title").ifBlank { "OPDS download" },
                    args = args,
                ) { job ->
                    host.download(
                        url = url,
                        catalogId = args.stringOr("catalog").ifBlank { null },
                        onProgress = { fraction -> job.progress("Downloading…", fraction) },
                    )
                }
            }
            AgentJobCatalog.FolderSync -> book.runJob(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Folder sync",
                args = args,
            ) { job ->
                host.syncFolders(metadataOnly = args["metadataOnly"]?.toString() == "true") { message ->
                    job.progress(message, null)
                }
            }
            AgentJobCatalog.CloudSync -> book.runJob(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Cloud sync",
                args = args,
            ) { job ->
                host.syncCloud { message -> job.progress(message, null) }
            }
            AgentJobCatalog.Tts -> book.runJob(
                kind = kind,
                source = AgentJobSources.Agent,
                label = "Read aloud",
                args = args,
            ) { job ->
                host.readAloud(
                    readerId = args.stringOr("readerId").ifBlank { null },
                    scope = args.stringOr("scope"),
                    onChunk = { index, total -> job.progress("Reading aloud…", index.toFloat() / total) },
                )
            }
            else -> throw AgentFailure.notFound("job kind", kind)
        }
    },
)

/**
 * What the app offers the job runners.
 *
 * The host answers about its own state — signed in, sync switched on — so `jobs.start` can
 * say "not now" before a job exists, rather than failing a job an agent just started.
 */
internal interface DesktopAgentJobHost {

    fun canStart(kind: String): Boolean

    suspend fun import(args: JsonObject, onProgress: suspend (String) -> Unit)

    suspend fun download(url: String, catalogId: String?, onProgress: suspend (Float?) -> Unit)

    suspend fun syncFolders(metadataOnly: Boolean, onProgress: suspend (String) -> Unit)

    suspend fun syncCloud(onProgress: suspend (String) -> Unit)

    suspend fun readAloud(readerId: String?, scope: String, onChunk: suspend (Int, Int) -> Unit)
}

/** The per-op surface gate: every op that would run here names the platform it runs on. */
internal fun AgentCommandSpec.runsOnDesktop(): Boolean = ReaderPlatform.DESKTOP in platforms

private fun JsonObject.stringOr(name: String): String =
    (this[name] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOrEmpty().orEmpty()

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullOrEmpty(): String =
    if (this is kotlinx.serialization.json.JsonNull) "" else content

internal fun jobResultJson(vararg pairs: Pair<String, Any?>): JsonObject = buildJsonObject {
    pairs.forEach { (key, value) ->
        when (value) {
            null -> Unit
            is Number -> put(key, value)
            is Boolean -> put(key, value)
            else -> put(key, value.toString())
        }
    }
}
