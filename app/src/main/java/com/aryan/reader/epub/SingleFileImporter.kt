/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.epub

import android.content.Context
import com.aryan.reader.FileType
import com.aryan.reader.paginatedreader.MathMLRenderer
import com.aryan.reader.shared.docparse.SharedDocumentOutline
import com.aryan.reader.shared.docparse.SharedMarkdownFlags
import com.aryan.reader.shared.docparse.SharedMarkdownParser
import com.aryan.reader.shared.reader.SharedTextDecoding
import com.aryan.reader.shared.reader.openLenientDecodedReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.safety.Cleaner
import timber.log.Timber
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipFile

class SingleFileImporter(private val context: Context) {

    private val jsonSerializer = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        private const val MAX_OFFICE_ARCHIVE_BYTES = 64L * 1024L * 1024L
        private const val MAX_DOCX_XML_BYTES = 48L * 1024L * 1024L
        /**
         * Chapters split past this size, always between tags — never inside
         * one (see [findHtmlChunkEnd]). Sized so ordinary documents import as
         * a single chapter while pathological ones still chunk into bounded
         * pieces.
         */
        private const val MAX_HTML_CHAPTER_CHARS = 8_000_000

        /**
         * Marks an office extraction dir whose chapters come from [SharedDocumentOutline].
         * Bump when the outline changes the chapter layout, so a cached import from the older
         * layout is rebuilt instead of serving its stale chapter list and TOC.
         */
        private const val OFFICE_CHAPTER_LAYOUT_MARKER = ".office_outline_v2"
        private const val MAX_HTML_BUFFERED_LINE_CHARS = 128_000
        /**
         * How far a chapter may grow past [MAX_HTML_CHAPTER_CHARS] to keep a tag
         * whole. Giant `<img src="data:…">` tags (a 1 MB photo is ~1.4 MB of
         * base64) must never split across chapters: the first half parses as a
         * broken tag the sanitizer drops (image lost) and the second half
         * renders as pages of base64 soup. Past this budget a split is forced
         * anyway to bound memory on hostile input (e.g. an unclosed `<`).
         */
        private const val MAX_CHAPTER_TAG_OVERFLOW_CHARS = 8_000_000
        private const val MAX_HTML_HEAD_SCAN_CHARS = 256_000
        private const val MAX_HTML_INLINE_CSS_CHARS = 256_000
        private const val MAX_SINGLE_FILE_PLAIN_TEXT_CHARS = 256_000
        private const val MAX_SINGLE_FILE_METADATA_BYTES = 2L * 1024L * 1024L
        private const val TRACE_SAMPLE_LINE_CHARS = 512
        private const val BOOK_METADATA_FILE = "book_metadata.json"
        // Version the Markdown cache: v4 keeps inline `$...$` equations inside
        // the paragraph flow (svg nested in the classed span) instead of
        // splitting them onto their own lines.
        private const val MARKDOWN_METADATA_FILE = "book_metadata_markdown_v4.json"
        private const val TXT_PREFORMATTED_METADATA_FILE = "book_metadata_txt_preformatted_v3.json"
        private const val PAGE_BREAK_MARKER = "<page-break></page-break>"
        private const val HTML_IMPORT_DEBUG_TAG = "HtmlImportDebug"

        /** Common tag for every Markdown import + math rendering diagnostic. */
        private const val DIAG_TAG = "MdMathDiag"
        private const val TXT_FORMAT_TRACE_TAG = "TxtFormatTrace"
        private const val TXT_PREFORMATTED_CLASS = "reader-txt-preformatted"
        private const val TXT_PREFORMATTED_INLINE_STYLE =
            "white-space: pre-wrap !important; text-indent: 0 !important;"

        private val scriptTextPreservingTags = setOf("pre", "code", "kbd", "samp", "textarea")
        private val leakedAdScriptMarkers = listOf(
            "function productezoicads",
            "google_reactive_ads_global_state",
            "ezoic_pub_ad_placeholder",
            "ezdisableads",
            "ezoictestactive",
            "window.__ez",
            "ezstandalone",
            "ezosuibasgeneris",
            "data-ezscrex",
            "ezoicsearchable",
            "ezdomain",
            "var soc_app_id",
            "var did ="
        )
        private val leakedScriptTextSignals = listOf(
            "window.",
            "document.",
            "function ",
            "function(",
            "var ",
            "const ",
            "let ",
            "typeof ",
            "object.assign",
            ".push(",
            "return;"
        )
    }

    private val htmlSafelist = buildHtmlImportSafelist()

    private val htmlOutputSettings = Document.OutputSettings().prettyPrint(false)

    private fun metadataFile(extractionDir: File): File = File(extractionDir, BOOK_METADATA_FILE)
    private fun txtMetadataFile(extractionDir: File): File = File(extractionDir, TXT_PREFORMATTED_METADATA_FILE)

    private fun String.txtFormatTracePreview(maxLength: Int = 220): String {
        // Truncate first: previews must stay allocation-bounded even when the
        // caller passes a chapter-sized or line-sized string.
        val truncated = take(maxLength)
        val suffix = if (length > maxLength) "..." else ""
        return truncated
            .replace("\\", "\\\\")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
            .replace("\t", "\\t")
            .plus(suffix)
            .replace("\"", "\\\"")
    }

    private fun File.htmlDebugFileList(): String {
        return listFiles()?.joinToString { file -> "${file.name}:${file.length()}" } ?: "<unreadable>"
    }

    private fun EpubBook.lightweightSingleFileCache(): EpubBook {
        val cacheChapters = chapters.map { chapter ->
            chapter.copy(
                plainTextContent = "",
                htmlContent = ""
            )
        }
        return copy(
            coverImage = null,
            chapters = cacheChapters,
            chaptersForPagination = cacheChapters
        )
    }

    private fun readCachedSingleFileBook(metadataFile: File, extractionDir: File, tag: String): EpubBook? {
        if (!metadataFile.exists()) {
            Timber.tag(HTML_IMPORT_DEBUG_TAG).d("cache_miss_no_metadata tag=$tag dir=${extractionDir.absolutePath}")
            return null
        }
        val extractionFilesSummary = extractionDir.htmlDebugFileList()
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "cache_metadata_present tag=$tag dir=${extractionDir.absolutePath} " +
                "metadataBytes=${metadataFile.length()} files=$extractionFilesSummary"
        )
        if (metadataFile.length() > MAX_SINGLE_FILE_METADATA_BYTES) {
            Timber.w(
                "Ignoring oversized $tag metadata cache (${metadataFile.length()} bytes). " +
                    "The file will be reparsed with lightweight metadata."
            )
            Timber.tag(HTML_IMPORT_DEBUG_TAG).w("cache_oversized tag=$tag metadataBytes=${metadataFile.length()}")
            runCatching { metadataFile.delete() }
            return null
        }

        return try {
            val decodedBook = jsonSerializer.decodeFromString<EpubBook>(metadataFile.readText())
            val cacheChapters = decodedBook.chapters.map { it.copy(htmlContent = "") }
            decodedBook.copy(
                chapters = cacheChapters,
                chaptersForPagination = cacheChapters,
                extractionBasePath = extractionDir.absolutePath
            ).also { book ->
                Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
                    "cache_decoded tag=$tag chapters=${book.chapters.size} readable=${book.hasReadableExtractedContent()} " +
                        "extractionBasePath=${book.extractionBasePath}"
                )
            }.takeIf { it.hasReadableExtractedContent() }
        } catch (e: OutOfMemoryError) {
            Timber.e(e, "Failed to load cached $tag metadata without exhausting memory")
            Timber.tag(HTML_IMPORT_DEBUG_TAG).e(e, "cache_decode_oom tag=$tag")
            runCatching { metadataFile.delete() }
            null
        } catch (e: Exception) {
            Timber.e(e, "Failed to load cached $tag, parsing again")
            Timber.tag(HTML_IMPORT_DEBUG_TAG).e(e, "cache_decode_failed tag=$tag")
            null
        }
    }

    private fun writeSingleFileMetadata(metadataFile: File, book: EpubBook, tag: String) {
        try {
            metadataFile.writeText(jsonSerializer.encodeToString(book.lightweightSingleFileCache()))
            Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
                "cache_write tag=$tag chapters=${book.chapters.size} metadataBytes=${metadataFile.length()} " +
                    "extractionBasePath=${book.extractionBasePath}"
            )
        } catch (e: OutOfMemoryError) {
            Timber.e(e, "Failed to cache lightweight $tag metadata without exhausting memory")
            Timber.tag(HTML_IMPORT_DEBUG_TAG).e(e, "cache_write_oom tag=$tag")
            runCatching { metadataFile.delete() }
        } catch (e: Exception) {
            Timber.e(e, "Failed to cache $tag metadata")
            Timber.tag(HTML_IMPORT_DEBUG_TAG).e(e, "cache_write_failed tag=$tag")
        }
    }

    suspend fun importSingleFile(
        inputStream: InputStream,
        type: FileType,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean = true,
        extractionDirOverride: File? = null
    ): EpubBook {

        Timber.tag(HTML_IMPORT_DEBUG_TAG).d("import_start type=$type bookId=$bookId name=$originalBookNameHint parseContent=$parseContent")
        val lowerHint = originalBookNameHint.lowercase()
        val isCsv = lowerHint.endsWith(".csv") || lowerHint.endsWith(".tsv") ||
            lowerHint.endsWith(".csv.txt") || lowerHint.endsWith(".tsv.txt")
        val isCodeOrData = com.aryan.reader.isCodeOrDataFileName(originalBookNameHint)

        if (type == FileType.HTML && (isCsv || isCodeOrData)) {
            return parseDynamicContentToHtml(
                inputStream, originalBookNameHint, bookId, parseContent, isCsv, extractionDirOverride
            )
        }

        return when (type) {
            FileType.MD -> parseMarkdown(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
            FileType.TXT -> parsePlainText(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
            FileType.HTML -> parseHtml(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
            FileType.DOCX -> parseDocx(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
            FileType.DOC -> parseDoc(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
            else -> parsePlainText(inputStream, originalBookNameHint, bookId, parseContent, extractionDirOverride)
        }
    }

    private suspend fun parseDynamicContentToHtml(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        isCsv: Boolean,
        extractionDirOverride: File?
    ): EpubBook = withContext(Dispatchers.IO) {

        val tempFile = File(context.cacheDir, "temp_conv_${UUID.randomUUID()}.html")

        try {
            FileOutputStream(tempFile).bufferedWriter().use { writer ->
                writer.write("<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"UTF-8\">\n<title>${generatedHtmlTitle(originalBookNameHint)}</title>\n")

                if (isCsv) {
                    writer.write("<style>\ntable { border-collapse: collapse; width: 100%; font-family: sans-serif; }\nth, td { border: 1px solid currentColor; padding: 8px; }\n</style>\n")
                    writer.write("</head>\n<body>\n<div style='overflow-x:auto;'>\n<table>\n")
                } else {
                    writer.write("<style>\npre { padding: 10px; overflow-x: auto; font-family: monospace; white-space: pre-wrap; word-wrap: break-word; }\n</style>\n")
                    writer.write("</head>\n<body>\n<pre><code>\n")
                }

                val delimiter = if (originalBookNameHint.lowercase().let { it.endsWith(".tsv") || it.endsWith(".tsv.txt") }) '\t' else ','

                openLenientDecodedReader(inputStream).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        if (isCsv) {
                            writer.write("<tr>")
                            val current = StringBuilder()
                            var inQuotes = false

                            for (char in line) {
                                when (char) {
                                    '\"' -> {
                                        inQuotes = !inQuotes
                                    }
                                    delimiter if !inQuotes -> {
                                        val escaped =
                                            current.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                                        writer.write("<td>$escaped</td>")
                                        current.clear()
                                    }
                                    else -> {
                                        current.append(char)
                                    }
                                }
                            }
                            val escapedFinal = current.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                            writer.write("<td>$escapedFinal</td></tr>\n")

                        } else {
                            // Plain code/log text escaping
                            val escaped = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                            writer.write("$escaped\n")
                        }
                        line = reader.readLine()
                    }
                }

                if (isCsv) {
                    writer.write("</table>\n</div>\n</body>\n</html>")
                } else {
                    writer.write("</code></pre>\n</body>\n</html>")
                }
            }

            tempFile.inputStream().use { tempStream ->
                return@withContext parseHtml(tempStream, originalBookNameHint, bookId, parseContent)
            }

        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private suspend fun parseMarkdown(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        extractionDirOverride: File? = null
    ): EpubBook = withContext(Dispatchers.IO) {
        if (!parseContent) {
            return@withContext EpubBook(
                fileName = originalBookNameHint,
                title = originalBookNameHint.substringBeforeLast("."),
                author = "Unknown",
                language = "en",
                coverImage = null,
                chapters = emptyList(),
                chaptersForPagination = emptyList(),
                images = emptyList(),
                pageList = emptyList(),
                extractionBasePath = "",
                css = emptyMap()
            )
        }

        val extractionDir = extractionDirOverride?.let(ImportedFileCache::prepareDirectory)
            ?: ImportedFileCache.ensureActiveBookDir(context, bookId)
        // Version the Markdown cache because headings are now materialized as
        // chapters rather than leaving every document as a single "Page 1".
        val metadataFile = File(extractionDir, MARKDOWN_METADATA_FILE)

        readCachedSingleFileBook(metadataFile, extractionDir, "MD")?.let { cachedBook ->
            Timber.tag("FileOpenPerf").d("[MD] Loaded from cache instantly | bookId=$bookId")
            return@withContext cachedBook
        }
        // A private extraction dir is already freshly prepared by the
        // caller; resetting the shared active dir here would delete the
        // chapters of the book a reader currently has open.
        if (extractionDirOverride == null) {
            ImportedFileCache.resetActiveBookDir(context, bookId)
        }

        val parseStart = System.currentTimeMillis()
        Timber.tag(DIAG_TAG).i("IMPORT: parseMarkdown START | file=$originalBookNameHint | nativeParser=${SharedMarkdownParser.isNative()}")
        Timber.d("Parsing Markdown with md4c: $originalBookNameHint")
        val title = originalBookNameHint.substringBeforeLast(".")

        // Read the full Markdown content
        val markdownContent = SharedTextDecoding.decode(inputStream.readBytes())
            .replace("\r\n", "\n")

        Timber.tag(DIAG_TAG).i("IMPORT: content read | chars=${markdownContent.length}")

        // Shared CSS
        val style = """
            body { font-family: sans-serif; line-height: 1.6; padding: 1em; max-width: 800px; margin: 0 auto; }
            table { border-collapse: collapse; width: 100%; margin: 1em 0; }
            th, td { border: 1px solid currentColor; padding: 0.5em; text-align: left; }
            blockquote { border-left: 4px solid currentColor; padding-left: 1em; margin-left: 0; opacity: 0.8; }
            pre { overflow-x: auto; background: rgba(127,127,127,0.1); padding: 1em; border-radius: 4px; }
            img { max-width: 100%; height: auto; }
            hr { border: 0; border-top: 1px solid #ccc; margin: 2em 0; }
        """.trimIndent()

        // md4c (via SharedMarkdownParser) materializes headings as h1..h6 HTML,
        // which markdownSections splits into chapters. Horizontal rules stay
        // in the flow as <hr> instead of acting as pre-split page markers.
        val md4cStart = System.currentTimeMillis()
        val renderedHtml: String = SharedMarkdownParser.toHtml(markdownContent, SharedMarkdownFlags.DEFAULT)
            ?: throw IllegalStateException("md4c markdown rendering failed for $originalBookNameHint")
        Timber.tag(DIAG_TAG).i("IMPORT: md4c render done | chars=${renderedHtml.length} | elapsed=${System.currentTimeMillis() - md4cStart}ms | native=${SharedMarkdownParser.isNative()}")

        // Render every `$...$`/`$$...$$` equation to inline SVG with the
        // bundled MathJax before chapters hit disk. Doing it at import time
        // means every reader surface (native semantic reader, paginated
        // worker, WebView) consumes rendered equations instead of raw TeX.
        // Sanitization must happen first: the safelist strips <svg>, so the
        // SVGs are inlined only after the HTML has been cleaned.
        val mathMLRenderer = MathMLRenderer(context)
        Timber.tag(DIAG_TAG).i("MATH: renderer created; awaiting MathJax readiness")
        val chapterSections = try {
            val sanitizeStart = System.currentTimeMillis()
            val sanitized = sanitizeHtmlFragment(renderedHtml)
            Timber.tag(DIAG_TAG).i("IMPORT: sanitize done | chars=${sanitized.length} | elapsed=${System.currentTimeMillis() - sanitizeStart}ms")
            val sections = markdownSections(html = sanitized)
            Timber.tag(DIAG_TAG).i("IMPORT: sections split | count=${sections.size}")
            inlineMarkdownMathSvg(sections, mathMLRenderer)
        } finally {
            mathMLRenderer.destroy()
            Timber.tag(DIAG_TAG).i("MATH: renderer destroyed")
        }

        Timber.tag(DIAG_TAG).i("IMPORT: writing ${chapterSections.size} chapter files")

        val chapters = chapterSections.mapIndexed { index, section ->
            async(Dispatchers.Default) {
                val pageNum = index + 1
                val chapterTitle = section.title ?: "Page $pageNum"

                val fileName = "page_$pageNum.html"
                val file = File(extractionDir, fileName)

                val fullHtml = "<!DOCTYPE html>\n<html>\n<head>\n<title>$chapterTitle</title>\n<style>$style</style>\n</head>\n<body>\n${section.html}\n</body>\n</html>"

                file.writeText(fullHtml)

                val plainText = section.html.toPlainTextSummary()

                EpubChapter(
                    chapterId = "${bookId}_$pageNum",
                    absPath = fileName,
                    title = chapterTitle,
                    htmlFilePath = fileName,
                    plainTextContent = plainText.text,
                    plainTextLength = plainText.length,
                    htmlContent = "",
                    depth = section.depth,
                    isInToc = true
                )
            }
        }.awaitAll()

        Timber.d("Markdown import complete. Created ${chapters.size} chapters (one per page).")
        Timber.tag("FileOpenPerf").d("[MD] parseMarkdown COMPLETE | chapters=${chapters.size} | totalElapsed=${System.currentTimeMillis() - parseStart}ms")
        Timber.tag(DIAG_TAG).i("IMPORT: COMPLETE | chapters=${chapters.size} | totalElapsed=${System.currentTimeMillis() - parseStart}ms")

        val book = EpubBook(
            fileName = originalBookNameHint,
            title = title,
            author = "Unknown",
            language = "en",
            coverImage = null,
            chapters = chapters,
            chaptersForPagination = chapters,
            images = emptyList(),
            pageList = emptyList(),
            extractionBasePath = extractionDir.absolutePath,
            css = emptyMap()
        )

        writeSingleFileMetadata(metadataFile, book, "MD")

        return@withContext book
    }

    /**
     * Flexmark performs CommonMark's ATX-heading recognition. Splitting its
     * generated HTML therefore keeps the chapter bar in sync with the actual
     * document structure (and avoids mistaking fenced-code hashes for titles).
     */
    /**
     * Replaces md4c's `<span class="math-inline|math-display">tex</span>`
     * markers with rendered MathJax SVG. All equations across all sections
     * are rendered in one WebView round trip. Equations whose render fails
     * keep their raw TeX text so the book stays readable.
     */
    private suspend fun inlineMarkdownMathSvg(
        sections: List<MarkdownChapterSection>,
        mathMLRenderer: MathMLRenderer,
    ): List<MarkdownChapterSection> {
        Timber.tag(DIAG_TAG).i("MATH: inlineMarkdownMathSvg enter | sections=${sections.size}")
        if (sections.none { it.html.contains("math-inline") || it.html.contains("math-display") }) {
            Timber.tag(DIAG_TAG).w("MATH: no math spans found in any section; skipping rendering")
            return sections
        }

        val bodies = sections.map { section ->
            Jsoup.parseBodyFragment(section.html)
                .apply { outputSettings().prettyPrint(false) }
                .body()
        }
        data class MathSpan(
            val sectionIndex: Int,
            val element: Element,
            val tex: String,
            val display: Boolean,
        )
        val spans = mutableListOf<MathSpan>()
        val spanElements = bodies.map { body ->
            body.select("span.math-inline, span.math-display").toList()
        }
        spanElements.forEachIndexed { sectionIndex, elements ->
            elements.forEach { element ->
                val tex = element.text().trim()
                if (tex.isNotBlank()) {
                    spans += MathSpan(
                        sectionIndex = sectionIndex,
                        element = element,
                        tex = tex,
                        display = element.hasClass("math-display"),
                    )
                }
            }
        }
        Timber.tag(DIAG_TAG).i("MATH: spans collected | total=${spans.size} | display=${spans.count { it.display }}")
        if (spans.isEmpty()) {
            Timber.tag(DIAG_TAG).w("MATH: spans empty after text extraction; returning sections unchanged")
            return sections
        }

        Timber.tag(DIAG_TAG).i("MATH: submitting batch render | uniqueEquations=${spans.map { "${it.tex}\u0000${it.display}" }.distinct().size} | totalOccurrences=${spans.size}")
        val renderStart = System.currentTimeMillis()
        // Identical TeX renders once per mode (inline/display) and is reused
        // for every occurrence. Keys are tex + NUL + display: NUL cannot
        // appear in TeX source.
        val uniqueRequests = spans.map { "${it.tex}\u0000${it.display}" to it }
            .distinctBy { it.first }
        val batchResult = mathMLRenderer.renderTeXBatch(
            uniqueRequests.map { (key, span) -> Triple(key, span.tex, span.display) }
        )
        Timber.tag(DIAG_TAG).i(
            "MATH: batch returned | requested=${uniqueRequests.size} | received=${batchResult.size} | " +
                "blank=${batchResult.values.count { it.isBlank() }} | elapsed=${System.currentTimeMillis() - renderStart}ms"
        )
        val svgByKey = batchResult.filterValues { it.isNotBlank() }

        var replacedCount = 0
        var fallbackCount = 0
        spans.forEach { span ->
            val svg = svgByKey["${span.tex}\u0000${span.display}"]
            if (!svg.isNullOrBlank()) {
                val svgElement = Jsoup.parseBodyFragment(svg).body().child(0)
                if (span.display) {
                    // Display math stays a standalone block-level svg.
                    span.element.replaceWith(svgElement)
                } else {
                    // Inline math keeps the classed span wrapper with the SVG
                    // nested inside, so the shared parser can ride it inline.
                    span.element.html(svg)
                }
                replacedCount++
            } else {
                fallbackCount++
                if (fallbackCount <= 3) {
                    Timber.tag(DIAG_TAG).w("MATH: no SVG for span (keeping raw TeX): tex=${span.tex.take(80)}")
                }
            }
        }
        Timber.tag(DIAG_TAG).i("MATH: spans replaced | svg=$replacedCount | rawTexFallback=$fallbackCount")

        return sections.mapIndexed { index, section ->
            section.copy(html = bodies[index].html())
        }
    }

    private fun markdownSections(html: String): List<MarkdownChapterSection> {
        val elements = Jsoup.parseBodyFragment(html).body().children()
        if (elements.isEmpty()) return emptyList()

        val sections = mutableListOf<MarkdownChapterSection>()
        var currentTitle: String? = null
        var currentDepth = 0
        val currentHtml = StringBuilder()

        fun flush() {
            if (currentHtml.isNotBlank()) {
                sections += MarkdownChapterSection(currentTitle, currentDepth, currentHtml.toString())
            }
            currentHtml.clear()
        }

        elements.forEach { element ->
            val level = element.tagName()
                .takeIf { it.length == 2 && it[0].lowercaseChar() == 'h' && it[1] in '1'..'6' }
                ?.get(1)
                ?.digitToInt()
            if (level != null) {
                flush()
                currentTitle = element.text().takeIf { it.isNotBlank() }
                currentDepth = level - 1
            }
            currentHtml.append(element.outerHtml()).append('\n')
        }
        flush()
        return sections
    }

    private data class MarkdownChapterSection(
        val title: String?,
        val depth: Int,
        val html: String
    )

    private suspend fun parsePlainText(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        extractionDirOverride: File? = null
    ): EpubBook = withContext(Dispatchers.IO) {
        if (!parseContent) {
            return@withContext EpubBook(
                fileName = originalBookNameHint,
                title = originalBookNameHint.substringBeforeLast("."),
                author = "Unknown",
                language = "en",
                coverImage = null,
                chapters = emptyList(),
                chaptersForPagination = emptyList(),
                images = emptyList(),
                pageList = emptyList(),
                extractionBasePath = "",
                css = emptyMap()
            )
        }

        val extractionDir = extractionDirOverride?.let(ImportedFileCache::prepareDirectory)
            ?: ImportedFileCache.ensureActiveBookDir(context, bookId)
        val txtCacheMetadataFile = txtMetadataFile(extractionDir)
        val legacyMetadataFile = metadataFile(extractionDir)
        Timber.tag(TXT_FORMAT_TRACE_TAG).d(
            "event=android_txt_cache_lookup bookId=$bookId name=${originalBookNameHint.txtFormatTracePreview()} " +
                "metadata=${txtCacheMetadataFile.name} exists=${txtCacheMetadataFile.exists()} legacyExists=${legacyMetadataFile.exists()} " +
                "dir=${extractionDir.absolutePath.txtFormatTracePreview()} files=${extractionDir.htmlDebugFileList().txtFormatTracePreview()}"
        )

        readCachedSingleFileBook(txtCacheMetadataFile, extractionDir, "TXT_PREWRAP_INLINE")?.let { cachedBook ->
            Timber.tag("FileOpenPerf").d("[TXT] Loaded from cache instantly | bookId=$bookId")
            Timber.tag(TXT_FORMAT_TRACE_TAG).d(
                "event=android_txt_cache_hit bookId=$bookId chapters=${cachedBook.chapters.size} " +
                    "firstPath=${cachedBook.chapters.firstOrNull()?.htmlFilePath.orEmpty().txtFormatTracePreview()} " +
                    "plainChars=${cachedBook.chapters.sumOf { it.plainTextLength }}"
            )
            return@withContext cachedBook
        }
        Timber.tag(TXT_FORMAT_TRACE_TAG).d("event=android_txt_cache_miss bookId=$bookId resetDir=true")
        // A private extraction dir is already freshly prepared by the
        // caller; resetting the shared active dir here would delete the
        // chapters of the book a reader currently has open.
        if (extractionDirOverride == null) {
            ImportedFileCache.resetActiveBookDir(context, bookId)
        }

        val parseStart = System.currentTimeMillis()
        Timber.tag("FileOpenPerf").d("[TXT] parsePlainText START | file=$originalBookNameHint")
        Timber.d("Parsing Plain Text with Virtual Chaptering: $originalBookNameHint")
        val title = originalBookNameHint.substringBeforeLast(".")

        val chapters = mutableListOf<EpubChapter>()
        var chapterCounter = 1

        val cssStyle = """
            body { font-family: sans-serif; line-height: 1.6; padding: 1em; max-width: 800px; margin: 0 auto; }
            p { margin-bottom: 1em; text-indent: 0; white-space: pre-wrap; }
            .$TXT_PREFORMATTED_CLASS { white-space: pre-wrap !important; text-indent: 0 !important; }
        """.trimIndent()

        val currentChapterContent = StringBuilder()
        val currentChapterPlainText = StringBuilder()
        val chapterTargetSize = 64 * 1024
        var totalLines = 0
        var blankLines = 0
        var nonBlankLines = 0
        var linesWithRepeatedSpaces = 0
        var linesWithLeadingOrTrailingSpaces = 0
        var maxLineLength = 0
        var firstNonBlankLine: String? = null
        var firstRepeatedSpaceLine: String? = null

        fun flushChapter() {
            if (currentChapterContent.isEmpty()) return

            val fileName = "part_$chapterCounter.html"
            val file = File(extractionDir, fileName)
            val chapterTitle = "Part $chapterCounter"
            // Single bounded copy: trim bounds are computed on the builder so the
            // chapter text is materialized exactly once.
            val plainText = currentChapterPlainText.trimmedToString()

            val header = "<!DOCTYPE html>\n<html>\n<head>\n<title>$chapterTitle</title>\n<style>$cssStyle</style>\n</head>\n<body>\n"
            val footer = "\n</body>\n</html>"
            // Stream the chapter in bounded chunks: no fullHtml copy, no toByteArray copy.
            FileOutputStream(file).bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(header)
                currentChapterContent.writeChunkedTo(writer)
                writer.write(footer)
            }
            val htmlChars = header.length + currentChapterContent.length + footer.length
            Timber.tag(TXT_FORMAT_TRACE_TAG).d(
                "event=android_txt_chapter_written bookId=$bookId chapter=$chapterCounter file=$fileName " +
                    "htmlChars=$htmlChars plainChars=${plainText.length} " +
                    "htmlNewlines=${header.count { it == '\n' } + currentChapterContent.count { it == '\n' } + footer.count { it == '\n' }} " +
                    "plainNewlines=${plainText.count { it == '\n' }} " +
                    "containsPreWrap=${header.contains("white-space: pre-wrap")} " +
                    "containsInlinePreWrap=${header.contains(TXT_PREFORMATTED_INLINE_STYLE)} " +
                    "htmlPreview=${currentChapterContent.tracePreviewFrom(220)} " +
                    "plainPreview=${plainText.txtFormatTracePreview()}"
            )

            chapters.add(
                EpubChapter(
                    chapterId = "${bookId}_$chapterCounter",
                    absPath = fileName,
                    title = chapterTitle,
                    htmlFilePath = fileName,
                    plainTextContent = plainText,
                    htmlContent = "",
                    depth = 0,
                    isInToc = true
                )
            )

            currentChapterContent.clear()
            currentChapterPlainText.clear()
            chapterCounter++
        }

        fun appendEscapedHtml(target: StringBuilder, text: String) {
            for (char in text) {
                when (char) {
                    '&' -> target.append("&amp;")
                    '<' -> target.append("&lt;")
                    '>' -> target.append("&gt;")
                    else -> target.append(char)
                }
            }
        }

        var inParagraph = false

        openLenientDecodedReader(inputStream).use { reader ->
            while (true) {
                val line = reader.readLine()
                if (line != null) {
                    totalLines++
                    maxLineLength = maxOf(maxLineLength, line.length)
                    if (line.isBlank()) {
                        blankLines++
                    } else {
                        nonBlankLines++
                        if (firstNonBlankLine == null) firstNonBlankLine = line.take(TRACE_SAMPLE_LINE_CHARS)
                        if (line != line.trim()) linesWithLeadingOrTrailingSpaces++
                        if (Regex(" {2,}").containsMatchIn(line)) {
                            linesWithRepeatedSpaces++
                            if (firstRepeatedSpaceLine == null) firstRepeatedSpaceLine = line.take(TRACE_SAMPLE_LINE_CHARS)
                        }
                    }
                }
                if (line == null) {
                    if (inParagraph) {
                        currentChapterContent.append("</p>\n")
                    }
                    break
                }

                if (line.isBlank()) {
                    if (inParagraph) {
                        currentChapterContent.append("</p>\n")
                        currentChapterPlainText.append("\n\n")
                        inParagraph = false
                    }

                    if (currentChapterContent.length >= chapterTargetSize) {
                        flushChapter()
                    }
                } else {
                    if (!inParagraph) {
                        currentChapterContent.append(
                            "<p class=\"$TXT_PREFORMATTED_CLASS\" style=\"$TXT_PREFORMATTED_INLINE_STYLE\">"
                        )
                        inParagraph = true
                    } else {
                        currentChapterContent.append("\n")
                        currentChapterPlainText.append("\n")
                    }
                    appendEscapedHtml(currentChapterContent, line)
                    currentChapterPlainText.append(line)

                    if (currentChapterContent.length >= chapterTargetSize * 2) {
                        currentChapterContent.append("</p>\n")
                        flushChapter()
                        inParagraph = false
                    }
                }
            }
        }

        Timber.tag(TXT_FORMAT_TRACE_TAG).d(
            "event=android_txt_lines_scanned bookId=$bookId lines=$totalLines blankLines=$blankLines nonBlankLines=$nonBlankLines " +
                "repeatedSpaceLines=$linesWithRepeatedSpaces edgeSpaceLines=$linesWithLeadingOrTrailingSpaces maxLineLength=$maxLineLength " +
                "firstNonBlank=${firstNonBlankLine.orEmpty().txtFormatTracePreview()} " +
                "firstRepeatedSpace=${firstRepeatedSpaceLine.orEmpty().txtFormatTracePreview()}"
        )

        flushChapter()

        if (chapters.isEmpty()) {
            currentChapterContent.append(
                "<p class=\"$TXT_PREFORMATTED_CLASS\" style=\"$TXT_PREFORMATTED_INLINE_STYLE\">(Empty File)</p>"
            )
            flushChapter()
        }

        Timber.d("Imported TXT split into ${chapters.size} chapters.")

        Timber.tag("FileOpenPerf").d("[TXT] parsePlainText COMPLETE | chapters=${chapters.size} | totalElapsed=${System.currentTimeMillis() - parseStart}ms")
        Timber.tag(TXT_FORMAT_TRACE_TAG).d(
            "event=android_txt_parse_done bookId=$bookId chapters=${chapters.size} " +
                "totalPlainChars=${chapters.sumOf { it.plainTextLength }} extraction=${extractionDir.absolutePath.txtFormatTracePreview()} " +
                "files=${extractionDir.htmlDebugFileList().txtFormatTracePreview()}"
        )

        val book = EpubBook(
            fileName = originalBookNameHint,
            title = title,
            author = "Unknown",
            language = "en",
            coverImage = null,
            chapters = chapters,
            chaptersForPagination = chapters,
            images = emptyList(),
            pageList = emptyList(),
            extractionBasePath = extractionDir.absolutePath,
            css = emptyMap()
        )

        writeSingleFileMetadata(txtCacheMetadataFile, book, "TXT_PREWRAP_INLINE")

        return@withContext book
    }

    private suspend fun parseHtml(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        extractionDirOverride: File? = null,
        /** Office imports already own their chapter list; the stream is only a fallback then. */
        officeOutline: SharedDocumentOutline.Result? = null,
    ): EpubBook = withContext(Dispatchers.IO) {
        if (!parseContent) {
            return@withContext EpubBook(
                fileName = originalBookNameHint,
                title = originalBookNameHint.substringBeforeLast("."),
                author = "Unknown",
                language = "en",
                coverImage = null,
                chapters = emptyList(),
                chaptersForPagination = emptyList(),
                images = emptyList(),
                pageList = emptyList(),
                extractionBasePath = "",
                css = emptyMap()
            )
        }

        val extractionDir = extractionDirOverride?.let(ImportedFileCache::prepareDirectory)
            ?: ImportedFileCache.ensureActiveBookDir(context, bookId)
        val metadataFile = metadataFile(extractionDir)
        val extractionFilesSummary = extractionDir.htmlDebugFileList()
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "html_parse_cache_check bookId=$bookId name=$originalBookNameHint dir=${extractionDir.absolutePath} " +
                "metadataExists=${metadataFile.exists()} files=$extractionFilesSummary"
        )

        readCachedSingleFileBook(metadataFile, extractionDir, "HTML")?.let { cachedBook ->
            Timber.tag("FileOpenPerf").d("[HTML] Loaded from cache instantly | bookId=$bookId")
            Timber.tag(HTML_IMPORT_DEBUG_TAG).w("html_cache_hit bookId=$bookId chapters=${cachedBook.chapters.size} extractionBasePath=${cachedBook.extractionBasePath}")
            return@withContext cachedBook
        }
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d("html_cache_reset_before_parse bookId=$bookId dir=${extractionDir.absolutePath}")
        // A private extraction dir is already freshly prepared by the
        // caller; resetting the shared active dir here would delete the
        // chapters of the book a reader currently has open.
        if (extractionDirOverride == null) {
            ImportedFileCache.resetActiveBookDir(context, bookId)
        }

        val parseStart = System.currentTimeMillis()
        Timber.tag("FileOpenPerf").d("[HTML] parseHtml START | file=$originalBookNameHint")
        Timber.d("Importing HTML (Streaming): $originalBookNameHint")

        var title = originalBookNameHint.substringBeforeLast(".")
        var author = "Unknown"
        val cssBuilder = java.lang.StringBuilder()
        val chapters = mutableListOf<EpubChapter>()

        if (officeOutline != null) {
            officeOutline.chapters.forEachIndexed { index, chapter ->
                val officePage = index + 1
                chapters.add(
                    writeHtmlChapter(
                        extractionDir = extractionDir,
                        bookId = bookId,
                        pageNum = officePage,
                        title = title,
                        cssStyle = cssBuilder.toString(),
                        bodyContent = chapter.html.ifBlank { "<p>(Empty File)</p>" },
                        chapterTitleOverride = chapter.title,
                        dropLeadingBookTitle = officePage == 1,
                    )
                )
            }
        } else openLenientDecodedReader(inputStream).use { reader ->
            var inScript = false
            var skippedScriptLines = 0
            var scriptStartLines = 0
            var productEzoicScriptLines = 0
            var inStyle = false
            var inBody = false
            // True while the chapter stream is inside an unclosed `<…>` tag
            // (giant data-URI images span many lines). Lets appendBodySegment
            // keep tags whole instead of splitting chapters mid-attribute.
            var htmlTagOpen = false
            // True once the chapter being built contains an `<img` tag.
            var chapterHasImgTag = false
            var pageNum = 1
            val headBuilder = java.lang.StringBuilder()
            val currentChapterBuilder = java.lang.StringBuilder()
            var titleFound = false
            var authorFound = false

            fun appendCss(style: String) {
                if (style.isBlank() || cssBuilder.length >= MAX_HTML_INLINE_CSS_CHARS) return
                val remaining = MAX_HTML_INLINE_CSS_CHARS - cssBuilder.length
                cssBuilder.append(style, 0, minOf(style.length, remaining)).append('\n')
            }

            fun appendHeadSample(sample: String) {
                if (headBuilder.length >= MAX_HTML_HEAD_SCAN_CHARS) return
                val remaining = MAX_HTML_HEAD_SCAN_CHARS - headBuilder.length
                headBuilder.append(sample, 0, minOf(sample.length, remaining)).append('\n')
            }

            fun flushChapter() {
                if (currentChapterBuilder.isBlank()) {
                    currentChapterBuilder.clear()
                    return
                }
                chapters.add(
                    writeHtmlChapter(
                        extractionDir,
                        bookId,
                        pageNum++,
                        title,
                        cssBuilder.toString(),
                        currentChapterBuilder.toString()
                    )
                )
                currentChapterBuilder.clear()
                chapterHasImgTag = false
            }

            /**
             * Flushes unless the stream is inside an unclosed tag that still fits
             * the overflow budget — splitting there would break the tag (see
             * [MAX_CHAPTER_TAG_OVERFLOW_CHARS]).
             */
            fun shouldFlushChapter(): Boolean {
                if (currentChapterBuilder.length < MAX_HTML_CHAPTER_CHARS) {
                    return false
                }
                if (!htmlTagOpen) {
                    return true
                }
                if (currentChapterBuilder.length - MAX_HTML_CHAPTER_CHARS <= MAX_CHAPTER_TAG_OVERFLOW_CHARS) {
                    return false
                }
                Timber.tag(HTML_IMPORT_DEBUG_TAG).w(
                    "html_chunk_force_split bookId=$bookId chapter=${chapters.size + 1} " +
                        "chapterChars=${currentChapterBuilder.length} — unclosed tag exceeded overflow budget; " +
                        "content past the split may render as text"
                )
                Timber.tag(DOCX_IMAGE_DEBUG_TAG).w(
                    "html_chunk_force_split bookId=$bookId chapter=${chapters.size + 1} " +
                        "chapterChars=${currentChapterBuilder.length} hasImgTag=$chapterHasImgTag"
                )
                return true
            }

            fun appendBodySegment(segment: String, startIndex: Int = 0, endIndex: Int = segment.length, addNewline: Boolean = true) {
                var start = startIndex
                while (start < endIndex) {
                    val remainingCapacity = (MAX_HTML_CHAPTER_CHARS - currentChapterBuilder.length).coerceAtLeast(1)
                    val requestedEnd = minOf(endIndex, start + remainingCapacity)
                    val chunkEnd = findHtmlChunkEnd(segment, start, requestedEnd, endIndex, htmlTagOpen)
                    if (chunkEnd > requestedEnd) {
                        // Extended past the chapter budget to keep a tag whole.
                        // Sample only — the chunk may hold megabytes of base64.
                        val sample = segment.substring(start, minOf(start + 64, chunkEnd)).replace("\n", "")
                        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
                            "html_chunk_tag_overflow bookId=$bookId chapter=${chapters.size + 1} " +
                                "continuesTag=$htmlTagOpen chunkChars=${chunkEnd - start} sample=$sample"
                        )
                        if (!htmlTagOpen && sample.contains("<img", ignoreCase = true) ||
                            htmlTagOpen && chapterHasImgTag
                        ) {
                            Timber.tag(DOCX_IMAGE_DEBUG_TAG).d(
                                "html_chunk_tag_overflow bookId=$bookId chapter=${chapters.size + 1} " +
                                    "chunkChars=${chunkEnd - start} chapterChars=${currentChapterBuilder.length}"
                            )
                        }
                    }
                    currentChapterBuilder.append(segment, start, chunkEnd)
                    if (!chapterHasImgTag) {
                        // The tag may start later in the segment; chunks tile
                        // the range, so a later chunk still catches it.
                        val imgAt = segment.indexOf("<img", startIndex = start, ignoreCase = true)
                        if (imgAt in start until chunkEnd) {
                            chapterHasImgTag = true
                        }
                    }
                    htmlTagOpen = scanHtmlTagState(segment, start, chunkEnd, htmlTagOpen)
                    start = chunkEnd
                    if (shouldFlushChapter()) {
                        flushChapter()
                    }
                }
                if (addNewline) {
                    currentChapterBuilder.append('\n')
                    if (shouldFlushChapter()) {
                        flushChapter()
                    }
                }
            }

            fun appendBodyLine(line: String) {
                var start = 0
                var markerIndex = line.indexOf(PAGE_BREAK_MARKER, start, ignoreCase = true)
                while (markerIndex >= 0) {
                    appendBodySegment(line, start, markerIndex)
                    flushChapter()
                    start = markerIndex + PAGE_BREAK_MARKER.length
                    markerIndex = line.indexOf(PAGE_BREAK_MARKER, start, ignoreCase = true)
                }
                appendBodySegment(line, start, line.length)
            }

            reader.forEachBoundedLine(MAX_HTML_BUFFERED_LINE_CHARS) { line ->
                val trimmed = line.trim()

                if (inScript) {
                    skippedScriptLines++
                    if (trimmed.contains("productEzoicAds", ignoreCase = true)) productEzoicScriptLines++
                    if (trimmed.contains("</script", ignoreCase = true)) {
                        inScript = false
                        Timber.tag(HTML_IMPORT_DEBUG_TAG).d("html_stream_script_end bookId=$bookId skippedScriptLines=$skippedScriptLines")
                    }
                    return@forEachBoundedLine
                }
                if (trimmed.startsWith("<script", ignoreCase = true)) {
                    skippedScriptLines++
                    scriptStartLines++
                    val lineHasProductEzoic = trimmed.contains("productEzoicAds", ignoreCase = true)
                    if (lineHasProductEzoic) productEzoicScriptLines++
                    Timber.tag(HTML_IMPORT_DEBUG_TAG).w("html_stream_script_start bookId=$bookId productEzoic=$lineHasProductEzoic sample=${trimmed.take(180)}")
                    if (!trimmed.contains("</script", ignoreCase = true)) {
                        inScript = true
                    }
                    return@forEachBoundedLine
                }

                if (!inBody) {
                    appendHeadSample(line)
                    if (!titleFound) {
                        (extractHtmlTitle(line) ?: extractHtmlTitle(headBuilder.toString()))?.let {
                            title = it
                            titleFound = true
                        }
                    }
                    if (!authorFound) {
                        (extractHtmlAuthor(line) ?: extractHtmlAuthor(headBuilder.toString()))?.let {
                            author = it
                            authorFound = true
                        }
                    }

                    if (trimmed.startsWith("<style", ignoreCase = true)) {
                        inStyle = true
                        val styleContent = line.substringAfter(">").substringBefore("</style>")
                        appendCss(styleContent)
                        if (trimmed.contains("</style>")) {
                            inStyle = false
                        }
                        return@forEachBoundedLine
                    }
                    if (inStyle) {
                        if (trimmed.contains("</style>")) {
                            appendCss(line.substringBefore("</style>"))
                            inStyle = false
                        } else {
                            appendCss(line)
                        }
                        return@forEachBoundedLine
                    }

                    if (trimmed.equals("<body>", ignoreCase = true)) {
                        inBody = true
                        return@forEachBoundedLine
                    }
                    if (trimmed.startsWith("<body ", ignoreCase = true)) {
                        inBody = true
                        val afterBody = line.substringAfter(">", "")
                        if (afterBody.isNotBlank()) appendBodyLine(afterBody)
                        return@forEachBoundedLine
                    }
                    val embeddedBodyIndex = line.indexOf("<body", ignoreCase = true)
                    if (embeddedBodyIndex >= 0) {
                        val bodyContentIndex = line.indexOf('>', startIndex = embeddedBodyIndex)
                        if (bodyContentIndex >= 0) {
                            inBody = true
                            val afterBody = line.substring(bodyContentIndex + 1)
                            if (afterBody.isNotBlank()) appendBodyLine(afterBody)
                            return@forEachBoundedLine
                        }
                    }

                    if (trimmed.startsWith("<p") || trimmed.startsWith("<div") ||
                        trimmed.startsWithHtmlHeadingTag() || trimmed.startsWith("<section") ||
                        trimmed.contains("<page-break>") ||
                        (trimmed.isNotBlank() && !trimmed.startsWith("<") && !trimmed.startsWith("<!"))) {
                        inBody = true
                        appendBodyLine(line)
                    }
                } else {
                    if (trimmed.equals("</body>", ignoreCase = true) || trimmed.equals("</html>", ignoreCase = true)) {
                        return@forEachBoundedLine
                    }

                    appendBodyLine(line)
                }
            }

            Timber.tag(HTML_IMPORT_DEBUG_TAG).d("html_stream_complete bookId=$bookId chaptersBeforeFinalFlush=${chapters.size} skippedScriptLines=$skippedScriptLines scriptStartLines=$scriptStartLines productEzoicScriptLines=$productEzoicScriptLines cssChars=${cssBuilder.length}")
            flushChapter()
        }

        if (chapters.isEmpty()) {
            chapters.add(writeHtmlChapter(extractionDir, bookId, 1, title, cssBuilder.toString(), "<p>(Empty File)</p>"))
        }

        Timber.tag("FileOpenPerf").d("[HTML] parseHtml COMPLETE | chapters=${chapters.size} | elapsed=${System.currentTimeMillis() - parseStart}ms")

        val book = EpubBook(
            fileName = originalBookNameHint,
            title = title,
            author = author,
            language = "en",
            coverImage = null,
            chapters = chapters,
            chaptersForPagination = chapters,
            images = emptyList(),
            pageList = emptyList(),
            tableOfContents = officeOutline?.toEpubTocEntries().orEmpty(),
            extractionBasePath = extractionDir.absolutePath,
            css = emptyMap()
        )

        writeSingleFileMetadata(metadataFile, book, "HTML")

        return@withContext book
    }

    private fun String.startsWithHtmlHeadingTag(): Boolean {
        return length >= 3 &&
            this[0] == '<' &&
            this[1].lowercaseChar() == 'h' &&
            this[2] in '1'..'6'
    }

    /** Trims directly on the builder so the resulting String is a single bounded copy. */
    private fun StringBuilder.trimmedToString(): String {
        var start = 0
        while (start < length && this[start].isWhitespace()) start++
        var end = length
        while (end > start && this[end - 1].isWhitespace()) end--
        return substring(start, end)
    }

    /** Copies at most [maxChars] leading characters without materializing the whole builder. */
    private fun StringBuilder.boundedSubstring(maxChars: Int): String =
        substring(0, minOf(maxChars, length))

    /** Trace preview of the builder's leading characters without materializing the whole builder. */
    private fun StringBuilder.tracePreviewFrom(maxChars: Int): String =
        boundedSubstring(maxChars).txtFormatTracePreview() +
            if (length > maxChars) "..." else ""

    /** Writes builder content in bounded chunks so no full-size copy is materialized. */
    private fun StringBuilder.writeChunkedTo(writer: java.io.Writer, chunkChars: Int = 16_384) {
        var offset = 0
        while (offset < length) {
            val end = minOf(offset + chunkChars, length)
            writer.write(subSequence(offset, end).toString())
            offset = end
        }
    }

    private fun generatedHtmlTitle(originalBookNameHint: String): String {
        if (!originalBookNameHint.endsWith(".txt", ignoreCase = true)) return originalBookNameHint

        val innerName = originalBookNameHint.dropLast(4)
        return if (innerName.contains('.') && com.aryan.reader.isCodeOrDataFileName(innerName)) {
            innerName
        } else {
            originalBookNameHint
        }
    }

    private fun extractHtmlTitle(line: String): String? {
        val match = Regex(
            pattern = "<\\s*title\\b[^>]*>(.*?)<\\s*/\\s*title\\s*>",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(line) ?: return null

        return Jsoup.parse(match.groupValues[1]).text().takeIf { it.isNotBlank() }
    }

    private fun extractHtmlAuthor(line: String): String? {
        val metaTag = Regex(
            pattern = "<\\s*meta\\b[^>]*>",
            options = setOf(RegexOption.IGNORE_CASE)
        ).find(line)?.value ?: return null

        val name = Regex(
            pattern = "\\b(?:name|property)\\s*=\\s*['\"]([^'\"]+)['\"]",
            options = setOf(RegexOption.IGNORE_CASE)
        ).find(metaTag)?.groupValues?.get(1) ?: return null

        if (!name.equals("author", ignoreCase = true) && !name.equals("article:author", ignoreCase = true)) {
            return null
        }

        return Regex(
            pattern = "\\bcontent\\s*=\\s*['\"]([^'\"]+)['\"]",
            options = setOf(RegexOption.IGNORE_CASE)
        ).find(metaTag)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    }

    /**
     * Parses [html] once, applies the import safelist on that same DOM, and serialises the result.
     *
     * Memory matters here: a streamed chapter can be millions of characters, so every extra copy of
     * the fragment is megabytes. The previous implementation serialised the parsed body to a String
     * (`body.html()`), re-parsed that String through `Jsoup.clean(...)`, and serialised again — three
     * full-size copies of the chapter plus a second DOM for the same output, which is what made this
     * step OOM on a 256 MB heap (docs/crashlytics-triage.md#141). The two productEzoic probes are
     * logged only, so they read the input String instead of materialising `body.html()`/`body.text()`.
     */
    internal fun sanitizeHtmlFragment(html: String, leadingTitleToDrop: String? = null): String {
        // Jsoup's safelist judges hrefs against a resolved absolute URL, and a body parsed
        // without a base URI resolves nothing, so book-relative links ("chapter.xhtml#note",
        // "../notes.xhtml#fn1") lose their target. Parsing against an in-book directory base
        // lets them resolve to the file scheme, which the safelist accepts.
        val dirtyDocument = Jsoup.parse(html, HTML_IMPORT_BASE_URI)
        val body = dirtyDocument.body()
        removeLeadingDuplicateTitleText(body, leadingTitleToDrop)
        val blockedNodes = body.select("script, style, noscript, template")
        val hasProductEzoicBefore = html.contains("productEzoicAds", ignoreCase = true)
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "sanitize_fragment_before inputChars=${html.length} blockedNodes=${blockedNodes.size} " +
                "productEzoic=$hasProductEzoicBefore"
        )
        blockedNodes.remove()
        retainTextAlignAttributes(body)
        retainTextIndentAttributes(body)
        retainNoteRoleAttributes(body)
        val leakedScriptTextNodesRemoved = removeLeakedScriptTextNodes(body)
        // `Jsoup.clean(body.html(), …)` would parse the body a second time; the Cleaner copies from
        // the document's body, so running it here is the same safelist pass on one DOM.
        val cleanedDocument = Cleaner(htmlSafelist).clean(dirtyDocument)
        restoreImportRelativeUrls(cleanedDocument.body())
        cleanedDocument.outputSettings(htmlOutputSettings)
        val cleaned = cleanedDocument.body().html()
        val hasProductEzoicAfter = cleaned.contains("productEzoicAds", ignoreCase = true)
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "sanitize_fragment_after outputChars=${cleaned.length} blockedTextNodesRemoved=$leakedScriptTextNodesRemoved " +
                "productEzoic=$hasProductEzoicAfter"
        )
        return cleaned
    }

    private fun removeLeadingDuplicateTitleText(root: org.jsoup.nodes.Element, title: String?) {
        val normalizedTitle = title?.normalizeImportedHtmlTitleText()?.takeIf { it.isNotBlank() } ?: return
        for (node in root.childNodes().toList()) {
            if (node is org.jsoup.nodes.TextNode) {
                val normalizedText = node.text().normalizeImportedHtmlTitleText()
                if (normalizedText.isBlank()) {
                    node.remove()
                    continue
                }
                if (normalizedText == normalizedTitle) {
                    Timber.tag(HTML_IMPORT_DEBUG_TAG).d("sanitize_removed_leading_duplicate_title title=$title")
                    node.remove()
                }
            }
            return
        }
    }

    private fun String.normalizeImportedHtmlTitleText(): String {
        return trim().replace(Regex("\\s+"), " ").lowercase()
    }

    private fun removeLeakedScriptTextNodes(root: org.jsoup.nodes.Element): Int {
        var removed = 0
        val stack = ArrayDeque<org.jsoup.nodes.Element>()
        stack.add(root)

        while (stack.isNotEmpty()) {
            val element = stack.removeLast()
            val tagName = element.tagName().lowercase()
            if (tagName in scriptTextPreservingTags) continue

            element.textNodes().toList().forEach { textNode ->
                if (looksLikeLeakedScriptText(textNode.text())) {
                    textNode.remove()
                    removed++
                }
            }
            element.children().forEach { child -> stack.add(child) }
        }

        return removed
    }

    private fun looksLikeLeakedScriptText(text: String): Boolean {
        val normalized = text.trim().lowercase()
        if (normalized.isBlank()) return false

        if (leakedAdScriptMarkers.any { marker -> marker in normalized }) {
            return true
        }

        val signalCount = leakedScriptTextSignals.count { signal -> signal in normalized }
        return normalized.length > 120 &&
            signalCount >= 3 &&
            ("window." in normalized || "document." in normalized || "function" in normalized)
    }

    private data class PlainTextSummary(val text: String, val length: Int)

    private fun String.toPlainTextSummary(maxChars: Int = MAX_SINGLE_FILE_PLAIN_TEXT_CHARS): PlainTextSummary {
        val text = StringBuilder(minOf(length, maxChars))
        var plainLength = 0
        var index = 0
        var inTag = false
        var previousWasWhitespace = true

        fun appendDecoded(char: Char) {
            val output = if (char.isWhitespace()) ' ' else char
            if (output == ' ') {
                if (previousWasWhitespace) return
                previousWasWhitespace = true
            } else {
                previousWasWhitespace = false
            }
            plainLength += 1
            if (text.length < maxChars) {
                text.append(output)
            }
        }

        while (index < length) {
            val char = this[index]
            when {
                inTag -> {
                    if (char == '>') inTag = false
                    index += 1
                }
                char == '<' -> {
                    inTag = true
                    if (startsWithAny(index, "<br", "</p", "</div", "</section", "</article", "</li", "</tr", "</h")) {
                        appendDecoded(' ')
                    }
                    index += 1
                }
                char == '&' -> {
                    val semicolon = indexOf(';', startIndex = index + 1).takeIf { it in (index + 2)..(index + 12) }
                    if (semicolon != null) {
                        appendDecoded(decodeHtmlEntity(substring(index + 1, semicolon)) ?: ' ')
                        index = semicolon + 1
                    } else {
                        appendDecoded(char)
                        index += 1
                    }
                }
                else -> {
                    appendDecoded(char)
                    index += 1
                }
            }
        }

        return PlainTextSummary(text.toString().trim(), plainLength)
    }

    private fun String.startsWithAny(index: Int, vararg prefixes: String): Boolean {
        return prefixes.any { prefix -> regionMatches(index, prefix, 0, prefix.length, ignoreCase = true) }
    }

    private fun decodeHtmlEntity(entity: String): Char? {
        return when {
            entity.equals("amp", ignoreCase = true) -> '&'
            entity.equals("lt", ignoreCase = true) -> '<'
            entity.equals("gt", ignoreCase = true) -> '>'
            entity.equals("quot", ignoreCase = true) -> '"'
            entity.equals("apos", ignoreCase = true) -> '\''
            entity.equals("nbsp", ignoreCase = true) -> ' '
            entity.startsWith("#x", ignoreCase = true) -> entity.drop(2).toIntOrNull(16)?.toChar()
            entity.startsWith("#") -> entity.drop(1).toIntOrNull()?.toChar()
            else -> null
        }
    }

    private suspend fun parseDocx(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        extractionDirOverride: File? = null
    ): EpubBook = importOfficeDocument(
        inputStream, originalBookNameHint, bookId, parseContent, OfficeImportFormat.DOCX,
        extractionDirOverride
    )

    private suspend fun parseDoc(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        extractionDirOverride: File? = null
    ): EpubBook = importOfficeDocument(
        inputStream, originalBookNameHint, bookId, parseContent, OfficeImportFormat.DOC,
        extractionDirOverride
    )

    /**
     * DOCX is a zip of XML (validated as such); DOC is an opaque CFB binary
     * (size-checked only — opening it as a zip would just throw).
     */
    private enum class OfficeImportFormat(val tag: String, val sourceSuffix: String) {
        DOCX("DOCX", ".docx"),
        DOC("DOC", ".doc"),
    }

    private suspend fun importOfficeDocument(
        inputStream: InputStream,
        originalBookNameHint: String,
        bookId: String,
        parseContent: Boolean,
        format: OfficeImportFormat,
        extractionDirOverride: File? = null
    ): EpubBook = withContext(Dispatchers.IO) {
        if (!parseContent) {
            return@withContext EpubBook(
                fileName = originalBookNameHint,
                title = originalBookNameHint.substringBeforeLast("."),
                author = "Unknown",
                language = "en",
                coverImage = null,
                chapters = emptyList(),
                chaptersForPagination = emptyList(),
                images = emptyList(),
                pageList = emptyList(),
                extractionBasePath = "",
                css = emptyMap()
            )
        }

        val extractionDir = extractionDirOverride?.let(ImportedFileCache::prepareDirectory)
            ?: ImportedFileCache.ensureActiveBookDir(context, bookId)
        val metadataFile = metadataFile(extractionDir)

        // Imports from before the shared document outline were one 8 MB "Page N" chunk with no
        // TOC. Their metadata cannot describe the new chapter list, so rebuild it once.
        val layoutMarker = File(extractionDir, OFFICE_CHAPTER_LAYOUT_MARKER)
        if (!layoutMarker.exists()) {
            metadataFile.delete()
        }
        readCachedSingleFileBook(metadataFile, extractionDir, format.tag)?.let { cachedBook ->
            Timber.tag("FileOpenPerf").d("[${format.tag}] Loaded from cache instantly | bookId=$bookId")
            return@withContext cachedBook
        }
        // A private extraction dir is already freshly prepared by the
        // caller; resetting the shared active dir here would delete the
        // chapters of the book a reader currently has open.
        if (extractionDirOverride == null) {
            ImportedFileCache.resetActiveBookDir(context, bookId)
        }

        Timber.tag("FileOpenPerf").d("[${format.tag}] import START | file=$originalBookNameHint")

        val fileTag = format.tag.lowercase()
        val sourceOfficeFile = File(context.cacheDir, "temp_${fileTag}_source_${UUID.randomUUID()}${format.sourceSuffix}")
        try {
            inputStream.use { stream ->
                FileOutputStream(sourceOfficeFile).use { output ->
                    stream.copyTo(output)
                }
            }

            if (format == OfficeImportFormat.DOCX) {
                validateDocxForImport(sourceOfficeFile, originalBookNameHint)
            } else {
                validateDocSizeForImport(sourceOfficeFile, originalBookNameHint)
            }

            // Native office_oxide first, mammoth fallback for DOCX — see DocxHtmlConverter.
            // DOC has no legacy fallback: mammoth cannot parse CFB binaries.
            val htmlContent = if (format == OfficeImportFormat.DOCX) {
                DocxHtmlConverter.convert(sourceOfficeFile, originalBookNameHint)
            } else {
                DocxHtmlConverter.convertDoc(sourceOfficeFile, originalBookNameHint)
            }

            // Word's own heading structure is the chapter list (and TOC source): chunking at 8 MB
            // produced "Page 1..N" chapters and no drawer entries.
            val outline = SharedDocumentOutline.split(htmlContent, MAX_HTML_CHAPTER_CHARS)
            val book = parseHtml(
                inputStream = htmlContent.byteInputStream(),
                originalBookNameHint = originalBookNameHint,
                bookId = bookId,
                parseContent = parseContent,
                extractionDirOverride = extractionDirOverride,
                officeOutline = outline,
            )
            runCatching { layoutMarker.writeText("") }
            return@withContext book
        } finally {
            if (sourceOfficeFile.exists()) {
                sourceOfficeFile.delete()
            }
        }
    }

    /** Size cap only — a DOC is an opaque CFB binary, not a zip of XML. */
    private fun validateDocSizeForImport(sourceDocFile: File, originalBookNameHint: String) {
        if (sourceDocFile.length() > MAX_OFFICE_ARCHIVE_BYTES) {
            Timber.w("DOC file too large for import: file=$originalBookNameHint bytes=${sourceDocFile.length()}")
            throw IllegalStateException("This DOC file is too large to open safely on this device.")
        }
    }

    private fun validateDocxForImport(sourceDocxFile: File, originalBookNameHint: String) {
        val archiveBytes = sourceDocxFile.length()
        if (archiveBytes > MAX_OFFICE_ARCHIVE_BYTES) {
            throw IllegalStateException("This DOCX file is too large to open safely on this device.")
        }

        ZipFile(sourceDocxFile).use { zip ->
            var totalXmlBytes = 0L
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                if (entry.name.endsWith(".xml", ignoreCase = true)) {
                    val entrySize = entry.size
                    if (entrySize > 0) {
                        totalXmlBytes += entrySize
                    }
                    if (totalXmlBytes > MAX_DOCX_XML_BYTES) {
                        Timber.w("DOCX XML payload too large for import: file=$originalBookNameHint xmlBytes=$totalXmlBytes")
                        throw IllegalStateException("This DOCX file is too large to open safely on this device.")
                    }
                }
            }
        }
    }

    private fun writeHtmlChapter(
        extractionDir: File,
        bookId: String,
        pageNum: Int,
        title: String,
        cssStyle: String,
        bodyContent: String,
        /** A heading title for office imports; null keeps the HTML import's "Page N" rule. */
        chapterTitleOverride: String? = null,
        /**
         * Only the first page can repeat the book title as its first node; later office
         * chapters may legitimately be titled the same as the file.
         */
        dropLeadingBookTitle: Boolean = true,
    ): EpubChapter {
        val chapterTitle = chapterTitleOverride
            ?: if (pageNum > 1 || bodyContent.contains("<page-break")) "Page $pageNum" else title
        val fileName = "page_$pageNum.html"
        val file = File(extractionDir, fileName)
        val inputScriptTags = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(bodyContent).count()
        val inputHasProductEzoic = bodyContent.contains("productEzoicAds", ignoreCase = true)
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "html_write_chapter_before_sanitize bookId=$bookId page=$pageNum inputChars=${bodyContent.length} " +
                "scriptTags=$inputScriptTags productEzoic=$inputHasProductEzoic file=${file.absolutePath}"
        )
        val sanitizedBodyContent = sanitizeHtmlFragment(
            bodyContent,
            leadingTitleToDrop = title.takeIf { dropLeadingBookTitle },
        )
        if (bodyContent.contains("<img")) {
            // Lengths only — the src payload may be megabytes of base64.
            val srcLens = Regex("src=\"[^\"]*\"").findAll(bodyContent)
                .map { it.value.length }
                .toList()
            val lastImgOpen = bodyContent.lastIndexOf("<img")
            Timber.tag(DOCX_IMAGE_DEBUG_TAG).d(
                "html_write_chapter_images bookId=$bookId page=$pageNum " +
                    "imgTags=${bodyContent.split("<img", ignoreCase = true).size - 1} " +
                    "srcLens=${srcLens.take(20)}${if (srcLens.size > 20) " +${srcLens.size - 20} more" else ""} " +
                    "truncatedImg=${lastImgOpen > bodyContent.lastIndexOf('>')} " +
                    "bodyChars=${bodyContent.length} outputChars=${sanitizedBodyContent.length}"
            )
        }
        val outputScriptTags = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(sanitizedBodyContent).count()
        val outputHasProductEzoic = sanitizedBodyContent.contains("productEzoicAds", ignoreCase = true)
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "html_write_chapter_after_sanitize bookId=$bookId page=$pageNum outputChars=${sanitizedBodyContent.length} " +
                "scriptTags=$outputScriptTags productEzoic=$outputHasProductEzoic"
        )
        val escapedTitle = title.replace("\"", "&quot;")

        file.bufferedWriter().use { writer ->
            writer.write("<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\">\n<head>\n<title>")
            writer.write(escapedTitle)
            writer.write("</title>\n<style>")
            writer.write(cssStyle)
            writer.write("</style>\n</head>\n<body>\n")
            writer.write(sanitizedBodyContent.trim())
            writer.write("\n</body>\n</html>")
        }

        val plainText = sanitizedBodyContent.toPlainTextSummary()
        val plainTextHasProductEzoic = plainText.text.contains("productEzoicAds", ignoreCase = true)
        Timber.tag(HTML_IMPORT_DEBUG_TAG).d(
            "html_write_chapter_file_written bookId=$bookId page=$pageNum fileBytes=${file.length()} " +
                "plainTextChars=${plainText.text.length} plainTextLength=${plainText.length} " +
                "plainTextProductEzoic=$plainTextHasProductEzoic"
        )

        return EpubChapter(
            chapterId = "${bookId}_$pageNum",
            absPath = fileName,
            title = chapterTitle,
            htmlFilePath = fileName,
            plainTextContent = plainText.text,
            htmlContent = "",
            depth = 0,
            isInToc = true,
            plainTextLength = plainText.length
        )
    }

    private fun java.io.BufferedReader.forEachBoundedLine(
        maxLineChars: Int,
        onLine: (String) -> Unit
    ) {
        val buffer = CharArray(16_384)
        val currentLine = StringBuilder()
        while (true) {
            val read = read(buffer)
            if (read == -1) break

            var start = 0
            var index = 0
            while (index < read) {
                val char = buffer[index]
                val reachesLimit = currentLine.length + (index - start + 1) >= maxLineChars
                if (char == '\n' || reachesLimit) {
                    val count = index - start + if (char == '\n') 0 else 1
                    if (count > 0) {
                        currentLine.append(buffer, start, count)
                    }
                    onLine(currentLine.toString().trimEnd('\r'))
                    currentLine.clear()
                    start = index + 1
                }
                index++
            }

            if (start < read) {
                currentLine.append(buffer, start, read - start)
            }
        }

        if (currentLine.isNotEmpty()) {
            onLine(currentLine.toString().trimEnd('\r'))
        }
    }
}

/**
 * Office imports write `page_N.html` files in outline order, so a TOC row is just (file, anchor).
 * Depth is relative to the shallowest heading present, which keeps an all-`h2` document flat.
 */
internal fun SharedDocumentOutline.Result.toEpubTocEntries(): List<EpubTocEntry> {
    val minLevel = entries.minOfOrNull { it.level } ?: return emptyList()
    return entries.map { entry ->
        EpubTocEntry(
            label = entry.label,
            absolutePath = "page_${entry.chapterIndex + 1}.html",
            fragmentId = entry.anchorId,
            depth = (entry.level - minLevel).coerceAtLeast(0),
        )
    }
}

