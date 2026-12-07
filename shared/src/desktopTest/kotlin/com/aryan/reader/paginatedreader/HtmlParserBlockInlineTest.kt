package com.aryan.reader.paginatedreader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A book that wants a two-line heading or a run of lines in one paragraph writes
 * inline elements and makes them blocks. The paginated engine renders the
 * paragraph as one run, so the break has to be written into the text; without
 * it the parts joined into one line.
 */
class HtmlParserBlockInlineTest {

    @Test
    fun `display block span breaks the line before and after itself`() {
        val blocks = parse(
            html = "<h1><span class=\"ti-first\">Navigation:</span> <span class=\"ti-second\">Map &amp; Compass</span></h1>",
            css = ".ti-first, .ti-second { display: block }"
        )
        assertEquals("Navigation:\nMap & Compass", (blocks.single() as SemanticHeader).text)
    }

    @Test
    fun `inline-block stays on the line`() {
        val blocks = parse(
            html = "<p>before <span class=\"chip\">chip</span> after</p>",
            css = ".chip { display: inline-block }"
        )
        assertEquals("before chip after", (blocks.single() as SemanticParagraph).text)
    }

    @Test
    fun `a hidden block element leaves no break behind`() {
        val blocks = parse(
            html = "<h1><span class=\"visually-hidden\">Hidden</span><span>Visible</span></h1>",
            css = ".visually-hidden { display: none }"
        )
        assertEquals("Visible", (blocks.single() as SemanticHeader).text)
    }

    private fun parse(html: String, css: String? = null): List<SemanticBlock> {
        val density = Density(1f)
        val constraints = Constraints(maxWidth = 400, maxHeight = 800)
        val cssRules = if (css == null) {
            OptimizedCssRules()
        } else {
            OptimizedCssRules().merge(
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
            cssRules = cssRules,
            textStyle = TextStyle(fontSize = 16.sp),
            chapterAbsPath = "OEBPS/chapter1.xhtml",
            extractionBasePath = "",
            density = density,
            fontFamilyMap = emptyMap(),
            constraints = constraints
        )
    }
}
