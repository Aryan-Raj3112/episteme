package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.BookShelfRef
import com.aryan.reader.shared.SharedLibraryEditor
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.shared.SmartCollectionEngine
import com.aryan.reader.shared.SmartRule
import com.aryan.reader.shared.Tag
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pure library mutations over the shared snapshot. Every host (desktop today, Android and
 * iOS next) runs exactly these, so an agent-created shelf, tag, or removal lands the same
 * way on each platform — and lands in the same code the UI's own actions reduce through.
 */
object AgentLibraryEditor {

    fun shelfRecord(snapshot: SharedLibrarySnapshot, shelfId: String): ShelfRecord? =
        snapshot.shelfRecords.firstOrNull { it.id == shelfId && !it.isDeleted }

    fun shelfByRef(snapshot: SharedLibrarySnapshot, value: String): ShelfRecord? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        return snapshot.shelfRecords.firstOrNull { !it.isDeleted && it.id == trimmed }
            ?: snapshot.shelfRecords.firstOrNull { !it.isDeleted && it.name.equals(trimmed, ignoreCase = true) }
    }

    /**
     * A book by id, then by exact title, then by file name, then by display name; a title
     * match that ignores case and punctuation is the last resort, as the library search does.
     */
    fun bookByRef(snapshot: SharedLibrarySnapshot, value: String): BookItem? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        val books = snapshot.books
        books.firstOrNull { it.id == trimmed }?.let { return it }
        books.firstOrNull { it.title.equals(trimmed, ignoreCase = true) }?.let { return it }
        books.firstOrNull { book ->
            book.path?.substringAfterLast('/')?.equals(trimmed, ignoreCase = true) == true
        }?.let { return it }
        books.firstOrNull { it.displayName.equals(trimmed, ignoreCase = true) }?.let { return it }
        val folded = trimmed.foldedForMatch()
        return books.firstOrNull { book ->
            book.title?.foldedForMatch() == folded || book.displayName.foldedForMatch() == folded
        }
    }

    private fun String.foldedForMatch(): String =
        lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(Regex("\\s+"), " ")

    fun tagByRef(snapshot: SharedLibrarySnapshot, value: String): Tag? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        return snapshot.tags.firstOrNull { it.id == trimmed }
            ?: snapshot.tags.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
    }

    fun createShelf(
        snapshot: SharedLibrarySnapshot,
        id: String,
        name: String,
        bookIds: Iterable<String>,
        nowMillis: Long,
    ): SharedLibrarySnapshot {
        val cleanName = SharedLibraryEditor.cleanShelfName(name)
            ?: throw AgentFailure.invalidArgument("name", "a non-blank shelf name")
        val existing = snapshot.shelfRecords
            .firstOrNull { !it.isDeleted && it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) {
            throw AgentFailure.conflict("A shelf named \"${existing.name}\" already exists.", field = "name")
        }
        val books = existingBookIds(snapshot, bookIds)
        val record = ShelfRecord(id = id, name = cleanName, modifiedAt = nowMillis)
        val refs = books.map { bookId -> BookShelfRef(bookId = bookId, shelfId = id, addedAt = nowMillis) }
        return snapshot.copy(shelfRecords = snapshot.shelfRecords + record, shelfRefs = snapshot.shelfRefs + refs)
    }

    fun createSmartShelf(
        snapshot: SharedLibrarySnapshot,
        id: String,
        name: String,
        matchAll: Boolean,
        rules: List<SmartRule>,
        nowMillis: Long,
    ): SharedLibrarySnapshot {
        val cleanName = SharedLibraryEditor.cleanShelfName(name)
            ?: throw AgentFailure.invalidArgument("name", "a non-blank shelf name")
        val cleanedRules = rules.mapNotNull { rule ->
            rule.value.trim().takeIf { it.isNotBlank() }?.let { value -> rule.copy(value = value) }
        }
        if (cleanedRules.isEmpty()) {
            throw AgentFailure.invalidArgument("rules", "at least one rule with a non-blank value")
        }
        val existing = snapshot.shelfRecords
            .firstOrNull { !it.isDeleted && it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) {
            throw AgentFailure.conflict("A shelf named \"${existing.name}\" already exists.", field = "name")
        }
        val record = ShelfRecord(
            id = id,
            name = cleanName,
            isSmart = true,
            smartRulesJson = SmartCollectionEngine.toJson(
                com.aryan.reader.shared.SmartCollectionDefinition(
                    matchAll = matchAll,
                    rules = cleanedRules,
                ),
            ),
            modifiedAt = nowMillis,
        )
        return snapshot.copy(shelfRecords = snapshot.shelfRecords + record)
    }

    fun renameShelf(
        snapshot: SharedLibrarySnapshot,
        shelfRef: String,
        name: String,
        nowMillis: Long,
    ): SharedLibrarySnapshot {
        val record = shelfByRef(snapshot, shelfRef)
            ?: throw AgentFailure.notFound("shelf", shelfRef)
        if (!SharedLibraryEditor.canMutateShelf(record.id)) {
            throw AgentFailure.conflict("\"${record.name}\" is a built-in shelf and cannot be renamed.")
        }
        val cleanName = SharedLibraryEditor.cleanShelfName(name)
            ?: throw AgentFailure.invalidArgument("name", "a non-blank shelf name")
        val duplicate = snapshot.shelfRecords.firstOrNull {
            !it.isDeleted && it.id != record.id && it.name.equals(cleanName, ignoreCase = true)
        }
        if (duplicate != null) {
            throw AgentFailure.conflict("A shelf named \"${duplicate.name}\" already exists.", field = "name")
        }
        return snapshot.copy(
            shelfRecords = snapshot.shelfRecords.map { current ->
                if (current.id == record.id) {
                    current.copy(name = cleanName, modifiedAt = nowMillis)
                } else {
                    current
                }
            },
        )
    }

    fun deleteShelf(
        snapshot: SharedLibrarySnapshot,
        shelfRef: String,
    ): SharedLibrarySnapshot {
        val record = shelfByRef(snapshot, shelfRef)
            ?: throw AgentFailure.notFound("shelf", shelfRef)
        if (!SharedLibraryEditor.canMutateShelf(record.id)) {
            throw AgentFailure.conflict("\"${record.name}\" is a built-in shelf and cannot be deleted.")
        }
        return snapshot.copy(
            shelfRecords = snapshot.shelfRecords.filterNot { it.id == record.id },
            shelfRefs = snapshot.shelfRefs.filterNot { it.shelfId == record.id },
        )
    }

    fun addBooksToShelf(
        snapshot: SharedLibrarySnapshot,
        shelfRef: String,
        bookIds: Iterable<String>,
        nowMillis: Long,
    ): SharedLibrarySnapshot {
        val record = shelfByRef(snapshot, shelfRef)
            ?: throw AgentFailure.notFound("shelf", shelfRef)
        if (record.isSmart) {
            throw AgentFailure.conflict(
                "\"${record.name}\" is a smart shelf; it fills itself from its rules.",
            )
        }
        if (!SharedLibraryEditor.canMutateShelf(record.id)) {
            throw AgentFailure.conflict("\"${record.name}\" cannot be edited.")
        }
        val books = existingBookIds(snapshot, bookIds)
        if (books.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one known book id")
        val currentIds = snapshot.shelfRefs
            .filter { it.shelfId == record.id }
            .mapTo(mutableSetOf()) { it.bookId }
        val additions = books - currentIds
        if (additions.isEmpty()) return snapshot
        return snapshot.copy(
            shelfRefs = snapshot.shelfRefs + additions.map { bookId ->
                BookShelfRef(bookId = bookId, shelfId = record.id, addedAt = nowMillis)
            },
            shelfRecords = snapshot.shelfRecords.map { current ->
                if (current.id == record.id) current.copy(modifiedAt = nowMillis) else current
            },
        )
    }

    fun removeBooksFromShelf(
        snapshot: SharedLibrarySnapshot,
        shelfRef: String,
        bookIds: Iterable<String>,
        nowMillis: Long,
    ): SharedLibrarySnapshot {
        val record = shelfByRef(snapshot, shelfRef)
            ?: throw AgentFailure.notFound("shelf", shelfRef)
        if (record.isSmart) {
            throw AgentFailure.conflict(
                "\"${record.name}\" is a smart shelf; remove the books that match its rules instead.",
            )
        }
        if (!SharedLibraryEditor.canMutateShelf(record.id)) {
            throw AgentFailure.conflict("\"${record.name}\" cannot be edited.")
        }
        val requested = bookIds.mapTo(mutableSetOf()) { it.trim() }
        if (requested.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one book id")
        val nextRefs = snapshot.shelfRefs.filterNot { it.shelfId == record.id && it.bookId in requested }
        if (nextRefs.size == snapshot.shelfRefs.size) return snapshot
        return snapshot.copy(
            shelfRefs = nextRefs,
            shelfRecords = snapshot.shelfRecords.map { current ->
                if (current.id == record.id) current.copy(modifiedAt = nowMillis) else current
            },
        )
    }

    fun createTag(
        snapshot: SharedLibrarySnapshot,
        id: String,
        name: String,
        colorArgb: Int?,
    ): Pair<SharedLibrarySnapshot, Tag> {
        val cleanName = SharedLibraryEditor.cleanTagName(name)
            ?: throw AgentFailure.invalidArgument("name", "a non-blank tag name")
        val existing = snapshot.tags.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) return snapshot to existing
        val tag = Tag(id = id, name = cleanName, color = colorArgb ?: DefaultAgentTagColor)
        return snapshot.copy(tags = snapshot.tags + tag) to tag
    }

    fun assignTag(
        snapshot: SharedLibrarySnapshot,
        tagRef: String,
        bookIds: Iterable<String>,
    ): SharedLibrarySnapshot {
        val tag = tagByRef(snapshot, tagRef) ?: throw AgentFailure.notFound("tag", tagRef)
        val books = existingBookIds(snapshot, bookIds)
        if (books.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one known book id")
        val tags = if (snapshot.tags.any { it.id == tag.id }) snapshot.tags else snapshot.tags + tag
        return snapshot.copy(
            books = snapshot.books.map { book ->
                if (book.id !in books) {
                    book
                } else if (book.tags.any { it.id == tag.id }) {
                    book
                } else {
                    book.copy(tags = book.tags + tag)
                }
            },
            tags = tags,
        )
    }

    fun unassignTag(
        snapshot: SharedLibrarySnapshot,
        tagRef: String,
        bookIds: Iterable<String>,
    ): SharedLibrarySnapshot {
        val tag = tagByRef(snapshot, tagRef) ?: throw AgentFailure.notFound("tag", tagRef)
        val books = bookIds.mapTo(mutableSetOf()) { it.trim() }
        if (books.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one book id")
        return snapshot.copy(
            books = snapshot.books.map { book ->
                if (book.id !in books) {
                    book
                } else {
                    book.copy(tags = book.tags.filterNot { it.id == tag.id })
                }
            },
        )
    }

    fun deleteTag(
        snapshot: SharedLibrarySnapshot,
        tagRef: String,
    ): SharedLibrarySnapshot {
        val tag = tagByRef(snapshot, tagRef) ?: throw AgentFailure.notFound("tag", tagRef)
        return snapshot.copy(
            tags = snapshot.tags.filterNot { it.id == tag.id },
            books = snapshot.books.map { book ->
                if (book.tags.none { it.id == tag.id }) {
                    book
                } else {
                    book.copy(tags = book.tags.filterNot { it.id == tag.id })
                }
            },
        )
    }

    fun removeBooks(
        snapshot: SharedLibrarySnapshot,
        bookIds: Iterable<String>,
    ): SharedLibrarySnapshot {
        val requested = bookIds.mapTo(mutableSetOf()) { it.trim() }
        if (requested.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one book id")
        val present = snapshot.books.mapTo(mutableSetOf()) { it.id }.intersect(requested)
        if (present.isEmpty()) throw AgentFailure.notFound("book", requested.first())
        return snapshot.copy(
            books = snapshot.books.filterNot { it.id in present },
            shelfRefs = snapshot.shelfRefs.filterNot { it.bookId in present },
            pinnedHomeBookIds = snapshot.pinnedHomeBookIds - present,
            pinnedLibraryBookIds = snapshot.pinnedLibraryBookIds - present,
            openTabIds = snapshot.openTabIds.filterNot { it in present },
            textOpenTabIds = snapshot.openTabIds.filterNot { it in present },
            activeTabBookId = snapshot.activeTabBookId?.takeIf { it !in present },
            activeTextTabBookId = snapshot.activeTextTabBookId?.takeIf { it !in present },
        )
    }

    fun updateBook(
        snapshot: SharedLibrarySnapshot,
        bookId: String,
        title: String?,
        author: String?,
    ): SharedLibrarySnapshot {
        val book = snapshot.books.firstOrNull { it.id == bookId }
            ?: throw AgentFailure.notFound("book", bookId)
        if (title == null && author == null) {
            throw AgentFailure.invalidArgument("title", "a title or an author to change")
        }
        val trimmedTitle = title?.trim()
        if (title != null && trimmedTitle.isNullOrEmpty()) {
            throw AgentFailure.invalidArgument("title", "a non-blank title")
        }
        val trimmedAuthor = author?.trim()
        return snapshot.copy(
            books = snapshot.books.map { current ->
                if (current.id != book.id) {
                    current
                } else {
                    current.copy(
                        title = trimmedTitle ?: current.title,
                        author = trimmedAuthor ?: current.author,
                    )
                }
            },
        )
    }

    private fun existingBookIds(
        snapshot: SharedLibrarySnapshot,
        bookIds: Iterable<String>,
    ): Set<String> {
        val known = snapshot.books.mapTo(mutableSetOf()) { it.id }
        return bookIds.mapTo(mutableSetOf()) { it.trim() }.filterTo(mutableSetOf()) { it in known }
    }

    private const val DefaultAgentTagColor = 0xFF64B5F6.toInt()
}

/** The JSON an agent sees for a book: ids and metadata, never file contents. */
fun BookItem.toAgentJson(): JsonObject = buildJsonObject {
    put("id", id)
    put("title", title ?: displayName)
    put("displayName", displayName)
    author?.let { put("author", it) }
    put("type", type.name)
    put("progress", progressPercentage ?: 0f)
    put("dateAdded", dateAddedTimestamp)
    put("lastOpened", timestamp)
    put("fileSize", fileSize)
    sourceFolder?.let { put("sourceFolder", it) }
    seriesName?.let { put("seriesName", it) }
    seriesIndex?.let { put("seriesIndex", it) }
    if (tags.isNotEmpty()) {
        put(
            "tags",
            JsonArray(
                tags.map { tag ->
                    buildJsonObject {
                        put("id", tag.id)
                        put("name", tag.name)
                        tag.color?.let { color -> put("color", color) }
                    }
                },
            ),
        )
    }
    lastPageIndex?.let { put("lastPage", it) }
    if (readerBookmarks.isNotEmpty()) put("bookmarks", readerBookmarks.size)
    if (readerHighlights.isNotEmpty()) put("highlights", readerHighlights.size)
}
