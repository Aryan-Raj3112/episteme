package com.aryan.reader.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudiobookMergeTest {

    @Test
    fun mergesLaterChaptersIntoExistingBookAndKeepsPosition() {
        val existing = audiobook(
            bookId = "existing",
            title = "Krieger des Feuers",
            positionMs = 500L,
            parts = listOf(part(2, "02.mp3", duration = 1_000L, offset = 0L, id = "existing-p2")),
            chapters = listOf(
                SharedAudiobookChapter(
                    chapterId = "manual-chapter",
                    title = "Chapter Two",
                    startMs = 100L,
                    endMs = 900L,
                    partId = "existing-p2",
                    source = SharedAudiobookChapterSource.MANUAL,
                ),
            ),
        )
        val incoming = audiobook(
            bookId = "incoming",
            title = "Krieger des Feuers",
            album = "Die Nebelgeborenen 2",
            parts = listOf(
                part(1, "01.mp3", id = "incoming-p1"),
                part(2, "02.mp3", id = "incoming-p2"),
                part(3, "03.mp3", id = "incoming-p3"),
            ),
        )

        val result = mergeSharedAudiobook(existing, incoming)

        assertTrue(result.didAddParts)
        assertEquals(2, result.addedPartCount)
        assertEquals("existing", result.audiobook.bookId)
        assertEquals("Die Nebelgeborenen 2", result.audiobook.album)
        assertEquals(listOf("Part 01", "Part 02", "Part 03"), result.audiobook.parts.map { it.title })
        assertEquals(listOf(0L, 1_000L, 2_000L), result.audiobook.parts.map { it.startOffsetMs })
        assertEquals(3_000L, result.audiobook.durationMs)
        assertEquals(1_500L, result.audiobook.positionMs)
        assertEquals("existing-p2", result.audiobook.parts[1].partId)
        assertEquals(1_100L, result.audiobook.chapters.first { it.chapterId == "manual-chapter" }.startMs)
        assertEquals(1_900L, result.audiobook.chapters.first { it.chapterId == "manual-chapter" }.endMs)
    }

    @Test
    fun mergingTheSameFilesAgainIsIdempotent() {
        val existing = audiobook(
            bookId = "existing",
            parts = listOf(part(1, "01.mp3", id = "existing-p1")),
        )
        val incoming = audiobook(
            bookId = "incoming",
            parts = listOf(
                part(1, "01.mp3", id = "incoming-p1"),
                part(2, "02.mp3", id = "incoming-p2"),
                part(3, "03.mp3", id = "incoming-p3"),
            ),
        )
        val first = mergeSharedAudiobook(existing, incoming)
        val second = mergeSharedAudiobook(first.audiobook, incoming)

        assertTrue(first.didAddParts)
        assertEquals(2, first.addedPartCount)
        assertFalse(second.didAddParts)
        assertEquals(first.audiobook, second.audiobook)
    }

    @Test
    fun legacyRowsWithoutSourceUriStillDeduplicateByTitleAndDuration() {
        val existing = audiobook(
            bookId = "existing",
            parts = listOf(
                part(
                    number = 2,
                    fileName = "02 - part_2.mp3",
                    title = "Part 2",
                    duration = 1_000L,
                    offset = 0L,
                    id = "legacy-p2",
                    source = null,
                    managedPath = "/data/audiobooks/existing/02 - part_2.mp3",
                ),
            ),
        )
        val incoming = audiobook(
            bookId = "incoming",
            parts = listOf(
                part(1, "01.mp3", id = "incoming-p1"),
                part(2, "02.mp3", id = "incoming-p2"),
                part(3, "03.mp3", id = "incoming-p3"),
            ),
        )

        val result = mergeSharedAudiobook(existing, incoming)

        assertEquals(2, result.addedPartCount)
        assertEquals(listOf(0L, 1_000L, 2_000L), result.audiobook.parts.map { it.startOffsetMs })
        assertEquals("legacy-p2", result.audiobook.parts[1].partId)
    }

    @Test
    fun insertingAnEarlierPartMovesPositionToTheSameLocalPlaybackPoint() {
        val existing = audiobook(
            bookId = "existing",
            positionMs = 1_500L,
            parts = listOf(
                part(2, "02.mp3", duration = 2_000L, offset = 0L, id = "existing-p2"),
                part(3, "03.mp3", duration = 2_000L, offset = 2_000L, id = "existing-p3"),
            ),
        )
        val incoming = audiobook(
            bookId = "incoming",
            parts = listOf(
                part(1, "01.mp3", duration = 1_000L, id = "incoming-p1"),
                part(2, "02.mp3", duration = 2_000L, id = "incoming-p2"),
                part(3, "03.mp3", duration = 2_000L, id = "incoming-p3"),
            ),
        )

        val merged = mergeSharedAudiobook(existing, incoming).audiobook
        val activePart = merged.parts.getOrNull(merged.partIndexAt(merged.positionMs))

        assertEquals("Part 02", activePart?.title)
        assertEquals(1_500L, merged.positionMs - activePart!!.startOffsetMs)
        assertEquals(5_000L, merged.durationMs)
    }

    @Test
    fun `part filenames share a book key only when they carry a part marker`() {
        assertEquals("dieerbindesüberlebenden", sharedAudiobookSeriesKey("Die Erbin des Überlebenden - Teil 02.mp3"))
        assertEquals("kriegerdesfeuers", sharedAudiobookSeriesKey("Krieger des Feuers - Part 02.mp3"))
        assertEquals("dieerbin", sharedAudiobookSeriesKey("01 - Die Erbin - Part 01.m4b"))
        assertEquals("dieerbindesüberlebenden", sharedAudiobookBaseTitleKey("Die Erbin des Überlebenden - Teil 01"))
        assertEquals("drno", sharedAudiobookSeriesKey("Dr. No - Part 2.mp3"))
        assertEquals("drno", sharedAudiobookBaseTitleKey("Dr. No"))
        assertNull(sharedAudiobookSeriesKey("Just A Normal Book.mp3"))
        assertNull(sharedAudiobookSeriesKey("Chapter 1.mp3"))
    }

    private fun audiobook(
        bookId: String,
        title: String = "Audiobook",
        album: String? = null,
        positionMs: Long = 0L,
        parts: List<SharedAudiobookPart>,
        chapters: List<SharedAudiobookChapter> = emptyList(),
    ): SharedAudiobook = SharedAudiobook(
        bookId = bookId,
        filePath = parts.first().filePath,
        format = "AUDIOBOOK",
        title = title,
        album = album,
        durationMs = parts.sumOf { it.durationMs },
        positionMs = positionMs,
        coverPath = "/covers/$bookId.jpg",
        addedAt = 1_000L,
        playbackSpeed = 1.25f,
        parts = parts,
        chapters = chapters,
    )

    private fun part(
        number: Int,
        fileName: String,
        title: String = "Part 0$number",
        duration: Long = 1_000L,
        offset: Long = (number - 1) * 1_000L,
        id: String = "part-$number",
        source: String? = "content://audiobooks/$fileName",
        managedPath: String = "/data/audiobooks/copied/$fileName",
    ): SharedAudiobookPart = SharedAudiobookPart(
        partId = id,
        filePath = managedPath,
        fileName = fileName,
        title = title,
        durationMs = duration,
        startOffsetMs = offset,
        trackNumber = number,
        sourceUri = source,
    )
}
