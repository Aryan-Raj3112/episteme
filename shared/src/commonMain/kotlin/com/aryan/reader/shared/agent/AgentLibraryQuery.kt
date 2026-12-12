package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.LibraryFilters
import com.aryan.reader.shared.LibraryProjector
import com.aryan.reader.shared.ReadStatusFilter
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SortOrder
import com.aryan.reader.shared.Tag
import com.aryan.reader.shared.sortBooks
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One page of a filtered library listing. */
data class AgentBookPage(
    val books: List<BookItem>,
    val total: Int,
)

private val agentLibraryProjector = LibraryProjector()

/**
 * The listing every agent reads. Filtering, searching, and ordering go through the same
 * shared projector the library screens use, so a listing can never disagree with the UI.
 */
fun SharedLibrarySnapshot.queryBooks(
    text: String?,
    filters: LibraryFilters,
    sortOrder: SortOrder,
    limit: Int,
    offset: Int,
): AgentBookPage {
    val searched = agentLibraryProjector.filterBySearch(books, text.orEmpty())
    val filtered = agentLibraryProjector.applyFilters(searched, filters)
    val sorted = sortBooks(filtered, sortOrder)
    val safeOffset = offset.coerceIn(0, sorted.size)
    val safeLimit = limit.coerceIn(1, 500)
    val page = sorted.drop(safeOffset).take(safeLimit)
    return AgentBookPage(books = page, total = sorted.size)
}

fun SharedLibrarySnapshot.findBook(bookId: String): BookItem? =
    books.firstOrNull { it.id == bookId.trim() }

fun SharedLibrarySnapshot.tagsForBook(book: BookItem): List<Tag> {
    val known = tags.associateBy { it.id }
    return book.tags.map { tag -> known[tag.id] ?: tag }
}

fun ShelfRecord.toAgentJson(): JsonObject = buildJsonObject {
    put("id", id)
    put("name", name)
    put("isSmart", isSmart)
    if (isSmart) smartRulesJson?.let { put("rules", JsonPrimitive(it)) }
    put("modifiedAt", modifiedAt)
}

fun Tag.toAgentJson(): JsonObject = buildJsonObject {
    put("id", id)
    put("name", name)
    color?.let { put("color", it) }
}

fun List<BookItem>.toAgentJsonArray(): JsonArray = JsonArray(map { it.toAgentJson() })

/** Reads the shared library filters from request arguments. */
internal fun agentLibraryFilters(
    fileTypes: List<String>,
    readStatus: String?,
    tagIds: List<String>,
    sourceFolders: List<String>,
): LibraryFilters = LibraryFilters(
    fileTypes = fileTypes.mapNotNull { name ->
        runCatching { com.aryan.reader.shared.FileType.valueOf(name) }.getOrNull()
    }.toSet(),
    readStatus = readStatus?.let { name ->
        runCatching { ReadStatusFilter.valueOf(name) }.getOrNull()
    } ?: ReadStatusFilter.ALL,
    tagIds = tagIds.toSet(),
    sourceFolders = sourceFolders.toSet(),
)
