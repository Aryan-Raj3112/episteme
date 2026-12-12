package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.opds.OpdsCatalog
import com.aryan.reader.shared.opds.OpdsEntry
import com.aryan.reader.shared.opds.OpdsFeed
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The catalogue as an agent sees it: which catalogues exist, and what a feed offers.
 *
 * Without this an agent can start `opds.download` but has no way to learn a catalog id or a
 * download URL, so it has to open the app and tap through the shelves — which is the thing
 * these ops exist to replace. The same repository the catalogue screen reads answers here, so
 * browsing and downloading see one catalogue, not two.
 */
interface AgentOpdsHost {

    /** Every configured catalogue, default ones included. */
    suspend fun catalogs(): List<OpdsCatalog>

    /** One feed: the catalogue root when [url] is null, otherwise the page at [url]. */
    suspend fun browse(catalogId: String, url: String?): OpdsFeed
}

object AgentOpdsCommands {

    /** Where the catalogue lives: Android and iOS both ship it; the desktop app does not. */
    private val Platforms = setOf(ReaderPlatform.ANDROID, ReaderPlatform.IOS)

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "opds.catalogs",
            summary = "OPDS catalogues an agent can browse and download from.",
            domain = "opds",
            aspect = AgentOpAspect.STATE,
            mutating = false,
            platforms = Platforms,
            args = emptyList(),
        ) { context, _ ->
            val host = context.requireOpds("opds.catalogs")
            val catalogs = host.catalogs()
            AgentOutcome(
                buildJsonObject {
                    put("count", catalogs.size)
                    put(
                        "catalogs",
                        JsonArray(
                            catalogs.map { catalog ->
                                buildJsonObject {
                                    put("id", catalog.id)
                                    put("title", catalog.title)
                                    put("url", catalog.url)
                                    put("isDefault", catalog.isDefault)
                                    put(
                                        "auth",
                                        catalog.username?.takeIf { it.isNotBlank() } != null,
                                    )
                                }
                            },
                        ),
                    )
                },
            )
        },

        AgentCommandSpec(
            id = "opds.browse",
            summary = "One OPDS feed: its entries and where each one downloads from.",
            domain = "opds",
            aspect = AgentOpAspect.STATE,
            mutating = false,
            platforms = Platforms,
            args = listOf(
                AgentArg(
                    name = "catalog",
                    kind = AgentValueKind.STRING,
                    summary = "Catalogue id, from opds.catalogs.",
                    required = true,
                ),
                AgentArg(
                    name = "url",
                    kind = AgentValueKind.STRING,
                    summary = "A feed or navigation URL; omit for the catalogue root.",
                ),
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many entries to return.",
                    minimum = 1.0,
                    maximum = 200.0,
                ),
                AgentArg(
                    name = "downloadable",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Only entries that carry an acquisition link.",
                ),
            ),
        ) { context, args ->
            val host = context.requireOpds("opds.browse")
            val catalogId = args.requireString("catalog")
            val feed = host.browse(catalogId, args.string("url"))
            val onlyDownloadable = args.boolean("downloadable", false)
            val entries = feed.entries
                .filter { !onlyDownloadable || it.acquisitions.isNotEmpty() }
                .take(args.int("limit", 50).coerceIn(1, 200))
            AgentOutcome(
                buildJsonObject {
                    put("title", feed.title)
                    put("count", entries.size)
                    feed.nextUrl?.let { put("next", it) }
                    put(
                        "entries",
                        JsonArray(
                            entries.map { entry ->
                                buildJsonObject {
                                    put("id", entry.id)
                                    put("title", entry.title)
                                    entry.authors.takeIf { it.isNotEmpty() }
                                        ?.let { authors -> put("authors", authors.joinToString(", ") { it.name }) }
                                    entry.navigationUrl?.let { put("navigation", it) }
                                    if (entry.acquisitions.isNotEmpty()) {
                                        put(
                                            "acquisitions",
                                            JsonArray(
                                                entry.acquisitions.map { acquisition ->
                                                    buildJsonObject {
                                                        put("url", acquisition.url)
                                                        put("mimeType", acquisition.mimeType)
                                                    }
                                                },
                                            ),
                                        )
                                    }
                                }
                            },
                        ),
                    )
                },
            )
        },
    )

    private fun AgentContext.requireOpds(op: String): AgentOpdsHost = opds ?: throw AgentFailure(
        code = AgentErrorCode.UnsupportedOnPlatform,
        message = "\"$op\" needs the OPDS catalogue, and this host has none.",
    )
}
