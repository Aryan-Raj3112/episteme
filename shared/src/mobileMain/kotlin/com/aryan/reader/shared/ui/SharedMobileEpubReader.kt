package com.aryan.reader.shared.ui

import com.aryan.reader.shared.ui.SharedDrawerScrollbar
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ScrollableTabRow
import com.aryan.reader.shared.epub.EpubDrawerCapabilities
import com.aryan.reader.shared.epub.EpubDrawerSection
import com.aryan.reader.shared.epub.epubDrawerSections
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.SystemUiMode
import com.aryan.reader.shared.isReaderOwnedTtsSession
import com.aryan.reader.shared.Tag
import com.aryan.reader.shared.CustomFontItem
import com.aryan.reader.shared.LocalEInkDisplay
import com.aryan.reader.shared.forEInk
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.reader.logSharedReaderDiagnostic
import com.aryan.reader.paginatedreader.EpubChapterTextIndex
import com.aryan.reader.shared.ReaderAiFeature
import com.aryan.reader.shared.ReaderAiResultState
import com.aryan.reader.shared.ReaderRecapRequest
import com.aryan.reader.shared.ReaderRecapSection
import com.aryan.reader.shared.SharedSummaryCache
import com.aryan.reader.shared.ReaderExtrasState
import com.aryan.reader.shared.ReaderTheme
import com.aryan.reader.shared.ReaderTtsPlanner
import com.aryan.reader.shared.ReaderTtsChainDecision
import com.aryan.reader.shared.decideReaderTtsChain
import com.aryan.reader.shared.reader.ReaderTtsStartTag
import com.aryan.reader.shared.reader.epubPositionSummary
import com.aryan.reader.shared.reader.logEpubPositionSave
import com.aryan.reader.shared.reader.shouldDropPreRestoreBridgePosition
import com.aryan.reader.shared.ReaderTtsChunk
import com.aryan.reader.shared.ReaderLifecycleAction
import com.aryan.reader.shared.ReaderAutoScrollProfile
import com.aryan.reader.shared.ReaderAutoScrollBoundaryAction
import com.aryan.reader.shared.ReaderMusicianGesturePlan
import com.aryan.reader.shared.ReaderMusicianNavigationTarget
import com.aryan.reader.shared.planReaderMusicianGesture
import com.aryan.reader.shared.readerSearchDelayMillis
import com.aryan.reader.shared.ReaderExternalLookupAction
import com.aryan.reader.shared.readerExternalLookupActionForSelectionId
import com.aryan.reader.shared.ReaderHighlightPalette
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.PageInfoPosition
import com.aryan.reader.shared.ReaderTool
import com.aryan.reader.shared.ReaderToolbarPreferences
import com.aryan.reader.shared.migrateReaderBottomToolIds
import com.aryan.reader.shared.SharedNowListeningBarState
import com.aryan.reader.shared.SharedReaderTtsAvailability
import com.aryan.reader.shared.SharedReaderTtsMiniBarState
import com.aryan.reader.shared.sharedReaderTtsAvailability
import com.aryan.reader.shared.ReaderTtsReplacementPreferences
import com.aryan.reader.shared.ReaderTtsOverlaySize
import com.aryan.reader.shared.readerTtsOverlayAlignmentBias
import com.aryan.reader.shared.ReaderBookReplacementEngine
import com.aryan.reader.shared.ReaderBookReplacementPreferences
import com.aryan.reader.shared.cardTitle
import com.aryan.reader.shared.isDerivedReflowBookId
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.matchingReaderBookmark
import com.aryan.reader.shared.withoutMatchingReaderBookmarks
import com.aryan.reader.shared.readerLifecycleAction
import com.aryan.reader.shared.readerAutoScrollPixelsPerSecond
import com.aryan.reader.shared.readerAutoScrollBoundaryAction
import com.aryan.reader.shared.readerAutoScrollManualStartAdvancesChapter
import com.aryan.reader.shared.migrateLegacyIosReaderAutoScrollSpeed
import com.aryan.reader.shared.migrateAndroidEpubFormatSettings
import com.aryan.reader.shared.shouldFollowReaderTtsChunk
import com.aryan.reader.shared.shouldRefreshReaderNavigationOnTtsSessionEnd
import com.aryan.reader.shared.pageInfoBarBottomReserve
import com.aryan.reader.shared.shouldReserveEpubPageInfoBarSpace
import com.aryan.reader.shared.shouldShowEpubPageInfoBar
import com.aryan.reader.shared.withTtsReplacements
import com.aryan.reader.shared.withReaderFormatFrom
import com.aryan.reader.shared.withReaderThemeFrom
import com.aryan.reader.shared.reader.ReaderBookmark
import com.aryan.reader.shared.reader.ReaderEngine
import com.aryan.reader.shared.reader.ReaderJumpHistory
import com.aryan.reader.shared.reader.ReaderPerceptionLinesSettings
import com.aryan.reader.shared.reader.PaginatedReaderState
import com.aryan.reader.shared.reader.ReaderSessionState
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.sharedEpubSearchHighlightsApplyScript
import com.aryan.reader.shared.reader.SharedMediaOverlayDocumentCache
import com.aryan.reader.shared.reader.SharedMediaOverlayEngine
import com.aryan.reader.shared.reader.SharedMediaOverlayIndex
import com.aryan.reader.shared.reader.SharedMediaOverlayNarrationProgressStore
import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackState
import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackBand
import com.aryan.reader.shared.reader.SharedMediaOverlayProjection
import com.aryan.reader.shared.reader.SharedMediaOverlayProjector
import com.aryan.reader.shared.reader.SharedMediaOverlaySession
import com.aryan.reader.shared.reader.rememberSharedMediaOverlaySmilReader
import com.aryan.reader.shared.reader.sharedMediaOverlayIsOffered
import com.aryan.reader.shared.reader.sharedMediaOverlayPageForFragment
import com.aryan.reader.shared.reader.sharedMediaOverlayPlaybackBand
import com.aryan.reader.shared.reader.sharedMediaOverlaySpineItemIndexByChapter
import com.aryan.reader.shared.reader.sharedMediaOverlaySpineItemsInReadingOrder
import com.aryan.reader.shared.reader.sharedMediaOverlayTextQuote
import com.aryan.reader.shared.reader.captureReaderJumpHistoryOrigin
import com.aryan.reader.shared.search.SharedLibrarySearchDeepLink
import com.aryan.reader.shared.search.bestReaderResultForLibraryHit
import com.aryan.reader.shared.search.navigationQuote
import com.aryan.reader.shared.reader.ReaderHtmlDocumentBuilder
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.sharedReaderPageInfo
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.SharedReaderTextAlign
import com.aryan.reader.shared.reader.ReaderScreenOrientationMode
import com.aryan.reader.shared.reader.SharedReaderOrientationRestoreDelayMillis
import com.aryan.reader.shared.reader.sharedReaderViewportFlippedOrientation
import com.aryan.reader.shared.reader.ReaderSearchOptions
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.ReaderSpreadLayout
import com.aryan.reader.shared.reader.isTwoPageSpreadEnabled
import com.aryan.reader.shared.reader.sharedPaginatedSpreadChapterIndex
import com.aryan.reader.shared.reader.sharedPaginatedSpreadPositionLabel
import com.aryan.reader.shared.reader.ReaderViewportSpec
import com.aryan.reader.shared.reader.SharedEpubPaginationCache
import com.aryan.reader.shared.reader.SharedMeasuredEpubPaginator
import com.aryan.reader.shared.reader.sharedEpubOpenTrace
import com.aryan.reader.shared.reader.sharedEpubOpenTraceElapsedMs
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMark
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMs
import com.aryan.reader.shared.reader.effectiveReaderTocEntries
import com.aryan.reader.shared.reader.findPageIndexForLocator
import com.aryan.reader.shared.reader.layoutSignature
import com.aryan.reader.shared.reader.withUncappedPageWidth
import com.aryan.reader.shared.reader.readerImageReferences
import com.aryan.reader.shared.reader.toDrawerImage
import com.aryan.reader.shared.reader.readerTocActiveIndex
import com.aryan.reader.shared.reader.pullToTurnEnabled
import com.aryan.reader.shared.reader.seamlessChapterTransitionEnabled
import kotlin.math.abs
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.aryan.reader.shared.reader.mobileEpubSystemBarsVisibility
import com.aryan.reader.shared.reader.writeSharedReaderDiagnostic
import com.aryan.reader.shared.deduplicatedReaderBookmarks
import com.aryan.reader.shared.ui.LocalSharedStringResolver
import com.aryan.reader.shared.ui.SharedEpubBookmarkRow
import com.aryan.reader.shared.ui.SharedEpubBookmarkStrings
import com.aryan.reader.shared.ui.SharedEpubBookmarksList

data class SharedMobileEpubReaderSnapshot(
    val locator: ReaderLocator,
    val settings: ReaderSettings,
    val bookmarks: List<ReaderBookmark>,
    val highlights: List<UserHighlight>,
    val progressPercent: Float,
    val pageIndex: Int,
    val pageCount: Int,
    val formatIsLocal: Boolean,
    val localFormatSettings: ReaderSettings?,
    val themeIsLocal: Boolean,
    val localThemeSettings: ReaderSettings?,
    val autoScrollIsLocal: Boolean,
    val autoScrollLocalSpeed: Float?,
    val autoScrollLocalMinSpeed: Float?,
    val autoScrollLocalMaxSpeed: Float?,
)

/** Outgoing page set while an Android-benchmark realistic page turn animates. */
private data class SharedMobileEpubActivePageTurn(
    val outgoingPages: List<ReaderPage>,
    val direction: Int,
    val touchY: Float?
)

/**
 * The state a screen that cannot narrate still reads.
 *
 * A screen collects its session's state flow whenever a session exists, so the no-session case needs
 * a flow of the same shape to collect instead of a branch inside the collect call — one code path
 * whether or not the book has narration. Mirrors Android's `EmptyMediaOverlayPlaybackState`.
 */
private val EmptySharedMediaOverlayPlaybackState = MutableStateFlow(SharedMediaOverlayPlaybackState())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMobileEpubReaderScreen(
    book: BookItem,
    onBack: () -> Unit,
    onReaderStateChange: (SharedMobileEpubReaderSnapshot) -> Unit = {},
    onMetadataLoaded: (title: String, author: String?) -> Unit = { _, _ -> },
    onBookInfoChange: (BookItem) -> Unit = {},
    knownTags: List<Tag> = emptyList(),
    /** Opens the same tag editor the library uses; null keeps the info dialog read-only. */
    onOpenTags: ((BookItem) -> Unit)? = null,
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    appIsActive: Boolean = true,
    appLifecycleEventId: Long = 0L,
    initialKeepScreenOn: Boolean = false,
    onKeepScreenOnPreferenceChange: (Boolean) -> Unit = {},
    onSystemUiAppearanceChange: (statusHidden: Boolean, navigationHidden: Boolean, lightContent: Boolean, backgroundArgb: Long) -> Unit = { _, _, _, _ -> },
    onSystemUiRelease: () -> Unit = {},
    customReaderThemes: List<ReaderTheme> = emptyList(),
    onCustomReaderThemesChange: (List<ReaderTheme>) -> Unit = {},
    customFonts: List<CustomFontItem> = emptyList(),
    onImportFont: () -> Unit = {},
    readerDefaultSettings: ReaderSettings = ReaderSettings(),
    onReaderDefaultSettingsChange: (ReaderSettings) -> Unit = {},
    readerHighlightPalette: ReaderHighlightPalette = ReaderHighlightPalette(),
    onReaderHighlightPaletteChange: (ReaderHighlightPalette) -> Unit = {},
    readerToolbarPreferences: ReaderToolbarPreferences = ReaderToolbarPreferences(),
    onReaderToolbarPreferencesChange: (ReaderToolbarPreferences) -> Unit = {},
    readerTtsReplacementPreferences: ReaderTtsReplacementPreferences = ReaderTtsReplacementPreferences(),
    onReaderTtsReplacementPreferencesChange: (ReaderTtsReplacementPreferences) -> Unit = {},
    readerBookReplacementPreferences: ReaderBookReplacementPreferences = ReaderBookReplacementPreferences(),
    onReaderBookReplacementPreferencesChange: (ReaderBookReplacementPreferences) -> Unit = {},
    onOpenDictionarySettings: () -> Unit = {},
    readerAiAvailable: Boolean = false,
    readerExtrasState: ReaderExtrasState = ReaderExtrasState(),
    cloudTts: SharedMobileEpubCloudTts? = null,
    cloudTtsModeEnabled: Boolean = false,
    onCloudTtsModeChange: (Boolean) -> Unit = {},
    cloudTtsVoiceId: String = com.aryan.reader.shared.DEFAULT_CLOUD_TTS_SPEAKER_ID,
    onCloudTtsVoiceChange: (String) -> Unit = {},
    onClearCloudTtsCache: () -> Unit = {},
    // Android benchmark (AiVoicesTab): Fish catalog + favorites + language
    // filter for the reader TTS sheet. Defaulted; iOS passes live values.
    cloudFishVoices: List<com.aryan.reader.shared.ReaderFishVoice> = emptyList(),
    expectCloudFishVoices: Boolean = false,
    cloudFishVoicesLoading: Boolean = false,
    favoriteCloudVoiceIds: Set<String> = emptySet(),
    onToggleFavoriteCloudVoice: (String) -> Unit = {},
    cloudVoiceLanguage: String? = null,
    onCloudVoiceLanguageChange: (String) -> Unit = {},
    onClearCloudVoiceSamples: () -> Unit = {},
    initialTtsOverlaySize: ReaderTtsOverlaySize = ReaderTtsOverlaySize.LARGE,
    onTtsOverlaySizePreferenceChange: (ReaderTtsOverlaySize) -> Unit = {},
    onAiAction: (ReaderAiFeature, String) -> Unit = { _, _ -> },
    onAiResultDismiss: () -> Unit = {},
    onOpenAiHub: () -> Unit = {},
    // Android parity (executeRecapLogic): chained recap with cache
    // read-through + progress. Null keeps the legacy single-shot path.
    onAiRecapAction: ((ReaderRecapRequest) -> Unit)? = null,
    summaryCache: SharedSummaryCache? = null,
    aiCredits: Int? = null,
    walletMicros: Long = 0L,
    walletMigrated: Boolean = false,
    readerBrightness: Float? = null,
    readerCustomBrightness: Float = com.aryan.reader.shared.DefaultReaderCustomBrightness,
    readerBrightnessSupported: Boolean = false,
    onReaderBrightnessChange: (Float?) -> Unit = {},
    readerAutoScrollProfile: ReaderAutoScrollProfile = ReaderAutoScrollProfile(),
    onReaderAutoScrollProfileChange: (ReaderAutoScrollProfile) -> Unit = {},
    initialAutoScrollUseSlider: Boolean = false,
    onAutoScrollUseSliderPreferenceChange: (Boolean) -> Unit = {},
    initialAutoScrollMusicianMode: Boolean = false,
    onAutoScrollMusicianModePreferenceChange: (Boolean) -> Unit = {},
    initialAutoScrollAdvanceChapters: Boolean = true,
    onAutoScrollAdvanceChaptersPreferenceChange: (Boolean) -> Unit = {},
    initialPageSliderVisible: Boolean = false,
    onPageSliderVisibilityPreferenceChange: (Boolean) -> Unit = {},
    initialPerceptionLines: ReaderPerceptionLinesSettings = ReaderPerceptionLinesSettings(),
    onPerceptionLinesChange: (ReaderPerceptionLinesSettings) -> Unit = {},
    initialUseNativeVerticalRenderer: Boolean = false,
    onUseNativeVerticalRendererPreferenceChange: (Boolean) -> Unit = {},
    onTtsError: ((String) -> Unit)? = null,
    onClipboardError: ((String) -> Unit)? = null,
    onShowBanner: (String) -> Unit = {},
    readerScreenOrientationMode: ReaderScreenOrientationMode = ReaderScreenOrientationMode.FOLLOW_SYSTEM,
    onReaderScreenOrientationModeChange: (ReaderScreenOrientationMode) -> Unit = {},
    onApplyReaderScreenOrientation: (ReaderScreenOrientationMode) -> Unit = {},
    streamPageLoader: SharedMobileEpubStreamPageLoader? = null,
    onExportAnnotations: ((BookItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /**
     * App-level read-aloud engine. When provided (iOS host), the screen drives
     * this shared instance instead of a per-screen one so speech continues
     * across navigation and the global mini bar can observe it. Defaults to a
     * per-screen engine (desktop/legacy behavior).
     */
    externalLocalTts: SharedMobileEpubLocalTts? = null,
    /**
     * The app-level media overlay engine, so narration arbitrates against the other audio surfaces
     * while this reader is not the one composing.
     *
     * Null when the host has no engine — the normal answer for a book that does not narrate itself,
     * and the answer `RS §9` asks for from a reader that cannot support overlays.
     */
    mediaOverlayEngine: SharedMediaOverlayEngine? = null,
    /**
     * Where narration positions are kept between opens, or null when the host keeps none.
     *
     * Supplied by the platform because the storage is platform-specific (NSUserDefaults on iOS, Room on
     * Android) while *what* is stored and when it is resumed is shared — see
     * [SharedMediaOverlayNarrationProgressStore]. Without one, narration restarts at the visible
     * position exactly as it did before the store existed.
     */
    mediaOverlayNarrationProgressStore: SharedMediaOverlayNarrationProgressStore? = null,
    /**
     * Claims the audio output before narration starts, and reports when narration gives it up.
     *
     * Callbacks rather than an engine reference because arbitration is the *host's* decision: it owns
     * the audiobook and both TTS engines, and the reader screen has no business knowing what else can
     * make noise. `onMediaOverlayStarting` runs before anything is loaded, which is what makes it safe
     * to stop the outgoing session there.
     */
    onMediaOverlayStarting: () -> Unit = {},
    onMediaOverlayStopped: () -> Unit = {},
    /** Reports mini-bar state to an app-level host (global TTS bar). */
    onReaderTtsSessionChange: (SharedReaderTtsMiniBarState?) -> Unit = {},
    /**
     * The listen session that is playing while this book is open, if any.
     *
     * The host owns the session; the reader only renders its transport and refuses to start a
     * second voice over it. Passing null is the normal case, and it is what re-enables read-aloud
     * the moment the session is stopped, however it was stopped.
     */
    nowListening: SharedNowListeningBarState? = null,
    onNowListeningTogglePlayback: () -> Unit = {},
    onNowListeningSkipBack: () -> Unit = {},
    onNowListeningSkipForward: () -> Unit = {},
    /** One spoken passage either way; only a generated narration offers these. */
    onNowListeningSkipChunkBack: () -> Unit = {},
    onNowListeningSkipChunkForward: () -> Unit = {},
    onNowListeningStop: () -> Unit = {},
    /**
     * Library inside-files hit to land on. The reader opens at the hit's
     * chapter (the host passes a book copy positioned there), pre-loads
     * [query] in its own search UI, seeds jump history with [epubOrigin] so
     * Back returns to the saved position, then auto-steps once to the
     * quote-matched occurrence without recording a second history entry.
     * Consumed once via [onLibrarySearchDeepLinkConsumed].
     */
    librarySearchDeepLink: SharedLibrarySearchDeepLink? = null,
    onLibrarySearchDeepLinkConsumed: () -> Unit = {},
    /**
     * The reflow reader's own tab set. Kept separate from the page renderer's set so a tap always
     * stays inside this engine, and defaulted empty so a host without tabs renders unchanged.
     */
    textTabs: List<BookItem> = emptyList(),
    activeTextTabBookId: String? = null,
    textTabsEnabled: Boolean = true,
    /** True for a derived reflow view, which owns no tab and so shows no strip. */
    tabStripHidden: Boolean = false,
    onOpenTextTab: (BookItem) -> Unit = {},
    onCloseTextTab: (BookItem) -> Unit = {},
    /** Reflow books the host can offer as a new tab; the reader owns the sheet that lists them. */
    newTextTabCandidates: List<BookItem> = emptyList(),
    onNewTextTabPicked: (BookItem) -> Unit = {},
    usePdfFileNameAsDisplayName: Boolean = false,
) {
    val motionPolicy = rememberReaderMotionPolicy()
    remember(book.id) {
        sharedEpubOpenTrace { "readerScreen enter bookId=${book.id} type=${book.type} hasPosition=${book.readerPosition != null}" }
    }
    val loadState = rememberSharedMobileEpubLoadState(book)
    val rawLoadedBook = loadState.book
    val bookReplacementSignature = readerBookReplacementPreferences.signatureForFile(book.id)
    val loadedBook = remember(rawLoadedBook, book.id, bookReplacementSignature) {
        val replacementMark = sharedEpubOpenTraceMark()
        val replaced = rawLoadedBook?.copy(
            chapters = rawLoadedBook.chapters.map { chapter ->
                chapter.copy(
                    plainText = ReaderBookReplacementEngine.apply(
                        chapter.plainText,
                        readerBookReplacementPreferences,
                        book.id
                    ).text,
                    htmlContent = ReaderBookReplacementEngine.applyToHtml(
                        chapter.htmlContent,
                        readerBookReplacementPreferences,
                        book.id
                    )
                )
            }
        )
        sharedEpubOpenTrace { "readerScreen replacements ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(replacementMark))} chapters=${replaced?.chapters?.size ?: 0}" }
        replaced
    }
    val localTts = externalLocalTts ?: rememberSharedMobileEpubLocalTts()
    val streamPageUnavailableLabel = readerString("msg_page_unavailable", "Page Unavailable")
    val cloudTtsState = cloudTts?.state ?: readerExtrasState.cloudTts
    val cloudTtsAvailable = cloudTts != null && cloudTtsState.isAvailable && !localTts.isSessionActive
    LaunchedEffect(localTts.errorMessage) {
        localTts.errorMessage?.let { message -> onTtsError?.invoke(message) }
    }
    val activeTtsChunk = localTts.progress.currentChunk
    // Report app-level mini-bar state (iOS global bar; Android uses its own
    // host). While composed, mirror the live session; on dispose the host
    // keeps the last snapshot so the bar survives navigation.
    // A session tagged for audiobook Listen belongs to that surface, not this reader: both
    // drive the same engine instance, so "a session is live" alone would make opening a book
    // during Listen playback look like the reader starting to speak. Android distinguishes the
    // two with `TtsState.playbackSource`; the same tag gates this.
    val ownsTtsSession = isReaderOwnedTtsSession(
        isSessionActive = localTts.isSessionActive,
        playbackSource = localTts.playbackSource,
    )
    LaunchedEffect(
        ownsTtsSession,
        localTts.state,
        localTts.progress.currentChunkIndex,
        localTts.progress.chunks.size,
        loadedBook?.id,
        book.id
    ) {
        if (ownsTtsSession) {
            val progress = localTts.progress
            val chunk = progress.currentChunk
            onReaderTtsSessionChange(
                SharedReaderTtsMiniBarState(
                    bookId = book.id,
                    bookTitle = loadedBook?.title ?: book.displayName ?: book.id,
                    chapterTitle = chunk?.chapterTitle,
                    chunkIndex = progress.currentChunkIndex,
                    totalChunks = progress.chunks.size,
                    currentText = chunk?.text,
                    isLoading = false,
                    isPlaying = localTts.state == SharedMobileEpubLocalTtsState.SPEAKING,
                    sessionEndedByStop = false,
                    sessionFinished = false,
                    playbackSource = "READER"
                )
            )
        } else {
            onReaderTtsSessionChange(null)
        }
    }
    var detachedTtsChunkIndex by remember(book.id) { mutableStateOf<Int?>(null) }
    val migratedReaderDefaults = readerDefaultSettings.migrateAndroidEpubFormatSettings()
    val storedBookSettings = (book.readerSettings ?: migratedReaderDefaults).migrateAndroidEpubFormatSettings()
    val migratedLocalFormatSettings = book.readerLocalFormatSettings?.migrateAndroidEpubFormatSettings()
    var isLocalFormatMode by remember(book.id) { mutableStateOf(book.readerFormatIsLocal) }
    var localFormatSettings by remember(book.id) { mutableStateOf(migratedLocalFormatSettings) }
    var isLocalThemeMode by remember(book.id) { mutableStateOf(book.readerThemeIsLocal) }
    var localThemeSettings by remember(book.id) { mutableStateOf(book.readerLocalThemeSettings) }
    var settings by remember(book.id) {
        mutableStateOf(
            (if (book.readerFormatIsLocal) {
                storedBookSettings.withReaderFormatFrom(migratedLocalFormatSettings ?: storedBookSettings)
            } else {
                storedBookSettings.withReaderFormatFrom(migratedReaderDefaults)
            }).let { withFormat ->
                if (book.readerThemeIsLocal) {
                    withFormat.withReaderThemeFrom(book.readerLocalThemeSettings ?: withFormat)
                } else {
                    withFormat.withReaderThemeFrom(migratedReaderDefaults)
                }
            }
        )
    }
    // Android parity (PaginatedReaderScreen has no page-width cap): the shared
    // mobile paginated pipeline (estimate session, measured paginator, native
    // render) uses uncapped settings so iOS fills viewport width like Android
    // instead of letterboxing at the persisted/desktop pageWidth (760 default).
    // Pagination and rendering share this instance so they stay identical.
    // E-ink is a display profile, not a setting: the saved theme stays untouched and only
    // what gets rendered is mapped, so switching the mode off restores the reader exactly.
    val eInkProfile = LocalEInkDisplay.current
    val eInkEnabled = eInkProfile.enabled
    val renderSettings = remember(settings, eInkProfile) { settings.forEInk(eInkProfile) }
    val paginatedSettings = remember(settings) { settings.withUncappedPageWidth() }
    // Measurement and rendering must share one real typeface (notably the
    // bundled Lato/Lexend files, plus imported custom fonts) or pagination
    // drifts from what is drawn.
    val readerFontFamily = rememberSharedReaderFontFamily(settings.fontFamily, settings.customFontPath)
    var pages by remember(book.id) { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var measuredPagesApplied by remember(book.id) { mutableStateOf(false) }
    var currentLocator by remember(book.id) { mutableStateOf(book.readerPosition) }
    // Restore guard (WebView branch): pre-anchor reports in the restored
    // chapter are dropped until the anchor is confirmed, the chapter moves,
    // or the user navigates explicitly — see shouldDropPreRestoreBridgePosition.
    var restoreAnchor by remember(book.id) { mutableStateOf(book.readerPosition) }
    fun clearRestoreAnchor(reason: String) {
        if (restoreAnchor != null) {
            logEpubPositionSave(
                "event=restore_guard_cleared reason=$reason bookId=${book.id} " +
                    "anchor=${restoreAnchor.epubPositionSummary()}"
            )
            restoreAnchor = null
        }
    }
    var currentPageIndex by remember(book.id) { mutableStateOf(book.lastPageIndex ?: 0) }
    var currentChapterIndex by remember(book.id) {
        mutableIntStateOf(book.readerPosition?.chapterIndex?.coerceAtLeast(0) ?: 0)
    }
    val activeCloudTtsChunk = cloudTtsState.progress.currentChunk


    // Android parity (chapter chaining): read-aloud plans one chapter at a
    // time. Planning the rest of the book on the main thread froze the UI
    // for ~23s on long books (ReaderTtsStart logs). [ttsActiveChapter] is
    // the chapter the current session is speaking; [ttsSessionBookId] pins
    // chain effects to this book because the engines are shared across
    // books; the handled counters snapshot engine state at composition so a
    // session finishing in another book never hijacks this reader.
    // Declared before the helpers (Kotlin locals are not hoisted).
    val scope = rememberCoroutineScope()
    var ttsActiveChapter by remember(book.id) { mutableStateOf<Int?>(null) }
    var ttsSessionBookId by remember(book.id) { mutableStateOf<String?>(null) }
    var localTtsHandledCompletion by remember(book.id) { mutableStateOf(localTts.completionCount) }
    var cloudTtsHandledCompletion by remember(book.id) { mutableStateOf(cloudTtsState.completionCount) }

    fun currentTtsChapterIndex(): Int? =
        currentLocator?.chapterIndex
            ?: pages.firstOrNull { it.pageIndex == currentPageIndex }?.chapterIndex
            ?: pages.firstOrNull()?.chapterIndex

    fun planChapterTtsChunks(epub: SharedEpubBook, chapterIndex: Int): List<ReaderTtsChunk> {
        // Reuse the measured pages: rebuilding a session re-paginates the
        // whole book, which is the other half of the start latency.
        val session = ReaderSessionState(
            reader = PaginatedReaderState(book = epub, pages = pages, currentPageIndex = currentPageIndex),
            navigationLocator = currentLocator,
        )
        return ReaderTtsPlanner.chunksForChapterFromLocation(session, chapterIndex)
            .withTtsReplacements(readerTtsReplacementPreferences, book.id)
    }

    // Android parity (scope.launch planning): even a single chapter can be
    // big enough to drop frames, so planning runs off the main thread and
    // the engine starts back on it. A second tap while planning cancels the
    // pending start; leaving the reader cancels via the screen scope.
    var ttsPlanJob by remember(book.id) { mutableStateOf<Job?>(null) }

    // Entering the reader must not look like "the audio stopped". Chrome is hidden on entry, so
    // the listen bar shows itself for a few seconds and then gets out of the way.
    var listenBarReveal by remember { mutableStateOf(nowListening != null) }
    // Keyed on the session appearing, not just on first composition: the host state can arrive a
    // frame later, and the reveal is the user's answer to "did my audio stop?".
    LaunchedEffect(nowListening != null) {
        if (nowListening != null) {
            listenBarReveal = true
            kotlinx.coroutines.delay(4_000)
            listenBarReveal = false
        }
    }

    /**
     * Routes a read-aloud start through the listen gate.
     *
     * Every chrome entry point (top bar, bottom bar, overflow rows, voice sheets) funnels through
     * here, so the rule cannot be forgotten by a new one. While a listen session owns the audio the
     * start is dropped rather than queued: the chrome shows read-aloud as unavailable, and the
     * listen bar's stop button is the reader's way to free it.
     */
    fun requestReadAloudStart(action: () -> Unit) {
        if (sharedReaderTtsAvailability(nowListening) == SharedReaderTtsAvailability.BLOCKED_BY_LISTEN) return
        action()
    }

    fun cancelTtsPlanning() {
        ttsPlanJob?.cancel()
        ttsPlanJob = null
    }

    fun startLocalTtsFromChapter(fromChapter: Int) {
        cancelTtsPlanning()
        val epub = loadedBook ?: return
        val planMark = TimeSource.Monotonic.markNow()
        ttsPlanJob = scope.launch(Dispatchers.Default) {
            var attempt = 0
            while (true) {
                var chapter = fromChapter
                var planned: List<ReaderTtsChunk> = emptyList()
                while (chapter < epub.chapters.size) {
                    planned = planChapterTtsChunks(epub, chapter)
                    if (planned.isNotEmpty()) break
                    chapter++
                }
                val plannedChapter = chapter.takeIf { planned.isNotEmpty() }
                when (
                    val decision = decideReaderTtsChain(
                        // fromChapter is the first chapter to try, so the chapter that just
                        // finished is the one before it.
                        completedChapterIndex = fromChapter - 1,
                        chapterCount = epub.chapters.size,
                        plannedChapterIndex = plannedChapter,
                        attempt = attempt,
                    )
                ) {
                    is ReaderTtsChainDecision.Start -> {
                        val startedChunks = planned
                        val startedTitle = epub.title
                        withContext(Dispatchers.Main) {
                            if (!isActive) return@withContext
                            ttsActiveChapter = decision.chapterIndex
                            ttsSessionBookId = book.id
                            localTtsHandledCompletion = localTts.completionCount
                            localTts.start(chunks = startedChunks, bookTitle = startedTitle, bookId = book.id)
                            println("[$ReaderTtsStartTag] ui localPlanned chapter=${decision.chapterIndex} chunks=${startedChunks.size} +${planMark.elapsedNow().inWholeMilliseconds}ms")
                        }
                        return@launch
                    }
                    is ReaderTtsChainDecision.Retry -> {
                        attempt += 1
                        println("[$ReaderTtsStartTag] ui localRetry chapter=$fromChapter attempt=$attempt")
                        delay(decision.delayMillis)
                    }
                    ReaderTtsChainDecision.EndOfBook -> {
                        withContext(Dispatchers.Main) {
                            println("[$ReaderTtsStartTag] ui localNoChapter bookId=${book.id} fromChapter=$fromChapter")
                            localTts.stop()
                        }
                        return@launch
                    }
                }
            }
        }
    }

    /** Starts read-aloud at the current chapter: the start both chrome bars request. */
    fun startReadAloudFromPage() {
        cloudTts?.stop()
        currentTtsChapterIndex()?.let { chapter -> startLocalTtsFromChapter(chapter) }
    }

    fun startCloudTtsFromChapter(fromChapter: Int, continued: Boolean) {
        val controller = cloudTts ?: return
        val epub = loadedBook ?: return
        cancelTtsPlanning()
        val planMark = TimeSource.Monotonic.markNow()
        ttsPlanJob = scope.launch(Dispatchers.Default) {
            var attempt = 0
            while (true) {
                var chapter = fromChapter
                var planned: List<ReaderTtsChunk> = emptyList()
                while (chapter < epub.chapters.size) {
                    planned = planChapterTtsChunks(epub, chapter)
                    if (planned.isNotEmpty()) break
                    chapter++
                }
                val plannedChapter = chapter.takeIf { planned.isNotEmpty() }
                when (
                    val decision = decideReaderTtsChain(
                        completedChapterIndex = fromChapter - 1,
                        chapterCount = epub.chapters.size,
                        plannedChapterIndex = plannedChapter,
                        attempt = attempt,
                    )
                ) {
                    is ReaderTtsChainDecision.Start -> {
                        val startedChunks = planned
                        val startedTitle = epub.title
                        withContext(Dispatchers.Main) {
                            if (!isActive) return@withContext
                            ttsActiveChapter = decision.chapterIndex
                            ttsSessionBookId = book.id
                            cloudTtsHandledCompletion = cloudTtsState.completionCount
                            controller.start(
                                chunks = startedChunks,
                                bookTitle = startedTitle,
                                bookId = book.id,
                                continueSession = continued,
                                // The reader's stored rate/pitch drive both engines (Android's
                                // START intent carries playback_speed/playback_pitch).
                                speechRate = localTts.speechRate,
                                speechPitch = localTts.speechPitch,
                            )
                            println("[$ReaderTtsStartTag] ui cloudPlanned chapter=${decision.chapterIndex} chunks=${startedChunks.size} continued=$continued +${planMark.elapsedNow().inWholeMilliseconds}ms")
                        }
                        return@launch
                    }
                    is ReaderTtsChainDecision.Retry -> {
                        attempt += 1
                        println("[$ReaderTtsStartTag] ui cloudRetry chapter=$fromChapter attempt=$attempt")
                        delay(decision.delayMillis)
                    }
                    ReaderTtsChainDecision.EndOfBook -> {
                        withContext(Dispatchers.Main) {
                            println("[$ReaderTtsStartTag] ui cloudNoChapter bookId=${book.id} fromChapter=$fromChapter")
                        }
                        return@launch
                    }
                }
            }
        }
    }

    fun toggleCloudTts() {
        val controller = cloudTts ?: return
        when {
            cloudTtsState.isPlaying || cloudTtsState.isLoading -> controller.pause()
            cloudTtsState.isPaused -> controller.resume()
            else -> loadedBook?.let {
                if (ttsPlanJob?.isActive == true) {
                    println("[$ReaderTtsStartTag] ui cloudCancel bookId=${book.id}")
                    cancelTtsPlanning()
                    return@let
                }
                requestReadAloudStart {
                    println("[$ReaderTtsStartTag] ui cloudToggle bookId=${book.id} page=$currentPageIndex mode=${settings.readingMode}")
                    localTts.stop()
                    currentTtsChapterIndex()?.let { chapter -> startCloudTtsFromChapter(chapter, continued = false) }
                }
            }
        }
    }
    var bookmarks by remember(book.id) { mutableStateOf(book.readerBookmarks) }
    var highlights by remember(book.id) { mutableStateOf(book.readerHighlights) }
    var jumpHistory by remember(book.id) { mutableStateOf(ReaderJumpHistory()) }
    var editingHighlight by remember(book.id) { mutableStateOf<UserHighlight?>(null) }
    // Host-owned, because delete confirmation is host policy: Android deletes from the sheet
    // immediately, this host asks first. The sheet calls onDelete and nothing more.
    var confirmDeleteHighlight by remember(book.id) { mutableStateOf<UserHighlight?>(null) }
    var showHighlightPaletteManager by remember(book.id) { mutableStateOf(false) }
    // Match Android's distraction-free reader entry; a reader tap reveals chrome.
    var showChrome by remember(book.id) { mutableStateOf(false) }
    var showFormatSheet by remember(book.id) { mutableStateOf(false) }
    var showJustifyWarningDialog by remember(book.id) { mutableStateOf(false) }
    var showThemeSheet by remember(book.id) { mutableStateOf(false) }
    var showNewTabSheet by remember(book.id) { mutableStateOf(false) }
    var showVisualOptionsSheet by remember(book.id) { mutableStateOf(false) }
    var showSearch by remember(book.id) { mutableStateOf(false) }
    var showSearchResultsPanel by remember(book.id) { mutableStateOf(true) }
    var searchQuery by remember(book.id) { mutableStateOf("") }
    var searchRequestId by remember(book.id) { mutableLongStateOf(0L) }
    var immediateSearchRequestId by remember(book.id) { mutableLongStateOf(-1L) }
    var searchResults by remember(book.id) { mutableStateOf<List<SharedMobileEpubSearchResult>>(emptyList()) }
    var isSearchInProgress by remember(book.id) { mutableStateOf(false) }
    var searchResultIndex by remember(book.id) { mutableIntStateOf(-1) }
    // Library inside-files deep-link for this book (null for normal opens).
    // Consumed once the auto-step lands; the host clears its copy via
    // onLibrarySearchDeepLinkConsumed.
    val librarySearchLink = librarySearchDeepLink?.takeIf { it.bookId == book.id }
    var librarySearchAutoStepDone by remember(book.id) { mutableStateOf(false) }
    var pullDirection by remember(book.id) { mutableStateOf<String?>(null) }
    var pullProgress by remember(book.id) { mutableStateOf(0f) }
    var showSlider by remember(book.id) { mutableStateOf(initialPageSliderVisible) }
    // Android parity (PageScrubbingAnimation): live scrub position while the
    // slider thumb is dragged; null when released.
    var sliderScrubPage by remember(book.id) { mutableStateOf<Int?>(null) }
    var showMore by remember(book.id) { mutableStateOf(false) }
    var showAiHub by remember(book.id) { mutableStateOf(false) }
    var aiCacheRevision by remember(book.id) { mutableIntStateOf(0) }
    var pendingSummarySave by remember(book.id) { mutableStateOf<Triple<String, Int, String>?>(null) }
    var showFileInfo by remember(book.id) { mutableStateOf(false) }
    var showCustomizeToolsSheet by remember(book.id) { mutableStateOf(false) }
    var showScreenOrientationSheet by remember(book.id) { mutableStateOf(false) }
    var showBrightnessSheet by remember(book.id) { mutableStateOf(false) }
    var showPerceptionLinesSheet by remember(book.id) { mutableStateOf(false) }
    // Host-persisted (Android SharedPreferences / iOS NSUserDefaults) but reader-local: switching
    // it never touches ReaderSettings, so it cannot invalidate pagination or a measurement key.
    var perceptionLines by remember(book.id) { mutableStateOf(initialPerceptionLines.sanitized()) }
    val updatePerceptionLines: (ReaderPerceptionLinesSettings) -> Unit = { next ->
        val sanitized = next.sanitized()
        if (sanitized != perceptionLines) {
            perceptionLines = sanitized
            onPerceptionLinesChange(sanitized)
        }
    }
    var showTtsReplacementsSheet by remember(book.id) { mutableStateOf(false) }
    var showTtsSettingsSheet by remember(book.id) { mutableStateOf(false) }
    var showBookReplacementsSheet by remember(book.id) { mutableStateOf(false) }
    var ttsOverlaySize by remember(book.id, initialTtsOverlaySize) {
        mutableStateOf(initialTtsOverlaySize)
    }
    var pendingExternalLink by remember(book.id) { mutableStateOf<String?>(null) }
    var activeFootnote by remember(book.id) { mutableStateOf<SharedMobileEpubFootnote?>(null) }
    var keepScreenOn by remember(book.id) { mutableStateOf(initialKeepScreenOn) }
    var autoScrollModeActive by remember(book.id) { mutableStateOf(false) }
    var autoScroll by remember(book.id) { mutableStateOf(false) }
    var autoScrollUseSlider by remember { mutableStateOf(initialAutoScrollUseSlider) }
    var autoScrollMusicianMode by remember { mutableStateOf(initialAutoScrollMusicianMode) }
    var autoScrollAdvanceChapters by remember { mutableStateOf(initialAutoScrollAdvanceChapters) }
    var autoScrollCollapsed by remember(book.id) { mutableStateOf(false) }
    var autoScrollTemporarilyPaused by remember(book.id) { mutableStateOf(false) }
    var autoScrollPauseRequestId by remember(book.id) { mutableLongStateOf(0L) }
    var autoScrollStoppedAtChapterEnd by remember(book.id) { mutableStateOf(false) }
    var autoScrollIsLocal by remember(book.id) { mutableStateOf(book.readerAutoScrollIsLocal) }
    var useNativeVerticalRenderer by remember(book.id) { mutableStateOf(initialUseNativeVerticalRenderer) }
    val nativeVerticalScrollController = remember(book.id) { SharedNativeVerticalScrollController() }
    val nativePaginatedPositionController = remember(book.id) {
        SharedNativePaginatedPositionController()
    }
    val webViewPositionController = remember(book.id) { SharedMobileEpubWebViewController() }
    var autoScrollLocalProfile by remember(book.id) {
        mutableStateOf(
            book.readerAutoScrollLocalSpeed?.let { speed ->
                ReaderAutoScrollProfile(
                    speed = migrateLegacyIosReaderAutoScrollSpeed(speed),
                    minSpeed = book.readerAutoScrollLocalMinSpeed
                        ?.let(::migrateLegacyIosReaderAutoScrollSpeed)
                        ?: readerAutoScrollProfile.minSpeed,
                    maxSpeed = book.readerAutoScrollLocalMaxSpeed
                        ?.let(::migrateLegacyIosReaderAutoScrollSpeed)
                        ?: readerAutoScrollProfile.maxSpeed,
                ).sanitized()
            }
        )
    }
    var autoScrollProfile by remember(book.id) {
        mutableStateOf(
            if (book.readerAutoScrollIsLocal) autoScrollLocalProfile ?: readerAutoScrollProfile.sanitized()
            else readerAutoScrollProfile.sanitized()
        )
    }
    // Android parity (EpubReaderDrawer): the drawer's pager state is hoisted so the
    // last-viewed tab survives open/close cycles for this reading session; nothing
    // forces a tab when the drawer opens (the TOC tool just opens it).
    // Sections mirror the Android drawer exactly: chapters always lead and the text-tab list only
    // appears when this reader actually owns tabs.
    val drawerSections = remember(textTabsEnabled, textTabs.isNotEmpty()) {
        epubDrawerSections(
            EpubDrawerCapabilities(
                tabsEnabled = textTabsEnabled,
                hasOpenTabs = textTabs.isNotEmpty(),
            )
        )
    }
    val drawerPagerState = rememberPagerState(pageCount = { drawerSections.size })
    var selectedTocIndex by remember(book.id) { mutableIntStateOf(-1) }
    var explicitNavigationLocator by remember(book.id) { mutableStateOf<ReaderLocator?>(null) }
    var explicitNavigationFragment by remember(book.id) { mutableStateOf<String?>(null) }
    var explicitNavigationChunkIndex by remember(book.id) { mutableStateOf<Int?>(null) }
    var explicitNavigationChunkHtml by remember(book.id) { mutableStateOf<String?>(null) }
    var navigationRequestId by remember(book.id) { mutableLongStateOf(0L) }
    var commandScript by remember(book.id) { mutableStateOf<String?>(null) }
    // One-shot user gesture (scroll-to-top / musician jump). Kept apart from the auto-scroll
    // start/stop command so only the former suppresses the retrying locator restore.
    var directNavigationCommandScript by remember(book.id) { mutableStateOf<String?>(null) }
    var directNavigationRequestId by remember(book.id) { mutableLongStateOf(Long.MIN_VALUE) }
    var readerViewport by remember(book.id) { mutableStateOf(ReaderViewportSpec(0, 0)) }
    var paginatedStableTopInset by remember { mutableStateOf(0.dp) }
    val readerDensity = LocalDensity.current
    val readerTextMeasurer = rememberTextMeasurer()
    val paginationCacheWriteScope = rememberCoroutineScope()
    val epubPaginationCache = remember(book.id) { SharedEpubPaginationCache() }
    val measuredPaginator = remember(
        readerTextMeasurer,
        readerDensity,
        settings.fontFamily,
        settings.customFontPath,
        readerFontFamily,
        epubPaginationCache,
        paginationCacheWriteScope
    ) {
        SharedMeasuredEpubPaginator(
            textMeasurer = readerTextMeasurer,
            density = readerDensity,
            fontFamily = readerFontFamily,
            pageCache = epubPaginationCache,
            cacheWriteScope = paginationCacheWriteScope
        )
    }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val focusManager = LocalFocusManager.current
    val copiedTextLabel = readerString("clip_label_copied_text", "Copied Text")
    val copiedLinkLabel = readerString("clip_label_copied_link", "Copied Link")
    val clipboardErrorMessage = readerString("error_copy_to_clipboard", "Could not copy to clipboard")

    fun copyToClipboard(text: String, label: String = copiedTextLabel): SharedClipboardResult {
        val result = writeSharedClipboard(label = label, text = text)
        if (!result.success) onClipboardError?.invoke(clipboardErrorMessage)
        return result
    }
    val sanitizedToolbarPreferences = readerToolbarPreferences.sanitized()
    val visibleToolbarTools = sanitizedToolbarPreferences.orderedVisibleTools().filter {
        it in SharedMobileEpubCustomizableTools && (it != ReaderTool.AI_FEATURES || readerAiAvailable)
    }
    val mobileBottomToolIds = migrateReaderBottomToolIds(sanitizedToolbarPreferences.bottomToolIds)
    val bottomToolbarTools = visibleToolbarTools.filter { tool ->
        tool in SharedMobileEpubToolbarTools && tool.id in mobileBottomToolIds
    }
    val topToolbarTools = visibleToolbarTools.filter { tool ->
        tool in SharedMobileEpubToolbarTools && tool.id !in mobileBottomToolIds
    }
    val systemBarsVisibility = mobileEpubSystemBarsVisibility(settings.systemUiMode, showChrome)
    val systemUiHidden = !systemBarsVisibility.statusBarsVisible
    val navigationUiHidden = !systemBarsVisibility.navigationBarsVisible
    // Android parity (EpubReaderRenderSurfaces paginated + WebView branch below):
    // the native paginated pager is measured inside the PageInfo reserve, so
    // pagination and rendering share one box and text never slides under the
    // bar. The reserve covers the bar's full visual height (content row plus
    // the maximum bottom safe pad, like Android's exact bar height) and stays
    // stable across chrome toggles: the live chrome-dependent pad would
    // repaginate on every tap, so the paginator uses the chrome-independent
    // maximum and the render box shares it. Chrome and the tab strip themselves
    // paint over the page; reserving their height on every page left a blank
    // band at the top while reading.
    val readerTabStripVisible = textTabsEnabled && textTabs.isNotEmpty() && !tabStripHidden
    val pageInfoBarContentHeight = sharedMobileEpubPageInfoBarContentHeight()
    val nativePaginatedPageInfoReserveTop = if (
        settings.pageInfoPosition == PageInfoPosition.TOP &&
        shouldReserveEpubPageInfoBarSpace(
            pageInfoMode = settings.pageInfoMode,
            showReaderChrome = showChrome,
            isNativeVerticalMode = false
        )
    ) {
        pageInfoBarContentHeight
    } else {
        0.dp
    }
    val nativePaginatedPageInfoMaxBottomPad =
        rememberSharedMobileEpubPageInfoMaxBottomPad(settings.pageInfoPosition)
    val nativePaginatedPageInfoReserveBottom = pageInfoBarBottomReserve(
        pageInfoPosition = settings.pageInfoPosition,
        pageInfoMode = settings.pageInfoMode,
        showReaderChrome = showChrome,
        barVisible = shouldShowEpubPageInfoBar(
            pageInfoMode = settings.pageInfoMode,
            showReaderChrome = showChrome
        ),
        contentHeight = pageInfoBarContentHeight,
        bottomPad = nativePaginatedPageInfoMaxBottomPad
    )
    // Chrome and the tab strip paint over the page. Reserving their height
    // permanently left a blank band above every page, so the pager keeps the
    // full page height and the transient chrome draws on top. Page position and
    // page breaks stay fixed when chrome toggles.
    val nativePaginatedTopReserve = nativePaginatedPageInfoReserveTop

    fun refreshSelectedTocIndex(
        locator: ReaderLocator? = currentLocator,
        activeHref: String? = null,
        activeFragmentId: String? = null
    ) {
        val epub = loadedBook ?: return
        val effectiveLocator = locator ?: ReaderLocator(
            chapterIndex = currentChapterIndex,
            href = epub.chapters.getOrNull(currentChapterIndex)?.baseHref
        )
        readerTocActiveIndex(
            entries = epub.effectiveReaderTocEntries(),
            book = epub,
            locator = effectiveLocator,
            activeHref = activeHref,
            activeFragmentId = activeFragmentId
        )?.let { selectedTocIndex = it }
    }

    DisposableEffect(readerScreenOrientationMode, onApplyReaderScreenOrientation) {
        onApplyReaderScreenOrientation(readerScreenOrientationMode)
        onDispose { onApplyReaderScreenOrientation(ReaderScreenOrientationMode.FOLLOW_SYSTEM) }
    }

    fun openReaderDrawer() {
        scope.launch {
            if (motionPolicy.animationsEnabled) drawerState.open() else drawerState.snapTo(DrawerValue.Open)
            focusManager.clearFocus(force = true)
        }
    }

    LaunchedEffect(loadedBook?.id) {
        loadedBook?.let {
            measuredPagesApplied = false
            jumpHistory = jumpHistory.pruned(it.chapters.size)
            currentChapterIndex = currentChapterIndex.coerceIn(0, it.chapters.lastIndex.coerceAtLeast(0))
            if (selectedTocIndex < 0) {
                refreshSelectedTocIndex()
            }
            onMetadataLoaded(it.title, it.author)
        }
    }

    // Android parity (PaginatedReader BoxWithConstraints): onSizeChanged above
    // observes the pre-inset fullscreen box, but the pager renders inside the
    // status inset and the PageInfo reserve. Deriving the paginated viewport
    // arithmetically keeps measured pagination and rendering on the same box.
    // Android benchmark (EpubReaderScreen stableChromeTopPadding): paginate
    // against the status-bar height even while the status bar is hidden with
    // the chrome. Using the visible inset here made every chrome toggle change
    // the measured viewport by 62pt on iOS and reflow the page.
    val currentSafeTopInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    LaunchedEffect(currentSafeTopInset) {
        if (currentSafeTopInset > paginatedStableTopInset) {
            paginatedStableTopInset = currentSafeTopInset
        }
    }
    val paginatedViewportTopInset = if (settings.systemUiMode == SystemUiMode.HIDDEN) {
        0.dp
    } else {
        maxOf(currentSafeTopInset, paginatedStableTopInset)
    }
    // iOS landscape notch: the physical cutout lives in the horizontal
    // safeDrawing insets even when status bars hide. Pagination must measure
    // inside it and rendering must pad inside it, or spread pages hide behind
    // the notch. Always applied, unlike the chrome-dependent top inset.
    val readerLayoutDirection = LocalLayoutDirection.current
    val paginatedViewportHorizontalInsets = WindowInsets.safeDrawing.asPaddingValues().let { pads ->
        pads.calculateLeftPadding(readerLayoutDirection) + pads.calculateRightPadding(readerLayoutDirection)
    }
    val paginatedContentViewport = remember(
        readerViewport,
        paginatedViewportTopInset,
        paginatedViewportHorizontalInsets,
        nativePaginatedTopReserve,
        nativePaginatedPageInfoReserveBottom,
        settings.readingMode,
        readerDensity
    ) {
        if (settings.readingMode != ReaderReadingMode.PAGINATED || !readerViewport.isSpecified) {
            readerViewport
        } else {
            with(readerDensity) {
                val usedHeightPx = (
                    paginatedViewportTopInset.roundToPx() +
                        nativePaginatedTopReserve.roundToPx() +
                        nativePaginatedPageInfoReserveBottom.roundToPx()
                    ).coerceAtLeast(0)
                val usedWidthPx = paginatedViewportHorizontalInsets.roundToPx().coerceAtLeast(0)
                readerViewport.copy(
                    widthPx = (readerViewport.widthPx - usedWidthPx).coerceAtLeast(1),
                    heightPx = (readerViewport.heightPx - usedHeightPx).coerceAtLeast(1)
                )
            }
        }
    }

    // Android parity (PaginatedReader 400ms debounce): format sliders fire
    // onSettingsChange per pixel; without a debounce every tick pays a full
    // ReaderEngine.createSession + repaginate + persist, which froze iOS while
    // fiddling with font settings. Initial open stays fast (no delay when no
    // pages yet); subsequent layout changes wait for 400ms quiet.
    LaunchedEffect(loadedBook, paginatedSettings.layoutSignature(), paginatedContentViewport) {
        val epub = loadedBook ?: return@LaunchedEffect
        if (pages.isNotEmpty()) delay(400)
        if (measuredPagesApplied) return@LaunchedEffect
        val locator = currentLocator ?: book.readerPosition
        val sessionMark = sharedEpubOpenTraceMark()
        val readerState = withContext(Dispatchers.Default) {
            ReaderEngine(
                density = readerDensity.density,
                fontScale = readerDensity.fontScale
            ).createSession(
                book = epub,
                settings = paginatedSettings,
                initialPageIndex = currentPageIndex,
                initialLocator = locator,
                viewport = paginatedContentViewport.takeIf { it.isSpecified }
            ).reader
        }
        sharedEpubOpenTrace { "readerScreen estimateSession ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(sessionMark))} pages=${readerState.pages.size}" }
        pages = readerState.pages
        currentPageIndex = readerState.currentPageIndex.coerceIn(0, readerState.pages.lastIndex.coerceAtLeast(0))
    }

    LaunchedEffect(
        loadedBook,
        paginatedSettings.layoutSignature(),
        paginatedContentViewport,
        measuredPaginator
    ) {
        val epub = loadedBook ?: return@LaunchedEffect
        if (paginatedSettings.readingMode != ReaderReadingMode.PAGINATED) return@LaunchedEffect
        if (!paginatedContentViewport.isSpecified) return@LaunchedEffect
        // Android parity (PaginatedReader 400ms debounce): see estimateSession
        // above. Without this, dragging a format slider repaginates every tick.
        if (measuredPagesApplied) delay(400)
        val paginateMark = sharedEpubOpenTraceMark()
        sharedEpubOpenTrace { "readerScreen measuredPaginate start viewport=${paginatedContentViewport.widthPx}x${paginatedContentViewport.heightPx}" }
        val measuredPages = withContext(Dispatchers.Default) {
            measuredPaginator.paginate(epub, paginatedSettings, paginatedContentViewport)
        }
        sharedEpubOpenTrace { "readerScreen measuredPaginate done pages=${measuredPages.size} ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(paginateMark))}" }
        measuredPagesApplied = true
        val anchor = currentLocator ?: book.readerPosition
        val targetIndex = anchor
            ?.let { measuredPages.findPageIndexForLocator(it) }
            ?.takeIf { it >= 0 }
            ?: currentPageIndex.coerceIn(0, measuredPages.lastIndex.coerceAtLeast(0))
        pages = measuredPages
        currentPageIndex = targetIndex
    }

    // Android parity (EpubReaderScreen LaunchedEffect(configuration.orientation)):
    // a rotation reflows the vertical document, so the retained pixel scroll
    // offset lands somewhere else. Android waits 300 ms for that relayout and
    // then scrolls the WebView back to the position it held — and it does this
    // only for the WebView branch; the native vertical flow keeps its position
    // through LazyListState index retention on both platforms. The shared
    // readers take the same anchor as a fresh position request: the WebView
    // re-runs its scroll-to-locator script (which also engages the document's
    // pending-restore guard while WebKit reflows).
    var previousVerticalViewport by remember(book.id) { mutableStateOf(ReaderViewportSpec(0, 0)) }
    LaunchedEffect(readerViewport, settings.readingMode, useNativeVerticalRenderer) {
        val previous = previousVerticalViewport
        previousVerticalViewport = readerViewport
        if (settings.readingMode != ReaderReadingMode.VERTICAL) return@LaunchedEffect
        if (useNativeVerticalRenderer) return@LaunchedEffect
        if (!sharedReaderViewportFlippedOrientation(
                previousWidthPx = previous.widthPx,
                previousHeightPx = previous.heightPx,
                currentWidthPx = readerViewport.widthPx,
                currentHeightPx = readerViewport.heightPx,
            )
        ) {
            return@LaunchedEffect
        }
        // Capture before the wait: the reflowed document reports a drifted
        // position, and the pre-rotation anchor is the one to restore.
        val anchor = currentLocator ?: return@LaunchedEffect
        val requestIdAtFlip = navigationRequestId
        delay(SharedReaderOrientationRestoreDelayMillis)
        // A jump, page turn, or TTS follow during the wait owns the reader now.
        if (navigationRequestId != requestIdAtFlip) return@LaunchedEffect
        explicitNavigationLocator = anchor
        explicitNavigationFragment = null
        explicitNavigationChunkIndex = null
        explicitNavigationChunkHtml = null
        currentLocator = anchor
        navigationRequestId++
    }

    LaunchedEffect(keepScreenOn) { onKeepScreenOnChange(keepScreenOn) }
    LaunchedEffect(book.id, showSlider) {
        onPageSliderVisibilityPreferenceChange(showSlider)
    }
    LaunchedEffect(settings.systemUiMode, settings.darkMode, settings.backgroundColorArgb, showChrome) {
        val backgroundArgb = settings.backgroundColorArgb ?: if (settings.darkMode) 0xFF121212L else 0xFFFFFFFFL
        onSystemUiAppearanceChange(
            systemUiHidden,
            navigationUiHidden,
            backgroundArgb.hasDarkReaderBackground(),
            backgroundArgb
        )
    }
    DisposableEffect(book.id) {
        onDispose {
            onKeepScreenOnChange(false)
            onSystemUiRelease()
        }
    }
    LaunchedEffect(autoScroll, autoScrollProfile.speed, autoScrollTemporarilyPaused, useNativeVerticalRenderer) {
        if (useNativeVerticalRenderer) return@LaunchedEffect
        when {
            !autoScroll -> {
                commandScript = SharedMobileEpubAutoScrollStopScript
                navigationRequestId++
            }
            autoScrollTemporarilyPaused -> {
                // The pause path and direct gestures own the command channel while paused. Writing a
                // stop here would overwrite an up-arrow or musician jump that was requested in the same
                // click that started the pause.
            }
            else -> {
                commandScript = sharedMobileEpubAutoScrollStartScript(autoScrollProfile.speed)
                navigationRequestId++
            }
        }
    }
    LaunchedEffect(localTts.isSessionActive) {
        if (!localTts.isSessionActive) detachedTtsChunkIndex = null
    }
    // Android parity (chapter chaining): a chapter finishing naturally
    // starts the next non-empty chapter in a continued session; the last
    // chapter ends the session. The book pin keeps a session finishing in
    // another book from hijacking this reader (engines are app-shared).
    LaunchedEffect(localTts.completionCount) {
        if (localTts.completionCount == localTtsHandledCompletion) return@LaunchedEffect
        localTtsHandledCompletion = localTts.completionCount
        if (!localTts.isSessionActive || ttsSessionBookId != book.id) return@LaunchedEffect
        val next = (ttsActiveChapter ?: return@LaunchedEffect) + 1
        println("[$ReaderTtsStartTag] ui localChain bookId=${book.id} nextChapter=$next")
        startLocalTtsFromChapter(next)
    }
    LaunchedEffect(cloudTtsState.completionCount) {
        if (cloudTtsState.completionCount == cloudTtsHandledCompletion) return@LaunchedEffect
        cloudTtsHandledCompletion = cloudTtsState.completionCount
        if (ttsSessionBookId != book.id || cloudTts == null) return@LaunchedEffect
        val next = (ttsActiveChapter ?: return@LaunchedEffect) + 1
        println("[$ReaderTtsStartTag] ui cloudChain bookId=${book.id} nextChapter=$next")
        startCloudTtsFromChapter(next, continued = true)
    }
    LaunchedEffect(localTts.isSessionActive, cloudTtsState.isPlaying, cloudTtsState.isLoading) {
        // Android parity (EpubReaderScreen.startTts): starting TTS turns
        // auto-scroll off. Android never lifts the auto-scroll overlay above the
        // TTS bar because the two can only be active one at a time.
        val ttsActive = localTts.isSessionActive || cloudTtsState.isPlaying || cloudTtsState.isLoading
        if (ttsActive && autoScrollModeActive) {
            autoScrollModeActive = false
            autoScroll = false
            autoScrollTemporarilyPaused = false
            autoScrollPauseRequestId++
        }
    }
    LaunchedEffect(loadedBook, searchQuery, searchRequestId, pages) {
        val epub = loadedBook
        val query = searchQuery.trim()
        if (epub == null || query.isBlank()) {
            searchResults = emptyList()
            searchResultIndex = -1
            isSearchInProgress = false
            return@LaunchedEffect
        }
        delay(readerSearchDelayMillis(searchRequestId, immediateSearchRequestId))
        isSearchInProgress = true
        try {
            searchResults = withContext(Dispatchers.Default) { epub.searchMobileEpub(query, pages) }
            searchResultIndex = -1
            showSearchResultsPanel = true
        } finally {
            isSearchInProgress = false
        }
    }

    // Library inside-files deep-link: mirror a manual search open (search UI
    // with the query, results panel, no field focus) so the landing uses the
    // real reader search instead of a blind jump.
    // (Auto-step lives after navigateSearchResult below: local funs are not
    // hoisted, so the effect cannot sit with the search effect above.)

    val pageCount = pages.size.coerceAtLeast(1)

    // Android benchmark (EpubReaderScreen.kt:1795-1812 toggleEpubPageSlider):
    // guard against opening the slider before pagination exists, reveal chrome,
    // and hide the format sheet when the slider opens.
    val notPaginatedMessage = readerString("msg_book_not_paginated", "Book is not paginated yet.")
    fun togglePageSlider() {
        if (!showSlider && settings.readingMode == ReaderReadingMode.PAGINATED && pages.isEmpty()) {
            onShowBanner(notPaginatedMessage)
            return
        }
        showSlider = !showSlider
        showChrome = true
        if (showSlider) showFormatSheet = false
    }
    val liveVerticalLocator = currentLocator.takeIf { settings.readingMode == ReaderReadingMode.VERTICAL }
    // Android parity (currentSpreadFirstBookPage): paginated info always reads
    // the normalized spread start so an odd transient index can't show the
    // previous spread's chapter. Vertical keeps the live locator.
    val paginatedSpreadStart = ReaderSpreadLayout.normalizePageIndex(currentPageIndex, pageCount, settings)
    val paginatedInfoPageIndex = if (settings.readingMode == ReaderReadingMode.PAGINATED) {
        paginatedSpreadStart
    } else {
        currentPageIndex
    }
    val pageInfo = remember(loadedBook, pages, paginatedInfoPageIndex, liveVerticalLocator) {
        loadedBook?.let { sharedReaderPageInfo(it, pages, paginatedInfoPageIndex, liveVerticalLocator) }
    }
    // Spread-aware chapter + range for the info bar (Android EpubReaderScreen
    // paginated bar): first page's chapter with "3" or "3-4" inside it.
    // Falls back to null outside paginated mode so vertical keeps TOC logic.
    val paginatedSpreadChapterIndex = if (settings.readingMode == ReaderReadingMode.PAGINATED) {
        remember(pages, paginatedSpreadStart, settings) {
            sharedPaginatedSpreadChapterIndex(pages, paginatedSpreadStart, settings)
        }
    } else {
        null
    }
    val paginatedSpreadPositionLabel = if (settings.readingMode == ReaderReadingMode.PAGINATED) {
        remember(pages, paginatedSpreadStart, settings) {
            sharedPaginatedSpreadPositionLabel(pages, paginatedSpreadStart, settings)
        }
    } else {
        null
    }
    val progress = pageInfo?.progressPercent?.toFloat()
        ?: ((paginatedInfoPageIndex + 1).toFloat() / pageCount) * 100f
    // Hoisted: the WebView reserve below needs the same bar geometry the
    // overlays further below use. Single definitions here keep the bar height, the
    // safe extension, and the content reserve in agreement.
    val pageInfoVisible = shouldShowEpubPageInfoBar(
        pageInfoMode = settings.pageInfoMode,
        showReaderChrome = showChrome
    ) && loadedBook != null && pages.isNotEmpty()
    // Android parity (vertical/paginated info bars): fade with the
    // shared 200ms spec instead of popping.
    //
    // The bar owns a bottom safe extension only when no toolbar sits
    // below it: with chrome shown the toolbar's own safe padding
    // covers the home-indicator zone, so the bar needs none (its old
    // extension hid invisibly behind the toolbar anyway). Exactly one
    // safe-zone filler exists in every state.
    val pageInfoApplySystemBarsInsets =
        settings.pageInfoPosition == PageInfoPosition.TOP && !systemUiHidden ||
            settings.pageInfoPosition == PageInfoPosition.BOTTOM && !showChrome &&
            (!navigationUiHidden || sharedMobileEpubPageInfoAlwaysApplyBottomSafeInset)
    val pageInfoBottomPad = rememberSharedMobileEpubPageInfoBottomPad(
        settings.pageInfoPosition,
        pageInfoApplySystemBarsInsets
    )

    fun currentReaderSnapshot(): SharedMobileEpubReaderSnapshot? {
        val locator = currentLocator ?: return null
        return SharedMobileEpubReaderSnapshot(
            locator = locator,
            settings = settings,
            bookmarks = bookmarks,
            highlights = highlights,
            progressPercent = progress.coerceIn(0f, 100f),
            pageIndex = currentPageIndex,
            pageCount = pageCount,
            formatIsLocal = isLocalFormatMode,
            localFormatSettings = localFormatSettings,
            themeIsLocal = isLocalThemeMode,
            localThemeSettings = localThemeSettings,
            autoScrollIsLocal = autoScrollIsLocal,
            autoScrollLocalSpeed = autoScrollLocalProfile?.speed,
            autoScrollLocalMinSpeed = autoScrollLocalProfile?.minSpeed,
            autoScrollLocalMaxSpeed = autoScrollLocalProfile?.maxSpeed,
        )
    }

    LaunchedEffect(currentLocator, settings, bookmarks, highlights, currentPageIndex, pageCount, isLocalFormatMode, localFormatSettings, isLocalThemeMode, localThemeSettings, autoScrollIsLocal, autoScrollLocalProfile) {
        delay(220)
        val snapshot = currentReaderSnapshot()
        if (snapshot == null) {
            logEpubPositionSave("event=autosave_skip reason=null_locator bookId=${book.id}")
        } else {
            logEpubPositionSave(
                "event=autosave_emit bookId=${book.id} page=${snapshot.pageIndex}/${snapshot.pageCount} " +
                    "progress=${snapshot.progressPercent} locator=${snapshot.locator.epubPositionSummary()}"
            )
        }
        snapshot?.let(onReaderStateChange)
    }

    /**
     * Hands a text tab to the host, persisting this reader's position first.
     *
     * The autosave above is debounced, so a scroll in the last 220ms would otherwise reopen the
     * target tab at the position of the *previous* snapshot. The host reopens from the persisted
     * row, so the snapshot has to be synchronous here — this renderer resolves its locator on the
     * main thread, which is exactly what makes that possible.
     */
    fun openTextTabNow(tab: BookItem) {
        currentReaderSnapshot()?.let(onReaderStateChange)
        onOpenTextTab(tab)
    }

    // Repair stored highlight locators that point at the wrong place.
    //
    // Highlights written before the reader had a usable coordinate space carry offsets that were
    // computed against block-relative positions, so they resolve to somewhere else in the chapter.
    // Only the chapter's own text can say where they should point, and a reader only sees the chapters
    // it opens, so this runs per chapter as its pages become available rather than over the whole book.
    // Android does the same thing through `onGetChapterTextBlocks`; this is the iOS equivalent, kept
    // here so both platforms repair the same way.
    val chapterTextIndexes = remember { mutableStateOf(emptyMap<Int, EpubChapterTextIndex>()) }
    LaunchedEffect(highlights, pages, loadedBook) {
        // Every chapter that holds a highlight, not only the ones whose highlights lack offsets: a
        // legacy highlight has offsets and they are wrong, which is exactly what the repair fixes.
        val chaptersWithHighlights = highlights
            .mapNotNull { it.locator.chapterIndex ?: it.chapterIndex }
            .distinct()
        for (chapterIndex in chaptersWithHighlights) {
            if (chapterTextIndexes.value.containsKey(chapterIndex)) continue
            // Index the whole chapter, not the concatenation of its pages. Page fragments repeat the
            // block index they were split from, and those fragments change on every repagination, so
            // an index built from them gives the same block several identities and stores offsets in
            // a coordinate space that moves with the layout. The chapter's blocks are stable and are
            // what Android indexes too. Pages remain the fallback for a chapter the parser exposed
            // only as paginated content.
            val chapterBlocks = loadedBook
                ?.chapters
                ?.getOrNull(chapterIndex)
                ?.semanticBlocks
                ?.takeIf { it.isNotEmpty() }
            val blocks = chapterBlocks ?: pages
                .filter { it.chapterIndex == chapterIndex }
                .flatMap { it.semanticBlocks }
            val index = EpubChapterTextIndex.of(chapterIndex, blocks) ?: continue
            chapterTextIndexes.value = chapterTextIndexes.value + (chapterIndex to index)
            val repaired = index.repairHighlights(highlights)
            if (repaired.unchanged) continue
            logSharedReaderDiagnostic("HighlightDiag") {
                "highlight_repair platform=shared chapter=$chapterIndex repaired=${repaired.repaired} " +
                    "of=${highlights.size}"
            }
            highlights = repaired.highlights
        }
    }

    fun closeReader() {
        val snapshot = currentReaderSnapshot()
        logEpubPositionSave(
            "event=close_save bookId=${book.id} " +
                (snapshot?.let { "page=${it.pageIndex}/${it.pageCount} progress=${it.progressPercent} locator=${it.locator.epubPositionSummary()}" }
                    ?: "snapshot=null")
        )
        snapshot?.let(onReaderStateChange)
        onBack()
    }

    fun detachVerticalReaderFromTts() {
        if (
            settings.readingMode == ReaderReadingMode.VERTICAL &&
            localTts.isSessionActive
        ) {
            detachedTtsChunkIndex = activeTtsChunk?.index
        }
    }

    fun temporarilyPauseAutoScroll(durationMillis: Long) {
        if (!autoScrollModeActive || !autoScroll) return
        val requestId = ++autoScrollPauseRequestId
        // Stop the running JS loop immediately. Direct gestures overwrite this with their own
        // stop+scroll command; the auto-scroll effect deliberately leaves the channel alone while
        // temporarily paused.
        if (!useNativeVerticalRenderer) {
            commandScript = SharedMobileEpubAutoScrollStopScript
            navigationRequestId++
        }
        autoScrollTemporarilyPaused = true
        scope.launch {
            delay(durationMillis)
            if (requestId == autoScrollPauseRequestId && autoScrollModeActive && autoScroll) {
                autoScrollTemporarilyPaused = false
            }
        }
    }

    fun requestDirectNavigation(script: String) {
        directNavigationCommandScript = script
        navigationRequestId++
        directNavigationRequestId = navigationRequestId
    }

    fun performMusicianGesture(plan: ReaderMusicianGesturePlan) {
        temporarilyPauseAutoScroll(plan.pauseMillis)
        if (useNativeVerticalRenderer && settings.readingMode == ReaderReadingMode.VERTICAL) {
            when (plan.target) {
                ReaderMusicianNavigationTarget.START -> scope.launch {
                    // Android parity: the musician hold-left gesture is a chapter jump, not a
                    // whole-book jump. Shared native vertical renders the whole book in one list.
                    nativeVerticalScrollController.scrollToChapterStart(currentChapterIndex)
                }
                ReaderMusicianNavigationTarget.END -> scope.launch { nativeVerticalScrollController.scrollToEnd() }
                ReaderMusicianNavigationTarget.RELATIVE -> scope.launch {
                    nativeVerticalScrollController.scrollByViewportFraction(plan.relativeViewportDelta)
                }
            }
        } else {
            val stopScript = "if (window.autoScroll) window.autoScroll.stop();"
            requestDirectNavigation(
                stopScript + "\n" + when (plan.target) {
                    ReaderMusicianNavigationTarget.START ->
                        "window.scrollTo({ top: 0, behavior: 'auto' });"
                    ReaderMusicianNavigationTarget.END ->
                        "window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'auto' });"
                    ReaderMusicianNavigationTarget.RELATIVE ->
                        "window.scrollBy({ top: window.innerHeight * ${plan.relativeViewportDelta}, behavior: '${motionPolicy.webViewScrollBehavior()}' });"
                }
            )
        }
    }

    fun scrollWebViewToTop() {
        temporarilyPauseAutoScroll(1_000L)
        requestDirectNavigation(sharedMobileEpubScrollToTopScript())
    }

    fun navigate(
        locator: ReaderLocator,
        fragment: String? = null,
        detachFromTts: Boolean = true,
    ) {
        autoScrollStoppedAtChapterEnd = false
        clearRestoreAnchor("explicit_navigate")
        if (detachFromTts) detachVerticalReaderFromTts()
        val epub = loadedBook
        locator.chapterIndex?.let { chapterIndex ->
            epub?.chapters?.lastIndex?.let { lastIndex ->
                currentChapterIndex = chapterIndex.coerceIn(0, lastIndex.coerceAtLeast(0))
            }
        }
        val targetChapterIndex = locator.chapterIndex?.coerceIn(0, epub?.chapters?.lastIndex ?: 0)
        val targetChunks = if (epub != null && targetChapterIndex != null) {
            ReaderHtmlDocumentBuilder.verticalChapterChunks(epub, targetChapterIndex)
        } else {
            emptyList()
        }
        val targetChunkIndex = when {
            fragment != null -> targetChunks.indexOfFirst { it.containsReaderFragment(fragment) }.takeIf { it >= 0 }
            locator.startOffset != null && epub != null && targetChapterIndex != null && targetChunks.isNotEmpty() -> {
                val textLength = epub.chapters[targetChapterIndex].plainText.length.coerceAtLeast(1)
                ((locator.startOffset.toDouble() / textLength.toDouble()) * targetChunks.size)
                    .toInt()
                    .coerceIn(0, targetChunks.lastIndex)
            }
            else -> null
        }
        explicitNavigationLocator = locator
        explicitNavigationFragment = fragment
        explicitNavigationChunkIndex = targetChunkIndex
        explicitNavigationChunkHtml = targetChunkIndex?.let(targetChunks::getOrNull)
        commandScript = null
        directNavigationCommandScript = null
        navigationRequestId++
        currentLocator = locator
        locator.pageIndex?.let { currentPageIndex = it.coerceIn(0, pageCount - 1) }
        refreshSelectedTocIndex(locator, activeFragmentId = fragment)
    }

    fun publishCapturedEpubLocator(locator: ReaderLocator?) {
        if (locator == null) return
        currentLocator = locator
        locator.chapterIndex?.let { chapterIndex ->
            currentChapterIndex = chapterIndex.coerceIn(0, loadedBook?.chapters?.lastIndex ?: 0)
        }
        locator.pageIndex?.let { pageIndex ->
            currentPageIndex = pageIndex.coerceIn(0, pageCount - 1)
        }
        refreshSelectedTocIndex(locator)
    }

    /**
     * Captures the rendered origin before any explicit jump is recorded.
     * Native vertical rendering reads LazyListState.layoutInfo directly;
     * WebView rendering asks the DOM for its current visible locator and falls
     * back to the latest bridge observation while the page is unavailable.
     */
    /**
     * Android parity (EpubReaderScreen TTS follow, `keepVisible = true`): speech
     * follows the reader only when the spoken chunk has actually drifted off
     * the page being shown.
     *
     * Paginated mode turned a page on *every* chunk change, so a chunk boundary
     * every few seconds yanked the reader forward mid-paragraph — the jarring
     * auto-scroll around read-aloud. The chunk's own page is usually already the
     * visible one (chunks are far smaller than pages), so those turns were
     * almost all no-ops in intent and pure churn in practice. Vertical mode
     * keeps following: its keep-visible/animated path lives in the document
     * script (`ttsLocatorNeedsFollowScroll`).
     */
    fun followTtsChunkNavigation(chunk: ReaderTtsChunk) {
        if (settings.readingMode != ReaderReadingMode.PAGINATED) {
            navigate(chunk.toLocator(), detachFromTts = false)
            return
        }
        val chunkPage = chunk.pageIndex
        if (chunkPage >= 0 && chunkPage == currentPageIndex) {
            // Already showing the spoken chunk's page: keep the highlight and
            // the locator, skip the turn. Mirrors Android's keep-visible follow.
            publishCapturedEpubLocator(chunk.toLocator())
            return
        }
        navigate(chunk.toLocator(), detachFromTts = false)
    }

    fun captureCurrentEpubLocator(onCaptured: (ReaderLocator?) -> Unit) {
        val chapterCount = loadedBook?.chapters?.size ?: 0
        val nativeLocator = if (
            settings.readingMode == ReaderReadingMode.VERTICAL && useNativeVerticalRenderer
        ) {
            nativeVerticalScrollController.currentLocator()
        } else if (settings.readingMode == ReaderReadingMode.PAGINATED) {
            nativePaginatedPositionController.currentLocator()
        } else {
            null
        }
        if (nativeLocator != null) {
            val captured = captureReaderJumpHistoryOrigin(
                renderedCurrentLocator = nativeLocator,
                fallbackCurrentLocator = currentLocator,
                chapterCount = chapterCount,
            )
            publishCapturedEpubLocator(captured)
            onCaptured(captured)
            return
        }
        webViewPositionController.captureCurrentLocator { locator ->
            val captured = captureReaderJumpHistoryOrigin(
                renderedCurrentLocator = locator,
                fallbackCurrentLocator = currentLocator,
                chapterCount = chapterCount,
            )
            publishCapturedEpubLocator(captured)
            onCaptured(captured)
        }
    }

    fun recordJumpAndNavigate(locator: ReaderLocator, fragment: String? = null) {
        val chapterCount = loadedBook?.chapters?.size ?: return
        captureCurrentEpubLocator { current ->
            jumpHistory = jumpHistory.record(
                currentLocator = current,
                targetLocator = locator,
                chapterCount = chapterCount,
            )
            navigate(locator, fragment)
        }
    }

    fun showFootnoteIfAvailable(
        href: String,
        ownerHref: String?,
        sourceChapterIndex: Int? = null,
    ): Boolean {
        val note = loadedBook?.resolveMobileEpubFootnote(
            rawHref = href,
            ownerHref = ownerHref,
            sourceChapterIndex = sourceChapterIndex,
        ) ?: return false
        activeFootnote = note
        return true
    }

    fun navigateChapter(direction: Int) {
        val epub = loadedBook ?: return
        autoScrollStoppedAtChapterEnd = false
        clearRestoreAnchor("chapter_turn")
        val targetChapterIndex = (currentChapterIndex + direction).coerceIn(0, epub.chapters.lastIndex)
        if (targetChapterIndex == currentChapterIndex) return
        // The JS pull gesture posts its progress:0 reset just before the
        // boundary message, but the chapter reload can win the race and drop
        // it (stuck indicator). Clearing here is the single source of truth.
        pullDirection = null
        pullProgress = 0f
        val chapterPages = pages.filter { it.chapterIndex == targetChapterIndex }
        val targetPage = if (direction < 0) chapterPages.lastOrNull() else chapterPages.firstOrNull()
        val locator = targetPage?.toMobileEpubLocator(epub) ?: ReaderLocator(
            chapterIndex = targetChapterIndex,
            chapterId = epub.chapters[targetChapterIndex].id,
            href = epub.chapters[targetChapterIndex].baseHref,
            pageIndex = targetPage?.pageIndex,
            startOffset = targetPage?.startOffset ?: 0,
            endOffset = targetPage?.startOffset ?: 0,
            textQuote = targetPage?.text?.take(120)
        )
        currentChapterIndex = targetChapterIndex
        currentLocator = locator
        currentPageIndex = (targetPage?.pageIndex ?: currentPageIndex).coerceIn(0, pageCount - 1)
        explicitNavigationLocator = if (useNativeVerticalRenderer || direction >= 0) locator else null
        explicitNavigationFragment = null
        explicitNavigationChunkIndex = null
        explicitNavigationChunkHtml = null
        directNavigationCommandScript = null
        commandScript = if (useNativeVerticalRenderer) {
            null
        } else {
            when {
                direction < 0 -> {
                    val chunks = ReaderHtmlDocumentBuilder.verticalChapterChunks(epub, targetChapterIndex)
                    sharedMobileEpubScrollToEndScript(chunks.lastIndex, chunks.lastOrNull())
                }
                autoScroll -> sharedMobileEpubAutoScrollStartScript(autoScrollProfile.speed)
                else -> null
            }
        }
        navigationRequestId++
        refreshSelectedTocIndex(locator)
    }

    fun navigatePage(direction: Int) {
        val epub = loadedBook ?: return
        if (pages.isEmpty()) return
        val targetPageIndex = when {
            direction < 0 && ReaderSpreadLayout.normalizePageIndex(currentPageIndex, pageCount, settings) > 0 -> ReaderSpreadLayout.previousPageIndex(
                currentPageIndex,
                pageCount,
                settings
            )
            direction > 0 && ReaderSpreadLayout.canGoNext(currentPageIndex, pageCount, settings) ->
                ReaderSpreadLayout.nextPageIndex(currentPageIndex, pageCount, settings)
            else -> return
        }
        pages.getOrNull(targetPageIndex)?.let { page ->
            navigate(page.toMobileEpubLocator(epub))
        }
    }

    LaunchedEffect(appLifecycleEventId, appIsActive) {
        when (
            readerLifecycleAction(
                isActive = appIsActive,
                isTtsActive = localTts.isSessionActive,
                detachedChunkIndex = detachedTtsChunkIndex,
                currentChunkIndex = activeTtsChunk?.index,
            )
        ) {
                ReaderLifecycleAction.SAVE_POSITION -> {
                    // Android requests a final CFI on pause. Persist the latest
                    // portable locator immediately instead of awaiting the debounce.
                    val snapshot = currentReaderSnapshot()
                    logEpubPositionSave(
                        "event=lifecycle_save bookId=${book.id} " +
                            (snapshot?.let { "page=${it.pageIndex}/${it.pageCount} progress=${it.progressPercent} locator=${it.locator.epubPositionSummary()}" }
                                ?: "snapshot=null")
                    )
                    snapshot?.let(onReaderStateChange)
                }
            ReaderLifecycleAction.LOCATE_TTS -> {
                // Speech may advance while backgrounded. Restore the active
                // chunk unless the user intentionally detached from it.
                val chunk = activeTtsChunk ?: return@LaunchedEffect
                detachedTtsChunkIndex = null
                navigate(chunk.toLocator(), detachFromTts = false)
            }
            ReaderLifecycleAction.NONE -> Unit
        }
    }

    LaunchedEffect(activeTtsChunk?.index, activeTtsChunk?.chapterIndex, activeTtsChunk?.pageIndex) {
        val chunk = activeTtsChunk
        if (chunk == null || loadedBook == null) return@LaunchedEffect
        if (!shouldFollowReaderTtsChunk(detachedTtsChunkIndex, chunk.index)) {
            return@LaunchedEffect
        }
        detachedTtsChunkIndex = null
        // Speech chunks have source offsets and page indices from the same shared planner used
        // by Android. Let them own navigation while reading, so a spoken sentence is always
        // visible in either reader mode.
        followTtsChunkNavigation(chunk)
    }

    LaunchedEffect(activeCloudTtsChunk?.index, activeCloudTtsChunk?.chapterIndex, activeCloudTtsChunk?.pageIndex) {
        val chunk = activeCloudTtsChunk
        if (chunk == null || loadedBook == null) return@LaunchedEffect
        if (!shouldFollowReaderTtsChunk(detachedTtsChunkIndex, chunk.index)) return@LaunchedEffect
        detachedTtsChunkIndex = null
        followTtsChunkNavigation(chunk)
    }

    // --- EPUB media overlays: the publisher's own narration ---------------------------------------
    //
    // One session, one projector, one follow rule, mirroring the read-aloud wiring above. The two
    // never run at once (starting narration stops read-aloud and vice versa), so the single playback
    // highlight each surface paints always holds the live engine's position.

    val mediaOverlayEngineScope = rememberCoroutineScope()
    // The engine is app-level, so it outlives this composition; the archive is not, and detaching on
    // dispose is what stops a resource loader answering for a book this reader no longer shows.
    DisposableEffect(mediaOverlayEngine, book.id) {
        mediaOverlayEngine?.attachArchive(book)
        onDispose { mediaOverlayEngine?.attachArchive(null) }
    }
    // Empty rather than null: the archive reader's contract is that a blank path means "no archive",
// and the hook order here is deliberately unconditional so a screen that recomposes around a book
    // that cannot narrate does not change how many composables it calls.
    val mediaOverlaySmilReader = rememberSharedMediaOverlaySmilReader(book.path.orEmpty())
    val mediaOverlayCache = remember(loadedBook?.mediaOverlays, mediaOverlaySmilReader, book.id) {
        val index = loadedBook?.mediaOverlays ?: SharedMediaOverlayIndex.EMPTY
        mediaOverlaySmilReader?.takeIf { index.hasOverlays }
            ?.let { readSmil -> SharedMediaOverlayDocumentCache(index, readSmil) }
    }
    val mediaOverlayChapters = remember(loadedBook?.chapters) { loadedBook?.chapters.orEmpty() }
    val mediaOverlaySpineItemsByChapter = remember(mediaOverlayChapters, loadedBook?.mediaOverlays) {
        val index = loadedBook?.mediaOverlays ?: SharedMediaOverlayIndex.EMPTY
        sharedMediaOverlaySpineItemIndexByChapter(
            chapterContentPaths = mediaOverlayChapters.map { it.baseHref.orEmpty() },
            overlayIndex = index
        )
    }
    val mediaOverlaySession = remember(mediaOverlayCache, mediaOverlayEngine, mediaOverlayChapters, book.id) {
        val engine = mediaOverlayEngine
        val cache = mediaOverlayCache
        val index = loadedBook?.mediaOverlays ?: SharedMediaOverlayIndex.EMPTY
        if (engine == null || cache == null) {
            null
        } else {
            SharedMediaOverlaySession(
                engine = engine,
                projector = SharedMediaOverlayProjector(
                    cache = cache,
                    chapters = mediaOverlayChapters,
                    spineItemIndexToChapterIndex = mediaOverlaySpineItemsByChapter
                ),
                bookId = book.id,
                bookTitle = loadedBook?.title ?: book.displayName.orEmpty(),
                narrator = index.narrator,
                totalDurationMs = index.totalDurationMs,
                overlayIndex = index,
                spineItemIndexByChapter = mediaOverlaySpineItemsByChapter,
                spineItemsInReadingOrder = sharedMediaOverlaySpineItemsInReadingOrder(
                    mediaOverlayChapters.size,
                    mediaOverlaySpineItemsByChapter
                ),
                narrationProgressStore = mediaOverlayNarrationProgressStore
            )
        }
    }
    val mediaOverlayPlaybackState by remember(mediaOverlaySession) {
        mediaOverlaySession?.engine?.state ?: EmptySharedMediaOverlayPlaybackState
    }.collectAsState()
    var mediaOverlayProjection by remember(book.id) { mutableStateOf<SharedMediaOverlayProjection?>(null) }
    /**
     * The chapter narration asked the reader to show, so the rule below can tell "the reader
     * navigated" apart from "narration moved and we followed it". Without it, carrying narration into
     * the next chapter would look like a manual navigation — and the answer to that would be to
     * restart the chapter narration just began, so following forward would rewind to the top of every
     * chapter. Consumed on first use: a change that is *not* the follow is the reader's, by
     * definition.
     */
    var mediaOverlayFollowedChapter by remember(book.id) { mutableStateOf<Int?>(null) }

    // Playback position -> reader coordinates. Keyed on the clip, so a chapter's anchors resolve once
    // and a clip advance within the chapter is a map lookup.
    LaunchedEffect(mediaOverlaySession, mediaOverlayPlaybackState.spineItemIndex, mediaOverlayPlaybackState.clipIndex) {
        val session = mediaOverlaySession ?: return@LaunchedEffect
        val spineItemIndex = mediaOverlayPlaybackState.spineItemIndex ?: return@LaunchedEffect
        mediaOverlayProjection = session.project(spineItemIndex, mediaOverlayPlaybackState.clipIndex)
    }

    /**
     * The page the narrated fragment sits on, or null while the chapter has no pages yet.
     *
     * Resolved from the reader's own pages rather than carried on the band, because a band does not
     * care which page it is on — only the follow does, and it asks the same question one step later.
     */
    val mediaOverlayPageIndex: Int? = remember(mediaOverlayProjection, pages) {
        sharedMediaOverlayPageForFragment(
            pages = pages,
            chapterIndex = mediaOverlayProjection?.chapterIndex,
            fragment = mediaOverlayProjection?.fragment
        )
    }

    /**
     * The narration band: the paintable highlight plus the locator a follow would navigate to.
     *
     * A [UserHighlight] rather than a fragment parameter because that is how this screen already
     * paints a spoken chunk, and because `isTransientPlaybackBand` makes the existing hit-testing
     * refuse to select it — so a narrated line can never be mistaken for a highlight the reader made,
     * and no new paint path or hit-test rule is needed.
     *
     * The quote is read from the block the fragment lands in rather than from the chapter's
     * `plainText`, because `plainText` has book replacements applied to it: a reader who replaced a
     * word would otherwise get a quote that no longer matches the rendered text.
     *
     * The session's id and clip count are in the key rather than a value of this screen's own: a
     * continuation rewrites the count without changing the projection — a bar reading "1 / 3" over a
     * chapter with two clips — and a fresh run changes the id, which is what retires the last run's
     * band instead of leaving it painted.
     */
    val mediaOverlayBand: SharedMediaOverlayPlaybackBand? = remember(
        mediaOverlayProjection,
        mediaOverlayPageIndex,
        mediaOverlaySession?.clipCount,
        mediaOverlaySession?.bandSessionId,
    ) {
        sharedMediaOverlayPlaybackBand(
            projection = mediaOverlayProjection,
            pageIndex = mediaOverlayPageIndex,
            textQuote = sharedMediaOverlayTextQuote(
                chapters = mediaOverlayChapters,
                chapterIndex = mediaOverlayProjection?.chapterIndex,
                fragment = mediaOverlayProjection?.fragment
            ),
            sessionId = mediaOverlaySession?.bandSessionId ?: 0L
        )
    }

    // Narration drives the reader, and only ever towards the narrated line.
    //
    // Android benchmark (`EpubReaderScreen.kt` media overlay follow, `keepVisible = true`): a chapter
    // change navigates, and within a chapter the paginated reader turns only when the narrated page
    // is not the one showing. Turning on every clip is the jarring auto-scroll that read-aloud used
    // to have — a clip boundary every couple of seconds, and the page is usually already right — so
    // the within-chapter case turns only when it would otherwise narrate off-screen. Vertical mode
    // needs no rule here: its document script keeps the line on screen itself.
    LaunchedEffect(
        mediaOverlayPlaybackState.spineItemIndex,
        mediaOverlayPlaybackState.clipIndex,
        mediaOverlayProjection?.fragment,
        currentChapterIndex,
        currentPageIndex
    ) {
        val session = mediaOverlaySession ?: return@LaunchedEffect
        val target = session.chapterIndex ?: return@LaunchedEffect
        if (!mediaOverlayPlaybackState.hasBook) return@LaunchedEffect

        if (target != currentChapterIndex) {
            mediaOverlayFollowedChapter = target
            navigate(
                ReaderLocator(
                    chapterIndex = target,
                    pageIndex = null,
                    startOffset = 0,
                    endOffset = 0,
                    textQuote = null,
                    cfi = null
                ),
                detachFromTts = false
            )
            return@LaunchedEffect
        }

        if (settings.readingMode != ReaderReadingMode.PAGINATED) return@LaunchedEffect
        val bandPage = mediaOverlayBand?.locator?.pageIndex ?: return@LaunchedEffect
        if (bandPage < 0 || bandPage == currentPageIndex) return@LaunchedEffect
        navigate(mediaOverlayBand.locator, detachFromTts = false)
    }

    // The reader drives the narration: navigating away while narration plays resumes it there.
    // `RS §9.3.1` requires this — a reader who jumps to another chapter must hear that chapter, not
    // the one they left.
    LaunchedEffect(currentChapterIndex) {
        val session = mediaOverlaySession ?: return@LaunchedEffect
        if (mediaOverlayFollowedChapter == currentChapterIndex) {
            mediaOverlayFollowedChapter = null
            return@LaunchedEffect
        }
        mediaOverlayFollowedChapter = null
        if (!mediaOverlayPlaybackState.hasBook) return@LaunchedEffect
        if (session.chapterIndex == currentChapterIndex) return@LaunchedEffect
        val readerOffset = currentLocator
            ?.takeIf { it.chapterIndex == currentChapterIndex }
            ?.startOffset
            ?.takeIf { it >= 0 }
        // The reader moved deliberately, so the visible position is the intent — never the narration
        // position this chapter was left at.
        session.start(currentChapterIndex, readerOffset, resumeSavedNarration = false)
    }

    /**
     * Starts or stops narration from the toolbar.
     *
     * Arbitration happens *before* anything is loaded, and through the host rather than by reaching
     * for another engine: read-aloud and the audiobook own real audio on their own engines, and a
     * narration started over either would be two voices at once. The host knows what else can make
     * noise; this screen only states the intent.
     */
    // Resolved during composition rather than inside `toggleMediaOverlay`, because
        // `readerString` is a composable and the toggle runs on a click.
        val mediaOverlayUnavailableMessage = readerString(
            "media_overlay_chapter_unavailable",
            "This chapter has no narration"
        )
        fun toggleMediaOverlay() {
            val session = mediaOverlaySession
            if (session == null) return
            if (mediaOverlayPlaybackState.hasBook) {
                session.stop()
                onMediaOverlayStopped()
                return
            }
            onMediaOverlayStarting()
            val chapterIndex = currentChapterIndex
            val readerOffset = currentLocator
                ?.takeIf { it.chapterIndex == chapterIndex }
                ?.startOffset
                ?.takeIf { it >= 0 }
            mediaOverlayEngineScope.launch {
                // A narration that cannot start is a banner, not a dead reader. Starting resolves the
                // chapter's blocks and asks the host's store for a saved position, and this coroutine
                // belongs to the screen: an exception escaping it is a crash on a play press.
                // Cancellation is the composition saying it is done, so it is passed on unreported.
                val started = try {
                    session.start(chapterIndex, readerOffset)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                if (!started) {
                    onShowBanner(mediaOverlayUnavailableMessage)
                }
            }
        }

    /**
     * The reader's highlights plus whichever playback band is live, for the native surfaces.
     *
     * One list rather than three, and the precedence is the whole point: narration and read-aloud
     * never run at once — starting either stops the other through the arbiter — so exactly one band
     * exists at a time and a surface's single playback parameter always holds the live engine's
     * position. Without arbitration this ordering would be a guess, and a reader would see the
     * highlight jump between engines mid-paragraph.
     */
    val playbackHighlights: List<UserHighlight> = mediaOverlayBand?.highlight
        ?.let { highlights + it }
        ?: activeTtsChunk?.let { chunk -> highlights + chunk.toHighlight(localTts.progress.sessionId) }
        // Cloud read-aloud paints the same yellow chunk highlight as the local engine (Android parity).
        ?: activeCloudTtsChunk?.let { chunk -> highlights + chunk.toHighlight(cloudTtsState.progress.sessionId) }
        ?: highlights


    // Stuck-highlight clear (vertical WebView) for the cloud engine too:
    // ending a cloud session must push readerSetTtsLocator(null) to the page,
    // otherwise the last spoken chunk stays painted (local-TTS parity).
    var wasCloudTtsSessionActive by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(cloudTtsState.isLoading || cloudTtsState.isPlaying || cloudTtsState.isPaused) {
        val cloudSessionActive = cloudTtsState.isLoading || cloudTtsState.isPlaying || cloudTtsState.isPaused
        val refreshNavigation = shouldRefreshReaderNavigationOnTtsSessionEnd(
            sessionWasActive = wasCloudTtsSessionActive,
            sessionIsActive = cloudSessionActive,
            readingMode = settings.readingMode,
            useNativeVerticalRenderer = useNativeVerticalRenderer,
        )
        wasCloudTtsSessionActive = cloudSessionActive
        if (refreshNavigation) navigationRequestId++
    }

    // Stuck-highlight clear (vertical WebView): ending the session must push
    // the composed readerSetTtsLocator(null) to the page, otherwise the last
    // chunk's highlight stays painted. Native renderers clear via
    // recomposition, so only the WebView branch issues this final request.
    var wasLocalTtsSessionActive by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(localTts.isSessionActive) {
        val refreshNavigation = shouldRefreshReaderNavigationOnTtsSessionEnd(
            sessionWasActive = wasLocalTtsSessionActive,
            sessionIsActive = localTts.isSessionActive,
            readingMode = settings.readingMode,
            useNativeVerticalRenderer = useNativeVerticalRenderer,
        )
        wasLocalTtsSessionActive = localTts.isSessionActive
        if (refreshNavigation) navigationRequestId++
    }

    fun navigateSearchResult(result: SharedMobileEpubSearchResult, recordHistory: Boolean = true) {
        val epub = loadedBook ?: return
        val chapter = epub.chapters.getOrNull(result.chapterIndex) ?: return
        clearRestoreAnchor("search")
        detachVerticalReaderFromTts()
        // Library deep-links seed origin -> landing themselves, so the
        // auto-step must not record a second entry (Back goes straight to
        // the origin). Manual taps keep recording.
        if (!recordHistory) {
            val chunks = ReaderHtmlDocumentBuilder.verticalChapterChunks(epub, result.chapterIndex)
            currentChapterIndex = result.chapterIndex
            currentLocator = result.locator
            result.locator.pageIndex?.let { currentPageIndex = it.coerceIn(0, pageCount - 1) }
            explicitNavigationLocator = result.locator.takeIf {
                settings.readingMode == ReaderReadingMode.PAGINATED || useNativeVerticalRenderer
            }
            explicitNavigationChunkIndex = result.chunkIndex
            explicitNavigationChunkHtml = chunks.getOrNull(result.chunkIndex)
            commandScript = if (settings.readingMode == ReaderReadingMode.VERTICAL && !useNativeVerticalRenderer) {
                sharedMobileEpubSearchNavigationScript(result, searchQuery, chunks.getOrNull(result.chunkIndex))
            } else {
                null
            }
            navigationRequestId++
            showSearchResultsPanel = false
            return
        }
        captureCurrentEpubLocator { current ->
            jumpHistory = jumpHistory.record(
                currentLocator = current,
                targetLocator = result.locator,
                chapterCount = epub.chapters.size,
            )
            val chunks = ReaderHtmlDocumentBuilder.verticalChapterChunks(epub, result.chapterIndex)
            currentChapterIndex = result.chapterIndex
            currentLocator = result.locator
            result.locator.pageIndex?.let { currentPageIndex = it.coerceIn(0, pageCount - 1) }
            explicitNavigationLocator = result.locator.takeIf {
                settings.readingMode == ReaderReadingMode.PAGINATED || useNativeVerticalRenderer
            }
            explicitNavigationChunkIndex = result.chunkIndex
            explicitNavigationChunkHtml = chunks.getOrNull(result.chunkIndex)
            commandScript = if (settings.readingMode == ReaderReadingMode.VERTICAL && !useNativeVerticalRenderer) {
                sharedMobileEpubSearchNavigationScript(result, searchQuery, chunks.getOrNull(result.chunkIndex))
            } else {
                null
            }
            navigationRequestId++
            showSearchResultsPanel = false
        }
    }

    fun goBackInJumpHistory() {
        val chapterCount = loadedBook?.chapters?.size ?: return
        captureCurrentEpubLocator { current ->
            val refreshedHistory = jumpHistory.updateCurrentLocation(current, chapterCount)
            val target = refreshedHistory.backLocator ?: return@captureCurrentEpubLocator
            jumpHistory = refreshedHistory.stepBack()
            navigate(target)
        }
    }

    fun goForwardInJumpHistory() {
        val chapterCount = loadedBook?.chapters?.size ?: return
        captureCurrentEpubLocator { current ->
            val refreshedHistory = jumpHistory.updateCurrentLocation(current, chapterCount)
            val target = refreshedHistory.forwardLocator ?: return@captureCurrentEpubLocator
            jumpHistory = refreshedHistory.stepForward()
            navigate(target)
        }
    }

    // Library inside-files deep-link: mirror a manual search open (search UI
    // with the query, results panel, no field focus) so the landing uses the
    // real reader search instead of a blind jump.
    LaunchedEffect(librarySearchLink, loadedBook?.id) {
        val link = librarySearchLink ?: return@LaunchedEffect
        if (librarySearchAutoStepDone) return@LaunchedEffect
        if (searchQuery.trim() != link.query.trim()) {
            searchQuery = link.query
            immediateSearchRequestId = searchRequestId + 1L
            searchRequestId++
        }
        showSearch = true
        showSearchResultsPanel = true
    }
    // Auto-step once to the occurrence matching the library hit, seeding
    // origin -> landing in jump history with recordHistory = false so Back
    // returns straight to the origin.
    LaunchedEffect(librarySearchLink, searchResults) {
        val link = librarySearchLink ?: return@LaunchedEffect
        if (librarySearchAutoStepDone) return@LaunchedEffect
        val epub = loadedBook ?: return@LaunchedEffect
        if (searchQuery.trim() != link.query.trim()) return@LaunchedEffect
        val results = searchResults
        if (results.isEmpty()) return@LaunchedEffect
        val index = bestReaderResultForLibraryHit(
            link.hit.navigationQuote(),
            results.map { it.snippet },
        ) ?: results.indexOfFirst { it.chapterIndex == link.hit.chapterIndex }.takeIf { it >= 0 }
            ?: return@LaunchedEffect
        val result = results[index]
        link.epubOrigin?.let { origin ->
            jumpHistory = jumpHistory.record(
                currentLocator = origin,
                targetLocator = result.locator,
                chapterCount = epub.chapters.size,
            )
        }
        searchResultIndex = index
        navigateSearchResult(result, recordHistory = false)
        librarySearchAutoStepDone = true
        onLibrarySearchDeepLinkConsumed()
    }

    fun speakSelectedText(text: String, locator: ReaderLocator) {
        val epub = loadedBook ?: return
        val chapterIndex = locator.chapterIndex ?: currentChapterIndex
        val startOffset = locator.startOffset ?: 0
        localTts.start(
            chunks = listOf(
                ReaderTtsChunk(
                    index = 0,
                    pageIndex = locator.pageIndex ?: currentPageIndex,
                    chapterIndex = chapterIndex,
                    chapterTitle = epub.chapters.getOrNull(chapterIndex)?.title.orEmpty(),
                    text = text,
                    startOffset = startOffset,
                    endOffset = locator.endOffset ?: startOffset + text.length,
                    sourceCfi = locator.cfi
                )
            ).withTtsReplacements(readerTtsReplacementPreferences, book.id),
            bookTitle = epub.title,
            bookId = book.id,
        )
    }

    fun createNoteForSelection(text: String, locator: ReaderLocator) {
        val chapterIndex = locator.chapterIndex ?: currentChapterIndex
        val startOffset = locator.startOffset ?: 0
        val endOffset = locator.endOffset ?: (startOffset + text.length)
        val timestamp = currentTimestamp()
        val highlight = UserHighlight(
            id = "ios_epub_note_$timestamp",
            cfi = locator.cfi ?: "desktop:$chapterIndex:$startOffset:$endOffset",
            text = text,
            color = readerHighlightPalette.sanitized().namedColorAt(0),
            colorArgb = readerHighlightPalette.sanitized().argbAt(0),
            chapterIndex = chapterIndex,
            locator = locator.withFallbacks(
                chapterIndex = chapterIndex,
                startOffset = startOffset,
                endOffset = endOffset,
                textQuote = text
            )
        )
        highlights = highlights.filterNot { it.cfi == highlight.cfi } + highlight
        editingHighlight = highlight
    }

    fun toggleBookmark() {
        val locator = currentLocator ?: return
        val existing = bookmarks.matchingReaderBookmark(locator, currentPageIndex)
        bookmarks = if (existing != null) {
            bookmarks.withoutMatchingReaderBookmarks(locator, currentPageIndex)
        } else {
            val chapterIndex = locator.chapterIndex?.coerceIn(0, loadedBook?.chapters?.lastIndex ?: 0) ?: 0
            bookmarks + ReaderBookmark(
                id = "ios_epub_bookmark_${currentTimestamp()}",
                pageIndex = currentPageIndex,
                chapterTitle = loadedBook?.chapters?.getOrNull(chapterIndex)?.title ?: "Chapter ${chapterIndex + 1}",
                preview = locator.textQuote.orEmpty().ifBlank { "Page ${currentPageIndex + 1}" },
                locator = locator
            )
        }
    }

    val isBookmarked = bookmarks.matchingReaderBookmark(currentLocator, currentPageIndex) != null

    pendingExternalLink?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingExternalLink = null },
            title = { Text(readerString("dialog_external_link_title", "External Link")) },
            text = {
                Text(
                    readerString(
                        "dialog_external_link_message",
                        "You clicked on an external link:\n\n%1\$s\n\nWhat would you like to do?",
                        url,
                    )
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = {
                            openSharedMobileEpubExternalLink(url)
                            pendingExternalLink = null
                        }
                    ) {
                        Text(readerString("action_open", "Open"))
                    }
                    TextButton(
                        onClick = {
                            copyToClipboard(url, copiedLinkLabel)
                            pendingExternalLink = null
                        }
                    ) {
                        Text(readerString("action_copy", "Copy"))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingExternalLink = null }) {
                    Text(readerString("action_cancel", "Cancel"))
                }
            }
        )
    }

    activeFootnote?.let { footnote ->
        SharedMobileEpubFootnoteSheet(
            footnote = footnote,
            settings = settings,
            onCopyText = { copyToClipboard(it) },
            onDismiss = { activeFootnote = null },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            // SharedReaderDrawerSheet sizes the sheet from the measured window
            // (fraction of width, capped): CMP's ModalDrawerSheet caps at 360.dp
            // internally, so a fractional constraint fights the cap on wide
            // screens — landscape phones/tablets rendered a squeezed, clipped
            // sheet. Android's benchmark passes no width modifier at all.
            SharedReaderDrawerSheet {
                val drawerScope = rememberCoroutineScope()
                Text(
                    loadedBook?.title ?: book.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(20.dp)
                )
                LaunchedEffect(drawerSections.size) {
                    if (drawerPagerState.currentPage >= drawerSections.size) {
                        drawerPagerState.scrollToPage(drawerSections.lastIndex.coerceAtLeast(0))
                    }
                }
                val selectedSectionIndex = drawerPagerState.currentPage.coerceIn(0, drawerSections.lastIndex)
                ScrollableTabRow(selectedTabIndex = selectedSectionIndex, edgePadding = 0.dp, modifier = Modifier.fillMaxWidth()) {
                    drawerSections.forEachIndexed { index, section ->
                        Tab(
                            selected = selectedSectionIndex == index,
                            onClick = {
                                drawerScope.launch {
                                    if (motionPolicy.animationsEnabled) {
                                        drawerPagerState.animateScrollToPage(index)
                                    } else {
                                        drawerPagerState.scrollToPage(index)
                                    }
                                }
                            },
                            text = {
                                Text(
                                    readerString(section.stringKey, section.fallbackLabel),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        )
                    }
                }
                // Android benchmark (SharedEpubBookmarksList): the drawer bookmark list and
                // its rename/delete dialogs are one shared widget; only the strings and the
                // scrollbar slot are host-supplied.
                // pageOf is a plain (Int, Int) -> String, so capture the resolver to
                // localize inside it; readerString is @Composable.
                val bookmarkStringsResolver = LocalSharedStringResolver.current
                val bookmarkDefaultLabel = readerString("content_desc_bookmark", "Bookmark")
                val bookmarkStrings = SharedEpubBookmarkStrings(
                    empty = readerString("no_bookmarks_yet", "No bookmarks yet"),
                    defaultLabel = bookmarkDefaultLabel,
                    pageOf = { page, total ->
                        bookmarkStringsResolver.string("page_of_format", "Page %1\$d of %2\$d", page, total)
                    },
                    moreOptionsDescription = readerString("content_desc_more_options_bookmark", "Bookmark options"),
                    renameAction = readerString("action_rename", "Rename"),
                    deleteAction = readerString("action_delete", "Delete"),
                    renameDialogTitle = readerString("dialog_rename_bookmark", "Rename Bookmark"),
                    newNameLabel = readerString("label_new_name", "New name"),
                    saveAction = readerString("action_save", "Save"),
                    cancelAction = readerString("action_cancel", "Cancel"),
                    deleteDialogTitle = readerString("dialog_delete_bookmark", "Delete Bookmark?"),
                    deleteDialogDescription = readerString("dialog_delete_bookmark_desc", "This bookmark will be removed from the book."),
                )
                HorizontalPager(state = drawerPagerState, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
                    when (drawerSections[page]) {
                        EpubDrawerSection.TABS -> Column(Modifier.fillMaxSize()) {
                            SharedDrawerTabsHeader(
                                title = readerString("active_tabs", "Active Tabs"),
                                openTabCount = textTabs.size,
                                newTabContentDescription = readerString("content_desc_new_tab", "New tab"),
                                onNewTab = { showNewTabSheet = true },
                            )
                            HorizontalDivider()
                            LazyColumn(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
                                items(textTabs, key = { "epub_drawer_tab_${it.id}" }) { tab ->
                                    SharedDrawerTabRow(
                                        title = tab.cardTitle(LocalUsePdfFileNameAsDisplayName.current),
                                        supportingText = tab.author,
                                        isSelected = tab.id == activeTextTabBookId,
                                        progress = tab.progressPercentage?.let { (it / 100f).coerceIn(0f, 1f) },
                                        onSelect = {
                                            openTextTabNow(tab)
                                            drawerScope.launch { drawerState.close() }
                                        },
                                        onClose = { onCloseTextTab(tab) },
                                        closeContentDescription = readerString("close_tab", "Close tab"),
                                        testTag = "EpubDrawerTab_${tab.id}",
                                        closeTestTag = "EpubDrawerTabClose_${tab.id}",
                                    )
                                }
                            }
                        }
                        EpubDrawerSection.CHAPTERS -> {
                            val drawerTocEntries = loadedBook?.effectiveReaderTocEntries().orEmpty()
                            SharedMobileEpubToc(
                                entries = drawerTocEntries,
                                activeIndex = selectedTocIndex,
                                onEntryClick = { index, _ ->
                                    loadedBook?.resolveTocJump(drawerTocEntries, index, pages)?.let { jump ->
                                        selectedTocIndex = jump.rowIndex
                                        recordJumpAndNavigate(jump.locator, jump.fragmentId)
                                    }
                                    // Android closes the drawer on every TOC tap; leaving it open
                                    // after a tap that could not move the reader looks like a
                                    // missed gesture.
                                    scope.launch { drawerState.close() }
                                },
                                labelOf = { it.label },
                                depthOf = { it.depth },
                                keyOf = { index, entry -> "${entry.href}_${entry.fragmentId}_$index" },
                                collapseDescription = readerString("content_desc_collapse", "Collapse"),
                                expandDescription = readerString("content_desc_expand", "Expand"),
                                scrollbar = { listState ->
                                    SharedDrawerScrollbar(
                                        listState = listState,
                                        modifier = Modifier.align(Alignment.CenterEnd),
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        EpubDrawerSection.BOOKMARKS -> SharedEpubBookmarksList(
                            bookmarks = bookmarks.deduplicatedReaderBookmarks(),
                            rowOf = { bookmark ->
                                SharedEpubBookmarkRow(
                                    key = bookmark.id,
                                    title = bookmark.label?.takeIf { it.isNotBlank() }
                                        ?: bookmark.preview.ifBlank { bookmarkDefaultLabel },
                                    chapterTitle = bookmark.chapterTitle
                                )
                            },
                            strings = bookmarkStrings,
                            onNavigateToBookmark = { bookmark ->
                                recordJumpAndNavigate(bookmark.locator)
                                scope.launch { drawerState.close() }
                            },
                            onRenameBookmark = { bookmark, label ->
                                bookmarks = bookmarks.map { existing ->
                                    if (existing.id == bookmark.id) existing.copy(label = label.trim().ifBlank { null }) else existing
                                }
                            },
                            onDeleteBookmark = { bookmark -> bookmarks = bookmarks.filterNot { it.id == bookmark.id } }
                        )
                        EpubDrawerSection.ANNOTATIONS -> SharedMobileEpubHighlights(
                            highlights = highlights,
                            chapterTitleOf = { chapterIndex ->
                                loadedBook?.chapters?.getOrNull(chapterIndex)?.title
                                    ?.takeIf(String::isNotBlank)
                                    ?: "Chapter ${chapterIndex + 1}"
                            },
                            palette = readerHighlightPalette,
                            onHighlightClick = { highlight ->
                                recordJumpAndNavigate(highlight.locator)
                                scope.launch { drawerState.close() }
                            },
                            onHighlightEdit = { editingHighlight = it },
                            onHighlightColorChange = { highlight, colorArgb ->
                                // recoloredTo, not a bare copy: the WebView reconciles by the named
                                // colour, so writing only the ARGB left it skipping the repaint.
                                highlights = highlights.map { current ->
                                    if (current.id == highlight.id) current.recoloredTo(colorArgb) else current
                                }
                            },
                            onDeleteHighlight = { highlight ->
                                highlights = highlights.filterNot { it.id == highlight.id }
                                if (editingHighlight?.id == highlight.id) editingHighlight = null
                            },
                            onOpenPaletteManager = { showHighlightPaletteManager = true },
                            onExportAnnotations = onExportAnnotations?.let { export ->
                                { export(book.copy(readerHighlights = highlights)) }
                            },
                            scrollbar = { listState ->
                                    SharedDrawerScrollbar(
                                        listState = listState,
                                        modifier = Modifier.align(Alignment.CenterEnd),
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                        )
                        EpubDrawerSection.IMAGES -> {
                            val imageRefs = if (settings.hideImages) {
                                emptyList()
                            } else {
                                loadedBook?.readerImageReferences(pages).orEmpty()
                            }
                            SharedMobileEpubImages(
                                images = imageRefs,
                                rowOf = { it.toDrawerImage() },
                                onImageClick = { image ->
                                    loadedBook?.chapters?.getOrNull(image.chapterIndex)?.let {
                                        recordJumpAndNavigate(image.locator)
                                        scope.launch { drawerState.close() }
                                    }
                                },
                                onDownloadImage = { image ->
                                    scope.launch {
                                        image.downloadBytes()?.let { bytes ->
                                            shareSharedMobileEpubImage(
                                                bytes,
                                                image.suggestedDownloadFileName()
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) {
        Box(Modifier.fillMaxSize().background(settings.readerBackgroundColor())) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        readerViewport = ReaderViewportSpec(size.width, size.height)
                    }
                    // Top follows chrome visibility; horizontal notch/cutout is
                    // physical and always inset so landscape pages never hide
                    // behind it. Pagination width above subtracts the same
                    // horizontal insets, keeping measure and render aligned.
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .then(
                        if (settings.systemUiMode != SystemUiMode.HIDDEN) {
                            // Hold the status-bar inset even while chrome (and the
                            // bar) is hidden, so pagination and rendering keep the
                            // same top edge across chrome toggles.
                            Modifier.padding(top = paginatedViewportTopInset)
                        } else {
                            Modifier
                        }
                    )
            ) {
                when {
                    loadState.isLoading -> SharedMobileEpubLoading("Opening EPUB…")
                    loadState.errorMessage != null -> SharedMobileEpubError(loadState.errorMessage, onBack = ::closeReader)
                    loadedBook != null && pages.isEmpty() -> SharedMobileEpubLoading("Preparing book layout…")
                    loadedBook != null -> {
                        if (paginatedSettings.readingMode == ReaderReadingMode.PAGINATED) {
                            val visiblePages = ReaderSpreadLayout.visiblePageIndicesForDisplay(
                                currentPageIndex,
                                pages.size,
                                paginatedSettings
                            ).mapNotNull(pages::getOrNull)
                            val paginatedRenderPlan = ReaderContentRenderPlan.NativePaginatedPages(
                                visiblePages = visiblePages,
                                settings = paginatedSettings.forEInk(eInkProfile),
                                searchQuery = searchQuery,
                                searchOptions = ReaderSearchOptions(),
                                highlightPalette = readerHighlightPalette,
                                background = settings.readerBackgroundColor(),
                                foreground = settings.readerTextColor(),
                                navigationTarget = ReaderContentNavigationTarget(
                                    locator = explicitNavigationLocator ?: currentLocator,
                                    requestId = navigationRequestId,
                                    readingMode = settings.readingMode
                                ),
                                highlights = playbackHighlights,
                                // Highlight placement uses the same chapter layout Android does, so a
                                // repeated sentence resolves to one block on both platforms.
                                chapterTextIndexes = chapterTextIndexes.value
                            )
                            // Android-benchmark page turn: single visible-step turns play the realistic
                            // page curl with the same tween(700) the Android pager snap uses; multi-page
                            // jumps (slider, TOC, links, TTS) settle instantly like Android's scrollToPage.
                            var lastTurnedPages by remember(book.id) { mutableStateOf(visiblePages) }
                            var activePageTurn by remember(book.id) { mutableStateOf<SharedMobileEpubActivePageTurn?>(null) }
                            var pageTurnTouchY by remember(book.id) { mutableStateOf<Float?>(null) }
                            val pageTurnFraction = remember(book.id) { Animatable(1f) }

                            LaunchedEffect(visiblePages) {
                                val outgoingPages = lastTurnedPages
                                if (outgoingPages == visiblePages || outgoingPages.isEmpty() || visiblePages.isEmpty()) {
                                    lastTurnedPages = visiblePages
                                    activePageTurn = null
                                    return@LaunchedEffect
                                }
                                val animateTurn = sharedPaginatedTurnShouldAnimate(
                                    animationEnabled = motionPolicy.shouldAnimate(settings.pageTurnAnimationEnabled),
                                    outgoingFirstPageIndex = outgoingPages.minOf { it.pageIndex },
                                    incomingFirstPageIndex = visiblePages.minOf { it.pageIndex },
                                    visiblePageCount = visiblePages.size
                                )
                                if (!animateTurn) {
                                    lastTurnedPages = visiblePages
                                    activePageTurn = null
                                    return@LaunchedEffect
                                }
                                // Curled turns stay in pager-index space: the outgoing sheet
                                // always peels away and the fold mirrors for RTL (see
                                // sharedPaginatedCurlTurnDirection). Only the flat slide
                                // follows the physical pager direction.
                                val direction = sharedPaginatedCurlTurnDirection(
                                    outgoingPages.minOf { it.pageIndex },
                                    visiblePages.minOf { it.pageIndex }
                                )
                                lastTurnedPages = visiblePages
                                activePageTurn = SharedMobileEpubActivePageTurn(
                                    outgoingPages = outgoingPages,
                                    direction = direction,
                                    touchY = pageTurnTouchY
                                )
                                pageTurnFraction.snapTo(0f)
                                try {
                                    pageTurnFraction.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                                } finally {
                                    activePageTurn = null
                                }
                            }

                            // Android-benchmark drag-to-page: the position follows the finger 1:1
                            // with the curl rendering live, then settles with the pager snap spring.
                            var pageDragActive by remember(book.id) { mutableStateOf(false) }
                            var pageDragDirection by remember(book.id) { mutableIntStateOf(0) }
                            val pageDragPosition = remember(book.id) { mutableFloatStateOf(0f) }
                            var pageDragSettleJob by remember(book.id) { mutableStateOf<Job?>(null) }

                            val canDragForward = ReaderSpreadLayout.canGoNext(currentPageIndex, pageCount, settings)
                            val canDragBackward = ReaderSpreadLayout.normalizePageIndex(currentPageIndex, pageCount, settings) > 0
                            val forwardDragPages = if (canDragForward) {
                                ReaderSpreadLayout.visiblePageIndicesForDisplay(
                                    ReaderSpreadLayout.nextPageIndex(currentPageIndex, pageCount, settings),
                                    pages.size,
                                    settings
                                ).mapNotNull(pages::getOrNull)
                            } else {
                                emptyList()
                            }
                            val backwardDragPages = if (canDragBackward) {
                                ReaderSpreadLayout.visiblePageIndicesForDisplay(
                                    ReaderSpreadLayout.previousPageIndex(currentPageIndex, pageCount, settings),
                                    pages.size,
                                    settings
                                ).mapNotNull(pages::getOrNull)
                            } else {
                                emptyList()
                            }

                            fun settlePageDrag(targetPositionPages: Float, onCompleted: () -> Unit) {
                                pageDragSettleJob?.cancel()
                                if (!motionPolicy.animationsEnabled) {
                                    pageDragPosition.floatValue = targetPositionPages
                                    onCompleted()
                                    return
                                }
                                pageDragSettleJob = scope.launch {
                                    // Android settles drags with the pager snap spring.
                                    val animation = Animatable(pageDragPosition.floatValue)
                                    val result = animation.animateTo(
                                        targetPositionPages,
                                        spring(stiffness = Spring.StiffnessMediumLow)
                                    ) { pageDragPosition.floatValue = value }
                                    if (result.endReason == AnimationEndReason.Finished) {
                                        pageDragSettleJob = null
                                        onCompleted()
                                    }
                                }
                            }

                            val pageDragController = SharedPaginatedPageDragController(
                                isEnabled = { activePageTurn == null && pages.isNotEmpty() },
                                onDragStarted = { touchY ->
                                    val caughtSettle = pageDragSettleJob != null
                                    pageDragSettleJob?.cancel()
                                    pageDragSettleJob = null
                                    pageTurnTouchY = touchY
                                    pageDragActive = true
                                    if (caughtSettle) {
                                        // Android lets the finger catch a settling page mid-flight.
                                        pageDragDirection = when {
                                            pageDragPosition.floatValue > 0f -> 1
                                            pageDragPosition.floatValue < 0f -> -1
                                            else -> 0
                                        }
                                    } else {
                                        pageDragPosition.floatValue = 0f
                                        pageDragDirection = 0
                                    }
                                },
                                onDrag = { rawDragFraction ->
                                    val position = sharedPaginatedDragPositionPages(
                                        rawDragFraction = rawDragFraction,
                                        visiblePageCount = visiblePages.size,
                                        rightToLeftPagination = settings.rightToLeftPagination
                                    )
                                    val clamped = when {
                                        position > 0f && forwardDragPages.isEmpty() -> 0f
                                        position < 0f && backwardDragPages.isEmpty() -> 0f
                                        else -> position
                                    }
                                    pageDragPosition.floatValue = clamped
                                    pageDragDirection = when {
                                        clamped > 0f -> 1
                                        clamped < 0f -> -1
                                        else -> 0
                                    }
                                },
                                onDragReleased = { rawVelocityFraction ->
                                    val dragSign = if (settings.rightToLeftPagination) 1 else -1
                                    val velocityPages = rawVelocityFraction * dragSign * visiblePages.size
                                    when (
                                        sharedPaginatedDragReleaseTarget(
                                            positionPages = pageDragPosition.floatValue,
                                            velocityPagesPerSecond = velocityPages,
                                            visiblePageCount = visiblePages.size,
                                            canDragForward = canDragForward,
                                            canDragBackward = canDragBackward
                                        )
                                    ) {
                                        SharedPaginatedDragRelease.COMMIT_FORWARD -> settlePageDrag(
                                            targetPositionPages = visiblePages.size.toFloat(),
                                            onCompleted = {
                                                lastTurnedPages = forwardDragPages
                                                pageDragActive = false
                                                pageDragDirection = 0
                                                pageDragPosition.floatValue = 0f
                                                // navigate() commits currentPageIndex synchronously,
                                                // so the drag layers and the settled page swap in one frame.
                                                navigatePage(1)
                                            }
                                        )
                                        SharedPaginatedDragRelease.COMMIT_BACKWARD -> settlePageDrag(
                                            targetPositionPages = -visiblePages.size.toFloat(),
                                            onCompleted = {
                                                lastTurnedPages = backwardDragPages
                                                pageDragActive = false
                                                pageDragDirection = 0
                                                pageDragPosition.floatValue = 0f
                                                navigatePage(-1)
                                            }
                                        )
                                        SharedPaginatedDragRelease.CANCEL -> settlePageDrag(
                                            targetPositionPages = 0f,
                                            onCompleted = {
                                                pageDragActive = false
                                                pageDragDirection = 0
                                            }
                                        )
                                    }
                                },
                                onDragCancelled = {
                                    settlePageDrag(
                                        targetPositionPages = 0f,
                                        onCompleted = {
                                            pageDragActive = false
                                            pageDragDirection = 0
                                        }
                                    )
                                }
                            )

                            val activeTurn = activePageTurn
                            val isSpreadTurn = visiblePages.size > 1
                            // Spread mode: whole Row shares one offset measured in spread-widths
                            // (Android HorizontalPager: one pager page = the whole spread).
                            // Single-page keeps per-slot page-width offsets.
                            fun turnOffset(
                                slot: Int,
                                setLeadSlots: Int,
                                direction: Int,
                                fraction: Float
                            ): Float = if (isSpreadTurn) {
                                sharedPaginatedSpreadTurnPageOffset(
                                    setLeadSlots = setLeadSlots,
                                    direction = direction,
                                    fraction = fraction
                                )
                            } else {
                                sharedPaginatedTurnPageOffset(
                                    slotOffsetInSet = slot,
                                    setLeadSlots = setLeadSlots,
                                    turnDistanceSlots = visiblePages.size,
                                    direction = direction,
                                    fraction = fraction
                                )
                            }
                            val incomingLeadSlots = if (isSpreadTurn) 1 else visiblePages.size
                            val incomingTurnSpec = activeTurn?.let { turn ->
                                SharedPaginatedPageTurnSpec(
                                    offsetForSlot = { slot ->
                                        turnOffset(
                                            slot = slot,
                                            setLeadSlots = incomingLeadSlots,
                                            direction = turn.direction,
                                            fraction = pageTurnFraction.value
                                        )
                                    },
                                    touchY = turn.touchY,
                                    rightToLeft = settings.rightToLeftPagination
                                )
                            }
                            val outgoingTurnSpec = activeTurn?.let { turn ->
                                SharedPaginatedPageTurnSpec(
                                    offsetForSlot = { slot ->
                                        turnOffset(
                                            slot = slot,
                                            setLeadSlots = 0,
                                            direction = turn.direction,
                                            fraction = pageTurnFraction.value
                                        )
                                    },
                                    touchY = turn.touchY,
                                    rightToLeft = settings.rightToLeftPagination
                                )
                            }
                            // Android only renders the curl while realistic page turns are
                            // enabled (`PaginatedReaderContent`: `spreadPageModifier =
                            // if (isPageTurnAnimationEnabled) ... else Modifier`); with the
                            // setting off its pager just slides the page sets. Match that:
                            // the drag follows the finger 1:1 as a flat pager slide, and the
                            // physical slide direction flips for right-to-left pagination
                            // because the pager's reverseLayout does (the curl keeps using
                            // the Android fold math in pager-index space).
                            val dragCurlEnabled = motionPolicy.shouldAnimate(settings.pageTurnAnimationEnabled)
                            val dragDirection = if (dragCurlEnabled) {
                                pageDragDirection
                            } else {
                                sharedPaginatedSlideDirection(pageDragDirection, settings.rightToLeftPagination)
                            }
                            val dragFractionOfPages = { abs(pageDragPosition.floatValue) / visiblePages.size.coerceAtLeast(1) }
                            val dragCurrentSpec = if (pageDragActive) {
                                SharedPaginatedPageTurnSpec(
                                    offsetForSlot = { slot ->
                                        turnOffset(
                                            slot = slot,
                                            setLeadSlots = 0,
                                            direction = dragDirection,
                                            fraction = dragFractionOfPages()
                                        )
                                    },
                                    touchY = pageTurnTouchY,
                                    curlEnabled = dragCurlEnabled,
                                    rightToLeft = settings.rightToLeftPagination
                                )
                            } else {
                                null
                            }
                            val dragNeighborSpec = if (pageDragActive) {
                                SharedPaginatedPageTurnSpec(
                                    offsetForSlot = { slot ->
                                        turnOffset(
                                            slot = slot,
                                            setLeadSlots = incomingLeadSlots,
                                            direction = dragDirection,
                                            fraction = dragFractionOfPages()
                                        )
                                    },
                                    touchY = pageTurnTouchY,
                                    curlEnabled = dragCurlEnabled,
                                    rightToLeft = settings.rightToLeftPagination
                                )
                            } else {
                                null
                            }
                            val dragNeighborPages = when {
                                !pageDragActive || pageDragDirection == 0 -> null
                                pageDragDirection > 0 -> forwardDragPages
                                else -> backwardDragPages
                            }
                            val dragOverlayPlan = dragNeighborPages
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { paginatedRenderPlan.copy(visiblePages = it) }

                            // Draw order mirrors the pager z-order: a forward turn or forward drag
                            // keeps the incoming set beneath the curling set, while a backward turn
                            // or drag un-curls the incoming set on top.
                            val overlayFirst = if (pageDragActive) {
                                dragDirection > 0
                            } else {
                                (activeTurn?.direction ?: 0) < 0
                            }
                            // Android benchmark parity: the pager slots sit side-by-side, so the
                            // curling sheet reveals the set beneath with shadows. The shared
                            // reader stacks both sets, so the beneath layer stays opaque while
                            // the top layer goes transparent — otherwise the top layer's
                            // full-size paper background hides the incoming set until the turn
                            // overlay is removed at the end.
                            // A slide-only drag keeps both page sets opaque: they sit side by
                            // side like pager slots, so neither may go transparent (that
                            // transparency exists to let a curling sheet reveal the set
                            // beneath it).
                            val turnLayerActive = activeTurn != null || (dragOverlayPlan != null && dragCurlEnabled)
                            val (turnMainBackground, turnOverlayBackground) =
                                sharedPaginatedTurnLayerBackgrounds(
                                    turnActive = turnLayerActive,
                                    overlayFirst = overlayFirst,
                                    baseBackground = paginatedRenderPlan.background
                                )
                            val spreadSpineCreaseEnabled = shouldDrawSpreadSpineCrease(
                                animationEnabled = motionPolicy.shouldAnimate(settings.pageTurnAnimationEnabled),
                                isTwoPageSpread = settings.isTwoPageSpreadEnabled()
                            )
                            val turnOverlay: @Composable () -> Unit = {
                                val overlayPlan = when {
                                    dragOverlayPlan != null -> dragOverlayPlan
                                    activeTurn != null -> paginatedRenderPlan.copy(visiblePages = activeTurn.outgoingPages)
                                    else -> null
                                }
                                val overlaySpec = dragNeighborSpec ?: outgoingTurnSpec
                                if (overlayPlan != null && overlaySpec != null) {
                                    SharedNativePaginatedPageTurnOverlay(
                                        renderPlan = overlayPlan,
                                        readerFontFamily = readerFontFamily,
                                        searchHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                        selectionHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                        pageTurn = overlaySpec,
                                        background = turnOverlayBackground,
                                        spineCreaseEnabled = spreadSpineCreaseEnabled,
                                        // Android benchmark parity: flat spread
                                        // pages with the gutter crease only.
                                        pageChromeEnabled = false,
                                        imageContent = { image, imageModifier ->
                                            if (!settings.hideImages) {
                                                SharedMobileEpubNativeImage(
                                                    image = image,
                                                    modifier = imageModifier,
                                                    decodeMaxWidthPx = paginatedContentViewport.widthPx,
                                                    decodeMaxHeightPx = paginatedContentViewport.heightPx,
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                            // Android parity (EpubReaderRenderSurfaces paginated):
                            // shrink the pager by the PageInfo reserve instead of
                            // overlaying the bar, so the chapter end lands above it.
                            // Chrome and the tab strip paint over the page, as on
                            // Android; reserving them here would leave a blank top
                            // band on every page. Matches paginatedContentViewport
                            // above.
                            Box(
                                Modifier.fillMaxSize()
                                    .padding(
                                        top = nativePaginatedTopReserve,
                                        bottom = nativePaginatedPageInfoReserveBottom
                                    )
                            ) {
                                if (overlayFirst) {
                                    turnOverlay()
                                }
                                SharedNativePaginatedReader(
                                    renderPlan = paginatedRenderPlan,
                                    readerFontFamily = readerFontFamily,
                                    searchHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                    onVisiblePageChanged = { pageIndex, locator ->
                                        currentPageIndex = pageIndex.coerceIn(0, pageCount - 1)
                                        val page = pages.getOrNull(currentPageIndex)
                                        currentChapterIndex = page?.chapterIndex ?: currentChapterIndex
                                        currentLocator = locator ?: page?.toMobileEpubLocator(loadedBook) ?: currentLocator
                                        refreshSelectedTocIndex()
                                    },
                                    onHighlightCreated = { highlight ->
                                        highlights = highlights.filterNot { it.id == highlight.id } + highlight
                                    },
                                    onHighlightSelected = { id ->
                                        editingHighlight = highlights.firstOrNull { it.id == id }
                                    },
                                    enabledSelectionActions = SharedNativeReaderSelectionAction.entries.toSet(),
                                    onCopyText = { text -> copyToClipboard(text) },
                                    onSelectionAction = { action, text, locator ->
                                        val selectionLocator = locator ?: currentLocator ?: return@SharedNativePaginatedReader
                                        val lookupAction = action.externalLookupActionOrNull()
                                        when {
                                            action.externalLookupActionOrNull() == ReaderExternalLookupAction.DICTIONARY && sharedDictActionUsesAi(readerAiAvailable) -> onAiAction(ReaderAiFeature.DEFINE, text)
                                            lookupAction != null -> openSharedMobileEpubLookup(lookupAction, text)
                                            action == SharedNativeReaderSelectionAction.SPEAK -> speakSelectedText(text, selectionLocator)
                                            action == SharedNativeReaderSelectionAction.NOTE -> createNoteForSelection(text, selectionLocator)
                                            else -> Unit
                                        }
                                    },
                                    onLinkClicked = { link ->
                                        val sourceChapter = link.chapterIndex ?: currentChapterIndex
                                        val sourceHref = loadedBook.chapters.getOrNull(sourceChapter)?.baseHref
                                        if (showFootnoteIfAvailable(link.href, sourceHref, sourceChapter)) {
                                            Unit
                                        } else if (link.href.isExternalEpubLink()) {
                                            pendingExternalLink = link.href
                                        } else {
                                            loadedBook.locatorForLink(link.href, sourceHref, pages, ownerChapterIndex = sourceChapter)?.let { (locator, fragment) ->
                                                recordJumpAndNavigate(locator, fragment)
                                            }
                                        }
                                    },
                                    onReaderTap = {
                                        if (!(autoScrollMusicianMode && autoScrollModeActive)) showChrome = !showChrome
                                    },
                                    onReaderHorizontalTap = { horizontalFraction, touchY ->
                                        if (!pageDragActive) {
                                            pageTurnTouchY = touchY
                                            when (sharedPaginatedTapAction(horizontalFraction, settings.tapToNavigateEnabled, settings.rightToLeftPagination)) {
                                                SharedPaginatedTapAction.PREVIOUS_PAGE -> navigatePage(-1)
                                                SharedPaginatedTapAction.NEXT_PAGE -> navigatePage(1)
                                                SharedPaginatedTapAction.TOGGLE_CHROME -> showChrome = !showChrome
                                            }
                                        }
                                    },
                                    onOpenHighlightPaletteManager = { showHighlightPaletteManager = true },
                                    modifier = Modifier.fillMaxSize().testTag(SharedMobileEpubAxTags.CONTENT),
                                    positionController = nativePaginatedPositionController,
                                    pageTurn = if (pageDragActive) dragCurrentSpec else incomingTurnSpec,
                                    pageDragController = pageDragController,
                                    contentBackground = turnMainBackground,
                                    spineCreaseEnabled = spreadSpineCreaseEnabled,
                                    // Android benchmark parity: flat spread
                                    // pages with the gutter crease only.
                                    pageChromeEnabled = false,
                                    // Android benchmark parity: selection
                                    // starts on long-press/handles only, so
                                    // taps report positions for page turns.
                                    immediateDragSelectEnabled = false,
                                    // Native-vertical parity (:1809): without this the paginated
                                    // reader falls back to alt-text/file-name labels.
                                    imageContent = { image, imageModifier ->
                                        if (!settings.hideImages) {
                                            SharedMobileEpubNativeImage(
                                                image = image,
                                                modifier = imageModifier,
                                                decodeMaxWidthPx = paginatedContentViewport.widthPx,
                                                decodeMaxHeightPx = paginatedContentViewport.heightPx,
                                            )
                                        }
                                    }
                                )
                                if (!overlayFirst) {
                                    turnOverlay()
                                }
                            }
                        } else if (useNativeVerticalRenderer) {
                        LaunchedEffect(
                            autoScroll,
                            autoScrollTemporarilyPaused,
                            autoScrollPauseRequestId,
                            autoScrollProfile.speed,
                            nativeVerticalScrollController
                        ) {
                            if (!autoScroll || autoScrollTemporarilyPaused) return@LaunchedEffect
                            var previousFrame = withFrameNanos { it }
                            while (currentCoroutineContext().isActive) {
                                val frame = withFrameNanos { it }
                                val deltaSeconds = (frame - previousFrame) / 1_000_000_000f
                                previousFrame = frame
                                if (deltaSeconds <= 0f || deltaSeconds > 0.1f) continue
                                nativeVerticalScrollController.scrollByPixels(
                                    readerAutoScrollPixelsPerSecond(autoScrollProfile.speed) * deltaSeconds
                                )
                                if (!nativeVerticalScrollController.canScrollForward()) {
                                    autoScroll = false
                                    autoScrollTemporarilyPaused = false
                                    autoScrollPauseRequestId++
                                    break
                                }
                            }
                        }
                        SharedNativeVerticalReader(
                            renderPlan = ReaderContentRenderPlan.NativeVerticalPages(
                                book = loadedBook,
                                pages = pages,
                                currentPageIndex = currentPageIndex,
                                settings = renderSettings,
                                searchQuery = searchQuery,
                                searchOptions = ReaderSearchOptions(),
                                highlightPalette = readerHighlightPalette,
                                background = settings.readerBackgroundColor(),
                                foreground = settings.readerTextColor(),
                                navigationTarget = ReaderContentNavigationTarget(
                                    locator = explicitNavigationLocator ?: currentLocator,
                                    requestId = navigationRequestId,
                                    readingMode = settings.readingMode
                                ),
                                highlights = playbackHighlights,
                                // Same chapter layout Android places highlights against, so scrolling
                                // and paginating agree on where a highlight is.
                                chapterTextIndexes = chapterTextIndexes.value
                            ),
                            readerFontFamily = readerFontFamily,
                            searchHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            onVisiblePageChanged = { pageIndex, locator ->
                                currentPageIndex = pageIndex.coerceIn(0, pageCount - 1)
                                val page = pages.getOrNull(currentPageIndex)
                                currentChapterIndex = page?.chapterIndex ?: currentChapterIndex
                                currentLocator = locator ?: page?.toMobileEpubLocator(loadedBook) ?: currentLocator
                                refreshSelectedTocIndex()
                            },
                            onHighlightCreated = { highlight ->
                                highlights = highlights.filterNot { it.id == highlight.id } + highlight
                            },
                            onHighlightSelected = { id ->
                                editingHighlight = highlights.firstOrNull { it.id == id }
                            },
                                enabledSelectionActions = SharedNativeReaderSelectionAction.entries.toSet(),
                            onCopyText = { text -> copyToClipboard(text) },
                            onSelectionAction = { action, text, locator ->
                                val selectionLocator = locator ?: currentLocator ?: return@SharedNativeVerticalReader
                                val lookupAction = action.externalLookupActionOrNull()
                                when {
                                    action.externalLookupActionOrNull() == ReaderExternalLookupAction.DICTIONARY && sharedDictActionUsesAi(readerAiAvailable) -> onAiAction(ReaderAiFeature.DEFINE, text)
                                    lookupAction != null -> openSharedMobileEpubLookup(lookupAction, text)
                                    action == SharedNativeReaderSelectionAction.SPEAK -> speakSelectedText(text, selectionLocator)
                                    action == SharedNativeReaderSelectionAction.NOTE -> createNoteForSelection(text, selectionLocator)
                                    else -> Unit
                                }
                            },
                            onLinkClicked = { link ->
                                val sourceChapter = link.chapterIndex ?: currentChapterIndex
                                val sourceHref = loadedBook.chapters.getOrNull(sourceChapter)?.baseHref
                                if (showFootnoteIfAvailable(link.href, sourceHref, sourceChapter)) {
                                    Unit
                                } else if (link.href.isExternalEpubLink()) {
                                    pendingExternalLink = link.href
                                } else {
                                    loadedBook.locatorForLink(link.href, sourceHref, pages, ownerChapterIndex = sourceChapter)?.let { (locator, fragment) ->
                                        recordJumpAndNavigate(locator, fragment)
                                    }
                                }
                            },
                            onReaderTap = {
                                if (!(autoScrollMusicianMode && autoScrollModeActive)) showChrome = !showChrome
                            },
                            // Android benchmark parity: selection starts on
                            // long-press/handles only so scroll gestures
                            // reach the LazyColumn instead of selecting text.
                            immediateDragSelectEnabled = false,
                            imageContent = { image, imageModifier ->
                                if (!settings.hideImages) {
                                    SharedMobileEpubNativeImage(
                                        image = image,
                                        modifier = imageModifier,
                                        decodeMaxWidthPx = readerViewport.widthPx,
                                        decodeMaxHeightPx = readerViewport.heightPx,
                                    )
                                }
                            },
                            verticalScrollController = nativeVerticalScrollController,
                            onOpenHighlightPaletteManager = { showHighlightPaletteManager = true },
                            modifier = Modifier.fillMaxSize().testTag(SharedMobileEpubAxTags.CONTENT)
                        )
                        } else {
                        val chapterChunks = remember(loadedBook.id, currentChapterIndex) {
                            val chunksMark = sharedEpubOpenTraceMark()
                            val chunks = ReaderHtmlDocumentBuilder.verticalChapterChunks(loadedBook, currentChapterIndex)
                            sharedEpubOpenTrace {
                                "readerScreen chapterChunks chapterIndex=$currentChapterIndex count=${chunks.size} " +
                                    "chars=${chunks.sumOf { it.length }} ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(chunksMark))}"
                            }
                            chunks
                        }
                        val initialVirtualChunkIndex = remember(loadedBook.id, currentChapterIndex) {
                            val textLength = loadedBook.chapters[currentChapterIndex].plainText.length.coerceAtLeast(1)
                            val offset = currentLocator?.takeIf { it.chapterIndex == currentChapterIndex }?.startOffset ?: 0
                            if (chapterChunks.isEmpty()) 0 else {
                                ((offset.toDouble() / textLength.toDouble()) * chapterChunks.size)
                                    .toInt()
                                    .coerceIn(0, chapterChunks.lastIndex)
                            }
                        }
                        val navigationChunkIndex = explicitNavigationChunkIndex ?: initialVirtualChunkIndex
                        val navigationChunkHtml = explicitNavigationChunkHtml ?: chapterChunks.getOrNull(navigationChunkIndex)
                        // Android parity (ChapterWebView): highlights never invalidate the
                        // document or the virtualization plan. Rendering them into initialHtml
                        // (or flipping virtualization when the chapter's first highlight
                        // appears) reloads the WebView on creation — the page visibly jumps
                        // and the just-painted selection is re-derived from offsets. The
                        // document stays stable; highlights are applied through
                        // readerApplyHighlights, including into chunks provided later.
                        val initialHtml = remember(
                            loadedBook.id,
                            currentChapterIndex,
                            chapterChunks,
                            // The document root carries the panel class, so the flag is
                            // part of the document's identity, not just a style script.
                            eInkEnabled
                        ) {
                            val htmlMark = sharedEpubOpenTraceMark()
                            val html = ReaderHtmlDocumentBuilder.verticalDocument(
                                book = loadedBook,
                                settings = renderSettings,
                                highlights = emptyList(),
                                highlightPalette = readerHighlightPalette,
                                navigationLocator = currentLocator,
                                pages = pages,
                                highlightActionsEnabled = true,
                                readerAiFeaturesEnabled = readerAiAvailable,
                                // This flag controls the selection-menu Speak action. iOS handles
                                // it with local device speech rather than the paid cloud service.
                                cloudTtsEnabled = true,
                                externalLookupEnabled = true,
                                renderedChapterRange = currentChapterIndex..currentChapterIndex,
                                virtualizedChapterChunks = mapOf(currentChapterIndex to chapterChunks),
                                virtualizedInitialChunkIndex = initialVirtualChunkIndex,
                                showChapterTitles = false,
                                eInk = eInkEnabled
                            )
                            sharedEpubOpenTrace {
                                "readerScreen verticalDocument chapterIndex=$currentChapterIndex chars=${html.length} " +
                                    "ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(htmlMark))}"
                            }
                            html
                        }
                        val appearanceScript = remember(renderSettings, pages, currentChapterIndex, loadedBook.id) {
                            ReaderHtmlDocumentBuilder.appearanceUpdateScript(renderSettings, eInk = eInkEnabled) + "\n" +
                                ReaderHtmlDocumentBuilder.pageAnchorsUpdateScript(pages) + "\n" +
                                sharedMobileEpubActiveTocScript(loadedBook, currentChapterIndex) + "\n" +
                                "window.readerIosPullEnabled=${settings.pullToTurnEnabled};" +
                                "window.readerIosSeamlessChapter=${settings.seamlessChapterTransitionEnabled};" +
                                "window.readerIosPullMultiplier=${settings.chapterTurnDragMultiplier.coerceIn(0.5f, 2f)};"
                        }
                        // Android parity: the authoritative highlight list is pushed into the
                        // live document (never baked into the HTML), so creating a highlight
                        // keeps the painted selection and the scroll position untouched.
                        // The reader search query rides the same reload-safe
                        // channel: typing paints every occurrence in the
                        // chapter (highlight-all), clearing the query clears
                        // the marks, and chapter loads repaint from the
                        // document-side snapshot.
                        val highlightsApplyScript = remember(highlights, searchQuery, settings.darkMode) {
                            sharedMobileEpubHighlightsApplyScript(highlights) + "\n" +
                                sharedEpubSearchHighlightsApplyScript(searchQuery, settings.darkMode)
                        }
                        // The live playback band, in the same precedence the native surfaces use in
                        // `playbackHighlights` above: media overlay first, then local read-aloud, then
                        // cloud. They cannot both be live — the arbiter stops one engine to start the
                        // other — so one `?:` decides which surface owns the highlight without a second
                        // rule to keep in step. Cloud goes through the same bridge as the local engine
                        // (Android parity), so the WebView paints a cloud chunk too.
                        val playbackBandScript = remember(
                            mediaOverlayProjection,
                            activeTtsChunk,
                            activeCloudTtsChunk,
                        ) {
                            sharedMobileEpubPlaybackBandScript(
                                mediaOverlayProjection = mediaOverlayProjection,
                                ttsLocator = (activeTtsChunk ?: activeCloudTtsChunk)?.toLocator()
                            )
                        }
                        val restoreScript = (explicitNavigationLocator ?: currentLocator)?.let { locator ->
                            sharedMobileEpubNavigationScript(
                                locator = locator,
                                fragment = explicitNavigationFragment,
                                targetChunkIndex = navigationChunkIndex,
                                targetChunkHtml = navigationChunkHtml,
                                // No explicit target and no direct command means this
                                // script carries the reopen restore: land it
                                // exact only (never ratio/host_top against a
                                // still-settling document). Every user-initiated
                                // navigation keeps its approximate feedback.
                                preferExact = explicitNavigationLocator == null &&
                                    directNavigationCommandScript == null
                            )
                        }
                        val navigationScript = sharedMobileEpubCompositeNavigationScript(
                            directCommandScript = directNavigationCommandScript,
                            autoScrollCommandScript = commandScript,
                            restoreScript = restoreScript,
                        )
                        // Narration and read-aloud do **not** go here. A band moves several times a
                        // second and none of those moves are navigations, so riding
                        // `navigationScript` meant the paint was requested once per chapter load —
                        // when the projection was still null — and never again. It is its own
                        // channel below, applied whenever it changes.
                        // Android parity (EpubReaderRenderSurfaces): shrink the WebView
                        // by the full PageInfo bar height instead of overlaying it, so the
                        // chapter end lands above the bar and window.innerHeight
                        // already excludes the overlay. Native vertical reserves no
                        // space, so only the WebView branch reserves here.
                        val webViewPageInfoReserve = if (
                            shouldReserveEpubPageInfoBarSpace(
                                pageInfoMode = settings.pageInfoMode,
                                showReaderChrome = showChrome,
                                isNativeVerticalMode = false
                            )
                        ) {
                            pageInfoBarContentHeight
                        } else {
                            0.dp
                        }
                        val webViewContentTopPadding =
                            if (settings.pageInfoPosition == PageInfoPosition.TOP) webViewPageInfoReserve else 0.dp
                        // The reserve is the bar's full height (content row plus the
                        // bottom safe pad it paints while chrome hides). Reserving
                        // only the content row left a gap below the bar on iOS where
                        // the page showed through. Android stays exactly 25.dp
                        // (its pad is 0.dp), so the benchmark is untouched.
                        val webViewContentBottomPadding = pageInfoBarBottomReserve(
                            pageInfoPosition = settings.pageInfoPosition,
                            pageInfoMode = settings.pageInfoMode,
                            showReaderChrome = showChrome,
                            barVisible = pageInfoVisible,
                            contentHeight = webViewPageInfoReserve,
                            bottomPad = pageInfoBottomPad
                        )
                        val webViewContentBackgroundArgb =
                            settings.readerBackgroundColor().toArgb().toUInt().toLong()
                        LaunchedEffect(
                            webViewContentTopPadding, webViewContentBottomPadding,
                            settings.pageInfoPosition, settings.pageInfoMode, showChrome,
                            readerViewport
                        ) {
                            writeSharedReaderDiagnostic(
                                ReaderPageInfoBarDiagTag,
                                "webview reserveTop=$webViewContentTopPadding " +
                                    "reserveBottom=$webViewContentBottomPadding " +
                                    "barVisible=$pageInfoVisible bottomPad=$pageInfoBottomPad " +
                                    "pos=${settings.pageInfoPosition} mode=${settings.pageInfoMode} " +
                                    "chrome=$showChrome viewport=${readerViewport.widthPx}x${readerViewport.heightPx}px"
                            )
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .padding(top = webViewContentTopPadding, bottom = webViewContentBottomPadding)
                                .testTag(SharedMobileEpubAxTags.CONTENT)
                        ) {
                        SharedMobileEpubWebView(
                            html = initialHtml,
                            contentChunks = chapterChunks,
                            appearanceScript = appearanceScript,
                            navigationScript = navigationScript,
                            navigationRequestId = navigationRequestId,
                            highlightsApplyScript = highlightsApplyScript,
                            playbackBandScript = playbackBandScript,
                            positionController = webViewPositionController,
                            streamPageLoader = streamPageLoader,
                            streamPageUnavailableLabel = streamPageUnavailableLabel,
                            contentBackgroundArgb = webViewContentBackgroundArgb,
                            onNavigationApplied = { appliedRequestId ->
                                if (appliedRequestId == directNavigationRequestId) {
                                    directNavigationCommandScript = null
                                }
                            },
                            onBridgeMessage = { method, payload ->
                                when (method) {
                                    "readerPointerActivity" -> {
                                        if (!(autoScrollMusicianMode && autoScrollModeActive)) showChrome = !showChrome
                                    }
                                    "readerDragActivity" -> {
                                        // A real scroll gesture is a takeover: the reader
                                        // is the user's now, so stop dropping reports
                                        // below the restore anchor. Autoscroll is
                                        // JS-driven and never posts this.
                                        autoScrollStoppedAtChapterEnd = false
                                        clearRestoreAnchor("user_drag")
                                        temporarilyPauseAutoScroll(300L)
                                    }
                                    // JS restore/scroll traces are invisible on iOS otherwise
                                    // (bridge-or-gated-console only). Forward them while the
                                    // restore guard is armed so a still-failing initial scroll
                                    // can be diagnosed without drowning in scroll volume. The
                                    // JS guard's own give-up/user-takeover events also release
                                    // the Kotlin anchor: expiry means the anchor never became
                                    // reachable, and a user gesture means the reader is theirs.
                                    "readerDesktopPositionTraceLog" -> {
                                        payload.sharedMobileEpubTraceMessageOrNull()?.let { trace ->
                                            // Rare scroll-actor events are always worth one
                                            // line, even after the guard resolved: a
                                            // post-landing jump to the chapter top is
                                            // invisible otherwise (the guard resolves on
                                            // first confirmation while chunks/fonts still
                                            // settle). Per-frame position payloads stay
                                            // bounded to the armed restore window.
                                            val alwaysForward = trace.contains("web_restore_") ||
                                                trace.contains("web_scroll_to_locator_") ||
                                                trace.contains("web_chunk_compensate") ||
                                                trace.contains("web_navigation_") ||
                                                trace.contains("web_fonts_ready")
                                            if (restoreAnchor == null && !alwaysForward) return@let
                                            logEpubPositionSave("event=js_restore_trace bookId=${book.id} trace=$trace")
                                            if (restoreAnchor != null) {
                                                when {
                                                    trace.contains("guard_expired") ->
                                                        // Hold the anchor: the document never
                                                        // showed the restored text, so
                                                        // accepting a report would persist
                                                        // whatever the reader happens to
                                                        // show (chapter start) over the
                                                        // saved position. Reports below the
                                                        // anchor stay dropped until the anchor
                                                        // is reached or the user takes over.
                                                        logEpubPositionSave(
                                                            "event=restore_guard_expired_hold bookId=${book.id} " +
                                                                "anchor=${restoreAnchor.epubPositionSummary()}"
                                                        )
                                                    trace.contains("guard_cleared") ->
                                                        clearRestoreAnchor("js_guard_cleared")
                                                }
                                            }
                                        }
                                    }
                                    "readerPositionChanged" -> payload.sharedMobileEpubLocatorOrNull()?.let { position ->
                                        webViewPositionController.updateObservedLocator(position)
                                        val reportedChapter = position.chapterIndex
                                        if (reportedChapter == null || reportedChapter == currentChapterIndex) {
                                            if (shouldDropPreRestoreBridgePosition(restoreAnchor, position)) {
                                                logEpubPositionSave(
                                                    "event=bridge_position_drop reason=pre_restore bookId=${book.id} " +
                                                        "locator=${position.epubPositionSummary()} " +
                                                        "anchor=${restoreAnchor.epubPositionSummary()}"
                                                )
                                                return@let
                                            }
                                            if (restoreAnchor != null) {
                                                logEpubPositionSave(
                                                    "event=restore_guard_resolved bookId=${book.id} " +
                                                        "locator=${position.epubPositionSummary()}"
                                                )
                                                restoreAnchor = null
                                            }
                                            logEpubPositionSave(
                                                "event=bridge_position_accept bookId=${book.id} " +
                                                    "locator=${position.epubPositionSummary()} currentChapter=$currentChapterIndex"
                                            )
                                            currentLocator = position
                                            currentPageIndex = (position.pageIndex ?: currentPageIndex).coerceIn(0, pageCount - 1)
                                            position.chapterIndex?.let { currentChapterIndex = it }
                                            refreshSelectedTocIndex(position)
                                            // Android parity (direct evaluateJavascript on speed
                                            // change): the start script is one-shot via
                                            // navigationRequestId. Clearing it here can win
                                            // the race against a pending speed-change
                                            // composition (speed sets script+ID, position
                                            // clears script before compose runs) so the
                                            // evaluated navigation lacks the new interval
                                            // and the old timer keeps running. Preserve it
                                            // while autoscroll is playing; the coordinator
                                            // dedups by ID so keeping it never restarts.
                                            if (!(autoScroll && !autoScrollTemporarilyPaused)) {
                                                commandScript = null
                                            }
                                        } else {
                                            logEpubPositionSave(
                                                "event=bridge_position_drop reason=chapter_mismatch bookId=${book.id} " +
                                                    "reportedChapter=$reportedChapter currentChapter=$currentChapterIndex " +
                                                    "locator=${position.epubPositionSummary()}"
                                            )
                                        }
                                    } ?: logEpubPositionSave(
                                        "event=bridge_position_unparseable bookId=${book.id} " +
                                            "payloadChars=${payload.length} head=${payload.take(160)}"
                                    )
                                    "readerChapterBoundary" -> when (payload.sharedMobileEpubDirectionOrNull()) {
                                        "previous" -> navigateChapter(-1)
                                        "next" -> navigateChapter(1)
                                    }
                                    "readerAutoScrollChapterEnd" -> {
                                        when (
                                            readerAutoScrollBoundaryAction(
                                                currentChapterIndex = currentChapterIndex,
                                                chapterCount = loadedBook.chapters.size,
                                                autoAdvanceChapters = autoScrollAdvanceChapters,
                                            )
                                        ) {
                                            ReaderAutoScrollBoundaryAction.NEXT_CHAPTER -> {
                                                navigateChapter(1)
                                                temporarilyPauseAutoScroll(1_000L)
                                            }
                                            ReaderAutoScrollBoundaryAction.STOP -> {
                                                autoScroll = false
                                                autoScrollTemporarilyPaused = false
                                                autoScrollPauseRequestId++
                                                autoScrollStoppedAtChapterEnd =
                                                    !autoScrollAdvanceChapters &&
                                                    readerAutoScrollManualStartAdvancesChapter(
                                                        atChapterEnd = true,
                                                        currentChapterIndex = currentChapterIndex,
                                                        chapterCount = loadedBook.chapters.size,
                                                    )
                                            }
                                        }
                                    }
                                    "readerChapterPull" -> payload.sharedMobileEpubPullOrNull()?.let { pull ->
                                        pullDirection = pull.first
                                        pullProgress = pull.second
                                    }
                                    "readerActiveTocChanged" -> payload.sharedMobileEpubActiveTocOrNull()?.let { active ->
                                        refreshSelectedTocIndex(
                                            locator = currentLocator,
                                            activeHref = active.href,
                                            activeFragmentId = active.fragmentId
                                        )
                                    }
                                    "readerLinkClicked" -> payload.sharedMobileEpubLinkOrNull()?.let { link ->
                                        if (showFootnoteIfAvailable(link.href, link.chapterHref)) {
                                            Unit
                                        } else if (link.href.isExternalEpubLink()) {
                                            pendingExternalLink = link.href
                                        } else {
                                            loadedBook.locatorForLink(
                                                link.href,
                                                link.chapterHref,
                                                pages,
                                                ownerChapterIndex = currentChapterIndex,
                                            )?.let { (locator, fragment) ->
                                                recordJumpAndNavigate(locator, fragment)
                                            }
                                        }
                                    }
                                    "readerHighlightCreated" -> payload.sharedMobileEpubHighlightOrNull()?.let { highlight ->
                                        writeSharedReaderDiagnostic(
                                            SharedMobileEpubHighlightShiftTag,
                                            "HIGHLIGHT_SHIFT native_created id=${highlight.id} " +
                                                "style=${highlight.style.id} color=${highlight.color.id} " +
                                                "chapter=${highlight.chapterIndex} " +
                                                "offsets=${highlight.locator.startOffset}..${highlight.locator.endOffset} " +
                                                "textChars=${highlight.text.length}"
                                        )
                                        highlights = highlights
                                            .filterNot { existing -> existing.cfi == highlight.cfi }
                                            .plus(highlight)
                                    }
                                    SharedMobileEpubHighlightShiftBridgeMethod -> payload.sharedMobileEpubHighlightShiftMessageOrNull()?.let { message ->
                                        writeSharedReaderDiagnostic(SharedMobileEpubHighlightShiftTag, message)
                                    }
                                    SharedMobileEpubSelectionShiftBridgeMethod -> payload.sharedMobileEpubSelectionShiftMessageOrNull()?.let { message ->
                                        writeSharedReaderDiagnostic(SharedMobileEpubSelectionShiftTag, message)
                                    }
                                    "readerHighlightClicked" -> payload.sharedMobileEpubHighlightIdOrNull()?.let { id ->
                                        // An id that matches nothing clears the sheet silently, which
                                        // is indistinguishable from the tap never arriving. Report both
                                        // the id and whether it resolved.
                                        val matched = highlights.firstOrNull { it.id == id }
                                        writeSharedReaderDiagnostic(
                                            SharedMobileEpubHighlightShiftTag,
                                            "tap_resolve id=$id matched=${matched != null} known=${highlights.size}"
                                        )
                                        editingHighlight = matched
                                    }
                                    "readerSelectionAction" -> payload.sharedMobileEpubSelectionActionOrNull()?.let { selection ->
                                        val lookupAction = readerExternalLookupActionForSelectionId(selection.action)
                                        when {
                                            // Android benchmark (ChapterWebView spectrum button): opens the
                                            // shared palette manager without touching the selection.
                                            selection.action == "palette" -> showHighlightPaletteManager = true
                                            selection.action == "define" && sharedDictActionUsesAi(readerAiAvailable) -> onAiAction(ReaderAiFeature.DEFINE, selection.text)
                                            // Temporary: no separate Dictionary menu entry — Define
                                            // without AI falls back to the external/browser define
                                            // lookup instead of doing nothing.
                                            selection.action == "define" -> openSharedMobileEpubLookup(ReaderExternalLookupAction.DICTIONARY, selection.text)
                                            lookupAction != null -> openSharedMobileEpubLookup(lookupAction, selection.text)
                                            selection.action == "speak" -> {
                                                val locator = selection.locator ?: currentLocator ?: return@let
                                                speakSelectedText(selection.text, locator)
                                            }
                                            selection.action == "note" -> {
                                                val locator = selection.locator ?: return@let
                                                createNoteForSelection(selection.text, locator)
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        }
                        }
                    }
                }
            }

                // Paginated (Android parity): chapter comes straight from the
                // visible spread's first page, never from the drawer-selected
                // TOC row which lags a spread behind after turns. Vertical
                // keeps the TOC-first behavior.
                val chapterTitle = if (settings.readingMode == ReaderReadingMode.PAGINATED) {
                    paginatedSpreadChapterIndex?.let { loadedBook?.chapters?.getOrNull(it)?.title }
                        ?: loadedBook?.chapters?.getOrNull(currentChapterIndex)?.title
                        ?: "Chapter ${currentChapterIndex + 1}"
                } else {
                    loadedBook?.effectiveReaderTocEntries()?.getOrNull(selectedTocIndex)?.label
                        ?: loadedBook?.chapters?.getOrNull(currentChapterIndex)?.title
                        ?: "Chapter ${currentChapterIndex + 1}"
                }
                // Temporary: catches chrome strobing (which would leave both
                // bars mid-animation: overlapping, translucent, gappy).
                LaunchedEffect(showChrome, pageInfoVisible) {
                    writeSharedReaderDiagnostic(
                        ReaderPageInfoBarDiagTag,
                        "state chrome=$showChrome infoVisible=$pageInfoVisible"
                    )
                }

                // TOP stays a floating overlay (unchanged). BOTTOM lives in the
                // single bottom Column below, stacked directly atop the toolbar.
                if (settings.pageInfoPosition == PageInfoPosition.TOP) {
                AnimatedVisibility(
                    visible = pageInfoVisible,
                    enter = fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    if (pageInfoVisible) {
                        SharedMobileEpubPageInfo(
                        chapterTitle = chapterTitle,
                        pageInfo = pageInfo,
                        progressPercent = progress,
                        settings = settings,
                        pageInfoPosition = settings.pageInfoPosition,
                        applySystemBarsInsets = pageInfoApplySystemBarsInsets,
                        spreadPositionLabel = paginatedSpreadPositionLabel,
                        modifier = Modifier.offset(y = if (showChrome) 55.dp else 0.dp)
                    )
                    }
                }
                }
                // Android parity (EpubReaderTopBar/BottomBar): chrome slides +
                // fades with the shared 200ms spec instead of popping.
                val displayNameMode = LocalUsePdfFileNameAsDisplayName.current
                SharedReaderBarVisibility(
                    visible = showChrome,
                    edge = SharedReaderBarEdge.TOP,
                    motionPolicy = motionPolicy,
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    SharedMobileEpubTopBar(
                        title = loadedBook?.title ?: book.displayName,
                        isBookmarked = isBookmarked,
                        topTools = topToolbarTools,
                        showMore = showMore,
                        onShowMoreChange = { showMore = it },
                        // Paint the status-bar strip with the bar's own surface instead of leaving
                        // the reader background (or page content) visible above the chrome.
                        topInset = if (!systemUiHidden) {
                            WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
                        } else {
                            0.dp
                        },
                        onBack = ::closeReader,
                        onTheme = { showThemeSheet = true },
                        onFormat = { showFormatSheet = true },
                        onSearch = { showSearchResultsPanel = true; showSearch = true },
                        onBookmark = ::toggleBookmark,
                        onVisualOptions = { showVisualOptionsSheet = true },
                        onBrightness = { showBrightnessSheet = true },
                        onOpenToc = { openReaderDrawer() },
                            onOpenSlider = ::togglePageSlider,
                            // Android benchmark: the slider tool turns primary while the page slider
                            // is up, so the two hosts show the same active state.
                            isSliderActive = showSlider,
                        onFileInfo = { showFileInfo = true },
                        onCustomizeTools = { showCustomizeToolsSheet = true },
                        onScreenOrientation = { showScreenOrientationSheet = true },
                        onPerceptionLines = { showPerceptionLinesSheet = true },
                        perceptionLinesVisible = perceptionLines.enabled,
                        onTtsSettings = { showTtsSettingsSheet = true },
                        onTtsReplacements = { showTtsReplacementsSheet = true },
                        onBookReplacements = { showBookReplacementsSheet = true },
                        onOpenDictionarySettings = onOpenDictionarySettings,
                        onOpenAiHub = { showAiHub = true; onOpenAiHub() },
                        aiAvailable = readerAiAvailable,
                        onExportAnnotations = onExportAnnotations?.let { export ->
                            { export(book.copy(readerHighlights = highlights)) }
                        },
                        readingMode = settings.readingMode,
                        rightToLeftPagination = settings.rightToLeftPagination,
                        useNativeVerticalRenderer = useNativeVerticalRenderer,
                        tapToNavigateEnabled = settings.tapToNavigateEnabled,
                        pageTurnAnimationEnabled = settings.pageTurnAnimationEnabled,
                        onReadingModeChange = { mode ->
                            if (settings.readingMode != mode) {
                                settings = settings.copy(readingMode = mode)
                                showSlider = false
                                autoScrollModeActive = false
                                autoScroll = false
                            }
                        },
                        onUseNativeVerticalRendererChange = { native ->
                            if (useNativeVerticalRenderer != native) {
                                useNativeVerticalRenderer = native
                                onUseNativeVerticalRendererPreferenceChange(native)
                            }
                        },
                        onRightToLeftPaginationChange = { settings = settings.copy(rightToLeftPagination = it) },
                        onTapToNavigateChange = { settings = settings.copy(tapToNavigateEnabled = it) },
                        onPageTurnAnimationChange = { settings = settings.copy(pageTurnAnimationEnabled = it) },
                        toolbarPreferences = sanitizedToolbarPreferences,
                        localTtsState = localTts.state,
                        onLocalTtsToggle = {
                            when (localTts.state) {
                                SharedMobileEpubLocalTtsState.IDLE -> loadedBook?.let {
                                    if (ttsPlanJob?.isActive == true) {
                                        println("[$ReaderTtsStartTag] ui localCancel bookId=${book.id}")
                                        cancelTtsPlanning()
                                        return@let
                                    }
                                    requestReadAloudStart {
                                        println("[$ReaderTtsStartTag] ui localToggle bookId=${book.id} page=$currentPageIndex mode=${settings.readingMode}")
                                        startReadAloudFromPage()
                                    }
                                }
                                SharedMobileEpubLocalTtsState.SPEAKING -> localTts.pause()
                                SharedMobileEpubLocalTtsState.PAUSED -> localTts.resume()
                            }
                        },
                        onLocalTtsStop = {
                            cancelTtsPlanning(); localTts.stop()
                        },
                        cloudTtsState = cloudTtsState,
                        cloudTtsAvailable = cloudTtsAvailable,
                        readAloudAvailability = sharedReaderTtsAvailability(nowListening),
                        onCloudTtsToggle = ::toggleCloudTts,
                        onCloudTtsStop = cloudTts?.let { controller -> { cancelTtsPlanning(); controller.stop() } } ?: {},
                        keepScreenOn = keepScreenOn,
                        onKeepScreenOnChange = {
                            keepScreenOn = it
                            onKeepScreenOnPreferenceChange(it)
                        },
                        autoScroll = autoScrollModeActive,
                        onAutoScrollChange = { active ->
                            // Android parity (onStartAutoScroll): starting
                            // auto-scroll starts playing and reveals the chrome
                            // unless musician mode owns the screen.
                            autoScrollModeActive = active
                            autoScroll = active
                            if (active) {
                                autoScrollTemporarilyPaused = false
                                showChrome = !autoScrollMusicianMode
                            }
                        },
                        // Android benchmark (EpubReaderControls.kt:406): offered only when the book
                        // declares overlays *and* the platform can reach its archive, so a reader who
                        // cannot hear the narration never sees a control for it.
                        hasMediaOverlayNarration = sharedMediaOverlayIsOffered(
                            index = loadedBook?.mediaOverlays,
                            playButtonVisible = mediaOverlaySession != null
                        ),
                        isMediaOverlayActive = mediaOverlayPlaybackState.hasBook,
                        onToggleMediaOverlay = ::toggleMediaOverlay,
                        // Same rule as the page renderer's strip: the reflow reader only ever offers
                        // tabs it can open in place, and a derived reflow view owns none.
                        tabStrip = if (readerTabStripVisible) {
                            {
                                SharedReaderTabStrip(
                                    tabs = remember(textTabs, displayNameMode) {
                                        textTabs.map { tab ->
                                            SharedReaderTab(bookId = tab.id, title = tab.cardTitle(displayNameMode))
                                        }
                                    },
                                    activeBookId = activeTextTabBookId,
                                    onSelect = { bookId ->
                                        textTabs.firstOrNull { it.id == bookId }?.let(::openTextTabNow)
                                    },
                                    onClose = { bookId ->
                                        textTabs.firstOrNull { it.id == bookId }?.let(onCloseTextTab)
                                    },
                                    onNewTab = { showNewTabSheet = true },
                                    // The bar already paints the chrome surface; a second fill would stack.
                                    onSurface = true,
                                    newTabContentDescription = readerString("content_desc_new_tab", "New tab"),
                                    closeTabContentDescription = readerString("close_tab", "Close tab"),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                if (loadedBook != null && pages.isNotEmpty()) {
                    // Single bottom block: the PageInfo bar stacked directly atop
                    // the bottom toolbar. One layout, zero gap, no offsets — the
                    // bar can neither float away from nor slide under the
                    // toolbar in any chrome/safe-area state.
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                    AnimatedVisibility(
                        visible = pageInfoVisible && settings.pageInfoPosition == PageInfoPosition.BOTTOM,
                        enter = fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                        exit = fadeOut(animationSpec = tween(motionPolicy.durationMillis(200)))
                    ) {
                        if (pageInfoVisible && settings.pageInfoPosition == PageInfoPosition.BOTTOM) {
                            SharedMobileEpubPageInfo(
                            chapterTitle = chapterTitle,
                            pageInfo = pageInfo,
                            progressPercent = progress,
                            settings = settings,
                            pageInfoPosition = settings.pageInfoPosition,
                            applySystemBarsInsets = pageInfoApplySystemBarsInsets,
                            spreadPositionLabel = paginatedSpreadPositionLabel
                        )
                        }
                    }
                    // The toolbar paints its own bottom safe filler inside its
                    // Surface: keeping the inset outside would leave a transparent
                    // strip where the WebView shows through below the toolbar.
                    SharedReaderBarVisibility(
                        visible = showChrome,
                        edge = SharedReaderBarEdge.BOTTOM,
                        motionPolicy = motionPolicy,
                    ) {
                        SharedMobileEpubBottomBar(
                            tools = bottomToolbarTools,
                            isBookmarked = isBookmarked,
                            bottomInset = if (!navigationUiHidden) {
                                WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
                            } else {
                                0.dp
                            },
                            onToc = { openReaderDrawer() },
                            onFormat = { showFormatSheet = true },
                            onSearch = { showSearchResultsPanel = true; showSearch = true },
                            onTheme = { showThemeSheet = true },
                            onBookmark = ::toggleBookmark,
                            onVisualOptions = { showVisualOptionsSheet = true },
                        onOpenSlider = ::togglePageSlider,
                            isSliderActive = showSlider,
                            onDictionary = onOpenDictionarySettings,
                            onBrightness = { showBrightnessSheet = true },
                            onScreenOrientation = { showScreenOrientationSheet = true },
                            onPerceptionLines = { showPerceptionLinesSheet = true },
                            perceptionLinesVisible = perceptionLines.enabled,
                            onOpenAiHub = { showAiHub = true; onOpenAiHub() },
                            aiAvailable = readerAiAvailable,
                            localTtsState = localTts.state,
                            onLocalTtsToggle = {
                                when (localTts.state) {
                                    SharedMobileEpubLocalTtsState.IDLE -> loadedBook?.let {
                                        if (ttsPlanJob?.isActive == true) {
                                            println("[$ReaderTtsStartTag] ui localCancel bookId=${book.id}")
                                            cancelTtsPlanning()
                                            return@let
                                        }
                                        requestReadAloudStart {
                                            println("[$ReaderTtsStartTag] ui localToggle bookId=${book.id} page=$currentPageIndex mode=${settings.readingMode}")
                                            startReadAloudFromPage()
                                        }
                                    }
                                    SharedMobileEpubLocalTtsState.SPEAKING -> localTts.pause()
                                    SharedMobileEpubLocalTtsState.PAUSED -> localTts.resume()
                                }
                            },
                            cloudTtsState = cloudTtsState,
                            cloudTtsAvailable = cloudTtsAvailable,
                            readAloudAvailability = sharedReaderTtsAvailability(nowListening),
                            onCloudTtsToggle = ::toggleCloudTts,
                            onLocalTtsStop = {
                            cancelTtsPlanning(); localTts.stop()
                        },
                            onCloudTtsStop = cloudTts?.let { controller -> { cancelTtsPlanning(); controller.stop() } } ?: {},
                        )
                        // Perception lines: drawn above the page but below the chrome, and with no
                        // pointer input, so scroll, tap, selection and long-press lookup still reach
                        // the WebView underneath.
                        SharedPerceptionLinesOverlay(
                            settings = perceptionLines,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    }
                }
                // Shared with the TTS overlay above: home-indicator inset the
                // bottom chrome (and the cards floating over it) must clear.
                val epubEffectiveBottomInset = if (!navigationUiHidden) {
                    WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
                } else {
                    0.dp
                }
                // The bottom stack, derived once. The jump bar and the narration card are both
                // overlays floating over the same chrome, so each needs the others' heights, and
                // computing them in two places is how they came to overlap: the card was placed
                // before the jump bar was, so the jump bar painted over its lower edge.
                val epubBottomChromePadding = sharedMobileEpubBottomChromePadding(epubEffectiveBottomInset)
                val epubJumpVisible = showChrome && !showSearch && jumpHistory.hasJumpTargets
                val epubPageInfoBottomVisible = pageInfoVisible &&
                    settings.pageInfoPosition == PageInfoPosition.BOTTOM
                // PageInfo lives in the bottom Column directly above the
                // toolbar, so overlays must clear it to avoid overlap.
                val epubPageInfoReserve = if (epubPageInfoBottomVisible) {
                    pageInfoBarContentHeight
                } else {
                    0.dp
                }
                // Android parity (EpubReaderScreen TTS overlay): session AND chrome
                // gate, slide+fade with the shared 200ms spec, and bottom
                // padding above the toolbar (inset + 45dp bar + 16dp gap) so
                // the card never overlaps the bottom bar. The old fixed
                // -52dp offset ignored the home-indicator inset.
                val epubTtsBottomPadding = rememberAnimatedDpState(
                    targetValue = if (showChrome) {
                        epubEffectiveBottomInset + SharedReaderEpubBottomBarHeight + 16.dp
                    } else {
                        32.dp
                    },
                    durationMillis = motionPolicy.durationMillis(200),
                )
                // The narration card's own lift. It shares the read-aloud overlay's numbers, which
                // reserve for the toolbar alone, but it is taller and has to clear the jump bar and
                // a bottom page info bar as well — so it gets the whole stack rather than a guess.
                val epubNarrationBottomPadding = rememberAnimatedDpState(
                    targetValue = sharedMobileEpubMediaOverlayBottomPadding(
                        bottomChromePadding = epubBottomChromePadding,
                        pageInfoReserve = epubPageInfoReserve,
                        jumpBarVisible = epubJumpVisible,
                        chromeVisible = showChrome
                    ),
                    durationMillis = motionPolicy.durationMillis(200),
                )
                val epubTtsAlignBias by animateFloatAsState(
                    targetValue = readerTtsOverlayAlignmentBias(ttsOverlaySize),
                    animationSpec = tween(motionPolicy.durationMillis(200)),
                    label = "EpubTtsAlignBias"
                )
                AnimatedVisibility(
                    visible = localTts.isSessionActive && showChrome,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier.align(BiasAlignment(epubTtsAlignBias, 1f))
                ) {
                    SharedMobileEpubTtsControls(
                        tts = localTts,
                        onLocate = {
                            detachedTtsChunkIndex = null
                            activeTtsChunk?.let { navigate(it.toLocator(), detachFromTts = false) }
                        },
                        onOpenSettings = { showTtsSettingsSheet = true },
                        overlaySize = ttsOverlaySize,
                        onOverlaySizeChange = {
                            ttsOverlaySize = it
                            onTtsOverlaySizePreferenceChange(it)
                        },
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .animatedPadding(bottom = epubTtsBottomPadding)
                    )
                }
                AnimatedVisibility(
                    visible = cloudTts != null &&
                        (cloudTtsState.isLoading || cloudTtsState.isPlaying || cloudTtsState.isPaused) &&
                        showChrome,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier.align(BiasAlignment(epubTtsAlignBias, 1f))
                ) {
                    val activeCloudTts = cloudTts
                    if (activeCloudTts != null) {
                        SharedMobileEpubCloudTtsControls(
                            tts = activeCloudTts,
                            onLocate = {
                                detachedTtsChunkIndex = null
                                activeCloudTtsChunk?.let { navigate(it.toLocator(), detachFromTts = false) }
                            },
                            overlaySize = ttsOverlaySize,
                            onOverlaySizeChange = {
                                ttsOverlaySize = it
                                onTtsOverlaySizePreferenceChange(it)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .animatedPadding(bottom = epubTtsBottomPadding),
                            credits = aiCredits,
                            walletMicros = walletMicros,
                            walletMigrated = walletMigrated,
                            // Persist into the reader's own TTS settings so the next session and
                            // the device engine start at the same speed/pitch (the device engine
                            // is idle whenever the cloud one plays, so this only stores them).
                            onSpeechParametersPersist = localTts::setSpeechParameters,
                        )
                    }
                }
                // The narration bar. Android parity (EpubReaderScreen.kt:5901): bottom-aligned,
                // chrome-gated, the same composable on both platforms so the two cannot drift, and
                // lifted clear of the jump bar and a bottom page info bar.
                AnimatedVisibility(
                    visible = mediaOverlayPlaybackState.hasBook && showChrome,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier
                        .align(BiasAlignment(1f, 1f))
                        .animatedPadding(bottom = epubNarrationBottomPadding)
                        .padding(horizontal = 16.dp)
                ) {
                    val session = mediaOverlaySession
                    val clipCount = session?.clipCount ?: 0
                    val clipIndex = mediaOverlayPlaybackState.clipIndex
                    SharedMobileEpubMediaOverlayBar(
                        title = loadedBook?.mediaOverlays?.narrator
                            ?.takeIf { it.isNotBlank() }
                            ?: readerString("media_overlay_title", "Narration"),
                        subtitle = listOfNotNull(
                            loadedBook?.mediaOverlays?.narrator?.takeIf { it.isNotBlank() },
                            if (clipCount > 0) "${clipIndex + 1} / $clipCount" else null
                        ).joinToString(" · "),
                        isPlaying = mediaOverlayPlaybackState.isPlaying,
                        isLoading = mediaOverlayPlaybackState.isLoading,
                        speed = mediaOverlayPlaybackState.speed,
                        canSkipPrevious = clipIndex > 0,
                        canSkipNext = clipCount > 0 && clipIndex < clipCount - 1,
                        onTogglePlayPause = { session?.togglePlayPause() },
                        onPreviousClip = { session?.previousClip() },
                        onNextClip = { session?.nextClip() },
                        onSpeedSelected = { session?.setSpeed(it) },
                        onStop = {
                            session?.stop()
                            onMediaOverlayStopped()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // The in-reader listen transport. It follows the chrome, and it also shows
                // itself for a few seconds on entry: a reader who opens a book while an
                // audiobook is playing needs to see that the audio survived the navigation.
                val epubListenBottomPadding = rememberAnimatedDpState(
                    targetValue = if (showChrome) {
                        epubEffectiveBottomInset + SharedReaderEpubBottomBarHeight + 16.dp
                    } else {
                        32.dp
                    },
                    durationMillis = motionPolicy.durationMillis(200),
                )
                SharedMobileNowListeningBarHost(
                    visible = showChrome || listenBarReveal,
                    state = nowListening,
                    onTogglePlayback = onNowListeningTogglePlayback,
                    onSkipBack = onNowListeningSkipBack,
                    onSkipForward = onNowListeningSkipForward,
                    onSkipChunkBack = onNowListeningSkipChunkBack,
                    onSkipChunkForward = onNowListeningSkipChunkForward,
                    onStop = onNowListeningStop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp)
                        .animatedPadding(bottom = epubListenBottomPadding),
                )

                // Android parity (EpubReaderScreen autoScrollPadding /
                // autoScrollAlignmentBias): the overlay clears the bottom
                // toolbar plus the home-indicator inset when the chrome is
                // visible and drops to 32.dp when it is hidden, hugging the
                // right edge while collapsed and centring when expanded. The
                // old fixed -52.dp/-12.dp offset ignored the inset, which is
                // why it overlapped the bottom bar on device.
                val epubAutoScrollBottomPadding = rememberAnimatedDpState(
                    targetValue = sharedMobileEpubAutoScrollBottomPadding(showChrome, epubEffectiveBottomInset),
                    durationMillis = motionPolicy.durationMillis(200),
                )
                val epubAutoScrollAlignBias by animateFloatAsState(
                    targetValue = sharedMobileAutoScrollAlignmentBias(autoScrollCollapsed),
                    animationSpec = tween(motionPolicy.durationMillis(200)),
                    label = "EpubAutoScrollAlign"
                )
                // Android parity: auto-scroll chrome slides+fades with the
                // shared 200ms spec instead of popping.
                AnimatedVisibility(
                    visible = autoScrollModeActive && settings.readingMode == ReaderReadingMode.VERTICAL,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier
                        .align(BiasAlignment(epubAutoScrollAlignBias, 1f))
                        .animatedPadding(bottom = epubAutoScrollBottomPadding)
                        .padding(horizontal = SharedMobileAutoScrollHorizontalPadding)
                ) {
                    SharedMobileAutoScrollControls(
                        readerMotionPolicy = motionPolicy,
                        isPlaying = autoScroll,
                        isTempPaused = autoScrollTemporarilyPaused,
                        speed = autoScrollProfile.speed,
                        minSpeed = autoScrollProfile.minSpeed,
                        maxSpeed = autoScrollProfile.maxSpeed,
                        isLocalMode = autoScrollIsLocal,
                        useSlider = autoScrollUseSlider,
                        isMusicianMode = autoScrollMusicianMode,
                        isCollapsed = autoScrollCollapsed,
                        onPlayPause = {
                            // Android parity (onPlayPauseToggle): pausing also
                            // clears the temporary pause so a resumed stroke can
                            // never stay stuck behind the spinner.
                            if (autoScroll) {
                                autoScroll = false
                                autoScrollTemporarilyPaused = false
                                autoScrollPauseRequestId++
                                autoScrollStoppedAtChapterEnd = false
                            } else {
                                val shouldAdvance = readerAutoScrollManualStartAdvancesChapter(
                                    atChapterEnd = autoScrollStoppedAtChapterEnd,
                                    currentChapterIndex = currentChapterIndex,
                                    chapterCount = loadedBook?.chapters?.size ?: 0,
                                )
                                autoScrollStoppedAtChapterEnd = false
                                if (shouldAdvance) navigateChapter(1)
                                autoScroll = true
                                autoScrollTemporarilyPaused = false
                            }
                        },
                        onSpeedChange = { requested ->
                            val next = autoScrollProfile.copy(speed = snapSharedMobileAutoScrollSpeed(requested)).sanitized()
                            autoScrollProfile = next
                            if (autoScrollIsLocal) {
                                autoScrollLocalProfile = next
                            } else {
                                onReaderAutoScrollProfileChange(next)
                            }
                        },
                        onMinSpeedChange = { requested ->
                            val next = autoScrollProfile.withMinSpeed(snapSharedMobileAutoScrollSpeed(requested))
                            autoScrollProfile = next
                            if (autoScrollIsLocal) autoScrollLocalProfile = next
                            else onReaderAutoScrollProfileChange(next)
                        },
                        onMaxSpeedChange = { requested ->
                            val next = autoScrollProfile.withMaxSpeed(snapSharedMobileAutoScrollSpeed(requested))
                            autoScrollProfile = next
                            if (autoScrollIsLocal) autoScrollLocalProfile = next
                            else onReaderAutoScrollProfileChange(next)
                        },
                        onInputModeToggle = {
                            autoScrollUseSlider = !autoScrollUseSlider
                            onAutoScrollUseSliderPreferenceChange(autoScrollUseSlider)
                        },
                        onMusicianModeToggle = {
                            autoScrollMusicianMode = !autoScrollMusicianMode
                            onAutoScrollMusicianModePreferenceChange(autoScrollMusicianMode)
                            if (autoScrollMusicianMode) showChrome = false
                        },
                        onCollapseChange = { autoScrollCollapsed = it },
                        chapterAdvance = if (useNativeVerticalRenderer) {
                            null
                        } else {
                            SharedMobileAutoScrollChapterAdvance(
                                enabled = autoScrollAdvanceChapters,
                                onEnabledChange = { enabled ->
                                    autoScrollAdvanceChapters = enabled
                                    onAutoScrollAdvanceChaptersPreferenceChange(enabled)
                                }
                            )
                        },
                        onScrollToTop = {
                            if (useNativeVerticalRenderer && settings.readingMode == ReaderReadingMode.VERTICAL) {
                                temporarilyPauseAutoScroll(1_000L)
                                scope.launch {
                                    nativeVerticalScrollController.scrollToChapterStart(currentChapterIndex)
                                }
                            } else {
                                scrollWebViewToTop()
                            }
                        },
                        onLocalModeChange = { useLocal ->
                            if (useLocal != autoScrollIsLocal) {
                                if (useLocal) {
                                    val local = autoScrollLocalProfile ?: autoScrollProfile
                                    autoScrollLocalProfile = local
                                    autoScrollProfile = local
                                } else {
                                    autoScrollLocalProfile = autoScrollProfile
                                    autoScrollProfile = readerAutoScrollProfile.sanitized()
                                }
                                autoScrollIsLocal = useLocal
                            }
                        },
                        onClose = {
                            autoScroll = false
                            autoScrollModeActive = false
                            autoScrollTemporarilyPaused = false
                            autoScrollStoppedAtChapterEnd = false
                            // Android parity (AutoScrollControls onClose):
                            // closing the overlay restores the chrome.
                            showChrome = true
                        },
                    )
                }
                if (autoScrollModeActive && autoScrollMusicianMode && settings.readingMode == ReaderReadingMode.VERTICAL) {
                    SharedMobileEpubMusicianOverlay(
                        onGesture = { isRight, isLongPress ->
                            performMusicianGesture(planReaderMusicianGesture(isRight, isLongPress))
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                val canPullDirection = (pullDirection == "previous" && currentChapterIndex > 0) ||
                    (pullDirection == "next" && currentChapterIndex < (loadedBook?.chapters?.lastIndex ?: -1))
                if (pullProgress > 0.05f && settings.pullToTurnEnabled && canPullDirection) {
                    // The indicator must clear the same stack it overlays: the
                    // top one sits below the status bar, the top toolbar (55.dp
                    // like the TOP PageInfo offset above), and the TOP PageInfo
                    // bar when visible; the bottom one sits above the toolbar +
                    // safe inset and the BOTTOM PageInfo bar when visible.
                    val pullIsPrevious = pullDirection == "previous"
                    val pullTopReserve = (if (showChrome) 55.dp else 0.dp) +
                        (if (pageInfoVisible && settings.pageInfoPosition == PageInfoPosition.TOP) {
                            pageInfoBarContentHeight
                        } else {
                            0.dp
                        })
                    val pullBottomReserve = (if (showChrome) {
                        sharedMobileEpubBottomChromePadding(epubEffectiveBottomInset)
                    } else {
                        0.dp
                    }) +
                        (if (pageInfoVisible && settings.pageInfoPosition == PageInfoPosition.BOTTOM) {
                            pageInfoBarContentHeight
                        } else {
                            0.dp
                        })
                    val pullReleaseLabel = if (pullIsPrevious) {
                        readerString("release_for_previous_chapter", "Release for Previous Chapter")
                    } else {
                        readerString("release_for_next_chapter", "Release for Next Chapter")
                    }
                    SharedMobileEpubChapterChangeIndicator(
                        direction = pullDirection.orEmpty(),
                        progress = pullProgress,
                        releaseLabel = pullReleaseLabel,
                        modifier = Modifier
                            .align(if (pullIsPrevious) Alignment.TopCenter else Alignment.BottomCenter)
                            .then(
                                if (pullIsPrevious) {
                                    if (!systemUiHidden) {
                                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                                    } else {
                                        Modifier
                                    }
                                } else {
                                    if (!navigationUiHidden) {
                                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                    } else {
                                        Modifier
                                    }
                                }
                            )
                            .padding(
                                top = if (pullIsPrevious) 8.dp + pullTopReserve else 0.dp,
                                bottom = if (pullIsPrevious) 0.dp else 8.dp + pullBottomReserve
                            )
                    )
                }
                // Android parity (EpubReaderScreen effectiveTopPadding): the search
                // bar replaces the top toolbar below the status bar, never under
                // it. The normal top bar above pads for safeDrawing Top when
                // system bars are visible; the full-screen search overlay is a
                // direct child of the outer box so it needs the same inset.
                AnimatedVisibility(
                    visible = showSearch && loadedBook != null,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { -it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { -it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (!systemUiHidden) {
                                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    if (showSearch && loadedBook != null) {
                        SharedMobileEpubSearchOverlay(
                        query = searchQuery,
                        onQueryChange = {
                            searchQuery = it
                            searchRequestId++
                            // The user took over before the auto-step landed:
                            // drop the pending deep-link so it can neither
                            // navigate over their keystrokes nor suppress
                            // focus for the rest of the session.
                            if (!librarySearchAutoStepDone && librarySearchLink != null &&
                                it.trim() != librarySearchLink.query.trim()
                            ) {
                                librarySearchAutoStepDone = true
                                onLibrarySearchDeepLinkConsumed()
                            }
                        },
                        onForceSearch = {
                            immediateSearchRequestId = searchRequestId + 1L
                            searchRequestId++
                        },
                        results = searchResults,
                        isSearching = isSearchInProgress,
                        showResults = showSearchResultsPanel,
                        onShowResultsChange = { showSearchResultsPanel = it },
                        onResultClick = { result ->
                            searchResultIndex = searchResults.indexOf(result)
                            navigateSearchResult(result)
                        },
                        onDismiss = {
                            showSearch = false
                            showSearchResultsPanel = true
                            searchQuery = ""
                            searchResults = emptyList()
                            searchResultIndex = -1
                            searchRequestId++
                            if (!librarySearchAutoStepDone && librarySearchLink != null) {
                                librarySearchAutoStepDone = true
                                onLibrarySearchDeepLinkConsumed()
                            }
                        },
                        // Deep-link opens land with the query pre-loaded; no
                        // unprompted keyboard (manual opens keep autofocus).
                        autoFocus = librarySearchLink == null,
                        modifier = Modifier.fillMaxSize()
                    )
                    }
                }
                // Android parity (collapsed search navigator): fades with the
                // shared 200ms spec instead of popping. Padded below the status
                // bar like the top toolbar so it never draws under it.
                AnimatedVisibility(
                    visible = (!showSearch || !showSearchResultsPanel) && searchResultIndex >= 0 && searchResults.isNotEmpty(),
                    enter = fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .then(
                            if (!systemUiHidden) {
                                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    if ((!showSearch || !showSearchResultsPanel) && searchResultIndex >= 0 && searchResults.isNotEmpty()) {
                        SharedMobileEpubSearchNavigation(
                        current = searchResultIndex,
                        total = searchResults.size,
                        onPrevious = {
                            searchResultIndex = (searchResultIndex - 1).coerceAtLeast(0)
                            navigateSearchResult(searchResults[searchResultIndex])
                        },
                        onNext = {
                            searchResultIndex = (searchResultIndex + 1).coerceAtMost(searchResults.lastIndex)
                            navigateSearchResult(searchResults[searchResultIndex])
                        },
                        modifier = Modifier.padding(top = 64.dp)
                    )
                    }
                }
                // Android parity (EpubReaderScreen bottom stacking): toolbar
                // (45.dp) at the screen bottom, jump bar (40.dp) directly above
                // it, slider above the jump bar. Fixed 52/60.dp offsets ignored
                // the home-indicator inset and overlapped when both bars showed,
                // so derive the stack from the toolbar + safe inset like the
                // benchmark (bottomPadding + 45.dp + jump). The stack itself —
                // chrome padding, jump visibility, page info reserve — is derived
                // once above, so the narration card and this bar cannot disagree.
                // Preserve the existing TTS/auto-scroll lift so the jump bar
                // still clears the floating TTS controls.
                val epubTtsLift = if (localTts.isSessionActive || autoScrollModeActive) 68.dp else 0.dp
                val epubJumpBottomPadding = sharedMobileEpubJumpBottomPadding(
                    epubBottomChromePadding,
                    epubPageInfoReserve,
                    epubTtsLift
                )
                val epubSliderBottomPadding = sharedMobileEpubSliderBottomPadding(epubJumpBottomPadding, epubJumpVisible)
                // Android parity (EpubJumpHistoryBar): slides+fades with the
                // shared 200ms spec instead of popping.
                AnimatedVisibility(
                    visible = epubJumpVisible,
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    if (
                        showChrome &&
                        !showSearch &&
                        jumpHistory.hasJumpTargets
                    ) {
                        SharedMobileEpubJumpHistoryBar(
                        backLabel = jumpHistory.backLocator?.mobileEpubJumpLabel(loadedBook),
                        forwardLabel = jumpHistory.forwardLocator?.mobileEpubJumpLabel(loadedBook),
                        onBack = ::goBackInJumpHistory,
                        onForward = ::goForwardInJumpHistory,
                        onClear = { jumpHistory = jumpHistory.clear() },
                        modifier = Modifier
                            .padding(bottom = epubJumpBottomPadding)
                    )
                    }
                }
                // Android parity (EpubReaderPageSlider): slides+fades with the
                // shared 200ms spec, with prev/next steppers and a scrub bubble.
                AnimatedVisibility(
                    visible = showChrome && showSlider && !showSearch && pages.isNotEmpty(),
                    enter = slideInVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeIn(animationSpec = tween(motionPolicy.durationMillis(200))),
                    exit = slideOutVertically(animationSpec = tween(motionPolicy.durationMillis(200))) { it } + fadeOut(animationSpec = tween(motionPolicy.durationMillis(200))),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    if (showChrome && showSlider && !showSearch && pages.isNotEmpty()) {
                        val sliderChrome = sharedReaderSliderChromeColors(
                            pageBackground = settings.readerBackgroundColor(),
                            pageText = settings.readerTextColor(),
                            themePrimary = MaterialTheme.colorScheme.primary,
                        )
                        SharedMobileEpubSlider(
                            pageIndex = currentPageIndex,
                            pageCount = pageCount,
                            isTwoPageSpread = settings.isTwoPageSpreadEnabled(),
                            activeColor = sliderChrome.activeTrackColor,
                            inactiveColor = sliderChrome.inactiveTrackColor,
                            contentColor = sliderChrome.contentColor,
                            onPageSelected = { index ->
                                sliderScrubPage = null
                                pages.getOrNull(index)?.let {
                                    recordJumpAndNavigate(it.toMobileEpubLocator(loadedBook))
                                }
                            },
                            onScrubPositionChange = { sliderScrubPage = it },
                            modifier = Modifier
                                .padding(bottom = epubSliderBottomPadding)
                        )
                    }
                }
                // Android parity (EpubReaderControls.PageScrubbingAnimation): centred readout
                // while fast-scrubbing, showing the scrubbed page number ("Page 5 of 120") —
                // the benchmark never showed the spread range here.
                sliderScrubPage?.let { scrubPage ->
                    SharedMobileEpubScrubBubble(
                        label = readerString(
                            "page_of_format",
                            "Page %1\$s of %2\$d",
                            (scrubPage + 1).coerceIn(1, pageCount.coerceAtLeast(1)),
                            pageCount
                        ),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
    }

    if (showNewTabSheet) {
        ModalBottomSheet(onDismissRequest = { showNewTabSheet = false }) {
            val openIds = textTabs.mapTo(mutableSetOf()) { it.id }
            val displayNameMode = LocalUsePdfFileNameAsDisplayName.current
            val candidates = remember(newTextTabCandidates, openIds, displayNameMode) {
                newTextTabCandidates
                    .filter { it.id !in openIds && !it.id.isDerivedReflowBookId() }
                    .sortedByDescending { it.timestamp }
                    .map { candidate ->
                        SharedReaderNewTabCandidate(
                            bookId = candidate.id,
                            title = candidate.cardTitle(displayNameMode),
                            subtitle = candidate.author,
                        )
                    }
            }
            SharedReaderNewTabSheetContent(
                title = readerString("title_add_book_to_tab", "Add book to tab"),
                emptyMessage = readerString("msg_no_other_books_found", "No other books found"),
                candidates = candidates,
                onPick = { bookId ->
                    showNewTabSheet = false
                    newTextTabCandidates.firstOrNull { it.id == bookId }?.let { target ->
                        // Opening a new tab leaves this book in the set: its position must be the
                        // one the user left it at, not the last debounced snapshot.
                        currentReaderSnapshot()?.let(onReaderStateChange)
                        onNewTextTabPicked(target)
                    }
                },
            )
        }
    }

    if (showFormatSheet) {
        SharedMobileEpubFormatSheet(
            settings = settings,
            isLocalMode = isLocalFormatMode,
            customFonts = customFonts,
            onImportFont = onImportFont,
            onLocalModeChange = { useLocal ->
                if (useLocal != isLocalFormatMode) {
                    if (useLocal) {
                        val local = localFormatSettings ?: settings
                        localFormatSettings = local
                        settings = settings.withReaderFormatFrom(local)
                    } else {
                        localFormatSettings = settings
                        settings = settings.withReaderFormatFrom(migratedReaderDefaults)
                    }
                    isLocalFormatMode = useLocal
                }
            },
            onSettingsChange = {
                val next = it
                // Android benchmark (EpubReaderScreen.kt:5512-5516): warn when
                // Justify is picked while paginated (selection/highlight limits).
                if (settings.textAlign != SharedReaderTextAlign.JUSTIFY &&
                    next.textAlign == SharedReaderTextAlign.JUSTIFY &&
                    next.readingMode == ReaderReadingMode.PAGINATED
                ) {
                    showJustifyWarningDialog = true
                }
                settings = next
                if (isLocalFormatMode) {
                    localFormatSettings = next
                } else {
                    onReaderDefaultSettingsChange(migratedReaderDefaults.withReaderFormatFrom(next))
                }
            },
            onDismiss = { showFormatSheet = false }
        )
    }
    if (showJustifyWarningDialog) {
        AlertDialog(
            onDismissRequest = { showJustifyWarningDialog = false },
            title = { Text(readerString("dialog_justified_text_limitation", "Justified Text Limitation")) },
            text = {
                Text(
                    readerString(
                        "dialog_justified_text_limitation_desc",
                        "Using Justified alignment in Paginated Mode may cause text selection and highlights to be inaccurate due to layout limitations."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { showJustifyWarningDialog = false }) {
                    Text(readerString("action_i_understand", "I Understand"))
                }
            }
        )
    }
    if (showThemeSheet) {
        SharedMobileEpubThemeSheet(
            settings = settings,
            customReaderThemes = customReaderThemes,
            onCustomReaderThemesChange = onCustomReaderThemesChange,
            onSettingsChange = { next ->
                settings = next
                if (isLocalThemeMode) {
                    localThemeSettings = next
                } else {
                    onReaderDefaultSettingsChange(migratedReaderDefaults.withReaderThemeFrom(next))
                }
            },
            onDismiss = { showThemeSheet = false },
            isLocalMode = isLocalThemeMode,
            onLocalModeChange = { useLocal ->
                if (useLocal != isLocalThemeMode) {
                    if (useLocal) {
                        val local = localThemeSettings ?: settings
                        localThemeSettings = local
                        settings = settings.withReaderThemeFrom(local)
                    } else {
                        localThemeSettings = settings
                        settings = settings.withReaderThemeFrom(migratedReaderDefaults)
                    }
                    isLocalThemeMode = useLocal
                }
            }
        )
    }
    if (showVisualOptionsSheet) {
        SharedMobileEpubVisualOptionsSheet(
            settings = settings,
            onSettingsChange = {
                settings = it
                onReaderDefaultSettingsChange(it)
            },
            onDismiss = { showVisualOptionsSheet = false }
        )
    }
    if (showCustomizeToolsSheet) {
        SharedMobileEpubToolbarCustomizationSheet(
            toolbarPreferences = sanitizedToolbarPreferences,
            onToolbarPreferencesChange = onReaderToolbarPreferencesChange,
            onDismiss = { showCustomizeToolsSheet = false }
        )
    }
    if (showScreenOrientationSheet) {
        SharedMobileReaderScreenOrientationSheet(
            selectedMode = readerScreenOrientationMode,
            onModeSelected = onReaderScreenOrientationModeChange,
            onDismiss = { showScreenOrientationSheet = false }
        )
    }
    if (showBrightnessSheet) {
        SharedMobileReaderBrightnessSheet(
            brightness = readerBrightness,
            rememberedCustomBrightness = readerCustomBrightness,
            onBrightnessChange = onReaderBrightnessChange,
            onDismiss = { showBrightnessSheet = false },
        )
    }
    if (showPerceptionLinesSheet) {
        SharedPerceptionLinesSheet(
            settings = perceptionLines,
            onSettingsChange = updatePerceptionLines,
            onDismiss = { showPerceptionLinesSheet = false },
        )
    }
    if (showTtsReplacementsSheet) {
        ModalBottomSheet(onDismissRequest = { showTtsReplacementsSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)
            ) {
                SharedReaderTtsReplacementControls(
                    preferences = readerTtsReplacementPreferences,
                    bookId = book.id,
                    onPreferencesChange = onReaderTtsReplacementPreferencesChange
                )
            }
        }
    }
    // Android parity (AiDefinitionPopup vs AiHubBottomSheet): define
    // results get the word-headline sheet with TTS/Copy/external lookup;
    // summary/recap render inline in the hub while it is open, with this
    // generic sheet only as the hub-dismissed fallback.
    if (readerExtrasState.aiResult.hasContent && !showAiHub) {
        val aiResult = readerExtrasState.aiResult
        if (aiResult.title == ReaderAiFeature.DEFINE.displayName) {
            SharedMobileAiDefinitionSheet(
                word = aiResult.queryText,
                result = aiResult,
                isMainTtsActive = localTts.isSessionActive,
                onOpenExternalDictionary = { word ->
                    openSharedMobileEpubLookup(ReaderExternalLookupAction.DICTIONARY, word)
                },
                onDismiss = { pendingSummarySave = null; onAiResultDismiss() },
            )
        } else {
            SharedMobileAiTextResultSheet(
                result = aiResult,
                isMainTtsActive = localTts.isSessionActive,
                ttsBookTitle = book.displayName,
                onDismiss = { pendingSummarySave = null; onAiResultDismiss() },
                walletMigrated = walletMigrated,
            )
        }
    }
    if (showAiHub) {
        val hubBook = loadedBook
        val hubChapterIndex = currentChapterIndex
        val hubChapterTitle = hubBook?.chapters?.getOrNull(hubChapterIndex)?.title?.takeIf { it.isNotBlank() }
            ?: "Chapter ${hubChapterIndex + 1}"
        val hubBookTitle = hubBook?.title?.takeIf { it.isNotBlank() } ?: book.displayName
        val hubCacheEntries = remember(book.id, aiCacheRevision) {
            summaryCache?.getAllSummaries(hubBookTitle).orEmpty()
        }
        SharedMobileAiHubSheet(
            sectionTitle = hubChapterTitle,
            bookTitle = hubBookTitle,
            cachedSummary = hubCacheEntries.firstOrNull { it.sectionIndex == hubChapterIndex },
            cacheEntries = hubCacheEntries,
            showCacheTab = summaryCache != null,
            credits = aiCredits,
            walletMicros = walletMicros,
            walletMigrated = walletMigrated,
            aiResult = readerExtrasState.aiResult,
            isMainTtsActive = localTts.isSessionActive,
            onGenerateSummary = {
                hubBook?.chapters?.getOrNull(hubChapterIndex)?.plainText
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        pendingSummarySave = Triple(hubBookTitle, hubChapterIndex, hubChapterTitle)
                        onAiAction(ReaderAiFeature.SUMMARIZE, it.take(24_000))
                    }
            },
            onGenerateRecap = {
                hubBook?.let { epub ->
                    val pastSections = epub.chapters.take(hubChapterIndex).mapIndexed { index, chapter ->
                        ReaderRecapSection(
                            title = chapter.title.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}",
                            text = chapter.plainText,
                        )
                    }
                    // Android parity (runRecap charsScrolled): the current
                    // chapter slices at the reading position instead of
                    // leaking post-position text into the recap. Falls back
                    // to the full chapter when the locator is stale or blank.
                    val currentChapterText = epub.chapters.getOrNull(hubChapterIndex)?.plainText.orEmpty()
                    val positionOffset = currentLocator
                        ?.takeIf { it.chapterIndex == hubChapterIndex }
                        ?.let { it.charOffset ?: it.startOffset }
                        ?.coerceIn(0, currentChapterText.length)
                    val currentText = positionOffset
                        ?.let { currentChapterText.take(it).ifBlank { currentChapterText } }
                        ?: currentChapterText
                    val chainedRecap = onAiRecapAction
                    if (chainedRecap != null) {
                        chainedRecap(
                            ReaderRecapRequest(
                                bookTitle = hubBookTitle,
                                sectionIndex = hubChapterIndex,
                                pastSections = pastSections,
                                currentText = currentText,
                                currentTitle = hubChapterTitle,
                                summaryCache = summaryCache,
                            )
                        )
                    } else if (currentText.isNotBlank() || pastSections.any { it.text.isNotBlank() }) {
                        onAiAction(
                            ReaderAiFeature.RECAP,
                            (pastSections.map { it.text } + currentText).joinToString("\n\n").take(24_000),
                        )
                    }
                }
            },
            onClearAiResult = { pendingSummarySave = null; onAiResultDismiss() },
            onDeleteCached = { entry ->
                summaryCache?.deleteSummary(entry.bookTitle, entry.sectionIndex)
                aiCacheRevision++
            },
            onClearCache = {
                summaryCache?.clearBookCache(hubBookTitle)
                aiCacheRevision++
            },
            onDismiss = { showAiHub = false },
        )
    }
    LaunchedEffect(readerExtrasState.aiResult) {
        val pending = pendingSummarySave ?: return@LaunchedEffect
        val result = readerExtrasState.aiResult
        if (result.isLoading) return@LaunchedEffect
        pendingSummarySave = null
        if (result.errorMessage == null &&
            result.text.isNotBlank() &&
            result.title == ReaderAiFeature.SUMMARIZE.displayName
        ) {
            summaryCache?.saveSummary(pending.first, pending.second, pending.third, result.text)
            aiCacheRevision++
        }
    }
    // Android parity (executeRecapLogic cache backfill): chained recaps save
    // past-chapter summaries into the shared cache, so refresh the hub's
    // cache view when a recap finishes.
    LaunchedEffect(readerExtrasState.aiResult.isLoading, readerExtrasState.aiResult.title) {
        val result = readerExtrasState.aiResult
        if (!result.isLoading && result.title == ReaderAiFeature.RECAP.displayName) {
            aiCacheRevision++
        }
    }
    if (showTtsSettingsSheet) {
        SharedMobileReaderTtsSettingsSheet(
            tts = localTts,
            onDismiss = { showTtsSettingsSheet = false },
            cloudTts = cloudTts,
            cloudTtsModeEnabled = cloudTtsModeEnabled,
            onCloudTtsModeChange = onCloudTtsModeChange,
            cloudTtsVoiceId = cloudTtsVoiceId,
            onCloudTtsVoiceChange = onCloudTtsVoiceChange,
            onClearCloudTtsCache = onClearCloudTtsCache,
            fishVoices = cloudFishVoices,
            expectFishVoices = expectCloudFishVoices,
            fishVoicesLoading = cloudFishVoicesLoading,
            favoriteCloudVoiceIds = favoriteCloudVoiceIds,
            onToggleFavoriteCloudVoice = onToggleFavoriteCloudVoice,
            cloudVoiceLanguage = cloudVoiceLanguage,
            onCloudVoiceLanguageChange = onCloudVoiceLanguageChange,
            onClearCloudVoiceSamples = onClearCloudVoiceSamples,
        )
    }
    if (showBookReplacementsSheet) {
        ModalBottomSheet(onDismissRequest = { showBookReplacementsSheet = false }) {
            SharedMobileEpubBookReplacementControls(
                preferences = readerBookReplacementPreferences,
                bookId = book.id,
                onPreferencesChange = onReaderBookReplacementPreferencesChange,
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 32.dp)
            )
        }
    }
    if (showHighlightPaletteManager) {
        SharedReaderHighlightPaletteDialog(
            palette = readerHighlightPalette,
            onDismiss = { showHighlightPaletteManager = false },
            onSave = { palette ->
                onReaderHighlightPaletteChange(palette)
                showHighlightPaletteManager = false
            }
        )
    }
    if (showFileInfo) {
        SharedBookInfoDialog(
            book = book,
            knownTags = knownTags,
            formattedAddedDate = formatSharedMobileBookInfoDateTime(book.timestamp),
            formattedModifiedDate = book.fileContentModifiedTimestamp
                .takeIf { it > 0L }
                ?.let(::formatSharedMobileBookInfoDateTime),
            displayLocation = mobileBookInfoDisplayLocation(
                book,
                opdsLabel = readerString("source_opds", "Source: OPDS Stream"),
                inAppLabel = readerString("source_in_app", "In-App Storage"),
            ),
            // Android benchmark: the reader's book info shows tag chips and opens
            // the tri-state tag sheet instead of a comma-separated text field.
            editLibraryTags = false,
            tagChipsContent = book.tags.takeIf { it.isNotEmpty() }?.let { tags ->
                { SharedMobileBookTagChipsRow(tags = tags) }
            },
            onOpenTags = onOpenTags?.let { open ->
                {
                    showFileInfo = false
                    open(book)
                }
            },
            onDismiss = { showFileInfo = false },
            onSave = { updated ->
                onBookInfoChange(updated)
                showFileInfo = false
            },
            onRestore = { restored ->
                onBookInfoChange(restored)
                showFileInfo = false
            },
        )
    }
    editingHighlight?.let { highlight ->
        fun update(updated: UserHighlight) {
            highlights = highlights.map { current ->
                if (current.id == updated.id) updated else current
            }
            editingHighlight = updated
        }
        val onLookup: (ReaderExternalLookupAction) -> Unit = { action ->
            openSharedMobileEpubLookup(action, highlight.text)
        }
        // Android benchmark layout (EpubReaderAnnotations.kt AnnotationBottomSheet): style row,
        // palette row, quoted snippet with its accent bar, tool row, note field, delete/save. The
        // reader theme supplies the sheet's colours, as Android's `effectiveBg`/`effectiveText` do.
        SharedMobileEpubAnnotationSheet(
            highlight = highlight,
            palette = readerHighlightPalette,
            effectiveBg = settings.readerBackgroundColor(),
            effectiveText = settings.readerTextColor(),
            onColorChange = { argb -> update(highlight.recoloredTo(argb)) },
            onStyleChange = { style -> update(highlight.copy(style = style)) },
            onCopy = { copyToClipboard(highlight.text) },
            onSpeak = { speakSelectedText(highlight.text, highlight.locator) },
            onDictionary = { onLookup(ReaderExternalLookupAction.DICTIONARY) },
            onTranslate = { onLookup(ReaderExternalLookupAction.TRANSLATE) },
            onSearch = { onLookup(ReaderExternalLookupAction.SEARCH) },
            onOpenPaletteManager = { showHighlightPaletteManager = true },
            onDismiss = { editingHighlight = null },
            onSave = { note ->
                // Persist only: the sheet autosaves the draft through this callback and closes
                // itself, so clearing `editingHighlight` here would dismiss the editor mid-typing.
                update(highlight.copy(note = note.trim().takeIf { it.isNotBlank() }))
            },
            onDelete = { confirmDeleteHighlight = highlight }
        )
    }
    confirmDeleteHighlight?.let { target ->
        SharedMobileEpubHighlightDeleteDialog(
            onConfirm = {
                highlights = highlights.filterNot { it.id == target.id }
                confirmDeleteHighlight = null
                editingHighlight = null
            },
            onDismiss = { confirmDeleteHighlight = null }
        )
    }
}
