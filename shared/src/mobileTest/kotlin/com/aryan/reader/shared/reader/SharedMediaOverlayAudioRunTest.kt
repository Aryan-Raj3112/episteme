package com.aryan.reader.shared.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where a chapter is cut into player items, and how a clock position maps back to a clip.
 *
 * The cut is not cosmetic: every item boundary is a decoder flush, and a flush costs an Opus stream
 * its first 80 ms. So these tests are about a sound, not about tidiness — a run that ends too early
 * is a clipped word.
 */
class SharedMediaOverlayAudioRunTest {

    private fun clip(
        index: Int,
        beginMs: Long,
        endMs: Long?,
        audioPath: String? = "OEBPS/Audio/a.mp4"
    ) = SharedMediaOverlayClip(
        parId = "p$index",
        clipIndex = index,
        textHref = "OEBPS/Text/c.xhtml",
        elementId = "t$index",
        audioPath = audioPath,
        clipBeginMs = beginMs,
        clipEndMs = endMs,
        epubTypes = emptySet(),
        seqDepth = 1
    )

    // --- where the player items are cut ------------------------------------------------------

    @Test
    fun `consecutive clips over one file are a single run`() {
        val clips = listOf(clip(0, 0, 2_000), clip(1, 2_000, 5_000), clip(2, 5_000, 6_500))
        val runs = clips.audioRuns()
        assertEquals(1, runs.size)
        assertEquals(0, runs[0].firstPlaybackIndex)
        assertEquals(2, runs[0].lastPlaybackIndex)
        assertEquals(0L, runs[0].startMs)
        assertEquals(6_500L, runs[0].endMs)
    }

    /**
     * A hole between two `par`s is un-narrated audio, not a reason to restart the decoder. Splitting
     * here would put a flush inside the chapter — and the first word after the hole would go with it.
     */
    @Test
    fun `a gap between two clips does not split the run`() {
        val clips = listOf(clip(0, 1_000, 2_000), clip(1, 3_500, 4_000))
        val runs = clips.audioRuns()
        assertEquals(1, runs.size)
        assertEquals(1_000L, runs[0].startMs)
        assertEquals(4_000L, runs[0].endMs)
    }

    @Test
    fun `a different file starts a new run`() {
        val clips = listOf(
            clip(0, 0, 2_000),
            clip(1, 2_000, 3_000),
            clip(2, 0, 1_000, audioPath = "OEBPS/Audio/b.mp4")
        )
        val runs = clips.audioRuns()
        assertEquals(2, runs.size)
        assertEquals(0..1, runs[0].firstPlaybackIndex..runs[0].lastPlaybackIndex)
        assertEquals(2, runs[1].firstPlaybackIndex)
        assertEquals("OEBPS/Audio/b.mp4", runs[1].audioPath)
    }

    @Test
    fun `a clip with no audio is not bridgeable and ends the run`() {
        val clips = listOf(clip(0, 0, 2_000), clip(1, 2_000, 3_000, audioPath = null), clip(2, 3_000, 4_000))
        val runs = clips.audioRuns()
        assertEquals(2, runs.size)
        assertEquals(0, runs[0].lastPlaybackIndex)
        assertEquals(2, runs[1].firstPlaybackIndex)
    }

    @Test
    fun `an unbounded last clip leaves the run unbounded`() {
        val runs = listOf(clip(0, 0, 2_000), clip(1, 2_000, null)).audioRuns()
        assertEquals(1, runs.size)
        assertEquals(null, runs[0].endMs)
    }

    @Test
    fun `nothing playable produces no runs`() {
        assertTrue(emptyList<SharedMediaOverlayClip>().audioRuns().isEmpty())
        assertTrue(listOf(clip(0, 0, 1_000, audioPath = "  ")).audioRuns().isEmpty())
    }

    // --- the way back: clock to clip ---------------------------------------------------------

    @Test
    fun `a position resolves to the clip that is being spoken`() {
        val clips = listOf(clip(0, 0, 2_000), clip(1, 2_000, 5_000), clip(2, 5_000, 6_500))
        val run = clips.audioRuns().single()
        assertEquals(0, run.playbackIndexAt(0, clips))
        assertEquals(0, run.playbackIndexAt(1_999, clips))
        assertEquals(1, run.playbackIndexAt(2_000, clips))
        assertEquals(1, run.playbackIndexAt(2_001, clips))
        assertEquals(2, run.playbackIndexAt(6_499, clips))
        assertEquals(2, run.playbackIndexAt(9_000, clips))
    }

    /**
     * A position inside a gap holds the previous line rather than clearing the highlight: the reader
     * is still looking at the sentence they just heard, and a blank highlight for a pause would
     * flicker on every paragraph.
     */
    @Test
    fun `a position in a gap holds the previous clip`() {
        val clips = listOf(clip(0, 1_000, 2_000), clip(1, 4_000, 5_000))
        val run = clips.audioRuns().single()
        assertEquals(0, run.playbackIndexAt(3_000, clips))
        assertEquals(0, run.playbackIndexAt(999, clips))
    }

    @Test
    fun `a run only answers for its own clips`() {
        val clips = listOf(
            clip(0, 0, 1_000),
            clip(1, 0, 1_000, audioPath = "OEBPS/Audio/b.mp4"),
            clip(2, 1_000, 2_000, audioPath = "OEBPS/Audio/b.mp4")
        )
        val runs = clips.audioRuns()
        assertEquals(1, runs[1].playbackIndexAt(0, clips))
        assertEquals(2, runs[1].playbackIndexAt(1_500, clips))
    }

    /** A clipped item reports positions relative to its own start, so the file time is a shift. */
    @Test
    fun `a player position becomes a file position by the run start`() {
        val run = listOf(clip(0, 26_320, 29_320)).audioRuns().single()
        assertEquals(26_320L, run.filePositionMs(0))
        assertEquals(27_320L, run.filePositionMs(1_000))
        // A clipped item can report a moment before its own start while it settles; it must not
        // resolve to the previous chapter's last word.
        assertEquals(26_320L, run.filePositionMs(-40))
    }

    @Test
    fun `a seek inside a run is relative to it`() {
        val clips = listOf(clip(0, 10_000, 12_000), clip(1, 12_000, 14_000))
        val run = clips.audioRuns().single()
        assertEquals(0L, run.seekPositionMs(clips[0]))
        assertEquals(2_000L, run.seekPositionMs(clips[1]))
    }

    /**
     * A skip pre-rolls so the decoder discards audio that is already past, not the first word
     * (see `NARRATION_SEEK_PRE_ROLL_MS` on Android), but a pre-roll cannot reach before the run.
     */
    @Test
    fun `a pre-roll never seeks before the start of the run`() {
        val clips = listOf(clip(0, 10_000, 12_000), clip(1, 12_000, 14_000))
        val run = clips.audioRuns().single()
        assertEquals(0L, run.seekPositionMs(clips[0], preRollMs = 100))
        assertEquals(1_900L, run.seekPositionMs(clips[1], preRollMs = 100))
    }

    @Test
    fun `a playback index finds its run and an absent one finds nothing`() {
        val clips = listOf(clip(0, 0, 1_000), clip(1, 0, 1_000, audioPath = "OEBPS/Audio/b.mp4"))
        val runs = clips.audioRuns()
        assertEquals(0, runs.runIndexOf(0))
        assertEquals(1, runs.runIndexOf(1))
        assertEquals(-1, runs.runIndexOf(2))
    }
}
