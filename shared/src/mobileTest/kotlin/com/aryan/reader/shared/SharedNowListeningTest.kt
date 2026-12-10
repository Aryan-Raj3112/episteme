package com.aryan.reader.shared

import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the reader treats as a live listen session, and what that does to read-aloud.
 *
 * The costly mistakes here are the two quiet ones: a paused session that stops counting (resume
 * then lands on top of read-aloud) and a finished session that keeps counting (read-aloud stays
 * unavailable until the app restarts). Both are covered below, along with the guard that keeps
 * read-aloud from ever making itself look like listening.
 */
class SharedNowListeningTest {

    private fun audiobook(
        bookId: String? = "audio-1",
        isPlaying: Boolean = true,
        positionMs: Long = 30_000L,
        durationMs: Long = 600_000L,
        error: String? = null,
    ) = SharedAudiobookPlaybackState(
        connected = true,
        bookId = bookId,
        title = "The Book",
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        error = error,
    )

    private fun listenTts(
        bookId: String? = "book-1",
        playbackSource: String = SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK,
        isPlaying: Boolean = true,
        sessionFinished: Boolean = false,
        sessionEndedByStop: Boolean = false,
        chapterIndex: Int? = null,
        totalChapters: Int? = null,
        currentChunkIndex: Int = 4,
        totalChunks: Int = 10,
    ) = SharedTtsPlaybackSnapshot(
        playbackSource = playbackSource,
        bookId = bookId,
        bookTitle = "The Book",
        isPlaying = isPlaying,
        chapterTitle = "Chapter 2",
        chapterIndex = chapterIndex,
        totalChapters = totalChapters,
        currentChunkIndex = currentChunkIndex,
        totalChunks = totalChunks,
        sessionFinished = sessionFinished,
        sessionEndedByStop = sessionEndedByStop,
    )

    private val narration = SharedMediaOverlayPlaybackState(
        isPlaying = true,
        spineItemIndex = 3,
        clipIndex = 1,
        clipStartMs = 1_000L,
        clipEndMs = 5_000L,
        positionMs = 3_000L,
        bookTitle = "The Book",
    )

    @Test
    fun playingAudiobookIsLive() {
        val state = sharedNowListeningBarState(
            audiobook = audiobook(),
            listenTts = null,
            narration = null,
        )!!

        assertEquals(SharedListeningActivity.IMPORTED_AUDIOBOOK, state.activity)
        assertEquals("The Book", state.title)
        // An imported audiobook reports a book, not a chapter; the bar labels the source.
        assertNull(state.subtitle)
        assertTrue(state.isPlaying)
        assertEquals(0.05f, state.progress)
        assertTrue(SharedNowListeningAction.STOP in state.actions)
    }

    @Test
    fun pausedAudiobookStillBlocksReadAloud() {
        val state = sharedNowListeningBarState(
            audiobook = audiobook(isPlaying = false),
            listenTts = null,
            narration = null,
        )

        assertEquals(SharedReaderTtsAvailability.BLOCKED_BY_LISTEN, sharedReaderTtsAvailability(state))
    }

    @Test
    fun finishedAudiobookNoLongerBlocksReadAloud() {
        val state = sharedNowListeningBarState(
            audiobook = audiobook(isPlaying = false, positionMs = 599_500L),
            listenTts = null,
            narration = null,
        )

        assertNull(state)
        assertEquals(SharedReaderTtsAvailability.AVAILABLE, sharedReaderTtsAvailability(state))
    }

    @Test
    fun stoppedOrFailedAudiobookNoLongerBlocksReadAloud() {
        // Stop clears the media item, so the transport reports no book at all.
        assertNull(
            sharedNowListeningBarState(
                audiobook = audiobook(bookId = null),
                listenTts = null,
                narration = null,
            )
        )
        assertNull(
            sharedNowListeningBarState(
                audiobook = audiobook(error = "Codec error"),
                listenTts = null,
                narration = null,
            )
        )
    }

    @Test
    fun listenTtsIsLiveUntilStoppedOrFinished() {
        val state = sharedNowListeningBarState(
            audiobook = null,
            listenTts = listenTts(),
            narration = null,
        )!!

        assertEquals(SharedListeningActivity.LISTEN_TTS, state.activity)
        assertEquals("Chapter 2", state.subtitle)
        assertEquals(0.5f, state.progress)
        assertTrue(SharedNowListeningAction.SKIP_BACK in state.actions)
        assertTrue(SharedNowListeningAction.SKIP_FORWARD in state.actions)
        // Mid-chapter, so both grains are offered: a chapter jump is too coarse for "skip this
        // passage", which is what a reader reaches for while following along.
        assertTrue(SharedNowListeningAction.SKIP_CHUNK_BACK in state.actions)
        assertTrue(SharedNowListeningAction.SKIP_CHUNK_FORWARD in state.actions)

        assertNull(
            sharedNowListeningBarState(null, listenTts(sessionEndedByStop = true), narration = null)
        )
        assertNull(
            sharedNowListeningBarState(null, listenTts(sessionFinished = true), narration = null)
        )
    }

    @Test
    fun listenTransportStopsAtTheEndsOfTheSession() {
        // First passage of the first chapter: there is nothing behind it, so the bar must not
        // offer a control that would do nothing.
        val start = sharedNowListeningBarState(
            audiobook = null,
            listenTts = listenTts(
                chapterIndex = 0,
                totalChapters = 8,
                currentChunkIndex = 0,
                totalChunks = 10,
            ),
            narration = null,
        )!!
        assertFalse(SharedNowListeningAction.SKIP_BACK in start.actions)
        assertFalse(SharedNowListeningAction.SKIP_CHUNK_BACK in start.actions)
        assertTrue(SharedNowListeningAction.SKIP_FORWARD in start.actions)
        assertTrue(SharedNowListeningAction.SKIP_CHUNK_FORWARD in start.actions)

        val end = sharedNowListeningBarState(
            audiobook = null,
            listenTts = listenTts(
                chapterIndex = 7,
                totalChapters = 8,
                currentChunkIndex = 9,
                totalChunks = 10,
            ),
            narration = null,
        )!!
        assertTrue(SharedNowListeningAction.SKIP_BACK in end.actions)
        assertTrue(SharedNowListeningAction.SKIP_CHUNK_BACK in end.actions)
        assertFalse(SharedNowListeningAction.SKIP_FORWARD in end.actions)
        assertFalse(SharedNowListeningAction.SKIP_CHUNK_FORWARD in end.actions)

        // A single-passage chapter cannot step passages either way, but the chapter jumps remain.
        val single = sharedNowListeningBarState(
            audiobook = null,
            listenTts = listenTts(currentChunkIndex = 0, totalChunks = 1),
            narration = null,
        )!!
        assertFalse(SharedNowListeningAction.SKIP_CHUNK_FORWARD in single.actions)
    }

    @Test
    fun readerReadAloudNeverCountsAsListening() {
        // The reader tags its own sessions READER; treating one as listening would block the very
        // control that started it.
        assertNull(
            sharedNowListeningBarState(
                audiobook = null,
                listenTts = listenTts(playbackSource = SHARED_TTS_PLAYBACK_SOURCE_READER),
                narration = null,
            )
        )
        assertNull(sharedNowListeningBarState(null, listenTts(bookId = null), narration = null))
    }

    @Test
    fun publisherNarrationIsLiveUnlessTheReaderOwnsIt() {
        val state = sharedNowListeningBarState(
            audiobook = audiobook(),
            listenTts = listenTts(),
            narration = narration,
            narrationBookId = "book-1",
        )!!

        // Precedence: narration, then Listen TTS, then the imported audiobook.
        assertEquals(SharedListeningActivity.LISTEN_NARRATION, state.activity)
        assertEquals("book-1", state.bookId)

        // Reader-owned narration is controlled by the reader chrome already.
        val readerOwned = sharedNowListeningBarState(
            audiobook = null,
            listenTts = null,
            narration = narration,
            narrationIsReaderOwned = true,
        )
        assertNull(readerOwned)
    }

    @Test
    fun listenTtsOutranksTheImportedAudiobook() {
        val state = sharedNowListeningBarState(
            audiobook = audiobook(),
            listenTts = listenTts(),
            narration = null,
        )!!

        assertEquals(SharedListeningActivity.LISTEN_TTS, state.activity)
    }

    @Test
    fun hostChapterTitleWinsOverTheEngineReport() {
        val state = sharedNowListeningBarState(
            audiobook = null,
            listenTts = listenTts(),
            listenTtsChapterTitle = "Chapter 7",
            narration = null,
        )!!

        assertEquals("Chapter 7", state.subtitle)
    }

    @Test
    fun nothingListeningLeavesReadAloudAvailable() {
        assertEquals(
            SharedReaderTtsAvailability.AVAILABLE,
            sharedReaderTtsAvailability(sharedNowListeningBarState(null, null, narration = null)),
        )
    }
}