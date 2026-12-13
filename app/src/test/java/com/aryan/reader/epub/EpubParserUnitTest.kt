package com.aryan.reader.epub

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class EpubParserUnitTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `createEpubBook parses metadata spine ncx toc page list css images and extracted files`() = runTest {
        val cacheDir = temp.newFolder("cache")
        val extractionDir = temp.newFolder("extract")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes()),
            bookId = "book-id",
            shouldUseToc = true,
            originalBookNameHint = "fallback.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals("Sample/Book".asFileName(), book.fileName)
        assertEquals("Sample/Book", book.title)
        assertEquals("Jane Writer", book.author)
        assertEquals("en", book.language)
        assertEquals("Series Name", book.seriesName)
        assertEquals(2.5, book.seriesIndex)
        assertEquals("Long description", book.description)
        assertEquals(extractionDir.absolutePath, book.extractionBasePath)
        assertTrue(File(extractionDir, "OEBPS/chapters/chapter 2.xhtml").isFile)

        assertEquals(2, book.chapters.size)
        assertEquals("NCX Chapter One", book.chapters[0].title)
        assertEquals("OEBPS/chapters/chapter1.xhtml", book.chapters[0].htmlFilePath)
        assertEquals(0, book.chapters[0].depth)
        assertTrue(book.chapters[0].isInToc)
        assertEquals("Nested Two", book.chapters[1].title)
        assertEquals("OEBPS/chapters/chapter 2.xhtml", book.chapters[1].htmlFilePath)
        assertEquals(1, book.chapters[1].depth)
        assertTrue(book.chapters[1].plainTextContent.contains("Chapter Two"))

        assertEquals(
            listOf(
                EpubTocEntry("NCX Chapter One", "OEBPS/chapters/chapter1.xhtml", "start", 0),
                EpubTocEntry("Nested Two", "OEBPS/chapters/chapter 2.xhtml", "top", 1)
            ),
            book.tableOfContents
        )
        assertEquals(1, book.pageList.size)
        assertEquals("7", book.pageList.single().value)
        assertEquals("OEBPS/chapters/chapter 2.xhtml#page7", book.pageList.single().contentSrc)
        assertEquals(
            mapOf(
                "OEBPS/styles/main.css" to "body { color: black; }",
                "OEBPS/styles/extra.css" to "p { margin: 0; }"
            ),
            book.css
        )
        assertEquals(
            setOf("OEBPS/images/picture.jpg", "OEBPS/images/unlisted.png"),
            book.images.map { it.absPath }.toSet()
        )
    }

    @Test
    fun `createEpubBook can parse metadata only without chapters css or images`() = runTest {
        val cacheDir = temp.newFolder("cache-metadata")
        val extractionDir = temp.newFolder("extract-metadata")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes()),
            bookId = "book-id",
            shouldUseToc = true,
            originalBookNameHint = "fallback.epub",
            parseContent = false,
            extractionDirOverride = extractionDir
        )

        assertEquals("Sample/Book", book.title)
        assertEquals(emptyList<EpubChapter>(), book.chapters)
        assertEquals(emptyList<EpubImage>(), book.images)
        assertEquals(emptyMap<String, String>(), book.css)
        assertEquals(emptyList<EpubTocEntry>(), book.tableOfContents)
        assertTrue(extractionDir.list().isNullOrEmpty())
    }

    @Test
    fun `createEpubBook uses spine toc id when manifest contains volume ncx files first`() = runTest {
        val cacheDir = temp.newFolder("cache-merged-toc")
        val extractionDir = temp.newFolder("extract-merged-toc")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(mergedVolumeTocEpubBytes()),
            bookId = "book-id",
            shouldUseToc = true,
            originalBookNameHint = "merged.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals(
            listOf("Volume 1", "Chapter 1", "Volume 2", "Chapter 2"),
            book.tableOfContents.map { it.label }
        )
        assertEquals(listOf(0, 1, 0, 1), book.tableOfContents.map { it.depth })
        assertEquals("Volume 2", book.chapters[2].title)
        assertEquals("Chapter 2", book.chapters[3].title)
    }

    @Test
    fun `createEpubBook builds toc from the epub3 nav document when there is no ncx`() = runTest {
        val cacheDir = temp.newFolder("cache-nav-only")
        val extractionDir = temp.newFolder("extract-nav-only")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(navOnlyEpubBytes()),
            // Distinct id per test: a shared id lets a book cached by another test be returned
            // instead of the fresh parse, which would quietly assert against the wrong book.
            bookId = "nav-only-book-id",
            shouldUseToc = true,
            originalBookNameHint = "nav-only.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        // A nav-only package ships no NCX at all: before nav support this book had an empty TOC
        // and untitled chapters, which is the bug this test locks down on the platform I test on.
        assertEquals(listOf("Part One", "Chapter One", "Chapter Two"), book.tableOfContents.map { it.label })
        assertEquals(listOf(0, 1, 0), book.tableOfContents.map { it.depth })
        assertEquals("OPS/chapter1.xhtml", book.tableOfContents[0].absolutePath)
        assertEquals(listOf<String?>(null, "deep", null), book.tableOfContents.map { it.fragmentId })
        // One row per spine document: the nav names the document twice, but the document still
        // splits into one chapter.
        assertEquals(listOf("Part One", "Chapter Two"), book.chapters.map { it.title })
    }

    @Test
    fun `createEpubBook parses ncx with canonical epub2 doctype`() = runTest {
        val cacheDir = temp.newFolder("cache-ncx-doctype")
        val extractionDir = temp.newFolder("extract-ncx-doctype")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(canonicalNcxDoctypeEpubBytes()),
            bookId = "book-id",
            shouldUseToc = true,
            originalBookNameHint = "little-prince.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals("The Little Prince", book.title)
        assertEquals(
            listOf("The Little Prince", "1", "2"),
            book.tableOfContents.map { it.label }
        )
        assertEquals(listOf(0, 1, 1), book.tableOfContents.map { it.depth })
    }

    @Test
    fun `nested fragment toc entries do not overwrite their spine document title`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-fragment-toc")))
        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sameFileNestedTocEpubBytes()),
            bookId = "fragment-toc",
            shouldUseToc = true,
            originalBookNameHint = "fragment-toc.epub",
            extractionDirOverride = temp.newFolder("extract-fragment-toc")
        )

        // The one-word "Book title" section folds forward into its nested child instead of
        // standing as its own chapter; titles, TOC rows and depths are preserved.
        assertEquals(listOf("Book title", "Later section"), book.chapters.map { it.title })
        assertEquals(listOf(0, 0), book.chapters.map { it.depth })
        assertTrue(book.chapters.all { File(book.extractionBasePath, it.htmlFilePath).isFile })
        assertTrue(book.chapters[0].plainTextContent.contains("Nested"))
        assertEquals(listOf("Book title", "Nested section", "Later section"), book.tableOfContents.map { it.label })
        assertEquals(listOf(0, 1, 0), book.tableOfContents.map { it.depth })
        // Absorbed rows remap to their merged section file so TOC taps keep working.
        assertEquals(
            listOf(book.chapters[0].absPath, book.chapters[0].absPath, book.chapters[1].absPath),
            book.tableOfContents.map { it.absolutePath }
        )

        // Materialized section files keep the source shell (doctype, head) and only their own
        // body content — regression cover for the shell-only clone in materializeTocSections.
        val sectionHtmlFiles = book.chapters.map { File(book.extractionBasePath, it.htmlFilePath).readText() }
        assertTrue(sectionHtmlFiles.all { it.contains("head-marker") })
        assertTrue(sectionHtmlFiles.all { it.contains("<!doctype html>", ignoreCase = true) })
        assertTrue(sectionHtmlFiles[0].contains("id=\"book\""))
        assertTrue(sectionHtmlFiles[0].contains("id=\"nested\""))
        assertFalse(sectionHtmlFiles[0].contains("id=\"later\""))
        assertTrue(sectionHtmlFiles[1].contains("id=\"later\""))
        assertFalse(sectionHtmlFiles[1].contains("id=\"book\""))
    }

    @Test
    fun `toc rows of a split document remap to section files and keep the document opening`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-split-document-toc")))
        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(splitDocumentTocEpubBytes()),
            bookId = "split-document-toc",
            shouldUseToc = true,
            originalBookNameHint = "split-document-toc.epub",
            extractionDirOverride = temp.newFolder("extract-split-document-toc")
        )

        // Calibre writes a parent TOC row without a fragment and child rows that name anchors in
        // the same document. Splitting the document used to leave the parent row pointing at the
        // now-missing original file, so tapping it did nothing at all.
        assertEquals(listOf("Chapter One", "Scene Two", "Scene Three"), book.tableOfContents.map { it.label })
        assertEquals(listOf(0, 1, 1), book.tableOfContents.map { it.depth })
        assertEquals(2, book.chapters.size)
        val chapterPaths = book.chapters.map { it.absPath }.toSet()
        assertTrue(
            "every TOC row must resolve to an extracted chapter: " +
                book.tableOfContents.map { it.absolutePath },
            book.tableOfContents.all { it.absolutePath in chapterPaths }
        )
        assertEquals(
            listOf(book.chapters[0].absPath, book.chapters[0].absPath, book.chapters[1].absPath),
            book.tableOfContents.map { it.absolutePath }
        )

        // The pre-anchor document opening belongs to the first section instead of being dropped.
        assertTrue(book.chapters[0].plainTextContent.contains("Opening paragraph"))
        assertTrue(book.chapters[0].plainTextContent.contains("Second part text"))
        assertFalse(book.chapters[0].plainTextContent.contains("Third part text"))
        assertTrue(book.chapters[1].plainTextContent.contains("Third part text"))
        val sectionHtmlFiles = book.chapters.map { File(book.extractionBasePath, it.htmlFilePath).readText() }
        assertTrue(sectionHtmlFiles[0].contains("id=\"s2\""))
        assertFalse(sectionHtmlFiles[0].contains("id=\"s3\""))
        assertTrue(sectionHtmlFiles[1].contains("id=\"s3\""))
    }

    @Test
    fun `toc rows whose anchors share one body child stay resolvable after sectioning`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-shared-anchor-toc")))
        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sharedAnchorTocEpubBytes()),
            bookId = "shared-anchor-toc",
            shouldUseToc = true,
            originalBookNameHint = "shared-anchor-toc.epub",
            extractionDirOverride = temp.newFolder("extract-shared-anchor-toc")
        )

        // "Part A note" anchors inside Part A's body child, so both rows are cut at the same
        // child and only one of them can own the section boundary.
        assertEquals(listOf("Part A", "Part A note", "Part B"), book.tableOfContents.map { it.label })
        // Both anchors sit in the same body child, so only one of them can title the section.
        assertEquals(2, book.chapters.size)
        assertTrue(book.chapters.all { it.title.isNotBlank() })
        val chapterPaths = book.chapters.map { it.absPath }.toSet()
        assertTrue(
            "every TOC row must resolve to an extracted chapter: " +
                book.tableOfContents.map { it.absolutePath },
            book.tableOfContents.all { it.absolutePath in chapterPaths }
        )
        assertEquals(
            listOf(book.chapters[0].absPath, book.chapters[0].absPath, book.chapters[1].absPath),
            book.tableOfContents.map { it.absolutePath }
        )

        // The nested anchor stays in the section it is read from, so the page-level anchor
        // lookup still finds it when the row is tapped.
        val firstSectionHtml = File(book.extractionBasePath, book.chapters[0].htmlFilePath).readText()
        assertTrue(firstSectionHtml.contains("id=\"part-a\""))
        assertTrue(firstSectionHtml.contains("id=\"note\""))
        assertFalse(firstSectionHtml.contains("id=\"part-b\""))
    }

    @Test
    fun `cloneDocumentShell skips the body copy without changing shell output or the source document`() {
        val source = Jsoup.parse(
            """
                <!DOCTYPE html>
                <html lang="en">
                    <head><title>Section</title><meta name="head-marker" content="kept"/></head>
                    <body><h1 id="one">One</h1><p id="two">Two</p></body>
                </html>
            """.trimIndent(),
            "UTF-8"
        )
        val originalHtml = source.outerHtml()
        val originalBodyChildren = source.body().childNodes().toList()

        val shell = cloneDocumentShell(source)

        // Same output as the previous full clone followed by emptying the body.
        val fullCloneWithEmptyBody = source.clone().apply { body().empty() }
        assertEquals(0, shell.body().childNodes().size)
        assertEquals(fullCloneWithEmptyBody.outerHtml(), shell.outerHtml())
        assertTrue(shell.outerHtml().contains("head-marker"))
        assertTrue(shell.outerHtml().contains("<!doctype html>", ignoreCase = true))

        // The source document is restored exactly: same markup, same nodes, same parents.
        assertEquals(originalHtml, source.outerHtml())
        assertEquals(originalBodyChildren, source.body().childNodes())
        source.body().childNodes().forEach { assertSame(source.body(), it.parent()) }
    }

    @Test
    fun `metadata only extraction streams images to disk without retaining image bytes`() {
        val cacheDir = temp.newFolder("cache-metadata-stream")
        val extractionDir = temp.newFolder("extract-metadata-stream")
        val parser = EpubParser(contextWithCache(cacheDir))
        val imageBytes = ByteArray(2 * 1024 * 1024) { 7 }
        val zipFileOnDisk = File(temp.root, "metadata-stream.epub")
        zipFileOnDisk.writeBytes(
            zipBinaryBytes(
                "META-INF/container.xml" to """
                    <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to """
                    <package>
                        <metadata />
                        <manifest>
                            <item id="cover" href="images/cover.jpg" media-type="image/jpeg"/>
                        </manifest>
                        <spine />
                    </package>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/images/cover.jpg" to imageBytes
            )
        )

        val files = parser.extractEpubContents(
            zipFile = ZipFile(zipFileOnDisk),
            extractionDir = extractionDir,
            parseContent = false,
            extractImagesForMetadata = true
        )

        assertTrue(files["META-INF/container.xml"]!!.data.isNotEmpty())
        assertEquals(0, files["OEBPS/images/cover.jpg"]!!.data.size)
        assertEquals(imageBytes.size.toLong(), File(extractionDir, "OEBPS/images/cover.jpg").length())
    }

    @Test
    fun `extraction metadata cache drops heavy cover and chapter content but keeps image paths`() {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-shape")))
        val method = parser.javaClass.getDeclaredMethod("toExtractionMetadataCache", EpubBook::class.java).apply {
            isAccessible = true
        }
        val chapter = EpubChapter(
            chapterId = "chapter",
            absPath = "OEBPS/chapter.xhtml",
            title = "Chapter",
            htmlFilePath = "OEBPS/chapter.xhtml",
            plainTextContent = "Readable chapter text",
            htmlContent = "<p>Readable chapter text</p>"
        )
        val book = EpubBook(
            fileName = "book.epub",
            title = "Book",
            author = "Author",
            language = "en",
            coverImage = mockk(),
            chapters = listOf(chapter),
            images = listOf(EpubImage("OEBPS/images/picture.jpg")),
            css = mapOf("OEBPS/style.css" to "body { color: black; }")
        )

        val cached = method.invoke(parser, book) as EpubBook

        assertNotNull(book.coverImage)
        assertNull(cached.coverImage)
        assertEquals("", cached.chapters.single().plainTextContent)
        assertEquals("", cached.chapters.single().htmlContent)
        assertEquals(chapter.plainTextContent.length, cached.chapters.single().plainTextLength)
        assertEquals(book.images, cached.images)
        assertEquals(emptyMap<String, String>(), cached.css)
    }

    @Test
    fun `createEpubBook reuses active extraction cache on matching warm open`() = runTest {
        val cacheDir = temp.newFolder("cache-warm-open")
        val parser = EpubParser(contextWithCache(cacheDir))

        val first = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes()),
            bookId = "warm-book",
            shouldUseToc = true,
            originalBookNameHint = "warm.epub"
        )
        val activeDir = ImportedFileCache.activeBookDir(contextWithCache(cacheDir), "warm-book")
        val cachedMetadata = File(activeDir, "book_metadata.json").readText()
        assertTrue(first.chapters.first().plainTextContent.contains("One"))
        assertFalse(cachedMetadata.contains("Ignored HTML Title"))
        assertFalse(cachedMetadata.contains("body { color: black; }"))
        assertFalse(File(activeDir, "book_metadata.json.tmp").exists())
        File(activeDir, "sentinel.txt").writeText("still here")

        val second = parser.createEpubBook(
            inputStream = ByteArrayInputStream(minimalEpubBytesWithoutOptionalMetadata()),
            bookId = "warm-book",
            shouldUseToc = true,
            originalBookNameHint = "warm.epub"
        )

        assertEquals(first.title, second.title)
        assertEquals(first.chapters.size, second.chapters.size)
        assertEquals(first.chapters.first().plainTextLength, second.chapters.first().plainTextLength)
        assertEquals(first.images, second.images)
        assertTrue(File(activeDir, "sentinel.txt").isFile)
    }

    @Test
    fun `createEpubBook ignores oversized legacy extraction metadata before reading`() = runTest {
        val cacheDir = temp.newFolder("cache-oversized-book-metadata")
        val context = contextWithCache(cacheDir)
        val parser = EpubParser(context)
        val activeDir = ImportedFileCache.ensureActiveBookDir(context, "oversized-book")
        File(activeDir, "OEBPS").mkdirs()
        File(activeDir, "sentinel.txt").writeText("stale extraction")
        File(activeDir, "epub_cache_manifest.json").writeText(
            """
                {
                  "bookId":"oversized-book",
                  "originalBookNameHint":"oversized.epub",
                  "parserVersion":1,
                  "parseContent":true,
                  "shouldUseToc":true,
                  "sourceFingerprint":null
                }
            """.trimIndent()
        )
        File(activeDir, "book_metadata.json").outputStream().use { output ->
            val chunk = ByteArray(1024) { 'x'.code.toByte() }
            repeat(5 * 1024) { output.write(chunk) }
        }

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(minimalEpubBytesWithoutOptionalMetadata()),
            bookId = "oversized-book",
            shouldUseToc = true,
            originalBookNameHint = "oversized.epub"
        )

        assertEquals("oversized", book.title)
        assertFalse(File(activeDir, "sentinel.txt").isFile)
    }
    @Test
    fun `createEpubBook invalidates active extraction cache when source fingerprint changes`() = runTest {
        val cacheDir = temp.newFolder("cache-source-change")
        val context = contextWithCache(cacheDir)
        val parser = EpubParser(context)

        val first = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes()),
            bookId = "changed-book",
            shouldUseToc = true,
            originalBookNameHint = "changed.epub",
            sourceFingerprint = "100:1000"
        )
        val activeDir = ImportedFileCache.activeBookDir(context, "changed-book")
        File(activeDir, "sentinel.txt").writeText("old extraction")

        val second = parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes(author = "Edited Writer")),
            bookId = "changed-book",
            shouldUseToc = true,
            originalBookNameHint = "changed.epub",
            sourceFingerprint = "120:2000"
        )

        assertEquals("Jane Writer", first.author)
        assertEquals("Edited Writer", second.author)
        assertFalse(File(activeDir, "sentinel.txt").isFile)
    }

    @Test
    fun `metadata only parse does not clear active extracted content`() = runTest {
        val cacheDir = temp.newFolder("cache-metadata-preserve")
        val context = contextWithCache(cacheDir)
        val parser = EpubParser(context)
        val activeDir = ImportedFileCache.ensureActiveBookDir(context, "metadata-book")
        File(activeDir, "sentinel.txt").writeText("active")

        parser.createEpubBook(
            inputStream = ByteArrayInputStream(sampleEpubBytes()),
            bookId = "metadata-book",
            parseContent = false,
            originalBookNameHint = "metadata.epub"
        )

        assertTrue(File(activeDir, "sentinel.txt").isFile)
    }

    @Test
    fun `createEpubBook falls back to file hint author language and chapter titles when metadata and ncx are absent`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-fallback")))
        val extractionDir = temp.newFolder("extract-fallback")

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(minimalEpubBytesWithoutOptionalMetadata()),
            bookId = "book-id",
            shouldUseToc = false,
            originalBookNameHint = "Original Name.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals("Original Name", book.title)
        assertEquals("Unknown Author", book.author)
        assertEquals("en", book.language)
        assertEquals("HTML Heading", book.chapters.single().title)
        assertEquals(0, book.chapters.single().depth)
        assertTrue(book.chapters.single().isInToc)
        assertEquals(emptyList<EpubTocEntry>(), book.tableOfContents)
    }

    @Test
    fun `createEpubBook preserves linear no spine items in document order`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-linear-no")))
        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(
                zipBytes(
                    "META-INF/container.xml" to
                        "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>",
                    "content.opf" to """
                        <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                          <metadata><dc:title>Spine Order</dc:title></metadata>
                          <manifest>
                            <item id="first" href="first.xhtml" media-type="application/xhtml+xml"/>
                            <item id="second" href="second.xhtml" media-type="application/xhtml+xml"/>
                          </manifest>
                          <spine><itemref idref="first" linear="no"/><itemref idref="second"/></spine>
                        </package>
                    """.trimIndent(),
                    "first.xhtml" to "<html><body><h1>First</h1></body></html>",
                    "second.xhtml" to "<html><body><h1>Second</h1></body></html>"
                )
            ),
            bookId = "linear-no",
            shouldUseToc = false,
            originalBookNameHint = "spine.epub",
            extractionDirOverride = temp.newFolder("extract-linear-no")
        )

        assertEquals(listOf("First", "Second"), book.chapters.map { it.title })
    }

    @Test
    fun `createEpubBook throws parser exception for missing container rootfile or opf`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-errors")))

        val missingContainer = runCatching {
            parser.createEpubBook(ByteArrayInputStream(zipBytes("OEBPS/content.opf" to "<package/>")), "id")
        }.exceptionOrNull()
        val missingOpf = runCatching {
            parser.createEpubBook(
                ByteArrayInputStream(
                    zipBytes(
                        "META-INF/container.xml" to """
                            <container><rootfiles><rootfile full-path="OEBPS/missing.opf"/></rootfiles></container>
                        """.trimIndent()
                    )
                ),
                "id"
            )
        }.exceptionOrNull()

        assertTrue(missingContainer is EpubParserException)
        assertTrue(missingContainer!!.message!!.contains("container.xml"))
        assertTrue(missingOpf is EpubParserException)
        assertTrue(missingOpf!!.message!!.contains(".opf file missing"))
    }

    @Test
    fun `EpubXMLFileParser extracts first heading and preserves optional fragment`() {
        val parser = EpubXMLFileParser(
            fileRelativePath = "chapters/one.xhtml",
            data = "<html><body><h2> Chapter Title </h2><h1>Ignored</h1></body></html>".toByteArray(),
            fragmentId = "anchor"
        )

        val output = parser.parseForTitleAndPath()

        assertEquals("Chapter Title", output.title)
        assertEquals("chapters/one.xhtml#anchor", output.effectiveHtmlPath)
    }

    @Test
    fun `xml helpers select tags attributes children and filename conversions`() {
        val document = parseXMLFile(
            """
                <root>
                    <item id="one"><child>A</child><child>B</child></item>
                    <item id="two" />
                </root>
            """.trimIndent().toByteArray()
        )!!

        val firstItem = document.selectFirstTag("item")!!

        assertEquals("one", firstItem.getAttributeValue("id"))
        assertEquals("A", firstItem.selectFirstChildTag("child")!!.textContent)
        assertEquals(listOf("A", "B"), firstItem.selectChildTag("child").map { it.textContent }.toList())
        assertEquals("OPS_chapter_one.xhtml", "OPS/chapter/one.xhtml".asFileName())
        assertNull(document.selectFirstTag("missing"))
    }

    @Test
    fun `EpubXMLFileParser returns null title and unfragmented path when heading and fragment are absent`() {
        val parser = EpubXMLFileParser(
            fileRelativePath = "chapters/plain.xhtml",
            data = "<html><body><p>No heading here.</p></body></html>".toByteArray()
        )

        val output = parser.parseForTitleAndPath()

        assertNull(output.title)
        assertEquals("chapters/plain.xhtml", output.effectiveHtmlPath)
    }

    @Test
    fun `createEpubBook normalizes leading slash opf path from container`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-leading-slash")))
        val extractionDir = temp.newFolder("extract-leading-slash")

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(
                zipBytes(
                    "META-INF/container.xml" to """
                        <container><rootfiles><rootfile full-path="/OEBPS/content.opf"/></rootfiles></container>
                    """.trimIndent(),
                    "OEBPS/content.opf" to """
                        <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                            <metadata><dc:title>Slash Book</dc:title></metadata>
                            <manifest><item id="chap1" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest>
                            <spine><itemref idref="chap1"/></spine>
                        </package>
                    """.trimIndent(),
                    "OEBPS/chapter.xhtml" to "<html><body><p>Text</p></body></html>"
                )
            ),
            bookId = "book-id",
            originalBookNameHint = "fallback.epub",
            extractionDirOverride = extractionDir
        )

        assertEquals("Slash Book", book.title)
        assertEquals("OEBPS/chapter.xhtml", book.chapters.single().htmlFilePath)
    }

    @Test
    fun `createEpubBook creates synthetic readable chapter for image spine items`() = runTest {
        val parser = EpubParser(contextWithCache(temp.newFolder("cache-image-spine")))
        val extractionDir = temp.newFolder("extract-image-spine")

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(imageSpineEpubBytes()),
            bookId = "book-id",
            shouldUseToc = false,
            originalBookNameHint = "image-book.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        val chapter = book.chapters.single()
        assertEquals("Image", chapter.title)
        assertEquals("OEBPS/images/page1.jpg", chapter.htmlFilePath)
        assertEquals("[Image]", chapter.plainTextContent)
        assertTrue(chapter.htmlContent.contains("<img src=\"OEBPS/images/page1.jpg\""))
        assertEquals(listOf(EpubImage("OEBPS/images/page1.jpg")), book.images)
    }

    @Test
    fun `hasReadableExtractedContent validates blank dirs empty dirs and chapter files`() {
        assertFalse(epubBook(extractionBasePath = "").hasReadableExtractedContent())
        assertFalse(epubBook(extractionBasePath = File(temp.root, "missing").absolutePath).hasReadableExtractedContent())

        val emptyDir = temp.newFolder("empty-readable")
        assertFalse(epubBook(extractionBasePath = emptyDir.absolutePath).hasReadableExtractedContent())

        val nonChapterDir = temp.newFolder("non-chapter")
        File(nonChapterDir, "asset.css").writeText("body{}")
        assertTrue(epubBook(extractionBasePath = nonChapterDir.absolutePath).hasReadableExtractedContent())

        val chapterDir = temp.newFolder("chapters-readable")
        File(chapterDir, "one.xhtml").writeText("<p>One</p>")
        val readable = epubBook(
            extractionBasePath = chapterDir.absolutePath,
            chapters = listOf(chapter("one.xhtml"))
        )
        val missing = readable.copy(chapters = listOf(chapter("one.xhtml"), chapter("two.xhtml")))

        assertTrue(readable.hasReadableExtractedContent())
        assertFalse(missing.hasReadableExtractedContent())
    }

    @Test
    fun `createEpubBook parses epub3 belongs-to-collection series metadata`() = runTest {
        val cacheDir = temp.newFolder("cache-epub3")
        val extractionDir = temp.newFolder("extract-epub3")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(epub3CollectionSeriesEpubBytes()),
            bookId = "book-id-epub3",
            shouldUseToc = false,
            originalBookNameHint = "adventures.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals("Sherlock Holmes", book.seriesName)
        assertEquals(3.0, book.seriesIndex)
    }

    @Test
    fun `createEpubBook parses calibre series written as prefixed opf metas beside plain metas`() = runTest {
        val cacheDir = temp.newFolder("cache-calibre-prefixed")
        val extractionDir = temp.newFolder("extract-calibre-prefixed")
        val parser = EpubParser(contextWithCache(cacheDir))

        val book = parser.createEpubBook(
            inputStream = ByteArrayInputStream(calibrePrefixedSeriesEpubBytes()),
            bookId = "book-id-calibre",
            shouldUseToc = false,
            originalBookNameHint = "exhalation.epub",
            parseContent = true,
            extractionDirOverride = extractionDir
        )

        assertEquals("Exhalation: Stories", book.title)
        assertEquals("1, aryan", book.seriesName)
        assertEquals(1.0, book.seriesIndex)
    }

    @Test
    fun `selectChildTagsByLocalName matches prefixed and unprefixed children in document order`() {
        val document = parseXMLFile(
            """
                <root>
                    <meta name="created" content="one"/>
                    <opf:meta property="belongs-to-collection" id="id-2">Series</opf:meta>
                    <meta name="imprint" content="Knopf"/>
                </root>
            """.trimIndent().toByteArray()
        )!!
        val root = document.selectFirstTag("root")!!

        assertEquals(
            listOf("created", null, "imprint"),
            root.selectChildTagsByLocalName("meta").map { it.getAttributeValue("name") }.toList()
        )
        assertEquals(
            "Series",
            root.selectChildTagsByLocalName("meta").toList()[1].textContent
        )
    }

    private fun contextWithCache(cacheDir: File): Context {
        val context = mockk<Context>()
        every { context.cacheDir } returns cacheDir
        return context
    }

    private fun epub3CollectionSeriesEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container version="1.0">
                <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
            </container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
                <metadata>
                    <dc:title>The Adventures of Sherlock Holmes</dc:title>
                    <dc:creator>Arthur Conan Doyle</dc:creator>
                    <dc:language>en</dc:language>
                    <meta property="dcterms:modified">2026-07-12T00:00:00Z</meta>
                    <meta id="c1" property="belongs-to-collection">Sherlock Holmes</meta>
                    <meta refines="#c1" property="collection-type">series</meta>
                    <meta refines="#c1" property="group-position">3</meta>
                </metadata>
                <manifest>
                    <item id="chap1" href="chapters/chapter1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="chap1"/>
                </spine>
            </package>
        """.trimIndent(),
        "OEBPS/chapters/chapter1.xhtml" to "<html><body><p>One</p></body></html>"
    )

    private fun calibrePrefixedSeriesEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container version="1.0">
                <rootfiles><rootfile full-path="OEBPS/9781101947906.opf"/></rootfiles>
            </container>
        """.trimIndent(),
        "OEBPS/9781101947906.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf" version="3.0">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title id="title">Exhalation: Stories</dc:title>
                    <dc:creator id="id-1">Ted Chiang</dc:creator>
                    <dc:language>en-US</dc:language>
                    <meta content="2019-04-18T00:00:00Z" name="created"/>
                    <meta content="Easypress PRH_prodS" name="generator"/>
                    <meta content="Knopf" name="imprint"/>
                    <meta property="dcterms:modified">2021-07-09T11:21:19Z</meta>
                    <opf:meta refines="#title" property="title-type">main</opf:meta>
                    <opf:meta refines="#id-1" property="role" scheme="marc:relators">aut</opf:meta>
                    <opf:meta property="calibre:rating">8</opf:meta>
                    <opf:meta property="belongs-to-collection" id="id-2">1, aryan</opf:meta>
                    <opf:meta refines="#id-2" property="collection-type">series</opf:meta>
                    <opf:meta refines="#id-2" property="group-position">1</opf:meta>
                </metadata>
                <manifest>
                    <item id="chap1" href="chapters/chapter1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine>
                    <itemref idref="chap1"/>
                </spine>
            </package>
        """.trimIndent(),
        "OEBPS/chapters/chapter1.xhtml" to "<html><body><p>One</p></body></html>"
    )

    private fun sampleEpubBytes(author: String = "Jane Writer"): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container version="1.0">
                <rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles>
            </container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata>
                    <dc:title>Sample/Book</dc:title>
                    <dc:creator>$author</dc:creator>
                    <dc:language>en</dc:language>
                    <dc:description>Long description</dc:description>
                    <meta name="calibre:series" content="Series Name"/>
                    <meta name="calibre:series_index" content="2.5"/>
                </metadata>
                <manifest>
                    <item id="chap1" href="chapters/chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="chap2" href="chapters/chapter%202.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="style" href="styles/main.css" media-type="text/css"/>
                    <item id="pic" href="images/picture.jpg" media-type="image/jpeg"/>
                </manifest>
                <spine toc="toc">
                    <itemref idref="chap1"/>
                    <itemref idref="chap2"/>
                </spine>
            </package>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <ncx>
                <navMap>
                    <navPoint id="nav1">
                        <navLabel><text>NCX Chapter One</text></navLabel>
                        <content src="chapters/chapter1.xhtml#start"/>
                        <navPoint id="nav2">
                            <navLabel><text>Nested Two</text></navLabel>
                            <content src="chapters/chapter%202.xhtml#top"/>
                        </navPoint>
                    </navPoint>
                </navMap>
                <pageList>
                    <pageTarget id="p7" value="7">
                        <navLabel><text>7</text></navLabel>
                        <content src="chapters/chapter%202.xhtml#page7"/>
                    </pageTarget>
                </pageList>
            </ncx>
        """.trimIndent(),
        "OEBPS/chapters/chapter1.xhtml" to "<html><body><h1>Ignored HTML Title</h1><p>One</p></body></html>",
        "OEBPS/chapters/chapter 2.xhtml" to "<html><body><h2>Chapter Two</h2><p>Two text</p></body></html>",
        "OEBPS/styles/main.css" to "body { color: black; }",
        "OEBPS/styles/extra.css" to "p { margin: 0; }",
        "OEBPS/images/picture.jpg" to "not-real-image",
        "OEBPS/images/unlisted.png" to "not-real-image"
    )

    private fun mergedVolumeTocEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Merged Volumes</dc:title></metadata>
                <manifest>
                    <item id="v1title" href="1/title.xhtml" media-type="application/xhtml+xml"/>
                    <item id="v1c1" href="1/chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="v2title" href="2/title.xhtml" media-type="application/xhtml+xml"/>
                    <item id="v2c1" href="2/chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="v1ncx" href="1/toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                </manifest>
                <spine toc="ncx">
                    <itemref idref="v1title"/>
                    <itemref idref="v1c1"/>
                    <itemref idref="v2title"/>
                    <itemref idref="v2c1"/>
                </spine>
            </package>
        """.trimIndent(),
        "OEBPS/1/toc.ncx" to """
            <ncx><navMap>
                <navPoint><navLabel><text>Volume 1</text></navLabel><content src="title.xhtml"/></navPoint>
            </navMap></ncx>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <ncx><navMap>
                <navPoint><navLabel><text>Volume 1</text></navLabel><content src="1/title.xhtml"/>
                    <navPoint><navLabel><text>Chapter 1</text></navLabel><content src="1/chapter1.xhtml"/></navPoint>
                </navPoint>
                <navPoint><navLabel><text>Volume 2</text></navLabel><content src="2/title.xhtml"/>
                    <navPoint><navLabel><text>Chapter 2</text></navLabel><content src="2/chapter1.xhtml"/></navPoint>
                </navPoint>
            </navMap></ncx>
        """.trimIndent(),
        "OEBPS/1/title.xhtml" to "<html><body><h1>HTML Volume 1</h1><p>Volume one.</p></body></html>",
        "OEBPS/1/chapter1.xhtml" to "<html><body><h1>HTML Chapter 1</h1><p>Chapter one.</p></body></html>",
        "OEBPS/2/title.xhtml" to "<html><body><h1>HTML Volume 2</h1><p>Volume two.</p></body></html>",
        "OEBPS/2/chapter1.xhtml" to "<html><body><h1>HTML Chapter 2</h1><p>Chapter two.</p></body></html>"
    )

    private fun canonicalNcxDoctypeEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/" unique-identifier="BookID" version="2.0">
                <metadata><dc:title>The Little Prince</dc:title></metadata>
                <manifest>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="home" href="Text/framehome.html" media-type="application/xhtml+xml"/>
                    <item id="ch1" href="Text/framechapter1.html" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="Text/framechapter2.html" media-type="application/xhtml+xml"/>
                </manifest>
                <spine toc="ncx">
                    <itemref idref="home"/>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                </spine>
            </package>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN"
               "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd">
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                <head><meta name="dtb:uid" content="a5abd6d1-887f-4afd-b6c3-a3f6539e27c6"/></head>
                <docTitle><text>The Little Prince</text></docTitle>
                <navMap>
                    <navPoint id="navPoint-1" playOrder="1">
                        <navLabel><text>The Little Prince</text></navLabel>
                        <content src="Text/framehome.html"/>
                        <navPoint id="navPoint-2" playOrder="2">
                            <navLabel><text>1</text></navLabel>
                            <content src="Text/framechapter1.html"/>
                        </navPoint>
                        <navPoint id="navPoint-3" playOrder="3">
                            <navLabel><text>2</text></navLabel>
                            <content src="Text/framechapter2.html"/>
                        </navPoint>
                    </navPoint>
                </navMap>
            </ncx>
        """.trimIndent(),
        "OEBPS/Text/framehome.html" to "<html><body><h1>Home</h1></body></html>",
        "OEBPS/Text/framechapter1.html" to "<html><body><h1>One</h1></body></html>",
        "OEBPS/Text/framechapter2.html" to "<html><body><h1>Two</h1></body></html>"
    )

    private fun sameFileNestedTocEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Fragment TOC</dc:title></metadata>
                <manifest>
                    <item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                </manifest>
                <spine toc="toc"><itemref idref="chapter"/></spine>
            </package>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <ncx><navMap>
                <navPoint><navLabel><text>Book title</text></navLabel><content src="chapter.xhtml#book"/>
                    <navPoint><navLabel><text>Nested section</text></navLabel><content src="chapter.xhtml#nested"/></navPoint>
                </navPoint>
                <navPoint><navLabel><text>Later section</text></navLabel><content src="chapter.xhtml#later"/></navPoint>
            </navMap></ncx>
        """.trimIndent(),
        "OEBPS/chapter.xhtml" to """
            <!DOCTYPE html>
            <html><head><title>Fragment</title><meta name="head-marker" content="kept"/></head>
            <body><h1 id="book">Book</h1><h2 id="nested">Nested</h2><h1 id="later">Later</h1></body></html>
        """.trimIndent()
    )

    private fun splitDocumentTocEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Split TOC</dc:title></metadata>
                <manifest>
                    <item id="chapter" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                </manifest>
                <spine toc="toc"><itemref idref="chapter"/></spine>
            </package>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <ncx><navMap>
                <navPoint><navLabel><text>Chapter One</text></navLabel><content src="chapter1.xhtml"/>
                    <navPoint><navLabel><text>Scene Two</text></navLabel><content src="chapter1.xhtml#s2"/></navPoint>
                    <navPoint><navLabel><text>Scene Three</text></navLabel><content src="chapter1.xhtml#s3"/></navPoint>
                </navPoint>
            </navMap></ncx>
        """.trimIndent(),
        "OEBPS/chapter1.xhtml" to """
            <!DOCTYPE html>
            <html><head><title>Split</title></head>
            <body>
                <div><h1>Chapter One</h1><p>Opening paragraph that belongs before the first anchor.</p></div>
                <div id="s2"><h2>Scene Two</h2><p>Second part text.</p></div>
                <div id="s3"><h2>Scene Three</h2><p>Third part text.</p></div>
            </body></html>
        """.trimIndent()
    )

    private fun sharedAnchorTocEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Shared Anchor</dc:title></metadata>
                <manifest>
                    <item id="chapter" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="toc" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                </manifest>
                <spine toc="toc"><itemref idref="chapter"/></spine>
            </package>
        """.trimIndent(),
        "OEBPS/toc.ncx" to """
            <ncx><navMap>
                <navPoint><navLabel><text>Part A</text></navLabel><content src="chapter1.xhtml#part-a"/>
                    <navPoint><navLabel><text>Part A note</text></navLabel><content src="chapter1.xhtml#note"/></navPoint>
                </navPoint>
                <navPoint><navLabel><text>Part B</text></navLabel><content src="chapter1.xhtml#part-b"/></navPoint>
            </navMap></ncx>
        """.trimIndent(),
        "OEBPS/chapter1.xhtml" to """
            <!DOCTYPE html>
            <html><head><title>Anchor</title></head>
            <body>
                <div id="part-a"><h1>Part A</h1><p>Alpha text.</p><p><a id="note"></a>Note text.</p></div>
                <div id="part-b"><h1>Part B</h1><p>Beta text.</p></div>
            </body></html>
        """.trimIndent()
    )

    private fun minimalEpubBytesWithoutOptionalMetadata(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package>
                <metadata />
                <manifest>
                    <item id="chap1" href="chapter.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine><itemref idref="chap1"/></spine>
            </package>
        """.trimIndent(),
        "OEBPS/chapter.xhtml" to "<html><body><h1>HTML Heading</h1><p>Text</p></body></html>"
    )

    private fun imageSpineEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OEBPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Image Book</dc:title></metadata>
                <manifest>
                    <item id="page1" href="images/page1.jpg" media-type="image/jpeg"/>
                </manifest>
                <spine><itemref idref="page1"/></spine>
            </package>
        """.trimIndent(),
        "OEBPS/images/page1.jpg" to "not-real-image"
    )

    /**
     * A valid EPUB 3 package whose only table of contents is the navigation document: it declares
     * no NCX at all, which is legal (EPUB 3.3 §D.6.3) and what a growing share of books do.
     */
    private fun navOnlyEpubBytes(): ByteArray = zipBytes(
        "META-INF/container.xml" to """
            <container><rootfiles><rootfile full-path="OPS/content.opf"/></rootfiles></container>
        """.trimIndent(),
        "OPS/content.opf" to """
            <package xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0">
                <metadata><dc:title>Nav Only</dc:title></metadata>
                <manifest>
                    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                    <item id="c1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="chapter2.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
            </package>
        """.trimIndent(),
        "OPS/nav.xhtml" to """
            <html xmlns:epub="http://www.idpf.org/2007/ops"><body>
              <nav epub:type="toc"><ol>
                <li><a href="chapter1.xhtml">Part One</a>
                  <ol><li><a href="chapter1.xhtml#deep">Chapter One</a></li></ol>
                </li>
                <li><a href="chapter2.xhtml">Chapter Two</a></li>
              </ol></nav>
            </body></html>
        """.trimIndent(),
        "OPS/chapter1.xhtml" to "<html><body><h1> Chapter One </h1><p>Text.</p></body></html>",
        "OPS/chapter2.xhtml" to "<html><body><h1> Chapter Two </h1><p>Text.</p></body></html>"
    )

    private fun zipBytes(vararg entries: Pair<String, String>): ByteArray {
        return zipBinaryBytes(*entries.map { it.first to it.second.toByteArray(Charsets.UTF_8) }.toTypedArray())
    }

    private fun zipBinaryBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun epubBook(
        extractionBasePath: String,
        chapters: List<EpubChapter> = emptyList()
    ): EpubBook =
        EpubBook(
            fileName = "book.epub",
            title = "Book",
            author = "Author",
            language = "en",
            coverImage = null,
            chapters = chapters,
            extractionBasePath = extractionBasePath
        )

    private fun chapter(path: String): EpubChapter =
        EpubChapter(
            chapterId = path,
            absPath = path,
            title = path,
            htmlFilePath = path,
            plainTextContent = "",
            htmlContent = ""
        )
}
