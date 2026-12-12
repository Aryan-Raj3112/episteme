package com.aryan.reader.agent

import android.content.Context
import com.aryan.reader.data.AppDatabase
import com.aryan.reader.data.toRecentFileItem
import com.aryan.reader.shared.BookShelfRef
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.toSharedBookItem
import com.aryan.reader.toSharedTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The phone's library as the shared snapshot.
 *
 * Room is the source of books, shelves, shelf membership, and tags. Each book row already
 * carries its reading position and per-book reader settings, and `toSharedBookItem` maps
 * them, so an agent reading the phone sees the same books and the same settings the reader
 * screen uses.
 */
internal object AndroidAgentLibrary {

    suspend fun snapshot(context: Context): SharedLibrarySnapshot = withContext(Dispatchers.IO) {
        val database = AppDatabase.getDatabase(context)
        val books = database.recentFileDao().getAllFiles()
            .map { entity -> withContext(Dispatchers.Default) { entity.toRecentFileItem().toSharedBookItem() } }
        val shelves = database.shelfDao().getAllActiveShelves().first()
            .filterNot { it.isDeleted }
            .map { shelf ->
                ShelfRecord(
                    id = shelf.id,
                    name = shelf.name,
                    isSmart = shelf.isSmart,
                    smartRulesJson = shelf.smartRulesJson,
                    modifiedAt = shelf.updatedAt,
                )
            }
        val activeShelfIds = shelves.mapTo(mutableSetOf()) { it.id }
        val shelfRefs = database.shelfDao().getAllBookShelfCrossRefs().first()
            .filter { it.shelfId in activeShelfIds }
            .map { ref -> BookShelfRef(bookId = ref.bookId, shelfId = ref.shelfId, addedAt = ref.addedAt) }
        val tags = database.tagDao().getAllTags().first().map { it.toSharedTag() }
        SharedLibrarySnapshot(
            books = books,
            shelfRecords = shelves,
            shelfRefs = shelfRefs,
            tags = tags,
        )
    }
}
