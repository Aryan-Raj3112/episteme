package com.aryan.reader.shared.reader

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aryan.reader.paginatedreader.BlockStyle
import com.aryan.reader.paginatedreader.BlockStyleReset
import com.aryan.reader.paginatedreader.BoxBorders
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.SemanticImage
import com.aryan.reader.paginatedreader.SemanticParagraph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedMeasuredEpubPaginatorTest {

    @Test
    fun `two page geometry caps each page to rendered page width on wide viewports`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                margin = 48,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE
            ),
            viewport = ReaderViewportSpec(widthPx = 2_400, heightPx = 1_200)
        )

        assertEquals(760, geometry.pageWidthPx)
        assertEquals(1_104, geometry.pageHeightPx)
    }

    @Test
    fun `two page geometry subtracts margins inside each rendered page on constrained viewports`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE
            ),
            viewport = ReaderViewportSpec(widthPx = 1_300, heightPx = 900)
        )

        assertEquals(480, geometry.pageWidthPx)
        assertEquals(820, geometry.pageHeightPx)
    }

    @Test
    fun `paginated single page geometry fills the viewport width like the android benchmark`() {
        val singlePageGeometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.SINGLE
            ),
            viewport = ReaderViewportSpec(widthPx = 1_300, heightPx = 900)
        )

        assertEquals(760, singlePageGeometry.pageWidthPx)
        assertEquals(820, singlePageGeometry.pageHeightPx)
    }

    @Test
    fun `paginated single page geometry uses full viewport width when narrower than configured page width`() {
        val singlePageGeometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.SINGLE
            ),
            viewport = ReaderViewportSpec(widthPx = 600, heightPx = 900)
        )

        assertEquals(440, singlePageGeometry.pageWidthPx)
        assertEquals(820, singlePageGeometry.pageHeightPx)
    }

    @Test
    fun `uncapped mobile page width fills wide viewports like the android benchmark`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.SINGLE
            ).withUncappedPageWidth(),
            viewport = ReaderViewportSpec(widthPx = 1_300, heightPx = 900)
        )

        assertEquals(1_140, geometry.pageWidthPx)
        assertEquals(820, geometry.pageHeightPx)
    }

    @Test
    fun `uncapped mobile page width fills ipad viewports with default margins`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.SINGLE
            ).withUncappedPageWidth(),
            viewport = ReaderViewportSpec(widthPx = 1_024, heightPx = 1_366)
        )

        assertEquals(992, geometry.pageWidthPx)
        assertEquals(1_334, geometry.pageHeightPx)
    }

    @Test
    fun `uncapped mobile page width stays overflow safe under display scale`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 0,
                verticalMargin = 0
            ).withUncappedPageWidth(),
            viewport = ReaderViewportSpec(widthPx = 1_900, heightPx = 860),
            densityScale = 4f
        )

        assertEquals(1_900, geometry.pageWidthPx)
        assertEquals(860, geometry.pageHeightPx)
    }

    @Test
    fun `paginated two page geometry keeps half viewport spread slot per page`() {
        val twoPageGeometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE
            ),
            viewport = ReaderViewportSpec(widthPx = 1_300, heightPx = 900)
        )

        assertEquals(480, twoPageGeometry.pageWidthPx)
        assertEquals(820, twoPageGeometry.pageHeightPx)
    }

    @Test
    fun `two page geometry honors a custom spread gutter`() {
        val zeroGapGeometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 40,
                readingMode = ReaderReadingMode.PAGINATED,
                pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE,
                pageSpreadGutterDp = 0f
            ),
            viewport = ReaderViewportSpec(widthPx = 1_300, heightPx = 900)
        )

        assertEquals(490, zeroGapGeometry.pageWidthPx)
        assertEquals(820, zeroGapGeometry.pageHeightPx)
    }

    @Test
    fun `geometry does not invent minimum page space beyond the rendered viewport`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 80,
                verticalMargin = 120
            ),
            viewport = ReaderViewportSpec(widthPx = 300, heightPx = 220)
        )

        assertEquals(140, geometry.pageWidthPx)
        assertEquals(1, geometry.pageHeightPx)
    }

    @Test
    fun `geometry scales css-sized page settings to measured desktop pixels`() {
        val geometry = measuredPageGeometryFor(
            settings = ReaderSettings(
                pageWidth = 760,
                horizontalMargin = 0,
                verticalMargin = 0
            ),
            viewport = ReaderViewportSpec(widthPx = 1_900, heightPx = 860),
            densityScale = 1.25f
        )

        assertEquals(950, geometry.pageWidthPx)
        assertEquals(860, geometry.pageHeightPx)
    }

    @Test
    fun `paragraph split trims whitespace and prepares continuation styling`() {
        val paragraph = SemanticParagraph(
            text = "Alpha beta  gamma delta",
            spans = emptyList(),
            style = CssStyle(
                paragraphStyle = ParagraphStyle(
                    textIndent = TextIndent(firstLine = 24.sp, restLine = 8.sp)
                ),
                blockStyle = BlockStyle(
                    margin = BoxBorders(top = 12.dp)
                )
            ),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = 100,
            blockIndex = 7
        )

        val split = assertNotNull(splitSemanticTextBlockAtOffsetForPagination(paragraph, 11))

        assertEquals("Alpha beta", split.first.text)
        assertEquals(100, split.first.startCharOffsetInSource)
        assertEquals("gamma delta", split.second.text)
        assertEquals(112, split.second.startCharOffsetInSource)
        assertEquals(
            TextIndent(firstLine = 0.sp, restLine = 8.sp),
            split.second.style.paragraphStyle.textIndent
        )
        assertEquals(0.dp, split.second.style.blockStyle.margin.top)
    }

    @Test
    fun `measurement paragraph style keeps css indent hyphenation and android justify rule`() {
        val paragraph = SemanticParagraph(
            text = "Indented paragraph",
            spans = emptyList(),
            style = CssStyle(
                paragraphStyle = ParagraphStyle(
                    textAlign = TextAlign.Justify,
                    textIndent = TextIndent(firstLine = 20.sp, restLine = 4.sp)
                ),
                hyphens = "auto"
            ),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = 0,
            blockIndex = 1
        )

        val defaultAlignStyle = paragraph.toMeasurementParagraphStyleForPagination(TextAlign.Start)
        val forcedJustifyStyle = paragraph.toMeasurementParagraphStyleForPagination(TextAlign.Justify)

        assertEquals(TextAlign.Left, defaultAlignStyle.textAlign)
        assertEquals(TextAlign.Justify, forcedJustifyStyle.textAlign)
        assertEquals(TextIndent(firstLine = 20.sp, restLine = 4.sp), defaultAlignStyle.textIndent)
        assertEquals(Hyphens.Auto, defaultAlignStyle.hyphens)
    }

    @Test
    fun `a book that zeroes paragraph margins keeps them zero on the measured page`() {
        // Standard Ebooks resets `p { margin: 0 }`; the WebView then runs paragraphs
        // together. Pagination must not recover the reader's default gap for a margin
        // the publication declared, or pages end early and never match the WebView.
        val declaredZero = BlockStyle(
            margin = BoxBorders(top = 0.dp, bottom = 0.dp),
            explicitZero = BlockStyleReset.MARGIN_TOP or BlockStyleReset.MARGIN_BOTTOM
        )

        assertEquals(0, measuredBottomMarginPx(declaredZero, fallbackSpacingPx = 42) { it.value.toInt() })
        assertEquals(
            0,
            measuredCollapsedGapPx(declaredZero, declaredZero, fallbackSpacingPx = 42) { it.value.toInt() }
        )
    }

    @Test
    fun `an unspecified margin still gets the reader fallback gap`() {
        val undeclared = BlockStyle()

        assertEquals(42, measuredBottomMarginPx(undeclared, fallbackSpacingPx = 42) { it.value.toInt() })
        assertEquals(
            42,
            measuredCollapsedGapPx(undeclared, undeclared, fallbackSpacingPx = 42) { it.value.toInt() }
        )
    }

    @Test
    fun `a declared margin wins over the fallback gap`() {
        val declared = BlockStyle(margin = BoxBorders(top = 4.dp, bottom = 6.dp))

        assertEquals(6, measuredBottomMarginPx(declared, fallbackSpacingPx = 42) { it.value.toInt() })
        assertEquals(
            6,
            measuredCollapsedGapPx(declared, declared, fallbackSpacingPx = 42) { it.value.toInt() }
        )
    }

    @Test
    fun `pagination stack collapses adjacent margins and can ignore trailing bottom margin`() {
        val items = listOf(
            PaginationStackItem(contentHeightPx = 100, marginTopPx = 18, marginBottomPx = 18),
            PaginationStackItem(contentHeightPx = 80, marginTopPx = 18, marginBottomPx = 18)
        )

        assertEquals(
            216,
            collapsedPaginationStackHeight(items, includeTrailingBottomMargin = false)
        )
        assertEquals(
            234,
            collapsedPaginationStackHeight(items, includeTrailingBottomMargin = true)
        )
    }

    @Test
    fun `pagination stack prefix fitting includes trailing bottom margin`() {
        val items = listOf(
            PaginationStackItem(contentHeightPx = 100, marginTopPx = 10, marginBottomPx = 30),
            PaginationStackItem(contentHeightPx = 80, marginTopPx = 10, marginBottomPx = 30)
        )

        assertEquals(
            1,
            paginationStackPrefixCountThatFits(
                items = items,
                availableHeightPx = 220,
                includeTrailingBottomMargin = true
            )
        )
        assertEquals(
            2,
            paginationStackPrefixCountThatFits(
                items = items,
                availableHeightPx = 220,
                includeTrailingBottomMargin = false
            )
        )
    }

    @Test
    fun `hideImages measures image blocks as zero height like the android benchmark`() {
        val settings = ReaderSettings(readingMode = ReaderReadingMode.PAGINATED)
        val hiddenSettings = settings.copy(hideImages = true)
        val image = SemanticImage(
            path = "cover.png",
            altText = "Cover",
            intrinsicWidth = 1200f,
            intrinsicHeight = 800f,
            style = CssStyle(),
            elementId = "cover",
            cfi = "epubcfi(/6/4)"
        )
        val geometry = measuredPageGeometryFor(hiddenSettings, ReaderViewportSpec(widthPx = 900, heightPx = 700))

        val visibleSize = measureImageSize(image, geometry, settings, maxWidthPx = 804, density = Density(1f))
        val hiddenSize = measureImageSize(image, geometry, hiddenSettings, maxWidthPx = 804, density = Density(1f))

        assertTrue(visibleSize.second > 0)
        assertEquals(0 to 0, hiddenSize)
    }
}
