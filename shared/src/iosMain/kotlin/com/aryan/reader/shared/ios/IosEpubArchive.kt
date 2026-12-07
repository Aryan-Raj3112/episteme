@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.ios

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.compareNatural
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.isComicInfoArchivePath
import com.aryan.reader.shared.parseSharedComicInfoXml
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.docparse.SharedDocxDocumentParser
import com.aryan.reader.shared.docparse.SharedFb2DocumentParser
import com.aryan.reader.shared.docparse.SharedMarkdownConverter
import com.aryan.reader.shared.docparse.SharedOdtDocumentParser
import com.aryan.reader.shared.docparse.SharedDocumentOutline
import com.aryan.reader.shared.docparse.SharedOfficeHtmlLinks
import com.aryan.reader.shared.office.SharedOfficeOxide
import com.aryan.reader.shared.sharedDocumentMetadataArchivePath
import com.aryan.reader.shared.mobi.MOBI_ENCRYPTION_NONE
import com.aryan.reader.shared.mobi.MOBI_SUCCESS
import com.aryan.reader.shared.mobi.MOBIFiletype
import com.aryan.reader.shared.mobi.mobi_free
import com.aryan.reader.shared.mobi.mobi_free_rawml
import com.aryan.reader.shared.mobi.mobi_decode_exthstring
import com.aryan.reader.shared.mobi.mobi_decode_exthvalue
import com.aryan.reader.shared.mobi.mobi_init
import com.aryan.reader.shared.mobi.mobi_init_rawml
import com.aryan.reader.shared.mobi.mobi_load_file
import com.aryan.reader.shared.mobi.mobi_parse_rawml_opt
import com.aryan.reader.shared.mobi.mobi_meta_get_author
import com.aryan.reader.shared.mobi.mobi_meta_get_title
import com.aryan.reader.shared.mobi.reader_mobi_flow_type
import com.aryan.reader.shared.mobi.reader_mobi_cover_size
import com.aryan.reader.shared.mobi.reader_mobi_copy_cover
import com.aryan.reader.shared.mobi.reader_mobi_toc_count
import com.aryan.reader.shared.mobi.reader_mobi_toc_entry
import com.aryan.reader.shared.libarchive.ARCHIVE_EOF
import com.aryan.reader.shared.libarchive.ARCHIVE_OK
import cnames.structs.archive
import com.aryan.reader.shared.libarchive.archive_entry_pathname_utf8
import com.aryan.reader.shared.libarchive.archive_entry_size
import com.aryan.reader.shared.libarchive.archive_error_string
import com.aryan.reader.shared.libarchive.archive_read_data
import com.aryan.reader.shared.libarchive.archive_read_free
import com.aryan.reader.shared.libarchive.archive_read_new
import com.aryan.reader.shared.libarchive.archive_read_next_header
import com.aryan.reader.shared.libarchive.archive_read_open_filename
import com.aryan.reader.shared.libarchive.archive_read_support_filter_all
import com.aryan.reader.shared.libarchive.archive_read_support_format_7zip
import com.aryan.reader.shared.libarchive.archive_read_support_format_all
import com.aryan.reader.shared.libarchive.archive_read_support_format_rar
import com.aryan.reader.shared.libarchive.archive_read_support_format_rar5
import com.aryan.reader.shared.libarchive.archive_entry_free
import com.aryan.reader.shared.libarchive.archive_entry_new
import com.aryan.reader.shared.libarchive.archive_entry_set_filetype
import com.aryan.reader.shared.libarchive.archive_entry_set_pathname
import com.aryan.reader.shared.libarchive.archive_entry_set_perm
import com.aryan.reader.shared.libarchive.archive_entry_set_size
import com.aryan.reader.shared.libarchive.archive_write_close
import com.aryan.reader.shared.libarchive.archive_write_data
import com.aryan.reader.shared.libarchive.archive_write_free
import com.aryan.reader.shared.libarchive.archive_write_header
import com.aryan.reader.shared.libarchive.archive_write_new
import com.aryan.reader.shared.libarchive.archive_write_open_filename
import com.aryan.reader.shared.libarchive.archive_write_set_format_zip
import com.aryan.reader.shared.libarchive.archive_write_zip_set_compression_deflate
import com.aryan.reader.shared.libarchive.archive_write_zip_set_compression_store
import cnames.structs.archive_entry
import com.aryan.reader.shared.reader.SharedBookLoadCache
import com.aryan.reader.shared.reader.SharedBookLoadCacheKey
import com.aryan.reader.shared.reader.SharedEpubArchive
import com.aryan.reader.shared.reader.defaultSharedEpubPageCacheStorage
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import com.aryan.reader.shared.reader.SharedEpubPackageLoader
import com.aryan.reader.shared.reader.SharedEpubTocEntry
import com.aryan.reader.shared.reader.SharedLruMemoryCache
import com.aryan.reader.shared.reader.mobileOpfSeriesCollectionIds
import com.aryan.reader.shared.reader.mobileOpfUniqueMetaId
import com.aryan.reader.shared.reader.parseMobileOpfMetaElementRanges
import com.aryan.reader.shared.reader.parseMobileOpfMetaElements
import com.aryan.reader.shared.reader.resolveMobileEpubSeries
import com.aryan.reader.shared.reader.sharedEpubOpenTrace
import com.aryan.reader.shared.reader.sharedEpubOpenTraceElapsedMs
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMark
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMs
import com.aryan.reader.shared.reader.SharedMobiTocPoint
import com.aryan.reader.shared.reader.SharedTextDecoding
import com.aryan.reader.shared.reader.rewriteMobiResourceReferences
import com.aryan.reader.shared.reader.splitMobiHtml
import com.aryan.reader.shared.reader.readComicTarEntries
import com.aryan.reader.shared.opds.SharedOpdsStreamUri
import com.aryan.reader.shared.opds.SharedOpdsStreamRequest
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.cinterop.UIntVar
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import kotlin.math.roundToLong
import com.aryan.reader.shared.libarchive.AE_IFREG
import platform.posix.memcpy
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.free
import platform.zlib.MAX_WBITS
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.crc32
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

internal const val IOS_MOBI_LOG_TAG = "ReaderMobiIOS"

internal inline fun iosMobiLog(message: () -> String) {
    val value = message()
    IosDiagnosticLogStore.record(IOS_MOBI_LOG_TAG, value)
    println("[$IOS_MOBI_LOG_TAG] $value")
}

internal const val IOS_EPUB_LOAD_LOG_TAG = "ReaderIosEpub"

internal inline fun iosEpubLoadLog(message: () -> String) {
    val value = message()
    IosDiagnosticLogStore.record(IOS_EPUB_LOAD_LOG_TAG, value)
    println("[$IOS_EPUB_LOAD_LOG_TAG] $value")
}

internal data class IosBookPresentation(
    val title: String? = null,
    val author: String? = null,
    val coverBytes: ByteArray? = null,
    val seriesName: String? = null,
    val seriesIndex: Double? = null,
    val description: String? = null,
)

internal data class IosEpubMetadataWriteResult(
    val title: String?,
    val author: String?,
    val description: String?,
    val seriesName: String?,
    val seriesIndex: Double?,
    val coverBytes: ByteArray?,
)

internal fun rewriteIosEpubMetadata(
    sourcePath: String,
    destinationPath: String,
    title: String?,
    author: String?,
    description: String?,
    seriesName: String?,
    seriesIndex: Double?,
    coverPath: String?,
    restoreCoverFromPath: String? = null,
): IosEpubMetadataWriteResult {
    val archive = IosZipEpubArchive(sourcePath)
    val opfPath = archive.findIosOpfPath()
        ?: error("EPUB package document was not found.")
    val originalOpf = archive.readText(opfPath)
        ?: error("EPUB package document entry is missing.")
    val restoredCover = restoreCoverFromPath?.takeIf(String::isNotBlank)?.readIosEpubCover()
    val coverBytes = coverPath?.takeIf(String::isNotBlank)?.readIosFileBytes()
        ?: restoredCover?.first
    val coverExtension = coverPath?.substringAfterLast('.', "")?.lowercase()
        ?: restoredCover?.second
    if (coverBytes != null) {
        require(coverBytes.isNotEmpty()) { "EPUB cover image is empty." }
        require(coverExtension in IosSupportedCoverExtensions) {
            "Choose a JPG, PNG, GIF, WebP, or BMP cover image."
        }
    }
    val existingCoverPath = originalOpf.findIosEpubCoverPath(opfPath)
    val outputCoverPath = if (coverBytes != null) {
        existingCoverPath?.takeIf {
            it.substringAfterLast('.', "").lowercase() in IosSupportedCoverExtensions
        } ?: opfPath.substringBeforeLast('/', "")
            .let { base -> listOf(base, "Images", "cover.$coverExtension").filter(String::isNotBlank).joinToString("/") }
    } else {
        null
    }
    val opfParent = opfPath.substringBeforeLast('/', "")
    val coverHref = outputCoverPath?.let {
        if (opfParent.isBlank()) it else it.removePrefix("$opfParent/")
    }
    val rewrittenOpf = originalOpf.rewriteIosOpfMetadata(
        title = title,
        author = author,
        description = description,
        seriesName = seriesName,
        seriesIndex = seriesIndex,
        coverHref = coverHref,
    )
    val replacements = buildMap {
        put(opfPath, rewrittenOpf.encodeToByteArray())
        if (outputCoverPath != null && coverBytes != null) put(outputCoverPath, coverBytes)
    }
    val removedPaths = outputCoverPath?.let(::setOf).orEmpty()
    writeIosZipArchive(
        destinationPath = destinationPath,
        orderedEntries = buildList {
            if ("mimetype" in archive.entryPaths) add("mimetype")
            addAll(archive.entryPaths.filterNot { it == "mimetype" || it in removedPaths })
            addAll(replacements.keys)
        }.distinct(),
        bytesForPath = { path -> replacements[path] ?: archive.readBytes(path) },
    )
    val rewritten = IosZipEpubArchive(destinationPath)
    val verifiedOpf = rewritten.readText(opfPath)
        ?: error("Rewritten EPUB failed metadata validation.")
    val verifiedCoverPath = verifiedOpf.findIosEpubCoverPath(opfPath)
    val verifiedSeries = resolveMobileEpubSeries(parseMobileOpfMetaElements(verifiedOpf))
    return IosEpubMetadataWriteResult(
        title = verifiedOpf.iosXmlElementText("title"),
        author = verifiedOpf.iosXmlElementText("creator"),
        description = verifiedOpf.iosXmlElementText("description"),
        seriesName = verifiedSeries?.name,
        seriesIndex = verifiedSeries?.index,
        coverBytes = verifiedCoverPath?.let(rewritten::readBytes),
    )
}

private fun String.readIosEpubCover(): Pair<ByteArray, String>? {
    val archive = IosZipEpubArchive(this)
    val opfPath = archive.findIosOpfPath() ?: return null
    val opf = archive.readText(opfPath) ?: return null
    val coverPath = opf.findIosEpubCoverPath(opfPath) ?: return null
    val extension = coverPath.substringAfterLast('.', "").lowercase()
        .takeIf { it in IosSupportedCoverExtensions } ?: return null
    return (archive.readBytes(coverPath) ?: return null) to extension
}

internal fun extractIosBookPresentation(book: BookItem): IosBookPresentation = runCatching {
    when (book.type) {
        FileType.EPUB -> extractIosEpubPresentation(book)
        FileType.MOBI -> extractIosMobiPresentation(book)
        FileType.PDF -> extractIosPdfPresentation(book)
        FileType.DOCX,
        FileType.PPTX,
        FileType.ODT -> extractIosZipDocumentPresentation(
            book,
            requireNotNull(sharedDocumentMetadataArchivePath(book.type)),
        )
        FileType.FODT -> extractIosFlatDocumentPresentation(book)
        FileType.FB2 -> extractIosFb2Presentation(book)
        FileType.CBZ -> {
            val archive = openIosZipArchive(book.path) ?: return@runCatching IosBookPresentation()
            // Android parity: the ComicInfo sidecar supplies text metadata while
            // the cover stays the first naturally-sorted page image, so a
            // missing/short sidecar still yields a covered book.
            val comicInfo = archive.entryPaths
                .firstOrNull(::isComicInfoArchivePath)
                ?.let(archive::readText)
                ?.let(::parseSharedComicInfoXml)
            val firstImage = archive.entryPaths
                .filter { it.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp") }
                .sortedWith(::compareNatural)
                .firstOrNull()
            IosBookPresentation(
                title = comicInfo?.title,
                author = comicInfo?.author,
                description = comicInfo?.description,
                seriesName = comicInfo?.seriesName,
                seriesIndex = comicInfo?.seriesIndex,
                coverBytes = firstImage?.let(archive::readBytes),
            )
        }
        FileType.CBR,
        FileType.CB7,
        FileType.CBT -> extractIosLibarchiveComicPresentation(book)
        else -> IosBookPresentation()
    }
}.getOrElse { throwable ->
    println("[ReaderLibraryIOS] Presentation extraction failed id=${book.id} type=${book.type} message=${throwable.message}")
    IosBookPresentation()
}

/**
 * ComicInfo + first-page cover for the libarchive-backed comic archives.
 *
 * The cover matters even though this pass is about metadata: the library's
 * pending-extraction gate keys on a missing cover, so returning metadata only
 * would leave every sidecar-less CBR/CB7/CBT permanently pending and re-scan it
 * on every launch. Two header-only passes are cheaper than decoding every page:
 * one scan collects the sidecar and page names, one reopens to read the single
 * naturally-first page.
 */
private fun extractIosLibarchiveComicPresentation(book: BookItem): IosBookPresentation {
    val contents = withResolvedIosBookPath(book.path) { path -> scanIosComicArchive(path) }
        ?: return IosBookPresentation()
    val metadata = contents.comicInfoXml?.let(::parseSharedComicInfoXml)
    val coverBytes = contents.firstImagePath?.let { target ->
        withResolvedIosBookPath(book.path) { path -> readIosComicArchiveEntry(path, target) }
    }
    return IosBookPresentation(
        title = metadata?.title,
        author = metadata?.author,
        description = metadata?.description,
        seriesName = metadata?.seriesName,
        seriesIndex = metadata?.seriesIndex,
        coverBytes = coverBytes,
    )
}

private data class IosComicArchiveContents(
    val comicInfoXml: String?,
    val firstImagePath: String?,
)

private fun scanIosComicArchive(path: String): IosComicArchiveContents? {
    val archive = archive_read_new() ?: return null
    try {
        archive_read_support_filter_all(archive)
        archive_read_support_format_all(archive)
        if (archive_read_open_filename(archive, path, 64uL * 1024uL) != ARCHIVE_OK) return null
        var comicInfoXml: String? = null
        val imagePaths = mutableListOf<String>()
        memScoped {
            val entry = alloc<CPointerVar<archive_entry>>()
            while (true) {
                val result = archive_read_next_header(archive, entry.ptr)
                if (result == ARCHIVE_EOF) break
                if (result != ARCHIVE_OK) break
                val current = entry.value ?: continue
                val entryPath = archive_entry_pathname_utf8(current)?.toKString().orEmpty()
                val entrySize = archive_entry_size(current)
                if (isComicInfoArchivePath(entryPath)) {
                    if (comicInfoXml == null && entrySize in 1..IosMaximumComicInfoBytes) {
                        comicInfoXml = readIosComicArchiveEntryBytes(
                            archive,
                            entrySize,
                            IosMaximumComicInfoBytes,
                        )?.decodeToString()
                    }
                    continue
                }
                if (entryPath.isIosComicImagePath() && entrySize > 0L) imagePaths += entryPath
            }
        }
        val firstImagePath = imagePaths.minWithOrNull(Comparator { a, b -> compareNatural(a, b) })
        return IosComicArchiveContents(comicInfoXml, firstImagePath)
    } finally {
        archive_read_free(archive)
    }
}

private fun readIosComicArchiveEntry(path: String, targetPath: String): ByteArray? {
    val archive = archive_read_new() ?: return null
    var bytes: ByteArray? = null
    try {
        archive_read_support_filter_all(archive)
        archive_read_support_format_all(archive)
        if (archive_read_open_filename(archive, path, 64uL * 1024uL) != ARCHIVE_OK) return null
        memScoped {
            val entry = alloc<CPointerVar<archive_entry>>()
            while (true) {
                val result = archive_read_next_header(archive, entry.ptr)
                if (result == ARCHIVE_EOF) break
                if (result != ARCHIVE_OK) break
                val current = entry.value ?: continue
                val entryPath = archive_entry_pathname_utf8(current)?.toKString().orEmpty()
                if (entryPath != targetPath) continue
                bytes = readIosComicArchiveEntryBytes(
                    archive,
                    archive_entry_size(current),
                    IosMaximumComicImageBytes,
                )
                break
            }
        }
    } finally {
        archive_read_free(archive)
    }
    return bytes
}

private fun readIosComicArchiveEntryBytes(
    archive: CPointer<archive>,
    entrySize: Long,
    maxBytes: Long,
): ByteArray? {
    if (entrySize <= 0L || entrySize > maxBytes) return null
    val bytes = ByteArray(entrySize.toInt())
    var offset = 0
    var failed = false
    bytes.usePinned { pinned ->
        while (offset < bytes.size) {
            val read = archive_read_data(
                archive,
                pinned.addressOf(offset),
                (bytes.size - offset).convert(),
            )
            if (read < 0L) {
                failed = true
                break
            }
            if (read == 0L) break
            offset += read.toInt()
        }
    }
    if (failed || offset == 0) return null
    return bytes.copyOf(offset)
}

private fun extractIosEpubPresentation(book: BookItem): IosBookPresentation {
    val archive = openIosZipArchive(book.path) ?: return IosBookPresentation()
    val container = archive.readText("META-INF/container.xml").orEmpty()
    val opfPath = Regex("""<rootfile\b[^>]*\bfull-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(container)?.groupValues?.getOrNull(1)
        ?: archive.entryPaths.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
        ?: return IosBookPresentation()
    val opf = archive.readText(opfPath).orEmpty()
    val title = opf.iosXmlElementText("title")
    val author = opf.iosXmlElementText("creator")
    val coverId = Regex(
        """<meta\b[^>]*\bname\s*=\s*["']cover["'][^>]*\bcontent\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    ).find(opf)?.groupValues?.getOrNull(1)
    val itemTags = Regex("""<item\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(opf).map { it.value }.toList()
    val coverItem = itemTags.firstOrNull { tag ->
        Regex("""\bproperties\s*=\s*["'][^"']*\bcover-image\b[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(tag)
    } ?: coverId?.let { id ->
        itemTags.firstOrNull { tag ->
            tag.iosXmlAttribute("id")?.equals(id, ignoreCase = true) == true
        }
    }
    val coverPath = coverItem?.iosXmlAttribute("href")?.let { href ->
        val parent = opfPath.substringBeforeLast('/', "")
        (if (parent.isBlank()) href else "$parent/$href").normalizeIosZipPathSegments()
    }
    val series = resolveMobileEpubSeries(parseMobileOpfMetaElements(opf))
    return IosBookPresentation(
        title = title,
        author = author,
        coverBytes = coverPath?.let(archive::readBytes),
        seriesName = series?.name,
        seriesIndex = series?.index,
    )
}

private fun extractIosMobiPresentation(book: BookItem): IosBookPresentation {
    return withResolvedIosBookPath(book.path) { path ->
        extractIosMobiPresentationAtPath(book, path)
    } ?: IosBookPresentation()
}

private fun extractIosMobiPresentationAtPath(book: BookItem, path: String): IosBookPresentation {
    val file = fopen(path, "rb") ?: return IosBookPresentation()
    val mobi = mobi_init() ?: run {
        fclose(file)
        return IosBookPresentation()
    }
    try {
        if (mobi_load_file(mobi, file) != MOBI_SUCCESS) return IosBookPresentation()
        fun ownedText(value: kotlinx.cinterop.CPointer<ByteVar>?): String? {
            if (value == null) return null
            return try {
                value.toKString().trim().takeIf(String::isNotBlank)
            } finally {
                free(value)
            }
        }
        val coverSize = reader_mobi_cover_size(mobi).toInt()
        val cover = if (coverSize > 0) {
            ByteArray(coverSize).also { bytes ->
                val copied = bytes.usePinned { pinned ->
                    reader_mobi_copy_cover(mobi, pinned.addressOf(0).reinterpret(), coverSize.convert())
                }
                if (copied.toInt() != coverSize) return@also
            }
        } else {
            null
        }
        // Calibre Kindle formats carry series in EXTH records 508/509 (same
        // byte-level contract Android's EmbeddedEbookMetadataExtractor reads).
        val exthRecords = generateSequence(mobi.pointed.eh) { it.pointed.next }.map { it.pointed }
        fun exthString(tag: UInt): String? = exthRecords
            .firstOrNull { it.tag == tag }
            ?.takeIf { it.size > 0u && it.data != null }
            ?.let { header -> ownedText(mobi_decode_exthstring(mobi, header.data!!.reinterpret(), header.size.convert())) }
        fun exthValue(tag: UInt): Double? = exthRecords
            .firstOrNull { it.tag == tag }
            ?.takeIf { it.size >= 4u && it.data != null }
            ?.let { header -> mobi_decode_exthvalue(header.data!!.reinterpret(), header.size.convert()).toDouble() }
        return IosBookPresentation(
            title = ownedText(mobi_meta_get_title(mobi)),
            author = ownedText(mobi_meta_get_author(mobi)),
            coverBytes = cover,
            seriesName = exthString(508u),
            seriesIndex = exthValue(509u),
        )
    } finally {
        fclose(file)
        mobi_free(mobi)
    }
}

private fun String.iosXmlElementText(localName: String): String? =
    Regex(
        """<(?:[\w.-]+:)?$localName\b[^>]*>([\s\S]*?)</(?:[\w.-]+:)?$localName\s*>""",
        RegexOption.IGNORE_CASE,
    ).find(this)?.groupValues?.getOrNull(1)
        ?.replace(Regex("""<[^>]+>"""), " ")
        ?.decodeIosXmlEntities()
        ?.replace(Regex("""\s+"""), " ")
        ?.trim()
        ?.takeIf(String::isNotBlank)

private fun String.iosXmlAttribute(name: String): String? =
    Regex("""\b$name\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(this)?.groupValues?.getOrNull(1)

private fun String.normalizeIosZipPathSegments(): String {
    val output = mutableListOf<String>()
    replace('\\', '/').split('/').forEach { segment ->
        when (segment) {
            "", "." -> Unit
            ".." -> if (output.isNotEmpty()) output.removeAt(output.lastIndex)
            else -> output += segment
        }
    }
    return output.joinToString("/")
}

internal fun loadIosEpubBook(book: BookItem): SharedEpubBook {
    val startedAt = currentTimestamp()
    val traceMark = sharedEpubOpenTraceMark()
    iosEpubLoadLog { "Load started id=${book.id} type=${book.type} name=${book.displayName} path=${book.path ?: "<null>"}" }
    sharedEpubOpenTrace { "iosLoad start id=${book.id} type=${book.type}" }
    // PPTX chapters embed slide images as HTML data URIs. Keeping those chapters in the
    // cross-book memory/disk cache duplicates the already-large base64 payload and can retain
    // an entire image-heavy deck after the reader closes it. Reparse PPTX on demand; the
    // streaming loader keeps only one slide's decoded bytes alive while doing so.
    val cacheKey = book.iosBookLoadCacheKey().takeUnless { book.type == FileType.PPTX }
    if (book.type == FileType.EPUB) {
        // Store the stable ref (not a scope-dead resolved path) so the lazy
        // reopen in archivePathFor can re-acquire scope. Mirrors Android, where
        // the stored content:// URI is itself the grant.
        book.path?.takeIf { it.isNotBlank() }?.let { stablePath ->
            IosEpubResourceStore.register(book.id, stablePath)
        }
    }
    if (cacheKey != null) {
        val memoryMark = sharedEpubOpenTraceMark()
        iosBookLoadMemoryGet(cacheKey.cacheId)?.let { cached ->
            sharedEpubOpenTrace { "iosLoad memoryCacheHit cacheId=${cacheKey.cacheId} ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(memoryMark))} totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(traceMark))}" }
            iosEpubLoadLog { "Load memory cache hit cacheId=${cacheKey.cacheId} elapsed=${currentTimestamp() - startedAt}ms" }
            return cached
        }
        val diskMark = sharedEpubOpenTraceMark()
        iosBookLoadDiskCache.load(cacheKey)?.let { cached ->
            sharedEpubOpenTrace { "iosLoad diskCacheHit cacheId=${cacheKey.cacheId} diskReadDecodeMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(diskMark))} totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(traceMark))}" }
            iosBookLoadMemoryPut(cacheKey.cacheId, cached)
            iosEpubLoadLog { "Load disk cache hit cacheId=${cacheKey.cacheId} elapsed=${currentTimestamp() - startedAt}ms" }
            return cached
        }
        sharedEpubOpenTrace { "iosLoad cacheMiss memoryMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(memoryMark))} diskMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(diskMark))}" }
    }
    if (book.type == FileType.CBZ) {
        return loadIosCbzBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type == FileType.CBT) {
        return loadIosCbtBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type == FileType.CBR || book.type == FileType.CB7) {
        return loadIosLibarchiveComicBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type == FileType.MOBI) {
        iosMobiLog { "Routing book to MOBI loader id=${book.id} file=${book.displayName}" }
        return loadIosMobiBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type == FileType.DOC) {
        return loadIosDocBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type in IOS_ZIP_DOCUMENT_READER_TYPES) {
        return loadIosZipDocumentBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    if (book.type in IOS_SINGLE_DOCUMENT_READER_TYPES) {
        return loadIosSingleDocumentBook(book).also { book.iosBookLoadCacheSave(cacheKey, it) }
    }
    val archive = openIosZipArchive(book.path)
        ?: error("EPUB path is unavailable")
    // The ZIP index is already in memory; parse container.xml/OPF now so the
    // package loader does not repeat it after the archive hand-off.
    val preparedPackage = runCatching { SharedEpubPackageLoader.prepare(archive) }.getOrNull()
    // Register under the stable stored path (ref for linked folders) so later
    // borrows resolve through scope rather than a dead absolute path.
    IosEpubResourceStore.register(book.id, book.path ?: "<null>", archive)
    iosEpubLoadLog { "Archive opened entries=${archive.entryPaths.size} elapsed=${currentTimestamp() - startedAt}ms" }
    val loadMark = sharedEpubOpenTraceMark()
    val loaded = if (preparedPackage == null) {
        SharedEpubPackageLoader.load(
            archive = archive,
            sourceId = book.id,
            fileName = book.displayName.ifBlank { (book.path ?: "").substringAfterLast('/') },
        )
    } else {
        SharedEpubPackageLoader.loadPrepared(
            archive = archive,
            sourceId = book.id,
            fileName = book.displayName.ifBlank { (book.path ?: "").substringAfterLast('/') },
            preparedPackage = preparedPackage,
        )
    }
    val parseMs = sharedEpubOpenTraceElapsedMs(loadMark)
    sharedEpubOpenTrace { "iosLoad packageLoaderDone ms=${sharedEpubOpenTraceMs(parseMs)} totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(traceMark))}" }
    iosEpubLoadLog { "Load finished chapters=${loaded.chapters.size} elapsed=${currentTimestamp() - startedAt}ms" }
    val saveMark = sharedEpubOpenTraceMark()
    book.iosBookLoadCacheSave(cacheKey, loaded)
    sharedEpubOpenTrace { "iosLoad cacheEnqueued ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(saveMark))} totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(traceMark))}" }
    return loaded
}

private val iosBookLoadMemoryCache = SharedLruMemoryCache<String, SharedEpubBook>(maxEntries = 6)
private val iosBookLoadDiskCache = SharedBookLoadCache()
private val iosBookLoadLock = NSLock()
private val iosBookLoadCacheWriteLock = NSLock()
private val iosBookLoadCacheWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private var iosBookLoadCacheWriteGeneration = 0L

private fun BookItem.iosBookLoadCacheKey(): SharedBookLoadCacheKey? {
    // Scope must be held across resolve+stat; the short resolver alone dies on
    // device before attributesOfItemAtPath runs. Stable canonical path is the
    // stored ref for linked folders (container-independent, Android parity).
    val resolved = withResolvedIosBookPath(path) { it } ?: return null
    val attributes = withResolvedIosBookPath(path) {
        NSFileManager.defaultManager.attributesOfItemAtPath(it, error = null)
    } ?: return null
    val length = (attributes[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
    if (length <= 0L) return null
    val lastModified = ((attributes[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970 ?: 0.0)
        .let { (it * 1000.0).roundToLong() }
    return SharedBookLoadCacheKey(
        canonicalPath = path ?: resolved,
        type = type,
        length = length,
        lastModified = lastModified,
        sourceId = id
    )
}

private fun BookItem.iosBookLoadCacheSave(key: SharedBookLoadCacheKey?, book: SharedEpubBook) {
    if (key == null) return
    // The in-memory entry is what subsequent opens in this session hit. Encoding and
    // writing the 1-3 MB protobuf record must not sit on the first-page path, so the
    // disk write runs on a serialized background scope. Taking the write lock around
    // the memory put makes a concurrent clear() unable to retain this book.
    iosBookLoadCacheWriteLock.lock()
    try {
        val generation = iosBookLoadCacheWriteGeneration
        iosBookLoadMemoryPut(key.cacheId, book)
        iosBookLoadCacheWriteScope.launch {
            iosBookLoadCacheWriteLock.lock()
            try {
                if (generation != iosBookLoadCacheWriteGeneration) return@launch
                runCatching { iosBookLoadDiskCache.save(key, book) }
            } finally {
                iosBookLoadCacheWriteLock.unlock()
            }
        }
    } finally {
        iosBookLoadCacheWriteLock.unlock()
    }
}

private fun iosBookLoadMemoryGet(cacheId: String): SharedEpubBook? {
    iosBookLoadLock.lock()
    try {
        return iosBookLoadMemoryCache[cacheId]
    } finally {
        iosBookLoadLock.unlock()
    }
}

private fun iosBookLoadMemoryPut(cacheId: String, book: SharedEpubBook) {
    iosBookLoadLock.lock()
    try {
        iosBookLoadMemoryCache[cacheId] = book
    } finally {
        iosBookLoadLock.unlock()
    }
}

/**
 * Wipes every generated book cache on iOS (Android `clearBookCache` parity):
 * the EPUB load memory + disk caches and the paginated pagination disk cache
 * (all books, all configs). Per-screen in-memory pagination caches die with
 * their reader; reopening a book reprocesses it from the source file.
 */
internal fun clearIosBookCaches() {
    iosBookLoadCacheWriteLock.lock()
    try {
        // Bump the generation before clearing so queued writes cannot repopulate
        // the cache after a delete/clear.
        iosBookLoadCacheWriteGeneration++
        iosBookLoadLock.lock()
        try {
            iosBookLoadMemoryCache.clear()
        } finally {
            iosBookLoadLock.unlock()
        }
        runCatching { iosBookLoadDiskCache.clear() }
    } finally {
        iosBookLoadCacheWriteLock.unlock()
    }
    runCatching { defaultSharedEpubPageCacheStorage().deleteAll() }
    iosEpubLoadLog { "Book caches cleared (load memory+disk, pagination disk)" }
}

private val IOS_ZIP_DOCUMENT_READER_TYPES = setOf(
    FileType.DOCX,
    FileType.ODT,
    FileType.PPTX,
)

private val IOS_SINGLE_DOCUMENT_READER_TYPES = setOf(
    FileType.TXT,
    FileType.MD,
    FileType.HTML,
    FileType.FB2,
    FileType.FODT,
)

private fun loadIosSingleDocumentBook(book: BookItem): SharedEpubBook {
    val bytes = readIosBookBytes(book.path)
        ?: error("${book.type.name} path is unavailable")
    val source = bytes.decodeEpubText()
    // baseHref needs a filesystem path for relative resources (HTML with
    // subresources). Resolve scoped; fall back to the stored value for refs
    // whose folder is currently unreachable (content itself is inline).
    val baseHrefPath = withResolvedIosBookPath(book.path) { it }
        ?: book.path?.takeUnless { SharedIosBookSourceRef.isProviderRef(it) }
        ?: book.displayName
    val title = book.title?.takeIf { it.isNotBlank() }
        ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
    val fodtSections = if (book.type == FileType.FODT) {
        loadIosFodtSections(book, source, fallbackTitle = title)
    } else {
        null
    }
    val chapters: List<SharedEpubChapter> = fodtSections?.chapters ?: when (book.type) {
        FileType.HTML -> listOf(singleIosDocumentChapter(book, baseHrefPath, title, source))
        FileType.FB2 -> loadIosFb2Chapters(book, source, fallbackTitle = title)
        FileType.MD -> loadIosMarkdownChapters(book, source, fallbackTitle = title)
        else -> listOf(
            singleIosDocumentChapter(
                book,
                baseHrefPath,
                title,
                "<pre>${source.escapeIosReaderHtml()}</pre>",
            )
        )
    }
    return SharedEpubBook(
        id = book.id,
        fileName = book.displayName.ifBlank { baseHrefPath.substringAfterLast('/') },
        title = title,
        author = book.author,
        chapters = chapters,
        tableOfContents = fodtSections?.tableOfContents.orEmpty(),
    )
}

private fun singleIosDocumentChapter(
    book: BookItem,
    path: String,
    title: String,
    htmlContent: String,
): SharedEpubChapter {
    val plainText = htmlContent.iosReaderPlainText()
    return SharedEpubChapter(
        id = "${book.id}-document",
        title = title,
        plainText = plainText,
        htmlContent = htmlContent,
        baseHref = NSURL.fileURLWithPath(path).absoluteString,
    )
}

/**
 * Structured FB2 rendering matching Android's Fb2Parser output: one chapter per
 * section, section titles as chapter names, and binary images embedded as data
 * URIs (the platform equivalent of Android's extracted image files).
 */
private fun loadIosFb2Chapters(book: BookItem, source: String, fallbackTitle: String): List<SharedEpubChapter> {
    val parsed = SharedFb2DocumentParser.parse(source, fallbackTitle)
        ?: error("No valid content found in FB2 file.")
    val binarySrcById = parsed.binariesById.mapValues { (_, binary) ->
        val mime = binary.contentType?.substringBefore(';')?.trim()?.takeIf(String::isNotBlank)
            ?: "image/png"
        "data:$mime;base64,${binary.base64}"
    }
    val imageSrcRegex = Regex("""<img src="([^"]+)"[ ]*/>""")
    return parsed.chapters.mapIndexed { index, chapter ->
        val html = chapter.html.replace(imageSrcRegex) { match ->
            val src = match.groupValues[1]
            val resolved = binarySrcById[src] ?: src
            """<img src="${resolved.escapeIosReaderHtmlAttribute()}" />"""
        }
        SharedEpubChapter(
            id = "${book.id}-chapter-${index + 1}",
            title = chapter.title.ifBlank { fallbackTitle },
            plainText = html.iosReaderPlainText(),
            htmlContent = "<style>$IosFb2CssStyle</style>\n${html.trim()}",
        )
    }
}

/** Flat-ODT rendering; images arrive from the parser already as data URIs. */
private fun loadIosFodtSections(book: BookItem, source: String, fallbackTitle: String): IosOfficeSections =
    loadIosOdtSectionsFromResult(
        book = book,
        title = fallbackTitle,
        result = SharedOdtDocumentParser.parse(source, stylesXml = null, isFlat = true, fileNameHint = fallbackTitle),
        resolveImageSrc = null,
    )

private fun loadIosMarkdownChapters(book: BookItem, source: String, fallbackTitle: String): List<SharedEpubChapter> {
    val sections = SharedMarkdownConverter.convert(source)
    require(sections.isNotEmpty()) { "No valid content found in Markdown file." }
    return sections.mapIndexed { index, section ->
        val pageTitle = section.title ?: "Page ${index + 1}"
        SharedEpubChapter(
            id = "${book.id}-page-${index + 1}",
            title = pageTitle,
            plainText = section.html.iosReaderPlainText(),
            htmlContent = "<style>$IosMarkdownCssStyle</style>\n${section.html.trim()}",
        )
    }
}

private fun loadIosOdtSectionsFromResult(
    book: BookItem,
    title: String,
    result: SharedOdtDocumentParser.Result?,
    resolveImageSrc: ((String) -> String?)?,
): IosOfficeSections {
    val parsed = result ?: error("No valid content found in ODT file.")
    val imageSrcRegex = Regex("""<img src="([^"]+)"[ ]*/>""")
    val html = parsed.chapters.joinToString("\n") { chapter ->
        if (resolveImageSrc != null) {
            chapter.html.replace(imageSrcRegex) { match ->
                val src = match.groupValues[1]
                val resolved = resolveImageSrc(src) ?: src
                """<img src="${resolved.escapeIosReaderHtmlAttribute()}" />"""
            }
        } else {
            chapter.html
        }
    }
    return SharedDocumentOutline.split(html).toIosOfficeSections(
        bookId = book.id,
        title = title,
        cssStyle = IosOdtCssStyle,
    )
}

private fun String.iosReaderPlainText(): String {
    return replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""<[^>]+>"""), " ")
        .replace(Regex("""&amp;"""), "&")
        .replace(Regex("""&lt;"""), "<")
        .replace(Regex("""&gt;"""), ">")
        .replace(Regex("""&quot;"""), "\"")
        .replace(Regex("""[ \t]+"""), " ")
        .replace(Regex("""\n\s*\n\s*\n+"""), "\n\n")
        .trim()
}

private const val IosFb2CssStyle = """
    body { font-family: sans-serif; line-height: 1.6; padding: 1em; max-width: 800px; margin: 0 auto; }
    p { margin-bottom: 1em; text-indent: 1.5em; text-align: justify; }
    h1, h2, h3, h4 { text-align: center; margin-top: 1.5em; margin-bottom: 1em; }
    .empty-line { height: 1.5em; }
    img { max-width: 100%; height: auto; display: block; margin: 1em auto; }
    .epigraph { margin-left: 2em; font-style: italic; margin-bottom: 1.5em; }
    .cite { border-left: 4px solid currentColor; padding-left: 1em; margin-left: 0; opacity: 0.8; font-style: italic; }
    .poem { margin: 1.5em 0; padding-left: 2em; }
    .stanza { margin-bottom: 1em; }
"""

private const val IosOdtCssStyle = """
    body { font-family: sans-serif; line-height: 1.6; padding: 1em; max-width: 800px; margin: 0 auto; }
    p { margin-bottom: 1em; text-align: justify; }
    h1, h2, h3, h4, h5, h6 { text-align: center; margin-top: 1.5em; margin-bottom: 1em; }
    ul, ol { margin-bottom: 1em; padding-left: 2em; }
    img { max-width: 100%; height: auto; display: block; margin: 1em auto; }
    table { border-collapse: collapse; width: 100%; margin-bottom: 1em; }
    th, td { border: 1px solid #ccc; padding: 8px; text-align: left; }
    .footnote { font-size: 0.85em; background-color: #f9f9f9; padding: 0 4px; border: 1px solid #ddd; border-radius: 3px; }
"""

private const val IosMarkdownCssStyle = """
    body { font-family: sans-serif; line-height: 1.6; padding: 1em; max-width: 800px; margin: 0 auto; }
    table { border-collapse: collapse; width: 100%; margin: 1em 0; }
    th, td { border: 1px solid currentColor; padding: 0.5em; text-align: left; }
    blockquote { border-left: 4px solid currentColor; padding-left: 1em; margin-left: 0; opacity: 0.8; }
    pre { overflow-x: auto; background: rgba(127,127,127,0.1); padding: 1em; border-radius: 4px; }
    img { max-width: 100%; height: auto; }
    hr { border: 0; border-top: 1px solid #ccc; margin: 2em 0; }
"""

private fun loadIosCbzBook(book: BookItem): SharedEpubBook {
    SharedOpdsStreamUri.parse(book.path)?.let { stream ->
        val title = book.title?.takeIf { it.isNotBlank() }
            ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
        return SharedEpubBook(
            id = book.id,
            fileName = book.displayName,
            title = title,
            author = book.author,
            chapters = (0 until stream.count).map { pageIndex ->
                val imageUrl = SharedOpdsStreamRequest.buildResourceUri(
                    reference = stream,
                    pageIndex = pageIndex,
                )
                SharedEpubChapter(
                    id = "${book.id}-page-${pageIndex + 1}",
                    title = "Page ${pageIndex + 1}",
                    plainText = "Page ${pageIndex + 1}",
                    htmlContent = """
                        <div style="margin:0;padding:0;text-align:center">
                          <img src="${imageUrl.escapeIosReaderHtmlAttribute()}"
                               alt="Page ${pageIndex + 1}"
                               style="display:block;width:100%;height:auto;margin:0 auto" />
                        </div>
                    """.trimIndent(),
                    baseHref = imageUrl,
                )
            },
        )
    }
    val archive = openIosZipArchive(book.path) ?: error("CBZ path is unavailable")
    val imagePaths = archive.entryPaths
        .filter { it.isIosComicImagePath() }
        .sortedWith(::compareNatural)
    require(imagePaths.isNotEmpty()) { "This CBZ archive contains no readable images" }
    return buildIosComicBook(book, imagePaths.mapNotNull { path ->
        archive.readBytes(path)?.let { path to it }
    })
}

private fun loadIosCbtBook(book: BookItem): SharedEpubBook {
    val bytes = readIosBookBytes(book.path) ?: error("CBT path is unavailable")
    val entries = bytes
        .readComicTarEntries()
        .filter { it.first.isIosComicImagePath() }
        .sortedWith(Comparator { a, b -> compareNatural(a.first, b.first) })
    require(entries.isNotEmpty()) { "This CBT archive contains no readable images" }
    return buildIosComicBook(book, entries)
}

private fun loadIosLibarchiveComicBook(book: BookItem): SharedEpubBook {
    // Scope must span the native open+read; resolving first then opening
    // after stop is the device-only failure. Android holds its SAF grant for
    // the whole Worker, same effect.
    return withResolvedIosBookPath(book.path) { path ->
        loadIosLibarchiveComicBookAtPath(book, path)
    } ?: error("${book.type.name} path is unavailable")
}

private fun loadIosLibarchiveComicBookAtPath(book: BookItem, path: String): SharedEpubBook {
    val archive = archive_read_new() ?: error("Could not initialize archive reader")
    try {
        archive_read_support_filter_all(archive)
        when (book.type) {
            FileType.CBR -> {
                archive_read_support_format_rar(archive)
                archive_read_support_format_rar5(archive)
            }
            FileType.CB7 -> archive_read_support_format_7zip(archive)
            else -> error("Unsupported comic archive type")
        }
        val openResult = archive_read_open_filename(archive, path, 64uL * 1024uL)
        require(openResult == ARCHIVE_OK) {
            archive_error_string(archive)?.toKString() ?: "Could not open ${book.type.name} archive"
        }
        val images = memScoped {
            val entry = alloc<CPointerVar<archive_entry>>()
            buildList {
                while (true) {
                    val result = archive_read_next_header(archive, entry.ptr)
                    if (result == ARCHIVE_EOF) break
                    require(result == ARCHIVE_OK) {
                        archive_error_string(archive)?.toKString() ?: "Could not read archive entry"
                    }
                    val current = entry.value ?: continue
                    val entryPath = archive_entry_pathname_utf8(current)?.toKString().orEmpty()
                    val entrySize = archive_entry_size(current)
                    if (!entryPath.isIosComicImagePath() || entrySize <= 0L) continue
                    require(entrySize <= IosMaximumComicImageBytes) {
                        "Comic image is too large: $entryPath"
                    }
                    val bytes = ByteArray(entrySize.toInt())
                    var offset = 0
                    bytes.usePinned { pinned ->
                        while (offset < bytes.size) {
                            val read = archive_read_data(
                                archive,
                                pinned.addressOf(offset),
                                (bytes.size - offset).convert()
                            )
                            require(read >= 0) {
                                archive_error_string(archive)?.toKString() ?: "Could not decompress $entryPath"
                            }
                            if (read == 0L) break
                            offset += read.toInt()
                        }
                    }
                    if (offset > 0) add(entryPath to bytes.copyOf(offset))
                }
            }
        }.sortedWith(Comparator { a, b -> compareNatural(a.first, b.first) })
        require(images.isNotEmpty()) {
            "This ${book.type.name} archive contains no readable images"
        }
        return buildIosComicBook(book, images)
    } finally {
        archive_read_free(archive)
    }
}

private fun loadIosMobiBook(book: BookItem): SharedEpubBook {
    try {
        iosMobiLog {
            "Load requested id=${book.id} file=${book.displayName} storedPathPresent=${!book.path.isNullOrBlank()}"
        }
        return withResolvedIosBookPath(book.path) { path ->
            loadIosMobiBookAtPath(book, path)
        } ?: error("MOBI path is unavailable")
    } catch (throwable: Throwable) {
        iosMobiLog {
            "Load failed type=${throwable::class.simpleName} message=${throwable.message ?: "<none>"}"
        }
        throw throwable
    }
}

private fun loadIosMobiBookAtPath(book: BookItem, path: String): SharedEpubBook {
        iosMobiLog {
            "Resolved source file=${path.substringAfterLast('/')} exists=${NSFileManager.defaultManager.fileExistsAtPath(path)}"
        }
        val file = fopen(path, "rb") ?: error("Could not open MOBI file")
        val mobi = mobi_init() ?: run {
            fclose(file)
            error("Could not initialize MOBI parser")
        }
        try {
            iosMobiLog { "Native parser initialized; loading records" }
            val loadResult = mobi_load_file(mobi, file)
            fclose(file)
            iosMobiLog { "mobi_load_file result=$loadResult expected=$MOBI_SUCCESS" }
            require(loadResult == MOBI_SUCCESS) { "Could not parse MOBI file (error $loadResult)" }
            val encryptionType = mobi.pointed.rh?.pointed?.encryption_type?.toInt()
            iosMobiLog { "Record header encryptionType=$encryptionType" }
            require(encryptionType == MOBI_ENCRYPTION_NONE) {
                "DRM-protected MOBI files are not supported"
            }
            val rawml = mobi_init_rawml(mobi) ?: error("Could not initialize MOBI content parser")
            try {
                val parseResult = mobi_parse_rawml_opt(rawml, mobi, true, false, true)
                iosMobiLog { "mobi_parse_rawml_opt result=$parseResult expected=$MOBI_SUCCESS" }
                require(parseResult == MOBI_SUCCESS) { "Could not reconstruct MOBI content (error $parseResult)" }

                fun readOwnedMetadata(value: kotlinx.cinterop.CPointer<ByteVar>?): String? {
                    if (value == null) return null
                    return try {
                        value.toKString().trim().takeIf { it.isNotBlank() }
                    } finally {
                        free(value)
                    }
                }
                val parsedTitle = readOwnedMetadata(mobi_meta_get_title(mobi))
                val parsedAuthor = readOwnedMetadata(mobi_meta_get_author(mobi))

                val flowParts = buildList {
                    var part = rawml.pointed.flow
                    while (part != null) {
                        val data = part.pointed.data
                        val size = part.pointed.size.toInt()
                        if (data != null && size > 0) add(data.readBytes(size))
                        part = part.pointed.next
                    }
                }
                val flowBytes = flowParts.fold(ByteArray(0)) { combined, bytes -> combined + bytes }
                iosMobiLog {
                    "Reconstructed flows count=${flowParts.size} sizes=${flowParts.map { it.size }} totalBytes=${flowBytes.size}"
                }
                require(flowBytes.isNotEmpty()) { "This MOBI file contains no readable content" }

                var resourceCount = 0
                var resourceBytes = 0L
                val imageResources = buildList {
                    var part = rawml.pointed.resources
                    while (part != null) {
                        resourceCount += 1
                        val data = part.pointed.data
                        val size = part.pointed.size.toInt()
                        if (data != null && size > 0) {
                            resourceBytes += size
                            val bytes = data.readBytes(size)
                            bytes.iosImageMimeType()?.let { mime ->
                                add(Triple(part.pointed.uid.toLong(), mime, bytes))
                            }
                        }
                        part = part.pointed.next
                    }
                }.sortedBy { it.first }
                iosMobiLog {
                    "Resources count=$resourceCount totalBytes=$resourceBytes recognizedImages=${imageResources.size}"
                }
                val imageDataUris = imageResources.map { (_, mime, bytes) ->
                    "data:$mime;base64,${bytes.toIosBase64()}"
                }

                val cssDataUris = flowParts.mapIndexedNotNull { index, bytes ->
                    if (reader_mobi_flow_type(rawml, index.convert()) != MOBIFiletype.T_CSS) {
                        return@mapIndexedNotNull null
                    }
                    index to "data:text/css;base64,${bytes.toIosBase64()}"
                }.toMap()
                val toc = memScoped {
                    val count = reader_mobi_toc_count(rawml).toInt()
                    (0 until count).mapNotNull { index ->
                        val position = alloc<UIntVar>()
                        val titleBuffer = allocArray<ByteVar>(1024)
                        if (reader_mobi_toc_entry(
                                rawml,
                                index.convert(),
                                position.ptr,
                                titleBuffer,
                                1024.convert(),
                            ) == 0
                        ) {
                            null
                        } else {
                            SharedMobiTocPoint(titleBuffer.toKString(), position.value.toInt())
                        }
                    }
                }

                val rawHtml = flowBytes.decodeEpubText()
                val kindleEmbedCount = Regex("""kindle:embed:(\d+)""", RegexOption.IGNORE_CASE)
                    .findAll(rawHtml)
                    .count()
                val recindexCount = Regex("""\srecindex=["']?\d+""", RegexOption.IGNORE_CASE)
                    .findAll(rawHtml)
                    .count()
                iosMobiLog {
                    "Decoded HTML chars=${rawHtml.length} toc=${toc.size} cssFlows=${cssDataUris.size} kindleEmbeds=$kindleEmbedCount recindexes=$recindexCount hasHtmlTag=${rawHtml.contains("<html", ignoreCase = true)} hasBodyTag=${rawHtml.contains("<body", ignoreCase = true)}"
                }

                val title = parsedTitle
                    ?: book.title?.takeIf { it.isNotBlank() }
                    ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
                val sections = splitMobiHtml(rawHtml, toc, title).map { section ->
                    section.copy(
                        html = rewriteMobiResourceReferences(section.html, imageDataUris, cssDataUris),
                    )
                }
                val chapters = sections.mapIndexed { index, section ->
                    val chapterHref = "chapter_$index.html"
                    SharedEpubChapter(
                        id = "${book.id}-mobi-$index",
                        title = section.title,
                        plainText = section.html.iosHtmlToPlainText(),
                        htmlContent = section.html,
                        baseHref = chapterHref,
                    )
                }
                iosMobiLog {
                    "Reader payload ready titlePresent=${title.isNotBlank()} authorPresent=${!parsedAuthor.isNullOrBlank()} htmlChars=${rawHtml.length} chapters=${chapters.size}"
                }
                return SharedEpubBook(
                    id = book.id,
                    fileName = book.displayName,
                    title = title,
                    author = parsedAuthor ?: book.author,
                    chapters = chapters,
                    tableOfContents = sections.mapIndexed { index, section ->
                        SharedEpubTocEntry(
                            label = section.title,
                            href = "chapter_$index.html",
                        )
                    },
                )
            } finally {
                mobi_free_rawml(rawml)
                iosMobiLog { "Released reconstructed MOBI content" }
            }
        } finally {
            mobi_free(mobi)
            iosMobiLog { "Released native MOBI parser" }
        }
}

private fun ByteArray.iosImageMimeType(): String? = when {
    size >= 3 && this[0] == 0xFF.toByte() && this[1] == 0xD8.toByte() && this[2] == 0xFF.toByte() -> "image/jpeg"
    size >= 8 && copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) -> "image/png"
    size >= 6 && decodeToString(0, 6) in setOf("GIF87a", "GIF89a") -> "image/gif"
    size >= 12 && decodeToString(0, 4) == "RIFF" && decodeToString(8, 12) == "WEBP" -> "image/webp"
    size >= 2 && this[0] == 'B'.code.toByte() && this[1] == 'M'.code.toByte() -> "image/bmp"
    else -> null
}

private fun String.iosHtmlToPlainText(): String = this
    .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("""<[^>]+>"""), " ")
    .replace(Regex("""\s+"""), " ")
    .trim()

private fun buildIosComicBook(
    book: BookItem,
    images: List<Pair<String, ByteArray>>,
): SharedEpubBook {
    val title = book.title?.takeIf { it.isNotBlank() }
        ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
    return SharedEpubBook(
        id = book.id,
        fileName = book.displayName,
        title = title,
        author = book.author,
        chapters = images.mapIndexed { index, (imagePath, bytes) ->
            val extension = imagePath.substringAfterLast('.', "").lowercase()
            val mime = when (extension) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "bmp" -> "image/bmp"
                else -> "application/octet-stream"
            }
            SharedEpubChapter(
                id = "${book.id}-page-${index + 1}",
                title = "Page ${index + 1}",
                plainText = "Page ${index + 1}",
                htmlContent = """
                    <div style="margin:0;padding:0;text-align:center">
                      <img src="data:$mime;base64,${bytes.toIosBase64()}"
                           alt="Page ${index + 1}"
                           style="display:block;width:100%;height:auto;margin:0 auto" />
                    </div>
                """.trimIndent(),
            )
        }
    )
}

private fun String.isIosComicImagePath(): Boolean =
    substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

private fun String.escapeIosReaderHtmlAttribute(): String = buildString(length) {
    for (char in this@escapeIosReaderHtmlAttribute) {
        append(
            when (char) {
                '&' -> "&amp;"
                '"' -> "&quot;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                else -> char
            }
        )
    }
}

private fun loadIosZipDocumentBook(book: BookItem): SharedEpubBook {
    if (book.type == FileType.PPTX) {
        return loadIosPptxBook(book)
    }
    val archive = openIosZipArchive(book.path) ?: error("${book.type.name} path is unavailable")
    val title = book.title?.takeIf { it.isNotBlank() }
        ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
    val sections = when (book.type) {
        FileType.DOCX -> loadIosDocxSections(book, archive, title)
        FileType.ODT -> loadIosOdtSections(book, archive, title)
        else -> error("Unsupported zip document type ${book.type.name}")
    }
    require(sections.chapters.isNotEmpty()) { "No readable text was found in this ${book.type.name} file" }
    return SharedEpubBook(
        id = book.id,
        fileName = book.displayName,
        title = title,
        author = book.author,
        chapters = sections.chapters,
        tableOfContents = sections.tableOfContents,
    )
}

/**
 * Legacy Word binary (CFB/OLE2 — not a zip, so it cannot go through
 * [loadIosZipDocumentBook]). The only engine is office_oxide: failure is a
 * clean error rather than a fallback, because there is no legacy DOC path to
 * regress and the hand-rolled parser cannot read CFB.
 */
private fun loadIosDocBook(book: BookItem): SharedEpubBook {
    val title = book.title?.takeIf { it.isNotBlank() }
        ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
    val bytes = readIosBookBytes(book.path) ?: error("DOC path is unavailable")
    require(bytes.size <= MAX_IOS_DOCX_ARCHIVE_BYTES) {
        "This DOC file is too large to open safely on this device."
    }
    val html = if (SharedOfficeOxide.supports("doc")) {
        SharedOfficeOxide.renderHtml(bytes, "doc", embedImages = true)
    } else {
        null
    }
    require(!html.isNullOrBlank()) { "No readable text was found in this DOC file" }
    val sections = SharedDocumentOutline.split(html).toIosOfficeSections(book.id, title)
    require(sections.chapters.isNotEmpty()) { "No readable text was found in this DOC file" }
    return SharedEpubBook(
        id = book.id,
        fileName = book.displayName,
        title = title,
        author = book.author,
        chapters = sections.chapters,
        tableOfContents = sections.tableOfContents,
    )
}

/** Chapters plus the TOC rows built from the same heading outline. */
private data class IosOfficeSections(
    val chapters: List<SharedEpubChapter>,
    val tableOfContents: List<SharedEpubTocEntry>,
)

/**
 * The one place an office HTML fragment becomes iOS chapters.
 *
 * Each chapter gets a synthetic `baseHref` (`part_N.html`) so a TOC row's `href` identifies
 * exactly one chapter; `resolveTocJump` then matches path + fragment and lands on the heading's
 * page. Without it every office chapter has a null href and TOC rows cannot resolve at all.
 */
private fun SharedDocumentOutline.Result.toIosOfficeSections(
    bookId: String,
    title: String,
    cssStyle: String? = null,
): IosOfficeSections {
    val cssPrefix = cssStyle?.let { "<style>$it</style>\n" }.orEmpty()
    val chapterModels = chapters.mapIndexed { index, chapter ->
        SharedEpubChapter(
            id = "$bookId-part-${index + 1}",
            // Android titles the untitled leading chapter with the book name; only that
            // chapter can lack a heading, so this matches without a page-number rule.
            title = chapter.title ?: title,
            plainText = chapter.html.iosReaderPlainText(),
            htmlContent = cssPrefix + chapter.html.trim(),
            baseHref = iosOfficePartHref(index),
            fragmentId = chapter.anchorId,
        )
    }
    val minLevel = entries.minOfOrNull { it.level } ?: 1
    val toc = entries.map { entry ->
        SharedEpubTocEntry(
            label = entry.label,
            href = iosOfficePartHref(entry.chapterIndex),
            fragmentId = entry.anchorId,
            depth = (entry.level - minLevel).coerceAtLeast(0),
        )
    }
    return IosOfficeSections(chapterModels, toc)
}

private fun iosOfficePartHref(index: Int): String = "part_${index + 1}.html"

/**
 * Structured DOCX rendering (headings become chapters, formatting is preserved,
 * media embeds as data URIs) matching Android's mammoth-based import fidelity.
 *
 * Tries the native office_oxide bridge first — the same engine Android imports
 * through — and falls back to the hand-rolled parser below on any failure, so
 * every file the old path opened still opens.
 */
private fun loadIosDocxSections(
    book: BookItem,
    archive: IosZipEpubArchive,
    title: String,
): IosOfficeSections =
    loadIosDocxSectionsViaOxide(book, archive, title)
        ?: loadIosDocxSectionsViaParser(book, archive, title)

/**
 * DOCX through office_oxide: the whole package renders to one HTML fragment,
 * which is then chaptered on its headings so the TOC keeps the shape the
 * parser fallback produces. Null means "use the fallback", never an error.
 */
private fun loadIosDocxSectionsViaOxide(
    book: BookItem,
    archive: IosZipEpubArchive,
    title: String,
): IosOfficeSections? {
    if (!SharedOfficeOxide.supports("docx")) {
        return null
    }
    val bytes = archive.sourceBytes
    // Mirror Android's MAX_OFFICE_ARCHIVE_BYTES: oversize packages skip the
    // native render and take the legacy path instead of failing the open.
    if (bytes.size > MAX_IOS_DOCX_ARCHIVE_BYTES) {
        return null
    }
    val html = SharedOfficeOxide.renderHtml(bytes, "docx", embedImages = true)
    if (html.isNullOrBlank()) {
        return null
    }
    // Same image gate as Android's DocxHtmlConverter: office_oxide 0.1.13 can
    // drop floating images the bridge shim does not cover, while the parser
    // below resolves them through document.xml.rels — so a render without
    // <img> for a package that holds raster art defers to the parser.
    if (!html.contains("<img") && archive.hasIosDocxRasterMedia()) {
        return null
    }
    // Second gate, same reason: office_oxide renders a Word TOC's w:hyperlink
    // w:anchor as href="#bookmark" but never parses w:bookmarkStart, so the links
    // have no destination. The parser below emits `<a id>` for bookmarks, which
    // keeps every TOC tap working.
    if (SharedOfficeHtmlLinks.unresolvedFragmentTargets(html).isNotEmpty()) {
        return null
    }
    return SharedDocumentOutline.split(html).toIosOfficeSections(book.id, title)
}

private val IosDocxRasterExtensions = setOf("png", "jpg", "jpeg", "gif", "bmp", "webp")

/**
 * Mirror of Android `SingleFileImporter.MAX_OFFICE_ARCHIVE_BYTES`: packages past
 * this skip the native render and take the legacy parser path.
 */
private const val MAX_IOS_DOCX_ARCHIVE_BYTES = 64L * 1024L * 1024L

private fun IosZipEpubArchive.hasIosDocxRasterMedia(): Boolean =
    entryPaths.any { path ->
        val lower = path.lowercase()
        lower.startsWith("word/media/") && IosDocxRasterExtensions.any { lower.endsWith(".$it") }
    }

private fun loadIosDocxSectionsViaParser(
    book: BookItem,
    archive: IosZipEpubArchive,
    title: String,
): IosOfficeSections {
    val documentXml = archive.readText("word/document.xml")
        ?: error("No readable text was found in this DOCX file")
    val relsXml = archive.readText("word/_rels/document.xml.rels")
    val hyperlinkTargets = relsXml?.let(SharedDocxDocumentParser::parseHyperlinkTargets).orEmpty()
    val mediaTargets = relsXml?.let(SharedDocxDocumentParser::parseMediaTargets).orEmpty()
    val numberingXml = archive.readText("word/numbering.xml")
    val mediaSrcCache = mutableMapOf<String, String?>()
    val parsed = SharedDocxDocumentParser.parse(
        documentXml = documentXml,
        numberingXml = numberingXml,
        hyperlinkTargets = hyperlinkTargets,
        mediaSrcResolver = { relationshipId ->
            mediaSrcCache.getOrPut(relationshipId) {
                mediaTargets[relationshipId]?.let { target ->
                    archive.readBytes("word/${target.removePrefix("./")}")?.toIosDataUri(target)
                }
            }
        },
    ) ?: error("No readable text was found in this DOCX file")
    return SharedDocumentOutline.split(parsed.html).toIosOfficeSections(book.id, title)
}

private fun loadIosOdtSections(
    book: BookItem,
    archive: IosZipEpubArchive,
    title: String,
): IosOfficeSections {
    val contentXml = archive.readText("content.xml")
        ?: error("content.xml not found in ODT archive.")
    val stylesXml = archive.readText("styles.xml")
    val result = SharedOdtDocumentParser.parse(
        contentXml = contentXml,
        stylesXml = stylesXml,
        isFlat = false,
        fileNameHint = title,
    )
    return loadIosOdtSectionsFromResult(book, title, result) { href ->
        val cleanPath = href.removePrefix("./")
        archive.readBytes(cleanPath)?.toIosDataUri(cleanPath)
    }
}

private fun ByteArray.toIosDataUri(name: String): String {
    val extension = name.substringAfterLast('.', "").lowercase()
    val mime = when (extension) {
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        else -> "image/png"
    }
    return "data:$mime;base64,${toIosBase64()}"
}

private fun String.decodeIosXmlEntities(): String {
    return replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}

private fun ByteArray.toIosBase64(): String {
    if (isEmpty()) return ""
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    return buildString(((size + 2) / 3) * 4) {
        var index = 0
        while (index < this@toIosBase64.size) {
            val first = this@toIosBase64[index++].toInt() and 0xFF
            val second = if (index < this@toIosBase64.size) this@toIosBase64[index++].toInt() and 0xFF else -1
            val third = if (index < this@toIosBase64.size) this@toIosBase64[index++].toInt() and 0xFF else -1
            append(alphabet[first shr 2])
            append(alphabet[((first and 0x03) shl 4) or if (second >= 0) second shr 4 else 0])
            append(if (second >= 0) alphabet[((second and 0x0F) shl 2) or if (third >= 0) third shr 6 else 0] else '=')
            append(if (third >= 0) alphabet[third and 0x3F] else '=')
        }
    }
}

private fun String.escapeIosReaderHtml(): String {
    return replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}

internal class IosZipEpubArchive private constructor(
    bytes: ByteArray,
    debugName: String,
    fromBytes: Boolean,
) : SharedEpubArchive {
    private val openMark = sharedEpubOpenTraceMark()
    private val archiveBytes: ByteArray = bytes
    private val entries: Map<String, IosZipEntry> = parseZipEntries(bytes).also {
        sharedEpubOpenTrace {
            "zip open path=$debugName sizeBytes=${bytes.size} entryCount=${it.size} " +
                "totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(openMark))}"
        }
    }

    /** Direct path open for app-managed files that need no scope. */
    constructor(path: String) : this(bytes = path.readIosFileBytes(), debugName = path, fromBytes = true)

    companion object {
        /** Scoped-bytes open; caller already holds scope and read bytes. */
        fun fromBytes(bytes: ByteArray, debugName: String = "<bytes>"): IosZipEpubArchive =
            IosZipEpubArchive(bytes = bytes, debugName = debugName, fromBytes = true)
    }

    override val entryPaths: Set<String> = entries.values.mapTo(linkedSetOf()) { it.path }

    /** The raw package bytes (already held in memory); what the native DOCX render consumes. */
    internal val sourceBytes: ByteArray get() = archiveBytes

    override fun readBytes(path: String): ByteArray? = readBytesTraced(path)

    private fun readBytesTraced(path: String): ByteArray? {
        val mark = sharedEpubOpenTraceMark()
        val normalized = normalizeIosZipPath(path) ?: return null
        val entry = entries[normalized.lowercase()] ?: return null
        val localOffset = entry.localHeaderOffset.checkedInt("local header offset")
        archiveBytes.requireSignature(localOffset, ZipLocalHeaderSignature, "local file header")
        val fileNameLength = archiveBytes.u16(localOffset + 26)
        val extraLength = archiveBytes.u16(localOffset + 28)
        val dataOffsetLong = entry.localHeaderOffset + 30L + fileNameLength + extraLength
        val dataOffset = dataOffsetLong.checkedInt("entry data offset")
        val compressedSize = entry.compressedSize.checkedInt("compressed entry size")
        require(
            dataOffsetLong >= 0 &&
                dataOffsetLong + entry.compressedSize >= dataOffsetLong &&
                dataOffsetLong + entry.compressedSize <= archiveBytes.size.toLong()
        ) {
            "EPUB ZIP entry exceeds archive bounds: ${entry.path}"
        }
        val compressed = archiveBytes.copyOfRange(dataOffset, dataOffset + compressedSize)
        val output = when (entry.compressionMethod) {
            ZipMethodStored -> compressed
            ZipMethodDeflate -> inflateRawZipEntry(compressed, entry.uncompressedSize.checkedInt("uncompressed entry size"))
            else -> error("Unsupported EPUB ZIP compression method ${entry.compressionMethod}: ${entry.path}")
        }
        require(output.size.toLong() == entry.uncompressedSize) {
            "EPUB ZIP entry size mismatch: ${entry.path}"
        }
        val crcMark = sharedEpubOpenTraceMark()
        val crc = output.crc32()
        val crcMs = sharedEpubOpenTraceElapsedMs(crcMark)
        require(crc == entry.crc32) {
            "EPUB ZIP entry checksum mismatch: ${entry.path}"
        }
        sharedEpubOpenTrace {
            "zip entry path=${entry.path} compressedBytes=${compressed.size} uncompressedBytes=${output.size} " +
                "crcMs=${sharedEpubOpenTraceMs(crcMs)} totalMs=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(mark))}"
        }
        return output
    }

    override fun readText(path: String): String? {
        val bytes = readBytes(path) ?: return null
        return bytes.decodeEpubText()
    }

    /**
     * A byte range out of one entry, for a media framework reading the entry as a stream.
     *
     * [offset] and [length] are in *uncompressed* bytes, because that is the coordinate space the
     * consumer is working in: a clip's `clipBegin` is an offset into the decoded audio, not into the
     * zip. The whole entry is inflated and the window copied out of it, which is the honest cost
     * here — this archive holds the zip in memory rather than a file handle, so there is no
     * streaming inflater to seek inside. See `SharedMediaOverlayArchiveReader` for why that is
     * bounded rather than per-request.
     *
     * A window past the end is clamped rather than refused, and an offset at or past the end returns
     * an empty array: a media framework routinely asks for a window the file does not have, and
     * treating that as an error fails a read that had already been told how much data to expect.
     */
    fun readEntryRange(path: String, offset: Long, length: Long): ByteArray? {
        if (offset < 0L || length <= 0L) return null
        val bytes = readBytes(path) ?: return null
        val start = offset.coerceAtMost(bytes.size.toLong()).toInt()
        val end = (offset + length).coerceAtMost(bytes.size.toLong()).toInt()
        if (end <= start) return ByteArray(0)
        return bytes.copyOfRange(start, end)
    }

    /** An entry's uncompressed size in bytes, or null when it is absent. */
    fun entryLengthOrNull(path: String): Long? =
        entries[normalizeIosZipPath(path)?.lowercase()]?.uncompressedSize?.takeIf { it > 0L }
}

private fun IosZipEpubArchive.findIosOpfPath(): String? {
    val container = readText("META-INF/container.xml")
    val declared = container?.let {
        Regex(
            """<rootfile\b[^>]*\bfull-path\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        ).find(it)?.groupValues?.getOrNull(1)
    }?.trim()?.trimStart('/')?.takeIf(String::isNotBlank)
    return declared?.takeIf { it in entryPaths }
        ?: entryPaths.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
}

private val IosSupportedCoverExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

private fun String.rewriteIosOpfMetadata(
    title: String?,
    author: String?,
    description: String?,
    seriesName: String?,
    seriesIndex: Double?,
    coverHref: String?,
): String {
    val metadataMatch = Regex(
        """<((?:[\w.-]+:)?metadata)\b([^>]*)>([\s\S]*?)</\1\s*>""",
        RegexOption.IGNORE_CASE,
    ).find(this) ?: error("EPUB package metadata section is missing.")
    var metadataBody = metadataMatch.groupValues[3]
    metadataBody = metadataBody.upsertIosDcElement("title", title)
    metadataBody = metadataBody.upsertIosDcElement("creator", author)
    metadataBody = metadataBody.upsertIosDcElement("description", description)
    metadataBody = metadataBody.upsertIosMetaContent("calibre:series", seriesName)
    metadataBody = metadataBody.upsertIosMetaContent(
        "calibre:series_index",
        seriesIndex?.formatIosSeriesIndex(),
    )
    val packageVersion = Regex(
        """<package\b[^>]*\bversion\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    ).find(this)?.groupValues?.get(1)
    metadataBody = metadataBody.upsertIosSeriesCollection(
        seriesName = seriesName,
        seriesIndex = seriesIndex,
        supportsSeriesCollection = packageVersion?.startsWith("3") == true,
    )

    var output = replaceRange(
        metadataMatch.range,
        "<${metadataMatch.groupValues[1]}${metadataMatch.groupValues[2]}>$metadataBody</${metadataMatch.groupValues[1]}>",
    )
    if (coverHref != null) {
        val manifestMatch = Regex(
            """<((?:[\w.-]+:)?manifest)\b([^>]*)>([\s\S]*?)</\1\s*>""",
            RegexOption.IGNORE_CASE,
        ).find(output) ?: error("EPUB package manifest section is missing.")
        val coverId = output.iosMetaContent("cover").orEmpty().ifBlank { "cover-image" }
        val manifestBody = manifestMatch.groupValues[3].upsertIosCoverManifestItem(
            preferredId = coverId,
            href = coverHref,
        )
        output = output.replaceRange(
            manifestMatch.range,
            "<${manifestMatch.groupValues[1]}${manifestMatch.groupValues[2]}>$manifestBody</${manifestMatch.groupValues[1]}>",
        )
        val refreshedMetadata = Regex(
            """<((?:[\w.-]+:)?metadata)\b([^>]*)>([\s\S]*?)</\1\s*>""",
            RegexOption.IGNORE_CASE,
        ).find(output) ?: error("EPUB package metadata section is missing.")
        val withCover = refreshedMetadata.groupValues[3].upsertIosMetaContent("cover", coverId)
        output = output.replaceRange(
            refreshedMetadata.range,
            "<${refreshedMetadata.groupValues[1]}${refreshedMetadata.groupValues[2]}>$withCover</${refreshedMetadata.groupValues[1]}>",
        )
    }
    if (!Regex("""\bxmlns:dc\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(output)) {
        output = output.replaceFirst(
            Regex("""<((?:[\w.-]+:)?package)\b""", RegexOption.IGNORE_CASE),
            "<$1 xmlns:dc=\"http://purl.org/dc/elements/1.1/\"",
        )
    }
    return output
}

private fun String.upsertIosDcElement(localName: String, value: String?): String {
    val expression = Regex(
        """<((?:[\w.-]+:)?$localName)\b[^>]*>[\s\S]*?</\1\s*>""",
        RegexOption.IGNORE_CASE,
    )
    val normalized = value?.trim()?.takeIf(String::isNotBlank)
    val matches = expression.findAll(this).toList()
    if (normalized == null) {
        return expression.replace(this, "")
    }
    val replacement = "<dc:$localName>${normalized.escapeIosXmlText()}</dc:$localName>"
    if (matches.isEmpty()) return this + replacement
    var output = replaceRange(matches.first().range, replacement)
    expression.findAll(output).drop(1).toList().asReversed().forEach { duplicate ->
        output = output.removeRange(duplicate.range)
    }
    return output
}

private fun String.upsertIosMetaContent(name: String, value: String?): String {
    val expression = Regex(
        """<meta\b(?=[^>]*\bname\s*=\s*["']${Regex.escape(name)}["'])[^>]*(?:/>|>[\s\S]*?</meta\s*>)""",
        RegexOption.IGNORE_CASE,
    )
    val normalized = value?.trim()?.takeIf(String::isNotBlank)
    val replacement = normalized?.let {
        "<meta name=\"${name.escapeIosXmlAttribute()}\" content=\"${it.escapeIosXmlAttribute()}\"/>"
    }
    val matches = expression.findAll(this).toList()
    if (replacement == null) return expression.replace(this, "")
    if (matches.isEmpty()) return this + replacement
    var output = replaceRange(matches.first().range, replacement)
    expression.findAll(output).drop(1).toList().asReversed().forEach { duplicate ->
        output = output.removeRange(duplicate.range)
    }
    return output
}

/**
 * Keeps the EPUB 3 `belongs-to-collection` series group in lockstep with the legacy
 * `calibre:series` metas. The reader prefers the EPUB 3 form, so a stale group would
 * shadow edits; the group is only written for version 3 packages, where `property`
 * and `refines` metas are valid.
 */
private fun String.upsertIosSeriesCollection(
    seriesName: String?,
    seriesIndex: Double?,
    supportsSeriesCollection: Boolean,
): String {
    val normalized = seriesName?.trim()?.takeIf(String::isNotBlank)
    val ranges = parseMobileOpfMetaElementRanges(this)
    val elements = ranges.map { it.element }
    val seriesIds = mobileOpfSeriesCollectionIds(elements)
    val preferredId = seriesIds.firstOrNull()
    var output = this
    for (index in ranges.indices.reversed()) {
        val element = elements[index]
        val id = element.id
        val refinesTarget = element.refines?.removePrefix("#")
        val isSeriesCollection = id != null && id in seriesIds &&
            element.property.equals("belongs-to-collection", ignoreCase = true)
        val isSeriesRefinement = refinesTarget != null && refinesTarget in seriesIds
        if (isSeriesCollection || isSeriesRefinement) {
            output = output.removeRange(ranges[index].start until ranges[index].end)
        }
    }
    if (normalized == null || !supportsSeriesCollection) return output

    val takenIds = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .findAll(output)
        .map { it.groupValues[1] }
        .toSet()
    val id = mobileOpfUniqueMetaId(takenIds, preferredId)
    return output + buildString {
        append("<meta property=\"belongs-to-collection\" id=\"").append(id.escapeIosXmlAttribute())
        append("\">").append(normalized.escapeIosXmlText()).append("</meta>")
        append("<meta refines=\"#").append(id.escapeIosXmlAttribute())
        append("\" property=\"collection-type\">series</meta>")
        if (seriesIndex != null) {
            append("<meta refines=\"#").append(id.escapeIosXmlAttribute())
            append("\" property=\"group-position\">").append(seriesIndex.formatIosSeriesIndex())
            append("</meta>")
        }
    }
}

private fun String.upsertIosCoverManifestItem(preferredId: String, href: String): String {
    val items = Regex("""<item\b[^>]*(?:/>|>[\s\S]*?</item\s*>)""", RegexOption.IGNORE_CASE)
        .findAll(this)
        .toList()
    val target = items.firstOrNull { match ->
        match.value.iosXmlAttribute("properties")
            ?.split(Regex("""\s+"""))
            ?.any { it.equals("cover-image", ignoreCase = true) } == true
    } ?: items.firstOrNull { match ->
        match.value.iosXmlAttribute("id")?.equals(preferredId, ignoreCase = true) == true
    } ?: items.firstOrNull { match ->
        match.value.iosXmlAttribute("id")?.equals("cover-image", ignoreCase = true) == true ||
            match.value.iosXmlAttribute("id")?.equals("cover", ignoreCase = true) == true
    }
    val id = target?.value?.iosXmlAttribute("id")?.takeIf(String::isNotBlank) ?: preferredId
    val existingProperties = target?.value?.iosXmlAttribute("properties")
        ?.split(Regex("""\s+"""))
        ?.filter(String::isNotBlank)
        .orEmpty()
    val properties = (existingProperties + "cover-image").distinctBy(String::lowercase)
    val extension = href.substringAfterLast('.', "").lowercase()
    val mediaType = when (extension) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        else -> "application/octet-stream"
    }
    val replacement = buildString {
        append("<item id=\"").append(id.escapeIosXmlAttribute())
        append("\" href=\"").append(href.escapeIosXmlAttribute())
        append("\" media-type=\"").append(mediaType)
        append("\" properties=\"").append(properties.joinToString(" ").escapeIosXmlAttribute())
        append("\"/>")
    }
    return if (target == null) this + replacement else replaceRange(target.range, replacement)
}

private fun String.findIosEpubCoverPath(opfPath: String): String? {
    val coverId = iosMetaContent("cover")
    val items = Regex("""<item\b[^>]*(?:/>|>[\s\S]*?</item\s*>)""", RegexOption.IGNORE_CASE)
        .findAll(this)
        .map { it.value }
        .toList()
    val item = items.firstOrNull {
        coverId != null && it.iosXmlAttribute("id") == coverId
    } ?: items.firstOrNull {
        it.iosXmlAttribute("properties")
            ?.split(Regex("""\s+"""))
            ?.any { property -> property.equals("cover-image", ignoreCase = true) } == true
    } ?: items.firstOrNull {
        it.iosXmlAttribute("media-type")?.startsWith("image/", ignoreCase = true) == true &&
            it.iosXmlAttribute("href")?.contains("cover", ignoreCase = true) == true
    }
    val href = item?.iosXmlAttribute("href")?.trim()?.trimStart('/')?.takeIf(String::isNotBlank)
        ?: return null
    val parent = opfPath.substringBeforeLast('/', "")
    return (if (parent.isBlank() || href.contains("://")) href else "$parent/$href")
        .normalizeIosZipPathSegments()
}

private fun String.iosMetaContent(name: String): String? {
    val tag = Regex(
        """<meta\b(?=[^>]*\bname\s*=\s*["']${Regex.escape(name)}["'])[^>]*>""",
        RegexOption.IGNORE_CASE,
    ).find(this)?.value ?: return null
    return tag.iosXmlAttribute("content")?.decodeIosXmlEntities()?.trim()?.takeIf(String::isNotBlank)
}

private fun String.escapeIosXmlText(): String = replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

private fun String.escapeIosXmlAttribute(): String = escapeIosXmlText()
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

private fun Double.formatIosSeriesIndex(): String =
    if (this % 1.0 == 0.0) toInt().toString() else toString().trimEnd('0').trimEnd('.')

internal fun writeIosZipArchive(
    destinationPath: String,
    orderedEntries: List<String>,
    bytesForPath: (String) -> ByteArray?,
) {
    val writer = archive_write_new() ?: error("Could not create EPUB ZIP writer.")
    try {
        checkArchiveResult(archive_write_set_format_zip(writer), writer, "configure EPUB ZIP writer")
        // archive_write_set_options only accepts ARCHIVE_STATE_NEW (before open).
        // Per-entry compression must use the zip-specific setters, which allow
        // HEADER/DATA so mimetype can stay STORED while other entries DEFLATE.
        checkArchiveResult(
            archive_write_zip_set_compression_store(writer),
            writer,
            "configure EPUB ZIP compression",
        )
        checkArchiveResult(
            archive_write_open_filename(writer, destinationPath),
            writer,
            "open rewritten EPUB",
        )
        orderedEntries.forEach { path ->
            checkArchiveResult(
                if (path == "mimetype") {
                    archive_write_zip_set_compression_store(writer)
                } else {
                    archive_write_zip_set_compression_deflate(writer)
                },
                writer,
                "configure EPUB ZIP entry compression",
            )
            val bytes = bytesForPath(path) ?: error("EPUB ZIP entry is unreadable: $path")
            val entry = archive_entry_new() ?: error("Could not create EPUB ZIP entry.")
            try {
                archive_entry_set_pathname(entry, path)
                archive_entry_set_filetype(entry, AE_IFREG.toUInt())
                archive_entry_set_perm(entry, 0x1A4.toUShort())
                archive_entry_set_size(entry, bytes.size.toLong())
                checkArchiveResult(archive_write_header(writer, entry), writer, "write EPUB ZIP entry header")
                if (bytes.isNotEmpty()) {
                    val written = bytes.usePinned { pinned ->
                        archive_write_data(writer, pinned.addressOf(0), bytes.size.convert())
                    }
                    require(written == bytes.size.toLong()) {
                        "Could not write the complete EPUB ZIP entry: $path"
                    }
                }
            } finally {
                archive_entry_free(entry)
            }
        }
        checkArchiveResult(archive_write_close(writer), writer, "close rewritten EPUB")
    } finally {
        archive_write_free(writer)
    }
}

private fun checkArchiveResult(result: Int, archive: kotlinx.cinterop.CPointer<cnames.structs.archive>, action: String) {
    if (result >= ARCHIVE_OK) return
    val detail = archive_error_string(archive)?.toKString()
    error("Could not $action${detail?.let { ": $it" }.orEmpty()}")
}

private data class IosZipEntry(
    val path: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val crc32: UInt,
    val localHeaderOffset: Long
)

private fun parseZipEntries(bytes: ByteArray): Map<String, IosZipEntry> {
    val eocdOffset = bytes.findZipEndOfCentralDirectory()
        ?: error("EPUB ZIP central directory was not found")
    val diskNumber = bytes.u16(eocdOffset + 4)
    val centralDisk = bytes.u16(eocdOffset + 6)
    require(diskNumber == 0 && centralDisk == 0) { "Multi-disk EPUB ZIP archives are not supported" }

    val entriesOnDisk = bytes.u16(eocdOffset + 8)
    var entryCount = bytes.u16(eocdOffset + 10).toLong()
    require(entriesOnDisk == 0xFFFF || entriesOnDisk.toLong() == entryCount) {
        "Multi-disk EPUB ZIP archives are not supported"
    }
    var centralSize = bytes.u32(eocdOffset + 12)
    var centralOffset = bytes.u32(eocdOffset + 16)
    if (entryCount == 0xFFFFL || centralSize == ZipUInt32Sentinel || centralOffset == ZipUInt32Sentinel) {
        val locatorOffset = eocdOffset - 20
        bytes.requireSignature(locatorOffset, Zip64LocatorSignature, "ZIP64 locator")
        require(bytes.u32(locatorOffset + 4) == 0L && bytes.u32(locatorOffset + 16) == 1L) {
            "Multi-disk ZIP64 EPUB archives are not supported"
        }
        val zip64Offset = bytes.u64(locatorOffset + 8).checkedInt("ZIP64 directory offset")
        bytes.requireSignature(zip64Offset, Zip64EndOfCentralDirectorySignature, "ZIP64 central directory")
        require(bytes.u32(zip64Offset + 16) == 0L && bytes.u32(zip64Offset + 20) == 0L) {
            "Multi-disk ZIP64 EPUB archives are not supported"
        }
        entryCount = bytes.u64(zip64Offset + 32)
        centralSize = bytes.u64(zip64Offset + 40)
        centralOffset = bytes.u64(zip64Offset + 48)
    }
    require(entryCount in 0..ZipMaximumEntries) { "EPUB ZIP has an unreasonable number of entries: $entryCount" }
    require(centralSize in 0..ZipMaximumCentralDirectoryBytes) { "EPUB ZIP central directory is too large" }
    require(centralOffset >= 0 && centralOffset + centralSize >= centralOffset && centralOffset + centralSize <= eocdOffset.toLong()) {
        "EPUB ZIP central directory exceeds archive bounds"
    }

    val output = linkedMapOf<String, IosZipEntry>()
    var totalUncompressedSize = 0L
    var cursor = centralOffset.checkedInt("central directory offset")
    repeat(entryCount.toInt()) {
        bytes.requireSignature(cursor, ZipCentralHeaderSignature, "central directory entry")
        val flags = bytes.u16(cursor + 8)
        require(flags and ZipEncryptedFlag == 0) { "Encrypted EPUB ZIP entries are not supported" }
        val method = bytes.u16(cursor + 10)
        val checksum = bytes.u32(cursor + 16).toUInt()
        var compressedSize = bytes.u32(cursor + 20)
        var uncompressedSize = bytes.u32(cursor + 24)
        val nameLength = bytes.u16(cursor + 28)
        val extraLength = bytes.u16(cursor + 30)
        val commentLength = bytes.u16(cursor + 32)
        var localOffset = bytes.u32(cursor + 42)
        val nameStart = cursor + 46
        val extraStart = nameStart + nameLength
        val entryEnd = extraStart + extraLength + commentLength
        require(nameStart >= 0 && entryEnd <= bytes.size) { "EPUB ZIP central entry exceeds archive bounds" }
        val rawName = bytes.copyOfRange(nameStart, nameStart + nameLength).decodeZipEntryName(flags)

        if (compressedSize == ZipUInt32Sentinel || uncompressedSize == ZipUInt32Sentinel || localOffset == ZipUInt32Sentinel) {
            val zip64 = bytes.parseZip64Extra(extraStart, extraLength)
            var valueIndex = 0
            if (uncompressedSize == ZipUInt32Sentinel) uncompressedSize = zip64.getOrElse(valueIndex++) { error("Missing ZIP64 uncompressed size") }
            if (compressedSize == ZipUInt32Sentinel) compressedSize = zip64.getOrElse(valueIndex++) { error("Missing ZIP64 compressed size") }
            if (localOffset == ZipUInt32Sentinel) localOffset = zip64.getOrElse(valueIndex) { error("Missing ZIP64 local offset") }
        }
        require(uncompressedSize <= ZipMaximumEntryBytes) { "EPUB ZIP entry is too large: $rawName" }
        require(totalUncompressedSize <= ZipMaximumTotalUncompressedBytes - uncompressedSize) {
            "EPUB ZIP expands beyond the supported size"
        }
        totalUncompressedSize += uncompressedSize
        val normalized = normalizeIosZipPath(rawName)
        if (normalized != null && !rawName.endsWith('/')) {
            output[normalized.lowercase()] = IosZipEntry(
                path = normalized,
                compressionMethod = method,
                compressedSize = compressedSize,
                uncompressedSize = uncompressedSize,
                crc32 = checksum,
                localHeaderOffset = localOffset
            )
        }
        cursor = entryEnd
    }
    require(output.isNotEmpty()) { "EPUB ZIP contains no files" }
    return output
}

private fun ByteArray.parseZip64Extra(offset: Int, length: Int): List<Long> {
    var cursor = offset
    val end = offset + length
    while (cursor + 4 <= end) {
        val headerId = u16(cursor)
        val dataSize = u16(cursor + 2)
        val dataStart = cursor + 4
        val dataEnd = dataStart + dataSize
        require(dataEnd <= end) { "Malformed EPUB ZIP extra field" }
        if (headerId == Zip64ExtraHeaderId) {
            val values = mutableListOf<Long>()
            var valueCursor = dataStart
            while (valueCursor + 8 <= dataEnd) {
                values += u64(valueCursor)
                valueCursor += 8
            }
            return values
        }
        cursor = dataEnd
    }
    return emptyList()
}

private fun inflateRawZipEntry(compressed: ByteArray, expectedSize: Int): ByteArray {
    if (expectedSize == 0) return ByteArray(0)
    require(compressed.isNotEmpty()) { "Compressed EPUB ZIP entry is empty" }
    val output = ByteArray(expectedSize)
    compressed.usePinned { inputPinned ->
        output.usePinned { outputPinned ->
            memScoped {
                val stream = alloc<z_stream>()
                stream.next_in = inputPinned.addressOf(0).reinterpret()
                stream.avail_in = compressed.size.convert()
                stream.total_in = 0uL
                stream.next_out = outputPinned.addressOf(0).reinterpret()
                stream.avail_out = output.size.convert()
                stream.total_out = 0uL
                stream.msg = null
                stream.state = null
                stream.zalloc = null
                stream.zfree = null
                stream.opaque = null
                stream.data_type = 0
                stream.adler = 0uL
                stream.reserved = 0uL
                val initialized = inflateInit2(stream.ptr, -MAX_WBITS)
                require(initialized == Z_OK) { "Could not initialize EPUB ZIP decompression: $initialized" }
                try {
                    val result = inflate(stream.ptr, Z_FINISH)
                    require(result == Z_STREAM_END) { "Could not decompress EPUB ZIP entry: $result" }
                    require(stream.total_out.toLong() == expectedSize.toLong()) { "EPUB ZIP decompression produced the wrong size" }
                } finally {
                    inflateEnd(stream.ptr)
                }
            }
        }
    }
    return output
}

/**
 * A linked-folder book stores a provider ref rather than an app-managed path,
 * so the shared resolver unwraps it. The basename fallback below is a repair
 * path for legacy relative imports and must never run for a provider ref: the
 * ref is not a filesystem path, so a stale one would otherwise silently
 * resolve to an unrelated same-named file under Imports/ and read the wrong
 * book.
 */
internal fun String?.resolveIosEpubSourcePath(): String? {
    if (SharedIosBookSourceRef.isProviderRef(this)) {
        return resolveIosFolderBookPath(this)
    }
    val candidate = resolveIosReadablePath() ?: return null
    if (NSFileManager.defaultManager.fileExistsAtPath(candidate)) return candidate
    val fileName = candidate.substringAfterLast('/').takeIf(String::isNotBlank) ?: return null
    val appSupport = NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask
    ).firstOrNull() as? NSURL
    val importCandidate = appSupport?.URLByAppendingPathComponent("Imports", isDirectory = true)
        ?.URLByAppendingPathComponent(fileName, isDirectory = false)
        ?.path
    val documentsCandidate = (NSFileManager.defaultManager.URLsForDirectory(
        directory = NSDocumentDirectory,
        inDomains = NSUserDomainMask
    ).firstOrNull() as? NSURL)
        ?.URLByAppendingPathComponent(fileName, isDirectory = false)
        ?.path
    return listOfNotNull(importCandidate, documentsCandidate)
        .firstOrNull(NSFileManager.defaultManager::fileExistsAtPath)
}

internal fun String.readIosFileBytes(): ByteArray {
    val data = NSFileManager.defaultManager.contentsAtPath(this) ?: error("Could not read EPUB file: $this")
    require(data.length <= ZipMaximumArchiveBytes.toULong()) { "EPUB file is too large" }
    return data.toIosByteArray()
}

/**
 * Scoped byte read for either a provider ref or a plain path. Provider refs
 * hold Swift scope for the whole read (SAF parity); plain paths read direct.
 * Null when unreachable — callers report "unavailable" and keep the row.
 */
internal fun readIosBookBytes(pathOrRef: String?): ByteArray? {
    val value = pathOrRef?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (SharedIosBookSourceRef.isProviderRef(value)) {
        return readIosFolderBookBytes(value)?.also {
            require(it.size.toULong() <= ZipMaximumArchiveBytes.toULong()) { "EPUB file is too large" }
        }
    }
    return runCatching { value.readIosFileBytes() }.getOrNull()
}

/**
 * Opens a zip archive holding scope for the whole byte read. Replaces the
 * resolve-then-read split that died on device between `stopAccessing` and
 * `contentsAtPath`.
 */
internal fun openIosZipArchive(pathOrRef: String?): IosZipEpubArchive? {
    val bytes = readIosBookBytes(pathOrRef) ?: return null
    return IosZipEpubArchive.fromBytes(bytes, debugName = pathOrRef ?: "<bytes>")
}

internal fun ByteArray.decodeEpubText(): String = SharedTextDecoding.decode(this)

internal object IosEpubResourceStore {
    private const val MaxBooks = 6
    private const val MaxArchives = 3

    private val lock = NSLock()
    private val paths = LinkedHashMap<String, String>()
    private val archives = LinkedHashMap<String, IosZipEpubArchive>()

    fun register(bookId: String, path: String, archive: IosZipEpubArchive? = null) {
        lock.lock()
        try {
            if (paths[bookId] != path) {
                paths[bookId] = path
                archives.remove(bookId)
            }
            if (archive != null) {
                archives[bookId] = archive
            }
            while (paths.size > MaxBooks) {
                val eldestKey = paths.keys.firstOrNull() ?: break
                paths.remove(eldestKey)
                archives.remove(eldestKey)
            }
            while (archives.size > MaxArchives) {
                val eldestKey = archives.keys.firstOrNull() ?: break
                archives.remove(eldestKey)
            }
        } finally {
            lock.unlock()
        }
    }

    fun bytesFor(bookId: String, entryPath: String): ByteArray? {
        val path = archivePathFor(bookId) ?: return null
        return runCatching { path.readBytes(entryPath) }.getOrNull()
    }

    /**
     * The store's archive for a book, or null when nothing is registered for it.
     *
     * Borrowed rather than reopened, and that is the whole reason this exists. An
     * [IosZipEpubArchive] holds the entire zip as a `ByteArray`, so opening a second one for a book
     * the reader already has open would double resident memory on a large archive — the reference
     * book is 124 MB — for the lifetime of the reader screen. A caller that only needs to *read*
     * from the book it was handed must be able to get at the instance the loader made.
     *
     * Resolves through [archivePathFor], so it opens and caches the archive when the store holds a
     * path but has not yet read through it. That indirection is not an optimisation: [archives] is a
     * *lazy* cache, and an accessor that read it directly would answer null for any book the reader
     * had opened but not yet read from — which is every book at the moment narration starts.
     */
    fun registeredArchive(bookId: String): IosZipEpubArchive? = archivePathFor(bookId)

    /**
     * The store's archive at [path], whichever book registered it, or null.
     *
     * The path-keyed form of [registeredArchive], for a caller that was handed a file path rather
     * than a book id. Media overlays reach the reader that way: the session knows where the book is
     * on disk, not what it is called in the library.
     *
     * Matching on the registered path rather than opening one is the point — a book whose archive is
     * not resident has no narration, which `RS §9` explicitly allows a reader to report by simply
     * not offering the feature.
     */
    fun registeredArchiveAtPath(path: String): IosZipEpubArchive? {
        val bookId = lock.lockWithResult {
            paths.entries.firstOrNull { it.value == path }?.key
        } ?: return null
        return archivePathFor(bookId)
    }

    /**
     * The store's archive for [bookId], opening and caching one if only the path is registered.
     *
     * Cached under the same [MaxArchives] bound and the same staleness check as the read path, so a
     * caller arriving by path cannot leave a second copy of a large book resident.
     *
     * Opens via [openIosZipArchive] so linked-folder refs re-acquire scope;
     * a bare `IosZipEpubArchive(path)` on a scope-dead resolved path is the
     * device-only failure this store exists to avoid.
     */
    private fun archivePathFor(bookId: String): IosZipEpubArchive? {
        // Read the cache directly rather than through registeredArchive, which resolves here.
        lock.lockWithResult { archives[bookId] }?.let { return it }
        val path = lock.lockWithResult { paths[bookId] } ?: return null
        val archive = runCatching { openIosZipArchive(path) }.getOrNull() ?: return null
        lock.lock()
        try {
            if (paths[bookId] == path) {
                archives[bookId] = archive
                while (archives.size > MaxArchives) {
                    val eldestKey = archives.keys.firstOrNull() ?: break
                    archives.remove(eldestKey)
                }
            }
        } finally {
            lock.unlock()
        }
        return archive
    }

    fun clear() {
        lock.lock()
        try {
            paths.clear()
            archives.clear()
        } finally {
            lock.unlock()
        }
    }
}

private inline fun <T> NSLock.lockWithResult(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

private fun ByteArray.decodeZipEntryName(flags: Int): String {
    val decoded = decodeToString()
    if ('\uFFFD' !in decoded || flags and ZipUtf8Flag != 0) return decoded
    return buildString(size) { this@decodeZipEntryName.forEach { append((it.toInt() and 0xFF).toChar()) } }
}

private fun normalizeIosZipPath(path: String): String? {
    val parts = ArrayDeque<String>()
    path.replace('\\', '/').split('/').forEach { part ->
        when (part) {
            "", "." -> Unit
            ".." -> if (parts.isEmpty()) return null else parts.removeLast()
            else -> {
                if ('\u0000' in part) return null
                parts.addLast(part)
            }
        }
    }
    return parts.joinToString("/").takeIf(String::isNotBlank)
}

private fun ByteArray.u16(offset: Int): Int {
    require(offset >= 0 && offset + 2 <= size) { "Unexpected end of EPUB ZIP" }
    return (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)
}

private fun ByteArray.u32(offset: Int): Long {
    require(offset >= 0 && offset + 4 <= size) { "Unexpected end of EPUB ZIP" }
    return (u16(offset).toLong() or (u16(offset + 2).toLong() shl 16)) and 0xFFFF_FFFFL
}

private fun ByteArray.u64(offset: Int): Long {
    val low = u32(offset)
    val high = u32(offset + 4)
    require(high <= 0x7FFF_FFFFL) { "EPUB ZIP64 value exceeds supported range" }
    return low or (high shl 32)
}

private fun ByteArray.findZipEndOfCentralDirectory(): Int? {
    val minimum = (size - ZipMaximumCommentLength - 22).coerceAtLeast(0)
    for (offset in (size - 22).coerceAtLeast(0) downTo minimum) {
        if (
            u32(offset) == ZipEndOfCentralDirectorySignature &&
            offset + 22 + u16(offset + 20) == size
        ) {
            return offset
        }
    }
    return null
}

private fun ByteArray.requireSignature(offset: Int, signature: Long, label: String) {
    require(offset >= 0 && offset + 4 <= size && u32(offset) == signature) { "Malformed EPUB ZIP $label" }
}

private fun Long.checkedInt(label: String): Int {
    require(this in 0..Int.MAX_VALUE.toLong()) { "EPUB ZIP $label exceeds supported range" }
    return toInt()
}

private fun ByteArray.crc32(): UInt {
    if (isEmpty()) return 0u
    return usePinned { pinned ->
        crc32(0uL, pinned.addressOf(0).reinterpret(), size.convert()).toUInt()
    }
}

private const val ZipLocalHeaderSignature = 0x04034B50L
private const val ZipCentralHeaderSignature = 0x02014B50L
private const val ZipEndOfCentralDirectorySignature = 0x06054B50L
private const val Zip64EndOfCentralDirectorySignature = 0x06064B50L
private const val Zip64LocatorSignature = 0x07064B50L
private const val ZipUInt32Sentinel = 0xFFFF_FFFFL
private const val Zip64ExtraHeaderId = 0x0001
private const val ZipMethodStored = 0
private const val ZipMethodDeflate = 8
private const val ZipEncryptedFlag = 0x0001
private const val ZipUtf8Flag = 0x0800
private const val ZipMaximumCommentLength = 65_535
private const val ZipMaximumEntries = 100_000L
private const val ZipMaximumCentralDirectoryBytes = 128L * 1024L * 1024L
private const val ZipMaximumEntryBytes = 512L * 1024L * 1024L
private const val ZipMaximumTotalUncompressedBytes = 1L * 1024L * 1024L * 1024L
private const val ZipMaximumArchiveBytes = 1L * 1024L * 1024L * 1024L
private const val IosMaximumComicImageBytes = 128L * 1024L * 1024L
private const val IosMaximumComicInfoBytes = 512L * 1024L
