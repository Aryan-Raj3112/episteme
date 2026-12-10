package com.aryan.reader.shared.docparse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedOfficeHtmlLinksTest {

    @Test
    fun reportsFragmentLinksThatHaveNoDestination() {
        // The office_oxide shape: a Word TOC renders links but no bookmark ids.
        val html = """
            <p><a href="#_Toc1001">Chapter One</a></p>
            <p><a href="#_Toc1002">Chapter Two</a></p>
            <h1>Chapter One</h1>
            <h1>Chapter Two</h1>
        """.trimIndent()

        assertEquals(listOf("_Toc1001", "_Toc1002"), SharedOfficeHtmlLinks.unresolvedFragmentTargets(html))
    }

    @Test
    fun resolvesIdsAndLegacyNamedAnchors() {
        val html = """
            <p><a href="#_Toc1001">Chapter One</a><a href="#legacy">Appendix</a></p>
            <h1><a id="_Toc1001"></a>Chapter One</h1>
            <h1><a name="legacy"></a>Appendix</h1>
        """.trimIndent()

        assertTrue(SharedOfficeHtmlLinks.unresolvedFragmentTargets(html).isEmpty())
    }

    @Test
    fun keepsOnlyTheMissingTargetsOnce() {
        val html = """
            <p><a href="#known">again</a><a href="#known">again</a><a href="#missing">gone</a></p>
            <p id="known">known</p>
        """.trimIndent()

        assertEquals(listOf("missing"), SharedOfficeHtmlLinks.unresolvedFragmentTargets(html))
    }

    @Test
    fun linksWithoutFragmentsAreNotReported() {
        val html = "<p><a href=\"https://example.com\">web</a><a href=\"other.html\">file</a></p>"

        assertTrue(SharedOfficeHtmlLinks.unresolvedFragmentTargets(html).isEmpty())
    }
}
