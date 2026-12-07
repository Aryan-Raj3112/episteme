@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.ios

import com.aryan.reader.shared.SyncedFolder
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.opds.OpdsAcquisition
import com.aryan.reader.shared.opds.OpdsAuthor
import com.aryan.reader.shared.opds.OpdsCatalog
import com.aryan.reader.shared.opds.OpdsEntry
import com.aryan.reader.shared.opds.OpdsFacet
import com.aryan.reader.shared.opds.OpdsFeed
import com.aryan.reader.shared.opds.OpdsStreamReference
import com.aryan.reader.shared.opds.SharedOpdsAcquisition
import com.aryan.reader.shared.opds.SharedOpdsCatalogs
import com.aryan.reader.shared.opds.SharedOpdsDownloadLocation
import com.aryan.reader.shared.opds.SharedOpdsDownloadLocationCodec
import com.aryan.reader.shared.opds.SharedOpdsDownloadNamer
import com.aryan.reader.shared.opds.SharedOpdsRepository
import com.aryan.reader.shared.opds.SharedOpdsResumableDownload
import com.aryan.reader.shared.opds.SharedOpdsStreamRequest
import com.aryan.reader.shared.opds.SharedOpdsTransferProgress
import com.aryan.reader.shared.opds.SharedOpdsText
import com.aryan.reader.shared.reader.SharedLruMemoryCache
import com.aryan.reader.shared.reader.sharedSha256Hex
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.pin
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.Foundation.NSData
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableData
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLCredentialPersistence
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.HTTPMethod
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.appendData
import platform.Foundation.closeFile
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataWithLength
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.lastPathComponent
import platform.Foundation.readDataOfLength
import platform.Foundation.setValue
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.Foundation.writeData
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.roundToLong

private const val ProgressUpdateIntervalMs = 200L
private const val DownloadResourceTimeoutSeconds = 24.0 * 60.0 * 60.0

internal class IosOpdsRepository(
    private val folderFileAdditionHandler: (folderName: String, sourcePath: String, fileName: String) -> String? = { _, _, _ -> null },
    private val httpClient: IosOpdsHttpClient = IosUrlSessionHttpClient(),
    private val retrySleep: suspend (Long) -> Unit = { delay(it) },
) : SharedOpdsRepository {
    private val parser = IosOpdsParser()
    private val coverDataCache = SharedLruMemoryCache<String, NSData>(maxEntries = 64)
    private val coverDataCacheMutex = Mutex()
    private val streamPageCache = IosOpdsStreamPageCache()

    override fun loadCatalogs(): List<OpdsCatalog> {
        val encoded = NSUserDefaults.standardUserDefaults.stringForKey(KeyCatalogsJson)
        val decoded = SharedOpdsCatalogs.decode(encoded)
        val catalogs = decoded.ifEmpty {
            SharedOpdsCatalogs.defaultCatalogs { IosOpdsCatalogIds.next() }
        }.withUniqueIds()
        if (decoded.isEmpty() || catalogs != decoded) {
            saveCatalogs(catalogs)
        }
        return catalogs
    }

    override fun saveCatalogs(catalogs: List<OpdsCatalog>) {
        NSUserDefaults.standardUserDefaults.setObject(
            SharedOpdsCatalogs.encode(catalogs),
            forKey = KeyCatalogsJson
        )
    }

    override fun loadOpdsDownloadLocation(): SharedOpdsDownloadLocation? {
        return SharedOpdsDownloadLocationCodec.decode(
            NSUserDefaults.standardUserDefaults.stringForKey(KeyDownloadLocationJson)
        )
    }

    override fun saveOpdsDownloadLocation(location: SharedOpdsDownloadLocation?) {
        val encoded = SharedOpdsDownloadLocationCodec.encode(location)
        if (encoded == null) {
            NSUserDefaults.standardUserDefaults.removeObjectForKey(KeyDownloadLocationJson)
        } else {
            NSUserDefaults.standardUserDefaults.setObject(encoded, forKey = KeyDownloadLocationJson)
        }
    }

    override suspend fun fetchFeed(url: String, username: String?, password: String?): Result<OpdsFeed> {
        return runCatching {
            val response = fetch(url = url.trim(), username = username, password = password)
            if (response.statusCode !in 200..299) {
                error("HTTP ${response.statusCode}")
            }
            if (response.body.isBlank()) error("Empty response body")
            // Parsing runs off the main thread: large feeds must not freeze
            // the loading UI. Android parses on Dispatchers.IO for the same reason.
            withContext(Dispatchers.Default) {
                parser.parse(response.body, url)
            }
        }
    }

    override suspend fun getSearchTemplate(openSearchUrl: String, username: String?, password: String?): String? {
        return runCatching {
            val response = fetch(openSearchUrl, username, password)
            if (response.statusCode !in 200..299) return@runCatching null
            parser.extractOpenSearchTemplate(response.body, openSearchUrl)
        }.getOrNull()
    }

    suspend fun downloadBook(
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
        username: String?,
        password: String?,
        destinationFolder: SyncedFolder? = null,
        onProgress: (SharedOpdsTransferProgress) -> Unit = {},
    ): Result<IosOpdsDownloadResult> {
        return runCatching {
            val fileUrl = documentsDirectoryUrl()
                ?: error("Could not access iOS Documents directory")
            // Bare test hosts and fresh installs may resolve NSDocumentDirectory
            // without the folder existing yet; moveItemAtPath fails if missing.
            NSFileManager.defaultManager.createDirectoryAtPath(
                fileUrl.path ?: error("Could not locate Documents directory path"),
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            val temporaryDirectoryUrl = NSURL.fileURLWithPath(
                NSTemporaryDirectory().trimEnd('/'),
                isDirectory = true,
            )

            var destinationPath: String? = null
            var outputHandle: NSFileHandle? = null
            var completed = false
            try {
                val responseUrl = temporaryDirectoryUrl.URLByAppendingPathComponent(
                    uniqueFileName(
                        temporaryDirectoryUrl,
                        ".opds-download-${SharedOpdsDownloadNamer.safeFileStem(entry.title)}",
                    ),
                ) ?: error("Could not create temporary destination URL")
                destinationPath = responseUrl.path
                    ?: error("Could not locate temporary download path")
                val tempPath: String = destinationPath
                    ?: error("Could not locate temporary download path")
                fun openFreshFile() {
                    require(
                        NSFileManager.defaultManager.createFileAtPath(
                            tempPath,
                            contents = null,
                            attributes = null,
                        )
                    ) {
                        "Could not create temporary download file"
                    }
                    outputHandle = NSFileHandle.fileHandleForWritingAtPath(tempPath)
                        ?: error("Could not open temporary download file")
                }
                // Recreate the temp file so a ranged retry that the server
                // answers with 200 OK (Range ignored) can restart cleanly
                // before any byte of the new response is appended.
                fun restartFile() {
                    runCatching { outputHandle?.closeFile() }
                    outputHandle = null
                    NSFileManager.defaultManager.removeItemAtPath(tempPath, error = null)
                    openFreshFile()
                }
                openFreshFile()

                var activeUrl = acquisition.url
                var requestReferer: String? = null
                var metaRefreshHops = 0
                var finalHeaders: Map<String, String> = emptyMap()
                acquisitionLoop@ while (true) {
                var totalWritten = 0L
                var totalBytes: Long? = null
                var etag: String? = null
                var restarts = 0
                var lastProgressTimestamp = 0L
                var attempt = 0

                fun emitProgress(force: Boolean = false) {
                    val now = currentTimestamp()
                    val isFinalChunk = totalBytes != null && totalWritten >= (totalBytes ?: Long.MAX_VALUE)
                    if (force || isFinalChunk || now - lastProgressTimestamp >= ProgressUpdateIntervalMs) {
                        onProgress(SharedOpdsTransferProgress(totalWritten, totalBytes))
                        lastProgressTimestamp = now
                    }
                }

                while (true) {
                    currentCoroutineContext().ensureActive()
                    attempt += 1
                    val offset = totalWritten
                    val headers = buildMap {
                        // URLSession transparently decodes gzip, but the response's
                        // Content-Length still describes the compressed bytes. A
                        // compressed HTML interstitial then looks truncated (the
                        // Standard Ebooks page is 10,181 bytes decoded / 3,287
                        // declared), and the completeness check rejects a valid
                        // refresh before it can be followed. Identity also keeps
                        // Range offsets on the same byte representation.
                        put("Accept-Encoding", "identity")
                        requestReferer?.let { put("Referer", it) }
                        if (offset > 0L) {
                            put("Range", SharedOpdsResumableDownload.rangeHeader(offset))
                            etag?.let { put("If-Range", it) }
                        }
                    }
                    var attemptStatus = 0
                    var attemptHeaders: Map<String, String> = emptyMap()
                    var callbackError: Throwable? = null
                    var discardBody = false
                    try {
                        val transport = httpClient.fetch(
                            url = activeUrl,
                            username = username,
                            password = password,
                            headers = headers,
                            resourceTimeoutSeconds = DownloadResourceTimeoutSeconds,
                            onResponse = { status, responseHeaders ->
                                // Runs on the URL session thread: never throw
                                // across to the ObjC runtime, capture instead.
                                runCatching {
                                    attemptStatus = status
                                    attemptHeaders = responseHeaders
                                    // Error pages share no bytes with the book:
                                    // never append them to the partial file.
                                    discardBody = status != 206 && status !in 200..299
                                    when {
                                        status == 206 && offset > 0L -> {
                                            val firstByte = SharedOpdsResumableDownload.parseContentRangeFirstByte(
                                                responseHeaders.headerValue("Content-Range")
                                            )
                                            if (firstByte == 0L) {
                                                restartFile()
                                                totalWritten = 0L
                                            } else if (firstByte != null && firstByte != offset) {
                                                // Unexpected range; fall through and let the
                                                // end-of-attempt validation retry cleanly.
                                            }
                                            SharedOpdsResumableDownload.resolveTotal(
                                                statusCode = status,
                                                contentRange = responseHeaders.headerValue("Content-Range"),
                                                contentLength = SharedOpdsResumableDownload.parseContentLength(
                                                    responseHeaders.headerValue("Content-Length")
                                                ),
                                                offset = totalWritten,
                                            )?.let { totalBytes = it }
                                            responseHeaders.headerValue("ETag")?.let { etag = it }
                                        }
                                        status in 200..299 && status != 206 && offset > 0L -> {
                                            // Server ignored Range: the bytes arriving
                                            // below are the full representation, so
                                            // restart before appending anything.
                                            if (restarts < SharedOpdsResumableDownload.MaxRestarts) {
                                                restarts += 1
                                            }
                                            restartFile()
                                            totalWritten = 0L
                                            totalBytes = SharedOpdsResumableDownload.parseContentLength(
                                                responseHeaders.headerValue("Content-Length")
                                            )
                                            responseHeaders.headerValue("ETag")?.let { etag = it }
                                        }
                                        status in 200..299 -> {
                                            totalBytes = SharedOpdsResumableDownload.resolveTotal(
                                                statusCode = status,
                                                contentRange = responseHeaders.headerValue("Content-Range"),
                                                contentLength = SharedOpdsResumableDownload.parseContentLength(
                                                    responseHeaders.headerValue("Content-Length")
                                                ),
                                                offset = 0L,
                                            )
                                            responseHeaders.headerValue("ETag")?.let { etag = it }
                                        }
                                        else -> Unit
                                    }
                                    emitProgress()
                                }.onFailure { callbackError = it }
                            },
                            onData = { data, _, _ ->
                                runCatching {
                                    if (!discardBody) {
                                        val handle = outputHandle ?: error("Download file is closed")
                                        handle.writeData(data)
                                        totalWritten += data.length.toLong()
                                        emitProgress()
                                    }
                                }.onFailure { callbackError = it }
                            },
                        )
                        callbackError?.let { throw it }
                        transport.error?.let { nsError ->
                            throw IosOpdsNetworkException(nsError)
                        }
                        val status = transport.transportStatusCode()
                            .takeIf { it != 0 } ?: attemptStatus.takeIf { it != 0 } ?: 200
                        val responseHeaders = transport.transportHeaders()
                            .takeIf { it.isNotEmpty() } ?: attemptHeaders
                        finalHeaders = responseHeaders
                        when {
                            status == 416 && offset > 0L -> {
                                // Range not satisfiable: the representation likely
                                // changed. Restart once, then fail if it persists.
                                if (restarts < SharedOpdsResumableDownload.MaxRestarts && attempt < SharedOpdsResumableDownload.MaxAttempts) {
                                    restarts += 1
                                    restartFile()
                                    totalWritten = 0L
                                    totalBytes = null
                                    etag = null
                                    retrySleep(
                                        SharedOpdsResumableDownload.retryDelayMs(
                                            attempt,
                                            SharedOpdsResumableDownload.parseRetryAfterMs(
                                                responseHeaders.headerValue("Retry-After")
                                            )
                                        )
                                    )
                                    continue
                                }
                                error("HTTP $status")
                            }
                            status in 200..299 || status == 206 -> {
                                if (totalBytes != null && totalWritten < totalBytes!!) {
                                    if (attempt >= SharedOpdsResumableDownload.MaxAttempts) {
                                        error("Incomplete download: received $totalWritten of $totalBytes bytes")
                                    }
                                    retrySleep(
                                        SharedOpdsResumableDownload.retryDelayMs(attempt, null)
                                    )
                                    continue
                                }
                                emitProgress(force = true)
                                break
                            }
                            SharedOpdsResumableDownload.isRetryableHttpStatus(status) -> {
                                if (attempt >= SharedOpdsResumableDownload.MaxAttempts) error("HTTP $status")
                                retrySleep(
                                    SharedOpdsResumableDownload.retryDelayMs(
                                        attempt,
                                        SharedOpdsResumableDownload.parseRetryAfterMs(
                                            responseHeaders.headerValue("Retry-After")
                                        )
                                    )
                                )
                                continue
                            }
                            else -> error("HTTP $status")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IosOpdsNetworkException) {
                        if (e.isCancelled) throw CancellationException(e.message)
                        if (!SharedOpdsResumableDownload.isRetryableNetworkError(e.domain, e.code)) throw e
                        if (attempt >= SharedOpdsResumableDownload.MaxAttempts) throw e
                        retrySleep(SharedOpdsResumableDownload.retryDelayMs(attempt, null))
                        continue
                    }
                }

                if (totalWritten == 0L) error("Empty response body")
                if (totalBytes != null && totalWritten != totalBytes) {
                    error("Incomplete download: received $totalWritten of $totalBytes bytes")
                }
                runCatching { outputHandle?.closeFile() }
                outputHandle = null

                val htmlPrefix = runCatching {
                    readFilePrefix(tempPath, MaxMetaRefreshInspectBytes)
                }.getOrDefault("")
                if (SharedOpdsAcquisition.looksLikeHtmlPrefix(htmlPrefix)) {
                    val metaTarget = SharedOpdsAcquisition.metaRefreshUrl(htmlPrefix)
                    if (metaTarget == null) {
                        error("The server returned a web page instead of a book")
                    }
                    if (metaRefreshHops >= SharedOpdsAcquisition.MaxMetaRefreshHops) {
                        error("Too many download redirects")
                    }
                    val nextUrl = SharedOpdsAcquisition.resolveUrl(activeUrl, metaTarget)
                        ?: error("Download link pointed to an unsupported URL")
                    metaRefreshHops += 1
                    requestReferer = activeUrl
                    activeUrl = nextUrl
                    restartFile()
                    finalHeaders = emptyMap()
                    continue@acquisitionLoop
                }
                break@acquisitionLoop
                }

                val extension = SharedOpdsDownloadNamer.resolveExtension(
                    acquisition = acquisition,
                    contentDisposition = finalHeaders.headerValue("Content-Disposition"),
                    urlPathSegment = activeUrl.substringBefore('?').substringBefore('#').substringAfterLast('/'),
                )
                val fileName = SharedOpdsDownloadNamer.cleanFileName(entry.title, extension)

                if (destinationFolder != null) {
                    val managedPath = folderFileAdditionHandler(
                        destinationFolder.name,
                        destinationPath,
                        fileName,
                    )
                    if (managedPath != null) {
                        NSFileManager.defaultManager.removeItemAtPath(destinationPath, error = null)
                        completed = true
                        return@runCatching IosOpdsDownloadResult(
                            book = IosDownloadedOpdsBook(
                                name = fileName,
                                path = managedPath,
                            ),
                            folderName = destinationFolder.name,
                        )
                    }
                } else {
                    val finalUrl = fileUrl.URLByAppendingPathComponent(
                        uniqueFileName(fileUrl, fileName),
                    ) ?: error("Could not create destination URL")
                    val finalPath = finalUrl.path ?: error("Could not locate destination path")
                    if (finalPath != destinationPath) {
                        if (!NSFileManager.defaultManager.moveItemAtPath(destinationPath, toPath = finalPath, error = null)) {
                            error("Could not save downloaded file")
                        }
                        destinationPath = finalPath
                    }
                    completed = true
                    return@runCatching IosOpdsDownloadResult(
                        book = IosDownloadedOpdsBook(
                            name = finalUrl.lastPathComponent ?: fileName,
                            path = finalPath,
                        ),
                    )
                }

                // Match Android's behavior: if a configured folder handler cannot
                // accept the file, keep the download usable in app storage.
                val fallbackUrl = fileUrl.URLByAppendingPathComponent(
                    uniqueFileName(fileUrl, fileName),
                ) ?: error("Could not create destination URL")
                val fallbackPath = fallbackUrl.path ?: error("Could not locate destination path")
                if (fallbackPath != destinationPath) {
                    if (!NSFileManager.defaultManager.moveItemAtPath(destinationPath, toPath = fallbackPath, error = null)) {
                        error("Could not save downloaded file")
                    }
                    destinationPath = fallbackPath
                }
                completed = true
                IosOpdsDownloadResult(
                    book = IosDownloadedOpdsBook(
                        name = fallbackUrl.lastPathComponent ?: fileName,
                        path = fallbackPath,
                    ),
                )
            } finally {
                outputHandle?.closeFile()
                if (!completed) {
                    destinationPath?.let { path ->
                        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
                    }
                }
            }
        }
    }

    internal suspend fun fetchCoverData(
        url: String,
        username: String?,
        password: String?,
    ): NSData? {
        val cacheKey = listOf(url, username.orEmpty(), password.orEmpty()).joinToString("\u0000")
        coverDataCacheMutex.withLock {
            coverDataCache[cacheKey]
        }?.let { return it }
        val response = fetch(url, username, password)
        val data = response.data.takeIf { response.statusCode in 200..299 }
        if (data != null) {
            coverDataCacheMutex.withLock {
                coverDataCache[cacheKey] = data
            }
        }
        return data
    }

    internal suspend fun fetchStreamPageData(
        reference: OpdsStreamReference,
        pageIndex: Int,
        maxWidth: Int = SharedOpdsStreamRequest.DefaultMaxWidth,
    ): IosOpdsStreamPageData? {
        if (pageIndex !in 0 until reference.count) return null
        val catalog = reference.catalogId
            ?.let { catalogId -> loadCatalogs().firstOrNull { it.id == catalogId } }
        val cacheKey = streamPageCacheKey(reference, pageIndex, maxWidth, catalog)
        streamPageCache.read(cacheKey)?.let { bytes ->
            return IosOpdsStreamPageData(bytes = bytes, mimeType = detectImageMimeType(bytes))
        }

        val url = SharedOpdsStreamRequest.buildPageUrl(
            reference = reference,
            pageIndex = pageIndex,
            maxWidth = maxWidth,
        )
        val response = fetchBinary(url, catalog?.username, catalog?.password)
        val data = response.data?.toByteArray()
            ?.takeIf { it.isNotEmpty() }
            ?.takeIf { response.statusCode in 200..299 }
            ?: return null
        streamPageCache.write(cacheKey, data)
        return IosOpdsStreamPageData(
            bytes = data,
            mimeType = response.headerValue("Content-Type")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.startsWith("image/", ignoreCase = true) }
                ?: detectImageMimeType(data),
        )
    }

    private suspend fun fetch(
        url: String,
        username: String?,
        password: String?,
        onData: ((NSData, Long, Long?) -> Unit)? = null,
    ): IosHttpResponse {
        val response = httpClient.fetch(
            url = url,
            username = username,
            password = password,
            onData = onData,
        )
        return toResponse(response.data, response.response, response.error)
    }

    private suspend fun fetchBinary(
        url: String,
        username: String?,
        password: String?,
    ): IosHttpResponse {
        val response = httpClient.fetch(
            url = url,
            username = username,
            password = password,
        )
        if (response.error != null) error(response.error.localizedDescription)
        val httpResponse = response.response as? NSHTTPURLResponse
        val headers = httpResponse?.allHeaderFields
            ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value.toString() } }
            ?.toMap()
            .orEmpty()
        return IosHttpResponse(
            statusCode = httpResponse?.statusCode?.toInt() ?: 200,
            body = "",
            data = response.data,
            headers = headers,
        )
    }

    private fun IosHttpResponse.headerValue(name: String): String? {
        return headers.entries.firstOrNull { (key, _) -> key.equals(name, ignoreCase = true) }?.value
    }

    private fun toResponse(data: NSData?, response: NSURLResponse?, error: NSError?): IosHttpResponse {
        if (error != null) error(error.localizedDescription)
        val httpResponse = response as? NSHTTPURLResponse
        val body = data?.let { NSStringFromData(it) }.orEmpty()
        val headers = httpResponse?.allHeaderFields
            ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value.toString() } }
            ?.toMap()
            .orEmpty()
        return IosHttpResponse(
            statusCode = httpResponse?.statusCode?.toInt() ?: 200,
            body = body,
            data = data,
            headers = headers
        )
    }

    private fun documentsDirectoryUrl(): NSURL? {
        return NSFileManager.defaultManager.URLsForDirectory(
            directory = NSDocumentDirectory,
            inDomains = NSUserDomainMask
        ).firstOrNull() as? NSURL
    }

    private fun uniqueFileName(directoryUrl: NSURL, preferredName: String): String {
        val stem = preferredName.substringBeforeLast('.', preferredName)
        val extension = preferredName.substringAfterLast('.', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() }
            ?.let { ".$it" }
            .orEmpty()
        // iOS volume lookups are case-insensitive in practice, but
        // fileExistsAtPath can miss a differently-cased file and moveItemAtPath
        // then fails with "file exists". Compare directory entries without case
        // so "Pride_and_Prejudice.epub" does not collide with
        // "pride_and_prejudice.epub" and the suffix is chosen up front.
        val existingNames = NSFileManager.defaultManager
            .contentsOfDirectoryAtPath(directoryUrl.path.orEmpty(), error = null)
            ?.mapNotNull { it as? String }
            ?.mapTo(mutableSetOf()) { it.lowercase() }
        var candidate = preferredName
        var suffix = 1
        while (
            existingNames?.contains(candidate.lowercase()) == true ||
            (existingNames == null && NSFileManager.defaultManager.fileExistsAtPath(
                directoryUrl.URLByAppendingPathComponent(candidate)?.path.orEmpty()
            ))
        ) {
            candidate = "${stem}_${suffix++}$extension"
        }
        return candidate
    }

    private companion object {
        private const val KeyCatalogsJson = "reader_ios_opds_catalogs_json"
        private const val KeyDownloadLocationJson = "reader_ios_opds_download_location_json"
    }
}

internal data class IosOpdsStreamPageData(
    val bytes: ByteArray,
    val mimeType: String,
)

private class IosOpdsStreamPageCache(
    private val maxMemoryEntries: Int = 32,
    private val maxDiskEntries: Int = 128,
) {
    private val memory = SharedLruMemoryCache<String, ByteArray>(maxMemoryEntries)
    private val mutex = Mutex()
    private val rootPath: String? = run {
        val cachesDirectory = NSSearchPathForDirectoriesInDomains(
            NSCachesDirectory,
            NSUserDomainMask,
            true,
        ).firstOrNull() as? String
        cachesDirectory?.let { "$it/episteme_opds_stream_pages" }?.also { root ->
            NSFileManager.defaultManager.createDirectoryAtPath(
                root,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        }
    }

    suspend fun read(key: String): ByteArray? {
        mutex.withLock { memory[key] }?.let { return it }
        val path = rootPath?.let { "$it/${sharedSha256Hex(key).take(32)}.page" } ?: return null
        val bytes = NSData.dataWithContentsOfFile(path)?.toByteArray() ?: return null
        mutex.withLock { memory[key] = bytes }
        return bytes
    }

    suspend fun write(key: String, bytes: ByteArray) {
        mutex.withLock { memory[key] = bytes }
        val root = rootPath ?: return
        val path = "$root/${sharedSha256Hex(key).take(32)}.page"
        bytes.toNSData().writeToFile(path, atomically = true)
        trimDisk()
    }

    private fun trimDisk() {
        val root = rootPath ?: return
        val fileManager = NSFileManager.defaultManager
        val files = fileManager.contentsOfDirectoryAtPath(root, error = null)
            ?.mapNotNull { it as? String }
            ?.filter { it.endsWith(".page") }
            ?.map { name ->
                val path = "$root/$name"
                val modified = (fileManager.attributesOfItemAtPath(path, error = null)
                    ?.get(NSFileModificationDate) as? platform.Foundation.NSDate)
                    ?.timeIntervalSince1970
                    ?.roundToLong()
                    ?: 0L
                path to modified
            }
            ?.sortedByDescending { it.second }
            .orEmpty()
        files.drop(maxDiskEntries).forEach { (path, _) ->
            fileManager.removeItemAtPath(path, error = null)
        }
    }
}

private fun streamPageCacheKey(
    reference: OpdsStreamReference,
    pageIndex: Int,
    maxWidth: Int,
    catalog: OpdsCatalog?,
): String {
    // Include a credential fingerprint so changing an authenticated catalog cannot
    // reuse bytes fetched for the previous account. The password is hashed before
    // it becomes part of the cache key and is never used as a file name directly.
    val catalogFingerprint = sharedSha256Hex(
        listOf(catalog?.url, catalog?.username, catalog?.password).joinToString("\u0000")
    )
    return "${reference.id}|${reference.count}|${reference.urlTemplate}|${reference.catalogId.orEmpty()}|$catalogFingerprint|$pageIndex|$maxWidth"
}

private fun detectImageMimeType(bytes: ByteArray): String {
    return when {
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
        bytes.size >= 6 && bytes.copyOfRange(0, 6).decodeToString().startsWith("GIF") -> "image/gif"
        bytes.size >= 12 && bytes.copyOfRange(0, 4).decodeToString() == "RIFF" &&
            bytes.copyOfRange(8, 12).decodeToString() == "WEBP" -> "image/webp"
        else -> "image/jpeg"
    }
}

private fun NSData.toByteArray(): ByteArray {
    val output = ByteArray(length.toInt())
    if (output.isNotEmpty()) {
        output.usePinned { pinned ->
            memcpy(pinned.addressOf(0), bytes, length)
        }
    }
    return output
}

private fun ByteArray.toNSData(): NSData {
    val data = NSMutableData.dataWithLength(size.toULong()) ?: NSMutableData()
    if (isNotEmpty()) {
        val pinned = pin()
        try {
            memcpy(data.mutableBytes, pinned.addressOf(0), size.toULong())
        } finally {
            pinned.unpin()
        }
    }
    return data
}

internal object IosOpdsCatalogIds {
    private var counter = 0

    fun next(): String {
        counter += 1
        return "ios_catalog_${currentTimestamp()}_$counter"
    }
}

private fun List<OpdsCatalog>.withUniqueIds(): List<OpdsCatalog> {
    val seen = mutableSetOf<String>()
    return map { catalog ->
        if (seen.add(catalog.id)) {
            catalog
        } else {
            var nextId: String
            do {
                nextId = IosOpdsCatalogIds.next()
            } while (!seen.add(nextId))
            catalog.copy(id = nextId)
        }
    }
}

private const val MaxMetaRefreshInspectBytes = 32 * 1024

private fun readFilePrefix(path: String, maxBytes: Int): String {
    val handle = NSFileHandle.fileHandleForReadingAtPath(path) ?: return ""
    return try {
        NSStringFromData(handle.readDataOfLength(maxBytes.toULong()))
    } finally {
        handle.closeFile()
    }
}

internal data class IosDownloadedOpdsBook(
    val name: String,
    val path: String
)

internal data class IosOpdsDownloadResult(
    val book: IosDownloadedOpdsBook,
    val folderName: String? = null
)

private data class IosHttpResponse(
    val statusCode: Int,
    val body: String,
    val data: NSData?,
    val headers: Map<String, String>
)

internal data class IosUrlSessionResponse(
    val data: NSData?,
    val response: NSURLResponse?,
    val error: NSError?,
    val statusCodeOverride: Int? = null,
    val headersOverride: Map<String, String>? = null,
)

internal class IosOpdsNetworkException(
    val domain: String?,
    val code: Long?,
    message: String,
) : Exception(message) {
    constructor(error: NSError) : this(
        domain = error.domain,
        code = error.code,
        message = error.localizedDescription,
    )

    val isCancelled: Boolean
        get() = domain == "NSURLErrorDomain" && code == -999L
}

internal fun IosUrlSessionResponse.transportStatusCode(): Int {
    statusCodeOverride?.let { return it }
    return (response as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
}

internal fun IosUrlSessionResponse.transportHeaders(): Map<String, String> {
    headersOverride?.let { return it }
    return (response as? NSHTTPURLResponse)?.allHeaderFields
        ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value.toString() } }
        ?.toMap()
        .orEmpty()
}

internal fun Map<String, String>.headerValue(name: String): String? {
    return entries.firstOrNull { (key, _) -> key.equals(name, ignoreCase = true) }?.value
}

internal interface IosOpdsHttpClient {
    suspend fun fetch(
        url: String,
        username: String?,
        password: String?,
        headers: Map<String, String> = emptyMap(),
        resourceTimeoutSeconds: Double? = null,
        onResponse: ((Int, Map<String, String>) -> Unit)? = null,
        onData: ((NSData, Long, Long?) -> Unit)? = null,
    ): IosUrlSessionResponse
}

private fun NSStringFromData(data: NSData): String {
    return platform.Foundation.NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString().orEmpty()
}

internal class IosUrlSessionHttpClient : IosOpdsHttpClient {
    override
    suspend fun fetch(
        url: String,
        username: String?,
        password: String?,
        headers: Map<String, String>,
        resourceTimeoutSeconds: Double?,
        onResponse: ((Int, Map<String, String>) -> Unit)?,
        onData: ((NSData, Long, Long?) -> Unit)?,
    ): IosUrlSessionResponse {
        val nsUrl = NSURL.URLWithString(url.trim()) ?: error("Invalid URL: $url")
        val request = NSMutableURLRequest.requestWithURL(
            URL = nsUrl,
            cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
            timeoutInterval = 45.0
        ).apply {
            HTTPMethod = "GET"
            setValue("EpistemeReader/1.0 (iOS)", forHTTPHeaderField = "User-Agent")
            headers.forEach { (name, value) ->
                setValue(value, forHTTPHeaderField = name)
            }
            basicAuthHeader(username, password)?.let { authHeader ->
                setValue(authHeader, forHTTPHeaderField = "Authorization")
            }
        }

        return suspendCancellableCoroutine { continuation ->
            val delegate = IosUrlSessionDelegate(
                username = username,
                password = password,
                onResponse = onResponse,
                onData = onData,
                onComplete = { result ->
                    if (continuation.isActive) {
                        continuation.resumeWith(result)
                    }
                }
            )
            val configuration = NSURLSessionConfiguration.defaultSessionConfiguration.apply {
                setTimeoutIntervalForRequest(45.0)
                // Book downloads can run for many minutes on slow links;
                // the default 90s resource timeout surfaced as
                // "network connection was lost". Keep short timeouts for
                // feeds/covers and use a long budget for downloads.
                setTimeoutIntervalForResource(resourceTimeoutSeconds ?: 90.0)
            }
            val session = NSURLSession.sessionWithConfiguration(
                configuration = configuration,
                delegate = delegate,
                delegateQueue = null
            )
            val task = session.dataTaskWithRequest(request)
            continuation.invokeOnCancellation {
                task.cancel()
                session.invalidateAndCancel()
            }
            task.resume()
        }
    }
}

private class IosUrlSessionDelegate(
    private val username: String?,
    private val password: String?,
    private val onResponse: ((Int, Map<String, String>) -> Unit)?,
    private val onData: ((NSData, Long, Long?) -> Unit)?,
    private val onComplete: (Result<IosUrlSessionResponse>) -> Unit
) : NSObject(), NSURLSessionDataDelegateProtocol {
    private var response: NSURLResponse? = null
    private val data = NSMutableData.dataWithLength(0u) ?: NSMutableData()
    private var receivedBytes = 0L
    private var expectedBytes: Long? = null
    private var completed = false

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (Long) -> Unit
    ) {
        response = didReceiveResponse
        expectedBytes = didReceiveResponse.expectedContentLength.takeIf { it > 0L }
        onResponse?.let { callback ->
            val httpResponse = didReceiveResponse as? NSHTTPURLResponse
            val statusCode = httpResponse?.statusCode?.toInt() ?: 200
            val headers = httpResponse?.allHeaderFields
                ?.mapNotNull { (key, value) -> (key as? String)?.let { it to value.toString() } }
                ?.toMap()
                .orEmpty()
            callback(statusCode, headers)
        }
        completionHandler(NSURLSessionResponseAllow)
    }

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveData: NSData
    ) {
        receivedBytes += didReceiveData.length.toLong()
        if (onData == null) {
            data.appendData(didReceiveData)
        } else {
            onData.invoke(didReceiveData, receivedBytes, expectedBytes)
        }
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?
    ) {
        if (completed) return
        completed = true
        onComplete(
            Result.success(
                IosUrlSessionResponse(
                    data = if (onData == null) data else null,
                    response = response,
                    error = didCompleteWithError,
                )
            )
        )
        session.finishTasksAndInvalidate()
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didReceiveChallenge: NSURLAuthenticationChallenge,
        completionHandler: (Long, NSURLCredential?) -> Unit
    ) {
        val user = username?.takeIf { it.isNotBlank() }
        if (user == null) {
            completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
            return
        }
        // Only the username is required; some servers use token-style
        // setups with an empty password. Matches the preemptive header
        // rule in basicAuthHeader and Android/Desktop stream auth.
        val credential = NSURLCredential.create(
            user = user,
            password = password.orEmpty(),
            persistence = NSURLCredentialPersistence.NSURLCredentialPersistenceForSession
        )
        completionHandler(NSURLSessionAuthChallengeUseCredential, credential)
    }
}

private fun basicAuthHeader(username: String?, password: String?): String? {
    val user = username?.takeIf { it.isNotBlank() } ?: return null
    return "Basic ${base64Encode("$user:${password.orEmpty()}".encodeToByteArray())}"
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

/** Visible for testing: feed parsing must stay linear on link-heavy catalogs. */
internal class IosOpdsParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(bodyString: String, baseUrl: String): OpdsFeed {
        val trimmed = bodyString.trimStart()
        return if (trimmed.startsWith("{")) parseOpds2(trimmed, baseUrl) else parseOpds1(trimmed, baseUrl)
    }

    fun extractOpenSearchTemplate(bodyString: String, openSearchUrl: String): String? {
        return XmlElement.findAll(bodyString, "Url")
            .mapNotNull { url ->
                val type = url.attr("type").orEmpty()
                val template = url.attr("template")
                if (
                    !template.isNullOrBlank() &&
                    (type.contains("atom+xml", ignoreCase = true) || type.contains("opds+xml", ignoreCase = true))
                ) {
                    OpenSearchTemplateCandidate(
                        template = resolveUrl(openSearchUrl, template),
                        priority = openSearchTemplatePriority(type)
                    )
                } else {
                    null
                }
            }
            .maxByOrNull { it.priority }
            ?.template
    }

    private fun parseOpds2(jsonString: String, baseUrl: String): OpdsFeed {
        val root = json.parseToJsonElement(jsonString).jsonObject
        val metadata = root.obj("metadata")
        val title = metadata?.string("title") ?: "OPDS 2.0 Feed"
        var nextUrl: String? = null
        var searchUrl: String? = null
        val facets = mutableListOf<OpdsFacet>()

        root.array("links").forEach { link ->
            val href = link.string("href")
            if (!href.isNullOrBlank()) {
                val resolved = resolveUrl(baseUrl, href)
                val rels = link.rels()
                when {
                    "next" in rels -> nextUrl = resolved
                    "search" in rels -> searchUrl = resolved
                }
            }
        }

        root.array("facets").forEach { facetObj ->
            val group = facetObj.obj("metadata")?.string("title") ?: "Filter"
            facetObj.array("links").forEach { link ->
                val href = link.string("href")
                if (!href.isNullOrBlank()) {
                    facets += OpdsFacet(
                        title = link.string("title") ?: "Facet",
                        group = group,
                        url = resolveUrl(baseUrl, href),
                        isActive = link.obj("properties")?.boolean("active") ?: false
                    )
                }
            }
        }

        val entries = mutableListOf<OpdsEntry>()
        root.array("publications").forEach { entries += parseOpds2Publication(it, baseUrl) }
        root.array("navigation").forEach { entries += parseOpds2Navigation(it, baseUrl) }
        root.array("groups").forEach { group ->
            val groupTitle = group.obj("metadata")?.string("title").orEmpty()
            group.array("navigation").forEach { entries += parseOpds2Navigation(it, baseUrl) }
            group.array("publications").forEach { entries += parseOpds2Publication(it, baseUrl) }
            group.array("links").forEach { link ->
                val href = link.string("href")
                if (!href.isNullOrBlank()) {
                    entries += OpdsEntry(
                        id = href,
                        title = link.string("title") ?: groupTitle,
                        summary = null,
                        coverUrl = null,
                        navigationUrl = resolveUrl(baseUrl, href)
                    )
                }
            }
        }
        return OpdsFeed(title, entries, nextUrl, searchUrl, facets)
    }

    private fun parseOpds2Publication(pub: JsonObject, baseUrl: String): OpdsEntry {
        val metadata = pub.obj("metadata")
        val title = metadata?.string("title") ?: "Unknown Title"
        val id = metadata?.string("identifier") ?: pub.string("id") ?: "ios_opds_${title.hashCode()}"
        var coverUrl: String? = null
        var coverPriority = Int.MIN_VALUE

        pub.array("images").forEach { image ->
            val href = image.string("href")
            if (!href.isNullOrBlank()) {
                val priority = image.coverPriority()
                if (coverUrl == null || priority > coverPriority) {
                    coverUrl = resolveUrl(baseUrl, href)
                    coverPriority = priority
                }
            }
        }

        val acquisitions = mutableListOf<OpdsAcquisition>()
        var pseCount: Int? = null
        var pseUrlTemplate: String? = null
        pub.array("links").forEach { link ->
            val href = link.string("href")
            if (!href.isNullOrBlank()) {
                val rels = link.rels()
                val type = link.string("type").orEmpty()
                if (rels.any { it.equals(PseStreamRel, ignoreCase = true) }) {
                    pseUrlTemplate = resolveUrl(baseUrl, href)
                    pseCount = link.obj("properties")?.int("numberOfItems")?.takeIf { it > 0 }
                }
                val linkCoverPriority = coverPriority(rels, type)
                if (linkCoverPriority != null && linkCoverPriority > coverPriority) {
                    coverUrl = resolveUrl(baseUrl, href)
                    coverPriority = linkCoverPriority
                }
                if (rels.any { it.contains("acquisition", ignoreCase = true) } ||
                    (rels.any { it.equals("enclosure", ignoreCase = true) } && type.isDownloadableMediaType())
                ) {
                    acquisitions += OpdsAcquisition(resolveUrl(baseUrl, href), type)
                }
            }
        }

        val series = parseOpds2Series(metadata?.obj("belongsTo"))
        return OpdsEntry(
            id = id,
            title = title,
            summary = metadata?.string("description") ?: metadata?.string("summary"),
            authors = parseOpds2Authors(metadata?.get("author"), baseUrl),
            coverUrl = coverUrl,
            acquisitions = acquisitions,
            navigationUrl = null,
            publisher = metadata?.string("publisher"),
            published = metadata?.string("published"),
            language = metadata?.string("language"),
            series = series.first,
            seriesIndex = series.second,
            categories = parseOpds2Categories(metadata?.get("subject")),
            pseCount = pseCount,
            pseUrlTemplate = pseUrlTemplate
        )
    }

    private fun parseOpds2Navigation(nav: JsonObject, baseUrl: String): OpdsEntry {
        val href = nav.string("href")
        return OpdsEntry(
            id = href.orEmpty(),
            title = nav.string("title") ?: "Unknown",
            summary = nav.string("description"),
            coverUrl = null,
            navigationUrl = href?.takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }
        )
    }

    private fun parseOpds1(xmlString: String, baseUrl: String): OpdsFeed {
        val feedBody = XmlElement.firstBody(xmlString, "feed") ?: xmlString
        val title = XmlElement.firstText(feedBody, "title").ifBlank { "OPDS Feed" }
        var nextUrl: String? = null
        var searchUrl: String? = null
        val facets = mutableListOf<OpdsFacet>()

        XmlElement.findAll(feedBody, "link").forEach { link ->
            val rel = link.attr("rel")
            val href = link.attr("href")
            val linkTitle = link.attr("title")
            when {
                rel == "next" && href != null -> nextUrl = resolveUrl(baseUrl, href)
                rel == "search" && href != null -> searchUrl = resolveUrl(baseUrl, href)
                (rel == "facet" || rel == "http://opds-spec.org/facet") && href != null && linkTitle != null -> {
                    facets += OpdsFacet(
                        title = linkTitle,
                        group = link.attr("opds:facetGroup") ?: link.attr("facetGroup") ?: "Filter",
                        url = resolveUrl(baseUrl, href),
                        isActive = link.attr("opds:activeFacet") == "true" || link.attr("activeFacet") == "true"
                    )
                }
            }
        }

        val entries = XmlElement.findAll(feedBody, "entry").map { readOpds1Entry(it.body, baseUrl) }
        return OpdsFeed(title, entries, nextUrl, searchUrl, facets)
    }

    private fun readOpds1Entry(entry: String, baseUrl: String): OpdsEntry {
        val authors = XmlElement.findAll(entry, "author").map { author ->
            OpdsAuthor(
                name = XmlElement.firstText(author.body, "name"),
                url = XmlElement.firstText(author.body, "uri").takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }
            )
        }.filter { it.name.isNotBlank() }
        val categories = XmlElement.findAll(entry, "category").mapNotNull { it.attr("label") ?: it.attr("term") }
        val acquisitions = mutableListOf<OpdsAcquisition>()
        var coverUrl: String? = null
        var coverPriority = Int.MIN_VALUE
        var navigationUrl: String? = null
        var pseCount: Int? = null
        var pseUrlTemplate: String? = null

        XmlElement.findAll(entry, "link").forEach { link ->
            val href = link.attr("href").orEmpty()
            if (href.isBlank()) return@forEach
            val rels = link.attr("rel").orEmpty().relTokens()
            val type = link.attr("type").orEmpty()
            val absoluteUrl = resolveUrl(baseUrl, href)
            if (rels.any { it.equals(PseStreamRel, ignoreCase = true) }) {
                pseUrlTemplate = absoluteUrl
                pseCount = link.attr("pse:count")?.toIntOrNull() ?: link.attr("count")?.toIntOrNull()
            }
            val linkCoverPriority = coverPriority(rels, type)
            when {
                linkCoverPriority != null -> {
                    if (linkCoverPriority > coverPriority) {
                        coverUrl = absoluteUrl
                        coverPriority = linkCoverPriority
                    }
                }
                rels.any { it.contains("acquisition", ignoreCase = true) } ||
                    (rels.any { it.equals("enclosure", ignoreCase = true) } && type.isDownloadableMediaType()) -> {
                    acquisitions += OpdsAcquisition(absoluteUrl, type)
                }
                type.contains("profile=opds-catalog", ignoreCase = true) ||
                    type.contains("application/atom+xml", ignoreCase = true) ||
                    rels.any { it == "subsection" || it == "collection" || it == "start" } -> {
                    if (navigationUrl == null) navigationUrl = absoluteUrl
                }
            }
        }

        return OpdsEntry(
            id = XmlElement.firstText(entry, "id").ifBlank { XmlElement.firstText(entry, "title") },
            title = XmlElement.firstText(entry, "title").ifBlank { "Unknown Title" },
            summary = XmlElement.firstText(entry, "summary").ifBlank { XmlElement.firstText(entry, "content") }.takeIf { it.isNotBlank() },
            authors = authors,
            coverUrl = coverUrl,
            acquisitions = acquisitions,
            navigationUrl = navigationUrl,
            publisher = XmlElement.firstText(entry, "publisher").takeIf { it.isNotBlank() },
            published = XmlElement.firstText(entry, "published").ifBlank { XmlElement.firstText(entry, "updated") }.takeIf { it.isNotBlank() },
            language = XmlElement.firstText(entry, "language").takeIf { it.isNotBlank() },
            series = XmlElement.findAll(entry, "meta").firstOrNull {
                it.attr("property") == "calibre:series" || it.attr("name") == "calibre:series"
            }?.let { it.attr("content") ?: it.text },
            seriesIndex = XmlElement.findAll(entry, "meta").firstOrNull {
                it.attr("property") == "calibre:series_index" || it.attr("name") == "calibre:series_index"
            }?.let { it.attr("content") ?: it.text },
            categories = categories,
            pseCount = pseCount,
            pseUrlTemplate = pseUrlTemplate
        )
    }

    private fun parseOpds2Authors(authorElement: JsonElement?, baseUrl: String): List<OpdsAuthor> {
        return when (authorElement) {
            is JsonArray -> authorElement.mapNotNull { parseOpds2Author(it, baseUrl) }
            null -> emptyList()
            else -> listOfNotNull(parseOpds2Author(authorElement, baseUrl))
        }
    }

    private fun parseOpds2Author(authorElement: JsonElement, baseUrl: String): OpdsAuthor? {
        authorElement.primitiveString()?.let { return OpdsAuthor(it, null) }
        val obj = authorElement.asObjectOrNull() ?: return null
        val name = obj.string("name")?.takeIf { it.isNotBlank() } ?: return null
        val uri = obj.array("links").firstOrNull()?.string("href")?.let { resolveUrl(baseUrl, it) }
        return OpdsAuthor(name, uri)
    }

    private fun parseOpds2Categories(subjectElement: JsonElement?): List<String> {
        return when (subjectElement) {
            is JsonArray -> subjectElement.mapNotNull(::parseOpds2Category)
            null -> emptyList()
            else -> listOfNotNull(parseOpds2Category(subjectElement))
        }
    }

    private fun parseOpds2Category(subjectElement: JsonElement): String? {
        subjectElement.primitiveString()?.let { return it }
        return subjectElement.asObjectOrNull()?.string("name")?.takeIf { it.isNotBlank() }
    }

    private fun parseOpds2Series(belongsTo: JsonObject?): Pair<String?, String?> {
        val seriesElement = belongsTo?.get("series") ?: return null to null
        val first = if (seriesElement is JsonArray) seriesElement.firstOrNull() else seriesElement
        first?.primitiveString()?.let { return it to null }
        val seriesObj = first?.asObjectOrNull() ?: return null to null
        val name = seriesObj.string("name")
        val index = seriesObj.get("position")?.jsonPrimitive?.doubleOrNull?.toString()?.removeSuffix(".0")
        return name to index
    }

    private fun resolveUrl(baseUrl: String, href: String): String {
        if (href.startsWith("http://") || href.startsWith("https://") || href.startsWith("opds-pse://")) return href
        val baseMatch = OriginPattern.find(baseUrl) ?: return href
        val origin = baseMatch.groupValues[1]
        val path = baseMatch.groupValues.getOrNull(2).orEmpty()
        return when {
            href.startsWith("//") -> "https:$href"
            href.startsWith("/") -> origin + href
            else -> origin + path.substringBeforeLast('/', "/") + "/" + href
        }
            .replace("http://m.gutenberg.org", "https://m.gutenberg.org")
            .replace("http://www.gutenberg.org", "https://www.gutenberg.org")
    }

    private fun JsonObject.obj(name: String): JsonObject? = get(name)?.asObjectOrNull()
    private fun JsonObject.array(name: String): List<JsonObject> {
        return runCatching { get(name)?.jsonArray?.mapNotNull { it.asObjectOrNull() }.orEmpty() }.getOrDefault(emptyList())
    }
    private fun JsonObject.string(name: String): String? = runCatching { get(name)?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.boolean(name: String): Boolean? = runCatching { get(name)?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() }.getOrNull()
    private fun JsonObject.int(name: String): Int? = runCatching { get(name)?.jsonPrimitive?.intOrNull }.getOrNull()
    private fun JsonObject.coverPriority(): Int = coverPriority(rels(), string("type").orEmpty()) ?: ImageTypeCoverPriority
    private fun JsonObject.rels(): List<String> {
        val rel = get("rel") ?: return emptyList()
        rel.primitiveString()?.let { return it.relTokens() }
        return runCatching { rel.jsonArray.mapNotNull { it.primitiveString() } }.getOrDefault(emptyList()).flatMap { it.relTokens() }
    }
    private fun JsonElement.primitiveString(): String? = runCatching { jsonPrimitive.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
    private fun JsonElement.asObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()

    private fun coverPriority(rels: List<String>, type: String): Int? {
        val normalized = rels.map { it.lowercase() }
        return when {
            normalized.any { it == "thumbnail" || it.endsWith("/thumbnail") || it.endsWith("/image/thumbnail") } -> ThumbnailCoverPriority
            normalized.any { it == "cover" || it.endsWith("/cover") || it.contains("/image") } -> GenericCoverPriority
            type.lowercase().substringBefore(';').trim().startsWith("image/") -> ImageTypeCoverPriority
            else -> null
        }
    }

    private fun openSearchTemplatePriority(type: String): Int {
        val normalized = type.lowercase()
        return when {
            normalized.contains("profile=opds-catalog") && normalized.contains("kind=acquisition") -> 4
            normalized.contains("profile=opds-catalog") -> 3
            normalized.contains("opds+xml") -> 2
            normalized.contains("atom+xml") -> 1
            else -> 0
        }
    }

    private fun String.relTokens(): List<String> = trim().split(whitespaceRegex).filter { it.isNotBlank() }
    private fun String.isDownloadableMediaType(): Boolean {
        val normalized = lowercase().substringBefore(';').trim()
        return normalized in DownloadableMediaTypes || DownloadableMediaTypeHints.any { normalized.contains(it) }
    }

    private data class OpenSearchTemplateCandidate(val template: String, val priority: Int)

    private companion object {
        private const val PseStreamRel = "http://vaemendis.net/opds-pse/stream"
        private val OriginPattern = Regex("""^(https?://[^/]+)(/.*)?$""")
        private const val ImageTypeCoverPriority = 1
        private const val GenericCoverPriority = 2
        private const val ThumbnailCoverPriority = 3
        private val DownloadableMediaTypes = setOf(
            "application/epub+zip",
            "application/kepub+zip",
            "application/pdf",
            "application/x-mobipocket-ebook",
            "application/vnd.amazon.ebook",
            "application/vnd.comicbook+zip",
            "application/vnd.comicbook-rar",
            "application/x-cbz",
            "application/x-cbr",
            "application/x-fictionbook+xml",
            "application/fb2+zip",
            "application/xhtml+xml",
            "text/html",
            "text/plain",
            "text/markdown",
            "text/x-markdown"
        )
        private val DownloadableMediaTypeHints = listOf("epub", "kepub", "mobipocket", "kindle", "azw", "fictionbook", "comicbook")
    }
}

private data class XmlElement(
    val name: String,
    val attributes: Map<String, String>,
    val body: String,
    val text: String
) {
    fun attr(name: String): String? {
        return attributes[name]
            ?: attributes.entries.firstOrNull { it.key.substringAfter(':').equals(name.substringAfter(':'), ignoreCase = true) }?.value
    }

    companion object {
        fun firstBody(xml: String, tag: String): String? = findAll(xml, tag).firstOrNull()?.body
        fun firstText(xml: String, tag: String): String = findAll(xml, tag).firstOrNull()?.text.orEmpty()

        fun findAll(xml: String, tag: String): List<XmlElement> {
            val pattern = findPattern(tag)
            return pattern.findAll(xml).map { match ->
                val name = match.groupValues[1].ifBlank { match.groupValues[3] }
                val attrs = match.groupValues[2].ifBlank { match.groupValues[4] }
                val body = match.groupValues[5]
                XmlElement(
                    name = name,
                    attributes = parseAttributes(attrs),
                    body = body,
                    text = body.stripXml().decodeXmlEntities().trim()
                )
            }.toList()
        }

        private fun parseAttributes(source: String): Map<String, String> {
            val attrs = linkedMapOf<String, String>()
            attributePattern
                .findAll(source)
                .forEach { match -> attrs[match.groupValues[1]] = match.groupValues[3].decodeXmlEntities() }
            return attrs
        }

        /**
         * Element patterns are compiled once and shared: recompiling per tag
         * cost ~230k Pattern compilations on a 1500-entry feed.
         * The immutable map is safe for concurrent parses.
         */
        private val findPatterns: Map<String, Regex> = listOf(
            "Url", "feed", "title", "link", "entry", "author", "name", "uri",
            "category", "publisher", "published", "updated", "language", "meta",
            "summary", "content", "id"
        ).associateWith(::compileFindPattern)

        private fun findPattern(tag: String): Regex {
            return findPatterns[tag] ?: compileFindPattern(tag)
        }

        private fun compileFindPattern(tag: String): Regex {
            val tagName = Regex.escape(tag)
            // Self-closing alternative first: void elements (e.g. <link/>)
            // must match immediately instead of scanning the rest of the
            // document for a closing tag that never comes.
            return Regex(
                """<([A-Za-z0-9_:-]*:?$tagName)\b([^>]*)/>|<([A-Za-z0-9_:-]*:?$tagName)\b([^>]*)>(.*?)</\3>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
        }

        private val attributePattern =
            Regex("""([A-Za-z0-9_:-]+)\s*=\s*(['"])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)
    }
}

private val whitespaceRegex = Regex("""\s+""")
private val breakRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val paragraphCloseRegex = Regex("""</p\s*>""", RegexOption.IGNORE_CASE)

private fun String.stripXml(): String {
    return SharedOpdsText.stripXmlTags(
        replace(breakRegex, "\n")
            .replace(paragraphCloseRegex, "\n\n")
    )
        .replace(whitespaceRegex, " ")
}

private fun String.decodeXmlEntities(): String {
    return replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
}
