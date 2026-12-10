package com.aryan.reader.shared.docparse

/**
 * Hook the native md4c binding consults while rendering, so markdown footnotes reach the
 * reader's footnote pipeline on every surface.
 *
 * md4c's HTML renderer writes `<sup><a href="#fn-1" id="fnref-1-1">1</a></sup>` for
 * references and `<li id="fn-1">` for definitions. The reader classifies a note link by
 * `epub:type="noteref"`/`role="doc-noteref"` (what EPUB footnotes carry), so markdown
 * ones must carry it too, and the definition item too so the note lookup can find the
 * container. md4c asks this object for the attribute text of each such tag: kind `"a"`
 * passes the id of the matched footnote definition, kind `"li"` the definition's id.
 */
internal object Md4cHtmlAttributeHook {
    /** Markdown footnote references and definitions are semantic notes. */
    @JvmStatic
    fun resolve(kind: String, id: Int): String =
        if (kind == "a" || kind == "li") " role=\"doc-noteref\"" else ""
}