package com.aryan.reader.mediaoverlay

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aryan.reader.shared.reader.SharedMediaOverlayAudioRun
import com.aryan.reader.shared.reader.SharedMediaOverlayClip
import com.aryan.reader.shared.reader.audioRuns
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The Android playback design, on a device: **one clipped `MediaItem` per run, and the clip read off
 * the player's clock**.
 *
 * The design this replaced made every SMIL `par` its own clipped item, so `onMediaItemTransition`
 * could be the active-fragment signal — cheaper to reason about, and more expensive to hear. A
 * playlist transition resets the audio renderer, and an Opus decoder discards its 80 ms seek pre-roll
 * after every reset, so each sentence lost its first word (issue #611). The replacement rests on two
 * assumptions about the framework, and they are what this class pins:
 *
 * - a run — several `par`s over one audio file — plays as **one continuous item**, with no transition
 *   at any internal clip boundary, and
 * - a position inside a clipped item is **relative to the clip**, so `run.startMs + position` is file
 *   time and the shared run model can resolve which `par` is lit.
 *
 * The second one is the quiet one: if it stopped being true, every highlight would be out by the start
 * of the run, and nothing else in the suite would notice. It is also what makes a skip a seek to
 * `clipBegin - run.startMs` rather than to `clipBegin`.
 *
 * The audio is generated here (a small non-silent PCM WAV) so no binary fixture has to live in the
 * repo, and the runs are cut by the shared [audioRuns] rather than by a copy of the rule.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MediaOverlaySequencingInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private lateinit var archiveFile: File
    private lateinit var holder: SharedMediaOverlayArchiveHolder
    private var player: ExoPlayer? = null

    /** Long enough to hold several clips; see [mediaOverlayTestWavBytes]. */
    private val audioDurationMs = 1_200
    private val audioEntry = "OEBPS/Audio/chapter1.wav"

    @Before
    fun setUp() {
        archiveFile = File.createTempFile("mo-seq", ".epub")
        ZipOutputStream(FileOutputStream(archiveFile)).use { zip ->
            zip.putNextEntry(ZipEntry(audioEntry))
            zip.write(mediaOverlayTestWavBytes(audioDurationMs))
            zip.closeEntry()
        }
        holder = SharedMediaOverlayArchiveHolder()
        assertNull("the archive should attach cleanly", holder.attach(archiveFile))
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { player?.release() }
        player = null
        holder.close()
        archiveFile.delete()
    }

    /**
     * A clipped item reports its own length **and a position relative to that clip**.
     *
     * The length is what the reader's scrubber shows, and it is why the closed span of a run is the
     * clipping configuration. The position is the conversion the whole engine turns on: the run below
     * starts 300 ms into the file, so a file-absolute clock would read ~300 here and every highlight
     * would lag by that much.
     */
    @Test
    fun aClippedRunReportsItsOwnSpanAndItsOwnClock() {
        val run = clipsOf(300L to 900L).audioRuns().single()
        playMain(0, runItem(run))

        val clippedDuration = awaitClipDurationMs()
        // 600 ms of PCM at a fixed sample rate, so the tolerance only absorbs container rounding.
        assertTrue(
            "a run must report its own length, not the file's (was $clippedDuration ms)",
            clippedDuration in 580..620
        )
        val position = awaitPosition()
        assertTrue(
            "a clipped item must report a position relative to itself (was $position ms)",
            position in 0..150
        )
    }

    /**
     * The fix itself: four clips over one file, played as one item, with no boundary between them.
     *
     * A transition at any internal boundary is a decoder flush, and on Opus a flush costs the next
     * line its first 80 ms. The clock has to cross all four clips while the player stays on one item,
     * which is exactly the behaviour the engine now depends on for the highlight.
     */
    @Test
    fun oneRunPlaysFourClipsWithoutASingleTransition() {
        val clips = clipsOf(0L to 150L, 150L to 300L, 300L to 450L, 450L to 600L)
        val run = clips.audioRuns().single()
        val transitions = Collections.synchronizedList(mutableListOf<Int>())
        playMain(0, runItem(run)) { transitions += it }

        val filePositions = awaitEnd(run)
        assertTrue(
            "a run must not be cut into one item per clip: $transitions",
            transitions.all { it == 0 }
        )
        assertTrue("the run never reached its end: $filePositions", filePositions != null)
        assertTrue(
            "the clock never reached the last clip: $filePositions",
            (filePositions?.maxOrNull() ?: 0L) >= 450
        )
        val resolved = filePositions.orEmpty().map { run.playbackIndexAt(it, clips) }.distinct()
        assertTrue("the clock skipped a boundary: $resolved", resolved.size >= 3)
    }

    /**
     * Starting mid-run is what a resume and a transcript tap both do: `clipBegin - run.startMs`.
     *
     * The run starts at the file's beginning, so both timebases agree here and the test is about the
     * seek landing on the requested clip rather than on the item's start.
     */
    @Test
    fun playbackCanStartAtALaterClip() {
        val clips = clipsOf(0L to 150L, 150L to 300L, 300L to 450L, 450L to 600L)
        val run = clips.audioRuns().single()
        playMain(0, runItem(run), startPositionMs = run.seekPositionMs(clips[2]))

        assertEquals(2, awaitResolvedClip(run, clips, 2))
        assertEquals(0, instrumentation.runOnMainSyncWithResult { player!!.currentMediaItemIndex })
    }

    /**
     * media3 has no "silent item", and it refuses this one *inside* `setMediaItems`.
     *
     * A `MediaItem` with no URI — the shape a TTS-shaped `par` would take — fails on a null local
     * configuration in `DefaultMediaSourceFactory`. Because the throw happens while the whole playlist
     * is being handed over, one narration-less clip would cost the entire chapter rather than itself.
     * That is why `sharedMediaOverlayPlaybackPlan` drops those clips and why `audioRuns()` cannot
     * produce a run without a path. This case pins the media3 behaviour the decision rests on: if a
     * future media3 accepts a URI-less item, that filter can be simplified.
     */
    @Test
    fun media3RefusesAMediaItemWithNoUri() {
        val silent = MediaItem.Builder().setMediaId("silent").build()
        var failure: Throwable? = null
        instrumentation.runOnMainSync {
            val built = ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context).setDataSourceFactory(holder.dataSourceFactory(context))
                )
                .build()
            player = built
            failure = runCatching { built.setMediaItems(listOf(silent, runItem(clipsOf(0L to 300L).audioRuns().single())), 0, 0L) }
                .exceptionOrNull()
        }
        assertTrue(
            "media3 accepted a URI-less item, so the plan's filter has become unnecessary",
            failure != null
        )
    }

    // --- helpers ------------------------------------------------------------------------------

    /** One run, clipped to exactly the span the plan allotted it. */
    private fun runItem(run: SharedMediaOverlayAudioRun): MediaItem = MediaItem.Builder()
        .setMediaId("${run.firstPlaybackIndex}-${run.lastPlaybackIndex}")
        .setUri(MediaOverlayUri.uriFor(run.audioPath))
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(run.startMs)
                .apply { run.endMs?.let { setEndPositionMs(it) } }
                .build()
        )
        .build()

    private fun clipsOf(vararg spans: Pair<Long, Long>): List<SharedMediaOverlayClip> =
        spans.mapIndexed { index, (beginMs, endMs) ->
            SharedMediaOverlayClip(
                parId = "p$index",
                clipIndex = index,
                textHref = "OEBPS/Text/chapter1.xhtml",
                elementId = "t$index",
                audioPath = audioEntry,
                clipBeginMs = beginMs,
                clipEndMs = endMs,
                epubTypes = emptySet(),
                seqDepth = 1
            )
        }

    /**
     * The player's reported duration for the current run, once it has one.
     *
     * Polled because a load can be delivered a beat before the timeline carries the new period's
     * duration, and reading that beat early yields `C.TIME_UNSET` rather than a number.
     */
    private fun awaitClipDurationMs(): Long {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val duration = instrumentation.runOnMainSyncWithResult { player?.duration ?: -1L }
            if (duration >= 0) return duration
            Thread.sleep(50)
        }
        return -1L
    }

    /** The first non-zero position, which is the first moment the clock says anything at all. */
    private fun awaitPosition(): Long {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val position = instrumentation.runOnMainSyncWithResult { player?.currentPosition ?: -1L }
            if (position > 0) return position
            Thread.sleep(20)
        }
        return -1L
    }

    /** Plays [run] to its end, returning the file time it sampled at each 40 ms, or null on timeout. */
    private fun awaitEnd(run: SharedMediaOverlayAudioRun): List<Long>? {
        val deadline = System.currentTimeMillis() + 15_000
        val positions = mutableListOf<Long>()
        while (System.currentTimeMillis() < deadline) {
            val sample = instrumentation.runOnMainSyncWithResult { player?.clockSample() } ?: return null
            positions += run.filePositionMs(sample.positionMs)
            if (sample.playbackState == Player.STATE_ENDED) return positions
            Thread.sleep(40)
        }
        return null
    }

    /** The clip the shared rule resolves from the live clock, once it is the one we expect. */
    private fun awaitResolvedClip(
        run: SharedMediaOverlayAudioRun,
        clips: List<SharedMediaOverlayClip>,
        expected: Int
    ): Int {
        val deadline = System.currentTimeMillis() + 10_000
        var resolved = -1
        while (System.currentTimeMillis() < deadline) {
            val position = instrumentation.runOnMainSyncWithResult { player?.currentPosition ?: -1L }
            if (position >= 0) resolved = run.playbackIndexAt(run.filePositionMs(position), clips)
            if (resolved == expected) return resolved
            Thread.sleep(20)
        }
        return resolved
    }

    private fun playMain(
        startIndex: Int,
        vararg items: MediaItem,
        startPositionMs: Long = 0L,
        onTransition: (Int) -> Unit = {}
    ) {
        instrumentation.runOnMainSync {
            val built = ExoPlayer.Builder(context)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context).setDataSourceFactory(holder.dataSourceFactory(context))
                )
                .build()
            player = built
            built.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
                    onTransition(built.currentMediaItemIndex)
                }
            })
            built.setMediaItems(items.toList(), startIndex, startPositionMs)
            built.prepare()
            built.play()
        }
    }
}

private data class ClockSample(val positionMs: Long, val playbackState: Int)

private fun Player.clockSample(): ClockSample = ClockSample(currentPosition, playbackState)

/** `runOnMainSync` is a `Runnable` API; the player must be read and written on its own looper. */
private fun <T> android.app.Instrumentation.runOnMainSyncWithResult(block: () -> T): T {
    var result: T? = null
    runOnMainSync { result = block() }
    @Suppress("UNCHECKED_CAST")
    return result as T
}
