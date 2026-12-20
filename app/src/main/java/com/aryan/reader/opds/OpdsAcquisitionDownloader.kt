package com.aryan.reader.opds

import android.content.Context
import android.net.Uri
import com.aryan.reader.R
import com.aryan.reader.shared.opds.OpdsAcquisition
import com.aryan.reader.shared.opds.OpdsCatalog
import com.aryan.reader.shared.opds.OpdsEntry
import com.aryan.reader.shared.opds.SharedOpdsDownloadNamer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Response

/**
 * Fetches one acquisition link into the app's cache.
 *
 * The catalogue screen and the agent both download a book, and they must land the same bytes in
 * the same place with the same name, so the work lives here instead of in each caller. What is
 * left to a caller is what to do with the file — show it, or add it to the library.
 */
internal class OpdsAcquisitionDownloader(
    private val context: Context,
    private val repository: OpdsRepository,
) {

    /**
     * Downloads [acquisition] as found in [entry] from [catalog], reporting progress as a
     * fraction when the server sent a length. The returned file is in the cache directory and
     * is the caller's to move or delete.
     */
    suspend fun download(
        entry: OpdsEntry,
        acquisition: OpdsAcquisition,
        catalog: OpdsCatalog?,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        repository.openAcquisitionResponse(
            url = acquisition.url,
            username = catalog?.username,
            password = catalog?.password,
        ).use { response ->
            if (!response.isSuccessful) {
                throw OpdsDownloadFailedException(
                    context.getString(R.string.opds_error_download_failed, response.message)
                )
            }

            val body = response.body
                ?: throw IllegalStateException(context.getString(R.string.opds_error_empty_response))
            val contentLength = body.contentLength()
            val extension = resolveExtension(acquisition, response)
            val directory = File(
                context.cacheDir,
                "opds_downloads/${entry.id.hashCode().toUInt().toString(16)}",
            ).apply { mkdirs() }
            val target = File(directory, SharedOpdsDownloadNamer.cleanFileName(entry.title, extension))

            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var totalRead = 0L
                    var lastReportedAt = System.currentTimeMillis()

                    while (true) {
                        val bytesRead = input.read(buffer)
                        if (bytesRead == -1) break
                        output.write(buffer, 0, bytesRead)
                        totalRead += bytesRead

                        if (contentLength > 0) {
                            val now = System.currentTimeMillis()
                            if (now - lastReportedAt > ProgressIntervalMillis) {
                                onProgress((totalRead.toFloat() / contentLength).coerceIn(0f, 1f))
                                lastReportedAt = now
                            }
                        }
                    }
                }
            }
            onProgress(1f)
            target
        }
    }

    private fun resolveExtension(acquisition: OpdsAcquisition, response: Response): String =
        SharedOpdsDownloadNamer.resolveExtension(
            acquisition = acquisition,
            contentDisposition = response.header("Content-Disposition"),
            urlPathSegment = Uri.parse(acquisition.url).lastPathSegment,
        )

    private companion object {
        const val ProgressIntervalMillis = 200L
    }
}
