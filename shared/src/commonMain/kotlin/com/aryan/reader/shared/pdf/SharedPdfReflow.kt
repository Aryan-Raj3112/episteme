package com.aryan.reader.shared.pdf

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Writer-side stamp for everything the Text View generator produces.
 *
 * Bump whenever extraction or emission changes *what a page becomes* — line grouping, paragraph
 * joining, heading levels, markup — so a reading written by an older generator is regenerated instead
 * of served stale (see [isSharedPdfReflowStale]). A purely cosmetic stylesheet change that keeps the
 * same DOM does not need a bump.
 */
const val SHARED_PDF_REFLOW_FORMAT_VERSION: Int = 5

/** `<meta>` that carries [SHARED_PDF_REFLOW_FORMAT_VERSION] into the imported chapter head. */
const val SHARED_PDF_REFLOW_VERSION_META_NAME: String = "reader-reflow-version"

/**
 * True when a generated document predates [currentVersion].
 *
 * A missing stamp means the file was written before versioning existed, which is stale by definition.
 * The importer keeps only a bounded prefix of the source head (`MAX_HTML_HEAD_SCAN_CHARS`), and the
 * header emits this stamp first inside `<head>`, so a truncated prefix still carries it.
 */
fun isSharedPdfReflowStale(
    documentHtml: String,
    currentVersion: Int = SHARED_PDF_REFLOW_FORMAT_VERSION
): Boolean {
    val pattern = "<meta\\s+name=\"${Regex.escape(SHARED_PDF_REFLOW_VERSION_META_NAME)}\"\\s+content=\"(\\d+)\""
    val stamp = Regex(pattern, RegexOption.IGNORE_CASE)
        .find(documentHtml)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
    return stamp == null || stamp < currentVersion
}

/**
 * One character's box in **smallest-lower-left** page space, built from the platform's
 * `[left, right, bottom, top]` array.
 *
 * pdfium has no glyph baseline: `FPDFText_GetCharBox` reports the box, whose `bottom` sits just under the
 * baseline and below every other glyph of the line. It is therefore the line key, and because it is the
 * smaller of the two vertical values, an array that stored a top second (`[left, top, right, bottom]`)
 * still yields the same key. That is the fix for the old bug, where every platform called element 1 a
 * "top": it is a top on iOS, but pdfium's lower-left `bottom` on Android and desktop, so the key was
 * inverted there while iOS only looked right by accident.
 */
class SharedPdfReflowCharBox(values: FloatArray?, index: Int) {
    private val offset = index * 4
    private val hasValues = values != null && offset >= 0 && offset + 3 < values.size

    /** Left pen edge, or NaN when the platform had no box for this character. */
    val left: Float = if (hasValues) values!![offset] else Float.NaN

    /** Right pen edge, or NaN. */
    val right: Float = if (hasValues) values!![offset + 2] else Float.NaN

    /** Box bottom, in smallest-lower-left page space: the line key. NaN when there was no box. */
    val bottom: Float = when {
        !hasValues -> Float.NaN
        else -> {
            val first = values!![offset + 1]
            val second = values!![offset + 3]
            when {
                first.isFinite() && second.isFinite() -> minOf(first, second)
                first.isFinite() -> first
                second.isFinite() -> second
                else -> Float.NaN
            }
        }
    }

    /**
     * Box top, in smallest-lower-left page space.
     *
     * This is the *line* key, not the glyph's ink bottom. pdfium's char box hugs the glyph's ink, so a
     * descender (`p`, `g`, `y`, a comma) sits up to ~0.4 em below the baseline that an `x`-height letter
     * shares, and grouping on the ink bottom split every word containing one onto its own line. The top
     * edge is flat across a visual line for a given font size, which is what grouping actually needs.
     */
    val top: Float = when {
        !hasValues -> Float.NaN
        else -> {
            val first = values!![offset + 1]
            val second = values!![offset + 3]
            when {
                first.isFinite() && second.isFinite() -> maxOf(first, second)
                first.isFinite() -> first
                second.isFinite() -> second
                else -> Float.NaN
            }
        }
    }

    /** A box that can position a glyph: finite values and a live area. */
    val isValid: Boolean
        get() = left.isFinite() && right.isFinite() && top.isFinite() && right != left

    private fun Float.isFinite(): Boolean = !isNaN() && this != Float.POSITIVE_INFINITY && this != Float.NEGATIVE_INFINITY
}

/**
 * Box lookup for one page, so a caller cannot mix index spaces between text and style.
 *
 * Position by index, never consume in order: the caller's index is the pdfium character index, which is
 * the same index its sizes, weights and flags use.
 */
fun sharedPdfReflowCharBoxes(values: FloatArray?): (Int) -> SharedPdfReflowCharBox = { index ->
    SharedPdfReflowCharBox(values, index)
}

data class SharedPdfReflowTextSpan(
    val text: String,
    val size: Float,
    val isBold: Boolean,
    val isItalic: Boolean
)

sealed interface SharedPdfReflowPageElement {
    /**
     * Reading-order key in smallest-lower-left page space: a text line's baseline or an image's top.
     * Smaller is higher on the page. Compared through [sharedPdfReflowElementOrder], never with `>=`.
     */
    val orderY: Float
}

data class SharedPdfReflowTextElement(
    val line: SharedPdfReflowTextLine,
    override val orderY: Float = line.baselineY
) : SharedPdfReflowPageElement

data class SharedPdfReflowImageElement(
    val base64Data: String,
    val width: Int,
    val height: Int,
    /** Top edge in smallest-lower-left page space, so it sorts against a baseline like for like. */
    override val orderY: Float,
    val mimeType: String = "image/jpeg"
) : SharedPdfReflowPageElement

data class SharedPdfReflowTextLine(
    val spans: List<SharedPdfReflowTextSpan>,
    /** Baseline in smallest-lower-left page space. See [SharedPdfReflowCharBox]. */
    val baselineY: Float,
    val charCount: Int,
    /**
     * First glyph's left edge and last glyph's right edge, in smallest-lower-left page space. NaN when
     * the caller had no boxes; the paragraph rules then fall back to one paragraph per line.
     */
    val startX: Float = Float.NaN,
    val endX: Float = Float.NaN
) {
    val text: String = spans.joinToString("") { it.text }
    val hasGeometry: Boolean get() = !startX.isNaN() && !endX.isNaN()
    val maxSize: Float get() = spans.filter { it.text.isNotBlank() }.maxOfOrNull { it.size } ?: 0f
}

data class SharedPdfReflowPage(
    val pageNumber: Int,
    val elements: List<SharedPdfReflowPageElement>
)

/**
 * Vertical drift that still means "same line", as a fraction of the font size.
 *
 * Grouping compares the line's tallest glyph top (see [buildReaderReflowTextLines]), which is flat across
 * a visual line. A real wrapped line moves by at least one line pitch, ~1.2 em, so anything under half an
 * em can only be intra-line jitter.
 */
private const val LINE_DRIFT_TOLERANCE_EM = 0.5f

/** A glyph may start slightly left of where the pen was (kerning, a script variant) on the same line. */
private const val PEN_TOLERANCE_EM = 0.5f

/**
 * A gap between two glyphs this wide (in em) ends a table cell.
 *
 * Measured on real pages: the gaps inside a table row run 9.4–9.7 em, while every other line of nine
 * pages — justified prose whose spaces are stretched, a list marker's separator, footnotes, headings —
 * stays under 1.3 em. The threshold sits between the two with more than an em of room on either side.
 */
private const val TABLE_CELL_GAP_EM = 2f

/**
 * Groups one page's characters into visual lines.
 *
 * pdfium does not put a `\n` at the end of a wrapped line, so without geometry a soft-wrapped
 * paragraph arrives as one run and every later heuristic misreads it. A wrapped character therefore
 * also starts a line when its glyph top drifts more than [LINE_DRIFT_TOLERANCE_EM] from the line's, or
 * the pen moves left more than [PEN_TOLERANCE_EM]. Hard `\r`/`\n` still force a break, and a character
 * without geometry ([isWrapped] false) keeps one line per hard break — the behaviour every caller had
 * before boxes were used.
 *
 * [glyphTopAt] must be the box top, and how this function uses it matters. pdfium's char box hugs the
 * glyph's ink, so no single glyph's top identifies a line: a space reports the *baseline* (`top` = the
 * `bottom` edge) while a cap or ascender reaches ~0.7 em above it. A line is therefore keyed on the
 * **maximum** top seen so far and only starts a new one when a glyph rises clearly above that key. The
 * stored [SharedPdfReflowTextLine.baselineY] is that key, which is why it is flat between lines of the
 * same size set and only needs to be consistent, not to be a real typographic baseline.
 *
 * The input is one entry per character, already normalised by the caller: [textAt] returns the text to
 * append, and the empty string means "skip this character" (junk, a zero code). `\r` and `\n` must be
 * returned as themselves so this function can break the line. Positions are ignored unless [isWrapped].
 */
fun buildReaderReflowTextLines(
    count: Int,
    textAt: (Int) -> String,
    sizeAt: (Int) -> Float,
    boldAt: (Int) -> Boolean,
    italicAt: (Int) -> Boolean,
    penXAt: (Int) -> Float,
    glyphTopAt: (Int) -> Float,
    isWrapped: Boolean,
    /**
     * Right edge of the glyph at this index: pdfium's box right, which is where the next glyph starts.
     *
     * Indices are the same ones every other `…At` parameter takes, including the characters
     * [textAt] returns "" for, so this must answer for the whole `0 until count` range.
     *
     * Only [isWrapped] callers that can supply it use it, and without it the page reads exactly as it
     * always did. It exists because pdfium gives a row of table cells as one line — the cells are glyphs
     * with a wide space between them, not separate runs — so a cell boundary has to be read off the glyph
     * boxes. Nothing else in a PDF leaves a gap anywhere near [TABLE_CELL_GAP_EM].
     */
    glyphRightAt: ((Int) -> Float)? = null
): List<SharedPdfReflowTextLine> {
    val lines = mutableListOf<SharedPdfReflowTextLine>()
    val spans = mutableListOf<SharedPdfReflowTextSpan>()
    val buffer = StringBuilder()
    var spanSize = -1f
    var spanBold = false
    var spanItalic = false
    var baseline = 0f
    var maxSize = 0f
    var startX = Float.NaN
    var endX = Float.NaN
    var lastPenX = 0f
    var hasGeometry = false

    fun commitSpan() {
        if (buffer.isEmpty()) return
        spans += SharedPdfReflowTextSpan(buffer.toString(), spanSize, spanBold, spanItalic)
        buffer.clear()
    }

    fun commitLine() {
        commitSpan()
        if (spans.isNotEmpty()) {
            val text = spans.joinToString("") { it.text }
            if (text.isNotBlank()) {
                lines += SharedPdfReflowTextLine(
                    spans = spans.toList(),
                    baselineY = baseline,
                    charCount = text.length,
                    startX = startX,
                    endX = endX
                )
            }
            spans.clear()
        }
        baseline = 0f
        maxSize = 0f
        startX = Float.NaN
        endX = Float.NaN
        hasGeometry = false
    }

    for (index in 0 until count) {
        val text = textAt(index)
        if (text.isEmpty()) continue
        if (text == "\r" || text == "\n") {
            commitLine()
            continue
        }
        val size = sizeAt(index).coerceAtLeast(0f)
        val penX = if (isWrapped) penXAt(index) else 0f
        val glyphTop = if (isWrapped) glyphTopAt(index) else 0f
        // Measured at the whitespace itself: a cell separator *is* a space, simply a very wide one, so
        // skipping whitespace here would throw away the only place the gap shows.
        val cellGap = if (isWrapped && glyphRightAt != null && buffer.isNotEmpty()) {
            // The right edge is already the next glyph's left edge, so this is the gap, not the advance.
            glyphRightAt((index - 1).coerceAtLeast(0)) - lastPenX
        } else {
            0f
        }
        if (isWrapped && buffer.isNotEmpty() &&
            (glyphTop - baseline > LINE_DRIFT_TOLERANCE_EM * maxOf(size, maxSize, 1f) ||
                penX < lastPenX - PEN_TOLERANCE_EM * maxOf(size, 1f) ||
                cellGap > TABLE_CELL_GAP_EM * maxOf(size, 1f))
        ) {
            // The buffer is committed too: a break that arrives mid-span otherwise carried the old
            // line's glyphs into the new one and left endX one glyph's left edge short of the edge.
            // A cell gap splits this way on purpose: each cell becomes its own line, which is what the
            // table detector reads as a row.
            commitLine()
        }

        val isBold = boldAt(index)
        val isItalic = italicAt(index)
        if (buffer.isEmpty()) {
            baseline = glyphTop
            maxSize = size
            hasGeometry = isWrapped
            startX = penX
        } else if (isWrapped) {
            // The line's key is its tallest glyph: a space reports the baseline, a cap or ascender
            // ~0.7 em above it, and only the maximum stays flat across a line set from one font.
            baseline = maxOf(baseline, glyphTop)
        }
        if (hasGeometry) endX = penX
        maxSize = maxOf(maxSize, size)
        lastPenX = penX

        if (buffer.isEmpty()) {
            spanSize = size
            spanBold = isBold
            spanItalic = isItalic
            buffer.append(text)
        } else if (!text.all { it.isWhitespace() } && (size != spanSize || isBold != spanBold || isItalic != spanItalic)) {
            commitSpan()
            spanSize = size
            spanBold = isBold
            spanItalic = isItalic
            buffer.append(text)
        } else {
            buffer.append(text)
        }
    }
    commitLine()
    return lines
}

/**
 * The legacy per-index contract, kept for a caller that has only text.
 *
 * [boxTopYAt] is **not** a top despite the name it shipped with: it is the caller's box element `1`,
 * which is a baseline on Android and desktop and a top-origin top on iOS. It is therefore never used for
 * geometry — [isWrapped] is false and every hard break is a line, as before — and any caller with boxes
 * should call the array overload with an explicit baseline instead.
 */
@Deprecated("Call the array overload with an explicit baseline so the box origin is not guessed.")
fun buildReaderReflowTextLines(
    rawText: String,
    charCount: Int,
    sizeAt: (Int) -> Float,
    weightAt: (Int) -> Int,
    flagsAt: (Int) -> Int,
    boxTopYAt: (Int) -> Float?,
): List<SharedPdfReflowTextLine> {
    val actualCount = minOf(charCount, rawText.length)
    fun textAt(index: Int): String {
        val character = rawText[index]
        return when {
            character.code == 0 -> ""
            character == '\r' || character == '\n' -> character.toString()
            isReflowJunkCode(character.code) -> ""
            character == '\u00A0' || character == '\u0009' -> " "
            character == '\u00AD' -> "-"
            else -> character.toString()
        }
    }
    return buildReaderReflowTextLines(
        count = actualCount,
        textAt = { index -> textAt(index) },
        sizeAt = { index -> sizeAt(index).coerceAtLeast(0f) },
        boldAt = { index -> weightAt(index) > 600 },
        italicAt = { index -> (flagsAt(index) and 64) != 0 },
        penXAt = { 0f },
        glyphTopAt = { index -> boxTopYAt(index) ?: 0f },
        isWrapped = false
    )
}

/**
 * Characters pdfium emits that are not text: unassigned, noncharacters, private-use, lone surrogates and
 * C1 controls. Public because each platform applies its own normalisation against the same list.
 */
fun isReflowJunkCode(code: Int): Boolean = when {
    code == 0xFFFE || code == 0xFFFF || code == 0xFFFD -> true
    code in 0xE000..0xF8FF -> true
    code in 0xD800..0xDFFF -> true
    code in 0x7F..0x9F -> true
    else -> false
}

/**
 * Reading order for a page's mixed text and image elements.
 *
 * Page space is smallest-lower-left, so a larger [SharedPdfReflowPageElement.orderY] is *higher* on the
 * page and reading order is descending. Ties break on `orderY` itself, then on horizontal position, so
 * two lines sharing a baseline keep left-to-right order and nothing depends on the order the platform
 * concatenated its list in — the old merge did, which is how an image could land above the text that
 * preceded it.
 */
fun sharedPdfReflowElementOrder(elements: List<SharedPdfReflowPageElement>): List<SharedPdfReflowPageElement> =
    elements.sortedWith(
        compareByDescending<SharedPdfReflowPageElement> { (it.orderY * 10f).roundToInt() }
            .thenByDescending { it.orderY }
            .thenBy { element ->
                when (element) {
                    is SharedPdfReflowTextElement -> element.line.startX.takeIf { !it.isNaN() } ?: 0f
                    // An image at the same y as a line sits above it: the line is the caption or the
                    // text that follows the figure.
                    is SharedPdfReflowImageElement -> Float.NEGATIVE_INFINITY
                }
            }
    )

// ---------------------------------------------------------------------------------------------------
// Images
// ---------------------------------------------------------------------------------------------------

/**
 * Longest side an inline image is stored at, in pixels; the other side keeps its proportion.
 *
 * A Text View is read on a phone, where the column is a few hundred points across and a 3x display
 * still tops out near this. Storing a scanned page's figure at its native resolution cost 332 KB of
 * base64 against 78 KB at 960, for pixels no screen shows — measured on a real 1600x1000 figure.
 */
const val REFLOW_IMAGE_MAX_PX = 960

/** JPEG quality the downscale is encoded at: below ~70 the artifacting shows in a photograph. */
const val REFLOW_IMAGE_JPEG_QUALITY = 78

/** An image at or under this many pixels a side is left exactly as it is: it is already a glyph or a rule. */
const val REFLOW_IMAGE_MIN_SIDE = 24

/**
 * How an extracted image should be stored, or null when it is too small to be worth anything.
 *
 * Pure pixels-in, pixels-out so every platform agrees and the rule can be tested without a decoder:
 * Android, iOS and desktop all extracted images for themselves and each had its own idea of what to
 * keep. [width] and [height] are the raster's own, which is what the reader has to reserve space for
 * regardless of how far the stored JPEG is scaled.
 */
fun sharedPdfReflowImagePlan(width: Int, height: Int): SharedPdfReflowImagePlan? {
    if (width < REFLOW_IMAGE_MIN_SIDE || height < REFLOW_IMAGE_MIN_SIDE) return null
    val widest = maxOf(width, height)
    if (widest <= REFLOW_IMAGE_MAX_PX) {
        return SharedPdfReflowImagePlan(width, height, quality = REFLOW_IMAGE_JPEG_QUALITY, ratio = 1f)
    }
    // Aspect ratio kept, and the long side set to the cap: a tall figure is capped by its height.
    val scale = REFLOW_IMAGE_MAX_PX.toFloat() / widest
    return SharedPdfReflowImagePlan(
        width = (width * scale).roundToInt().coerceAtLeast(1),
        height = (height * scale).roundToInt().coerceAtLeast(1),
        quality = REFLOW_IMAGE_JPEG_QUALITY,
        ratio = scale
    )
}

/** Size and encoding to store an extracted image at, and the size to reserve on the page for it. */
data class SharedPdfReflowImagePlan(
    /** Width to encode the JPEG at; the page still lays the image out at [layoutWidth]. */
    val width: Int,
    val height: Int,
    val quality: Int,
    /**
     * How far [width] and [height] are scaled from the raster's own size, 1 when it is stored whole.
     *
     * A caller that renders its own bitmap — iOS does — can render at the stored size directly instead
     * of rendering full size, scaling down, and throwing the extra pixels away.
     */
    val ratio: Float,
    /** Width the raster actually has, which the `<img>` reserves space from. */
    val layoutWidth: Int = layoutWidthOf(width, ratio),
    val layoutHeight: Int = layoutHeightOf(height, ratio)
)

/** The raster's own size, which [SharedPdfReflowImagePlan.ratio] was derived from. */
private fun layoutWidthOf(storedWidth: Int, ratio: Float): Int =
    if (ratio >= 1f || ratio <= 0f) storedWidth else (storedWidth / ratio).roundToInt()

private fun layoutHeightOf(storedHeight: Int, ratio: Float): Int =
    if (ratio >= 1f || ratio <= 0f) storedHeight else (storedHeight / ratio).roundToInt()

// ---------------------------------------------------------------------------------------------------
// Emission
// ---------------------------------------------------------------------------------------------------

/** Body size assumed when a page's own type says nothing; only ratios of it are used. */
private const val DEFAULT_BASE_SIZE = 12f

/** Heading thresholds above the body size, from largest to smallest. */
private val HEADING_THRESHOLDS = floatArrayOf(1.6f, 1.28f, 1.10f, 1.04f)

/** First-line indent, in ems of the body size. Anything under this is justification drift. */
private const val INDENT_EM = 0.8f

/** An indent measured against the body edge has to be at least this many points to be believed. */
private const val MIN_INDENT_PT = 4f

/** Extra leading before a line, in multiples of the page's own line pitch, that separates paragraphs. */
private const val PARAGRAPH_GAP_PITCH = 1.45f

/** A line that ends this far short of the page's right edge closes its paragraph. */
private const val SHORT_LINE_EM = 1.2f

/** A run-in heading is at most this fraction of the page's widest body line. */
private const val RUN_IN_MAX_WIDTH_RATIO = 0.6f

/** A page set in columns needs at least this many body lines before the pattern means anything. */
private const val MIN_COLUMN_LINES = 6

/** Width of one column-detection band, as a fraction of the body width. */
private const val COLUMN_BAND_RATIO = 0.2f

/** Share of the busiest band's vote a band needs to count as a column start. */
private const val COLUMN_BAND_SHARE = 0.25f

/** A line may start this far (in em) left of a column's edge and still belong to that column. */
private const val COLUMN_START_TOLERANCE_EM =  0.5f

/**
 * Cells of one table row share a baseline, so they are only this far (in em) apart vertically.
 *
 * Slightly wider than the line-grouping drift because two cells on one row can differ by a point or two
 * when their fonts differ, while consecutive rows are a whole pitch apart.
 */
private const val TABLE_ROW_TOLERANCE_EM = 0.7f

/** A table row carries at least this many cells; two is a column spread or a line with a drop cap. */
private const val TABLE_MIN_CELLS = 3

/** How many aligned rows in a row a table needs before it is one, so a stray wide line is not. */
private const val TABLE_MIN_ROWS = 3

/** Cells of consecutive table rows may differ in left edge by this much (in em) and still align. */
private const val TABLE_ALIGN_TOLERANCE_EM = 0.5f

object SharedPdfReflowHtml {
    fun buildGlobalHtmlHeader(): String = """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="$SHARED_PDF_REFLOW_VERSION_META_NAME" content="$SHARED_PDF_REFLOW_FORMAT_VERSION">
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>
        /* Font family, size and margins belong to the reader: these rules give a page its own rhythm
           (leading, first-line indents, block spacing) and never restyle text the reader already sets. */
        body { line-height: 1.45; margin: 0; padding: 0 1em; }
        p { margin: 0; text-indent: 1.4em; text-align: left; }
        .page-section > p:first-child, h1 + p, h2 + p, h3 + p, h4 + p, li > p { text-indent: 0; }
        ul { margin: 0.35em 0; padding-left: 1.4em; }
        ol { margin: 0.35em 0; padding-left: 1.7em; }
        li { margin: 0 0 0.2em; }
        h1 { margin: 1.1em 0 0.35em; }
        h2 { margin: 1em 0 0.3em; }
        h3 { margin: 0.95em 0 0.25em; }
        h4 { margin: 0.9em 0 0.2em; }
        hr { border: none; border-top: 1px solid currentColor; opacity: 0.25; margin: 1.2em 0; }
        table { border-collapse: collapse; margin: 0.8em 0; max-width: 100%; }
        th, td { border: 1px solid currentColor; padding: 0.15em 0.45em; vertical-align: top; }
        </style>
        </head>
        <body>
    """.trimIndent() + "\n"

    fun buildGlobalHtmlFooter(): String = "\n</body>\n</html>\n"

    fun buildEmptyPageSection(pageNumber: Int): String =
        "<section class=\"page-section\">\n" +
            "<p><em>(No text on this page)</em></p>\n</section>\n"

    fun buildFallbackPageSection(pageNumber: Int, rawText: String): String =
        "<section class=\"page-section\">\n" +
            "<p>${rawText.escapeSharedPdfReflowHtml()}</p>\n</section>\n"

    fun detectRepeatingHeaderFooter(samplePageLines: List<List<String>>): Set<String> {
        val frequency = HashMap<String, Int>()
        samplePageLines.forEach { lines ->
            val edgeLines = lines
                .map { it.trim() }
                .filter { it.length > 2 }
                .let { cleanLines -> cleanLines.take(2) + cleanLines.takeLast(2) }
            edgeLines.forEach { line ->
                frequency[line] = (frequency[line] ?: 0) + 1
            }
        }
        return frequency.filter { it.value >= 3 }.keys
    }

    /**
     * The size that carries the most characters across a sample of the document.
     *
     * A per-page majority made heading levels depend on what else sat on that page: a footnote-heavy
     * page pulled the base down and turned body text into headings; a heading-heavy page pushed it up and
     * flattened real headings. A sample whose largest concentrated size towers over its own majority (a
     * title page, a chapter opening) is dropped first; when every sample looks like that, all count.
     */
    fun documentBaseSize(pages: List<SharedPdfReflowPage>): Float? {
        val perPage = pages.mapNotNull(::sizeHistogram)
        if (perPage.isEmpty()) return null
        val representative = perPage.filter { histogram ->
            val (majoritySize, majorityChars) = histogram.maxByOrNull { it.value } ?: return@filter false
            histogram.none { (size, chars) -> size > majoritySize * 1.6f && chars * 2 > majorityChars }
        }
        val histogram = HashMap<Int, Int>()
        (representative.ifEmpty { perPage }).forEach { page ->
            page.forEach { (size, chars) -> histogram[size] = (histogram[size] ?: 0) + chars }
        }
        return histogram.maxByOrNull { it.value }?.key?.toFloat()
    }

    private fun sizeHistogram(page: SharedPdfReflowPage): Map<Int, Int>? {
        val histogram = HashMap<Int, Int>()
        page.elements.filterIsInstance<SharedPdfReflowTextElement>().forEach { element ->
            element.line.spans.forEach { span ->
                val chars = span.text.count { !it.isWhitespace() }
                if (chars == 0) return@forEach
                val size = span.size.roundToInt().coerceAtLeast(1)
                histogram[size] = (histogram[size] ?: 0) + chars
            }
        }
        return histogram.ifEmpty { null }
    }

    fun buildPageHtml(
        page: SharedPdfReflowPage,
        headerFooterStrings: Set<String> = emptySet()
    ): String = emit(page, headerFooterStrings, baseSize = null)

    /**
     * @param documentBaseSize the passing's body size ([documentBaseSize]); null measures this page
     * alone, which is only right for a single-page document.
     */
    fun buildPageHtml(
        page: SharedPdfReflowPage,
        headerFooterStrings: Set<String>,
        documentBaseSize: Float?
    ): String = emit(page, headerFooterStrings, baseSize = documentBaseSize)

    private fun emit(
        page: SharedPdfReflowPage,
        headerFooterStrings: Set<String>,
        baseSize: Float?
    ): String {
        if (page.elements.isEmpty()) return buildEmptyPageSection(page.pageNumber)
        val lines = page.visibleTextLines(headerFooterStrings)
        if (lines.isEmpty()) {
            val hasImages = page.elements.any { it is SharedPdfReflowImageElement }
            if (hasImages) return buildPageBodyHtml(page, emptyList(), baseSize ?: DEFAULT_BASE_SIZE)
            return buildEmptyPageSection(page.pageNumber)
        }
        val resolvedBase = baseSize
            ?: documentBaseSize(listOf(page))
            ?: lines.maxOfOrNull { it.maxSize }
            ?: DEFAULT_BASE_SIZE
        return buildPageBodyHtml(page, lines, resolvedBase)
    }

    /**
     * One page, in reading order, with exactly one block open at a time.
     *
     * The old emitter tracked `inParagraph` / `inUl` / `inOl` / `inLi` separately and let every "break"
     * line (heading, bullet, number, rule, image) call `closeParagraph()` without closing an open list
     * item, so body text after a list was written nowhere — dropped, not mis-styled. [OpenBlock] makes
     * that unrepresentable, and a body line can only continue a block that is still open.
     *
     * Paragraph logic is geometry-first (see [SharedPdfReflowLineLayout]); a page without boxes degrades
     * to one paragraph per visual line, which is the old safe path.
     */
    private fun buildPageBodyHtml(
        page: SharedPdfReflowPage,
        visibleLines: List<SharedPdfReflowTextLine>,
        baseSize: Float
    ): String {
        val layout = SharedPdfReflowLineLayout.of(visibleLines, baseSize)
        val out = StringBuilder()
        out.append("<section class=\"page-section\">\n")

        var open = OpenBlock.NONE
        var openList = OpenList.NONE

        // The table being emitted: its rows, and how many of them are already out. A row is emitted whole
        // the first time any of its cells is reached, and the remaining cells are then skipped, so the
        // page is still walked element by element in its original order.
        var openTable: List<List<SharedPdfReflowTextLine>>? = null
        var rowsWritten = 0
        fun closeTable() {
            if (openTable != null) out.append("</table>\n")
            openTable = null
            rowsWritten = 0
        }
        /** Emits rows up to and including the cell [line], whose run this cell continues. */
        fun writeTableRowsThrough(line: SharedPdfReflowTextLine) {
            val rows = openTable ?: return
            while (rowsWritten < rows.size) {
                val row = rows[rowsWritten]
                rowsWritten++
                out.append("<tr>")
                row.forEach { cell ->
                    out.append("<td style=\"text-align:left; padding:0.2em 0.6em;\">")
                    out.append(cell.renderSpans(dropWrapHyphen = false))
                    out.append("</td>")
                }
                out.append("</tr>\n")
                if (row.any { it === line }) return
            }
        }

        fun closeList() {
            if (openList != OpenList.NONE) out.append(if (openList == OpenList.UL) "</ul>\n" else "</ol>\n")
            openList = OpenList.NONE
        }
        fun closeBlock() {
            when (open) {
                OpenBlock.PARAGRAPH -> out.append("</p>\n")
                OpenBlock.LIST_ITEM -> out.append("</li>\n")
                OpenBlock.NONE -> Unit
            }
            open = OpenBlock.NONE
        }
        fun closeAll() {
            closeBlock()
            closeList()
            closeTable()
        }
        fun openParagraph() {
            closeAll()
            out.append("<p>")
            open = OpenBlock.PARAGRAPH
        }

        val visible = visibleLines.toSet()
        val pageElements = page.elements

        /**
         * The order to read this page in.
         *
         * Elements arrive sorted top-down. On a single-column page that is already reading order, and it
         * stays exactly as it was. A page set in columns stacks them across the same baselines, so that
         * order interleaves the columns a line at a time and produces nonsense; reading it column by
         * column (keeping line order inside each) is what a person does. Images and anything without
         * geometry cannot be placed in a column, so they keep their place by anchoring the round in which
         * they appear — a full-width figure above two columns keeps sitting above both of them.
         */
        val columns = if (layout.columnCount < 2) 1 else layout.columnCount
        val elements = if (columns < 2) {
            pageElements
        } else {
            val placed = mutableListOf<SharedPdfReflowTextElement>()
            val unplaced = mutableListOf<SharedPdfReflowPageElement>()
            for (element in pageElements) {
                if (element is SharedPdfReflowTextElement) placed += element else unplaced += element
            }
            // Columns left to right, and stable inside each so lines keep their own top-down order. An
            // image cannot be placed in a column, so it leads the page instead of splitting the text.
            placed.sortedBy { layout.columnOf(it.line) } + unplaced
        }
        var previousBody: SharedPdfReflowTextLine? = null

        /**
         * The next body line on the page in *reading* order, skipping images and suppressed elements: a
         * line that ends on a hyphen only drops it when the next thing read is that continued word.
         */
        fun nextBodyAfter(index: Int): SharedPdfReflowTextLine? {
            for (next in index + 1 until elements.size) {
                val candidate = elements[next]
                if (candidate is SharedPdfReflowTextElement && candidate.line in visible) return candidate.line
            }
            return null
        }

        var openColumn = 0
        elements.forEachIndexed { index, element ->
            if (columns > 1 && element is SharedPdfReflowTextElement) {
                val column = layout.columnOf(element.line)
                if (column != openColumn) {
                    // A new column starts at its own top, so the previous column's last line is no longer
                    // "the line before" this one: without this reset the jump back up the page reads as a
                    // paragraph break and every column but the last would be split on its first line.
                    closeAll()
                    previousBody = null
                    openColumn = column
                }
            }
            when (element) {
                is SharedPdfReflowImageElement -> {
                    closeAll()
                    out.append("<div style=\"text-align:center; margin: 0.9em 0;\">\n")
                    // The raster size is carried so the page reserves the image's space before the
                    // bytes arrive: without it every figure reflows the text around it as it decodes.
                    out.append(
                        "<img src=\"data:${element.mimeType};base64,${element.base64Data}\" " +
                            "width=\"${element.width}\" height=\"${element.height}\" " +
                            "style=\"max-width:100%; height:auto;\"/>\n"
                    )
                    out.append("</div>\n")
                }

                is SharedPdfReflowTextElement -> {
                    val line = element.line
                    if (line !in visible) return@forEachIndexed
                    // Markers are matched on the raw line and stripped from its spans: `trim()` drops the
                    // bullet character and the space after it, leaving "alpha" to be read as body text.
                    val bullet = line.text.bulletPrefixLength()
                    val number = NUMBERED_ITEM.find(line.text.trimStart())
                    val heading = layout.headingLevel(line)
                    val dropWrapHyphen = layout.joinOf(nextBodyAfter(index) ?: line, line).isHyphenated

                    // A table is read row by row, so however the cells are ordered coming in this cell
                    // opens or extends it. Every other structure gives way to it: a cell is not a
                    // paragraph, a heading or a list item, whatever its size or marker happens to be.
                    val tableRow = layout.tableRowOf(line)
                    if (tableRow != null) {
                        if (openTable == null) {
                            closeAll()
                            out.append("<table style=\"border-collapse:collapse; margin:0.8em 0; width:100%;\">\n")
                            openTable = layout.tableRows
                        } else {
                            closeBlock()
                            closeList()
                        }
                        writeTableRowsThrough(line)
                        previousBody = line
                        return@forEachIndexed
                    }

                    when {
                        layout.isRule(line) -> {
                            closeAll()
                            out.append("<hr>\n")
                        }

                        heading > 0 -> {
                            closeAll()
                            out.append(
                                "<h$heading>${line.renderSpans(insideHeading = true, dropWrapHyphen = dropWrapHyphen)}</h$heading>\n"
                            )
                        }

                        bullet > 0 -> {
                            closeBlock()
                            if (openList != OpenList.UL) {
                                closeList()
                                out.append("<ul>\n")
                                openList = OpenList.UL
                            }
                            out.append("<li>${line.renderSpans(stripLeading = bullet, dropWrapHyphen = dropWrapHyphen)}")
                            open = OpenBlock.LIST_ITEM
                            previousBody = line
                        }

                        number != null -> {
                            closeBlock()
                            if (openList != OpenList.OL) {
                                closeList()
                                out.append("<ol>\n")
                                openList = OpenList.OL
                            }
                            out.append(
                                "<li>${line.renderSpans(stripLeading = number.range.last + 1, dropWrapHyphen = dropWrapHyphen)}"
                            )
                            open = OpenBlock.LIST_ITEM
                            previousBody = line
                        }

                        else -> {
                            // The block that is open *now*, before this line can change it.
                            val openBlock = open
                                                val continues = openBlock != OpenBlock.NONE &&
                                layout.continuesOpenBlock(line, previousBody, isListItem = openBlock == OpenBlock.LIST_ITEM)
                            if (continues) {
                                if (layout.joinOf(line, previousBody).needsSpace) out.append(" ")
                                out.append(line.renderSpans(dropWrapHyphen = dropWrapHyphen))
                            } else {
                                openParagraph()
                                out.append(line.renderSpans(dropWrapHyphen = dropWrapHyphen))
                            }
                            previousBody = line
                            // Only a block that was already open can end on this line: the first line of a
                            // paragraph is followed by the rest of that paragraph, so it ends nothing even
                            // when the text sits short of the margin.
                            if (continues && !layout.isRunIn(line) && layout.endsParagraph(line)) closeAll()
                        }
                    }
                }
            }
        }

        closeAll()
        out.append("</section>\n")
        return out.toString()
    }

    private enum class OpenBlock { NONE, PARAGRAPH, LIST_ITEM }

    private enum class OpenList { NONE, UL, OL }
}

/**
 * The lines of a page that survive header/footer suppression, in element order.
 *
 * Only a whole element is ever suppressed: a header line is its own element, and a repetition check on
 * a fragment inside a paragraph would drop body text that happens to match a running head.
 */
internal fun SharedPdfReflowPage.visibleTextLines(headerFooterStrings: Set<String>): List<SharedPdfReflowTextLine> =
    elements.mapNotNull { element ->
        if (element !is SharedPdfReflowTextElement) return@mapNotNull null
        val text = element.line.text.trim()
        if (text.isEmpty()) return@mapNotNull null
        if (headerFooterStrings.any { it.equals(text, ignoreCase = true) }) return@mapNotNull null
        element.line
    }

/**
 * @param stripLeading characters of a list marker to drop from the front of the line.
 * @param dropWrapHyphen whether the line's final hyphen was added to fit the line and must not be shown.
 */
private fun SharedPdfReflowTextLine.renderSpans(
    insideHeading: Boolean = false,
    stripLeading: Int = 0,
    dropWrapHyphen: Boolean = false
): String {
    val out = StringBuilder()
    var remaining = stripLeading
    spans.forEach { span ->
        var text = span.text
        if (remaining > 0) {
            val drop = minOf(remaining, text.length)
            text = text.substring(drop)
            remaining -= drop
        }
        // Whitespace stays outside the emphasis tags, and only it does: slicing the escaped string by
        // indexOf lost the last character of a span whose text ended in a space (" d" came back as " ").
        val firstNonSpace = text.indexOfFirst { !it.isWhitespace() }
        if (firstNonSpace < 0) {
            out.append(text.escapeSharedPdfReflowHtml())
            return@forEach
        }
        val lastNonSpace = text.indexOfLast { !it.isWhitespace() }
        out.append(text.substring(0, firstNonSpace).escapeSharedPdfReflowHtml())
        val tags = when {
            insideHeading -> emptyList()
            span.isBold && span.isItalic -> listOf("strong", "em")
            span.isBold -> listOf("strong")
            span.isItalic -> listOf("em")
            else -> emptyList()
        }
        tags.forEach { out.append("<$it>") }
        out.append(text.substring(firstNonSpace, lastNonSpace + 1).escapeSharedPdfReflowHtml())
        tags.asReversed().forEach { out.append("</$it>") }
        out.append(text.substring(lastNonSpace + 1).escapeSharedPdfReflowHtml())
    }
    if (dropWrapHyphen) out.dropTrailingWrapHyphen()
    return out.toString()
}

/**
 * Removes a wrap hyphen from the end of rendered text, and emits it itself when the emphasis tags would
 * otherwise close around it (`demonstra<em>-</em>` must become `demonstra`).
 */
private fun StringBuilder.dropTrailingWrapHyphen() {
    val hyphenChars = charArrayOf('-', '\u2010', '\u00AD')
    var index = length - 1
    while (index >= 0) {
        val last = get(index)
        if (last in hyphenChars) {
            deleteCharAt(index)
            return
        }
        if (last == '>') {
            val open = lastIndexOf("<", index)
            if (open < 0) return
            index = open - 1
            continue
        }
        return
    }
}

private fun String.escapeSharedPdfReflowHtml(): String = this
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&#39;")

/** A list marker and the separator after it; the item's own text starts where the match ends. */
private val NUMBERED_ITEM = Regex("""^(?:\(\d{1,3}\)|\d{1,3}[.)]|\(?[a-zA-Z][.)])\s+""")

private val BULLET_GLYPHS = charArrayOf(
    '\u2022', '\u25AA', '\u25E6', '\u2013', '\u2014', '\u00B7', '\u2043', '\u25CF', '\u2023', '\u2219'
)

/**
 * Length of the bullet marker plus the space that follows it, or 0.
 *
 * The separator is part of the marker: leaving the space behind produced `<li> alpha</li>`, which the
 * reader renders with a gap after the marker because `<li>` is not whitespace-collapsing.
 */
private fun String.bulletPrefixLength(): Int {
    if (isEmpty()) return 0
    val markerLength = when {
        this[0] in BULLET_GLYPHS -> 1
        else -> 0
    }
    if (markerLength == 0) return 0
    var end = markerLength
    while (end < length && this[end] == ' ') end += 1
    return end
}

/**
 * How a line continues the one before it.
 *
 * The two hyphenated cases have already had the wrap hyphen taken out of the emitted previous text; they
 * differ only in whether a space survives in front of the continued word.
 */
enum class LineJoin {
    /** Separate words: emit a space. */
    SPACED,

    /** One word split at the line end: emit nothing, so "demonstra-" + "tion" reads "demonstration". */
    HYPHENATED,

    /** A split word whose next line was stored with a leading space: keep that space. */
    HYPHENATED_LEADING_SPACE,

    /** Two CJK characters: nothing between them. */
    CJK
}

internal val LineJoin.needsSpace: Boolean
    get() = this == LineJoin.SPACED || this == LineJoin.HYPHENATED_LEADING_SPACE

/** Whether the wrap hyphen itself must be dropped from the end of the line that ends with it. */
internal val LineJoin.isHyphenated: Boolean
    get() = this == LineJoin.HYPHENATED || this == LineJoin.HYPHENATED_LEADING_SPACE

/**
 * Page-level measurements the paragraph rules need, derived from the lines themselves so they can be
 * tested from a list of lines and so a page without boxes degrades to one paragraph per line.
 */
internal class SharedPdfReflowLineLayout(
    private val hasGeometry: Boolean,
    private val bodyLeft: Float,
    private val bodyRight: Float,
    private val linePitch: Float,
    private val widestBodyLine: Float,
    private val baseSize: Float,
    /**
     * Left edges of the page's columns, or empty for the ordinary single-column page. A multi-column page
     * stacks its columns across the same baselines, so reading order is column by column, not line by line.
     */
    private val columnStarts: List<Float> = emptyList(),
    /** The body lines a column was measured from, so each column's extent comes from its own text. */
    private val columnLines: List<SharedPdfReflowTextLine> = emptyList()
) {
    companion object {
        fun of(lines: List<SharedPdfReflowTextLine>, baseSize: Float): SharedPdfReflowLineLayout {
            val headingCeiling = baseSize * HEADING_THRESHOLDS.last()
            val bodyLines = lines.filter { it.hasGeometry && it.maxSize <= headingCeiling }
            if (bodyLines.size < 2) {
                return SharedPdfReflowLineLayout(false, 0f, 0f, 0f, 0f, baseSize)
            }
            // The body edge is taken from the longest line: one wide table row or an unlucky glyph
            // overhang must not redefine what "reaches the right margin" means for every paragraph.
            val left = bodyLines.minOf { it.startX }
            val right = bodyLines.maxOf { it.endX }
            val rightEdge = bodyLines.filter { it.maxSize <= baseSize * 1.001f }
                .maxOfOrNull { it.endX }
                ?: right
            // The page's own leading: the most common gap between neighbouring baselines, so that "more
            // leading than usual" is only meaningful in the units this page actually sets.
            val pitch = bodyLines.map { it.baselineY }
                .filter { it.isFinite() }
                .distinct()
                .sorted()
                .zipWithNext { a, b -> b - a }
                .filter { it.isFinite() && it > baseSize * 0.4f }
                .map { (it * 10f).roundToInt() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?.div(10f)
                ?: 0f
            val widest = bodyLines.filter { it.maxSize <= baseSize * 1.001f }
                .maxOfOrNull { it.endX - it.startX }
                ?: bodyLines.maxOf { it.endX - it.startX }
            return SharedPdfReflowLineLayout(
                hasGeometry = pitch > 0f && rightEdge > left,
                bodyLeft = left,
                bodyRight = rightEdge,
                linePitch = pitch,
                widestBodyLine = widest,
                baseSize = baseSize,
                // A table is read row by row, so a page that holds one is not set in columns even when
                // its cells repeat left edges across the page exactly as columns would.
                columnStarts = if (
                    pitch > 0f && rightEdge > left &&
                    detectTableRows(bodyLines, baseSize).isEmpty()
                ) {
                    detectColumnStarts(bodyLines, left, rightEdge)
                } else {
                    emptyList()
                },
                columnLines = bodyLines
            )
        }

        /**
         * Left edges at which body lines start, left to right, when a page is set in more than one column.
         *
         * A multi-column page stacks its columns across the same baselines: a line starting mid-page at the
         * same height as one at the left margin, and repeating down the page. The signal that survives any
         * one stray line is a *band* of left edges, so the body width is cut into fifths and a band holding
         * a real share of the lines is a column. Tenths were tried first and were too fine — a body line
         * starting a few points into its column landed in the next tenth and the vote was lost.
         *
         * Returns an empty list for the common single-column page, so every caller can treat "no columns"
         * as the ordinary case rather than branching on it.
         */
        private fun detectColumnStarts(
            bodyLines: List<SharedPdfReflowTextLine>,
            bodyLeft: Float,
            bodyRight: Float
        ): List<Float> {
            if (bodyLines.size < MIN_COLUMN_LINES) return emptyList()
            val width = bodyRight - bodyLeft
            if (width <= 0f) return emptyList()
            val bandWidth = width * COLUMN_BAND_RATIO
            if (bandWidth <= 0f) return emptyList()
            // Number of bands across the body; the ratio is chosen so this is exact.
            val bandCount = (1f / COLUMN_BAND_RATIO).toInt()
            fun bandOf(line: SharedPdfReflowTextLine): Int =
                (((line.startX - bodyLeft) / bandWidth).toInt()).coerceIn(0, bandCount - 1)
            val votes = bodyLines.groupingBy(::bandOf).eachCount()
            val majority = votes.values.maxOrNull() ?: return emptyList()
            val bands = votes.filterValues { it >= majority * COLUMN_BAND_SHARE }.keys.sorted()
            // A band is a fifth of the body wide and only says *where to look*: the column's real left edge
            // is its own leftmost line, or every line in it would look indented by up to a fifth of the page.
            val starts = bands.map { band ->
                bodyLines.filter { bandOf(it) == band }.minOfOrNull { it.startX } ?: (bodyLeft + band * bandWidth)
            }
            // One column is the ordinary page, and the body margin alone is never worth announcing as a
            // column: the emitter walks a single implicit column exactly as it always did.
            return if (starts.size < 2) emptyList() else starts
        }

        /**
         * Groups [bodyLines] into table rows, or returns an empty list when the page holds no table.
         *
         * Rows are run top-down and the run ends at the first row that does not carry [TABLE_MIN_CELLS]
         * cells aligned with the row before it, so text that merely happens to be ragged beside a table
         * is not swallowed into it.
         */
        private fun detectTableRows(
            bodyLines: List<SharedPdfReflowTextLine>,
            baseSize: Float
        ): List<List<SharedPdfReflowTextLine>> {
            if (bodyLines.size < TABLE_MIN_ROWS || baseSize <= 0f) return emptyList()
            val tolerance = baseSize * TABLE_ROW_TOLERANCE_EM
            // One row per baseline cluster, each read left to right.
            val rows = mutableListOf<MutableList<SharedPdfReflowTextLine>>()
            bodyLines.sortedByDescending { it.baselineY }.forEach { line ->
                val current = rows.lastOrNull()
                if (current != null && current.first().baselineY - line.baselineY <= tolerance) {
                    current += line
                } else {
                    rows += mutableListOf(line)
                }
            }
            val alignTolerance = baseSize * TABLE_ALIGN_TOLERANCE_EM
            fun aligned(upper: List<SharedPdfReflowTextLine>, lower: List<SharedPdfReflowTextLine>): Boolean =
                upper.size == lower.size && upper.zip(lower).all { (a, b) ->
                    abs(a.startX - b.startX) <= alignTolerance
                }

            var best = emptyList<List<SharedPdfReflowTextLine>>()
            var run = mutableListOf<List<SharedPdfReflowTextLine>>()
            fun flush() {
                if (run.size > best.size) best = run
                run = mutableListOf()
            }
            for (row in rows) {
                // Cells are kept in reading order, which for one row is left to right.
                val cells = row.sortedBy { it.startX }
                if (cells.size < TABLE_MIN_CELLS) {
                    flush()
                    continue
                }
                if (run.isNotEmpty() && !aligned(run.last(), cells)) flush()
                run += cells
            }
            flush()
            return if (best.size >= TABLE_MIN_ROWS) best else emptyList()
        }
    }


    /** Index of the column [line] is set in, 0 for a single-column page. */
    fun columnOf(line: SharedPdfReflowTextLine): Int {
        if (columnStarts.size < 2 || !line.hasGeometry) return 0
        // The last start at or left of the line wins; tolerance keeps a line set a hair inside its
        // column from falling back into the previous one.
        val index = columnStarts.indexOfLast { line.startX >= it - baseSize * COLUMN_START_TOLERANCE_EM }
        return if (index < 0) 0 else index
    }

    /** Number of columns the page is set in; always at least 1. */
    val columnCount: Int get() = maxOf(1, columnStarts.size)

    /**
     * Body lines that belong to a table, and the cells of each of its rows.
     *
     * A table is recognised by repetition rather than by any single row looking tabular: its cells are
     * narrow pieces of text, several to a baseline, and the same left edges come back row after row.
     * Repetition is what tells it apart from a page set in columns, whose lines also share baselines and
     * also leave the column's lines looking short — but whose measures never line up more than once. Two
     * cells is never enough to be a row, since a spread of two columns or a line with a drop cap does
     * that, so a row needs [TABLE_MIN_CELLS] and a table needs [TABLE_MIN_ROWS] aligned ones.
     *
     * Empty when the page holds no table, and always empty on a page set in columns: the two layouts
     * cannot both be read. Columns are detected first for that reason, because a table's cells look
     * exactly like a wide page's columns — four narrow runs of text repeating down the page — and it is
     * the table that must win, being the more specific of the two.
     */
    val tableRows: List<List<SharedPdfReflowTextLine>> = if (columnStarts.size >= 2) emptyList() else {
        detectTableRows(columnLines, baseSize)
    }

    /** The table rows that hold [line], or null when it is ordinary text. */
    fun tableRowOf(line: SharedPdfReflowTextLine): List<SharedPdfReflowTextLine>? =
        tableRows.firstOrNull { row -> row.any { it === line } }

    /** How far each column's own text reaches, right edge per column; the body's edge for a single one. */
    private val columnExtents: List<Float> =
        if (columnStarts.size < 2) {
            listOf(bodyRight)
        } else {
            columnStarts.indices.map { column ->
                columnLines.filter { columnOf(it) == column }.maxOfOrNull { it.endX } ?: bodyRight
            }
        }

    fun headingLevel(line: SharedPdfReflowTextLine): Int {
        val size = line.maxSize
        return HEADING_THRESHOLDS.indexOfFirst { size > baseSize * it } + 1
    }

    fun isRule(line: SharedPdfReflowTextLine): Boolean {
        val trimmed = line.text.trim()
        return trimmed.length >= 3 &&
            trimmed.all { it == '-' || it == '=' || it == '_' || it == '\u2014' || it.isWhitespace() }
    }

    /**
     * Whether this body line belongs to the open block.
     *
     * A line that is indented, or that follows with more than the page's own leading, opens a new block;
     * so does one that follows a line ending a sentence. A list item is set inside the list's indent, so
     * a line back at the body margin ends the list instead of being swallowed by its last item.
     *
     * @param isListItem whether the open block is a list item rather than a paragraph.
     */
    fun continuesOpenBlock(
        line: SharedPdfReflowTextLine,
        previous: SharedPdfReflowTextLine?,
        isListItem: Boolean = false
    ): Boolean {
        if (previous == null || !hasGeometry || !line.hasGeometry) return true
        if (isIndented(line)) return false
        // A list item's text is set inside the list indent, so prose that returns to the body margin ends
        // the list instead of being swallowed by its last item.
        if (isListItem && isAtBodyMargin(line)) return false
        if (previous.baselineY - line.baselineY > linePitch * PARAGRAPH_GAP_PITCH + baseSize * 0.05f) return false
        if (endsSentence(previous.text)) return false
        return true
    }

    /** Whether the line starts inside an indent rather than at the body's left edge. */
    fun isIndented(line: SharedPdfReflowTextLine): Boolean =
        hasGeometry && line.hasGeometry &&
            line.startX - columnLeftOf(line) > maxOf(INDENT_EM * baseSize, MIN_INDENT_PT)

    /** Whether the line starts at the body margin. */
    fun isAtBodyMargin(line: SharedPdfReflowTextLine): Boolean = !isIndented(line)

    /** A short line without closing punctuation is a run-in heading and stays with what follows. */
    fun isRunIn(line: SharedPdfReflowTextLine): Boolean {
        val measure = columnWidthOf(line)
        if (!hasGeometry || measure <= 0f || !line.hasGeometry) return false
        return !endsSentence(line.text) && (line.endX - line.startX) <= measure * RUN_IN_MAX_WIDTH_RATIO
    }

    /**
     * Width a line is set to, for comparing one line's length against its neighbours'.
     *
     * A column is its own measure: measured against the page's widest line every line in a column looks
     * like a run-in heading, and each one then starts a paragraph of its own.
     */
    private fun columnWidthOf(line: SharedPdfReflowTextLine): Float {
        if (columnStarts.size < 2) return widestBodyLine
        val left = columnStarts[columnOf(line)]
        return columnRightOf(line) - left
    }

    /** A short last line (or a run-in heading) closes the paragraph. */
    fun endsParagraph(line: SharedPdfReflowTextLine): Boolean {
        if (!hasGeometry || !line.hasGeometry) return true
        if (isRunIn(line)) return false
        // A column is a measure of its own: its last line is short against its own right edge, which for
        // every column but the last sits well inside the page's.
        return line.endX < columnRightOf(line) - SHORT_LINE_EM * baseSize
    }

    /**
     * Left edge of the column [line] is set in, which for a single-column page is the body margin.
     *
     * This is the column's true margin — the left edge of its own leftmost line — not the band that
     * detected it: a band is a fifth of the body wide, so using it would make every line in the column
     * look indented by up to a fifth of the page.
     */
    private fun columnLeftOf(line: SharedPdfReflowTextLine): Float =
        if (columnStarts.size < 2) bodyLeft else columnStarts[columnOf(line)]

    /** Right edge of the column [line] is set in, which for a single-column page is the body's. */
    fun columnRightOf(line: SharedPdfReflowTextLine): Float {
        if (columnStarts.size < 2) return bodyRight
        // The measure of a column is how far its own text reaches, not where the next column begins: the
        // gutter between them is not part of either, and counting it made every line of a column look
        // short of its margin and so end a paragraph on its own.
        return columnExtents.getOrElse(columnOf(line)) { bodyRight }
    }

    /**
     * How the previous line and this one meet: as separate words, or run together because a word was
     * hyphenated to fit the line and [LineJoin.HYPHENATED_LEADING_SPACE] characters of the previous
     * line's trailing spaces stay behind.
     */
    fun joinOf(line: SharedPdfReflowTextLine, previous: SharedPdfReflowTextLine?): LineJoin {
        val previousText = previous?.text?.trimEnd().orEmpty()
        if (previousText.isEmpty()) return LineJoin.SPACED
        val last = previousText.last()
        val first = line.text.firstOrNull { !it.isWhitespace() } ?: return LineJoin.SPACED
        // Normalisation already turned a soft hyphen into a plain one, but a caller that built lines
        // itself can still hand one over: it is a break hint and never shown, so it joins like a wrap.
        if (last == '\u00AD') return LineJoin.HYPHENATED
        // A typed hyphen is followed by a space ("pre- and post-war"); one directly before a letter was
        // added to fit the line, so the reader joins the word and the hyphen goes.
        if ((last == '-' || last == '\u2010') && first.isLetterOrDigit()) {
            return if (line.text.startsWith(' ')) LineJoin.HYPHENATED_LEADING_SPACE
            else LineJoin.HYPHENATED
        }
        if (last.isCjk() && first.isCjk()) return LineJoin.CJK
        return LineJoin.SPACED
    }

    private fun endsSentence(text: String): Boolean {
        val last = text.trimEnd().lastOrNull() ?: return true
        return last in ".!?\u2026\u3002\uFF01\uFF1F" || last == '"' || last == '\u201D'
    }

    private fun Char.isCjk(): Boolean = when (code) {
        in 0x2E80..0x2FDF, in 0x3040..0x30FF, in 0x3400..0x4DBF, in 0x4E00..0x9FFF,
        in 0xF900..0xFAFF, in 0xFF00..0xFFEF, in 0xAC00..0xD7AF -> true
        else -> false
    }
}
