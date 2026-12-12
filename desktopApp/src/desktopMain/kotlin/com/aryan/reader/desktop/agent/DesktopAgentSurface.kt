package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopReaderWindowContent
import com.aryan.reader.desktop.DesktopPdfDocument
import com.aryan.reader.desktop.DesktopReaderWindowState
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.agent.AgentBookResolver
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentJobExecutor
import com.aryan.reader.shared.agent.AgentReaderContext
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderNavigationTarget
import com.aryan.reader.shared.agent.AgentReaderPosition
import com.aryan.reader.shared.agent.AgentReaderRecord
import com.aryan.reader.shared.agent.FileAgentBookResolver
import com.aryan.reader.shared.reader.PaginatedReaderState
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderSpreadLayout
import com.aryan.reader.shared.pdf.SharedPdfSearchResult
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.ReaderEngine
import com.aryan.reader.shared.reader.ReaderSessionState
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The status a record reports while the book is still being loaded. */
internal const val DesktopReaderRecordOpening = "opening"

/**
 * What the app's reader windows look like to an agent: one record per window, in the order
 * the windows are stacked, with the focused one marked.
 *
 * Records are built from the live window states, so a page turn an agent triggers is the
 * same change a person would see; nothing is cached, and nothing can go stale.
 */
internal fun desktopAgentReaderContext(
    windows: List<DesktopReaderWindowState>,
    focusedWindowId: String?,
): AgentReaderContext = AgentReaderContext(
    records = windows.map { window -> window.toAgentRecord(focused = window.id == focusedWindowId) },
)

private fun DesktopReaderWindowState.toAgentRecord(focused: Boolean): AgentReaderRecord {
    val title = opening.title
    val format = opening.formatLabel
    return when (val current = content) {
        DesktopReaderWindowContent.Opening -> AgentReaderRecord(
            id = id,
            bookId = bookId,
            format = format,
            title = title,
            status = DesktopReaderRecordOpening,
            focused = focused,
        )
        is DesktopReaderWindowContent.PasswordRequired -> AgentReaderRecord(
            id = id,
            bookId = bookId,
            format = current.book.type.name,
            title = title,
            status = "password",
            focused = focused,
        )
        is DesktopReaderWindowContent.Pdf -> AgentReaderRecord(
            id = id,
            bookId = bookId,
            format = current.book.type.name,
            title = title,
            status = "pdf",
            focused = focused,
            position = AgentReaderPosition(
                pageIndex = current.book.lastPageIndex,
                pageNumber = current.book.lastPageIndex?.plus(1),
                pageCount = current.document.pageCount,
                locator = current.book.readerPosition,
            ),
        )
        is DesktopReaderWindowContent.Text -> {
            val session = current.session
            val reader = session.reader
            val page = reader.currentPage
            AgentReaderRecord(
                id = id,
                bookId = bookId,
                format = current.book.type.name,
                title = title,
                status = "text",
                focused = focused,
                position = AgentReaderPosition(
                    pageIndex = reader.currentPageIndex,
                    pageNumber = reader.currentPageIndex + 1,
                    pageCount = reader.pages.size,
                    chapterIndex = page?.chapterIndex,
                    chapterTitle = page?.chapterTitle,
                    progressPercent = reader.progress,
                    locator = session.navigationLocator,
                    readingMode = reader.settings.readingMode.name.lowercase(),
                ),
                bookmarks = session.bookmarks.size,
                highlights = session.highlights.size,
            )
        }
    }
}

/**
 * A navigation request, applied to a window's session.
 *
 * The move goes through the engine the UI itself uses, so the locator, the jump history and
 * the spread layout end up exactly as they would from a person's gesture. Aiming at a page
 * is a page move; aiming at a chapter or a locator keeps the text position, which is what
 * bookmarks and highlights are stored against.
 */
internal fun DesktopReaderWindowContent.Text.applyAgentNavigation(
    request: AgentReaderNavigateRequest,
    engine: ReaderEngine,
): ReaderSessionState {
    var session = this.session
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

internal sealed interface ResolvedAgentTarget {
    data class Page(val pageIndex: Int) : ResolvedAgentTarget
    data class Locator(val locator: ReaderLocator) : ResolvedAgentTarget
}

/**
 * Where a target lands. A page wins over a chapter and a chapter over a fraction; a CFI or a
 * locator is taken as given. A chapter that starts part-way down a page keeps its offset, so
 * a jump to a chapter is not silently widened to the top of its page.
 */
internal fun DesktopReaderWindowContent.Text.resolveAgentNavigationTarget(
    target: AgentReaderNavigationTarget,
): ResolvedAgentTarget? {
    val reader = session.reader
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
internal fun ReaderLocator.anchoredToChapter(pages: List<ReaderPage>): ReaderLocator {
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
internal fun PaginatedReaderState.pageAtFraction(fraction: Float): Int? {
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
internal fun DesktopReaderWindowContent.Text.pageAfterTurns(turns: Int): Int? {
    val reader = session.reader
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

/**
 * The seam between the agent threads and the composition.
 *
 * Every accessor runs on the AWT event thread: the reader windows are Compose state and may
 * only be read or written there. Effects are applied immediately — they change that state
 * and start the app's own coroutines — so nothing here waits while inside the AWT thread.
 */
internal open class DesktopAgentSurface(
    private val contextProvider: () -> AgentReaderContext,
    private val openAction: (bookId: String, password: String?, force: Boolean) -> Unit,
    private val focusAction: (readerId: String) -> Unit,
    private val navigateAction: (readerId: String, request: AgentReaderNavigateRequest) -> AgentReaderRecord?,
    private val closeAction: (readerIds: List<String>) -> Unit,
    private val openBookProvider: (bookId: String) -> SharedEpubBook?,
    val jobs: AgentJobExecutor? = null,
    private val pdfProvider: (bookId: String) -> DesktopPdfDocument? = { null },
    private val pdfSearcher: (BookItem, String) -> List<SharedPdfSearchResult> = { book, _ ->
        throw AgentFailure.unsupported("This host cannot search ${book.type.name} books.", field = "book")
    },
) {

    /** The open viewer for [bookId], when one is showing it. */
    suspend fun pagesForPdf(bookId: String): DesktopPdfDocument? = onAwt { pdfProvider(bookId) }

    /** Searches a book no reader window has open, through the viewer's text index. */
    suspend fun searchClosedPdf(book: BookItem, query: String): List<SharedPdfSearchResult> =
        withContext(Dispatchers.IO) { pdfSearcher(book, query) }

    suspend fun context(): AgentReaderContext = onAwt(block = contextProvider)

    suspend fun open(bookId: String, password: String?, force: Boolean) =
        onAwt { openAction(bookId, password, force) }

    suspend fun focus(readerId: String) = onAwt { focusAction(readerId) }

    suspend fun navigate(readerId: String, request: AgentReaderNavigateRequest): AgentReaderRecord? =
        onAwt { navigateAction(readerId, request) }

    suspend fun close(readerIds: List<String>) = onAwt { closeAction(readerIds) }

    /** The book's text: the window's live copy when it is open, else its file. */
    suspend fun loadBook(bookId: String, book: BookItem): SharedEpubBook =
        onAwt { openBookProvider(bookId) } ?: FileAgentBookResolver.forDesktop().loadBook(bookId, book)

    private suspend fun <T> onAwt(block: () -> T): T = withContext(Dispatchers.IO) {
        if (SwingUtilities.isEventDispatchThread()) return@withContext block()
        val future = CompletableFuture<T>()
        runCatching {
            SwingUtilities.invokeLater {
                runCatching { future.complete(block()) }
                    .onFailure { error -> future.completeExceptionally(error) }
            }
        }.onFailure { error ->
            // The event queue is gone: the app is shutting down.
            future.completeExceptionally(error)
        }
        future.get(20, TimeUnit.SECONDS)
    }
}

/** Resolves a book for reads that never touch a window. */
internal class DesktopAgentBookResolver(
    private val surface: DesktopAgentSurface,
) : AgentBookResolver {

    override suspend fun loadBook(bookId: String, book: BookItem): SharedEpubBook =
        surface.loadBook(bookId, book)
}
