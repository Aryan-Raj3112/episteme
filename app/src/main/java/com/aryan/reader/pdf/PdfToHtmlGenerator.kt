package com.aryan.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import com.aryan.reader.shared.pdf.SharedPdfReflowCharBox
import com.aryan.reader.shared.pdf.SharedPdfReflowHtml
import com.aryan.reader.shared.pdf.SharedPdfReflowImageElement
import com.aryan.reader.shared.pdf.SharedPdfReflowPage
import com.aryan.reader.shared.pdf.SharedPdfReflowTextElement
import com.aryan.reader.shared.pdf.buildReaderReflowTextLines
import com.aryan.reader.shared.pdf.isReflowJunkCode
import com.aryan.reader.shared.pdf.isSharedPdfReflowStale
import com.aryan.reader.shared.pdf.sharedPdfReflowElementOrder
import com.aryan.reader.shared.pdf.sharedPdfReflowImagePlan
import com.aryan.reader.shared.pdf.sharedPdfReflowSpanCueResolver
import io.legere.pdfiumandroid.suspend.PdfDocumentKt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File

private const val TAG = "PdfToHtml"

/** pdfium's `FPDF_FONT_ITALIC` bit in `FPDFText_GetFontInfo`'s flags. */
private const val PDFIUM_ITALIC_FLAG = 64

/**
 * How much of the file [PdfToHtmlGenerator.isStale] reads. The header writes the stamp as the first
 * element of `<head>`, so a 4 KB prefix always holds the whole ASCII line.
 */
private const val STALE_CHECK_PREFIX_BYTES = 4 * 1024

object PdfToHtmlGenerator {
    /**
     * Whether [file] was written by an older Text View generator, so it has to be rebuilt before it is
     * opened. Read as a bounded prefix: the stamp is first inside `<head>`.
     */
    fun isStale(file: File, prefixBytes: Int = STALE_CHECK_PREFIX_BYTES): Boolean {
        if (!file.exists()) return true
        val prefix = runCatching {
            file.inputStream().use { stream ->
                val buffer = ByteArray(prefixBytes)
                val read = stream.read(buffer)
                if (read <= 0) "" else String(buffer, 0, read, Charsets.UTF_8)
            }
        }.getOrElse { return true }
        return isSharedPdfReflowStale(prefix)
    }

    suspend fun generateHtmlFile(
        context: Context,
        pdfUri: Uri,
        destFile: File,
        startPage: Int = 1,
        onProgress: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        Timber.tag(TAG).d("generateHtmlFile START | uri=$pdfUri | startPage=$startPage")
        val pfd = context.contentResolver.openFileDescriptor(pdfUri, "r") ?: run {
            Timber.tag(TAG).e("Failed to open ParcelFileDescriptor")
            return@withContext false
        }

        try {
            // Inside the try: a Pdfium load failure has to fail this conversion, not escape it.
            val pdfiumCore = PdfiumCoreProvider.core
            val document = PdfiumEngineProvider.withPdfiumBackground { pdfiumCore.newDocument(pfd) }
            val totalPages = document.getPageCount()
            val repeatingHeadersAndFooters = detectRepeatingHeaderFooter(document, totalPages)
            // Heading levels are relative to the passing's body size, not to whatever happens to be on
            // one page; the sample is the same set of pages the header/footer pass already reads.
            val baseSize = detectDocumentBaseSize(document, totalPages)
            destFile.bufferedWriter().use { writer ->
                writer.write(SharedPdfReflowHtml.buildGlobalHtmlHeader())
                for (pageIndex in (startPage - 1) until totalPages) {
                    if (pageIndex > startPage - 1) writer.write("\n<page-break></page-break>\n")
                    PdfiumEngineProvider.awaitBackgroundPdfiumTurn()
                    writer.write(extractPageHtml(document, pageIndex, repeatingHeadersAndFooters, baseSize))
                    if (pageIndex % 5 == 0 || pageIndex == totalPages - 1) {
                        onProgress((pageIndex + 1).toFloat() / totalPages.toFloat())
                    }
                }
                writer.write(SharedPdfReflowHtml.buildGlobalHtmlFooter())
            }
            PdfiumEngineProvider.withPdfiumBackground { document.close() }
            pfd.close()
            Timber.tag(TAG).d("generateHtmlFile SUCCESS | ${System.currentTimeMillis() - startedAt}ms")
            true
        } catch (error: Exception) {
            Timber.tag(TAG).e(error, "Failed to generate HTML from PDF")
            try { pfd.close() } catch (_: Exception) { }
            false
        }
    }

    private suspend fun extractPageHtml(
        document: PdfDocumentKt,
        pageIndex: Int,
        repeatingHeadersAndFooters: Set<String>,
        documentBaseSize: Float?
    ): String = try {
        PdfiumEngineProvider.withPdfiumBackground {
            document.openPage(pageIndex)?.use { page ->
                page.openTextPage().use { textPage ->
                    val pageNumber = pageIndex + 1
                    val charCount = textPage.textPageCountChars()
                    val pagePointer = getNativePointer(page)
                    val textPagePointer = getNativePointer(textPage)
                    val nativeAvailable = NativePdfiumBridge.ensureLoaded()
                    val images = extractImages(pagePointer, pageIndex, nativeAvailable)

                    if (charCount <= 0) {
                        return@use SharedPdfReflowHtml.buildPageHtml(
                            SharedPdfReflowPage(pageNumber, images),
                            repeatingHeadersAndFooters
                        )
                    }

                    val rawText = textPage.textPageGetText(0, charCount) ?: ""
                    val actualCount = minOf(charCount, rawText.length)
                    val sizes = if (nativeAvailable) {
                        NativePdfiumBridge.getPageFontSizes(textPagePointer, actualCount)
                    } else null
                    val weights = if (nativeAvailable) {
                        NativePdfiumBridge.getPageFontWeights(textPagePointer, actualCount)
                    } else null
                    val flags = if (nativeAvailable) {
                        NativePdfiumBridge.getPageFontFlags(textPagePointer, actualCount)
                    } else null
                    val charBoxes = if (nativeAvailable) {
                        NativePdfiumBridge.getPageCharBoxes(textPagePointer, actualCount)
                    } else null

                    if (sizes == null || weights == null || flags == null) {
                        return@use SharedPdfReflowHtml.buildFallbackPageSection(pageNumber, rawText)
                    }

                    val chars = PageChars(rawText, actualCount, sizes, weights, flags, charBoxes)
                    val page = SharedPdfReflowPage(
                        pageNumber = pageNumber,
                        elements = sharedPdfReflowElementOrder(chars.lines() + images)
                    )

                    SharedPdfReflowHtml.buildPageHtml(
                        page = page,
                        headerFooterStrings = repeatingHeadersAndFooters,
                        documentBaseSize = documentBaseSize,
                        // The emitter knows the document's body size and a raised reference is defined
                        // against it: it asks for the page again with that one extra fact.
                        buildLines = { bodySize ->
                            val images = page.elements.filter { it is SharedPdfReflowImageElement }
                            sharedPdfReflowElementOrder(chars.lines(bodySize) + images)
                        }
                    )
                }
            } ?: SharedPdfReflowHtml.buildEmptyPageSection(pageIndex + 1)
        }
    } catch (error: Throwable) {
        Timber.tag(TAG).w(error, "Error extracting page $pageIndex")
        SharedPdfReflowHtml.buildEmptyPageSection(pageIndex + 1)
    }

    /**
     * One page's characters, and the one way they become lines.
     *
     * Both passes need this — the page as it stands, and the page again once the emitter measures its
     * text edges — and a footnote cue is the only difference between them.
     */
    private class PageChars(
        private val rawText: String,
        private val count: Int,
        private val sizes: FloatArray,
        private val weights: IntArray,
        private val flags: IntArray,
        private val boxes: FloatArray?
    ) {
        private fun textAt(index: Int): String = reflowCharText(rawText, index)
        private fun sizeAt(index: Int): Float = sizes[index]
        private fun topAt(index: Int): Float = SharedPdfReflowCharBox(boxes, index).top
        private fun leftAt(index: Int): Float = SharedPdfReflowCharBox(boxes, index).left

        /**
         * This page's lines.
         *
         * @param bodySize the document's body size once the emitter has it; null resolves the lines as
         * they are, with no footnote cues.
         */
        fun lines(bodySize: Float? = null): List<SharedPdfReflowTextElement> =
            buildReaderReflowTextLines(
                count = count,
                textAt = ::textAt,
                sizeAt = ::sizeAt,
                boldAt = { index -> weights[index] > 600 },
                italicAt = { index -> (flags[index] and PDFIUM_ITALIC_FLAG) != 0 },
                penXAt = ::leftAt,
                glyphTopAt = ::topAt,
                isWrapped = boxes != null,
                glyphRightAt = boxes?.let { boxes ->
                    { index: Int -> SharedPdfReflowCharBox(boxes, index).right }
                },
                spanCueAt = if (bodySize == null || boxes == null) {
                    null
                } else {
                    sharedPdfReflowSpanCueResolver(count, ::textAt, ::sizeAt, ::topAt, ::leftAt, bodySize)
                }
            ).map(::SharedPdfReflowTextElement)
    }

    private fun extractImages(
        pagePointer: Long,
        pageIndex: Int,
        nativeAvailable: Boolean
    ): List<SharedPdfReflowImageElement> {
        if (!nativeAvailable) return emptyList()
        val images = mutableListOf<SharedPdfReflowImageElement>()
        val objectCount = NativePdfiumBridge.getPageObjectCount(pagePointer)
        for (objectIndex in 0 until objectCount) {
            if (NativePdfiumBridge.getPageObjectType(pagePointer, objectIndex) != 3) continue
            val bounds = FloatArray(4)
            if (!NativePdfiumBridge.getPageObjectBoundingBox(pagePointer, objectIndex, bounds)) continue
            val dimensions = IntArray(2)
            val pixels = NativePdfiumBridge.extractImagePixels(pagePointer, objectIndex, dimensions)
            if (pixels == null || dimensions[0] <= 0 || dimensions[1] <= 0) continue
            try {
                val bitmap = Bitmap.createBitmap(
                    pixels,
                    dimensions[0],
                    dimensions[1],
                    Bitmap.Config.ARGB_8888
                )
                val plan = sharedPdfReflowImagePlan(dimensions[0], dimensions[1])
                if (plan == null) {
                    bitmap.recycle()
                    continue
                }
                // Downscaled before encoding, not after: a phone never shows more than a few hundred
                // points and the full-size JPEG is several times the bytes for none of the detail.
                val scaled = if (plan.width != dimensions[0] || plan.height != dimensions[1]) {
                    Bitmap.createScaledBitmap(bitmap, plan.width, plan.height, true)
                } else {
                    bitmap
                }
                val bytes = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, plan.quality, bytes)
                if (scaled !== bitmap) scaled.recycle()
                images += SharedPdfReflowImageElement(
                    base64Data = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP),
                    // The page reserves the raster's own size; only the stored bytes are scaled.
                    width = plan.layoutWidth,
                    height = plan.layoutHeight,
                    // bounds[3] is the image's top in the same smallest-lower-left space as a baseline.
                    orderY = bounds[3]
                )
                bitmap.recycle()
            } catch (_: Exception) {
                Timber.tag(TAG).w("Failed to process image $objectIndex on page $pageIndex")
            }
        }
        return images
    }

    /**
     * Body type size over a sample of pages: the size carrying the most characters, with samples whose
     * type is dominated by an outlier (a title page) left out. Null when native font metrics are
     * unavailable, which keeps the per-page fallback in [SharedPdfReflowHtml.buildPageHtml].
     */
    private suspend fun detectDocumentBaseSize(document: PdfDocumentKt, totalPages: Int): Float? {
        if (totalPages <= 0 || !NativePdfiumBridge.ensureLoaded()) return null
        val step = maxOf(1, totalPages / 8)
        val perPage = HashMap<Int, Int>()
        for (pageIndex in (0 until totalPages).filter { it % step == 0 }.take(8)) {
            PdfiumEngineProvider.awaitBackgroundPdfiumTurn()
            try {
                PdfiumEngineProvider.withPdfiumBackground {
                    document.openPage(pageIndex)?.use { page ->
                        page.openTextPage().use { textPage ->
                            val charCount = textPage.textPageCountChars()
                            if (charCount <= 0) return@use
                            val sizes = NativePdfiumBridge.getPageFontSizes(getNativePointer(textPage), charCount)
                                ?: return@use
                            sizes.forEach { size ->
                                val bucket = kotlin.math.round(size).toInt().coerceAtLeast(1)
                                perPage[bucket] = (perPage[bucket] ?: 0) + 1
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Base-size sampling failed for page $pageIndex")
            }
        }
        if (perPage.isEmpty()) return null
        // Characters per size, weighted by nothing else: each glyph counts once.
        return perPage.maxByOrNull { it.value }?.key?.toFloat()
    }

    /** One character normalised for Text View; an empty string means the character is dropped. */
    private fun reflowCharText(rawText: String, index: Int): String {
        val character = rawText[index]
        return when {
            character.code == 0 || isReflowJunkCode(character.code) -> ""
            character == '\r' || character == '\n' -> character.toString()
            character == '\u00A0' || character == '\u0009' -> " "
            // A soft hyphen is the line-end break opportunity the paragraph joiner reads; turning it
            // into a visible "-" left "co- operation" behind in the reflowed text.
            else -> character.toString()
        }
    }

    private suspend fun detectRepeatingHeaderFooter(
        document: PdfDocumentKt,
        totalPages: Int
    ): Set<String> = withContext(Dispatchers.Default) {
        if (totalPages < 5) return@withContext emptySet()
        val step = maxOf(1, totalPages / 8)
        val sampleLines = mutableListOf<List<String>>()
        for (pageIndex in (0 until totalPages).filter { it % step == 0 }.take(8)) {
            PdfiumEngineProvider.awaitBackgroundPdfiumTurn()
            try {
                PdfiumEngineProvider.withPdfiumBackground {
                    document.openPage(pageIndex)?.use { page ->
                        page.openTextPage().use { textPage ->
                            val charCount = textPage.textPageCountChars()
                            if (charCount > 0) {
                                textPage.textPageGetText(0, charCount)?.let { sampleLines += it.split('\n') }
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Header/footer sampling failed for page $pageIndex")
            }
        }
        SharedPdfReflowHtml.detectRepeatingHeaderFooter(sampleLines)
    }

    private fun getNativePointer(value: Any): Long {
        for (fieldName in listOf("pagePtr", "mNativePage", "page")) {
            try {
                val field = value.javaClass.getDeclaredField(fieldName)
                field.isAccessible = true
                val nestedValue = field.get(value)
                if (nestedValue is Long && nestedValue != 0L) return nestedValue
                if (nestedValue != null && nestedValue !is Long) {
                    val nestedPointer = getNativePointer(nestedValue)
                    if (nestedPointer != 0L) return nestedPointer
                }
            } catch (_: Exception) { }
        }
        return 0L
    }
}
