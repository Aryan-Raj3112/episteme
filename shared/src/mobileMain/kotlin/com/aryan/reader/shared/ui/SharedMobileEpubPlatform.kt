package com.aryan.reader.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderAiByokSettings
import com.aryan.reader.shared.ReaderCloudTtsState
import com.aryan.reader.shared.ReaderTtsCacheChapter
import com.aryan.reader.shared.ReaderTtsChunk
import com.aryan.reader.shared.ReaderTtsProgress
import com.aryan.reader.shared.ReaderVoiceSampleState
import com.aryan.reader.shared.ReaderExternalLookupAction
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.ReaderPageInfoCornerClearance

internal data class SharedMobileEpubLoadState(
    val isLoading: Boolean = true,
    val book: SharedEpubBook? = null,
    val errorMessage: String? = null
)

/**
 * Position boundary for the platform WebView reader.
 *
 * Normal scroll reports travel through the JavaScript bridge and therefore
 * cannot be assumed to have reached Compose when a jump control is tapped.
 * The platform may provide a direct JavaScript query; the last observed
 * locator remains a safe fallback while the document is loading or being
 * released.
 */
class SharedMobileEpubWebViewController {
    private var requestCurrentPosition: (((String?) -> Unit) -> Unit)? = null
    private var latestObservedLocator: ReaderLocator? = null

    internal fun attach(requester: ((String?) -> Unit) -> Unit) {
        requestCurrentPosition = requester
    }

    internal fun detach() {
        requestCurrentPosition = null
    }

    internal fun updateObservedLocator(locator: ReaderLocator) {
        latestObservedLocator = locator
    }

    fun captureCurrentLocator(onResult: (ReaderLocator?) -> Unit) {
        val requester = requestCurrentPosition
        if (requester == null) {
            onResult(latestObservedLocator)
            return
        }
        requester { rawPayload ->
            val queried = rawPayload?.sharedMobileEpubLocatorOrNull()
            if (queried != null) latestObservedLocator = queried
            onResult(queried ?: latestObservedLocator)
        }
    }
}

data class SharedMobileEpubStreamPageResponse(
    val bytes: ByteArray,
    val mimeType: String,
)

/**
 * Optional platform resource boundary for authenticated remote OPDS-PSE pages.
 * The URL passed here is a credential-free reader-opds-page resource URI; the
 * platform implementation resolves credentials from its persisted catalog store.
 */
interface SharedMobileEpubStreamPageLoader {
    suspend fun loadPage(resourceUrl: String): SharedMobileEpubStreamPageResponse?
}

@Composable
internal expect fun rememberSharedMobileEpubLoadState(book: BookItem): SharedMobileEpubLoadState

@Composable
internal expect fun SharedMobileEpubWebView(
    html: String,
    contentChunks: List<String>,
    appearanceScript: String,
    navigationScript: String?,
    navigationRequestId: Long,
    highlightsApplyScript: String,
    /**
     * The live playback band's paint, pushed whenever it changes.
     *
     * Deliberately its own channel rather than part of [navigationScript]: a band advances several
     * times a second and none of those advances are navigations, so a band that rode the navigation
     * script was painted once per chapter load and never again. Push it on its own hash, the way
     * [highlightsApplyScript] is pushed, and re-apply it after a document load.
     */
    playbackBandScript: String?,
    /** Reports the request id whose navigation script was handed to the WebView. */
    onNavigationApplied: (requestId: Long) -> Unit,
    onBridgeMessage: (method: String, payload: String) -> Unit,
    positionController: SharedMobileEpubWebViewController? = null,
    streamPageLoader: SharedMobileEpubStreamPageLoader? = null,
    streamPageUnavailableLabel: String,
    contentBackgroundArgb: Long,
    modifier: Modifier = Modifier
)

internal expect fun openSharedMobileEpubExternalLink(url: String): Boolean

/**
 * Extra horizontal clearance the PageInfo bar needs so its edge-pinned clock and
 * percentage are not sliced off by the screen's rounded corners.
 *
 * Compose's [WindowInsets.safeDrawing] does **not** cover rounded corners: it is
 * the union of the system bars, the display cutout and the waterfall insets, and
 * a device can have generous corner radii with no bar or cutout inset at all
 * (the common case in portrait). The platform guideline for this is to read the
 * real radii and inset the content edge by them, less the margin and padding
 * already applied. See [readerPageInfoCornerClearance] for the arithmetic, which
 * is shared so both platforms resolve the radius the same way.
 *
 * Per side rather than symmetric: the two edges differ whenever the insets do (a
 * landscape gesture pill on one edge), and a symmetric value would shift the
 * labels off-centre.
 *
 * Composable because the Android implementation reads the live window insets, which
 * change on rotation, on multi-window resize and when the app is letterboxed.
 */
@Composable
expect fun sharedMobileEpubPageInfoCornerClearance(): ReaderPageInfoCornerClearance

/**
 * Whether a visible bottom PageInfo bar always stays above the bottom safe
 * area, even when the reader chrome (and with it the system nav bars) hides.
 *
 * iOS needs this: with menus hidden the bar would otherwise sit flush at the
 * bottom edge, where the corner curve eats the edge-pinned clock/percentage
 * (the background still extends to the edge, so nothing turns black). Android
 * keeps the benchmark flush-when-hidden behavior.
 */
internal expect val sharedMobileEpubPageInfoAlwaysApplyBottomSafeInset: Boolean

/**
 * Whether the PageInfo bar uses the exact reader background instead of the
 * tinted/translucent info-bar color.
 *
 * iOS needs this: the bar must read as a continuation of the page (any tonal
 * step makes it look like a floating strip pasted over the book). Android
 * keeps its benchmark tinted bar.
 */
internal expect val sharedMobileEpubPageInfoMatchesReaderBackground: Boolean
internal expect fun openSharedMobileEpubLookup(action: ReaderExternalLookupAction, text: String): Boolean
internal expect fun shareSharedMobileEpubImage(bytes: ByteArray, fileName: String): Boolean

/** Platform-backed device speech remains separate from shared cloud TTS. */
enum class SharedMobileEpubLocalTtsState { IDLE, SPEAKING, PAUSED }

/**
 * Device TTS voice tier, normalized across platforms.
 *
 * Android exposes a 5-step `Voice.getQuality` int while
 * iOS exposes default/enhanced/premium `AVSpeechSynthesisVoice.quality`.
 * Both collapse to these three buckets so the shared sheet can offer one
 * extra (quality) filter on top of the Android-benchmark language filter.
 */
enum class SharedMobileEpubVoiceQuality { STANDARD, ENHANCED, PREMIUM }

data class SharedMobileEpubVoice(
    val identifier: String,
    val name: String,
    /** Localized display name, e.g. "English (United States)" — never the raw BCP-47 tag. */
    val language: String,
    /** Raw BCP-47 tag, e.g. "en-US". Empty when the platform did not report one. */
    val languageTag: String = "",
    val quality: SharedMobileEpubVoiceQuality = SharedMobileEpubVoiceQuality.STANDARD,
)

/** Android benchmark quality buckets: very-high ≈ premium, high ≈ enhanced. */
fun sharedMobileEpubVoiceQualityForAndroidQuality(quality: Int): SharedMobileEpubVoiceQuality {
    // android.speech.tts.Voice.QUALITY_* are 100/200/300/400/500; avoid a
    // hard framework import here so this stays pure and unit-testable.
    return when {
        quality >= 500 -> SharedMobileEpubVoiceQuality.PREMIUM
        quality >= 400 -> SharedMobileEpubVoiceQuality.ENHANCED
        else -> SharedMobileEpubVoiceQuality.STANDARD
    }
}

fun List<SharedMobileEpubVoice>.sortedForTtsDisplay(): List<SharedMobileEpubVoice> =
    sortedWith(compareBy(SharedMobileEpubVoice::language, SharedMobileEpubVoice::name, SharedMobileEpubVoice::quality))

fun sharedMobileEpubVoiceLanguageOptions(
    voices: List<SharedMobileEpubVoice>,
    allLabel: String,
): List<String> =
    listOf(allLabel) +
        voices.map { it.language }.filter { it.isNotBlank() }.distinct().sorted()

fun sharedMobileEpubVoiceQualityOptions(
    voices: List<SharedMobileEpubVoice>,
): List<SharedMobileEpubVoiceQuality> =
    SharedMobileEpubVoiceQuality.entries.filter { tier -> voices.any { it.quality == tier } }

fun List<SharedMobileEpubVoice>.filteredForTtsDisplay(
    selectedLanguage: String?,
    allLanguagesLabel: String,
    selectedQuality: SharedMobileEpubVoiceQuality?,
    favoritesOnly: Boolean = false,
    favorites: Set<String> = emptySet(),
): List<SharedMobileEpubVoice> =
    filter { voice ->
        (selectedLanguage == null || selectedLanguage == allLanguagesLabel || voice.language == selectedLanguage) &&
            (selectedQuality == null || voice.quality == selectedQuality) &&
            (!favoritesOnly || voice.identifier in favorites)
    }

/** Adds the identifier when missing, removes it when present. */
fun toggleSharedMobileTtsVoiceFavorite(favorites: Set<String>, identifier: String): Set<String> =
    if (identifier in favorites) favorites - identifier else favorites + identifier

/**
 * List subtitle for a device voice. The quality suffix only appears for
 * non-standard tiers so the common case stays a clean "Name / Language"
 * row matching the Android benchmark.
 */
fun sharedMobileEpubVoiceSubtitle(voice: SharedMobileEpubVoice, qualityLabel: String?): String {
    if (voice.quality == SharedMobileEpubVoiceQuality.STANDARD || qualityLabel.isNullOrBlank()) {
        return voice.language
    }
    if (voice.language.isBlank()) return qualityLabel
    return "${voice.language} • $qualityLabel"
}

/** Default device-voice preview text. Matches Android's `tts_voice_sample_generic`. */
const val SHARED_MOBILE_TTS_SAMPLE_DEFAULT = "This is a voice sample."

/**
 * Max characters for the custom preview text. Previews speak the full text,
 * so the cap keeps them snappy and safely under engine input limits.
 */
const val SHARED_MOBILE_TTS_SAMPLE_MAX_LENGTH = 200

/**
 * Trims, collapses whitespace runs, and caps length. Blank is preserved as
 * blank so clearing the field mid-edit doesn't snap back; use
 * [effectiveSharedMobileTtsSampleText] for the speakable value.
 */
fun sanitizeSharedMobileTtsSampleText(raw: String?): String =
    raw.orEmpty().trim().replace(Regex("\\s+"), " ").take(SHARED_MOBILE_TTS_SAMPLE_MAX_LENGTH)

/** Speakable preview text; never blank (falls back to [SHARED_MOBILE_TTS_SAMPLE_DEFAULT]). */
fun effectiveSharedMobileTtsSampleText(stored: String?): String =
    sanitizeSharedMobileTtsSampleText(stored).ifBlank { SHARED_MOBILE_TTS_SAMPLE_DEFAULT }

interface SharedMobileEpubLocalTts {
    val state: SharedMobileEpubLocalTtsState
    /** Remains true while moving between document pages, even when no utterance is active. */
    val isSessionActive: Boolean
    /** The shared planner's active chunk, used to keep the reader in sync with speech. */
    val progress: ReaderTtsProgress
    val speechRate: Float
    val speechPitch: Float
    /** Effective voice-preview text; never blank (falls back to the default). */
    val previewSampleText: String
    val availableVoices: List<SharedMobileEpubVoice>
    val selectedVoiceIdentifier: String?
    /** Identifiers the user starred; survives engine/voice-list changes. */
    val favoriteVoiceIdentifiers: Set<String>
    /** Non-null when the last playback attempt was interrupted or failed unexpectedly. */
    val errorMessage: String?
    /**
     * Whether voice selection must be blocked in the TTS settings panels.
     *
     * Defaults to [isSessionActive] — the reader's rule, where any live
     * session freezes the voice list. A paused session keeps old-voice audio
     * queued (and file caches are keyed per voice), so switching then
     * resuming would keep playing the previous voice; only a finished or
     * idle engine takes a new pick. Surfaces whose resume path re-pushes the
     * voice (audiobook Listen, where stopping closes the sheet) narrow this
     * to speaking/loading and say so at the override.
     */
    val isVoiceSelectionLocked: Boolean get() = isSessionActive
    /** Increments only when every chunk finishes naturally; explicit stop does not increment it. */
    val completionCount: Long
    /**
     * Which surface owns the current session, or null when idle. Read back by a surface
     * sharing this engine to tell its own session apart from another surface's.
     * Android benchmark: `TtsPlaybackManager.TtsState.playbackSource`.
     */
    val playbackSource: String?
    /** Book the current session is reading, or null when idle. */
    val sessionBookId: String?
    /** Chapter count for the current session; 0 when the caller did not supply one. */
    val sessionTotalChapters: Int
    /**
     * Character offset into the current chunk that speech has reached. Listen persists this so
     * a resumed session continues from the word rather than the start of the chunk.
     */
    val currentSpokenOffset: Int
    /** Starts platform audio preparation while document text is still being extracted. */
    fun prepare()
    fun start(
        chunks: List<ReaderTtsChunk>,
        bookTitle: String,
        bookId: String? = null,
        startChunkIndex: Int = 0,
        playWhenReady: Boolean = true,
        // Which surface owns this session. Null = the in-book reader, which is the
        // historical behaviour; audiobook Listen passes
        // [SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK] so the two surfaces can share one
        // engine without either mistaking the other's session for its own.
        // Android benchmark: `TtsPlaybackManager.TtsState.playbackSource`.
        playbackSource: String? = null,
        // Total chapters in the book, when the caller knows it. Listen needs this for
        // whole-book progress; the reader's page-based sessions leave it 0.
        totalChapters: Int = 0,
        // Resume an in-flight cloud session (keeps the USD session spend) rather than
        // starting a fresh one. Android benchmark: `KEY_CONTINUE_SESSION`.
        continueSession: Boolean = false,
        // Signed-in credential for credited cloud synthesis, when the caller has one.
        authToken: String? = null,
    )
    fun pause()
    fun resume()
    fun skipPrevious()
    fun skipNext()
    fun setSpeechParameters(rate: Float, pitch: Float)
    /** Persists custom preview text; blank clears back to the default. */
    fun setPreviewSampleText(text: String)
    /** Stars/unstarts a voice; persists the updated set. */
    fun toggleFavoriteVoice(identifier: String)
    fun setVoice(identifier: String?)
    fun previewVoice(identifier: String?)
    /**
     * Applies one surface's session voice/rate/pitch in memory, without
     * persisting anything.
     *
     * Audiobook Listen keeps its own voice, rate and pitch apart from the
     * reader's, so pushing them through [setVoice]/[setSpeechParameters]
     * would leak Listen's picks into the reader's stored settings (and a
     * null system-default pick would leave a stale engine voice in place
     * instead of clearing it). The default delegates to the persisting pair
     * for implementations with no per-surface store; those callers keep
     * today's behavior unchanged.
     */
    fun applySessionVoice(identifier: String?, rate: Float, pitch: Float) {
        setSpeechParameters(rate, pitch)
        setVoice(identifier)
    }
    /**
     * Stops a voice preview without touching playback.
     *
     * The voice settings sheet calls this when it leaves composition, so a sample cannot keep
     * talking after the sheet closes. Distinct from [stop], which ends the reading session — that
     * is why this is its own operation rather than reusing `stop`. Defaulted to a no-op for
     * platforms whose preview already stops with the session.
     */
    fun stopVoicePreview() = Unit
    fun stop()
    fun release() = Unit
}

@Composable
internal expect fun rememberSharedMobileEpubLocalTts(): SharedMobileEpubLocalTts

/**
 * Platform audio boundary for Gemini Live cloud reading on mobile.
 *
 * The reader planner, gates, settings model, and controls stay shared. The
 * platform owns the WebSocket, PCM/WAV cache, audio session, and player. A
 * nullable value keeps Android's existing MediaSession-backed adapter intact
 * while iOS supplies its native implementation.
 */
interface SharedMobileEpubCloudTts {
    val state: ReaderCloudTtsState

    fun configure(
        settings: ReaderAiByokSettings,
        isSignedIn: Boolean,
        isProUser: Boolean,
        credits: Int,
        authToken: String?,
        workerUrl: String,
        // USD wallet (Android benchmark parity). Defaulted so existing
        // call sites keep compiling; iOS passes live values.
        walletMicros: Long = 0L,
        walletMigrated: Boolean = false,
    )

    fun start(
        chunks: List<ReaderTtsChunk>,
        bookTitle: String,
        bookId: String? = null,
        startChunkIndex: Int = 0,
        playWhenReady: Boolean = true,
        // Android benchmark (chapter chaining): continuing into the next
        // chapter keeps the USD session spend (and retries budget is left to
        // the fresh-session default). Defaulted so existing call sites keep
        // compiling; readers pass true when chaining.
        continueSession: Boolean = false,
        // Which surface owns this session, mirroring
        // [SharedMobileEpubLocalTts.start]. The reader leaves it null; audiobook Listen passes
        // [SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK]. Without it a cloud session started by Listen is
        // indistinguishable from the reader's, which breaks both the Listen projection and the
        // ownership check that keeps one surface from tearing down the other's session.
        playbackSource: String? = null,
        // Total chapters in the book, when the caller knows it. Listen needs this for whole-book
        // progress; the reader's page-based sessions leave it 0.
        totalChapters: Int = 0,
        // Android benchmark (`TtsPlaybackManager.handleStartTts` takes the caller's ttsMode +
        // speakerId and trusts them): a surface with its own engine decision passes it per call
        // instead of the engine re-reading the reader's settings. Audiobook Listen passes its
        // pinned cloud flag and its own cloud voice; the reader leaves both default and keeps
        // settings-based behavior. A null speaker inherits the configured voice.
        speakerId: String? = null,
        cloudModeAsserted: Boolean = false,
        // Android benchmark (`TtsController.start` puts `playback_speed`/`playback_pitch` in the
        // START intent): the reader's stored speed/pitch travel with the request, so a cloud
        // session starts at the same rate the device engine would. Both are applied at playback
        // time, never baked into the synthesized audio or its cache entry.
        speechRate: Float = 1f,
        speechPitch: Float = 1f,
    )

    /** Whether [setSpeechParameters] actually reaches playback (drives the overlay sliders). */
    val supportsSpeechParameters: Boolean get() = false
    /** Speed the current session plays at; 1 when the platform applies none. */
    val speechRate: Float get() = 1f
    /** Pitch the current session plays at; 1 when the platform applies none. */
    val speechPitch: Float get() = 1f

    /**
     * Applies speed/pitch to the running session without restarting it.
     *
     * Android benchmark: `SET_PLAYBACK_PARAMS_COMMAND` routes to
     * `player.playbackParameters` in cloud mode. Defaulted to a no-op so a platform without a
     * rate/pitch-capable player keeps compiling (and the shared overlay hides its sliders).
     */
    fun setSpeechParameters(rate: Float, pitch: Float) = Unit

    /**
     * Which surface owns the session, or null when idle. Android benchmark:
     * `TtsPlaybackManager.TtsState.playbackSource`.
     */
    val playbackSource: String?
    /** Book the current session is reading, or null when idle. */
    val sessionBookId: String?
    /** Chapter count for the current session; 0 when the caller did not supply one. */
    val sessionTotalChapters: Int

    fun pause()
    fun resume()
    fun skipPrevious()
    fun skipNext()
    fun setVoice(identifier: String)
    fun clearCache()
    fun stop()
    fun release()

    // Android `TtsCacheTab` parity (per-chapter browser). Default no-ops keep
    // platforms without a file inventory compiling; iOS implements them.
    /** Distinct voice ids present in the chunk cache. */
    fun cachedChapterVoices(): List<String> = emptyList()

    /** Cached chapters for one voice, newest storage order. */
    fun cachedChapters(voiceId: String): List<ReaderTtsCacheChapter> = emptyList()

    /** Deletes one browser entry (consumes its [ReaderTtsCacheChapter.entryKey]). */
    fun deleteCachedChapter(chapter: ReaderTtsCacheChapter) = Unit

    /** Deletes every cached chunk for one voice. */
    fun deleteCachedVoice(voiceId: String) = Unit

    // Android `SpeakerSamplePlayer` parity (static per-voice sample wavs).
    val voiceSampleState: ReaderVoiceSampleState get() = ReaderVoiceSampleState()

    /** Toggles sample playback for one cloud voice (downloads once, then caches). */
    fun playOrStopVoiceSample(
        voiceId: String,
        // Android `playFishSample` parity: Fish rows pass their reference id
        // plus the catalog's free static preview URL (played unbilled when
        // present, synthesized on demand otherwise). Null = Gemini prebuilt.
        fishReferenceId: String? = null,
        sampleAudioUrl: String? = null,
        sampleText: String? = null,
    ) = Unit

    /** Deletes all cached voice samples. */
    fun clearVoiceSamples() = Unit
}
