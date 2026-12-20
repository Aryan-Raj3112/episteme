package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.SemanticParagraph
import com.aryan.reader.shared.HighlightColor
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.ReaderExternalLookupAction
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderPageSpreadMode
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import androidx.compose.ui.graphics.toArgb

class SharedNativePaginatedReaderInteractionTest {
    @Test
    fun `paginated spread page slot only applies to two page spread mode`() {
        val single = ReaderSettings(
            readingMode = ReaderReadingMode.PAGINATED,
            pageSpreadMode = ReaderPageSpreadMode.SINGLE
        )
        val spread = single.copy(pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE)
        val vertical = single.copy(readingMode = ReaderReadingMode.VERTICAL)

        assertEquals(false, single.usesNativePaginatedSpreadPageSlot())
        assertEquals(true, spread.usesNativePaginatedSpreadPageSlot())
        assertEquals(false, vertical.usesNativePaginatedSpreadPageSlot())
    }

    @Test
    fun `page chrome only shows for slots narrower than the reader width`() {
        val fullBleed = SharedNativePageRenderGeometry(
            readerWidthPx = 1_179,
            readerHeightPx = 2_000,
            pageOuterWidthPx = 1_179,
            pageContentWidthPx = 1_035,
            pageContentHeightPx = 1_904,
            pageGapPx = 84,
            horizontalMarginPx = 72,
            verticalMarginPx = 48,
            configuredPageWidthPx = 2_280,
            visiblePageCount = 1,
            spreadMode = "SINGLE"
        )
        val spreadSlot = fullBleed.copy(pageOuterWidthPx = 547, visiblePageCount = 2, spreadMode = "TWO_PAGE")

        assertEquals(false, fullBleed.showsPageChrome)
        assertEquals(true, spreadSlot.showsPageChrome)
    }

    @Test
    fun `mobile spread renders flat like android while desktop keeps card chrome`() {
        val spreadSlot = SharedNativePageRenderGeometry(
            readerWidthPx = 1_179,
            readerHeightPx = 2_000,
            pageOuterWidthPx = 547,
            pageContentWidthPx = 475,
            pageContentHeightPx = 1_904,
            pageGapPx = 84,
            horizontalMarginPx = 72,
            verticalMarginPx = 48,
            configuredPageWidthPx = 2_280,
            visiblePageCount = 2,
            spreadMode = "TWO_PAGE"
        )

        // Desktop benchmark: card chrome on narrow spread slots.
        assertEquals(true, sharedPaginatedPageChromeVisible(spreadSlot, pageChromeEnabled = true))
        // Mobile (iOS/Android shared): flat full-bleed pages, crease only.
        assertEquals(false, sharedPaginatedPageChromeVisible(spreadSlot, pageChromeEnabled = false))
    }

    @Test
    fun `native selection lookup actions match vertical reader actions`() {
        assertEquals(ReaderExternalLookupAction.DICTIONARY, SharedNativeReaderSelectionAction.DEFINE.externalLookupActionOrNull())
        assertEquals(ReaderExternalLookupAction.DICTIONARY, SharedNativeReaderSelectionAction.DICTIONARY.externalLookupActionOrNull())
        assertEquals(ReaderExternalLookupAction.TRANSLATE, SharedNativeReaderSelectionAction.TRANSLATE.externalLookupActionOrNull())
        assertEquals(ReaderExternalLookupAction.SEARCH, SharedNativeReaderSelectionAction.SEARCH.externalLookupActionOrNull())
        assertNull(SharedNativeReaderSelectionAction.SPEAK.externalLookupActionOrNull())
        assertNull(SharedNativeReaderSelectionAction.NOTE.externalLookupActionOrNull())
    }

    @Test
    fun `dict action uses AI only when AI is available and Smart AI engine selected`() {
        // Android parity (PdfViewerScreen.onDictionaryLookup): the single "Dict"
        // action opens the in-app AI definition only when AI is available AND the
        // persisted engine preference picks the online dictionary (Smart AI).
        assertEquals(false, sharedDictActionUsesAi(aiAvailable = false, usesAiDictionary = true))
        assertEquals(false, sharedDictActionUsesAi(aiAvailable = true, usesAiDictionary = false))
        assertEquals(true, sharedDictActionUsesAi(aiAvailable = true, usesAiDictionary = true))
    }

    @Test
    fun `paginated edge taps follow reading direction`() {
        assertEquals(SharedPaginatedTapAction.PREVIOUS_PAGE, sharedPaginatedTapAction(0.1f, true, false))
        assertEquals(SharedPaginatedTapAction.NEXT_PAGE, sharedPaginatedTapAction(0.9f, true, false))
        assertEquals(SharedPaginatedTapAction.NEXT_PAGE, sharedPaginatedTapAction(0.1f, true, true))
        assertEquals(SharedPaginatedTapAction.PREVIOUS_PAGE, sharedPaginatedTapAction(0.9f, true, true))
    }

    @Test
    fun `paginated center and disabled tap navigation toggle chrome`() {
        assertEquals(SharedPaginatedTapAction.TOGGLE_CHROME, sharedPaginatedTapAction(0.5f, true, false))
        assertEquals(SharedPaginatedTapAction.TOGGLE_CHROME, sharedPaginatedTapAction(0.1f, false, false))
    }

    @Test
    fun `reader tap only clears an active selection and never also toggles chrome`() {
        assertEquals(SharedNativeReaderTapAction.READER_TAP, sharedNativeReaderTapAction(hasActiveSelection = false))
        assertEquals(SharedNativeReaderTapAction.CLEAR_SELECTION, sharedNativeReaderTapAction(hasActiveSelection = true))
    }

    @Test
    fun `text tap fraction feeds the paginated zone router`() {
        // Body-text taps report a text-relative fraction so edge zones turn
        // pages instead of toggling chrome; out-of-bounds taps clamp.
        assertEquals(0.1f, sharedNativeTapHorizontalFraction(36f, 360f))
        assertEquals(0.9f, sharedNativeTapHorizontalFraction(324f, 360f))
        assertEquals(0f, sharedNativeTapHorizontalFraction(-12f, 360f))
        assertEquals(1f, sharedNativeTapHorizontalFraction(400f, 360f))
        assertEquals(0.5f, sharedNativeTapHorizontalFraction(10f, 0f))
    }

    @Test
    fun `page transition direction follows pagination direction`() {
        assertEquals(1, sharedPaginatedTransitionDirection(2, 3, false))
        assertEquals(-1, sharedPaginatedTransitionDirection(3, 2, false))
        assertEquals(-1, sharedPaginatedTransitionDirection(2, 3, true))
        assertEquals(1, sharedPaginatedTransitionDirection(3, 2, true))
        assertEquals(0, sharedPaginatedTransitionDirection(2, 2, false))
    }

    @Test
    fun `word selection trims punctuation around long press range`() {
        val range = sharedNativeReaderTrimmedWordRange(
            text = "\"Reader,\" she said.",
            start = 0,
            end = 9
        )

        assertNotNull(range)
        assertEquals(1, range.start)
        assertEquals(7, range.end)
    }

    @Test
    fun `word selection ignores punctuation only range`() {
        val range = sharedNativeReaderTrimmedWordRange(
            text = "...",
            start = 0,
            end = 3
        )

        assertNull(range)
    }

    @Test
    fun `selection gesture key ignores paint-only annotated string changes`() {
        val plain = AnnotatedString("Alpha beta")
        val selected = buildAnnotatedString {
            append("Alpha beta")
            addStyle(SpanStyle(background = Color.Blue), start = 0, end = 5)
        }

        assertEquals(
            sharedNativeReaderSelectionGestureKey("0:1:0", plain),
            sharedNativeReaderSelectionGestureKey("0:1:0", selected)
        )
        assertNotEquals(
            sharedNativeReaderSelectionGestureKey("0:1:0", plain),
            sharedNativeReaderSelectionGestureKey("0:1:0", AnnotatedString("Alpha beta gamma"))
        )
    }

    @Test
    fun `highlight for native selection keeps desktop locator offsets`() {
        val selection = SharedNativeReaderTextSelection(
            chapterIndex = 2,
            pageIndex = 7,
            startOffset = 120,
            endOffset = 136,
            text = "selected passage"
        )

        val highlight = sharedNativeReaderHighlightForSelection(selection, HighlightColor.YELLOW.color.toArgb())

        assertEquals("desktop:2:120:136", highlight.cfi)
        assertEquals(2, highlight.chapterIndex)
        assertEquals(7, highlight.locator.pageIndex)
        assertEquals(120, highlight.locator.startOffset)
        assertEquals(136, highlight.locator.endOffset)
        assertEquals("selected passage", highlight.locator.textQuote)
    }

    @Test
    fun `highlight for block selection keeps android style cfi and locator offsets`() {
        val selection = SharedNativeReaderTextSelection(
            chapterIndex = 1,
            pageIndex = 4,
            startOffset = 105,
            endOffset = 220,
            text = "selected across blocks",
            startPageIndex = 4,
            endPageIndex = 4,
            startBlockIndex = 8,
            endBlockIndex = 10,
            startBlockCharOffset = 100,
            endBlockCharOffset = 200,
            startLocalOffset = 5,
            endLocalOffset = 20,
            startBaseCfi = "/4/2/8",
            endBaseCfi = "/4/2/10"
        )

        val highlight = sharedNativeReaderHighlightForSelection(selection, HighlightColor.GREEN.color.toArgb())

        assertEquals("/4/2/8:5|/4/2/10:20", highlight.cfi)
        assertEquals(1, highlight.chapterIndex)
        assertEquals(4, highlight.locator.pageIndex)
        assertEquals(105, highlight.locator.startOffset)
        assertEquals(220, highlight.locator.endOffset)
        assertEquals(8, highlight.locator.blockIndex)
        assertEquals(105, highlight.locator.charOffset)
        assertEquals("selected across blocks", highlight.locator.textQuote)
    }

    @Test
    fun `native paginated keeps cfi highlights visible only on anchored page`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:3|/4/2:8",
            text = "alpha",
            color = HighlightColor.YELLOW,
            chapterIndex = 2
        )
        val page = ReaderPage(
            pageIndex = 20,
            chapterIndex = 2,
            chapterTitle = "Chapter",
            text = "alpha beta",
            startOffset = 100,
            endOffset = 110,
            semanticBlocks = listOf(
                SemanticParagraph(
                    text = "alpha beta",
                    spans = emptyList(),
                    style = CssStyle(),
                    elementId = null,
                    cfi = "/4/2",
                    startCharOffsetInSource = 100,
                    blockIndex = 7
                )
            )
        )
        val unrelatedPage = ReaderPage(
            pageIndex = 21,
            chapterIndex = 2,
            chapterTitle = "Chapter",
            text = "alpha beta",
            startOffset = 200,
            endOffset = 210,
            semanticBlocks = listOf(
                SemanticParagraph(
                    text = "alpha beta",
                    spans = emptyList(),
                    style = CssStyle(),
                    elementId = null,
                    cfi = "/4/4",
                    startCharOffsetInSource = 200,
                    blockIndex = 8
                )
            )
        )

        val visible = sharedNativeVisibleHighlightsForPage(listOf(highlight), page)
        val unrelatedVisible = sharedNativeVisibleHighlightsForPage(listOf(highlight), unrelatedPage)

        assertEquals(listOf(highlight), visible)
        assertEquals(emptyList(), unrelatedVisible)
    }

    @Test
    fun `native highlight mapping prefers locator offsets before cfi offsets`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:0|/4/2:5",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            locator = ReaderLocator(
                chapterIndex = 0,
                startOffset = 8,
                endOffset = 14,
                textQuote = "target",
                cfi = "/4/2:0|/4/2:5"
            )
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            textStartOffset = 0,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }

    @Test
    fun `native highlight mapping can use source cfi when locator offsets miss block range`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:8|/4/2:14",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            locator = ReaderLocator(
                chapterIndex = 0,
                startOffset = 108,
                endOffset = 114,
                textQuote = "target",
                cfi = "/4/2:8|/4/2:14"
            )
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            textStartOffset = 300,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }

    @Test
    fun `native highlight mapping ignores block local offsets on sibling cfi blocks`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:8|/4/2:14",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            locator = ReaderLocator(
                chapterIndex = 0,
                startOffset = 8,
                endOffset = 14,
                blockIndex = 42,
                charOffset = 8,
                textQuote = "target",
                cfi = "/4/2:8|/4/2:14"
            )
        )

        val selectedRange = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            blockIndex = 42,
            blockCharOffset = 0,
            textStartOffset = 0,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )
        val siblingRange = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/4",
            blockIndex = 43,
            blockCharOffset = 0,
            textStartOffset = 0,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, selectedRange?.start)
        assertEquals(14, selectedRange?.end)
        assertNull(siblingRange)
    }

    @Test
    fun `native highlight mapping can use android style block locator`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "android-locator:0:42:108",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            locator = ReaderLocator(
                chapterIndex = 0,
                blockIndex = 42,
                charOffset = 108,
                textQuote = "target",
                cfi = "android-locator:0:42:108"
            )
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            blockIndex = 42,
            blockCharOffset = 100,
            textStartOffset = 100,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }

    @Test
    fun `native highlight mapping prefers block locator before overlapping offsets`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "android-locator:0:42:108",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            locator = ReaderLocator(
                chapterIndex = 0,
                startOffset = 0,
                endOffset = 6,
                blockIndex = 42,
                charOffset = 108,
                textQuote = "target",
                cfi = "android-locator:0:42:108"
            )
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            blockIndex = 42,
            blockCharOffset = 100,
            textStartOffset = 0,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }

    @Test
    fun `native highlight mapping treats source cfi offsets as block local`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:8|/4/2:14",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            textStartOffset = 100,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }

    @Test
    fun `native highlight mapping still accepts legacy absolute cfi offsets`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "/4/2:108|/4/2:114",
            text = "target",
            color = HighlightColor.YELLOW,
            chapterIndex = 0
        )

        val range = sharedNativeHighlightRangeForBlock(
            highlight = highlight,
            blockCfi = "/4/2",
            textStartOffset = 100,
            textLength = "prefix  target suffix".length,
            text = "prefix  target suffix"
        )

        assertEquals(8, range?.start)
        assertEquals(14, range?.end)
    }
}
