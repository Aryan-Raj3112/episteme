package com.aryan.reader.paginatedreader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Bold runs and quotations are the two things a reader notices missing first,
 * so both are pinned end to end: a bold run must carry weight into the span
 * pipeline, and a `blockquote` must keep the box that sets it apart from the
 * body text instead of flattening into an ordinary paragraph.
 */
class HtmlParserEmphasisAndQuoteTest {

    @Test
    fun `strong and b spans carry bold weight`() {
        val paragraph = parse("<p>plain <strong>bold</strong> and <b>also bold</b></p>").
            single() as SemanticParagraph

        val boldRuns = paragraph.spans.filter { it.style.spanStyle.fontWeight == FontWeight.Bold }
        assertEquals(listOf("bold", "also bold"), boldRuns.map { paragraph.text.substring(it.start, it.end) })
    }

    @Test
    fun `blockquote keeps its own box and margins`() {
        val container = parse("<p>plain</p><blockquote><p>quoted</p></blockquote>").
            lastOrNull() as SemanticFlexContainer

        val quote = container.children.single() as SemanticParagraph
        assertEquals("quoted", quote.text)
        assertTrue(container.style.blockStyle.margin.left > 0.dp, "quote keeps its inset")
    }

    @Test
    fun `a container that only declares spacing is not flattened`() {
        // Books mark pulling quotes and poems with a class and a margin alone.
        val blocks = parse("<div class=\"pullquote\"><p>pulled</p></div>", css = ".pullquote { margin-left: 2em }")
        val container = blocks.single() as SemanticFlexContainer
        assertIs<SemanticParagraph>(container.children.single())
        assertTrue(container.style.blockStyle.margin.left > 0.dp)
    }

    @Test
    fun `author paragraph margins beat the user agent`() {
        // Standard Ebooks and plain-text conversions reset `p { margin: 0 }`.
        // Every stylesheet numbers its own rules from zero, so the tie between
        // that rule and the user agent's `p { margin: 1em }` has to be broken by
        // stylesheet order; otherwise the reader adds back the spacing the book
        // removed and paginates differently from the WebView.
        val paragraph = parse("<p>text</p>", css = "p { margin: 0 }").single() as SemanticParagraph

        assertEquals(0.dp, paragraph.style.blockStyle.margin.top)
        assertEquals(0.dp, paragraph.style.blockStyle.margin.bottom)
    }

    @Test
    fun `class matching is case insensitive`() {
        val paragraph = parse("<p class=\"NoIndent\">text</p>", css = ".noindent { text-indent: 0 }").
            single() as SemanticParagraph
        assertEquals(0f, paragraph.style.paragraphStyle.textIndent?.firstLine?.value)
    }

    private fun parse(html: String, css: String? = null): List<SemanticBlock> {
        val density = Density(1f)
        val constraints = Constraints(maxWidth = 400, maxHeight = 800)
        var rules = OptimizedCssRules().merge(
            CssParser.parse(
                cssContent = UserAgentStylesheet.default,
                cssPath = null,
                baseFontSizeSp = 16f,
                density = density.density,
                constraints = constraints,
                isDarkTheme = false,
                adaptThemeColors = false
            ).rules
        )
        if (css != null) {
            rules = rules.merge(
                CssParser.parse(
                    cssContent = css,
                    cssPath = null,
                    baseFontSizeSp = 16f,
                    density = density.density,
                    constraints = constraints,
                    isDarkTheme = false,
                    adaptThemeColors = false
                ).rules
            )
        }
        return htmlToSemanticBlocks(
            html = html,
            cssRules = rules,
            textStyle = TextStyle(fontSize = 16.sp),
            chapterAbsPath = "OEBPS/chapter1.xhtml",
            extractionBasePath = "",
            density = density,
            fontFamilyMap = emptyMap(),
            constraints = constraints
        )
    }
}
