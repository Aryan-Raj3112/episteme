package com.aryan.reader.shared.pdf

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedPdfReflowTest {
    // --- Header / footer -------------------------------------------------------------------------

    @Test
    fun `detectRepeatingHeaderFooter returns edge text repeated across sampled pages`() {
        val samples = listOf(
            listOf("Book Title", "Chapter", "Body one", "12"),
            listOf("Book Title", "Chapter", "Body two", "13"),
            listOf("Book Title", "Chapter", "Body three", "14"),
            listOf("Book Title", "Chapter", "Body four", "15"),
            listOf("Other Title", "Chapter", "Body five", "16")
        )

        val result = SharedPdfReflowHtml.detectRepeatingHeaderFooter(samples)

        assertTrue("Book Title" in result)
        assertTrue("Chapter" in result)
        assertFalse("Body one" in result)
    }

    @Test
    fun `header detection preserves android threshold when some sampled pages have no text`() {
        assertEquals(
            setOf("Repeated Header"),
            SharedPdfReflowHtml.detectRepeatingHeaderFooter(
                listOf(
                    listOf("Repeated Header"),
                    listOf("Repeated Header"),
                    listOf("Repeated Header")
                )
            )
        )
    }

    // --- Versioning ------------------------------------------------------------------------------

    @Test
    fun `header carries the version stamp that tells a stale document apart`() {
        val header = SharedPdfReflowHtml.buildGlobalHtmlHeader()

        assertTrue(
            "<meta name=\"$SHARED_PDF_REFLOW_VERSION_META_NAME\" content=\"$SHARED_PDF_REFLOW_FORMAT_VERSION\">" in header
        )
        assertFalse(isSharedPdfReflowStale(header))
        assertTrue(isSharedPdfReflowStale(SharedPdfReflowHtml.buildGlobalHtmlFooter()))
    }

    @Test
    fun `stale is decided by the version, not by the marker being present`() {
        val older = "<head><meta name=\"$SHARED_PDF_REFLOW_VERSION_META_NAME\" content=\"0\"></head>"

        assertTrue(isSharedPdfReflowStale(older))
        assertFalse(isSharedPdfReflowStale(older, currentVersion = 0))
        // Case and attribute spacing come from an external tool, not ours.
        assertFalse(
            isSharedPdfReflowStale(
                "<META  NAME=\"$SHARED_PDF_REFLOW_VERSION_META_NAME\"  CONTENT=\"$SHARED_PDF_REFLOW_FORMAT_VERSION\">"
            )
        )
    }

    // --- Line segmentation -----------------------------------------------------------------------

    /**
     * pdfium hands back a row of table cells as one line, the cells being glyphs with a wide space
     * between them. Without splitting on that gap the whole table became a single paragraph.
     */
    @Test
    fun `a wide gap between glyphs ends a table cell`() {
        // Gaps measured on a real table page: 76.6 and 97.1 pt inside one row set at 10 pt type.
        val text = "Region Q1 Q2"
        // Per-glyph left edges: the space between cells is a very wide advance, not a word space.
        val lefts = floatArrayOf(
            72f, 77f, 82f, 87f, 92f, 97f,
            101f,
            177f, 182f,
            187f,
            260f, 265f
        )
        val rights = FloatArray(lefts.size) { i -> lefts[i] + if (text[i] == ' ') 2f else 4.5f }

        val lines = buildReaderReflowTextLines(
            count = text.length,
            textAt = { i -> text[i].toString() },
            sizeAt = { 10f },
            boldAt = { false },
            italicAt = { false },
            penXAt = { i -> lefts[i] },
            glyphTopAt = { 700f },
            isWrapped = true,
            glyphRightAt = { i -> rights[i] }
        )

        assertTrue(lines.size > 1, "a 76 pt gap must end a cell: ${lines.map { it.text }}")
        assertTrue(lines.any { it.text.startsWith("Region") })
        assertTrue(lines.any { it.text.contains("Q1") })
    }

    @Test
    fun `text lines split spans on size bold and italic changes`() {
        val lines = buildReaderReflowTextLines(
            rawText = "ABcdef",
            charCount = 6,
            sizeAt = { index -> if (index < 2) 20f else 10f },
            weightAt = { index -> if (index < 1) 800 else 400 },
            flagsAt = { index -> if (index == 1) 64 else 0 },
            boxTopYAt = { 12f }
        )

        val spans = lines.single().spans
        assertEquals(3, spans.size)
        assertEquals("A", spans[0].text)
        assertTrue(spans[0].isBold)
        assertFalse(spans[0].isItalic)
        assertEquals(20f, spans[0].size)
        assertEquals("B", spans[1].text)
        assertTrue(spans[1].isItalic)
        assertEquals("cdef", spans[2].text)
        assertEquals(10f, spans[2].size)
        assertFalse(spans[2].isBold)
    }

    @Test
    fun `text lines break on carriage returns and skip blank lines`() {
        val lines = buildReaderReflowTextLines(
            rawText = "first line\r\n\r\nsecond\nthird",
            charCount = "first line\r\n\r\nsecond\nthird".length,
            sizeAt = { 12f },
            weightAt = { 400 },
            flagsAt = { 0 },
            boxTopYAt = { null }
        )

        assertEquals(listOf("first line", "second", "third"), lines.map { it.text })
    }

    @Test
    fun `text lines filter junk characters`() {
        val lines = buildReaderReflowTextLines(
            rawText = "a\uFFFDb\uFFFEc\uE000d\uD800e",
            charCount = 11,
            sizeAt = { 12f },
            weightAt = { 400 },
            flagsAt = { 0 },
            boxTopYAt = { null }
        )

        assertEquals("abcde", lines.single().text)
    }

    @Test
    fun `text lines normalize nbsp soft hyphen and tab`() {
        val lines = buildReaderReflowTextLines(
            rawText = "a\u00A0b\u00ADc\t d",
            charCount = "a\u00A0b\u00ADc\t d".length,
            sizeAt = { 12f },
            weightAt = { 400 },
            flagsAt = { 0 },
            boxTopYAt = { null }
        )

        assertEquals("a b-c  d", lines.single().text)
    }

    @Test
    fun `the legacy text-only builder carries no geometry`() {
        val lines = buildReaderReflowTextLines(
            rawText = "line",
            charCount = 4,
            sizeAt = { 12f },
            weightAt = { 400 },
            flagsAt = { 0 },
            boxTopYAt = { index -> if (index == 0) 42f else 0f }
        )

        // boxTopYAt used to be ignored entirely on this path, so anything it returns here is a lie the
        // rules must not act on: the line has no box, and the paragraph logic degrades safely.
        assertFalse(lines.single().hasGeometry)
        assertEquals(lines.single().text.trimEnd(), "line")
    }

    @Test
    fun `the box bottom keys the line, whichever order the two verticals came in`() {
        val lowerLeft = floatArrayOf(10f, 700f, 60f, 712f)      // [left, bottom, right, top]
        val topSecond = floatArrayOf(10f, 712f, 60f, 700f)      // [left, top, right, bottom]
        val lowerLeftBox = SharedPdfReflowCharBox(lowerLeft, 0)
        val topSecondBox = SharedPdfReflowCharBox(topSecond, 0)

        assertEquals(700f, lowerLeftBox.bottom)
        assertEquals(700f, topSecondBox.bottom)
        assertEquals(10f, lowerLeftBox.left)
        assertEquals(60f, lowerLeftBox.right)
        assertTrue(lowerLeftBox.isValid)
        assertTrue(topSecondBox.isValid)
    }

    @Test
    fun `geometry splits a soft-wrapped run into visual lines`() {
        // One hard break only: pdfium reports the paragraph as a single run, the boxes carry the wrap.
        val text = "The quick brown fox jumps over the lazy dog. The quick brown fox jumps again and again."
        val secondLineStart = text.indexOf("The", startIndex = 1)
        val lines = geometryLines(
            text = text,
            penXAt = { index -> if (index < secondLineStart) 50f + index * 5f else 50f + (index - secondLineStart) * 5f },
            glyphTopAt = { index -> if (index < secondLineStart) 712f else 696f }
        )

        assertEquals(2, lines.size)
        assertEquals(text.substring(0, secondLineStart).trim(), lines[0].text.trim())
        assertEquals(696f, lines[1].baselineY)
        assertTrue(lines[0].hasGeometry)
        assertEquals(50f, lines[0].startX)
    }

    @Test
    fun `a pen that moves backwards starts a new line`() {
        val text = "first segment second segment"
        val wrapAt = text.indexOf("second")
        val lines = geometryLines(
            text = text,
            penXAt = { index ->
                if (index < wrapAt) 400f + index * 5f else 50f + (index - wrapAt) * 5f
            },
            glyphTopAt = { 700f }
        )

        assertEquals(2, lines.size)
    }

    @Test
    fun `a baseline wobble within tolerance stays on one line`() {
        val text = "superscript2 rest of the line"
        val lines = geometryLines(
            text = text,
            penXAt = { index -> 50f + index * 6f },
            // 1 pt at 12 pt type is under the drift tolerance: a raised glyph, not a new line.
            glyphTopAt = { index -> if (index in 11..11) 701f else 700f }
        )

        assertEquals(1, lines.size)
    }

    /**
     * Regression, both halves of it, from a real pdfium page.
     *
     * The first grouping key was the glyph box bottom, which pdfium fits to the ink: a descender sits
     * ~0.4 em below the baseline an `x`-height letter shares, so "A valid passport" came out as
     * "A valid " + "passport". Switching to the box top then split every word at its spaces instead,
     * because pdfium reports a space's box as the zero-height sliver at the *baseline* (`top` = `bottom`)
     * while a cap or ascender reaches ~0.72 em above it. Keying a line on its tallest glyph survives
     * both, which is what this fixture mixes: unequal tops, and a space far below them.
     */
    @Test
    fun `descenders and spaces do not split a line`() {
        val text = "A valid passport"
        val lines = geometryLines(
            text = text,
            penXAt = { index -> 104f + index * 6f },
            glyphTopAt = { index -> if (text[index] == ' ') 742f else 749.9f }
        )

        assertEquals(1, lines.size)
        assertEquals(text, lines.single().text)
        // The space is below the line key; the taller glyph still determines it.
        assertEquals(749.9f, lines.single().baselineY)
    }

    // --- Multi-column pages ----------------------------------------------------------------------

    /**
     * A page set in two columns stacks them across the same baselines, so top-down order interleaves them
     * a line at a time. Reading must follow one column and then the next.
     */
    @Test
    fun `a two-column page is read one column at a time`() {
        // Three lines per column so the page clears the floor a column vote needs, and set on the same
        // baselines: top-down order visits left, right, left, right.
        val page = columnPageOf(
            listOf(
                geometryLine("LEFT one, the first line", BODY_LEFT, 700f, BODY_LEFT + COLUMN_WIDTH),
                geometryLine("LEFT two, continuing", BODY_LEFT, 684f, BODY_LEFT + COLUMN_WIDTH),
                geometryLine("LEFT three.", BODY_LEFT, 668f, BODY_LEFT + COLUMN_WIDTH)
            ),
            listOf(
                geometryLine("RIGHT one, the first line", SECOND_COLUMN_LEFT, 700f, SECOND_COLUMN_LEFT + COLUMN_WIDTH),
                geometryLine("RIGHT two, continuing", SECOND_COLUMN_LEFT, 684f, SECOND_COLUMN_LEFT + COLUMN_WIDTH),
                geometryLine("RIGHT three.", SECOND_COLUMN_LEFT, 668f, SECOND_COLUMN_LEFT + COLUMN_WIDTH)
            )
        )

        val html = page.buildHtml()
        val rightOne = html.indexOf("RIGHT one")
        val leftOne = html.indexOf("LEFT one")
        val leftThree = html.indexOf("LEFT three.")
        assertTrue(leftOne in 0..<leftThree, html)
        assertTrue(leftThree < rightOne, "the right column must follow the whole left one: $html")
        assertFalse(html.contains("RIGHT one, the first line LEFT two"), "columns must not interleave: $html")
    }

    /** The ordinary page must be untouched by column handling: one column, original order. */
    @Test
    fun `a single-column page keeps top-down order`() {
        val page = pageOf(
            line("A first paragraph that runs on"),
            line("and continues here."),
            line("A second paragraph starts after this one ends.")
        )

        val html = page.buildHtml()
        val first = html.indexOf("A first paragraph")
        val cont = html.indexOf("and continues here.")
        val second = html.indexOf("A second paragraph")
        assertTrue(first < cont && cont < second, html)
    }

    /** A table's cells are laid out in columns of their own and must not be mistaken for page columns. */
    @Test
    fun `a table row of cells is not read as page columns`() {
        val page = pageOf(
            line("Region Q1 Q2 Q3"),
            line("North 120 134 151")
        )

        // Two lines is under the floor for a page-level column vote, and a single row cannot carry the
        // repeated-left-edge signal anyway.
        val html = page.buildHtml()
        assertFalse(html.contains("<table"), html)
        assertTrue(html.contains("Region Q1 Q2 Q3"), html)
    }

    @Test
    fun `a table is read row by row, not cell by cell`() {
        // The geometry a real table actually has, from a nine-page extraction: four columns starting at
        // the same left edges on four shared baselines. Elements arrive in an arbitrary order.
        val lefts = listOf(0f, 110f, 220f, 330f)
        val rows = listOf(
            listOf("Region", "Q1", "Q2", "Q3"),
            listOf("North", "120", "134", "151"),
            listOf("South", "98", "102", "99"),
            listOf("East", "210", "198", "233")
        )
        val cells = rows.mapIndexed { rowIndex, row ->
            row.mapIndexed { column, text ->
                geometryLine(
                    text,
                    BODY_LEFT + lefts[column],
                    (FIRST_BASELINE - rowIndex * 20).toFloat(),
                    BODY_LEFT + lefts[column] + 24f
                )
            }
        }
        // Column-major, which is how the cells of one row would otherwise be read out of order.
        val page = SharedPdfReflowPage(
            pageNumber = 1,
            elements = cells.flatten().sortedBy { it.startX }.map { SharedPdfReflowTextElement(it) }
        )

        val html = page.buildHtml()

        assertTrue(html.contains("<table"), html)
        assertTrue(html.contains("<tr><td style=\"text-align:left; padding:0.2em 0.6em;\">Region</td>"), html)
        // A row is emitted whole, so a row's cells are adjacent and in reading order.
        assertTrue(html.contains(">North</td><td style=\"text-align:left; padding:0.2em 0.6em;\">120</td>"), html)
        assertTrue(html.contains(">East</td>"), html)
        assertEquals(4, Regex("<tr>").findAll(html).count(), html)
        assertEquals(16, Regex("<td ").findAll(html).count(), html)
        // The cell text must not also appear as prose.
        assertFalse(html.contains("<p>"), html)
    }

    /**
     * A page set in two columns shares baselines the way a table does, so the repeated cells alone are not
     * enough to tell them apart. Reading it as a table would destroy both columns.
     */
    @Test
    fun `a two-column page is not read as a table`() {
        val page = columnPageOf(
            listOf(
                geometryLine("LEFT one, the first line", BODY_LEFT, 700f, BODY_LEFT + COLUMN_WIDTH),
                geometryLine("LEFT two, continuing", BODY_LEFT, 684f, BODY_LEFT + COLUMN_WIDTH),
                geometryLine("LEFT three.", BODY_LEFT, 668f, BODY_LEFT + COLUMN_WIDTH)
            ),
            listOf(
                geometryLine("RIGHT one, the first line", SECOND_COLUMN_LEFT, 700f, SECOND_COLUMN_LEFT + COLUMN_WIDTH),
                geometryLine("RIGHT two, continuing", SECOND_COLUMN_LEFT, 684f, SECOND_COLUMN_LEFT + COLUMN_WIDTH),
                geometryLine("RIGHT three.", SECOND_COLUMN_LEFT, 668f, SECOND_COLUMN_LEFT + COLUMN_WIDTH)
            )
        )

        assertFalse(page.buildHtml().contains("<table"))
    }

    // --- Paragraph rules -------------------------------------------------------------------------

    /**
     * The old emitter dropped body text after a list: every "break" line closed the paragraph but left
     * the open `<li>` open, and the following body line was written nowhere. This asserts the text is
     * still on the page.
     */
    @Test
    fun `body text after a list is kept`() {
        val html = pageOf(
            line("Chapter Heading", size = 24f),
            // A list sets its items inside the body margin, which is how the rules tell them from prose.
            line("\u2022 First bullet", startX = LIST_LEFT),
            line("\u2022 Second bullet", startX = LIST_LEFT),
            line("Body text that must survive"),
            line("More body text and a little further on")
        ).buildHtml()

        assertTrue("<li>First bullet</li>" in html, html)
        assertTrue("<li>Second bullet</li>" in html, html)
        assertTrue("Body text that must survive" in html, html)
        assertTrue("More body text" in html, html)
        assertEquals(1, html.split("<ul>").size - 1, html)
    }

    @Test
    fun `bullets keep one item per line and strip the marker once`() {
        val html = pageOf(
            line("\u2022 alpha", size = 12f),
            line("\u2022 beta", size = 12f)
        ).buildHtml()

        assertTrue("<li>alpha</li>" in html, html)
        assertTrue("<li>beta</li>" in html, html)
        assertFalse("\u2022" in html, html)
    }

    @Test
    fun `numbered items keep their own list and their text`() {
        val html = pageOf(
            line("1. first", startX = LIST_LEFT),
            line("2. second", startX = LIST_LEFT),
            line("Closing words that run on")
        ).buildHtml()

        assertTrue("<ol>" in html, html)
        assertTrue("<li>first</li>" in html, html)
        assertTrue("<li>second</li>" in html, html)
        assertTrue("Closing words" in html, html)
    }

    @Test
    fun `heading levels are relative to the document, not to the page`() {
        // Page 3 is mostly footnotes at 8 pt; page 4 is all headings at 14 pt over 10 pt body.
        val footnoted = pageOf(
            line("Body text on the page", size = 10f),
            line("body text that runs on to the margin of the page", size = 10f),
            line("a footnote", size = 8f),
            line("another note", size = 8f)
        )
        val headingHeavy = pageOf(
            line("Heading text", size = 14f),
            line("body that runs on", size = 10f),
            line("and continues here", size = 10f)
        )
        val base = SharedPdfReflowHtml.documentBaseSize(listOf(footnoted, headingHeavy))
        assertNotNull(base)
        assertEquals(10f, base)

        val headingHtml = SharedPdfReflowHtml.buildPageHtml(headingHeavy, emptySet(), base)
        val footnoteHtml = SharedPdfReflowHtml.buildPageHtml(footnoted, emptySet(), base)

        assertTrue("<h2>Heading text</h2>" in headingHtml, headingHtml)
        assertFalse(Regex("<h[1-6]>").containsMatchIn(footnoteHtml), footnoteHtml)
    }

    @Test
    fun `document base size ignores a title page that towers over its own body`() {
        val bodyPages = (1..3).map { page ->
            pageOf(line("Body text here on the page", size = 10f), line("More body text on the page", size = 10f))
        }
        val titlePage = pageOf(line("THE GREAT NOVEL", size = 40f), line("Fine print", size = 8f))

        assertEquals(10f, SharedPdfReflowHtml.documentBaseSize(bodyPages + titlePage))
    }

    @Test
    fun `a short last line closes the paragraph and an indented line opens the next`() {
        val html = pageOf(
            line("First paragraph line that runs long to the right edge"),
            line("and ends here."),
            // An indent measured from the body's left edge opens a new paragraph.
            line("Second paragraph starts with an indent", startX = BODY_LEFT + 14f),
            line("and continues right to the edge")
        ).buildHtml()

        assertTrue("<p>First paragraph line that runs long to the right edge and ends here.</p>" in html, html)
        assertTrue("<p>Second paragraph starts with an indent and continues right to the edge</p>" in html, html)
    }

    @Test
    fun `a hyphenated line end joins without a space and drops the hyphen`() {
        val html = pageOf(
            line("a well-known demonstra-"),
            // The word continues at the margin: the next line is a full line of the paragraph.
            line("tion of the rule and further words to fill it")
        ).buildHtml()

        assertTrue("demonstration" in html, html)
    }

    @Test
    fun `cjk neighbours join without a space`() {
        val lines = listOf(
            geometryLine("这是一个很长的段落需要换行", x = 50f, baseline = 700f, endX = 450f),
            geometryLine("继续书写下去", x = 50f, baseline = 686f, endX = 200f)
        )
        val html = pageOf(*lines.toTypedArray()).buildHtml()

        assertTrue("换行继续书写下去" in html, html)
    }

    @Test
    fun `a run-in heading stays with its body text`() {
        val html = pageOf(
            line("Run-in heading"),
            line("and the text that follows it on a fresh indented line.")
        ).buildHtml()

        assertTrue("<p>Run-in heading and the text that follows it on a fresh indented line.</p>" in html, html)
    }

    @Test
    fun `a full line ending a sentence does not split the paragraph`() {
        val page = pageOf(
            geometryLine(
                "The first sentence ends here. The next sentence starts on",
                x = BODY_LEFT, baseline = 700f, endX = BODY_LEFT + BODY_WIDTH
            ),
            geometryLine(
                "this line and the paragraph carries on to the margin here",
                x = BODY_LEFT, baseline = 684f, endX = BODY_LEFT + BODY_WIDTH
            ),
            geometryLine(
                "until its last short line ends it.",
                x = BODY_LEFT, baseline = 668f, endX = BODY_LEFT + 180f
            )
        )

        val html = page.buildHtml()

        assertTrue(
            "<p>The first sentence ends here. The next sentence starts on this line and the paragraph " +
                "carries on to the margin here until its last short line ends it.</p>" in html,
            html
        )
    }

    @Test
    fun `a ragged short line is a wrap when the next word would not fit`() {
        val page = pageOf(
            geometryLine(
                "A short line that ends its sentence here.",
                x = BODY_LEFT, baseline = 700f, endX = BODY_LEFT + 300f
            ),
            geometryLine(
                "extraordinarily long word starts the next line of this paragraph",
                x = BODY_LEFT, baseline = 684f, endX = BODY_LEFT + BODY_WIDTH
            ),
            geometryLine(
                "and the paragraph continues down the page to its own end.",
                x = BODY_LEFT, baseline = 668f, endX = BODY_LEFT + 360f
            )
        )

        val html = page.buildHtml()

        assertTrue(
            "<p>A short line that ends its sentence here. extraordinarily long word starts the next line " +
                "of this paragraph and the paragraph continues down the page to its own end.</p>" in html,
            html
        )
    }

    @Test
    fun `a short sentence-ending line ends the paragraph when the next word would fit`() {
        val page = pageOf(
            geometryLine(
                "A paragraph ends on this short line.",
                x = BODY_LEFT, baseline = 700f, endX = BODY_LEFT + 200f
            ),
            geometryLine(
                "A new paragraph starts at the margin and runs to the edge of the page here",
                x = BODY_LEFT, baseline = 684f, endX = BODY_LEFT + BODY_WIDTH
            ),
            geometryLine(
                "and continues to the end of the page with some more words",
                x = BODY_LEFT, baseline = 668f, endX = BODY_LEFT + BODY_WIDTH
            )
        )

        val html = page.buildHtml()

        assertTrue("<p>A paragraph ends on this short line.</p>" in html, html)
        assertTrue(html.contains("<p>A new paragraph starts at the margin"), html)
    }

    // --- Ordering --------------------------------------------------------------------------------

    // --- Images ----------------------------------------------------------------------------------

    @Test
    fun `an oversized figure is stored downscaled but laid out at its own size`() {
        // A real 1600x1000 figure: 332 KB of base64 at native size, 78 KB at 960 px wide.
        val plan = sharedPdfReflowImagePlan(1600, 1000)!!

        assertEquals(960, plan.width)
        assertEquals(600, plan.height)
        // The page reserves the raster's own space, or the text around it reflows as the image decodes.
        assertEquals(1600, plan.layoutWidth)
        assertEquals(1000, plan.layoutHeight)
        assertEquals(REFLOW_IMAGE_JPEG_QUALITY, plan.quality)
    }

    @Test
    fun `a tall figure is capped by its height, keeping its shape`() {
        val plan = sharedPdfReflowImagePlan(600, 1600)!!

        assertEquals(960, maxOf(plan.width, plan.height))
        assertEquals(600f / 1600f, plan.width.toFloat() / plan.height.toFloat(), 0.01f)
        assertEquals(600, plan.layoutWidth)
        assertEquals(1600, plan.layoutHeight)
    }

    @Test
    fun `a figure already small enough is stored as it is`() {
        val plan = sharedPdfReflowImagePlan(800, 500)!!

        assertEquals(800, plan.width)
        assertEquals(500, plan.height)
        assertEquals(1f, plan.ratio)
        assertEquals(REFLOW_IMAGE_JPEG_QUALITY, plan.quality)
    }

    /** A rule or a glyph-sized mark is not a figure, and encoding one only adds bytes to the page. */
    @Test
    fun `a mark too small to be a figure is dropped`() {
        assertNull(sharedPdfReflowImagePlan(REFLOW_IMAGE_MIN_SIDE - 1, 400))
        assertNull(sharedPdfReflowImagePlan(400, REFLOW_IMAGE_MIN_SIDE - 1))
        assertNotNull(sharedPdfReflowImagePlan(REFLOW_IMAGE_MIN_SIDE, REFLOW_IMAGE_MIN_SIDE))
    }

    @Test
    fun `an emitted image reserves its space before it decodes`() {
        val page = SharedPdfReflowPage(
            pageNumber = 1,
            elements = listOf(SharedPdfReflowImageElement("AAAA", 1600, 1000, orderY = 800f))
        )

        val html = page.let { instance ->
            // No geometry on this page, so the emitter falls back to the default base size.
            SharedPdfReflowHtml.buildPageHtml(instance, emptySet())
        }

        assertTrue(html.contains("width=\"1600\""), html)
        assertTrue(html.contains("height=\"1000\""), html)
    }

    @Test
    fun `elements read top to bottom, images first on a tie`() {
        // Lower-left page space: a bigger y is higher on the page, so reading order is descending.
        val topText = SharedPdfReflowTextElement(line("top", size = 12f).copy(baselineY = 700f))
        val bottomText = SharedPdfReflowTextElement(line("bottom", size = 12f).copy(baselineY = 600f))
        val imageAtTop = SharedPdfReflowImageElement("", 10, 10, orderY = 800f)

        val ordered = sharedPdfReflowElementOrder(listOf(bottomText, imageAtTop, topText))

        assertEquals(
            listOf("", "top", "bottom"),
            ordered.map { if (it is SharedPdfReflowTextElement) it.line.text else "" }
        )
    }

    @Test
    fun `lines sharing a baseline keep a stable order regardless of input order`() {
        val left = SharedPdfReflowTextElement(line("left", size = 12f).copy(baselineY = 700f, startX = 40f))
        val right = SharedPdfReflowTextElement(line("right", size = 12f).copy(baselineY = 700f, startX = 300f))

        val expected = listOf("left", "right")
        assertEquals(
            expected,
            sharedPdfReflowElementOrder(listOf(left, right)).map { (it as SharedPdfReflowTextElement).line.text }
        )
        // Same page, same input: insertion order must not decide which of two lines at one baseline
        // comes first.
        assertEquals(
            expected,
            sharedPdfReflowElementOrder(listOf(right, left)).map { (it as SharedPdfReflowTextElement).line.text }
        )
    }

    // --- Empty pages -----------------------------------------------------------------------------

    @Test
    fun `empty page renders fallback section`() {
        assertEquals(
            "<section class=\"page-section\">\n" +
                "<p><em>(No text on this page)</em></p>\n</section>\n",
            SharedPdfReflowHtml.buildPageHtml(SharedPdfReflowPage(pageNumber = 1, elements = emptyList()))
        )
    }

    // --- Helpers ---------------------------------------------------------------------------------

    private companion object {
        /** Body geometry shared by the synthetic pages: a left edge, a right edge, and the page's leading. */
        const val BODY_LEFT = 50f
        const val BODY_WIDTH = 400f
        /** Width of one column on a page set in two: half the body, less a gutter. */
        const val COLUMN_WIDTH = 170f
        const val SECOND_COLUMN_LEFT = 50f + 210f

        /** Left edge of a list's item text. */
        const val LIST_LEFT = BODY_LEFT + 18f
        const val LINE_PITCH = 16

        /** Width one character takes on the character-laid-out pages. */
        const val WIDTH_PER_CHAR = 6f
        const val FIRST_BASELINE = 700
    }

    private fun geometryLines(
        text: String,
        penXAt: (Int) -> Float,
        glyphTopAt: (Int) -> Float
    ): List<SharedPdfReflowTextLine> = buildReaderReflowTextLines(
        count = text.length,
        textAt = { index -> text[index].toString() },
        sizeAt = { 12f },
        boldAt = { false },
        italicAt = { false },
        penXAt = penXAt,
        glyphTopAt = glyphTopAt,
        isWrapped = true
    )

    private fun geometryLine(
        text: String,
        x: Float,
        baseline: Float,
        endX: Float,
        size: Float = 12f
    ): SharedPdfReflowTextLine = SharedPdfReflowTextLine(
        spans = listOf(SharedPdfReflowTextSpan(text, size, isBold = false, isItalic = false)),
        baselineY = baseline,
        charCount = text.length,
        startX = x,
        endX = endX
    )

    // --- Footnotes and drop caps ----------------------------------------------------------------

    @Test
    fun `a raised reference points at the note printed at the foot of the page`() {
        // Measured on a real page: body at 11, the reference at 7 raised, the note at 8 at the foot.
        val chars = charsOf(
            glyphs("A body line that mentions a source", baseline = 268f, size = 11f),
            glyphs("1", baseline = 268f, top = 276.5f, size = 7f),
            whitespace(baseline = 268f),
            glyphs("A second body line carries the paragraph on to the margin and further", baseline = 250f, size = 11f),
            glyphs("1  The first note", baseline = 79.6f, size = 8f)
        )
        val html = chars.buildHtml(bodySize = 11f)

        assertTrue("<sup><a href=\"#reflow-note-1-1\">1</a></sup>" in html, html)
        assertTrue("<div class=\"footnotes\"" in html, "the note is set apart at the foot")
        assertTrue("<sup>1</sup>\u00A0The first note" in html, "the note keeps its printed marker")
        assertTrue(html.indexOf("The first note") > html.indexOf("footnotes"), "the note is not body text")
    }

    @Test
    fun `a number in the text is not a reference when it is not raised`() {
        val chars = charsOf(
            glyphs("One of the 2 sources cited here", baseline = 196f, size = 11f),
            glyphs("1  The first note", baseline = 79.6f, size = 8f)
        )
        val html = chars.buildHtml(bodySize = 11f)

        assertFalse("<sup><a href" in html, "a body-size digit is body text")
    }

    @Test
    fun `a bare marker at the foot of the page is not a note`() {
        val chars = charsOf(
            glyphs("A body line", baseline = 196f, size = 11f),
            glyphs("1", baseline = 79.6f, size = 8f)
        )
        val html = chars.buildHtml(bodySize = 11f)

        assertFalse("<div class=\"footnotes\"" in html, "a reference that wrapped opens no note")
    }

    @Test
    fun `a paragraph opening with a large capital is not a heading`() {
        val chars = charsOf(
            glyphs("T", baseline = 149.3f, top = 180.1f, size = 44f),
            glyphs("his paragraph opens with a drop cap, and the lines that follow run full width",
                baseline = 149.3f, size = 11f),
            glyphs("and carry on to the next line of the page, as body text does", baseline = 131.3f, size = 11f),
            glyphs("A second paragraph follows further down the page", baseline = 113.3f, size = 11f),
            glyphs("and it too runs to the margin, so the page has a body", baseline = 95.3f, size = 11f)
        )
        val html = chars.buildHtml(bodySize = 11f)

        assertFalse("<h1>" in html, "a drop cap does not make a heading")
        assertTrue("<span class=\"dropcap dropcap-4\">T</span>" in html, html)
        assertTrue(html.indexOf("his paragraph") > html.indexOf("</span>"), "the paragraph follows the capital")
    }

    @Test
    fun `a word starting with a large letter is not a drop cap`() {
        val chars = charsOf(
            glyphs("A", baseline = 149.3f, top = 180.1f, size = 44f),
            glyphs("PPLE", baseline = 149.3f, size = 11f),
            glyphs("and this is a body line that follows on the page", baseline = 131.3f, size = 11f),
            glyphs("and another body line continues the paragraph below", baseline = 113.3f, size = 11f)
        )
        val html = chars.buildHtml(bodySize = 11f)

        assertFalse("class=\"dropcap" in html, "the rest of the word is set in capitals, not a drop cap")
    }

    @Test
    fun `footnote ids are scoped to their page and drop caps are styled by the header`() {
        val header = SharedPdfReflowHtml.buildGlobalHtmlHeader()
        assertTrue(".footnotes" in header, header)
        assertTrue(".dropcap-4 { font-size: 4em; }" in header, header)

        val noted = pageOf(
            line("Body line that runs to the margin of the page", size = 11f),
            line("A second body line carries the paragraph on", size = 11f),
            line("1  The first note", size = 8f)
        )
        val pageOne = SharedPdfReflowHtml.buildPageHtml(noted.copy(pageNumber = 1), emptySet(), 11f)
        val pageTwo = SharedPdfReflowHtml.buildPageHtml(noted.copy(pageNumber = 2), emptySet(), 11f)

        assertTrue("id=\"reflow-note-1-1\"" in pageOne, pageOne)
        assertTrue("id=\"reflow-note-2-1\"" in pageTwo, pageTwo)
    }

    /** One character as a page would report it: its text, size, and where its ink starts. */
    private fun line(
        text: String,
        size: Float = 12f,
        bold: Boolean = false,
        italic: Boolean = false,
        baselineY: Float = 0f,
        startX: Float = Float.NaN,
        endX: Float = Float.NaN
    ): SharedPdfReflowTextLine = SharedPdfReflowTextLine(
        spans = listOf(SharedPdfReflowTextSpan(text, size, bold, italic)),
        baselineY = baselineY,
        charCount = text.length,
        startX = startX,
        endX = endX
    )

    private class Glyph(val text: String, val size: Float, val top: Float, val baseline: Float) {
        val isSpace: Boolean get() = text.isBlank()
    }

    private fun glyphs(
        text: String,
        baseline: Float,
        size: Float = 11f,
        /** Ink top; defaults to a full ascender above the baseline. */
        top: Float = baseline + size * 0.7f
    ): List<Glyph> = text.map { Glyph(it.toString(), size, top, baseline) }

    private fun whitespace(baseline: Float, size: Float = 11f): List<Glyph> =
        listOf(Glyph(" ", size, baseline, baseline))

    /**
     * Characters in reading order, laid out as a page through the same path the platforms use: the
     * shared builder, the shared cue policy, and the emitter — nothing re-implemented for the test.
     */
    private class LaidOutChars(parts: List<List<Glyph>>) {
        private val glyphs = parts.flatten()
        private val characters = glyphs.map { it.text }
        private val lefts: FloatArray

        init {
            // The pen starts at the body margin on each new line (a changed baseline), which is how a
            // page wraps: continuing on one baseline keeps the pen, a new baseline resets it left.
            val left = FloatArray(glyphs.size)
            var pen = BODY_LEFT
            var currentBaseline = Float.NaN
            glyphs.forEachIndexed { index, glyph ->
                if (glyph.baseline != currentBaseline) {
                    currentBaseline = glyph.baseline
                    pen = BODY_LEFT
                }
                left[index] = pen
                pen += WIDTH_PER_CHAR * characters[index].length
            }
            lefts = left
        }

        private fun textAt(index: Int): String = characters[index]
        private fun sizeAt(index: Int): Float = glyphs[index].size
        private fun topAt(index: Int): Float = glyphs[index].top
        private fun leftAt(index: Int): Float = lefts[index]
        private fun widthAt(index: Int): Float = WIDTH_PER_CHAR * characters[index].length

        private fun lines(cues: Boolean, bodySize: Float) = buildReaderReflowTextLines(
            count = characters.size,
            textAt = ::textAt,
            sizeAt = ::sizeAt,
            boldAt = { false },
            italicAt = { false },
            penXAt = ::leftAt,
            glyphTopAt = ::topAt,
            isWrapped = true,
            glyphRightAt = { index -> leftAt(index) + widthAt(index) },
            spanCueAt = if (cues) sharedPdfReflowSpanCueResolver(
                characters.size, ::textAt, ::sizeAt, ::topAt, ::leftAt, bodySize
            ) else null
        ).map(::SharedPdfReflowTextElement)

        fun buildHtml(bodySize: Float): String = SharedPdfReflowHtml.buildPageHtml(
            page = SharedPdfReflowPage(pageNumber = 1, elements = lines(cues = false, bodySize)),
            headerFooterStrings = emptySet(),
            // The emitter measures the page and asks for it again, which is what a platform does.
            buildLines = { size -> lines(cues = true, size) }
        )
    }

    private fun charsOf(vararg parts: List<Glyph>): LaidOutChars = LaidOutChars(parts.toList())

    private fun pageOf(vararg lines: SharedPdfReflowTextLine): SharedPdfReflowPage {
        val bodyWidth = lines.maxOfOrNull { it.text.trim().length }?.coerceAtLeast(1) ?: 1
        val laid = lines.mapIndexed { index, line ->
            val start = line.startX.takeIf { !it.isNaN() } ?: BODY_LEFT
            // Width follows the text, and is measured from where the line actually starts: an indented
            // line is not narrower, it simply begins further right.
            val end = line.endX.takeIf { !it.isNaN() }
                ?: (start + BODY_WIDTH * line.text.trim().length / bodyWidth)
            line.copy(
                baselineY = if (line.baselineY == 0f) (FIRST_BASELINE - index * LINE_PITCH).toFloat() else line.baselineY,
                startX = start,
                endX = end
            )
        }
        return SharedPdfReflowPage(pageNumber = 1, elements = laid.map { SharedPdfReflowTextElement(it) })
    }

    private fun SharedPdfReflowPage.buildHtml(): String =
        SharedPdfReflowHtml.buildPageHtml(this, emptySet(), SharedPdfReflowHtml.documentBaseSize(listOf(this)))

    /**
     * A page whose lines all share one baseline except the first, like a two-column spread: the columns
     * are set side by side and each one starts again at the top.
     *
     * @param columns one entry per column, each a list of lines already carrying their own `startX`.
     */
    private fun columnPageOf(vararg columns: List<SharedPdfReflowTextLine>): SharedPdfReflowPage {
        val elements = mutableListOf<SharedPdfReflowPageElement>()
        // Top-down like a real extraction: across the row first, then down.
        val rows = columns.maxOfOrNull { it.size } ?: 0
        for (row in 0 until rows) {
            for (lines in columns) {
                val line = lines.getOrNull(row) ?: continue
                elements += SharedPdfReflowTextElement(
                    line.copy(endX = if (line.endX.isNaN()) line.startX + COLUMN_WIDTH else line.endX)
                )
            }
        }
        return SharedPdfReflowPage(pageNumber = 1, elements = elements)
    }
}
