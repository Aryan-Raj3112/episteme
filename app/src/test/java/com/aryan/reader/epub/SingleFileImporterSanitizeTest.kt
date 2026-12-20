package com.aryan.reader.epub

import android.content.Context
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `SingleFileImporter.sanitizeHtmlFragment` runs on every streamed chapter, and a chapter can be
 * millions of characters, so its intermediate copies are a real memory cost: the old version
 * serialised the parsed body to a String (`body.html()`), re-parsed that through `Jsoup.clean(...)`
 * and serialised again — three full-size copies of the chapter and two DOMs for one output — which
 * OOMed on a 256 MB heap while importing a DOCX (docs/crashlytics-triage.md#141).
 */
class SingleFileImporterSanitizeTest {

    private val importer = SingleFileImporter(mockk<Context>(relaxed = true))

    @Test
    fun `sanitising strips scripts and styles but keeps body markup and alignment`() {
        val html = """
            <p style="text-align: justify">Body text</p>
            <script>alert('leaked')</script>
            <style>p { color: red }</style>
            <noscript><img src="http://example.com/tracker.png"></noscript>
            <template><p>template body</p></template>
            <table><tbody><tr><td>cell text</td></tr></tbody></table>
        """.trimIndent()

        val cleaned = importer.sanitizeHtmlFragment(html)

        assertFalse("script text must not survive", cleaned.contains("alert(", ignoreCase = true))
        assertFalse("stylesheet must not survive", cleaned.contains("color: red", ignoreCase = true))
        assertFalse("noscript payload must not survive", cleaned.contains("tracker.png", ignoreCase = true))
        assertFalse("template payload must not survive", cleaned.contains("template body", ignoreCase = true))
        assertTrue("body text must survive", cleaned.contains("Body text"))
        assertTrue("table markup must survive", cleaned.contains("cell text"))
        // `retainTextAlignAttributes` moves text-align into `align` before the safelist drops `style`.
        assertTrue("alignment must survive", cleaned.contains("align=\"justify\""))
        assertFalse("inline style must not survive", cleaned.contains("style=", ignoreCase = true))
    }

    @Test
    fun `sanitising keeps footnote markers and the authors no indent rule`() {
        // Imported chapters are sanitized before they reach the readers, so the two things the
        // cascade needs from the book must come through the safelist: which links open a note,
        // and an author's explicit "no indentation" paragraph style.
        val html = """
            <p epub:type="noteref"><a epub:type="noteref" href="notes.xhtml#fn1">1</a></p>
            <p class="noindent" style="text-indent: 0 !important">Flush left.</p>
            <p style="text-indent: 2em">Indented as written.</p>
            <section class="footnotes"><ol><li id="fn1" role="doc-noteref"><p>Note</p></li></ol></section>
        """.trimIndent()

        val cleaned = importer.sanitizeHtmlFragment(html)

        assertTrue(
            "noteref role must survive on the reference",
            cleaned.contains("""<a epub:type="noteref" href="notes.xhtml#fn1" role="doc-noteref">"""),
        )
        assertTrue(
            "the author's no-indent rule must survive",
            cleaned.contains("""data-reader-text-indent="0""""),
        )
        assertFalse("other indents are not carried", cleaned.contains("2em"))
        assertTrue("note targets keep their role", cleaned.contains("""role="doc-noteref""""))
        assertFalse("inline style must not survive", cleaned.contains("style=", ignoreCase = true))
    }

    @Test
    fun `sanitising keeps text view footnote and drop cap markup`() {
        // Text View markup is generated for the reader, so the classes that style a drop cap and the
        // footnote container (inline styles are stripped) and the note link/target must survive.
        val html = """
            <section class="page-section">
            <p><span class="dropcap dropcap-4">T</span>his paragraph opens with a cap<sup><a href="#reflow-note-1-1">1</a></sup>.</p>
            <div class="footnotes">
            <hr/>
            <p id="reflow-note-1-1"><sup>1</sup>&#160;The first note</p>
            </div>
            </section>
        """.trimIndent()

        val cleaned = importer.sanitizeHtmlFragment(html)

        assertTrue("drop cap classes must survive", cleaned.contains("""class="dropcap dropcap-4""""))
        assertTrue("footnote container class must survive", cleaned.contains("""class="footnotes""""))
        assertTrue("the reference link must survive", cleaned.contains("""href="#reflow-note-1-1""""))
        assertTrue("the note target must survive", cleaned.contains("""id="reflow-note-1-1""""))
        assertTrue("the footnote rule must survive", cleaned.contains("<hr"))
    }

    @Test
    fun `sanitising keeps word toc link targets so taps can follow them`() {
        // office_oxide and mammoth both render a Word TOC as a plain fragment link plus
        // the bookmark as a zero-length anchor. The safelist must keep both, or a tap
        // has nothing to resolve no matter what the readers do.
        val html = """
            <p><a href="#_Toc1001">1. Getting Started</a></p>
            <h1><a id="_Toc1001"></a>1. Getting Started</h1>
        """.trimIndent()

        val cleaned = importer.sanitizeHtmlFragment(html)

        assertTrue("toc link must survive", cleaned.contains("href=\"#_Toc1001\""))
        assertTrue("bookmark target must survive", cleaned.contains("id=\"_Toc1001\""))
    }

    @Test
    fun `sanitising does not serialise and re-parse the body`() {
        val source = sourceFile("com/aryan/reader/epub/SingleFileImporter.kt").readText()
        val body = source.substringAfter("internal fun sanitizeHtmlFragment")
            .substringBefore("private fun removeLeadingDuplicateTitleText")
        // Comments explain the removed calls, so match code only.
        val code = body.lines()
            .filterNot { line ->
                val trimmed = line.trimStart()
                trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
            }
            .joinToString("\n")

        assertFalse(
            "sanitizeHtmlFragment must not serialise the parsed body (body.html())",
            code.contains("body.html()")
        )
        assertFalse(
            "sanitizeHtmlFragment must not re-parse through Jsoup.clean(String)",
            code.contains("Jsoup.clean(")
        )
        assertTrue(
            "the safelist must run on the already-parsed document",
            code.contains("Cleaner(htmlSafelist).clean(dirtyDocument)")
        )
        assertTrue(
            "the output must be serialised exactly once",
            code.indexOf("Cleaner(htmlSafelist).clean(dirtyDocument)") <
                code.indexOf(".body().html()")
        )
    }

    private fun sourceFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/java/$relativePath"),
            File("app/src/main/java/$relativePath")
        )
        return candidates.firstOrNull(File::isFile)
            ?: error("Unable to locate $relativePath from ${File(".").absolutePath}")
    }
}
