package com.aryan.reader.shared

import com.aryan.reader.shared.pdf.PdfSpreadLayout
import com.aryan.reader.shared.reader.ReaderSettings

fun pdfReadingProgressPercentage(pageIndex: Int, totalPages: Int): Float {
    return pdfReadingProgressPercentage(
        pageIndex = pageIndex,
        totalPages = totalPages,
        displayMode = PdfDisplayMode.PAGINATION,
        spreadSettings = ReaderSettings(),
    )
}

/**
 * Reading progress for a PDF page, matching what the reader actually shows:
 * the end of the visible spread in pagination (so a two-page spread counts
 * both pages) and the current page in vertical scrolling.
 */
fun pdfReadingProgressPercentage(
    pageIndex: Int,
    totalPages: Int,
    displayMode: PdfDisplayMode,
    spreadSettings: ReaderSettings,
): Float {
    if (totalPages <= 0) return 0f
    return if (displayMode == PdfDisplayMode.PAGINATION) {
        PdfSpreadLayout.progressPercent(pageIndex, totalPages, spreadSettings)
    } else {
        ((pageIndex + 1).toFloat() / totalPages.toFloat()) * 100f
    }
}

fun BookItem.withPdfReadingProgress(
    pageIndex: Int,
    progressPercentage: Float,
    modifiedAt: Long = currentTimestamp(),
): BookItem {
    val normalizedProgress = progressPercentage.coerceIn(0f, 100f)
    if (lastPageIndex == pageIndex && this.progressPercentage == normalizedProgress) {
        return this
    }
    return copy(
        lastPageIndex = pageIndex,
        progressPercentage = normalizedProgress,
        readingPositionModifiedTimestamp = modifiedAt,
    )
}

fun BookItem.withReaderSessionState(
    session: BookItem,
    modifiedAt: Long = currentTimestamp(),
): BookItem {
    val readingStateIsUnchanged =
        progressPercentage == session.progressPercentage &&
            lastPageIndex == session.lastPageIndex &&
            readerPosition == session.readerPosition &&
            readerSettings == session.readerSettings &&
            readerFormatIsLocal == session.readerFormatIsLocal &&
            readerLocalFormatSettings == session.readerLocalFormatSettings &&
            readerThemeIsLocal == session.readerThemeIsLocal &&
            readerLocalThemeSettings == session.readerLocalThemeSettings &&
            pdfThemeIsLocal == session.pdfThemeIsLocal &&
            pdfLocalThemeSettings == session.pdfLocalThemeSettings &&
            readerAutoScrollIsLocal == session.readerAutoScrollIsLocal &&
            readerAutoScrollLocalSpeed == session.readerAutoScrollLocalSpeed &&
            readerAutoScrollLocalMinSpeed == session.readerAutoScrollLocalMinSpeed &&
            readerAutoScrollLocalMaxSpeed == session.readerAutoScrollLocalMaxSpeed &&
            pdfAutoScrollIsLocal == session.pdfAutoScrollIsLocal &&
            pdfAutoScrollLocalSpeed == session.pdfAutoScrollLocalSpeed &&
            pdfAutoScrollLocalMinSpeed == session.pdfAutoScrollLocalMinSpeed &&
            pdfAutoScrollLocalMaxSpeed == session.pdfAutoScrollLocalMaxSpeed &&
            readerBookmarks == session.readerBookmarks &&
            readerHighlights == session.readerHighlights
    if (readingStateIsUnchanged) return this
    return copy(
        progressPercentage = session.progressPercentage,
        lastPageIndex = session.lastPageIndex,
        readerPosition = session.readerPosition,
        readerSettings = session.readerSettings,
        readerFormatIsLocal = session.readerFormatIsLocal,
        readerLocalFormatSettings = session.readerLocalFormatSettings,
        readerThemeIsLocal = session.readerThemeIsLocal,
        readerLocalThemeSettings = session.readerLocalThemeSettings,
        pdfThemeIsLocal = session.pdfThemeIsLocal,
        pdfLocalThemeSettings = session.pdfLocalThemeSettings,
        readerAutoScrollIsLocal = session.readerAutoScrollIsLocal,
        readerAutoScrollLocalSpeed = session.readerAutoScrollLocalSpeed,
        readerAutoScrollLocalMinSpeed = session.readerAutoScrollLocalMinSpeed,
        readerAutoScrollLocalMaxSpeed = session.readerAutoScrollLocalMaxSpeed,
        pdfAutoScrollIsLocal = session.pdfAutoScrollIsLocal,
        pdfAutoScrollLocalSpeed = session.pdfAutoScrollLocalSpeed,
        pdfAutoScrollLocalMinSpeed = session.pdfAutoScrollLocalMinSpeed,
        pdfAutoScrollLocalMaxSpeed = session.pdfAutoScrollLocalMaxSpeed,
        readerBookmarks = session.readerBookmarks,
        readerHighlights = session.readerHighlights,
        readingPositionModifiedTimestamp = modifiedAt,
    )
}
