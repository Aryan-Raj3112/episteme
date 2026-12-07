package com.aryan.reader.shared.reader

import com.aryan.reader.paginatedreader.SemanticTextBlock
import com.aryan.reader.shared.sharedNativeFontSizeSp
import com.aryan.reader.shared.sharedPaginationBaseLineHeightSp

class SimplePaginator(
    private val density: Float = 1f,
    private val fontScale: Float = 1f,
) : SharedReaderPaginator {
    override suspend fun paginate(
        book: SharedEpubBook,
        settings: ReaderSettings,
        viewport: ReaderViewportSpec,
        readCache: Boolean
    ): List<ReaderPage> {
        return paginate(book, settings, viewport.widthPx, viewport.heightPx)
    }

    fun paginate(
        book: SharedEpubBook,
        settings: ReaderSettings,
        viewportWidth: Int = 980,
        viewportHeight: Int = 720
    ): List<ReaderPage> {
        val charsPerPage = estimateCharsPerPage(settings, viewportWidth, viewportHeight)
        return book.chapters.flatMapIndexed { chapterIndex, chapter ->
            paginateChapter(
                chapter = chapter,
                chapterIndex = chapterIndex,
                firstPageIndex = 0,
                charsPerPage = charsPerPage
            )
        }.mapIndexed { pageIndex, page -> page.copy(pageIndex = pageIndex) }
    }

    fun paginateAnchorChapter(
        book: SharedEpubBook,
        settings: ReaderSettings,
        anchorChapterIndex: Int?,
        fallbackPageIndex: Int = 0,
        viewportWidth: Int = 980,
        viewportHeight: Int = 720
    ): List<ReaderPage> {
        val chapters = book.chapters
        if (chapters.isEmpty()) return paginate(book, settings, viewportWidth, viewportHeight)
        val chapterIndex = anchorChapterIndex
            ?.takeIf { it in chapters.indices }
            ?: chapters.indices.elementAtOrNull(fallbackPageIndex.coerceAtLeast(0))
            ?: 0
        val charsPerPage = estimateCharsPerPage(settings, viewportWidth, viewportHeight)
        return paginateChapter(
            chapter = chapters[chapterIndex],
            chapterIndex = chapterIndex,
            firstPageIndex = 0,
            charsPerPage = charsPerPage
        ).mapIndexed { pageIndex, page -> page.copy(pageIndex = pageIndex) }
    }

    fun repaginate(
        state: PaginatedReaderState,
        settings: ReaderSettings,
        viewportWidth: Int = 980,
        viewportHeight: Int = 720
    ): PaginatedReaderState {
        val current = state.currentPage
        val pages = paginate(state.book, settings, viewportWidth, viewportHeight)
        val newIndex = if (current == null) {
            0
        } else {
            pages.indexOfFirst {
                it.chapterIndex == current.chapterIndex && it.startOffset <= current.startOffset && it.endOffset >= current.startOffset
            }.takeIf { it >= 0 } ?: 0
        }
        return state.copy(pages = pages, currentPageIndex = newIndex.coerceIn(0, pages.lastIndex.coerceAtLeast(0)), settings = settings)
    }

    private fun paginateChapter(
        chapter: SharedEpubChapter,
        chapterIndex: Int,
        firstPageIndex: Int,
        charsPerPage: Int
    ): List<ReaderPage> {
        val normalized = chapter.plainText
            .replace("\r\n", "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (normalized.isBlank()) {
            return listOf(
                ReaderPage(
                    pageIndex = firstPageIndex,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapter.title,
                    text = "",
                    startOffset = 0,
                    endOffset = 0,
                    semanticBlocks = chapter.semanticBlocks
                )
            )
        }

        val pages = mutableListOf<ReaderPage>()
        var start = 0
        while (start < normalized.length) {
            val rawEnd = (start + charsPerPage).coerceAtMost(normalized.length)
            val end = findPageBreak(normalized, start, rawEnd)
            pages.add(
                ReaderPage(
                    pageIndex = firstPageIndex + pages.size,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapter.title,
                    text = normalized.substring(start, end).trim(),
                    startOffset = start,
                    endOffset = end,
                    semanticBlocks = chapter.semanticBlocks.filter { block ->
                        val textBlock = block as? SemanticTextBlock ?: return@filter true
                        val blockStart = textBlock.startCharOffsetInSource
                        val blockEnd = blockStart + textBlock.text.length
                        blockStart < end && blockEnd >= start
                    }
                )
            )
            start = end
            while (start < normalized.length && normalized[start].isWhitespace()) {
                start++
            }
        }
        return pages
    }

    private fun findPageBreak(text: String, start: Int, rawEnd: Int): Int {
        if (rawEnd >= text.length) return text.length
        val paragraphBreak = text.lastIndexOf("\n\n", rawEnd).takeIf { it > start + 300 }
        if (paragraphBreak != null) return paragraphBreak
        val sentenceBreak = text.lastIndexOfAny(charArrayOf('.', '!', '?'), rawEnd - 1).takeIf { it > start + 300 }
        if (sentenceBreak != null) return sentenceBreak + 1
        val wordBreak = text.lastIndexOf(' ', rawEnd - 1).takeIf { it > start + 120 }
        return wordBreak ?: rawEnd
    }

    private fun estimateCharsPerPage(
        settings: ReaderSettings,
        viewportWidth: Int,
        viewportHeight: Int
    ): Int {
        // The viewport is in pixels while font size, leading and margins are in
        // dp/sp. Convert once, or the estimate silently multiplies capacity by
        // density squared (3x3 on a phone) and under-counts pages by ~2-4x,
        // which made the measured layout visibly jump when it replaced the
        // first-paint estimate.
        val densityScale = density.takeIf { it.isFinite() && it > 0f } ?: 1f
        val fontScaleValue = fontScale.takeIf { it.isFinite() && it > 0f } ?: 1f
        val textScale = densityScale * fontScaleValue
        val usableWidth = (viewportWidth - settings.resolvedHorizontalMargin * 2f * densityScale)
            .coerceAtLeast(360f)
        val usableHeight = (viewportHeight - settings.resolvedVerticalMargin * 2f * densityScale)
            .coerceAtLeast(360f)
        val averageCharWidth = settings.sharedNativeFontSizeSp() * textScale * 0.55f
        // Native pagination leading, Android benchmark parity: the estimate has to
        // use the leading the measured paginator draws with.
        val lineHeight = settings.sharedPaginationBaseLineHeightSp() * textScale
        val charsPerLine = (usableWidth / averageCharWidth).toInt().coerceAtLeast(35)
        val linesPerPage = (usableHeight / lineHeight).toInt().coerceAtLeast(12)
        return (charsPerLine * linesPerPage).coerceIn(300, 4_500)
    }
}
