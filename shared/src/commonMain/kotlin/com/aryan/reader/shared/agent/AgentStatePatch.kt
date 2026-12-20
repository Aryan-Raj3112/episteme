package com.aryan.reader.shared.agent

import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SharedLibrarySnapshotJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

data class AgentPatchResult(
    val snapshot: SharedLibrarySnapshot,
    val changedPaths: List<String>,
) {

    val changed: Boolean get() = changedPaths.isNotEmpty()
}

/**
 * The generic "change any value" path: an RFC 7396 merge patch over the persisted snapshot.
 *
 * Typed ops keep the everyday changes ergonomic; this one makes the long tail reachable
 * without adding a bespoke op per value. It never writes a snapshot it cannot read back:
 * the merged JSON is decoded again and every patched array must round-trip its entry
 * count, so a malformed patch can never silently drop books, shelves, or tags.
 */
object AgentStatePatch {

    /**
     * Top-level keys an agent may patch. Excluded on purpose: `schemaVersion` (owned by the
     * codec), `bookTombstones`, `pdfSidecars`, and `syncedFolders` (cloud sync internals),
     * and `desktopReaderDefaultsVersion` (a migration counter).
     */
    val patchableKeys: Set<String> = setOf(
        "books",
        "audiobooks",
        "shelves",
        "bookShelfRefs",
        "tags",
        "customFonts",
        "isTabsEnabled",
        "isFolderSyncEnabled",
        "sortOrder",
        "libraryFilterFileTypes",
        "libraryFilterSourceFolders",
        "libraryFilterReadStatus",
        "libraryFilterTagIds",
        "mainScreenStartPage",
        "libraryScreenStartPage",
        "openTabIds",
        "activeTabBookId",
        "textOpenTabIds",
        "activeTextTabBookId",
        "pinnedHomeBookIds",
        "pinnedLibraryBookIds",
        "useStrictFileFilter",
        "externalFileBehavior",
        "usePdfFileNameAsDisplayName",
        "hideReaderAi",
        "appLanguageTag",
        "appThemeMode",
        "appContrastOption",
        "appTextDimFactorLight",
        "appTextDimFactorDark",
        "appSeedColor",
        "appWinterThemeEnabled",
        "appFontPreference",
        "customAppThemes",
        "customReaderThemes",
        "readerDefaultSettings",
        "pdfReaderDefaultSettings",
        "readerToolbarPreferences",
        "readerHighlightPalette",
        "pdfHighlighterPalette",
        "pdfHighlighterSnapEnabled",
        "readerTtsReplacementPreferences",
        "readerBookReplacementPreferences",
    )

    private val arrayKeysThatMustRoundTrip: Set<String> = setOf(
        "books",
        "audiobooks",
        "shelves",
        "bookShelfRefs",
        "tags",
        "customFonts",
        "customAppThemes",
        "customReaderThemes",
    )

    private const val changedPathLimit = 200

    private val json = Json { ignoreUnknownKeys = true }

    fun apply(
        snapshot: SharedLibrarySnapshot,
        patch: JsonObject,
    ): AgentPatchResult {
        if (patch.isEmpty()) throw AgentFailure.invalidArgument("patch", "a non-empty object")
        patch.keys.forEach { key ->
            if (key !in patchableKeys) {
                throw AgentFailure.invalidArgument(
                    key,
                    "a patchable field (${patchableKeys.sorted().joinToString(", ")})",
                )
            }
        }

        val base = runCatching {
            json.parseToJsonElement(SharedLibrarySnapshotJson.encode(snapshot)).jsonObject
        }.getOrElse { error ->
            throw AgentFailure(
                code = AgentErrorCode.Internal,
                message = "Could not read the current state: ${error.message ?: "unknown error"}",
            )
        }
        val merged = mergePatchObject(base, patch)
        if (merged == base) {
            return AgentPatchResult(snapshot = snapshot, changedPaths = emptyList())
        }

        val mergedSnapshot = SharedLibrarySnapshotJson.decodeOrEmpty(
            rawJson = json.encodeToString(JsonElement.serializer(), merged),
            pdfDefaults = snapshot.pdfReaderDefaultSettings,
        )
        validateRoundTrip(merged, mergedSnapshot)

        val changed = mutableListOf<String>()
        collectChangedPaths(base, merged, prefix = "", changed = changed)
        return AgentPatchResult(snapshot = mergedSnapshot, changedPaths = changed)
    }

    private fun validateRoundTrip(merged: JsonObject, decoded: SharedLibrarySnapshot) {
        val decodedArrayCounts = mapOf(
            "books" to decoded.books.size,
            "audiobooks" to decoded.audiobooks.size,
            "shelves" to decoded.shelfRecords.size,
            "bookShelfRefs" to decoded.shelfRefs.size,
            "tags" to decoded.tags.size,
            "customFonts" to decoded.customFonts.size,
            "customAppThemes" to decoded.customAppThemes.size,
            "customReaderThemes" to decoded.customReaderThemes.size,
        )
        arrayKeysThatMustRoundTrip.forEach { key ->
            val array = merged[key] as? JsonArray ?: return@forEach
            if (array.isEmpty()) return@forEach
            val expected = decodedArrayCounts[key] ?: return@forEach
            if (expected != array.size) {
                throw AgentFailure.invalidArgument(
                    key,
                    "an array of ${array.size} decodable entries (got $expected)",
                )
            }
        }
    }

    private fun mergePatchObject(target: JsonObject, patch: JsonObject): JsonObject {
        val result = target.toMutableMap()
        patch.forEach { (key, value) ->
            when {
                value is JsonNull -> result.remove(key)
                value is JsonObject && result[key] is JsonObject -> {
                    result[key] = mergePatchObject(result[key] as JsonObject, value)
                }
                else -> result[key] = value
            }
        }
        return JsonObject(result)
    }

    private fun collectChangedPaths(
        base: JsonElement?,
        merged: JsonElement?,
        prefix: String,
        changed: MutableList<String>,
    ) {
        if (changed.size >= changedPathLimit) return
        if (base == merged) return
        if (base is JsonObject && merged is JsonObject) {
            val keys = base.keys + merged.keys
            keys.forEach { key ->
                collectChangedPaths(
                    base = base[key],
                    merged = merged[key],
                    prefix = if (prefix.isEmpty()) key else "$prefix.$key",
                    changed = changed,
                )
            }
            return
        }
        changed += prefix
    }
}
