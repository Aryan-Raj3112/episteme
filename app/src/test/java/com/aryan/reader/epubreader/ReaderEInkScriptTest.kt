package com.aryan.reader.epubreader

import com.aryan.reader.shared.eInkHighlightCssColor
import com.aryan.reader.shared.reader.readerEInkDocumentCss
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Android reader builds its own chapter document, so the e-ink rules reach the page through
 * one JavaScript call instead of the shared document builder. These are the properties that
 * call has to keep: it switches on exactly when the panel is mono, it carries the shared rules
 * verbatim when on, and it hands the page a highlight grey that matches the rest of the reader.
 */
class ReaderEInkScriptTest {

    @Test
    fun `a mono panel switches the rules on and carries the shared css`() {
        val css = readerEInkDocumentCss()
        val script = readerEInkScript(css, "#000000", darkPage = false)

        assertTrue(script.startsWith("javascript:window.applyReaderEInk(true, "))
        // The rules are the shared ones, not a second copy of the reader CSS.
        assertTrue(script.contains("html.reader-eink img"))
        assertTrue(script.contains("grayscale(1)"))
        assertTrue(script.endsWith(");"))
    }

    @Test
    fun `a colour panel switches the rules off so the page sheds them`() {
        val script = readerEInkScript("", "#000000", darkPage = false)

        assertTrue(script.startsWith("javascript:window.applyReaderEInk(false, "))
    }

    @Test
    fun `the highlight grey follows the page polarity`() {
        val onPaper = readerEInkScript(readerEInkDocumentCss(), "#000000", darkPage = false)
        val onInk = readerEInkScript(readerEInkDocumentCss(), "#FFFFFF", darkPage = true)

        assertTrue(onPaper.contains(eInkHighlightCssColor(darkPage = false)))
        assertTrue(onInk.contains(eInkHighlightCssColor(darkPage = true)))
        assertFalse(onPaper.contains(eInkHighlightCssColor(darkPage = true) + "\""))
    }

    @Test
    fun `css is quoted so no rule can close the string and run as code`() {
        val script = readerEInkScript("html { content: \"</script>\"; }", "#000000", darkPage = false)

        // A literal </script> would end the script element in an inline document.
        assertFalse(script.contains("</script>"))
        assertTrue(script.contains("<\\/script>") || script.contains("\\u003c"))
    }

    @Test
    fun `the document css targets the root class the shell writes`() {
        val css = readerEInkDocumentCss()

        // Every rule hangs off html.reader-eink, which is the class EpubReaderRenderSurfaces
        // puts on <html> and the class applyReaderEInk toggles.
        assertTrue(css.contains("html.reader-eink"))
        assertFalse(css.contains(".reader-content"))
    }
}
