@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.pdf

import com.aryan.reader.shared.pdfium.c.FPDFBitmap_BGRA
import com.aryan.reader.shared.pdfium.c.FPDFBitmap_Create
import com.aryan.reader.shared.pdfium.c.FPDFBitmap_Destroy
import com.aryan.reader.shared.pdfium.c.FPDFBitmap_GetBuffer
import com.aryan.reader.shared.pdfium.c.FPDFPageObj_GetBounds
import com.aryan.reader.shared.pdfium.c.FPDFPageObj_GetType
import com.aryan.reader.shared.pdfium.c.FPDFPage_CountObjects
import com.aryan.reader.shared.pdfium.c.FPDFPage_GetObject
import com.aryan.reader.shared.pdfium.c.FPDF_RenderPageBitmap
import com.aryan.reader.shared.pdfium.c.FPDFText_CountChars
import com.aryan.reader.shared.pdfium.c.FPDFText_GetCharBox
import com.aryan.reader.shared.pdfium.c.FPDFText_GetFontInfo
import com.aryan.reader.shared.pdfium.c.FPDFText_GetFontSize
import com.aryan.reader.shared.pdfium.c.FPDFText_GetFontWeight
import com.aryan.reader.shared.pdfium.c.FPDFText_GetUnicode
import com.aryan.reader.shared.pdfium.c.FPDF_CloseDocument
import com.aryan.reader.shared.pdfium.c.FPDF_ClosePage
import com.aryan.reader.shared.pdfium.c.FPDF_GetPageCount
import com.aryan.reader.shared.pdfium.c.FPDF_GetPageHeightF
import com.aryan.reader.shared.pdfium.c.FPDF_LoadDocument
import com.aryan.reader.shared.pdfium.c.FPDF_LoadPage
import com.aryan.reader.shared.pdfium.c.FPDF_PAGEOBJ_IMAGE
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreGraphics.CGColorRenderingIntent
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGDataProviderCreateWithCFData
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreate
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import kotlin.math.roundToInt

/**
 * Generates a reflowed HTML version of a PDF, mirroring Android's PdfToHtmlGenerator.
 * Text is extracted with pdfium per-char font metadata and laid out with the shared
 * SharedPdfReflowHtml builder; embedded images are rendered into JPEG data URIs.
 */
internal suspend fun generateIosPdfReflowHtml(
    pdfPath: String,
    destPath: String,
    password: String?,
    onProgress: (Float) -> Unit,
): Boolean {
    if (!pdfPath.endsWith(".pdf", ignoreCase = true)) return false
    return withContext(Dispatchers.Default) {
        // The document handle stays open for the whole generation, but the runtime mutex is
        // re-acquired per step so page rendering can interleave with Text View generation
        // (Android's ReflowWorker runs in the background without freezing the reader).
        val document = IosPdfiumRuntime.mutex.withLock {
            IosPdfiumRuntime.ensureInitialized()
            FPDF_LoadDocument(pdfPath, password)
        } ?: return@withContext false
        try {
            val totalPages = IosPdfiumRuntime.mutex.withLock {
                FPDF_GetPageCount(document).coerceAtLeast(0)
            }
            if (totalPages == 0) return@withContext false

            val headerFooterStrings = IosPdfiumRuntime.mutex.withLock {
                detectIosReflowHeaderFooter(document, totalPages)
            }
            // Same sample as the header/footer pass, so heading levels are relative to the passing.
            val documentBaseSize = IosPdfiumRuntime.mutex.withLock {
                detectIosDocumentBaseSize(document, totalPages)
            }

            val output = StringBuilder()
            output.append(SharedPdfReflowHtml.buildGlobalHtmlHeader())
            for (pageIndex in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                if (pageIndex > 0) output.append("\n<page-break></page-break>\n")
                output.append(
                    IosPdfiumRuntime.mutex.withLock {
                        extractIosReflowPage(document, pageIndex, pageIndex + 1, headerFooterStrings, documentBaseSize)
                    }
                )
                if (pageIndex % 5 == 0 || pageIndex == totalPages - 1) {
                    onProgress((pageIndex + 1).toFloat() / totalPages.toFloat())
                }
            }
            output.append(SharedPdfReflowHtml.buildGlobalHtmlFooter())

            val bytes = output.toString().encodeToByteArray()
            val file = fopen(destPath, "wb") ?: return@withContext false
            val written = try {
                if (bytes.isEmpty()) {
                    0uL
                } else {
                    bytes.usePinned { pinned ->
                        fwrite(pinned.addressOf(0), 1u, bytes.size.toULong(), file)
                    }
                }
            } finally {
                fclose(file)
            }
            written == bytes.size.toULong()
        } finally {
            IosPdfiumRuntime.mutex.withLock {
                FPDF_CloseDocument(document)
            }
        }
    }
}

private fun detectIosReflowHeaderFooter(document: com.aryan.reader.shared.pdfium.c.FPDF_DOCUMENT, totalPages: Int): Set<String> {
    if (totalPages < 5) return emptySet()
    val step = maxOf(1, totalPages / 8)
    val samplePages = (0 until totalPages).filter { it % step == 0 }.take(8)
    val samplePageLines = mutableListOf<List<String>>()
    for (pageIndex in samplePages) {
        val page = FPDF_LoadPage(document, pageIndex) ?: continue
        try {
            val textPage = com.aryan.reader.shared.pdfium.c.FPDFText_LoadPage(page) ?: continue
            try {
                val charCount = FPDFText_CountChars(textPage)
                if (charCount <= 0) continue
                val rawText = buildString {
                    for (index in 0 until charCount) append(FPDFText_GetUnicode(textPage, index).toInt().toChar())
                }
                val lines = rawText.split('\n').map { it.trim() }.filter { it.length > 2 }
                if (lines.isNotEmpty()) samplePageLines.add(lines)
            } finally {
                com.aryan.reader.shared.pdfium.c.FPDFText_ClosePage(textPage)
            }
        } finally {
            FPDF_ClosePage(page)
        }
    }
    return SharedPdfReflowHtml.detectRepeatingHeaderFooter(samplePageLines)
}

/**
 * Body type size over a sample of pages: the size carrying the most glyphs, with samples dominated by an
 * outlier (a title page) left out. Null when no page yields type, which keeps the per-page fallback.
 */
private fun detectIosDocumentBaseSize(
    document: com.aryan.reader.shared.pdfium.c.FPDF_DOCUMENT,
    totalPages: Int,
): Float? {
    if (totalPages <= 0) return null
    val step = maxOf(1, totalPages / 8)
    val weights = HashMap<Int, Int>()
    for (pageIndex in (0 until totalPages).filter { it % step == 0 }.take(8)) {
        val page = FPDF_LoadPage(document, pageIndex) ?: continue
        val textPage = com.aryan.reader.shared.pdfium.c.FPDFText_LoadPage(page)
        if (textPage != null) {
            try {
                val charCount = FPDFText_CountChars(textPage)
                for (index in 0 until charCount) {
                    if (FPDFText_GetUnicode(textPage, index).toInt().toChar().isWhitespace()) continue
                    val size = FPDFText_GetFontSize(textPage, index).toFloat().roundToInt().coerceAtLeast(1)
                    weights[size] = (weights[size] ?: 0) + 1
                }
            } finally {
                com.aryan.reader.shared.pdfium.c.FPDFText_ClosePage(textPage)
            }
        }
        FPDF_ClosePage(page)
    }
    return weights.maxByOrNull { it.value }?.key?.toFloat()
}

private fun extractIosReflowPage(
    document: com.aryan.reader.shared.pdfium.c.FPDF_DOCUMENT,
    pageIndex: Int,
    pageNumber: Int,
    headerFooterStrings: Set<String>,
    documentBaseSize: Float?,
): String {
    val page = FPDF_LoadPage(document, pageIndex)
        ?: return SharedPdfReflowHtml.buildEmptyPageSection(pageNumber)
    try {
        val pageHeight = FPDF_GetPageHeightF(page).coerceAtLeast(1f)
        val imageElements = extractIosReflowImages(page, pageHeight)

        val textPage = com.aryan.reader.shared.pdfium.c.FPDFText_LoadPage(page)
            ?: return SharedPdfReflowHtml.buildPageHtml(
                SharedPdfReflowPage(pageNumber, imageElements),
                headerFooterStrings,
                documentBaseSize,
            )
        try {
            val charCount = FPDFText_CountChars(textPage)
            if (charCount <= 0) {
                return SharedPdfReflowHtml.buildPageHtml(
                    SharedPdfReflowPage(pageNumber, imageElements),
                    headerFooterStrings,
                    documentBaseSize,
                )
            }

            val actualCount = charCount
            if (actualCount == 0) {
                return SharedPdfReflowHtml.buildPageHtml(
                    SharedPdfReflowPage(pageNumber, imageElements),
                    headerFooterStrings,
                    documentBaseSize,
                )
            }

            val texts = Array(actualCount) { index -> reflowCharText(textPage, index) }
            val sizes = FloatArray(actualCount)
            val weights = IntArray(actualCount)
            val italicFlags = IntArray(actualCount)
            // Boxes reach the shared builder as [left, right, bottom, top] in smallest-lower-left space,
            // which is the orientation pdfium reports before this page is flipped through pageHeight.
            val boxes = FloatArray(actualCount * 4) { Float.NaN }
            for (index in 0 until actualCount) {
                sizes[index] = FPDFText_GetFontSize(textPage, index).toFloat()
                weights[index] = FPDFText_GetFontWeight(textPage, index)
                italicFlags[index] = reflowItalicFlag(textPage, index)
                reflowCharBox(textPage, index)?.let { box ->
                    val offset = index * 4
                    // SharedPdfReflowCharBox reads `[left, bottom, right, top]`. Listing image tops are
                    // measured from the page's top edge, so both verticals are flipped through pageHeight
                    // to compare the whole page in one orientation; the flip keeps bottom below top.
                    boxes[offset] = box.left
                    boxes[offset + 1] = pageHeight - box.bottom
                    boxes[offset + 2] = box.right
                    boxes[offset + 3] = pageHeight - box.top
                }
            }

            val chars = IosReflowChars(texts, sizes, weights, italicFlags, boxes)
            val page = SharedPdfReflowPage(
                pageNumber,
                sharedPdfReflowElementOrder(chars.lines() + imageElements)
            )
            // The emitter knows the document's body size and a raised reference is defined against it:
            // it asks for the page again with that one extra fact, as Android does.
            return SharedPdfReflowHtml.buildPageHtml(
                page,
                headerFooterStrings,
                documentBaseSize
            ) { bodySize ->
                sharedPdfReflowElementOrder(chars.lines(bodySize) + imageElements)
            }
        } finally {
            com.aryan.reader.shared.pdfium.c.FPDFText_ClosePage(textPage)
        }
    } catch (_: Throwable) {
        return SharedPdfReflowHtml.buildEmptyPageSection(pageNumber)
    } finally {
        FPDF_ClosePage(page)
    }
}

private class IosReflowChars(
    private val texts: Array<String>,
    private val sizes: FloatArray,
    private val weights: IntArray,
    private val italicFlags: IntArray,
    private val boxes: FloatArray
) {
    private fun textAt(index: Int): String = texts[index]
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
            count = texts.size,
            textAt = ::textAt,
            sizeAt = ::sizeAt,
            boldAt = { index -> weights[index] > 600 },
            italicAt = { index -> (italicFlags[index] and 64) != 0 },
            penXAt = ::leftAt,
            glyphTopAt = ::topAt,
            isWrapped = true,
            glyphRightAt = { index: Int -> SharedPdfReflowCharBox(boxes, index).right },
            spanCueAt = bodySize?.let { size ->
                sharedPdfReflowSpanCueResolver(texts.size, ::textAt, ::sizeAt, ::topAt, ::leftAt, size)
            }
        ).map(::SharedPdfReflowTextElement)
}

private fun reflowItalicFlag(textPage: com.aryan.reader.shared.pdfium.c.FPDF_TEXTPAGE, index: Int): Int {
    return memScoped {
        val flags = alloc<IntVar>()
        val nameBuffer = allocArray<ByteVar>(256)
        FPDFText_GetFontInfo(textPage, index, nameBuffer, 256u, flags.ptr)
        flags.value
    }
}

private data class IosReflowCharBox(
    val left: Float,
    /** pdfium's own lower-left bottom, before any orientation flip. */
    val bottom: Float,
    val right: Float,
    val top: Float,
)

private fun reflowCharBox(
    textPage: com.aryan.reader.shared.pdfium.c.FPDF_TEXTPAGE,
    index: Int,
): IosReflowCharBox? = memScoped {
    val left = alloc<DoubleVar>()
    val right = alloc<DoubleVar>()
    val bottom = alloc<DoubleVar>()
    val top = alloc<DoubleVar>()
    val ok = FPDFText_GetCharBox(textPage, index, left.ptr, right.ptr, bottom.ptr, top.ptr)
    if (ok == 0) return@memScoped null
    IosReflowCharBox(
        left = left.value.toFloat(),
        bottom = bottom.value.toFloat(),
        right = right.value.toFloat(),
        top = top.value.toFloat(),
    )
}

/** One character normalised for Text View; an empty string means the character is dropped. */
private fun reflowCharText(
    textPage: com.aryan.reader.shared.pdfium.c.FPDF_TEXTPAGE,
    index: Int,
): String {
    val character = FPDFText_GetUnicode(textPage, index).toInt().toChar()
    return when {
        character.code == 0 -> ""
        character == '\r' || character == '\n' -> character.toString()
        isReflowJunkCode(character.code) -> ""
        character == '\u00A0' || character == '\u0009' -> " "
        // A soft hyphen stays: it is the line-end break opportunity the paragraph joiner reads.
        else -> character.toString()
    }
}

private fun extractIosReflowImages(
    page: com.aryan.reader.shared.pdfium.c.FPDF_PAGE,
    pageHeight: Float,
): List<SharedPdfReflowImageElement> {
    val objectCount = FPDFPage_CountObjects(page)
    if (objectCount <= 0) return emptyList()

    val images = mutableListOf<SharedPdfReflowImageElement>()
    for (objectIndex in 0 until objectCount) {
        val pageObject = FPDFPage_GetObject(page, objectIndex) ?: continue
        if (FPDFPageObj_GetType(pageObject) != FPDF_PAGEOBJ_IMAGE) continue
        val bounds = reflowObjectBounds(pageObject, pageHeight) ?: continue
        if (bounds.width > 4096 || bounds.height > 4096) continue
        // The same policy Android uses: skip what is too small to be a figure, cap the stored width.
        val plan = sharedPdfReflowImagePlan(bounds.width, bounds.height) ?: continue

        // Rendered straight at the size that will be stored: a pdfium render already resamples, so
        // scaling afterwards would only throw away bytes that were about to be discarded anyway.
        val storageWidth = (bounds.width * minOf(1f, plan.ratio)).roundToInt().coerceAtLeast(1)
        val storageHeight = (bounds.height * minOf(1f, plan.ratio)).roundToInt().coerceAtLeast(1)
        val bitmap = FPDFBitmap_Create(storageWidth, storageHeight, FPDFBitmap_BGRA) ?: continue
        try {
            FPDF_RenderPageBitmap(bitmap, page, bounds.left, bounds.top, storageWidth, storageHeight, 0, 0)
            val buffer = FPDFBitmap_GetBuffer(bitmap) ?: continue
            val bytes = ByteArray(storageWidth * storageHeight * 4)
            if (bytes.isNotEmpty()) {
                bytes.usePinned { pinned ->
                    platform.posix.memcpy(pinned.addressOf(0), buffer, bytes.size.toULong())
                }
            }
            val jpegBase64 = reflowJpegBase64(bytes, storageWidth, storageHeight, plan.quality) ?: continue
            images.add(
                SharedPdfReflowImageElement(
                    base64Data = jpegBase64,
                    // The page reserves the raster's own size; only the stored bytes are scaled.
                    width = plan.layoutWidth,
                    height = plan.layoutHeight,
                    orderY = bounds.top.toFloat(),
                )
            )
        } finally {
            FPDFBitmap_Destroy(bitmap)
        }
    }
    return images
}

private data class IosReflowImageBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

private fun reflowObjectBounds(
    pageObject: com.aryan.reader.shared.pdfium.c.FPDF_PAGEOBJECT,
    pageHeight: Float,
): IosReflowImageBounds? {
    // Returns bounds in render coordinates (top-left origin).
    return memScoped {
        val left = alloc<FloatVar>()
        val bottom = alloc<FloatVar>()
        val right = alloc<FloatVar>()
        val top = alloc<FloatVar>()
        val ok = FPDFPageObj_GetBounds(pageObject, left.ptr, bottom.ptr, right.ptr, top.ptr)
        if (ok == 0) return@memScoped null
        val width = (right.value - left.value).roundToInt()
        val height = (top.value - bottom.value).roundToInt()
        if (width <= 0 || height <= 0) return@memScoped null
        IosReflowImageBounds(
            left = left.value.roundToInt(),
            top = (pageHeight - top.value).roundToInt(),
            width = width,
            height = height,
        )
    }
}

private fun reflowJpegBase64(bgraBytes: ByteArray, width: Int, height: Int, quality: Int): String? {
    if (bgraBytes.isEmpty()) return null
    val uBytes = bgraBytes.toUByteArray()
    val data = uBytes.usePinned { pinned ->
        CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0), uBytes.size.toLong())
    } ?: return null
    val provider = CGDataProviderCreateWithCFData(data) ?: return null
    val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
    val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value or kCGBitmapByteOrder32Little
    val image = CGImageCreate(
        width = width.toULong(),
        height = height.toULong(),
        bitsPerComponent = 8u,
        bitsPerPixel = 32u,
        bytesPerRow = (width * 4).toULong(),
        space = colorSpace,
        bitmapInfo = bitmapInfo,
        provider = provider,
        decode = null,
        shouldInterpolate = true,
        intent = CGColorRenderingIntent.kCGRenderingIntentDefault,
    ) ?: return null
    val uiImage = UIImage.imageWithCGImage(image) ?: return null
    val jpegData = UIImageJPEGRepresentation(uiImage, quality / 100.0) ?: return null
    val length = jpegData.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    if (bytes.isNotEmpty()) {
        bytes.usePinned { pinned ->
            platform.posix.memcpy(pinned.addressOf(0), jpegData.bytes, length.toULong())
        }
    }
    return base64Encode(bytes)
}

private fun base64Encode(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val output = StringBuilder(((bytes.size + 2) / 3) * 4)
    var index = 0
    while (index < bytes.size) {
        val first = bytes[index++].toInt() and 0xFF
        val second = if (index < bytes.size) bytes[index++].toInt() and 0xFF else -1
        val third = if (index < bytes.size) bytes[index++].toInt() and 0xFF else -1
        output.append(alphabet[first shr 2])
        output.append(alphabet[((first and 0x03) shl 4) or ((second.coerceAtLeast(0) and 0xF0) shr 4)])
        output.append(if (second >= 0) alphabet[((second and 0x0F) shl 2) or ((third.coerceAtLeast(0) and 0xC0) shr 6)] else '=')
        output.append(if (third >= 0) alphabet[third and 0x3F] else '=')
    }
    return output.toString()
}
