package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.BookShelfRef
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.LibraryMutationStore
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.Tag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * The phone's snapshot store: the half of the Android host that is not Android-specific.
 * It decides what an agent reads, what a save keeps for undo, and which shelf rows get
 * written — so it is tested here rather than on a device.
 */
class AgentMobileLibraryStoreTest {

    private class FakeMutations : LibraryMutationStore {
        val createdShelves = mutableListOf<ShelfRecord>()
        val renamedShelves = mutableListOf<Pair<String, String>>()
        val deletedShelves = mutableListOf<String>()
        val addedBooks = mutableListOf<Pair<String, Set<String>>>()
        val removedBooks = mutableListOf<Pair<String, Set<String>>>()
        val createdTags = mutableListOf<Tag>()
        val deletedTags = mutableListOf<String>()

        override suspend fun createShelf(record: ShelfRecord, createdAt: Long) { createdShelves += record }
        override suspend fun addBooksToShelf(shelfId: String, bookIds: Set<String>) {
            addedBooks += shelfId to bookIds
        }
        override suspend fun renameShelf(shelfId: String, name: String) { renamedShelves += shelfId to name }
        override suspend fun deleteShelf(shelfId: String) { deletedShelves += shelfId }
        override suspend fun removeBooksFromShelf(shelfId: String, bookIds: Set<String>) {
            removedBooks += shelfId to bookIds
        }
        override suspend fun findTagByName(name: String): Tag? = createdTags.firstOrNull { it.name == name }
        override suspend fun createTag(tag: Tag, createdAt: Long) { createdTags += tag }
        override suspend fun assignTagToBooks(tagId: String, bookIds: Set<String>) = Unit
        override suspend fun removeTagFromBooks(tagId: String, bookIds: Set<String>) = Unit
        override suspend fun deleteTag(tagId: String) { deletedTags += tagId }
    }

    private fun book(id: String) = BookItem(
        id = id,
        type = FileType.EPUB,
        displayName = "$id.epub",
        path = "content://books/$id",
        timestamp = 1_700_000_000_000L,
    )

    @Test
    fun `a phone with nothing written yet is seeded from the library, once`() = runTest {
        var stored: String? = null
        var seeds = 0
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
            initialSnapshot = { seeds += 1; SharedLibrarySnapshot(books = listOf(book("a"))) },
        )

        assertEquals(listOf("a"), store.load().books.map { it.id })
        assertEquals(listOf("a"), store.load().books.map { it.id })
        assertEquals(1, seeds)
        assertTrue(stored!!.contains("\"a\""), "the seed is written so the next read is the same picture")
    }

    @Test
    fun `a saved snapshot comes back and the one before it is kept for undo`() = runTest {
        var stored: String? = null
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
            initialSnapshot = { SharedLibrarySnapshot(books = listOf(book("a"))) },
            nowMillis = { 42L },
        )

        store.save(store.load().copy(books = listOf(book("a"), book("b"))), "agent:library.import")
        val reloaded = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
        ).load()

        assertEquals(listOf("a", "b"), reloaded.books.map { it.id })
        val backup = store.backups(1).single()
        assertEquals("agent:library.import", backup.reason)
        assertEquals(listOf("a"), store.restoreBackup(null).books.map { it.id })
    }

    @Test
    fun `a shelf the agent created becomes a row the shelf screen reads`() = runTest {
        val mutations = FakeMutations()
        var stored: String? = null
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = mutations,
            initialSnapshot = { SharedLibrarySnapshot(books = listOf(book("a"))) },
        )

        val shelf = ShelfRecord(id = "s1", name = "Reading list", modifiedAt = 1L)
        store.save(
            store.load().copy(
                shelfRecords = listOf(shelf),
                shelfRefs = listOf(BookShelfRef(bookId = "a", shelfId = "s1", addedAt = 5L)),
                tags = listOf(Tag(id = "t1", name = "read", color = 7)),
            ),
            "agent:shelves.create",
        )

        assertEquals(listOf(shelf), mutations.createdShelves)
        assertEquals(listOf("s1" to setOf("a")), mutations.addedBooks)
        assertEquals(listOf("t1"), mutations.createdTags.map { it.id })
        assertTrue(mutations.renamedShelves.isEmpty())
    }

    @Test
    fun `only what changed reaches the tables`() = runTest {
        val mutations = FakeMutations()
        var stored: String? = null
        val shelf = ShelfRecord(id = "s1", name = "Old", modifiedAt = 1L)
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = mutations,
            initialSnapshot = {
                SharedLibrarySnapshot(
                    books = listOf(book("a")),
                    shelfRecords = listOf(shelf),
                    shelfRefs = listOf(BookShelfRef(bookId = "a", shelfId = "s1", addedAt = 1L)),
                )
            },
        )

        val current = store.load()
        store.save(current.copy(shelfRecords = listOf(shelf.copy(name = "New"))), "agent:shelves.rename")

        assertEquals(listOf("s1" to "New"), mutations.renamedShelves)
        assertTrue(mutations.createdShelves.isEmpty(), "an unchanged shelf must not be recreated")
        assertTrue(mutations.addedBooks.isEmpty(), "an unchanged membership must not be re-added")

        store.save(store.load().copy(shelfRecords = emptyList(), shelfRefs = emptyList()), "agent:shelves.delete")
        assertEquals(listOf("s1"), mutations.deletedShelves)
    }

    @Test
    fun `a reader setting written through the snapshot reaches the reader`() = runTest {
        val applied = mutableListOf<SharedLibrarySnapshot>()
        var stored: String? = null
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
            initialSnapshot = { SharedLibrarySnapshot(books = listOf(book("a"))) },
            applyReaderDefaults = { snapshot -> applied += snapshot },
        )

        store.save(store.load(), "agent:library.rename")
        assertTrue(applied.isEmpty(), "a save that leaves reader settings alone must not touch them")

        val louder = store.load().copy(
            readerDefaultSettings = store.load().readerDefaultSettings.copy(fontSize = 26),
        )
        store.save(louder, "agent:settings.set")

        assertEquals(1, applied.size, "the new defaults reach the reader exactly once")
        assertEquals(26, applied.single().readerDefaultSettings.fontSize)
    }

    @Test
    fun `a live library shows books the app added, not the snapshot it was seeded from`() = runTest {
        var stored: String? = null
        var room = listOf(book("a"))
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
            initialSnapshot = { SharedLibrarySnapshot(books = room) },
            liveLibraries = true,
        )

        assertEquals(listOf("a"), store.load().books.map { it.id })

        // The app imports a book on its own; the agent must see it without being told.
        room = listOf(book("a"), book("b"))

        assertEquals(listOf("a", "b"), store.load().books.map { it.id })
    }

    @Test
    fun `a live library keeps a book the agent added and the tables never learned about`() = runTest {
        var stored: String? = null
        var room = listOf(book("a"))
        val store = AgentMobileLibraryStore(
            read = { stored },
            write = { stored = it },
            libraryMutations = FakeMutations(),
            initialSnapshot = { SharedLibrarySnapshot(books = room) },
            liveLibraries = true,
        )

        // An agent adds a book by id; the row is not in the tables this store reads.
        store.save(
            SharedLibrarySnapshot(books = listOf(book("a"), book("agent-only"))),
            "agent:library.update",
        )
        room = listOf(book("a"), book("b"))

        assertEquals(
            listOf("a", "b", "agent-only"),
            store.load().books.map { it.id },
            "the tables come first, and the agent's own additions ride on top",
        )
    }

    @Test
    fun `restoring a backup that does not exist is not found`() = runTest {
        val store = AgentMobileLibraryStore(
            read = { null },
            write = {},
            libraryMutations = FakeMutations(),
            initialSnapshot = { SharedLibrarySnapshot() },
        )

        val failure = runCatching { store.restoreBackup("missing") }.exceptionOrNull()

        assertTrue(failure is AgentFailure)
        assertEquals(AgentErrorCode.NotFound, (failure as AgentFailure).code)
        assertEquals("id", failure.field)
        assertNull(store.backups(10).firstOrNull())
    }
}
