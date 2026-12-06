package com.aryan.reader.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedAudiobookImportTest {
    @Test
    fun `a successful audiobook import projects into Listen only`() {
        val request = SharedAudiobookImportRequest(
            bookId = "audio-1",
            filePath = "/imports/story.m4b",
            displayName = "story.m4b",
            format = "M4B",
            metadata = SharedAudiobookImportMetadata(
                title = "The Story",
                author = "Author",
                album = "Series",
                narrator = "Narrator",
                durationMs = 120_000L,
            ),
            addedAt = 42L,
            fileSize = 99L,
        )

        val result = SharedReaderScreenState().withAudiobookImportedToLibrary(request)

        assertEquals(SharedAudiobookImportStatus.ADDED, result.status)
        assertTrue(result.wasAdded)
        assertEquals(listOf("audio-1"), result.state.audiobooks.map { it.bookId })
        assertTrue(result.state.rawLibraryBooks.isEmpty())
        assertTrue(result.state.recentBooks.isEmpty())
        assertTrue(result.state.libraryBooks.isEmpty())
    }

    @Test
    fun `same audiobook id or path is a duplicate and does not mutate state`() {
        val first = SharedAudiobookImportRequest(
            bookId = "audio-1",
            filePath = "/imports/story.m4b",
            displayName = "story.m4b",
            format = "M4B",
            addedAt = 1L,
        )
        val imported = SharedReaderScreenState().withAudiobookImportedToLibrary(first)
        val duplicateById = imported.state.withAudiobookImportedToLibrary(
            first.copy(filePath = "/imports/renamed.m4b", displayName = "renamed.m4b", addedAt = 2L)
        )
        val duplicateByPath = imported.state.withAudiobookImportedToLibrary(
            first.copy(bookId = "audio-2", addedAt = 3L)
        )

        assertEquals(SharedAudiobookImportStatus.DUPLICATE, duplicateById.status)
        assertEquals(SharedAudiobookImportStatus.DUPLICATE, duplicateByPath.status)
        assertEquals(imported.state, duplicateById.state)
        assertEquals(imported.state, duplicateByPath.state)
        assertFalse(duplicateById.wasAdded)
    }

    @Test
    fun `an existing library projection also blocks audiobook reimport`() {
        val existing = BookItem(
            id = "audio-1",
            path = "/imports/story.m4b",
            type = FileType.AUDIOBOOK,
            displayName = "story.m4b",
            timestamp = 1L,
        )
        val result = SharedReaderScreenState(
            rawLibraryBooks = listOf(existing),
            libraryBooks = listOf(existing),
            recentBooks = listOf(existing),
        ).withAudiobookImportedToLibrary(
            SharedAudiobookImportRequest(
                bookId = "audio-1",
                filePath = "/imports/renamed.m4b",
                displayName = "renamed.m4b",
                format = "M4B",
                addedAt = 2L,
            )
        )

        assertEquals(SharedAudiobookImportStatus.DUPLICATE, result.status)
        assertEquals(listOf(existing), result.state.rawLibraryBooks)
    }


    @Test
    fun `importing remaining chapters merges into the existing listen book`() {
        val existing = SharedAudiobook(
            bookId = "audio-1",
            filePath = "content://book/02.mp3",
            format = "AUDIOBOOK",
            title = "Krieger des Feuers",
            album = "Die Nebelgeborenen 2",
            durationMs = 1_000L,
            positionMs = 400L,
            addedAt = 10L,
            playbackSpeed = 1.5f,
            parts = listOf(
                SharedAudiobookPart(
                    partId = "audio-1-p2",
                    filePath = "content://book/02.mp3",
                    fileName = "02.mp3",
                    title = "Part 02",
                    durationMs = 1_000L,
                    startOffsetMs = 0L,
                    trackNumber = 2,
                    sourceUri = "content://book/02.mp3",
                ),
            ),
        )
        val incoming = existing.copy(
            bookId = "audio-2",
            positionMs = 0L,
            playbackSpeed = 1f,
            parts = listOf(1, 2, 3).map { number ->
                SharedAudiobookPart(
                    partId = "audio-2-p$number",
                    filePath = "content://book/0$number.mp3",
                    fileName = "0$number.mp3",
                    title = "Part 0$number",
                    durationMs = 1_000L,
                    startOffsetMs = (number - 1) * 1_000L,
                    trackNumber = number,
                    sourceUri = "content://book/0$number.mp3",
                )
            },
        )

        val result = SharedReaderScreenState(audiobooks = listOf(existing))
            .withAudiobookImportedToLibrary(incoming)

        assertEquals(SharedAudiobookImportStatus.ADDED, result.status)
        assertEquals(1, result.state.audiobooks.size)
        val merged = result.state.audiobooks.single()
        assertEquals("audio-1", merged.bookId)
        assertEquals(1.5f, merged.playbackSpeed)
        assertEquals(3, merged.parts.size)
        assertEquals(3_000L, merged.durationMs)
        assertEquals(listOf(0L, 1_000L, 2_000L), merged.parts.map { it.startOffsetMs })
    }


    @Test
    fun `untagged chapters with different import ids merge by base title`() {
        val existing = SharedAudiobook(
            bookId = "audio-1",
            filePath = "/imports/Teil 01.mp3",
            format = "AUDIOBOOK",
            title = "Die Erbin des Überlebenden",
            durationMs = 500L,
            positionMs = 200L,
            addedAt = 10L,
            parts = listOf(
                SharedAudiobookPart(
                    partId = "audio-1-p1",
                    filePath = "/imports/Teil 01.mp3",
                    fileName = "Die Erbin des Überlebenden - Teil 01.mp3",
                    title = "Teil 01",
                    durationMs = 500L,
                    startOffsetMs = 0L,
                    trackNumber = 1,
                ),
            ),
        )
        val incoming = SharedAudiobook(
            bookId = "audio-2",
            filePath = "/imports/Teil 02.mp3",
            format = "AUDIOBOOK",
            title = "Die Erbin des Überlebenden - Teil 02",
            durationMs = 500L,
            addedAt = 20L,
            parts = listOf(
                SharedAudiobookPart(
                    partId = "audio-2-p1",
                    filePath = "/imports/Teil 02.mp3",
                    fileName = "Die Erbin des Überlebenden - Teil 02.mp3",
                    title = "Teil 02",
                    durationMs = 500L,
                    startOffsetMs = 0L,
                    trackNumber = 2,
                ),
            ),
        )

        val result = SharedReaderScreenState(audiobooks = listOf(existing))
            .withAudiobookImportedToLibrary(incoming)

        assertEquals(SharedAudiobookImportStatus.ADDED, result.status)
        val merged = result.state.audiobooks.single()
        assertEquals("audio-1", merged.bookId)
        assertEquals(1_000L, merged.durationMs)
        assertEquals(listOf("Teil 01", "Teil 02"), merged.parts.map { it.title })
        assertEquals(200L, merged.positionMs)
    }

    @Test
    fun `invalid import does not create audiobook or library item`() {
        val result = SharedReaderScreenState().withAudiobookImportedToLibrary(
            SharedAudiobookImportRequest(
                bookId = "",
                filePath = "",
                displayName = "",
                format = "M4B",
                addedAt = 1L,
            )
        )

        assertEquals(SharedAudiobookImportStatus.INVALID, result.status)
        assertTrue(result.state.audiobooks.isEmpty())
        assertTrue(result.state.rawLibraryBooks.isEmpty())
        assertNotNull(result.message)
    }
}
