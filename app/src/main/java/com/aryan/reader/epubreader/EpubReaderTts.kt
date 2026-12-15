/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.epubreader

import android.content.Context
import android.net.Uri
import android.os.Build
import timber.log.Timber
import android.webkit.WebView
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import com.aryan.reader.RenderMode
import com.aryan.reader.epub.EpubChapter
import com.aryan.reader.paginatedreader.BookPaginator
import com.aryan.reader.paginatedreader.EpubPageSpread
import com.aryan.reader.paginatedreader.IPaginator
import com.aryan.reader.shared.ReaderTtsReplacementPreferences
import com.aryan.reader.shared.ReaderTtsChainDecision
import com.aryan.reader.shared.decideReaderTtsChain
import com.aryan.reader.tts.TtsController
import com.aryan.reader.tts.TtsPlaybackManager
import com.aryan.reader.tts.TtsPlaybackManager.TtsMode
import com.aryan.reader.withTtsReplacements
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private const val TTS_MODE_KEY = "tts_mode"

@Suppress("unused")
@OptIn(UnstableApi::class)
fun saveTtsMode(context: Context, mode: TtsMode) {
    val prefs = context.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit { putString(TTS_MODE_KEY, mode.name) }
}

/**
 * Helper to update the WebView auto-scroll state.
 */
fun updateAutoScrollJs(webView: WebView?, playing: Boolean, speed: Float) {
    if (playing) {
        val jsCommand = "javascript:window.autoScroll.start($speed);"
        webView?.evaluateJavascript(jsCommand, null)
    } else {
        webView?.evaluateJavascript("javascript:window.autoScroll.stop();", null)
    }
}

/**
 * Logic for triggering the actual TTS start based on the current mode.
 */
fun initiateTtsPlayback(
    renderMode: RenderMode,
    webView: WebView?,
    onPaginatedStart: () -> Unit
) {
    when (renderMode) {
        RenderMode.VERTICAL_SCROLL -> {
            Timber.d("Vertical: requesting text extraction via JS.")
            webView?.evaluateJavascript("javascript:TtsBridgeHelper.extractAndRelayText();", null)
        }
        RenderMode.PAGINATED -> {
            onPaginatedStart()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@OptIn(UnstableApi::class)
@Composable
fun TtsSessionObserver(
    ttsState: TtsPlaybackManager.TtsState,
    ttsController: TtsController,
    currentRenderMode: RenderMode,
    chapters: List<EpubChapter>,
    epubBookTitle: String,
    coverImagePath: String?,
    webViewRef: WebView?,
    loadedChunkCount: Int,
    totalChunksInChapter: Int,
    paginator: IPaginator?,
    pagerState: PagerState,
    ttsChapterIndex: Int?,
    onTtsChapterIndexChange: (Int?) -> Unit,
    onNavigateToChapter: (Int) -> Unit,
    onToggleTtsStartOnLoad: (Boolean) -> Unit,
    userStoppedTts: Boolean,
    scope: CoroutineScope,
    currentTtsMode: TtsMode,
    getAuthToken: suspend () -> String?,
    locatorConverter: com.aryan.reader.paginatedreader.LocatorConverter, // NEW
    epubBook: com.aryan.reader.epub.EpubBook, // NEW
    ttsReplacementPreferences: ReaderTtsReplacementPreferences,
    ttsReplacementBookId: String?,
    isTwoPageSpread: Boolean = false,
    totalBookPageCount: Int = 0
) {
    val currentRenderModeState = rememberUpdatedState(currentRenderMode)
    val loadedChunkCountState = rememberUpdatedState(loadedChunkCount)
    val totalChunksInChapterState = rememberUpdatedState(totalChunksInChapter)
    val ttsChapterIndexState = rememberUpdatedState(ttsChapterIndex)
    val userStoppedTtsState = rememberUpdatedState(userStoppedTts)
    val chaptersState = rememberUpdatedState(chapters)
    val webViewRefState = rememberUpdatedState(webViewRef)
    val paginatorState = rememberUpdatedState(paginator)
    val pagerStateState = rememberUpdatedState(pagerState)
    val onToggleTtsStartOnLoadState = rememberUpdatedState(onToggleTtsStartOnLoad)
    val onNavigateToChapterState = rememberUpdatedState(onNavigateToChapter)
    val onTtsChapterIndexChangeState = rememberUpdatedState(onTtsChapterIndexChange)
    val locatorConverterState = rememberUpdatedState(locatorConverter) // NEW
    val epubBookState = rememberUpdatedState(epubBook) // NEW
    val ttsReplacementPreferencesState = rememberUpdatedState(ttsReplacementPreferences)
    val ttsReplacementBookIdState = rememberUpdatedState(ttsReplacementBookId)
    val isTwoPageSpreadState = rememberUpdatedState(isTwoPageSpread)
    val totalBookPageCountState = rememberUpdatedState(totalBookPageCount)

    DisposableEffect(ttsController) {
        val job = scope.launch {
            var wasPlaying = false
            // Chapter completion is an event counter, not an edge on `sessionFinished`: the
            // counter survives the continuation start, so a coalesced or late state emission
            // (this collector sees a 150 ms-polled projection of the service state) can no
            // longer lose a hand-off and leave read-aloud silently stopped at a chapter change.
            var handledCompletionCount = ttsController.ttsState.value.completionCount

            ttsController.ttsState.collect { currentState ->
                val isPlaying = currentState.isPlaying
                val sessionFinished = currentState.sessionFinished
                val sessionEndedByStop = currentState.sessionEndedByStop
                val isReaderSource = currentState.playbackSource == "READER"
                val completionCount = currentState.completionCount

                // A fresh (non-continued) session restarts the count; follow it down so the
                // next completions of this session are still seen as new events.
                if (completionCount < handledCompletionCount) handledCompletionCount = completionCount

                if (isReaderSource) {
                    if (completionCount > handledCompletionCount) {
                        handledCompletionCount = completionCount
                        Timber.tag("TTS_CHAPTER_CHANGE_DIAG").i(
                            "TTS finished chapter naturally (completion=$completionCount). Checking for next content."
                        )

                        if (currentRenderModeState.value == RenderMode.VERTICAL_SCROLL) {
                            handleVerticalAutoAdvance(
                                webViewRef = webViewRefState.value,
                                loadedChunkCount = loadedChunkCountState.value,
                                totalChunksInChapter = totalChunksInChapterState.value,
                                // The UI chapter tracker is cleared when a chain attempt exhausts its
                                // retries; the service state still carries the chapter that just
                                // completed and must drive the next hand-off.
                                currentTtsChapterIndex = ttsChapterIndexState.value ?: currentState.chapterIndex,
                                onNavigateToNextChapter = { nextIndex ->
                                    onToggleTtsStartOnLoadState.value(false)
                                    onNavigateToChapterState.value(nextIndex)
                                },
                                onUpdateTtsChapter = onTtsChapterIndexChangeState.value,
                                onStopTts = { onTtsChapterIndexChangeState.value(null) },
                                chapters = chaptersState.value,
                                currentTtsMode = currentTtsMode,
                                epubBookTitle = epubBookTitle,
                                coverImagePath = coverImagePath,
                                getAuthToken = getAuthToken,
                                ttsController = ttsController,
                                scope = this,
                                locatorConverter = locatorConverterState.value,
                                epubBook = epubBookState.value,
                                ttsReplacementPreferences = ttsReplacementPreferencesState.value,
                                ttsReplacementBookId = ttsReplacementBookIdState.value
                            )
                        } else if (currentRenderModeState.value == RenderMode.PAGINATED) {
                            handlePaginatedAutoAdvance(
                                ttsController = ttsController,
                                paginator = paginatorState.value,
                                pagerState = pagerStateState.value,
                                chapters = chaptersState.value,
                                // See handleVerticalAutoAdvance: a cleared UI tracker must not stop
                                // later hand-offs while the service still knows the chapter.
                                currentTtsChapterIndex = ttsChapterIndexState.value ?: currentState.chapterIndex,
                                epubBookTitle = epubBookTitle,
                                coverImagePath = coverImagePath,
                                onUpdateTtsChapter = onTtsChapterIndexChangeState.value,
                                scope = this,
                                ttsMode = currentTtsMode,
                                getAuthToken = getAuthToken,
                                ttsReplacementPreferences = ttsReplacementPreferencesState.value,
                                ttsReplacementBookId = ttsReplacementBookIdState.value,
                                isTwoPageSpread = isTwoPageSpreadState.value,
                                totalBookPageCount = totalBookPageCountState.value
                            )
                        }
                    } else if (wasPlaying && !isPlaying && !sessionFinished) {
                        if (userStoppedTtsState.value || sessionEndedByStop) {
                            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("TTS stopped by user/stop command.")
                            onTtsChapterIndexChangeState.value(null)
                        }
                    }
                }

                wasPlaying = isPlaying
            }
        }

        onDispose {
            job.cancel()
        }
    }
}

/**
 * Handles highlighting text in WebView (Vertical) or turning pages (Paginated)
 * based on playback progress.
 */
@OptIn(UnstableApi::class)
@Composable
fun TtsHighlightHandler(
    ttsState: TtsPlaybackManager.TtsState,
    currentRenderMode: RenderMode,
    currentChapterIndex: Int,
    webViewRef: WebView?,
    paginator: IPaginator?,
    pagerState: PagerState,
    ttsChapterIndex: Int?,
    scope: CoroutineScope,
    isTwoPageSpread: Boolean = false,
    totalBookPageCount: Int = 0,
    /**
     * Bumped when the visible chapter's WebView finished loading its document.
     *
     * A chapter hand-off replaces the WebView (and in WebView vertical mode the reader injects
     * content chunk by chunk), so the highlight requested as the new chapter starts can land on a
     * document that does not exist yet and be dropped by the JS bridge. Without re-applying, the
     * highlight stayed missing for the whole chunk even though read-aloud was speaking it.
     */
    webViewContentRevision: Int = 0,
    /** Chunk count currently injected into the WebView; re-applies the highlight as it grows. */
    loadedChunkCount: Int = 0,
) {
    LaunchedEffect(
        ttsState.currentText,
        ttsState.sourceCfi,
        ttsState.startOffsetInSource,
        webViewRef,
        webViewContentRevision,
        loadedChunkCount,
        currentChapterIndex,
        ttsChapterIndex,
    ) {
        val text = ttsState.currentText
        val cfi = ttsState.sourceCfi
        val offset = ttsState.startOffsetInSource
        val activeTtsChapterIndex = ttsState.chapterIndex ?: ttsChapterIndex

        if (
            currentRenderMode == RenderMode.VERTICAL_SCROLL &&
            activeTtsChapterIndex != null &&
            activeTtsChapterIndex != currentChapterIndex
        ) {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                "Vertical highlight skipped because visible chapter differs from active TTS chapter. " +
                    "visibleChapter=$currentChapterIndex activeTtsChapter=$activeTtsChapterIndex " +
                    "cfi=${cfi?.take(48)} offset=$offset"
            )
            webViewRef?.evaluateJavascript("javascript:window.removeHighlight();", null)
            return@LaunchedEffect
        }

        if (!text.isNullOrBlank() && !cfi.isNullOrBlank() && offset != -1) {
            val escapedText = escapeJsString(text)
            val escapedCfi = escapeJsString(cfi)
            val jsCommand = "javascript:window.highlightFromCfi('$escapedCfi', '$escapedText', $offset);"
            if (currentRenderMode == RenderMode.VERTICAL_SCROLL) {
                Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                    "Applying vertical TTS highlight. visibleChapter=$currentChapterIndex " +
                        "activeTtsChapter=$activeTtsChapterIndex cfi=${cfi.take(48)} " +
                        "offset=$offset textLen=${text.length} " +
                        "contentRevision=$webViewContentRevision loadedChunks=$loadedChunkCount"
                )
            }
            webViewRef?.evaluateJavascript(jsCommand, null)
        } else {
            if (!ttsState.isPlaying && !ttsState.isLoading) {
                if (currentRenderMode == RenderMode.VERTICAL_SCROLL) {
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                        "Removing vertical TTS highlight because playback is idle. " +
                            "visibleChapter=$currentChapterIndex activeTtsChapter=$activeTtsChapterIndex"
                    )
                }
                webViewRef?.evaluateJavascript("javascript:window.removeHighlight();", null)
            }
        }
    }

    LaunchedEffect(ttsState.sourceCfi, ttsState.startOffsetInSource, paginator, ttsChapterIndex) {
        if (currentRenderMode != RenderMode.PAGINATED) return@LaunchedEffect

        val cfi = ttsState.sourceCfi ?: return@LaunchedEffect
        val offset = ttsState.startOffsetInSource.takeIf { it != -1 } ?: return@LaunchedEffect
        val chapterIdx = ttsChapterIndex ?: return@LaunchedEffect
        val pag = paginator ?: return@LaunchedEffect

        val targetPage = pag.findPageForCfiAndOffset(chapterIdx, cfi, offset)

        if (targetPage != null) {
            // In split view the pager speaks spreads: follow only when the
            // target book page is outside the visible spread.
            val targetPagerPage = if (isTwoPageSpread && totalBookPageCount > 0) {
                EpubPageSpread.bookPageToSpread(targetPage, totalBookPageCount, true)
            } else {
                targetPage
            }
            val isVisible = if (isTwoPageSpread && totalBookPageCount > 0) {
                targetPage in EpubPageSpread.visibleBookPages(
                    pagerState.currentPage,
                    totalBookPageCount,
                    true
                )
            } else {
                targetPage == pagerState.currentPage
            }
            if (!isVisible) {
                scope.launch {
                    pagerState.scrollToPage(targetPagerPage)
                }
            }
        }
    }
}

// --- Internal Helper Functions ---

@OptIn(UnstableApi::class)
private fun handleVerticalAutoAdvance(
    webViewRef: WebView?,
    loadedChunkCount: Int,
    totalChunksInChapter: Int,
    currentTtsChapterIndex: Int?,
    onNavigateToNextChapter: (Int) -> Unit,
    onUpdateTtsChapter: (Int?) -> Unit,
    onStopTts: () -> Unit,
    chapters: List<EpubChapter>,
    currentTtsMode: TtsMode,
    epubBookTitle: String,
    coverImagePath: String?,
    getAuthToken: suspend () -> String?,
    ttsController: TtsController,
    scope: CoroutineScope,
    locatorConverter: com.aryan.reader.paginatedreader.LocatorConverter,
    epubBook: com.aryan.reader.epub.EpubBook,
    ttsReplacementPreferences: ReaderTtsReplacementPreferences,
    ttsReplacementBookId: String?
) {
    val completedChapter = currentTtsChapterIndex ?: return

    scope.launch {
        val currentState = ttsController.ttsState.value
        val lastReadCfi = currentState.sourceCfi

        if (loadedChunkCount < totalChunksInChapter) {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Vertical: Loading remaining text of current chapter natively.")
            val nativeChunks = locatorConverter.getTtsChunksForChapter(epubBook, completedChapter)

            if (!nativeChunks.isNullOrEmpty()) {
                val startChunkIndex = resolveTtsContinuationStartIndex(
                    chunks = nativeChunks,
                    loadedChunkCount = loadedChunkCount,
                    sourceCfi = lastReadCfi,
                    startOffsetInSource = currentState.startOffsetInSource,
                    currentText = currentState.currentText
                )

                if (startChunkIndex != null) {
                    val token = getAuthToken()
                    ttsController.start(
                        chunks = nativeChunks.withTtsReplacements(ttsReplacementPreferences, ttsReplacementBookId),
                        bookTitle = epubBookTitle,
                        chapterTitle = chapters.getOrNull(completedChapter)?.title,
                        coverImageUri = coverImagePath?.let { android.net.Uri.fromFile(File(it)).toString() },
                        bookId = ttsReplacementBookId,
                        chapterIndex = completedChapter,
                        totalChapters = chapters.size,
                        startChunkIndex = startChunkIndex,
                        continueSession = true,
                        ttsMode = currentTtsMode,
                        playbackSource = "READER",
                        authToken = token
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        webViewRef?.evaluateJavascript("javascript:if(window.virtualization && window.virtualization.loadNextChunk) window.virtualization.loadNextChunk();", null)
                    }
                    return@launch
                }
            }
        }

        // Retried once when nothing could be planned yet: pagination/chunk loading can still be
        // settling at the instant a chapter ends, and treating that as "the book is over" is
        // what made read-aloud stop at chapter boundaries.
        var attempt = 0
        while (true) {
            val startedChapter = startNextVerticalTtsChapter(
                fromChapterIndex = completedChapter,
                chapters = chapters,
                currentTtsMode = currentTtsMode,
                epubBookTitle = epubBookTitle,
                coverImagePath = coverImagePath,
                getAuthToken = getAuthToken,
                ttsController = ttsController,
                locatorConverter = locatorConverter,
                epubBook = epubBook,
                ttsReplacementPreferences = ttsReplacementPreferences,
                ttsReplacementBookId = ttsReplacementBookId,
                onUpdateTtsChapter = onUpdateTtsChapter,
                onNavigateToNextChapter = onNavigateToNextChapter
            )
            if (startedChapter != null) return@launch

            when (val decision = decideReaderTtsChain(
                completedChapterIndex = completedChapter,
                chapterCount = chapters.size,
                plannedChapterIndex = null,
                attempt = attempt
            )) {
                is ReaderTtsChainDecision.Retry -> {
                    attempt += 1
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                        "Vertical: No chapter planned after $completedChapter yet. Retrying in ${decision.delayMillis}ms."
                    )
                    delay(decision.delayMillis)
                }
                else -> {
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Vertical: Reached end of book or no more valid content.")
                    onStopTts()
                    return@launch
                }
            }
        }
    }
}

/** Starts the first chapter after [fromChapterIndex] that has text. Null when none did. */
@OptIn(UnstableApi::class)
private suspend fun startNextVerticalTtsChapter(
    fromChapterIndex: Int,
    chapters: List<EpubChapter>,
    currentTtsMode: TtsMode,
    epubBookTitle: String,
    coverImagePath: String?,
    getAuthToken: suspend () -> String?,
    ttsController: TtsController,
    locatorConverter: com.aryan.reader.paginatedreader.LocatorConverter,
    epubBook: com.aryan.reader.epub.EpubBook,
    ttsReplacementPreferences: ReaderTtsReplacementPreferences,
    ttsReplacementBookId: String?,
    onUpdateTtsChapter: (Int?) -> Unit,
    onNavigateToNextChapter: (Int) -> Unit,
): Int? {
    var nextIdx = fromChapterIndex + 1
    while (nextIdx < chapters.size) {
        Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Vertical: Trying chapter $nextIdx natively.")
        val nativeChunks = locatorConverter.getTtsChunksForChapter(epubBook, nextIdx)

        if (!nativeChunks.isNullOrEmpty()) {
            val token = getAuthToken()

            onUpdateTtsChapter(nextIdx)

            ttsController.start(
                chunks = nativeChunks.withTtsReplacements(ttsReplacementPreferences, ttsReplacementBookId),
                bookTitle = epubBookTitle,
                chapterTitle = chapters.getOrNull(nextIdx)?.title,
                coverImageUri = coverImagePath?.let { Uri.fromFile(File(it)).toString() },
                bookId = ttsReplacementBookId,
                chapterIndex = nextIdx,
                totalChapters = chapters.size,
                continueSession = true,
                ttsMode = currentTtsMode,
                playbackSource = "READER",
                authToken = token
            )

            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onNavigateToNextChapter(nextIdx)
            }
            return nextIdx
        } else {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Vertical: Chapter $nextIdx is empty natively. Skipping to next.")
            nextIdx++
        }
    }
    return null
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@OptIn(UnstableApi::class)
private fun handlePaginatedAutoAdvance(
    ttsController: TtsController,
    paginator: IPaginator?,
    pagerState: PagerState,
    chapters: List<EpubChapter>,
    currentTtsChapterIndex: Int?,
    epubBookTitle: String,
    coverImagePath: String?,
    onUpdateTtsChapter: (Int?) -> Unit,
    scope: CoroutineScope,
    ttsMode: TtsMode,
    getAuthToken: suspend () -> String?,
    ttsReplacementPreferences: ReaderTtsReplacementPreferences,
    ttsReplacementBookId: String?,
    isTwoPageSpread: Boolean = false,
    totalBookPageCount: Int = 0
) {
    val completedChapter = currentTtsChapterIndex ?: run {
        onUpdateTtsChapter(null)
        return
    }
    if (completedChapter >= chapters.size - 1) {
        onUpdateTtsChapter(null)
        return
    }
    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Paginated: Searching for next TTS content...")

    scope.launch {
        val bookPaginator = paginator as? BookPaginator
        if (bookPaginator == null) {
            onUpdateTtsChapter(null)
            return@launch
        }

        // A chapter that cannot be paginated yet returns no chunks. Retry instead of ending the
        // session: the plan is usually ready a moment later, and stopping was the reported
        // "read-aloud stops when it changes chapter".
        var attempt = 0
        while (true) {
            val startedChapter = startNextPaginatedTtsChapter(
                ttsController = ttsController,
                bookPaginator = bookPaginator,
                pagerState = pagerState,
                chapters = chapters,
                fromChapterIndex = completedChapter,
                epubBookTitle = epubBookTitle,
                coverImagePath = coverImagePath,
                onUpdateTtsChapter = onUpdateTtsChapter,
                scope = scope,
                ttsMode = ttsMode,
                getAuthToken = getAuthToken,
                ttsReplacementPreferences = ttsReplacementPreferences,
                ttsReplacementBookId = ttsReplacementBookId,
                isTwoPageSpread = isTwoPageSpread,
                totalBookPageCount = totalBookPageCount
            )
            if (startedChapter != null) return@launch

            when (val decision = decideReaderTtsChain(
                completedChapterIndex = completedChapter,
                chapterCount = chapters.size,
                plannedChapterIndex = null,
                attempt = attempt
            )) {
                is ReaderTtsChainDecision.Retry -> {
                    attempt += 1
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                        "Paginated: No chapter planned after $completedChapter yet. Retrying in ${decision.delayMillis}ms."
                    )
                    delay(decision.delayMillis)
                }
                else -> {
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Paginated: No more content found.")
                    onUpdateTtsChapter(null)
                    return@launch
                }
            }
        }
    }
}

/** Starts the first chapter after [fromChapterIndex] that has chunks. Null when none did. */
@OptIn(UnstableApi::class)
private suspend fun startNextPaginatedTtsChapter(
    ttsController: TtsController,
    bookPaginator: BookPaginator,
    pagerState: PagerState,
    chapters: List<EpubChapter>,
    fromChapterIndex: Int,
    epubBookTitle: String,
    coverImagePath: String?,
    onUpdateTtsChapter: (Int?) -> Unit,
    scope: CoroutineScope,
    ttsMode: TtsMode,
    getAuthToken: suspend () -> String?,
    ttsReplacementPreferences: ReaderTtsReplacementPreferences,
    ttsReplacementBookId: String?,
    isTwoPageSpread: Boolean,
    totalBookPageCount: Int,
): Int? {
    var chapterToTry = fromChapterIndex + 1
    while (chapterToTry < chapters.size) {
        val targetPage = bookPaginator.chapterStartPageIndices[chapterToTry]
        val targetPagerPage = if (isTwoPageSpread && totalBookPageCount > 0 && targetPage != null) {
            EpubPageSpread.bookPageToSpread(targetPage, totalBookPageCount, true)
        } else {
            targetPage
        }
        if (targetPagerPage != null && pagerState.currentPage != targetPagerPage) {
            // Fire-and-forget scroll without frame blocking.
            scope.launch { pagerState.scrollToPage(targetPagerPage) }
        }

        val nextChapterChunks = bookPaginator.getTtsChunksForChapter(chapterToTry)

        if (!nextChapterChunks.isNullOrEmpty()) {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Paginated: Found content in chapter $chapterToTry. Starting.")
            onUpdateTtsChapter(chapterToTry)

            val chapterTitle = chapters.getOrNull(chapterToTry)?.title
            val coverUriString = coverImagePath?.let { Uri.fromFile(File(it)).toString() }
            val token = getAuthToken()

            ttsController.start(
                chunks = nextChapterChunks.withTtsReplacements(ttsReplacementPreferences, ttsReplacementBookId),
                bookTitle = epubBookTitle,
                chapterTitle = chapterTitle,
                coverImageUri = coverUriString,
                bookId = ttsReplacementBookId,
                chapterIndex = chapterToTry,
                totalChapters = chapters.size,
                continueSession = true,
                ttsMode = ttsMode,
                playbackSource = "READER",
                authToken = token
            )
            return chapterToTry
        } else {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("Paginated: Chapter $chapterToTry is empty. Skipping.")
            chapterToTry++
        }
    }
    return null
}
