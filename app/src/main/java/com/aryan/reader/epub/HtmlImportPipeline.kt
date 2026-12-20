package com.aryan.reader.epub

import org.jsoup.nodes.Element
import org.jsoup.safety.Safelist

/**
 * Shared primitives for the HTML import pipeline ([SingleFileImporter]): chapter
 * splitting that never breaks a tag, and a sanitizer that preserves paragraph
 * alignment while forbidding all other inline CSS.
 *
 * Split out of `SingleFileImporter` so that file stays under its architecture
 * line budget; everything here is stateless.
 */

/** Common log tag for DOCX image diagnostics (bridge, parity gate, chapter images). */
internal const val DOCX_IMAGE_DEBUG_TAG = "DocxImageDebug"

/** Block elements whose alignment the reader preserves (see [retainTextAlignAttributes]). */
private val blockTagsWithAlign = listOf(
    "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "li", "td", "th", "section", "article",
)

/**
 * The safelist every HTML import is cleaned with (HTML, DOCX, Markdown, Text).
 *
 * `align` is allowlisted only on block elements, `text-indent: 0` survives as
 * [htmlImportNoIndentAttribute], and `style` stays forbidden, so document fonts and
 * colours can never leak into the reader's own typography. `role` survives on the note
 * elements the readers classify footnote links by: Markdown footnotes are rendered
 * already marked, and [retainNoteRoleAttributes] derives the marker from `epub:type`
 * for imported EPUB chapters, whose footnote resolver reads both clues.
 */
internal fun buildHtmlImportSafelist(): Safelist {
    val safelist = Safelist.relaxed()
        .addTags("article", "aside", "details", "div", "figcaption", "figure", "footer", "header", "hr", "main", "section", "summary")
        .addAttributes(":all", "class", "dir", "id", "lang", "title")
        .addAttributes("a", "name", "target")
        // Chapters are parsed against [HTML_IMPORT_BASE_URI], so book-relative link targets
        // ("chapter.xhtml#note", "../notes.xhtml#fn1") resolve to the file scheme; without it
        // every in-book link would survive without its href.
        .addProtocols("a", "href", "http", "https", "mailto", "tel", "file", "#")
        .addProtocols("img", "src", "http", "https", "data", "file", "content")
    blockTagsWithAlign.forEach { tag -> safelist.addAttributes(tag, "align", htmlImportNoIndentAttribute) }
    htmlImportNoteTags.forEach { tag -> safelist.addAttributes(tag, "role", "epub:type") }
    htmlImportNoteTags.forEach { tag -> safelist.addAttributes(tag, "role", "epub:type") }
    return safelist
}
/** In-memory base URI imported fragments are parsed against; nothing is ever fetched from it. */
internal const val HTML_IMPORT_BASE_URI = "file:///epub-chapter/"

/**
 * Undoes the base-URI resolution Jsoup performs while sanitizing.
 *
 * Jsoup judges an href against its resolved absolute URL, so a body parsed without a base URI
 * can never validate a book-relative link: `chapter.xhtml#note` resolves to nothing and the
 * safelist drops the attribute. Parsing against [HTML_IMPORT_BASE_URI] fixes the verdict but
 * leaves the *output* holding `file:/epub-chapter/chapter.xhtml#note`. Turning that back into
 * the author's relative target keeps the saved chapter markup book-relative, which is what every
 * reader expects, and keeps absolute links the author wrote untouched.
 */
internal fun restoreImportRelativeUrls(root: Element) {
    root.select("[href], [src]").forEach { element ->
        for (attributeName in listOf("href", "src")) {
            val value = element.attr(attributeName)
            // "chapter.xhtml#note" is stored resolved inside the base directory, while a bare
            // "#note" is stored resolved against the directory itself (".../#note").
            val resolvedInDirectory = value.startsWith(IMPORT_BASE_URI_FRAGMENT_PREFIX, ignoreCase = true)
            if (!resolvedInDirectory && !value.startsWith(IMPORT_BASE_URI_RESOLVED_PREFIX, ignoreCase = true)) {
                continue
            }
            val relative = value.substring(IMPORT_BASE_URI_RESOLVED_PREFIX.length)
                .removePrefix("#")
            element.attr(attributeName, if (resolvedInDirectory) "#$relative" else relative.ifEmpty { "/" })
        }
    }
}

private const val IMPORT_BASE_URI_RESOLVED_PREFIX = "file:/epub-chapter/"
private const val IMPORT_BASE_URI_FRAGMENT_PREFIX = "file:/epub-chapter/#"

/** Elements that can be a footnote reference or a footnote definition container. */
private val htmlImportNoteTags = listOf("a", "li", "aside", "section", "div", "span", "p")

/**
 * Carries `epub:type="noteref"` into `role="doc-noteref"`, the marker the footnote
 * resolver already understands, since sanitization keeps `role` and drops `epub:type`.
 */
internal fun retainNoteRoleAttributes(root: Element) {
    for (element in root.select("[epub:type], [role]")) {
        val isNoteref = element.attr("epub:type").split(Regex("""\s+""")).any { it.equals("noteref", true) } ||
            element.attr("role").split(Regex("""\s+""")).any { it.equals("doc-noteref", true) }
        if (isNoteref && element.attr("role").isBlank()) {
            element.attr("role", "doc-noteref")
        }
    }
}

/**
 * Spelling of `text-indent: 0` in common book CSS. The reader honors an author's "no
 * indentation" rule over its own indent setting, so it must survive sanitization.
 */
private val htmlImportNoIndentValues = setOf(
    "0", "0em", "0rem", "0px", "0pt", "0%", "0pc", "0ex", "0ch", "0vw",
)

/**
 * Carries `text-indent` from inline `style` into the `data-reader-text-indent` attribute
 * before sanitization strips all styles, mirroring [retainTextAlignAttributes]. Only the
 * "no indent" value is carried: any other length is already rejected by the reader's
 * cascade rules, so there is nothing else to preserve.
 */
internal fun retainTextIndentAttributes(root: Element) {
    for (element in root.select(blockTagsWithAlign.joinToString(", "))) {
        val indent = Regex("""text-indent\s*:\s*([^;!]+)""", RegexOption.IGNORE_CASE)
            .find(element.attr("style").replace("!important", ""))
            ?.groupValues?.get(1)
            ?.trim()
            ?.lowercase()
            ?: continue
        if (indent in htmlImportNoIndentValues) {
            element.attr(htmlImportNoIndentAttribute, "0")
        }
    }
}

/** Attribute [retainTextIndentAttributes] stores the author's "no indent" rule in. */
internal const val htmlImportNoIndentAttribute = "data-reader-text-indent"


private val retainedTextAlignValues = setOf("left", "right", "center", "justify")

/**
 * Carries `text-align` from inline `style` into the `align` attribute before
 * sanitization strips all styles. Neither DOCX engine emits alignment today
 * (office_oxide parses `w:jc` into its IR but its HTML renderer drops it;
 * mammoth never emits it), but Google Docs and Word center titles and headings
 * routinely — without this the fix, when it lands upstream, would die in our
 * sanitizer a second time. Values outside the four literals are dropped, so no
 * CSS can smuggle through.
 */
internal fun retainTextAlignAttributes(root: Element) {
    for (element in root.select(blockTagsWithAlign.joinToString(", "))) {
        val align = element.attr("style").extractTextAlignValue() ?: continue
        element.attr("align", align)
    }
}

internal fun String.extractTextAlignValue(): String? {
    // CSS property names are ASCII case-insensitive; values are lowercased to
    // match the allowlist.
    val value = Regex("text-align\\s*:\\s*([A-Za-z]+)", RegexOption.IGNORE_CASE)
        .find(this)?.groupValues?.getOrNull(1)
        ?: return null
    return value.lowercase().takeIf { it in retainedTextAlignValues }
}

/**
 * Chooses where the current chapter chunk ends. Small tags are kept whole by
 * breaking before them; giant tags (multi-megabyte `data:` images) and tags
 * continued from an earlier chunk/line extend to their closing bracket so the
 * tag stays whole even if the chapter overflows its budget. Every return
 * exceeds `start`, so the caller always makes progress.
 */
internal fun findHtmlChunkEnd(
    source: String,
    start: Int,
    requestedEnd: Int,
    absoluteEnd: Int,
    startsInTag: Boolean,
): Int {
    if (requestedEnd >= absoluteEnd) return absoluteEnd

    if (!startsInTag) {
        val tagStart = source.lastIndexOf('<', requestedEnd - 1)
        val tagEnd = source.lastIndexOf('>', requestedEnd - 1)
        if (tagStart > tagEnd && tagStart >= start) {
            // Inside a tag that starts in this chunk: break before it when
            // small, so chapters stay balanced…
            if (tagStart > start && requestedEnd - tagStart <= 4096) {
                return tagStart
            }
            // …but a giant tag (or one starting exactly here) extends to
            // its end instead of splitting.
            val close = source.indexOf('>', requestedEnd)
            return if (close >= 0) minOf(close + 1, absoluteEnd) else absoluteEnd
        }
        return requestedEnd
    }

    // Continuing a tag from an earlier chunk/line: extend to its closing
    // bracket so the tag stays whole even if the chapter overflows.
    val close = source.indexOf('>', requestedEnd)
    return if (close >= 0) minOf(close + 1, absoluteEnd) else absoluteEnd
}

/**
 * Returns true when [end] sits inside a `<…>` tag, scanning [start]..[end]
 * from [initiallyInTag]. Quote-aware, so `>` inside attribute values does
 * not end the tag early. Used only for split decisions; a wrong answer
 * merely reproduces the old split behaviour, never corrupts content.
 */
internal fun scanHtmlTagState(segment: String, start: Int, end: Int, initiallyInTag: Boolean): Boolean {
    var inTag = initiallyInTag
    var quote: Char? = null
    var index = start
    while (index < end) {
        val char = segment[index]
        if (quote != null) {
            if (char == quote) {
                quote = null
            }
        } else if (inTag) {
            if (char == '"' || char == '\'') {
                quote = char
            } else if (char == '>') {
                inTag = false
            }
        } else if (char == '<') {
            inTag = true
        }
        index++
    }
    return inTag
}
