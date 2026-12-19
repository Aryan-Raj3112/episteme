package com.aryan.reader.pdf

import android.net.Uri
import com.aryan.reader.logCloudAnnotationSyncTrace
import com.aryan.reader.pdf.data.PdfAnnotation
import com.aryan.reader.pdf.data.PdfAnnotationRepository
import com.aryan.reader.pdf.data.PdfHighlightRepository
import com.aryan.reader.pdf.data.PdfTextBox
import com.aryan.reader.pdf.data.PdfTextBoxRepository
import com.aryan.reader.shared.PdfDisplayMode
import com.aryan.reader.shared.pdf.SharedPdfAnnotationSessionState
import com.aryan.reader.shared.pdfReadingProgressPercentage
import com.aryan.reader.shared.reader.ReaderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

internal data class PdfReaderSaveSnapshot(
    val bookId: String?,
    val annotationSession: SharedPdfAnnotationSessionState,
    val isDocumentReady: Boolean,
    val initialRestorationComplete: Boolean,
    val pdfUri: Uri,
    val annotations: Map<Int, List<PdfAnnotation>>,
    val textBoxes: List<PdfTextBox>,
    val highlights: List<PdfUserHighlight>,
    val bookmarks: Set<PdfBookmark>,
    val totalPages: Int,
    val currentPage: Int,
    val pendingRestorePage: Int?,
    val displayMode: PdfDisplayMode = PdfDisplayMode.PAGINATION,
    val spreadSettings: ReaderSettings = ReaderSettings(),
)

internal class PdfReaderPersistence(
    private val annotationRepository: PdfAnnotationRepository,
    private val textBoxRepository: PdfTextBoxRepository,
    private val highlightRepository: PdfHighlightRepository,
    private val onBookmarksChanged: (String) -> Unit,
    private val onSavePosition: suspend (Uri, Int, Int, Float) -> Unit,
    private val onSidecarsCommitted: suspend (bookId: String, reason: String, immediate: Boolean) -> Unit
) {
    private val saveMutex = Mutex()
    private val lastSavedHashes = IntArray(5) { -1 }
    private var lastSavedTotalPages = -1
    private var lastSavedProgressPercentage = Float.NaN
    private var annotationBaselineBookId: String? = null
    private var annotationBaselineIds: Set<String> = emptySet()
    private var textBoxBaselineIds: Set<String> = emptySet()
    private var highlightBaselineIds: Set<String> = emptySet()

    fun recordLoadedSidecars(
        bookId: String,
        annotations: Map<Int, List<PdfAnnotation>>,
        textBoxes: List<PdfTextBox>,
        highlights: List<PdfUserHighlight>
    ) {
        lastSavedHashes[0] = annotations.hashCode()
        lastSavedHashes[1] = textBoxes.hashCode()
        lastSavedHashes[2] = highlights.hashCode()
        annotationBaselineBookId = bookId
        annotationBaselineIds = annotations.annotationIds()
        textBoxBaselineIds = textBoxes.textBoxIds()
        highlightBaselineIds = highlights.highlightIds()
    }

    fun loadedSidecarHashesLabel(): String = lastSavedHashes.copyOfRange(0, 3).joinToString()

    suspend fun save(snapshot: PdfReaderSaveSnapshot, force: Boolean) {
        val bookId = snapshot.bookId ?: return
        if (!snapshot.isDocumentReady && !force) {
            Timber.tag("PdfPositionDebug").w("UI: Save ignored. Document not ready.")
            return
        }

        val page = pdfPageToPersist(
            initialRestorationComplete = snapshot.initialRestorationComplete,
            currentPage = snapshot.currentPage,
            pendingRestorePage = snapshot.pendingRestorePage
        )
        val progressPercentage = pdfReadingProgressPercentage(
            pageIndex = page,
            totalPages = snapshot.totalPages,
            displayMode = snapshot.displayMode,
            spreadSettings = snapshot.spreadSettings,
        )
        if (!snapshot.initialRestorationComplete) {
            Timber.tag("PdfPositionDebug").i(
                "UI: Save during restoration | Using restoreTarget: ${snapshot.pendingRestorePage ?: 0} " +
                    "(CurrentUI: ${snapshot.currentPage})"
            )
        }
        Timber.tag("PdfPositionDebug").v(
            "UI: Save logic | Choosing: $page (UI: ${snapshot.currentPage}, " +
                "Target: ${snapshot.pendingRestorePage ?: 0}, Done: ${snapshot.initialRestorationComplete})"
        )

        val annotationsHash = snapshot.annotations.hashCode()
        val boxesHash = snapshot.textBoxes.hashCode()
        val highlightsHash = snapshot.highlights.hashCode()
        val bookmarksHash = snapshot.bookmarks.hashCode()
        val canSaveSidecars = snapshot.annotationSession.canUseFor(bookId)

        withContext(NonCancellable) {
            saveMutex.withLock {
                withContext(Dispatchers.IO) {
                    var sidecarsSaved = false
                    if (canSaveSidecars) {
                        if (annotationsHash != lastSavedHashes[0]) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_ink book=$bookId force=$force oldHash=${lastSavedHashes[0]} " +
                                    "newHash=$annotationsHash pages=${snapshot.annotations.keys.sorted()} " +
                                    "count=${snapshot.annotations.values.sumOf { it.size }}"
                            }
                            val currentIds = snapshot.annotations.annotationIds()
                            val removedIds = removedIdsSinceLoad(bookId, annotationBaselineIds, currentIds)
                            if (removedIds.isNotEmpty()) {
                                annotationRepository.markAnnotationsDeleted(bookId, removedIds)
                            }
                            annotationRepository.saveAnnotations(bookId, snapshot.annotations)
                            annotationBaselineBookId = bookId
                            annotationBaselineIds = currentIds
                            lastSavedHashes[0] = annotationsHash
                            sidecarsSaved = true
                        } else if (force) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_ink_noop book=$bookId force=true hash=$annotationsHash"
                            }
                        }
                        if (boxesHash != lastSavedHashes[1]) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_textboxes book=$bookId force=$force oldHash=${lastSavedHashes[1]} " +
                                    "newHash=$boxesHash count=${snapshot.textBoxes.size}"
                            }
                            val currentIds = snapshot.textBoxes.textBoxIds()
                            val removedIds = removedIdsSinceLoad(bookId, textBoxBaselineIds, currentIds)
                            if (removedIds.isNotEmpty()) {
                                annotationRepository.markAnnotationsDeleted(bookId, removedIds)
                            }
                            textBoxRepository.saveTextBoxes(bookId, snapshot.textBoxes)
                            textBoxBaselineIds = currentIds
                            lastSavedHashes[1] = boxesHash
                            sidecarsSaved = true
                        } else if (force) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_textboxes_noop book=$bookId force=true hash=$boxesHash"
                            }
                        }
                        if (highlightsHash != lastSavedHashes[2]) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_highlights book=$bookId force=$force oldHash=${lastSavedHashes[2]} " +
                                    "newHash=$highlightsHash count=${snapshot.highlights.size}"
                            }
                            val currentIds = snapshot.highlights.highlightIds()
                            val removedIds = removedIdsSinceLoad(bookId, highlightBaselineIds, currentIds)
                            if (removedIds.isNotEmpty()) {
                                annotationRepository.markAnnotationsDeleted(bookId, removedIds)
                            }
                            highlightRepository.saveHighlights(bookId, snapshot.highlights)
                            highlightBaselineIds = currentIds
                            lastSavedHashes[2] = highlightsHash
                            sidecarsSaved = true
                        } else if (force) {
                            logCloudAnnotationSyncTrace {
                                "android.reader.save_highlights_noop book=$bookId force=true hash=$highlightsHash"
                            }
                        }
                    } else {
                        Timber.tag("PdfTabSync").d(
                            "Skipping PDF sidecar save for $bookId; loaded sidecars belong to " +
                                snapshot.annotationSession.bookId
                        )
                    }

                    if (force || bookmarksHash != lastSavedHashes[3]) {
                        val bookmarksJson = serializePdfBookmarksToJson(snapshot.bookmarks)
                        withContext(Dispatchers.Main) { onBookmarksChanged(bookmarksJson) }
                        lastSavedHashes[3] = bookmarksHash
                    }

                    if (
                        force ||
                        page != lastSavedHashes[4] ||
                        snapshot.totalPages != lastSavedTotalPages ||
                        progressPercentage != lastSavedProgressPercentage
                    ) {
                        Timber.tag("PdfPositionDebug").d(
                            "UI: COMMIT SAVE | Page: $page | Total: ${snapshot.totalPages} | " +
                                "Progress: $progressPercentage | Force: $force"
                        )
                        if (snapshot.totalPages > 0) {
                            withContext(Dispatchers.Main) {
                                onSavePosition(snapshot.pdfUri, page, snapshot.totalPages, progressPercentage)
                            }
                        }
                        lastSavedHashes[4] = page
                        lastSavedTotalPages = snapshot.totalPages
                        lastSavedProgressPercentage = progressPercentage
                    }
                    if (sidecarsSaved || (force && canSaveSidecars)) {
                        logCloudAnnotationSyncTrace {
                            "android.reader.sidecar_export_queue book=$bookId force=$force changed=$sidecarsSaved"
                        }
                        onSidecarsCommitted(
                            bookId,
                            if (force) "lifecycle_flush" else "debounced_save",
                            force,
                        )
                    }
                }
            }
        }
    }

    suspend fun persistInk(
        bookId: String?,
        annotationSession: SharedPdfAnnotationSessionState,
        annotations: Map<Int, List<PdfAnnotation>>,
        deletedAnnotations: Collection<PdfAnnotation>,
        reason: String
    ) {
        bookId ?: return
        if (!annotationSession.canUseFor(bookId)) {
            logCloudAnnotationSyncTrace {
                "android.reader.persist_ink_skip book=$bookId reason=$reason " +
                    "loadedSidecarBook=${annotationSession.bookId}"
            }
            return
        }
        val deletedIds = deletedAnnotations.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
        withContext(NonCancellable) {
            saveMutex.withLock {
                withContext(Dispatchers.IO) {
                    val currentIds = annotations.annotationIds()
                    val baselineRemovedIds = removedIdsSinceLoad(bookId, annotationBaselineIds, currentIds)
                    val tombstonedIds = deletedIds + baselineRemovedIds
                    if (tombstonedIds.isNotEmpty()) {
                        annotationRepository.markAnnotationsDeleted(bookId, tombstonedIds)
                    }
                    annotationRepository.saveAnnotations(bookId, annotations)
                    annotationBaselineBookId = bookId
                    annotationBaselineIds = currentIds
                    lastSavedHashes[0] = annotations.hashCode()
                }
            }
        }
        logCloudAnnotationSyncTrace {
            "android.reader.persist_ink book=$bookId reason=$reason count=${annotations.values.sumOf { it.size }} " +
                "deletedIds=${deletedIds.sorted()}"
        }
        onSidecarsCommitted(bookId, reason, false)
    }

    private fun removedIdsSinceLoad(bookId: String, baseline: Set<String>, current: Set<String>): Set<String> =
        if (annotationBaselineBookId == bookId) baseline - current else emptySet()
}

private fun Map<Int, List<PdfAnnotation>>.annotationIds(): Set<String> =
    values.asSequence()
        .flatMap { it.asSequence() }
        .mapNotNull { it.id.takeIf(String::isNotBlank) }
        .toSet()

private fun List<PdfTextBox>.textBoxIds(): Set<String> =
    mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()

private fun List<PdfUserHighlight>.highlightIds(): Set<String> =
    mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
