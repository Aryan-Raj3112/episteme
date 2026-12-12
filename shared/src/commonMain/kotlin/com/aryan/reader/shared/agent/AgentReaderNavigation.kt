package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.reader.PaginatedReaderState
import com.aryan.reader.shared.reader.ReaderEngine
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderSessionState
import com.aryan.reader.shared.reader.ReaderSpreadLayout

/** Shared navigation over a reader session, so an agent's move means one thing on every host. */

/**
 * A navigation request, applied to a window's session.
 *
 * The move goes through the engine the UI itself uses, so the locator, the jump history and
 * the spread layout end up exactly as they would from a person's gesture. Aiming at a page
 * is a page move; aiming at a chapter or a locator keeps the text position, which is what
 * bookmarks and highlights are stored against.
 */
fun ReaderSessionState.applyAgentNavigation(
    request: AgentReaderNavigateRequest,
    engine: ReaderEngine,
): ReaderSessionState {
    var session = this
    request.target?.let { target ->
        when (val resolved = resolveAgentNavigationTarget(target)) {
            null -> Unit
            is ResolvedAgentTarget.Page -> session = engine.goToPage(session, resolved.pageIndex)
            is ResolvedAgentTarget.Locator -> session = engine.goToLocator(session, resolved.locator)
        }
    }
    val turns = request.pages ?: 0
    if (turns != 0) {
        val beyond = pageAfterTurns(turns)
        if (beyond != null && beyond != session.reader.currentPageIndex) {
            session = engine.goToPage(session, beyond)
        }
    }
    if (request.dismissSearch && session.isSearchActive) {
        session = engine.closeSearch(session)
    }
    return session
}

sealed interface ResolvedAgentTarget {
    data class Page(val pageIndex: Int) : ResolvedAgentTarget
    data class Locator(val locator: ReaderLocator) : ResolvedAgentTarget
}

/**
 * Where a target lands. A page wins over a chapter and a chapter over a fraction; a CFI or a
 * locator is taken as given. A chapter that starts part-way down a page keeps its offset, so
 * a jump to a chapter is not silently widened to the top of its page.
 */
fun ReaderSessionState.resolveAgentNavigationTarget(
    target: AgentReaderNavigationTarget,
): ResolvedAgentTarget? {
    val reader = reader
    val pages = reader.pages
    if (pages.isEmpty()) return null
    val pageIndex = target.pageIndex ?: target.pageNumber?.minus(1)
    if (pageIndex != null) {
        return pageIndex.takeIf { it in pages.indices }?.let(ResolvedAgentTarget::Page)
    }
    target.cfi?.trim()?.takeIf { it.isNotEmpty() }?.let { cfi ->
        return ResolvedAgentTarget.Locator(ReaderLocator(cfi = cfi).anchoredToChapter(pages))
    }
    target.locator?.let { return ResolvedAgentTarget.Locator(it.anchoredToChapter(pages)) }
    val chapterIndex = target.chapterIndex ?: target.href?.trim()?.takeIf { it.isNotEmpty() }?.let { href ->
        val chapters = reader.book.chapters
        chapters.indexOfFirst { it.baseHref == href }.takeIf { it >= 0 }
            ?: chapters.indexOfFirst {
                it.baseHref?.let { base -> base == href || base.endsWith("/$href") || base.endsWith(href) } == true
            }.takeIf { it >= 0 }
    }
    if (chapterIndex != null) {
        return chapterIndex.takeIf { it in reader.book.chapters.indices }?.let { chapter ->
            ResolvedAgentTarget.Locator(ReaderLocator(chapterIndex = chapter).anchoredToChapter(pages))
        }
    }
    val fraction = target.fraction ?: return null
    return reader.pageAtFraction(fraction.coerceIn(0f, 1f))?.let(ResolvedAgentTarget::Page)
}

/**
 * A locator that names only a chapter gains the page that chapter starts on: the engine
 * resolves text ranges and page indices, and neither alone can answer "chapter 4" in a book
 * that was laid out from somewhere else.
 */
fun ReaderLocator.anchoredToChapter(pages: List<ReaderPage>): ReaderLocator {
    val chapterIndex = chapterIndex ?: return this
    if (pageIndex != null || hasTextRange || blockIndex != null) return this
    val page = pages.firstOrNull { it.chapterIndex == chapterIndex } ?: return this
    return copy(pageIndex = page.pageIndex)
}

/**
 * The page [fraction] of the way through the book, measured by text rather than by page
 * count: chapters differ widely in length, so a page fraction claims a position the reader
 * would not recognise on the page it landed on.
 */
fun PaginatedReaderState.pageAtFraction(fraction: Float): Int? {
    val pages = this.pages
    if (pages.isEmpty()) return null
    if (pages.size == 1) return 0
    val total = book.chapters.sumOf { it.plainText.length }.coerceAtLeast(1)
    val character = (total * fraction).toInt()
    var consumed = 0
    for ((chapterIndex, chapter) in book.chapters.withIndex()) {
        val length = chapter.plainText.length
        if (character <= consumed + length) {
            val offset = (character - consumed).coerceIn(0, length)
            val page = pages.firstOrNull { it.chapterIndex == chapterIndex && offset < it.endOffset }
                ?: pages.firstOrNull { it.chapterIndex == chapterIndex }
            return (page?.pageIndex ?: pages.lastIndex).coerceIn(pages.indices)
        }
        consumed += length
    }
    return pages.lastIndex
}

/** The page [turns] away from the current one, or null when there is nowhere left to turn. */
fun ReaderSessionState.pageAfterTurns(turns: Int): Int? {
    val reader = reader
    val pages = reader.pages
    if (pages.isEmpty() || turns == 0) return reader.currentPageIndex
    val settings = reader.settings
    val step = if (turns > 0) 1 else -1
    var index = reader.currentPageIndex
    repeat(kotlin.math.abs(turns)) {
        val next = if (step > 0) {
            if (!reader.canGoNext) return index
            ReaderSpreadLayout.nextPageIndex(index, pages.size, settings)
        } else {
            if (!reader.canGoPrevious) return index
            ReaderSpreadLayout.previousPageIndex(index, pages.size, settings)
        }
        if (next == index) return index
        index = next
    }
    return index
}
