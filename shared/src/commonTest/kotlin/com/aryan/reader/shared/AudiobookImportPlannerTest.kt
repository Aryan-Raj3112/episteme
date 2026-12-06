package com.aryan.reader.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudiobookImportPlannerTest {
    private val sample = listOf(
        probe(1, "Die Erbin des Überlebenden – Teil 01", 698_600L),
        probe(2, "Die Erbin des Überlebenden – Teil 02", 680_100L),
        probe(3, "Die Erbin des Überlebenden – Teil 03", 560_000L),
    )

    @Test
    fun performerFirstGroupsAllPartsIntoOneBook() {
        val plan = planSharedAudiobookImport(
            probes = sample,
            roleConvention = SharedAudiobookTagRoleConvention.PERFORMER_FIRST,
        )

        assertEquals(1, plan.books.size)
        val book = plan.books.single()
        assertEquals("Die Nebelgeborenen – Band 2: Krieger des Feuers", book.title)
        assertEquals(listOf("Brandon Sanderson"), book.authors)
        assertEquals(listOf("Detlef Bierstedt"), book.narrators)
        assertEquals(3, book.parts.size)
        assertEquals(
            listOf(
                "Die Erbin des Überlebenden – Teil 01",
                "Die Erbin des Überlebenden – Teil 02",
                "Die Erbin des Überlebenden – Teil 03",
            ),
            book.parts.map { it.title },
        )
        assertEquals(1_938_700L, book.durationMs)
        assertEquals(3, book.chapters.size)
        assertEquals("Die Nebelgeborenen", book.seriesName)
        assertEquals(2f, book.seriesIndex)
    }

    @Test
    fun standardConventionKeepsArtistAsAuthor() {
        val plan = planSharedAudiobookImport(sample, roleConvention = SharedAudiobookTagRoleConvention.STANDARD)

        val book = plan.books.single()
        assertEquals(listOf("Detlef Bierstedt"), book.authors)
        assertEquals(listOf("Brandon Sanderson"), book.narrators)
    }

    @Test
    fun aggregateTimelineMapsPartsAndChapters() {
        val book = planSharedAudiobookImport(
            sample,
            roleConvention = SharedAudiobookTagRoleConvention.PERFORMER_FIRST,
        ).books.single().toSharedAudiobook(addedAt = 10L)

        assertEquals(listOf(0L, 698_600L, 1_378_700L), book.effectiveParts.map { it.startOffsetMs })
        assertEquals(1, book.partIndexAt(700_000L))
        assertEquals(1_400L, book.partLocalPosition(700_000L))
        assertEquals("Die Erbin des Überlebenden – Teil 02", book.chapterAt(700_000L)?.title)
        assertEquals(1_379_700L, book.bookPositionForPart(2, 1_000L))
        assertEquals(3, book.toPlaybackRequest().parts.size)
    }

    @Test
    fun aggregateImportNeverProjectsIntoNormalLibrary() {
        val book = planSharedAudiobookImport(
            sample,
            roleConvention = SharedAudiobookTagRoleConvention.PERFORMER_FIRST,
        ).books.single().toSharedAudiobook(addedAt = 10L)

        val result = SharedReaderScreenState().withAudiobookImportedToLibrary(book)

        assertEquals(SharedAudiobookImportStatus.ADDED, result.status)
        assertEquals(1, result.state.audiobooks.size)
        assertTrue(result.state.rawLibraryBooks.isEmpty())
        assertTrue(result.state.libraryBooks.isEmpty())
        assertTrue(result.state.recentBooks.isEmpty())
        assertTrue(result.state.openTabs.isEmpty())
    }

    @Test
    fun duplicateAggregateDoesNotMutateState() {
        val book = planSharedAudiobookImport(sample).books.single().toSharedAudiobook(addedAt = 10L)
        val imported = SharedReaderScreenState().withAudiobookImportedToLibrary(book).state

        val duplicate = imported.withAudiobookImportedToLibrary(book)

        assertEquals(SharedAudiobookImportStatus.DUPLICATE, duplicate.status)
        assertEquals(imported, duplicate.state)
    }

    private fun probe(index: Int, title: String, durationMs: Long) = SharedAudiobookProbe(
        sourceUri = "file:///books/part-$index.mp3",
        displayName = "part-$index.mp3",
        folderPath = "Krieger des Feuers",
        relativePath = "Krieger des Feuers/part-$index.mp3",
        title = title,
        album = "Die Nebelgeborenen – Band 2: Krieger des Feuers",
        artist = "Detlef Bierstedt",
        albumArtist = "Detlef Bierstedt",
        composer = "Brandon Sanderson",
        trackNumber = index,
        durationMs = durationMs,
    )
}
