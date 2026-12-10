package com.aryan.reader.shared.opds

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedOpdsAcquisitionTest {
    @Test
    fun extractsStandardEbooksMetaRefresh() {
        val html = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head>
              <meta http-equiv="refresh" content="0; url=/ebooks/jane-austen/pride-and-prejudice/downloads/jane-austen_pride-and-prejudice.epub?download-token=1796633691.abc" />
            </head>
            </html>
        """.trimIndent()

        assertEquals(
            "/ebooks/jane-austen/pride-and-prejudice/downloads/jane-austen_pride-and-prejudice.epub?download-token=1796633691.abc",
            SharedOpdsAcquisition.metaRefreshUrl(html)
        )
    }

    @Test
    fun acceptsReorderedUppercaseAndUnquotedAttributes() {
        val html = "\uFEFF<META CONTENT='0;URL=https://example.org/book.epub?a=1&amp;b=2' HTTP-EQUIV=Refresh>"

        assertEquals(
            "https://example.org/book.epub?a=1&b=2",
            SharedOpdsAcquisition.metaRefreshUrl(html)
        )
    }

    @Test
    fun ignoresNonRefreshAndMalformedMetaTags() {
        val html = """
            <meta name="description" content="0; url=/not-a-refresh.epub">
            <meta http-equiv="refresh">
            <meta http-equiv="refresh" content="5">
        """.trimIndent()

        assertNull(SharedOpdsAcquisition.metaRefreshUrl(html))
    }

    @Test
    fun detectsHtmlResponsesAndPrefixes() {
        assertTrue(SharedOpdsAcquisition.isHtmlContentType("application/xhtml+xml; charset=utf-8"))
        assertTrue(SharedOpdsAcquisition.isHtmlContentType("text/html"))
        assertFalse(SharedOpdsAcquisition.isHtmlContentType("application/epub+zip"))
        assertFalse(SharedOpdsAcquisition.isHtmlContentType(null))

        assertTrue(SharedOpdsAcquisition.looksLikeHtmlPrefix("  <?xml version='1.0'?><html></html>"))
        assertTrue(SharedOpdsAcquisition.looksLikeHtmlPrefix("<!doctype HTML><html>"))
        assertFalse(SharedOpdsAcquisition.looksLikeHtmlPrefix("PK\u0003\u0004"))
    }

    @Test
    fun resolvesAbsoluteRootAndRelativeReferences() {
        val base = "https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice/downloads/book.epub?x=1"

        assertEquals(
            "https://other.example/book.epub",
            SharedOpdsAcquisition.resolveUrl(base, "https://other.example/book.epub")
        )
        assertEquals(
            "https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice/downloads/real.epub?token=1",
            SharedOpdsAcquisition.resolveUrl(base, "real.epub?token=1")
        )
        assertEquals(
            "https://standardebooks.org/downloads/real.epub",
            SharedOpdsAcquisition.resolveUrl(base, "/downloads/real.epub")
        )
        assertEquals(
            "https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice/real.epub",
            SharedOpdsAcquisition.resolveUrl(base, "../real.epub")
        )
        assertEquals(
            "https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice/downloads/book.epub?token=1",
            SharedOpdsAcquisition.resolveUrl(base, "?token=1")
        )
        assertEquals(
            "https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice/downloads/book.epub#start",
            SharedOpdsAcquisition.resolveUrl(base, "#start")
        )
    }

    @Test
    fun rejectsNonHttpReferences() {
        val base = "https://standardebooks.org/book.epub"

        assertNull(SharedOpdsAcquisition.resolveUrl(base, "javascript:alert(1)"))
        assertNull(SharedOpdsAcquisition.resolveUrl(base, "file:///etc/passwd"))
        assertNull(SharedOpdsAcquisition.resolveUrl(base, ""))
    }
}
