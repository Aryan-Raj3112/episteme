package com.aryan.reader

import android.net.Uri
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.epub.CalibreBundleResult
import com.aryan.reader.shared.ImportResult
import com.aryan.reader.shared.MobileReaderSessionRestoreAction
import com.aryan.reader.shared.MobileReaderSessionRestoreCandidate
import com.aryan.reader.shared.ReaderOpenCommand
import com.aryan.reader.shared.ReaderSessionOrchestrator
import com.aryan.reader.shared.mobileReaderSessionRestoreAction

/** What happened to one document handed to the library. */
sealed interface LibraryImportOutcome {
    data class Imported(val bookId: String) : LibraryImportOutcome

    /**
     * The file is the library's already — same contents, so the same id. Importing it again
     * changes nothing, which is a result and not an error: the book someone wanted is here.
     */
    data class AlreadyPresent(val bookId: String) : LibraryImportOutcome

    data class Failed(val message: String) : LibraryImportOutcome
}

/**
 * What became of a file picked for import.
 *
 * The old `null` meant four different things — unreadable, an unknown format, the library's
 * own copy already there, and the importer refusing it — and callers could only guess, which
 * is how "already in your library" came out as an error.
 */
sealed interface PreparedImport {

    /** The file is in the library's storage and can be added to a shelf or opened. */
    data class Ready(val import: AndroidPreparedImport) : PreparedImport

    /** The library already holds these exact bytes, under [bookId]. Importing changed nothing. */
    data class Duplicate(val bookId: String) : PreparedImport

    /** The file could not be read, or is not a book this app opens. */
    data object Unusable : PreparedImport
}

data class AndroidPreparedImport(
    val internalUri: Uri,
    val result: ImportResult,
    val bundleResult: CalibreBundleResult? = null
) {
    val bookId: String get() = result.bookId
    val type: FileType get() = result.type
}

internal fun readerSessionState(current: ReaderScreenState): AppReaderSessionState = current.readerSession

internal fun androidReaderSessionRestoreAction(
    persistedBookId: String,
    persistedFileTypeName: String?,
    pendingRemovalBookIds: Set<String>,
    item: RecentFileItem?,
    restoreUri: Uri?,
): MobileReaderSessionRestoreAction = mobileReaderSessionRestoreAction(
    persistedBookId = persistedBookId,
    persistedFileTypeName = persistedFileTypeName,
    pendingRemovalBookIds = pendingRemovalBookIds,
    candidate = item?.let {
        MobileReaderSessionRestoreCandidate(
            bookId = it.bookId,
            fileType = it.type,
            isAvailable = it.isAvailable,
            hasReadableLocation = restoreUri != null,
        )
    },
)

internal fun closeReaderSession(current: ReaderScreenState): ReaderScreenState =
    current.withReaderSessionState(ReaderSessionOrchestrator.close(current.readerSession))

internal fun startReaderSession(
    current: ReaderScreenState,
    bookId: String,
    fileType: FileType,
): ReaderScreenState = current.withReaderSessionState(
    ReaderSessionOrchestrator.start(
        current.readerSession,
        ReaderOpenCommand(
            bookId,
            fileType,
            current.selectedPdfUri?.toString() ?: current.selectedEpubUri?.toString().orEmpty(),
        ),
    ),
).copy(librarySearchDeepLink = null)

internal fun markReaderSessionReady(current: ReaderScreenState, bookId: String): ReaderScreenState =
    current.withReaderSessionState(ReaderSessionOrchestrator.ready(current.readerSession, bookId))

internal fun markReaderSessionFailed(
    current: ReaderScreenState,
    bookId: String,
    message: String?,
    closeReader: Boolean = false,
): ReaderScreenState = current.withReaderSessionState(
    ReaderSessionOrchestrator.failed(current.readerSession, bookId, message, closeReader),
)

private fun ReaderScreenState.withReaderSessionState(session: AppReaderSessionState): ReaderScreenState = copy(
    readerSession = session,
    isLoading = session.isLoading,
    errorMessage = session.errorMessage,
)
