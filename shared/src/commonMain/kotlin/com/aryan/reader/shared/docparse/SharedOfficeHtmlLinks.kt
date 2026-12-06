package com.aryan.reader.shared.docparse

/**
 * Audit of the fragment links an office conversion emits.
 *
 * Both DOCX engines turn a Word table of contents into `href="#_Toc..."` links, but
 * office_oxide renders internal `w:hyperlink w:anchor` targets without ever parsing
 * `w:bookmarkStart`, so its HTML links nowhere. Mammoth and [SharedDocxDocumentParser]
 * define the destination as `<a id="_Toc...">`, so a render whose links outnumber its
 * anchors is a render whose TOC cannot work. The platform loaders gate on this the same
 * way they already gate on dropped images, and the gate disappears once office_oxide
 * emits bookmark ids upstream.
 */
object SharedOfficeHtmlLinks {

    private val FRAGMENT_HREF = Regex("""href\s*=\s*["']#([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val ID_ATTRIBUTE = Regex("""\bid\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val ANCHOR_NAME = Regex("""<a\b[^>]*\bname\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)

    /**
     * Fragment targets of `href="#..."` links that no `id` or `<a name>` in [html] defines.
     * Empty when every internal link has a destination (or there are none).
     *
     * Word bookmark names are plain ASCII (`_Toc` plus digits), so no percent-decoding is
     * involved: the name in the link and the name in the anchor are byte-identical.
     */
    fun unresolvedFragmentTargets(html: String): List<String> {
        if (html.isEmpty()) return emptyList()
        val targets = FRAGMENT_HREF.findAll(html)
            .map { it.groupValues[1] }
            .filter(String::isNotEmpty)
            .toList()
        if (targets.isEmpty()) return emptyList()

        val anchors = HashSet<String>()
        ID_ATTRIBUTE.findAll(html).forEach { anchors += it.groupValues[1] }
        ANCHOR_NAME.findAll(html).forEach { anchors += it.groupValues[1] }
        return targets.filterNot(anchors::contains).distinct()
    }
}
