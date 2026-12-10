package com.aryan.reader.shared.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.aryan.reader.shared.LIBRARY_COVER_LOG_TAG
import com.aryan.reader.shared.reader.writeSharedReaderDiagnostic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Draws a book cover from a local file path.
 *
 * Shared across platforms: decoding is cached, downsized to the space the cover is
 * actually drawn in, keyed on the file's current contents rather than its path, and
 * kept off the composition thread. The optional [maxDecodeDimensionPx] lets a
 * deliberately soft surface (for example the player backdrop) avoid decoding a
 * full-screen source it will only blur.
 */
@Composable
internal fun LocalBookCoverImage(
    path: String,
    contentDescription: String?,
    modifier: Modifier,
    maxDecodeDimensionPx: Int = BookCoverMaxDecodeDimensionPx,
) {
    // Read so an in-place cover rewrite re-runs the effect below.
    val revision = BookCoverImageCache.revision
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val viewWidthPx = if (constraints.hasBoundedWidth) {
            with(density) { maxWidth.toPx() }.roundToInt()
        } else {
            0
        }
        val viewHeightPx = if (constraints.hasBoundedHeight) {
            with(density) { maxHeight.toPx() }.roundToInt()
        } else {
            0
        }
        val target = remember(viewWidthPx, viewHeightPx, maxDecodeDimensionPx) {
            coverDecodeTarget(
                widthPx = viewWidthPx,
                heightPx = viewHeightPx,
                maxDimensionPx = maxDecodeDimensionPx,
            )
        }
        var bitmap by remember(path, revision, target) {
            mutableStateOf(
                BookCoverImageCache.peek(
                    path = path,
                    widthPx = target.widthPx,
                    heightPx = target.heightPx,
                )
            )
        }

        LaunchedEffect(path, revision, target) {
            val loaded = withContext(Dispatchers.Default) {
                BookCoverImageCache.load(
                    path = path,
                    widthPx = target.widthPx,
                    heightPx = target.heightPx,
                )
            }
            if (loaded != null) {
                bitmap = loaded
            }
            // A composed cell that ends with no bitmap is the exact symptom being
            // chased, so it gets its own line: every stage above can report healthy
            // while this one still fails to draw.
            writeSharedReaderDiagnostic(
                LIBRARY_COVER_LOG_TAG,
                "render.result path=${path.coverLogPath()} drawn=${bitmap != null} " +
                    "target=${target.widthPx}x${target.heightPx} revision=$revision",
            )
        }

        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
