package com.aryan.reader.pdf

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.aryan.reader.shared.pdf.PdfPagePoint
import com.aryan.reader.shared.pdf.SharedPdfInkRenderer
import com.aryan.reader.shared.pdf.buildPdfInkCubicSegments
import com.aryan.reader.shared.pdf.canPoolPdfBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import com.aryan.reader.pdf.data.PdfAnnotation
import timber.log.Timber
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.IdentityHashMap
import kotlin.math.sqrt
import android.graphics.Color as AndroidColor

data class PdfTile(val bitmap: Bitmap, val renderRect: Rect, val tileId: Int, val renderScale: Float = 1f)

/**
 * High-res tile reconciliation policy.
 *
 * While zoomed and panning, the already-sharp region must stay sharp: new
 * renders pause during motion, but drawn tiles are frozen (never recycled or
 * hidden) until idle. A plain touch/hold without movement never enters motion,
 * so tiles stay drawn with no low-res flash.
 */
internal data class PdfTileRenderPlan(val toRender: Set<Int>, val toRecycle: Set<Int>)

internal fun planPdfHighResTileUpdate(
    requiredTileIds: Set<Int>,
    validCurrentTileIds: Set<Int>,
    currentTileIds: Set<Int>,
    motionPaused: Boolean,
): PdfTileRenderPlan {
    if (motionPaused) return PdfTileRenderPlan(emptySet(), emptySet())
    return PdfTileRenderPlan(
        toRender = requiredTileIds - validCurrentTileIds,
        toRecycle = currentTileIds - requiredTileIds,
    )
}

/** Drawn tiles are independent of the render pause: cached sharp tiles stay visible while panning. */
internal fun shouldDrawPdfHighResTiles(needsTiling: Boolean): Boolean = needsTiling

/**
 * Fountain-pen outline geometry now lives in shared, so the PDF reader derives the
 * same stroke edges on every platform. Android keeps this object purely because its
 * [PdfPoint] stroke model is not shared's [PdfPagePoint] — that mapping is the only
 * Android-specific part left.
 */
object PdfInkGeometry {
    fun calculateFountainPenPoints(
        points: List<PdfPoint>, baseWidth: Float, pageWidth: Float, pageHeight: Float
    ): Pair<List<Offset>, List<Offset>> {
        // Kept from the pre-lift implementation for stroke-shape debugging. The
        // per-point verbose dump it used to interleave is gone: that loop now lives
        // in shared.
        if (points.size >= 2 && points.size % 50 == 0) {
            Timber.tag("FountainPenDebug").d(
                "Calculate Points: PWidth=$pageWidth, PHeight=$pageHeight, BaseW=$baseWidth, Pts=${points.size}"
            )
        }
        return SharedPdfInkRenderer.calculateFountainPenEdges(
            points = points.map { PdfPagePoint(it.x, it.y, it.timestamp) },
            baseWidthPx = baseWidth,
            pageWidthPx = pageWidth,
            pageHeightPx = pageHeight
        )
    }
}

internal object PdfBitmapPool {
    private val pool = ConcurrentLinkedQueue<Bitmap>()
    private const val MAX_POOL_SIZE = 4
    private val maxHeapBytes = Runtime.getRuntime().maxMemory()

    private fun pooledBytes(): Long = pool.sumOf { bitmap ->
        if (bitmap.isRecycled) 0L else bitmap.allocationByteCount.toLong()
    }

    @Synchronized
    fun get(width: Int, height: Int): Bitmap {
        val iterator = pool.iterator()
        while (iterator.hasNext()) {
            val bitmap = iterator.next()
            if (bitmap.width == width && bitmap.height == height && !bitmap.isRecycled) {
                iterator.remove()
                bitmap.eraseColor(AndroidColor.TRANSPARENT)
                return bitmap
            }
        }
        return try {
            createBitmap(width, height)
        } catch (error: OutOfMemoryError) {
            // Mismatched buffers are useless for this request. Drop our references and retry once;
            // never call Bitmap.recycle because HWUI may still hold a recently drawn bitmap.
            pool.clear()
            createBitmap(width, height)
        }
    }

    fun get(size: Int): Bitmap = get(size, size)

    fun recycle(bitmap: Bitmap) {
        // A reverse-colour transform may be reading this bitmap on a worker
        // thread while the page is being replaced.  Do not return it to the
        // pool until that read has completed; otherwise the next page can
        // reuse the same native buffer and Bitmap.getPixels() aborts the app.
        PdfBitmapUseRegistry.deferRecycle(bitmap) {
            synchronized(this) {
                // Overflow bitmaps are left for GC; HWUI may still reference
                // recently drawn bitmaps.
                if (!bitmap.isRecycled &&
                    pool.size < MAX_POOL_SIZE &&
                    canPoolPdfBitmap(pooledBytes(), bitmap.allocationByteCount.toLong(), maxHeapBytes)
                ) {
                    pool.offer(bitmap)
                }
            }
        }
    }

    @Synchronized
    fun clear() {
        while (!pool.isEmpty()) {
            pool.poll()
        }
    }
}

/**
 * Small ownership gate for Bitmap work that outlives a composition frame.
 *
 * Compose can dispose a page while a nonlinear reverse-colour conversion is
 * still running. Android's Bitmap API aborts the process (rather than throwing)
 * when getPixels/copy races with recycle or pool reuse, so every asynchronous
 * reader must hold a lease and every recycle must pass through this gate.
 */
internal object PdfBitmapUseRegistry {
    private val activeLeases = IdentityHashMap<Bitmap, Int>()
    private val pendingRecycles = IdentityHashMap<Bitmap, (() -> Unit)>()

    fun <T> withLease(bitmap: Bitmap, block: () -> T): T? {
        synchronized(this) {
            if (bitmap.isRecycled) return null
            activeLeases[bitmap] = (activeLeases[bitmap] ?: 0) + 1
        }
        return try {
            block()
        } finally {
            synchronized(this) {
                val remaining = (activeLeases[bitmap] ?: 1) - 1
                if (remaining > 0) {
                    activeLeases[bitmap] = remaining
                } else {
                    val pending = pendingRecycles.remove(bitmap)
                    // Keep the registry lock while the deferred action runs.
                    // If it ran after activeLeases was removed, a new lease
                    // could be acquired in the gap and then be recycled by
                    // this stale action.
                    try {
                        pending?.invoke()
                    } finally {
                        activeLeases.remove(bitmap)
                    }
                }
            }
        }
    }

    fun deferRecycle(bitmap: Bitmap, action: () -> Unit) {
        val runNow = synchronized(this) {
            if ((activeLeases[bitmap] ?: 0) > 0) {
                // Keep the first action. A later caller may be a duplicate
                // cleanup path; running both would double-pool/recycle.
                pendingRecycles.putIfAbsent(bitmap, action)
                false
            } else {
                true
            }
        }
        if (runNow) action()
    }
}

internal fun safeRecyclePdfBitmap(bitmap: Bitmap?) {
    if (bitmap == null) return
    PdfBitmapUseRegistry.deferRecycle(bitmap) {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

/**
 * Retires transformed bitmaps only after HWUI has had several frame boundaries
 * to drop the old display list. Recycling a bitmap directly from a Compose
 * coroutine is unsafe: the coroutine can be cancelled before the render node
 * has stopped referring to the bitmap and libhwui aborts the process instead
 * of reporting a recoverable exception.
 *
 * This queue deliberately keeps a strong reference until retirement. That is a
 * bounded, short-lived cost and is preferable to retaining every cancelled
 * transform until an arbitrary native GC pass. Calling [retain] cancels a
 * pending retirement when a cached tile becomes visible again.
 */
internal object PdfReverseBitmapRetirement {
    private const val RETIRE_AFTER_FRAMES = 4

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = IdentityHashMap<Bitmap, Long>()
    private var nextToken = 0L

    fun retain(bitmap: Bitmap?) {
        if (bitmap == null) return
        runOnMain {
            synchronized(this) {
                pending.remove(bitmap)
            }
        }
    }

    fun schedule(bitmap: Bitmap?, reason: String) {
        if (bitmap == null || bitmap.isRecycled) return
        runOnMain {
            val token = synchronized(this) {
                if (bitmap.isRecycled || pending.containsKey(bitmap)) return@synchronized null
                nextToken += 1
                pending[bitmap] = nextToken
                nextToken
            } ?: return@runOnMain

            Timber.tag("PdfReversePerf").d(
                "bitmap-retire-scheduled bytes=${bitmap.allocationByteCount} " +
                    "frames=$RETIRE_AFTER_FRAMES reason=$reason"
            )
            awaitFrame(bitmap, token, RETIRE_AFTER_FRAMES)
        }
    }

    private fun awaitFrame(bitmap: Bitmap, token: Long, remainingFrames: Int) {
        Choreographer.getInstance().postFrameCallback {
            val stillPending = synchronized(this) { pending[bitmap] == token }
            if (!stillPending) return@postFrameCallback

            if (remainingFrames > 1) {
                awaitFrame(bitmap, token, remainingFrames - 1)
                return@postFrameCallback
            }

            synchronized(this) {
                if (pending[bitmap] == token) pending.remove(bitmap)
            }
            if (!bitmap.isRecycled) {
                val bytes = bitmap.allocationByteCount
                safeRecyclePdfBitmap(bitmap)
                Timber.tag("PdfReversePerf").d(
                    "bitmap-retired bytes=$bytes"
                )
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }
}

/**
 * A mode change invalidates every in-flight nonlinear transform, including
 * work belonging to a page that is still retained just outside the viewport.
 * The transform loop checks this generation per row so the newest mode owns
 * the single worker slot without waiting for stale multi-megapixel work.
 */
internal object PdfReverseTransformGeneration {
    private var generation = 0L
    private var activeMode: com.aryan.reader.shared.pdf.PdfReverseColorMode? = null

    @Synchronized
    fun begin(mode: com.aryan.reader.shared.pdf.PdfReverseColorMode): Long {
        if (activeMode != mode) {
            activeMode = mode
            generation += 1
            Timber.tag("PdfReversePerf").d("transform-generation=$generation mode=${mode.id}")
        }
        return generation
    }

    @Synchronized
    fun isCurrent(candidate: Long): Boolean = candidate == generation
}

internal object PdfThumbnailCache {
    private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSize = maxMemory / 8

    private data class CacheEntry(val bitmap: Bitmap, val sizeKb: Int)

    private val memoryCache = object : LruCache<String, CacheEntry>(cacheSize) {
        override fun sizeOf(key: String, entry: CacheEntry): Int {
            return entry.sizeKb
        }
    }

    fun get(pageId: String): Bitmap? {
        return memoryCache.get(pageId)?.bitmap?.takeUnless { it.isRecycled }
    }

    fun put(pageId: String, bitmap: Bitmap) {
        if (get(pageId) == null) {
            val sizeKb = (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            memoryCache.put(pageId, CacheEntry(bitmap, sizeKb))
        }
    }

    fun clear() {
        memoryCache.evictAll()
    }
}

internal object PdfTextureGenerator {
    private var noiseBitmap: Bitmap? = null

    fun getNoiseTexture(): Bitmap {
        if (noiseBitmap == null) {
            val size = 256
            val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    val isGrain = Math.random() > 0.4
                    if (isGrain) {
                        val alpha = (Math.random() * 100 + 100).toInt()
                        bitmap[x, y] = AndroidColor.argb(alpha, 0, 0, 0)
                    } else {
                        bitmap[x, y] = AndroidColor.TRANSPARENT
                    }
                }
            }
            noiseBitmap = bitmap
        }
        return noiseBitmap!!
    }
}

internal sealed interface AnnotationRenderData {
    data class Standard(
        val path: Path,
        val color: Color,
        val strokeWidth: Float,
        val cap: StrokeCap,
        val blendMode: BlendMode
    ) : AnnotationRenderData {
        // Derived, so it is built once when the render data is created instead of on every draw
        // frame: the layer draws every annotation on every frame, and constructing this 32 B spec
        // there was the allocation that failed on a full heap
        // (docs/crashlytics-triage.md#163). Excluded from equals/copy because it is derived and
        // Stroke compares by identity. Immutable, so sharing the instance is safe.
        val stroke: Stroke = Stroke(width = strokeWidth, cap = cap, join = StrokeJoin.Round)
    }

    data class Fountain(val path: Path, val color: Color) : AnnotationRenderData

    data class Pencil(
        val path: android.graphics.Path,
        val color: Color,
        val strokeWidth: Float,
        val velocityAlpha: Float
    ) : AnnotationRenderData
}

internal object PdfAnnotationRenderHelper {
    fun createRenderData(annot: PdfAnnotation, widthPx: Int, heightPx: Int): AnnotationRenderData? {
        val startTime = System.nanoTime()
        if (annot.points.isEmpty()) return null

        if (annot.points.size == 1) {
            val point = annot.points[0]
            val x = point.x * widthPx
            val y = point.y * heightPx

            val path = if (annot.inkType == InkType.PENCIL) android.graphics.Path() else Path()

            if (path is android.graphics.Path) {
                path.moveTo(x, y)
                path.lineTo(x, y)
                return AnnotationRenderData.Pencil(
                    path = path,
                    color = annot.color,
                    strokeWidth = annot.strokeWidth * widthPx,
                    velocityAlpha = 1.0f
                )
            } else if (path is Path) {
                if (annot.inkType == InkType.FOUNTAIN_PEN) {
                    val radius = (annot.strokeWidth * widthPx) / 2f
                    path.addOval(
                        androidx.compose.ui.geometry.Rect(
                            center = Offset(x, y), radius = radius
                        )
                    )
                    return AnnotationRenderData.Fountain(path = path, color = annot.color)
                }

                path.moveTo(x, y)
                path.lineTo(x, y)

                val cap = when (annot.inkType) {
                    InkType.HIGHLIGHTER -> StrokeCap.Butt
                    InkType.HIGHLIGHTER_ROUND -> StrokeCap.Round
                    else -> StrokeCap.Round
                }

                return AnnotationRenderData.Standard(
                    path = path,
                    color = annot.color,
                    strokeWidth = annot.strokeWidth * widthPx,
                    cap = cap,
                    blendMode = BlendMode.SrcOver
                )
            }
        }

        val result = when (annot.inkType) {
            InkType.PENCIL -> {
                val path = android.graphics.Path()
                val first = annot.points[0]
                path.moveTo(first.x * widthPx, first.y * heightPx)
                var totalDist = 0f
                for (i in 1 until annot.points.size) {
                    val p0 = annot.points[i - 1]
                    val p1 = annot.points[i]
                    val p0x = p0.x * widthPx
                    val p0y = p0.y * heightPx
                    val p1x = p1.x * widthPx
                    val p1y = p1.y * heightPx
                    val midX = (p0x + p1x) / 2f
                    val midY = (p0y + p1y) / 2f
                    val dx = p1x - p0x
                    val dy = p1y - p0y
                    totalDist += sqrt(dx * dx + dy * dy)

                    if (i == 1) path.lineTo(midX, midY)
                    else path.quadTo(p0x, p0y, midX, midY)
                }
                val last = annot.points.last()
                path.lineTo(last.x * widthPx, last.y * heightPx)

                val duration =
                    (annot.points.last().timestamp - annot.points.first().timestamp).coerceAtLeast(1)
                val velocity = totalDist / duration
                val velocityAlphaFactor = (1f - (velocity - 0.2f) / 1.8f).coerceIn(0.4f, 1.0f)

                AnnotationRenderData.Pencil(
                    path = path,
                    color = annot.color,
                    strokeWidth = annot.strokeWidth * widthPx,
                    velocityAlpha = velocityAlphaFactor
                )
            }

            InkType.FOUNTAIN_PEN -> {
                val baseStrokeWidth = annot.strokeWidth * widthPx
                val path = Path()

                val (leftSide, rightSide) = PdfInkGeometry.calculateFountainPenPoints(
                    annot.points, baseStrokeWidth, widthPx.toFloat(), heightPx.toFloat()
                )

                if (leftSide.isNotEmpty()) {
                    path.moveTo(leftSide[0].x, leftSide[0].y)

                    for (i in 1 until leftSide.size) {
                        path.lineTo(leftSide[i].x, leftSide[i].y)
                    }

                    for (i in rightSide.size - 1 downTo 0) {
                        path.lineTo(rightSide[i].x, rightSide[i].y)
                    }

                    path.close()
                }

                AnnotationRenderData.Fountain(path = path, color = annot.color)
            }

            else -> {
                val path = Path()
                val first = annot.points[0]
                path.moveTo(first.x * widthPx, first.y * heightPx)
                buildPdfInkCubicSegments(
                    points = annot.points.map { PdfPagePoint(it.x, it.y, it.timestamp) },
                    scaleX = widthPx.toFloat(),
                    scaleY = heightPx.toFloat(),
                ).forEach { segment ->
                    path.cubicTo(
                        segment.control1.x, segment.control1.y,
                        segment.control2.x, segment.control2.y,
                        segment.end.x, segment.end.y,
                    )
                }

                val blendMode = when (annot.inkType) {
                    InkType.HIGHLIGHTER, InkType.HIGHLIGHTER_ROUND -> BlendMode.Multiply
                    else -> BlendMode.SrcOver
                }

                val cap = when (annot.inkType) {
                    InkType.HIGHLIGHTER -> StrokeCap.Butt
                    InkType.HIGHLIGHTER_ROUND -> StrokeCap.Round
                    else -> StrokeCap.Round
                }

                AnnotationRenderData.Standard(
                    path = path,
                    color = annot.color,
                    strokeWidth = annot.strokeWidth * widthPx,
                    cap = cap,
                    blendMode = blendMode
                )
            }
        }
        val duration = (System.nanoTime() - startTime) / 1_000_000f
        if (duration > 1f) {
            Timber.tag("PdfPerf").v("Path Gen: Type=${annot.inkType}, Pts=${annot.points.size}, Time=${duration}ms")
        }
        return result
    }
}

/**
 * The stroke currently under the user's finger.
 *
 * The in-flight [currentAnnotation] deliberately exposes [currentPoints] itself
 * rather than a copy: a stroke can carry hundreds of coalesced samples and
 * copying the list on every one of them made the whole stroke O(n^2) on the
 * main thread, inside the pointer-input coroutine. Only [onDrawEnd] — which
 * runs once — materialises an immutable snapshot for persistence, so nothing
 * outside this class can observe the list changing underneath it.
 */
@Stable
class PdfDrawingState {
    private val currentPoints = mutableStateListOf<PdfPoint>()

    var currentAnnotation by mutableStateOf<PdfAnnotation?>(null)
        private set

    /**
     * True while a stroke (ink, highlighter or eraser) is being drawn. Read by
     * the reader chrome to hide the annotation dock out of the way. Cleared by
     * [onDrawEnd] / [onDrawCancel] on every exit path.
     */
    var isStrokeInProgress by mutableStateOf(false)
        private set

    fun onDrawStart(pageIndex: Int, point: PdfPoint, type: InkType, color: Color, width: Float) {
        isStrokeInProgress = true
        currentPoints.clear()
        currentPoints.add(point)
        currentAnnotation = PdfAnnotation(
            type = AnnotationType.INK,
            inkType = type,
            pageIndex = pageIndex,
            points = currentPoints,
            color = color,
            strokeWidth = width
        )
    }

    fun onDraw(point: PdfPoint) {
        val annotation = currentAnnotation ?: return
        currentPoints.add(point)
        currentAnnotation = annotation.copy(points = currentPoints)
    }

    /** Eraser strokes never create a [currentAnnotation] but still count as drawing. */
    fun onEraserStrokeStart() {
        isStrokeInProgress = true
    }

    fun onDrawCancel() {
        isStrokeInProgress = false
        currentAnnotation = null
        currentPoints.clear()
    }

    fun onDrawEnd(): PdfAnnotation? {
        isStrokeInProgress = false
        val annotation = currentAnnotation ?: return null
        val finalAnnot = if (annotation.points === currentPoints) {
            annotation.copy(points = currentPoints.toList())
        } else {
            annotation
        }
        currentAnnotation = null
        currentPoints.clear()
        return finalAnnot
    }

    fun updateDrag(point: PdfPoint) {
        val annotation = currentAnnotation ?: return
        if (currentPoints.isEmpty()) return
        val start = currentPoints.first()
        currentPoints.clear()
        currentPoints.add(start)
        currentPoints.add(point)
        currentAnnotation = annotation.copy(points = currentPoints)
    }
}
