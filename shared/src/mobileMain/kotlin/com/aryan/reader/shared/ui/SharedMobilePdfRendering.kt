package com.aryan.reader.shared.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.HighlightStyle
import com.aryan.reader.shared.PdfDisplayMode
import com.aryan.reader.shared.ReaderTheme
import com.aryan.reader.shared.SearchHighlightMode
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.pdf.PdfAnnotationKind
import com.aryan.reader.shared.pdf.PdfReverseColorMode
import com.aryan.reader.shared.pdf.PdfInkTool
import com.aryan.reader.shared.pdf.SharedPdfAnnotationDefaults
import com.aryan.reader.shared.pdf.SharedPdfInkRenderer
import com.aryan.reader.pdf.resolveEraserStrokeWidth
import com.aryan.reader.pdf.calculateTextBoxChromeLayout
import com.aryan.reader.shared.pdf.sharedPdfInkEventTimeOrigin
import com.aryan.reader.shared.pdf.sharedPdfInkSamplesForChange
import com.aryan.reader.shared.pdf.SHARED_PDF_INK_MIN_SAMPLE_DISTANCE_PX
import com.aryan.reader.shared.pdf.SharedPdfInkSample
import com.aryan.reader.shared.pdf.sharedPdfIsInkDownAllowed
import com.aryan.reader.shared.pdf.sharedPdfIsEraserOverride
import com.aryan.reader.shared.sharedPdfStylusBarrelPressed
import com.aryan.reader.shared.pdf.pdfAutoScrollPixelsPerSecond
import com.aryan.reader.shared.pdf.PdfAutoScrollProfile
import com.aryan.reader.shared.pdf.PdfMusicianHoldDurationMillis
import com.aryan.reader.shared.pdf.planPdfMusicianGesture
import com.aryan.reader.shared.pdf.PdfPageBounds
import com.aryan.reader.shared.pdf.PdfPagePoint
import com.aryan.reader.shared.pdf.RealisticPdfPageTurnAnimationSpec
import com.aryan.reader.shared.pdf.pdfPaginatedPagePaperColor
import com.aryan.reader.shared.pdf.pdfPaginatedViewerBackgroundColor
import com.aryan.reader.shared.pdf.shouldPlayRealisticPdfPageTurn
import com.aryan.reader.shared.pdf.pdfPagerTurnStackOrder
import com.aryan.reader.shared.pdf.sharedPdfSnapHighlighterPoint
import com.aryan.reader.shared.pdf.pdfPaginationEdgeTarget
import com.aryan.reader.shared.pdf.centeredPdfPageScrollOffset
import com.aryan.reader.shared.pdf.isPdfVerticalSinglePageCentered
import com.aryan.reader.shared.pdf.PdfSpreadLayout
import com.aryan.reader.shared.pdf.PdfZoomCamera
import com.aryan.reader.shared.pdf.PdfZoomPoint
import com.aryan.reader.shared.pdf.PdfZoomSize
import com.aryan.reader.shared.pdf.PdfZoomWindowMeasure
import com.aryan.reader.shared.pdf.isZoomed
import com.aryan.reader.shared.pdf.livePdfPageVisibleBounds
import com.aryan.reader.shared.pdf.pdfDoubleTapTargetScale
import com.aryan.reader.shared.pdf.pdfVerticalDoubleTapTargetScale
import com.aryan.reader.shared.pdf.pdfZoomIndicatorPercent
import com.aryan.reader.shared.pdf.PDF_MAX_ZOOM_SCALE
import com.aryan.reader.shared.pdf.SharedPdfAnnotation
import com.aryan.reader.shared.pdf.sharedPdfSelectionUnionBounds
import com.aryan.reader.shared.pdf.sharedPdfSelectionTouchSlopPx
import com.aryan.reader.shared.pdf.SharedPdfRichTextController
import com.aryan.reader.shared.pdf.SharedPdfTextDraft
import com.aryan.reader.shared.pdf.RichParagraphUiState
import com.aryan.reader.shared.pdf.SharedPdfTextBoxMenuAction
import com.aryan.reader.shared.pdf.SharedPdfTextBoxActionMenuHeightDp
import com.aryan.reader.shared.pdf.SharedPdfTextBoxChromeTarget
import com.aryan.reader.shared.pdf.sharedPdfTextBoxActionMenuWidthDp
import com.aryan.reader.shared.pdf.sharedPdfTextBoxChromeHitTest
import com.aryan.reader.shared.pdf.SharedPdfTextBoxPendingSelection
import com.aryan.reader.shared.pdf.withTextAndParagraphs
import com.aryan.reader.shared.pdf.SharedPdfTextDragState
import com.aryan.reader.shared.pdf.sharedPdfTextDropBounds
import com.aryan.reader.shared.pdf.containsNormalizedPoint
import com.aryan.reader.shared.pdf.isSharedPdfTextBoxTapHit
import com.aryan.reader.shared.pdf.withBounds
import com.aryan.reader.shared.pdf.withText
import com.aryan.reader.shared.pdf.resizedBy
import com.aryan.reader.shared.pdf.movedBy
import com.aryan.reader.shared.pdf.SharedPdfReaderState
import com.aryan.reader.shared.pdf.SharedPdfJumpHistory
import com.aryan.reader.shared.pdf.SharedPdfSearchResult
import com.aryan.reader.shared.pdf.SharedPdfVirtualPage
import com.aryan.reader.shared.pdf.SharedPdfBlankPageInsertion
import com.aryan.reader.shared.pdf.sharedPdfPdfPageIndexAt
import com.aryan.reader.shared.pdf.sharedPdfTextFontSizePx
import com.aryan.reader.shared.pdf.sharedPdfTextPageRelativeFontSize
import com.aryan.reader.shared.pdf.sharedPdfNearestPdfPageIndex
import com.aryan.reader.shared.pdf.sharedPdfHighlightAllColors
import com.aryan.reader.shared.pdf.sharedPdfMergeRectsIntoLines
import com.aryan.reader.shared.reader.ReaderPageSpreadMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.sharedReaderViewportFlippedOrientation
import com.aryan.reader.shared.generated.resources.Res
import com.aryan.reader.shared.generated.resources.classy_fabric
import com.aryan.reader.shared.generated.resources.ep_naturalwhite
import com.aryan.reader.shared.generated.resources.grey_wash_wall
import com.aryan.reader.shared.generated.resources.light_veneer
import com.aryan.reader.shared.generated.resources.retina_wood
import com.aryan.reader.shared.generated.resources.retro_intro
import com.aryan.reader.shared.LocalEInkDisplay
import com.aryan.reader.shared.LocalEInkImageColorFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.imageResource
import kotlin.math.roundToInt
import kotlin.time.TimeSource

@Composable
internal fun sharedMobilePdfThumbnailColorFilter(
    theme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode = PdfReverseColorMode.RGB,
    rasterizedReverseColorMode: PdfReverseColorMode? = null,
): ColorFilter? {
    // Mirrors full-page rendering: a baked Okular transform (non-RGB reverse, or
    // RGB with preserved image rects) must not get a second Compose filter.
    if (rasterizedReverseColorMode != null) return null
    return sharedMobilePdfColorFilter(theme, reverseColorMode)
}

internal fun sharedMobilePdfThumbnailBlendMode(theme: ReaderTheme): BlendMode {
    return if (theme.isDark || theme.id == "reverse") BlendMode.Screen else BlendMode.Multiply
}

@Composable
internal fun sharedMobilePdfViewerBackground(theme: ReaderTheme, displayMode: PdfDisplayMode): Color {
    if (displayMode == PdfDisplayMode.PAGINATION) return pdfPaginatedViewerBackgroundColor(theme)
    return when (theme.id) {
        "no_theme", "system" -> MaterialTheme.colorScheme.surfaceContainer
        "reverse" -> Color.Black
        else -> theme.backgroundColor.takeIf { it.isSpecified } ?: Color.White
    }
}

internal fun sharedMobilePdfPageBackground(theme: ReaderTheme): Color {
    return when (theme.id) {
        "no_theme", "system" -> Color.White
        "reverse" -> Color.Black
        else -> theme.backgroundColor.takeIf { it.isSpecified } ?: Color.White
    }
}

internal fun sharedMobilePdfPageTextColor(theme: ReaderTheme): Color {
    return when (theme.id) {
        "no_theme", "system" -> Color.Black
        "reverse" -> Color.White
        else -> theme.textColor.takeIf { it.isSpecified } ?: Color.Black
    }
}

@Composable
internal fun sharedMobilePdfColorFilter(
    theme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode = PdfReverseColorMode.RGB,
): ColorFilter? {
    // A monochrome e-ink panel must never receive a colour page: desaturating first keeps
    // the theme mapping below operating on greys, so it stays a pure tone curve. A colour
    // e-ink panel skips straight to that mapping, because it can show what it produces.
    if (LocalEInkDisplay.current.monochromeContent) return LocalEInkImageColorFilter.current
    return sharedMobilePdfThemeColorFilter(theme, reverseColorMode)
}

@Composable
private fun sharedMobilePdfThemeColorFilter(
    theme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode,
): ColorFilter? {
    if (theme.id == "no_theme" || theme.id == "system") return null
    // Nonlinear Okular modes are applied once by the platform bitmap renderer.
    if (theme.id == "reverse" && reverseColorMode != PdfReverseColorMode.RGB) return null
    val matrix = if (theme.id == "reverse") {
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
    } else {
        val background = sharedMobilePdfPageBackground(theme)
        val foreground = sharedMobilePdfPageTextColor(theme)
        val backgroundRed = background.red * 255f
        val backgroundGreen = background.green * 255f
        val backgroundBlue = background.blue * 255f
        val foregroundRed = foreground.red * 255f
        val foregroundGreen = foreground.green * 255f
        val foregroundBlue = foreground.blue * 255f
        val deltaRed = (backgroundRed - foregroundRed) / 255f
        val deltaGreen = (backgroundGreen - foregroundGreen) / 255f
        val deltaBlue = (backgroundBlue - foregroundBlue) / 255f
        floatArrayOf(
            deltaRed * 0.2126f, deltaRed * 0.7152f, deltaRed * 0.0722f, 0f, foregroundRed,
            deltaGreen * 0.2126f, deltaGreen * 0.7152f, deltaGreen * 0.0722f, 0f, foregroundGreen,
            deltaBlue * 0.2126f, deltaBlue * 0.7152f, deltaBlue * 0.0722f, 0f, foregroundBlue,
            0f, 0f, 0f, 1f, 0f
        )
    }
    return ColorFilter.colorMatrix(ColorMatrix(matrix))
}

@Composable
internal fun SharedMobilePdfZoomViewport(
    camera: PdfZoomCamera,
    onCameraChanged: (PdfZoomCamera) -> Unit,
    zoomEnabled: Boolean,
    tapGesturesEnabled: Boolean = true,
    maxScale: Float,
    verticalDocumentMode: Boolean = false,
    onSingleTap: (Offset) -> Unit = {},
    onZoomChanged: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable (PdfZoomCamera) -> Unit
) {
    val latestCamera by rememberUpdatedState(camera)
    // The tap/zoom handlers below are keyed on geometry, not on the callbacks, so
    // they keep the lambdas captured at launch (Compose only restarts a
    // pointerInput block when its keys change or the block comes from another call
    // site). Reading the host's tap action through updated state is what Android
    // does for every page tap callback (PdfPageComposable) and is what makes a
    // settings toggle such as "Tap to Turn Pages" take effect on the next tap
    // instead of only after the page slot is recreated.
    val latestOnSingleTap by rememberUpdatedState(onSingleTap)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val oneHandZoomDistancePx = with(LocalDensity.current) { 240.dp.toPx() }
    val scope = rememberCoroutineScope()
    var cameraAnimationJob by remember { mutableStateOf<Job?>(null) }
    var showZoomIndicator by remember { mutableStateOf(false) }
    val zoomPercentage = pdfZoomIndicatorPercent(camera.scale)

    LaunchedEffect(zoomPercentage) {
        showZoomIndicator = camera.isZoomed()
        if (showZoomIndicator) {
            delay(1500)
            showZoomIndicator = false
        }
    }

    fun updateCamera(next: PdfZoomCamera) {
        recordSharedPdfCameraUpdate()
        onCameraChanged(next)
        onZoomChanged(next.scale)
    }

    SharedMobilePdfOrientationZoomResetEffect(viewport, verticalDocumentMode) { updateCamera(PdfZoomCamera()) }

    fun animateCameraTo(target: PdfZoomCamera, durationMillis: Int) {
        cameraAnimationJob?.cancel()
        val start = latestCamera
        cameraAnimationJob = scope.launch {
            try {
                Animatable(0f).animateTo(
                    1f,
                    animationSpec = tween(durationMillis, easing = FastOutSlowInEasing)
                ) {
                    val progress = value
                    updateCamera(
                        PdfZoomCamera(
                            scale = start.scale + (target.scale - start.scale) * progress,
                            offset = PdfZoomPoint(
                                start.offset.x + (target.offset.x - start.offset.x) * progress,
                                start.offset.y + (target.offset.y - start.offset.y) * progress
                            )
                        )
                    )
                }
                updateCamera(target)
            } finally {
                cameraAnimationJob = null
            }
        }
    }

    fun flingCamera(velocityX: Float, velocityY: Float) {
        val speed = kotlin.math.sqrt(velocityX * velocityX + velocityY * velocityY)
        if (speed < 600f || viewport.width <= 0 || viewport.height <= 0) return
        recordSharedPdfFling()
        cameraAnimationJob?.cancel()
        val start = latestCamera
        val directionX = velocityX / speed
        val directionY = velocityY / speed
        val viewportSize = PdfZoomSize(viewport.width.toFloat(), viewport.height.toFloat())
        // Scroll physics outlives "Remove animations"; see ScrollPhysicsMotionDurationScale.
        cameraAnimationJob = scope.launchScrollPhysics {
            try {
                Animatable(0f).animateDecay(
                    initialVelocity = speed * 0.72f,
                    animationSpec = exponentialDecay(frictionMultiplier = 2f)
                ) {
                    updateCamera(
                        PdfZoomCamera(
                            scale = start.scale,
                            offset = PdfZoomPoint(
                                start.offset.x + value * directionX,
                                start.offset.y + value * directionY
                            )
                        ).normalized(viewportSize, viewportSize, maxScale = maxScale)
                    )
                }
            } finally {
                cameraAnimationJob = null
            }
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { viewport = it }
            .pointerInput(zoomEnabled, viewport, maxScale, verticalDocumentMode) {
                if (!zoomEnabled) return@pointerInput
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    recordSharedPdfInteraction()
                    cameraAnimationJob?.cancel()
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)
                    var gestureAccepted = latestCamera.isZoomed() && !verticalDocumentMode
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        event.changes.firstOrNull { it.pressed }?.let {
                            velocityTracker.addPosition(it.uptimeMillis, it.position)
                        }
                        if (pressedCount > 1 && kotlin.math.abs(zoom - 1f) > 0.005f) gestureAccepted = true
                        if (
                            verticalDocumentMode && latestCamera.isZoomed() && pressedCount == 1 &&
                            kotlin.math.abs(pan.x) > kotlin.math.abs(pan.y) * 1.2f
                        ) gestureAccepted = true
                        if (gestureAccepted && viewport.width > 0 && viewport.height > 0) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val pivot = if (centroid == Offset.Unspecified) {
                                Offset(viewport.width / 2f, viewport.height / 2f)
                            } else centroid
                            updateCamera(
                                latestCamera.transformed(
                                    zoomChange = if (pressedCount > 1) zoom else 1f,
                                    panChange = PdfZoomPoint(pan.x, pan.y),
                                    pivot = PdfZoomPoint(pivot.x, pivot.y),
                                    viewport = PdfZoomSize(viewport.width.toFloat(), viewport.height.toFloat()),
                                    content = PdfZoomSize(viewport.width.toFloat(), viewport.height.toFloat()),
                                    maxScale = maxScale
                                )
                            )
                            event.changes.forEach { if (it.pressed) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (latestCamera.scale <= 1.05f) updateCamera(PdfZoomCamera())
                    if (gestureAccepted && latestCamera.isZoomed()) {
                        velocityTracker.calculateVelocity().let { velocity ->
                            flingCamera(velocity.x, if (verticalDocumentMode) 0f else velocity.y)
                        }
                    }
                }
            }
            .pointerInput(zoomEnabled, tapGesturesEnabled, viewport, verticalDocumentMode, oneHandZoomDistancePx) {
                if (!tapGesturesEnabled) return@pointerInput
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val firstUp = waitForUpOrCancellation() ?: return@awaitEachGesture
                    var secondDown: androidx.compose.ui.input.pointer.PointerInputChange? = null
                    try {
                        withTimeout(viewConfiguration.doubleTapTimeoutMillis) {
                            while (secondDown == null) {
                                secondDown = awaitPointerEvent().changes.firstOrNull { it.changedToDown() }
                            }
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        if (!firstUp.isConsumed) latestOnSingleTap(firstDown.position)
                        return@awaitEachGesture
                    }
                    val pivot = secondDown?.position ?: firstDown.position
                    val startCamera = latestCamera
                    var latest = pivot
                    var quickUp = false
                    var earlyOneHandZoom = false
                    val movementSlop = maxOf(2f, viewConfiguration.touchSlop * 0.35f)
                    try {
                        withTimeout(90L) {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == secondDown?.id }
                                    ?: return@withTimeout
                                latest = change.position
                                val delta = latest - pivot
                                if (zoomEnabled &&
                                    kotlin.math.abs(delta.y) >= movementSlop &&
                                    kotlin.math.abs(delta.y) >= kotlin.math.abs(delta.x) * 1.1f
                                ) {
                                    earlyOneHandZoom = true
                                    change.consume()
                                    return@withTimeout
                                }
                                if (change.changedToUp()) {
                                    quickUp = true
                                    change.consume()
                                    return@withTimeout
                                }
                            }
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        // Holding the second tap enters Android's one-hand zoom mode.
                    }

                    if (!zoomEnabled) {
                        if (!quickUp) waitForUpOrCancellation()
                        return@awaitEachGesture
                    }

                    val viewportSize = PdfZoomSize(viewport.width.toFloat(), viewport.height.toFloat())
                    if (quickUp && !earlyOneHandZoom) {
                        val target = if (verticalDocumentMode) {
                            pdfVerticalDoubleTapTargetScale(startCamera.scale)
                        } else {
                            pdfDoubleTapTargetScale(startCamera.scale)
                        }
                        val targetCamera = if (target <= 1f) PdfZoomCamera()
                            else startCamera.transformed(
                                zoomChange = target / startCamera.scale,
                                panChange = PdfZoomPoint(0f, 0f),
                                pivot = PdfZoomPoint(pivot.x, pivot.y),
                                viewport = viewportSize,
                                content = viewportSize,
                                maxScale = maxScale
                            )
                        animateCameraTo(targetCamera, if (verticalDocumentMode) 400 else 300)
                        return@awaitEachGesture
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == secondDown?.id } ?: break
                        latest = change.position
                        val rawDragY = latest.y - pivot.y
                        val nextScale = com.aryan.reader.shared.pdf.pdfOneHandZoomScale(
                            startScale = startCamera.scale,
                            totalDragY = if (verticalDocumentMode) rawDragY * startCamera.scale else rawDragY,
                            dragDistanceForDoublePx = oneHandZoomDistancePx,
                            maxScale = maxScale
                        )
                        updateCamera(
                            startCamera.transformed(
                                zoomChange = nextScale / startCamera.scale,
                                panChange = PdfZoomPoint(0f, 0f),
                                pivot = PdfZoomPoint(viewport.width / 2f, viewport.height / 2f),
                                viewport = viewportSize,
                                content = viewportSize,
                                maxScale = maxScale
                            )
                        )
                        change.consume()
                        if (change.changedToUp()) break
                    }
                    if (latestCamera.scale <= 1.05f) animateCameraTo(PdfZoomCamera(), 180)
                }
            }
            .pointerInput(Unit) {
                // Bisection probe L1 (behavior-neutral: observes only, never
                // consumes): does the touch reach the zoom viewport node?
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    pdfInkSelectionLog {
                        "viewport.probe pos=(${down.position.x.roundToInt()}," +
                            "${down.position.y.roundToInt()}) consumed=${down.isConsumed}"
                    }
                }
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = camera.scale
                    scaleY = camera.scale
                    translationX = camera.offset.x
                    translationY = camera.offset.y
                    transformOrigin = TransformOrigin.Center
                }
                .pointerInput(Unit) {
                    // Bisection probe L2 (behavior-neutral): does the touch
                    // survive the graphicsLayer transform into the page list?
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        pdfInkSelectionLog {
                            "layer.probe pos=(${down.position.x.roundToInt()}," +
                                "${down.position.y.roundToInt()}) consumed=${down.isConsumed}"
                        }
                    }
                }
        ) {
            content(camera)
        }
        AnimatedVisibility(
            visible = showZoomIndicator,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 88.dp, end = 16.dp),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.clickable(enabled = zoomEnabled) { animateCameraTo(PdfZoomCamera(), 400) }
            ) {
                Text(
                    text = "$zoomPercentage%",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/** Lets the reader screen drive the vertical-scroll list (hardware arrow keys) from outside it. */
class SharedMobilePdfVerticalScrollController {
    private var lazyListState: LazyListState? = null
    private var pageCount: Int = 0

    internal fun attach(state: LazyListState, pageCount: Int) {
        lazyListState = state
        this.pageCount = pageCount
    }

    internal fun detach() {
        lazyListState = null
        pageCount = 0
    }

    /**
     * Reads the rendered list synchronously at the point a jump is requested.
     *
     * The snapshotFlow below is intentionally still used for normal UI state
     * updates, but it is asynchronous. Jump history must not depend on that
     * callback having run before the user taps a navigation action.
     */
    fun currentPageIndex(): Int? {
        val state = lazyListState ?: return null
        val info = state.layoutInfo
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        val item = info.visibleItemsInfo.minByOrNull { visible ->
            kotlin.math.abs((visible.offset + visible.size / 2) - center)
        }
        return (item?.index ?: state.firstVisibleItemIndex)
            .takeIf { pageCount > 0 }
            ?.coerceIn(0, pageCount - 1)
    }

    suspend fun scrollByViewportFraction(fraction: Float) {
        val state = lazyListState ?: return
        val viewportHeightPx = state.layoutInfo.viewportEndOffset - state.layoutInfo.viewportStartOffset
        if (viewportHeightPx <= 0) return
        state.scrollBy(viewportHeightPx * fraction)
    }
}

/**
 * Synchronous position boundary for the paginated PDF renderer.
 *
 * Pager callbacks are delivered from a coroutine collecting settledPage. This
 * controller reads the pager itself so a jump can capture the visible spread
 * even when that callback has not recomposed the screen yet.
 */
class SharedMobilePdfPaginationPositionController {
    private var pagerState: PagerState? = null
    private var spreadStarts: List<Int> = emptyList()

    internal fun attach(state: PagerState, spreadStarts: List<Int>) {
        pagerState = state
        this.spreadStarts = spreadStarts
    }

    internal fun detach() {
        pagerState = null
        spreadStarts = emptyList()
    }

    fun currentPageIndex(): Int? {
        val state = pagerState ?: return null
        val starts = spreadStarts
        if (starts.isEmpty()) return null
        // Match Android's pagination semantics: while a gesture/animation is
        // in flight, history uses the last settled spread; otherwise it uses
        // the current spread.
        val pagerPage = if (state.isScrollInProgress) state.settledPage else state.currentPage
        return starts.getOrNull(pagerPage.coerceIn(0, starts.lastIndex))
    }
}

@Composable
internal fun SharedMobilePdfVerticalPages(
    book: BookItem,
    pdfPassword: String?,
    state: SharedPdfReaderState,
    activeTheme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode,
    preserveImageColors: Boolean,
    textureAlpha: Float,
    pageCount: Int,
    virtualLayout: List<SharedPdfVirtualPage>,
    navigationRequestPage: Int,
    navigationRequestToken: Int,
    navigationCenterFraction: Float,
    /**
     * True for animated follow transitions (TTS). Vertical navigation is
     * otherwise instant; animating every jump would visibly scroll long
     * distances. TTS follow moves one page/highlight at a time, where an
     * instant snap reads as jarring stutter.
     */
    animateNavigation: Boolean = false,
    showPageGap: Boolean,
    showPageNumberOverlay: Boolean,
    searchResults: List<SharedPdfSearchResult>,
    ttsPageIndex: Int?,
    ttsHighlightBounds: List<PdfPageBounds>,
    activeStroke: List<PdfPagePoint>,
    // Pdf page index that owns the in-flight stroke, or null when no stroke
    // is in flight. Like Android's single drawingState, one stroke runs at a
    // time, but it may start on ANY visible page (free drawing).
    activeStrokeOwnerPdfPage: Int? = null,
    customFontFamilies: Map<String, FontFamily> = emptyMap(),
    highlighterSnapEnabled: Boolean = false,
    isStylusOnlyMode: Boolean = false,
    verticalScrollController: SharedMobilePdfVerticalScrollController? = null,
    autoScrollPlaying: Boolean,
    autoScrollTemporarilyPaused: Boolean,
    autoScrollSpeed: Float,
    autoScrollMusicianMode: Boolean,
    onAutoScrollInteraction: (Long) -> Unit,
    onVisiblePageChanged: (Int) -> Unit,
    onCanvasSizeChanged: (IntSize) -> Unit,
    onFinishInkStroke: (Int, Boolean) -> Unit,
    onInkStrokeEnd: (Int) -> Unit = {},
    onExternalLink: (String) -> Unit,
    onInternalLink: (Int) -> Unit,
    onExistingHighlightTap: (SharedPdfAnnotation) -> Unit,
    onHighlight: (Int, com.aryan.reader.shared.pdf.PdfTextSelectionRange, String, List<PdfPageBounds>, Int, HighlightStyle, Boolean) -> Unit,
    onReadAloud: (Int, Int) -> Unit,
    onAiDefine: ((String) -> Unit)? = null,
    onOpenPaletteManager: (() -> Unit)? = null,
    onClipboardError: ((String) -> Unit)? = null,
    userScrollEnabled: Boolean,
    isScrollLocked: Boolean,
    zoomCamera: PdfZoomCamera,
    onZoomCameraChanged: (PdfZoomCamera) -> Unit,
    textDraft: SharedPdfTextDraft?,
    onTextDraftChange: (SharedPdfTextDraft) -> Unit,
    onTextPageTap: (hit: SharedPdfAnnotation?, pageIndex: Int, xRel: Float, yRel: Float, canvasSize: IntSize) -> Unit,
    richTextController: SharedPdfRichTextController?,
    isRichTextEditingEnabled: Boolean,
    onTextDraftParagraphUiStateChanged: (RichParagraphUiState, TextRange) -> Unit = { _, _ -> },
    textDraftPendingSelection: SharedPdfTextBoxPendingSelection? = null,
    onPageCanvasSizeChanged: (Int, IntSize) -> Unit = { _, _ -> },
    showAllTextHighlights: Boolean = false,
    onAllTextHighlightsLoadingChange: (Boolean) -> Unit = {},
    onToggleChrome: () -> Unit,
    // Dismisses any active text selection/menu from the screen (a tap outside the page canvas or
    // on another page): the dismissing tap must only clear the selection.
    textSelectionClearTrigger: Long = 0L,
    onTextSelectionActiveChange: (pageIndex: Int, active: Boolean) -> Unit = { _, _ -> },
    isTextSelectionActiveElsewhere: (pageIndex: Int) -> Boolean = { false },
    modifier: Modifier = Modifier,
    eraserStrokeWidth: Float = SharedPdfAnnotationDefaults.configFor(PdfInkTool.ERASER).strokeWidth,
    onInkStrokeStart: (Int) -> Boolean = { false },
    onEraseAnnotations: (Int, Set<String>) -> Unit = { _, _ -> },
    /**
     * SELECT-tool host forwarded to every page surface (null when inactive).
     */
    selectionHost: SharedPdfInkSelectionPageHost? = null,
    /**
     * Page surface window rects keyed by PDF page index (powers the floating
     * selection edit-bar anchor). Separate from the display-keyed text-drag
     * map because blank pages shift display indices.
     */
    onPageSurfaceWindowRectChanged: (Int, Rect) -> Unit = { _, _ -> },
    /**
     * Compact text-box action menu handler (Android benchmark
     * onTextBoxMenuAction: delete / duplicate / lock). Null hides the menu.
     */
    onTextBoxMenuAction: ((SharedPdfTextBoxMenuAction) -> Unit)? = null,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.pageIndex.coerceIn(0, pageCount - 1))
    val scope = rememberCoroutineScope()
    val isListDragged by listState.interactionSource.collectIsDraggedAsState()
    DisposableEffect(verticalScrollController, listState, pageCount) {
        verticalScrollController?.attach(listState, pageCount)
        onDispose { verticalScrollController?.detach() }
    }
    var viewportSize by remember(book.id) { mutableStateOf(IntSize.Zero) }
    var musicianLeftHoldProgress by remember(book.id) { mutableStateOf(0f) }
    var musicianRightHoldProgress by remember(book.id) { mutableStateOf(0f) }
    // Android parity (PdfPageComposable activeDraggingHandle): zoom, pan and
    // list scroll are disabled while a text-selection handle drag is active.
    var selectionDragActive by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(isListDragged) {
        if (isListDragged && autoScrollPlaying) onAutoScrollInteraction(300L)
    }
    LaunchedEffect(autoScrollPlaying, autoScrollTemporarilyPaused, autoScrollSpeed, listState) {
        if (!autoScrollPlaying || autoScrollTemporarilyPaused) return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val frame = withFrameNanos { it }
            val deltaSeconds = (frame - previousFrame) / 1_000_000_000f
            previousFrame = frame
            if (deltaSeconds <= 0f || deltaSeconds > 0.1f) continue
            recordSharedPdfFrame((deltaSeconds * 1_000f).toLong())
            listState.scrollBy(pdfAutoScrollPixelsPerSecond(autoScrollSpeed) * deltaSeconds)
        }
    }
    val navigationRender = rememberSharedMobilePdfPageRender(
        book = book,
        pageIndex = sharedPdfPdfPageIndexAt(virtualLayout, navigationRequestPage)
            ?: sharedPdfNearestPdfPageIndex(virtualLayout, navigationRequestPage)
            ?: 0,
        zoomScale = zoomCamera.scale,
        password = pdfPassword,
        reverseColorMode = reverseColorMode,
        preserveImageColors = preserveImageColors,
    )
    // Keyed on "is the viewport measured yet" rather than its exact size: a
    // rotation used to re-run this scroll and yank the reader back to whatever
    // page was last *requested* (a TOC entry from minutes ago, say) instead of
    // the page the reader was on. Android never re-navigates on a layout change.
    // Rotation position is owned by the orientation re-anchor below.
    val hasMeasuredViewport = viewportSize.height > 0
    LaunchedEffect(navigationRequestToken, pageCount, hasMeasuredViewport, navigationRender.aspectRatio, animateNavigation) {
        if (viewportSize.height <= 0) return@LaunchedEffect
        val target = navigationRequestPage.coerceIn(0, pageCount - 1)
        val pageHeight = (viewportSize.width / navigationRender.aspectRatio.coerceIn(0.1f, 10f)).roundToInt()
        val centeredOffset = centeredPdfPageScrollOffset(
            viewportHeightPx = viewportSize.height,
            pageHeightPx = pageHeight,
            pageFraction = navigationCenterFraction
        )
        // Vertical-scroll navigation is instant except for TTS follow:
        // paginated TTS already animates (animatesPagination), and an
        // instant snap on every chunk change reads as jarring stutter.
        // Long non-TTS jumps stay instant so they don't visibly scroll the
        // whole way.
        if (animateNavigation) {
            listState.animateScrollToItem(
                index = target,
                scrollOffset = centeredOffset
            )
        } else {
            listState.scrollToItem(
                index = target,
                scrollOffset = centeredOffset
            )
        }
    }
    LaunchedEffect(listState, pageCount) {
        snapshotFlow {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                kotlin.math.abs((item.offset + item.size / 2) - center)
            }?.index ?: listState.firstVisibleItemIndex
        }
            .distinctUntilChanged()
            .collect { visiblePage ->
                onVisiblePageChanged(visiblePage.coerceIn(0, pageCount - 1))
            }
    }
    // Android parity (PdfVerticalReader viewport resize): rotating reflows every
    // page — their height follows the new width — so the retained pixel offset
    // points inside a different page. Android keeps the page that owned the
    // viewport pinned to the top and follows the same camera rules: a locked
    // pane refits to the page, an unlocked one keeps the user's zoom.
    val latestZoomCamera by rememberUpdatedState(zoomCamera)
    val latestIsScrollLocked by rememberUpdatedState(isScrollLocked)
    val latestOnZoomCameraChanged by rememberUpdatedState(onZoomCameraChanged)
    var previousViewportSize by remember(book.id) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(viewportSize) {
        val previous = previousViewportSize
        previousViewportSize = viewportSize
        if (!sharedReaderViewportFlippedOrientation(
                previousWidthPx = previous.width,
                previousHeightPx = previous.height,
                currentWidthPx = viewportSize.width,
                currentHeightPx = viewportSize.height,
            )
        ) {
            return@LaunchedEffect
        }
        // Same anchor Android keeps: the page that owned the viewport when the
        // flip landed (`targetPageDuringResize` is captured the same way).
        val anchor = state.pageIndex.coerceIn(0, pageCount - 1)
        val camera = latestZoomCamera
        val viewport = PdfZoomSize(viewportSize.width.toFloat(), viewportSize.height.toFloat())
        when {
            latestIsScrollLocked -> latestOnZoomCameraChanged(PdfZoomCamera())
            camera.isZoomed() -> latestOnZoomCameraChanged(
                camera.normalized(viewport, viewport, maxScale = PDF_MAX_ZOOM_SCALE)
            )
        }
        listState.scrollToItem(index = anchor, scrollOffset = 0)
    }
    Box(modifier) {
        SharedMobilePdfZoomViewport(
            camera = zoomCamera,
            onCameraChanged = onZoomCameraChanged,
            zoomEnabled = userScrollEnabled && state.selectedTool == PdfInkTool.NONE && !selectionDragActive,
            tapGesturesEnabled = state.selectedTool == PdfInkTool.NONE || state.selectedTool == PdfInkTool.TEXT || isStylusOnlyMode,
            maxScale = PDF_MAX_ZOOM_SCALE,
            verticalDocumentMode = true,
            onSingleTap = { onToggleChrome() },
            modifier = Modifier.fillMaxSize()
        ) { zoomCamera ->
            val zoomScale = zoomCamera.scale
            LazyColumn(
                state = listState,
                userScrollEnabled = userScrollEnabled && state.selectedTool == PdfInkTool.NONE && !selectionDragActive,
                modifier = Modifier.fillMaxSize().onSizeChanged { viewportSize = it },
                contentPadding = PaddingValues(0.dp),
                // Android parity (calculatePdfVerticalPageLayoutPx single-page branch):
                // a one-page vertical document is centred in the viewport. Center
                // only consumes free space, so taller-than-viewport pages still
                // start at the top and scroll normally.
                verticalArrangement = if (isPdfVerticalSinglePageCentered(pageCount)) {
                    Arrangement.Center
                } else {
                    Arrangement.spacedBy(if (showPageGap) 8.dp else 0.dp)
                }
            ) {
                items(
                    count = pageCount,
                    key = { page ->
                        when (val virtualPage = virtualLayout[page]) {
                            is SharedPdfVirtualPage.PdfPage -> "pdf-${virtualPage.pdfIndex}"
                            is SharedPdfVirtualPage.BlankPage -> "blank-$page-${virtualPage.insertion.id}"
                        }
                    }
                ) { page ->
                    val pdfPage = sharedPdfPdfPageIndexAt(virtualLayout, page)
                    if (pdfPage == null) {
                        SharedMobilePdfBlankPageSurface(
                            insertion = (virtualLayout[page] as SharedPdfVirtualPage.BlankPage).insertion,
                            displayIndex = page,
                            displayPageCount = pageCount,
                            activeTheme = activeTheme,
                            showPageNumberOverlay = showPageNumberOverlay,
                            richTextController = richTextController,
                            isRichTextEditingEnabled = isRichTextEditingEnabled,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        val render = rememberSharedMobilePdfPageRender(
                            book, pdfPage, zoomScale, pdfPassword,
                            reverseColorMode, preserveImageColors,
                        )
                        SharedMobilePdfPageSurface(
                        book = book,
                        pdfPassword = pdfPassword,
                        pageIndex = pdfPage,
                        pageCount = pageCount,
                        overlayPageNumber = page + 1,
                        overlayPageCount = pageCount,
                        pageRender = render,
                        zoomCamera = zoomCamera,
                        activeTheme = activeTheme,
                        reverseColorMode = reverseColorMode,
                        preserveImageColors = preserveImageColors,
                        textureAlpha = textureAlpha,
                        showPageNumberOverlay = showPageNumberOverlay,
                        searchResults = searchResults.filter { it.pageIndex == pdfPage },
                        focusedSearchResult = searchResults.getOrNull(state.activeSearchResultIndex)
                            ?.takeIf { it.pageIndex == pdfPage },
                        searchHighlightMode = state.searchHighlightMode,
                        // TTS highlight stays visible while zoomed (Android
                        // parity): suppressing it made speech appear
                        // un-highlighted the moment the user pinched in.
                        ttsHighlights = if (ttsPageIndex == pdfPage) ttsHighlightBounds else emptyList(),
                        annotations = state.annotations.filter { it.pageIndex == pdfPage },
                        activeStroke = activeStroke,
                        customFontFamilies = customFontFamilies,
                        highlighterSnapEnabled = highlighterSnapEnabled,
                        isStylusOnlyMode = isStylusOnlyMode,
                        selectedTool = state.selectedTool,
                        selectedColorArgb = state.selectedColorArgb,
                        strokeWidth = state.strokeWidth,
                        textDraft = textDraft,
                        onTextDraftChange = onTextDraftChange,
                        onTextPageTap = onTextPageTap,
                        onTextDraftParagraphUiStateChanged = onTextDraftParagraphUiStateChanged,
                        textDraftPendingSelection = textDraftPendingSelection,
                        onPageCanvasSizeChanged = onPageCanvasSizeChanged,
                        richTextController = richTextController,
                        isRichTextEditingEnabled = isRichTextEditingEnabled,
                        displayPageIndex = page,
                        onExternalLink = onExternalLink,
                        onInternalLink = onInternalLink,
                        onExistingHighlightTap = onExistingHighlightTap,
                        onHighlight = onHighlight,
                        onReadAloud = onReadAloud,
                        onAiDefine = onAiDefine,
                        onOpenPaletteManager = onOpenPaletteManager,
                        onClipboardError = onClipboardError,
                        onCanvasSizeChanged = onCanvasSizeChanged,
                        onFinishInkStroke = onFinishInkStroke,
                            showAllTextHighlights = showAllTextHighlights,
                            onAllTextHighlightsLoadingChange = onAllTextHighlightsLoadingChange,
                            onSelectionDragActiveChange = { selectionDragActive = it },
                            textSelectionClearTrigger = textSelectionClearTrigger,
                            onTextSelectionActiveChange = onTextSelectionActiveChange,
                            isTextSelectionActiveElsewhere = isTextSelectionActiveElsewhere,
                            eraserStrokeWidth = eraserStrokeWidth,
                            onInkStrokeStart = onInkStrokeStart,
                            onEraseAnnotations = onEraseAnnotations,
                            isActiveStrokeOwner = activeStrokeOwnerPdfPage == null || activeStrokeOwnerPdfPage == pdfPage,
                            onInkStrokeEnd = onInkStrokeEnd,
                            selectionHost = selectionHost,
                            onSurfaceWindowRectChanged = { rect -> onPageSurfaceWindowRectChanged(pdfPage, rect) },
                            onTextBoxMenuAction = onTextBoxMenuAction,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        if (autoScrollMusicianMode) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 100.dp)
                    .fillMaxWidth(0.25f)
                    .fillMaxHeight(0.4f)
                    .border(2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .pointerInput(book.id) {
                        awaitEachGesture {
                            awaitFirstDown()
                            var longPressTriggered = false
                            val holdJob = scope.launch {
                                val start = TimeSource.Monotonic.markNow()
                                while (isActive) {
                                    val elapsedMillis = start.elapsedNow().inWholeMilliseconds
                                    musicianLeftHoldProgress =
                                        (elapsedMillis / PdfMusicianHoldDurationMillis.toFloat()).coerceIn(0f, 1f)
                                    if (elapsedMillis >= PdfMusicianHoldDurationMillis) {
                                        musicianLeftHoldProgress = 0f
                                        longPressTriggered = true
                                        val plan = planPdfMusicianGesture(isRightRegion = false, isLongPress = true)
                                        onAutoScrollInteraction(plan.pauseMillis)
                                        listState.scrollToItem(0)
                                        break
                                    }
                                    delay(16L)
                                }
                            }
                            val up = waitForUpOrCancellation()
                            holdJob.cancel()
                            musicianLeftHoldProgress = 0f
                            if (!longPressTriggered && up != null) {
                                up.consume()
                                val plan = planPdfMusicianGesture(isRightRegion = false, isLongPress = false)
                                onAutoScrollInteraction(plan.pauseMillis)
                                scope.launch { listState.scrollBy(viewportSize.height * plan.relativeViewportDelta) }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (musicianLeftHoldProgress > 0f) {
                    CircularProgressIndicator(
                        progress = { musicianLeftHoldProgress },
                        modifier = Modifier.size(48.dp).alpha(0.6f),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent,
                        strokeWidth = 4.dp,
                    )
                    Icon(Icons.Default.ArrowUpward, null, Modifier.size(24.dp).alpha(0.6f))
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 8.dp, top = 100.dp)
                    .fillMaxWidth(0.25f)
                    .fillMaxHeight(0.4f)
                    .border(2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .pointerInput(book.id, pageCount) {
                        awaitEachGesture {
                            awaitFirstDown()
                            var longPressTriggered = false
                            val holdJob = scope.launch {
                                val start = TimeSource.Monotonic.markNow()
                                while (isActive) {
                                    val elapsedMillis = start.elapsedNow().inWholeMilliseconds
                                    musicianRightHoldProgress =
                                        (elapsedMillis / PdfMusicianHoldDurationMillis.toFloat()).coerceIn(0f, 1f)
                                    if (elapsedMillis >= PdfMusicianHoldDurationMillis) {
                                        musicianRightHoldProgress = 0f
                                        longPressTriggered = true
                                        val plan = planPdfMusicianGesture(isRightRegion = true, isLongPress = true)
                                        onAutoScrollInteraction(plan.pauseMillis)
                                        listState.scrollToItem(pageCount - 1, Int.MAX_VALUE)
                                        break
                                    }
                                    delay(16L)
                                }
                            }
                            val up = waitForUpOrCancellation()
                            holdJob.cancel()
                            musicianRightHoldProgress = 0f
                            if (!longPressTriggered && up != null) {
                                up.consume()
                                val plan = planPdfMusicianGesture(isRightRegion = true, isLongPress = false)
                                onAutoScrollInteraction(plan.pauseMillis)
                                scope.launch { listState.scrollBy(viewportSize.height * plan.relativeViewportDelta) }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (musicianRightHoldProgress > 0f) {
                    CircularProgressIndicator(
                        progress = { musicianRightHoldProgress },
                        modifier = Modifier.size(48.dp).alpha(0.6f),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent,
                        strokeWidth = 4.dp,
                    )
                    Icon(Icons.Default.ArrowDownward, null, Modifier.size(24.dp).alpha(0.6f))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SharedMobilePdfPaginatedPages(
    book: BookItem,
    pdfPassword: String?,
    state: SharedPdfReaderState,
    activeTheme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode,
    preserveImageColors: Boolean,
    textureAlpha: Float,
    pageCount: Int,
    virtualLayout: List<SharedPdfVirtualPage>,
    navigationRequestPage: Int,
    navigationRequestToken: Int,
    animateNavigation: Boolean,
    useTwoPageSpread: Boolean,
    firstPageStandaloneInSpread: Boolean,
    rightToLeftPagination: Boolean,
    showPageNumberOverlay: Boolean,
    searchResults: List<SharedPdfSearchResult>,
    ttsPageIndex: Int?,
    ttsHighlightBounds: List<PdfPageBounds>,
    activeStroke: List<PdfPagePoint>,
    // Pdf page index that owns the in-flight stroke, or null when no stroke
    // is in flight. Like Android's single drawingState, one stroke runs at a
    // time, but it may start on ANY visible page (free drawing).
    activeStrokeOwnerPdfPage: Int? = null,
    customFontFamilies: Map<String, FontFamily> = emptyMap(),
    highlighterSnapEnabled: Boolean = false,
    isStylusOnlyMode: Boolean = false,
    tapToTurnPages: Boolean,
    pageTurnAnimationEnabled: Boolean = false,
    positionController: SharedMobilePdfPaginationPositionController? = null,
    onExternalLink: (String) -> Unit,
    onInternalLink: (Int) -> Unit,
    onExistingHighlightTap: (SharedPdfAnnotation) -> Unit,
    onHighlight: (Int, com.aryan.reader.shared.pdf.PdfTextSelectionRange, String, List<PdfPageBounds>, Int, HighlightStyle, Boolean) -> Unit,
    onReadAloud: (Int, Int) -> Unit,
    onAiDefine: ((String) -> Unit)? = null,
    onOpenPaletteManager: (() -> Unit)? = null,
    onClipboardError: ((String) -> Unit)? = null,
    userScrollEnabled: Boolean,
    isScrollLocked: Boolean,
    zoomCamera: PdfZoomCamera,
    onZoomCameraChanged: (PdfZoomCamera) -> Unit,
    textDraft: SharedPdfTextDraft?,
    onTextDraftChange: (SharedPdfTextDraft) -> Unit,
    onTextPageTap: (hit: SharedPdfAnnotation?, pageIndex: Int, xRel: Float, yRel: Float, canvasSize: IntSize) -> Unit,
    richTextController: SharedPdfRichTextController?,
    isRichTextEditingEnabled: Boolean,
    onTextDraftParagraphUiStateChanged: (RichParagraphUiState, TextRange) -> Unit = { _, _ -> },
    textDraftPendingSelection: SharedPdfTextBoxPendingSelection? = null,
    onPageCanvasSizeChanged: (Int, IntSize) -> Unit = { _, _ -> },
    onPageChanged: (Int) -> Unit,
    onManualPageTurnStarted: () -> Unit,
    onToggleChrome: () -> Unit,
    onCanvasSizeChanged: (IntSize) -> Unit,
    onFinishInkStroke: (Int, Boolean) -> Unit,
    onInkStrokeEnd: (Int) -> Unit = {},
    showAllTextHighlights: Boolean = false,
    onAllTextHighlightsLoadingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    eraserStrokeWidth: Float = SharedPdfAnnotationDefaults.configFor(PdfInkTool.ERASER).strokeWidth,
    onInkStrokeStart: (Int) -> Boolean = { false },
    onEraseAnnotations: (Int, Set<String>) -> Unit = { _, _ -> },
    textSelectionClearTrigger: Long = 0L,
    onTextSelectionActiveChange: (pageIndex: Int, active: Boolean) -> Unit = { _, _ -> },
    isTextSelectionActiveElsewhere: (pageIndex: Int) -> Boolean = { false },
    /**
     * SELECT-tool host forwarded to every page surface (null when inactive).
     */
    selectionHost: SharedPdfInkSelectionPageHost? = null,
    /**
     * Page surface window rects keyed by PDF page index (powers the floating
     * selection edit-bar anchor).
     */
    onPageSurfaceWindowRectChanged: (Int, Rect) -> Unit = { _, _ -> },
    /**
     * Compact text-box action menu handler (Android benchmark
     * onTextBoxMenuAction: delete / duplicate / lock). Null hides the menu.
     */
    onTextBoxMenuAction: ((SharedPdfTextBoxMenuAction) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var paginationViewportSize by remember(book.id) { mutableStateOf(IntSize.Zero) }
    var pagerWindowRect by remember(book.id) { mutableStateOf<Rect?>(null) }
    val pageSurfaceWindowRects = remember(book.id) { mutableStateMapOf<Int, Rect>() }
    var textDrag by remember(book.id) { mutableStateOf<SharedPdfTextDragState?>(null) }
    // Android parity: zoom is disabled while a text-selection handle drag runs.
    var paginatedSelectionDragActive by remember(book.id) { mutableStateOf(false) }
    val spreadStarts = remember(pageCount, useTwoPageSpread, firstPageStandaloneInSpread) {
        sharedMobilePdfSpreadStarts(pageCount, useTwoPageSpread, firstPageStandaloneInSpread)
    }
    fun pagerIndexForPage(pageIndex: Int): Int {
        val target = pageIndex.coerceIn(0, pageCount - 1)
        return spreadStarts.indexOfLast { it <= target }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = pagerIndexForPage(state.pageIndex),
        pageCount = { spreadStarts.size.coerceAtLeast(1) }
    )
    DisposableEffect(positionController, pagerState, spreadStarts) {
        positionController?.attach(pagerState, spreadStarts)
        onDispose { positionController?.detach() }
    }
    val isPagerDragged by pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isPagerDragged) {
        if (isPagerDragged) onManualPageTurnStarted()
    }
    // Android-benchmark realistic page turn: pager pages read their continuous
    // offset and render the curl while the turn animates. Purely a rendering policy:
    // it must not depend on the zoom scale. Gating it on `isZoomed()` swapped the
    // slot's geometry on the first zoom frame, re-measuring the page mid-pinch, and
    // page turns already require an unzoomed camera (pager userScrollEnabled).
    val realisticTurnActive = pageTurnAnimationEnabled
    val latestRealisticTurnActive by rememberUpdatedState(realisticTurnActive)
    val pagePaperColor = pdfPaginatedPagePaperColor(activeTheme)
    var pageTurnTouchY by remember(book.id) { mutableStateOf<Float?>(null) }
    LaunchedEffect(navigationRequestToken, spreadStarts) {
        val requestedPage = if (navigationRequestToken == 0) state.pageIndex else navigationRequestPage
        val target = pagerIndexForPage(requestedPage)
        if (pagerState.currentPage != target) {
            when {
                animateNavigation && shouldPlayRealisticPdfPageTurn(latestRealisticTurnActive, pagerState.currentPage, target) ->
                    pagerState.animateScrollToPage(target, animationSpec = RealisticPdfPageTurnAnimationSpec)
                animateNavigation -> pagerState.animateScrollToPage(target)
                else -> pagerState.scrollToPage(target)
            }
        }
    }
    LaunchedEffect(pagerState, spreadStarts) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                onPageChanged(spreadStarts.getOrElse(settledPage) { 0 })
            }
    }
    var previousSettledPage by remember(book.id) { mutableStateOf(pagerState.settledPage) }
    LaunchedEffect(pagerState.settledPage, isScrollLocked) {
        if (pagerState.settledPage != previousSettledPage) {
            if (!isScrollLocked) onZoomCameraChanged(PdfZoomCamera())
            previousSettledPage = pagerState.settledPage
        }
    }
    val dragEdgeThresholdPx = with(LocalDensity.current) { 60.dp.toPx() }
    val textDropPaddingPx = with(LocalDensity.current) { 14.dp.toPx() }
    fun startTextDrag(topLeft: Offset, canvasSize: IntSize, displayPage: Int) {
        val draft = textDraft ?: return
        textDrag = SharedPdfTextDragState(
            draftId = draft.id,
            originDisplayPage = displayPage,
            originPdfPage = draft.pageIndex,
            relWidth = draft.bounds.right - draft.bounds.left,
            relHeight = draft.bounds.bottom - draft.bounds.top,
            dragOffset = topLeft,
            originCanvasSize = canvasSize,
            dragWidthPx = (draft.bounds.right - draft.bounds.left) * canvasSize.width * zoomCamera.scale,
            dragHeightPx = (draft.bounds.bottom - draft.bounds.top) * canvasSize.height * zoomCamera.scale,
            dragCameraScale = zoomCamera.scale
        )
    }
    fun updateTextDrag(delta: Offset) {
        val drag = textDrag ?: return
        val pagerRect = pagerWindowRect
        var updated = drag.copy(dragOffset = drag.dragOffset + delta)
        if (pagerRect != null) {
            updated = updated.copy(
                dragOffset = Offset(
                    updated.dragOffset.x.coerceIn(pagerRect.left - drag.dragWidthPx * 0.25f, pagerRect.right - drag.dragWidthPx * 0.25f),
                    updated.dragOffset.y.coerceIn(pagerRect.top - drag.dragHeightPx * 0.5f, pagerRect.bottom - drag.dragHeightPx * 0.5f)
                )
            )
        }
        textDrag = updated
        if (pagerRect == null) return
        val midX = updated.dragOffset.x + updated.dragWidthPx * 0.25f
        val targetPager = when {
            midX <= pagerRect.left + dragEdgeThresholdPx -> (pagerState.currentPage - 1).coerceAtLeast(0)
            midX >= pagerRect.right - dragEdgeThresholdPx -> (pagerState.currentPage + 1).coerceAtMost(spreadStarts.lastIndex)
            else -> return
        }
        if (targetPager != pagerState.currentPage) {
            scope.launch { pagerState.animateScrollToPage(targetPager) }
        }
    }
    fun endTextDrag() {
        val drag = textDrag ?: return
        textDrag = null
        val draft = textDraft?.takeIf { it.id == drag.draftId } ?: return
        val pagerRect = pagerWindowRect ?: return
        val spreadStart = spreadStarts.getOrElse(pagerState.currentPage) { 0 }
        val currentSpreadPages = if (useTwoPageSpread && spreadStart + 1 < pageCount) listOf(spreadStart, spreadStart + 1) else listOf(spreadStart)
        val targetDisplay = if (drag.originDisplayPage in currentSpreadPages) drag.originDisplayPage else currentSpreadPages.first()
        val targetRect = pageSurfaceWindowRects[targetDisplay] ?: return
        val bounds = sharedPdfTextDropBounds(
            dropTopLeft = drag.dragOffset,
            targetRect = targetRect,
            relWidth = drag.relWidth,
            relHeight = drag.relHeight,
            paddingPx = textDropPaddingPx
        )
        val targetPdfPage = sharedPdfNearestPdfPageIndex(virtualLayout, targetDisplay) ?: drag.originPdfPage
        val targetCanvasHeight = (targetRect.height / zoomCamera.scale.coerceAtLeast(0.1f)).coerceAtLeast(1f)
        val fontScale = if (drag.originCanvasSize.height > 0) targetCanvasHeight / drag.originCanvasSize.height else 1f
        val scaledNorm = (draft.style.sharedPdfTextPageRelativeFontSize() * fontScale).coerceIn(0.012f, 0.12f)
        onTextDraftChange(
            draft.copy(
                pageIndex = targetPdfPage,
                bounds = bounds,
                isManuallySized = true,
                style = draft.style.copy(pageRelativeFontSize = scaledNorm)
            )
        )
    }
    fun cancelTextDrag() {
        textDrag = null
    }
    Box(
        modifier = modifier.onGloballyPositioned { pagerWindowRect = it.boundsInWindow() }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = userScrollEnabled && state.selectedTool == PdfInkTool.NONE && !zoomCamera.isZoomed(),
            reverseLayout = rightToLeftPagination,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    // Android benchmark: capture the touch Y of every gesture on the
                    // pager so the curl folds from the corner the reader touched.
                    if (realisticTurnActive) {
                        Modifier.pointerInput(book.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.firstOrNull { it.pressed }?.let { down ->
                                        pageTurnTouchY = down.position.y
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) { pagerPage ->
        // Android reads the continuous pager offset in composition for every frame
        // of a turn (`zIndex(-turnPageOffset)` plus a graphicsLayer lambda). Doing
        // the same here re-runs this whole pager slot — page tiles, text layers,
        // selection surfaces — once per animation frame, which is what makes the
        // realistic tap turn stutter on iOS. The slot now reads the offset through
        // a provider inside the layout/draw lambdas (no recomposition) and keeps
        // only the draw-order bucket in composition; see pdfPagerTurnStackOrder.
        val pageOffsetProvider = remember(pagerState, pagerPage) {
            {
                (pagerPage - pagerState.currentPage) - pagerState.currentPageOffsetFraction
            }
        }
        val turnStackOrder by remember(pageOffsetProvider, realisticTurnActive) {
            derivedStateOf {
                if (realisticTurnActive) pdfPagerTurnStackOrder(pageOffsetProvider()) else 0f
            }
        }
        // The pager mirror the curl has to cancel: reverseLayout plus the extra
        // placeRelative flip an Rtl host applies. See sharedPaginatedPagerRightToLeft.
        val pagerRightToLeft = sharedPaginatedPagerRightToLeft(
            reverseLayout = rightToLeftPagination,
            layoutDirectionIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        )
        // Pager natural position: the curl's counter-translation cancels the pager's
        // own translation while |offset| < 1, exactly like the Android benchmark, and
        // at |offset| >= 1 the page rests off-screen like a HorizontalPager slot.
        // A right-to-left pager mirrors its placement, so the sign flips with it.
        val turnSlotModifier = if (realisticTurnActive) {
            Modifier
                .zIndex(turnStackOrder)
                .graphicsLayer {
                    val turnPageOffset = pageOffsetProvider()
                    if (turnPageOffset <= 1f && turnPageOffset > -1f) {
                        translationX = sharedPaginatedCurlTranslationX(
                            pageOffset = turnPageOffset,
                            slotWidth = size.width,
                            rightToLeftPagination = pagerRightToLeft
                        )
                    }
                }
        } else {
            Modifier
        }
        val turnSheetModifier = if (realisticTurnActive) {
            Modifier
                .graphicsLayer {
                    if (pageOffsetProvider() != 0f) {
                        shadowElevation = 10f
                        shape = RectangleShape
                        clip = false
                    }
                }
                .realisticPageCurl(
                    pageOffsetProvider = pageOffsetProvider,
                    touchYProvider = { pageTurnTouchY },
                    paperColor = pagePaperColor,
                    rightToLeft = pagerRightToLeft
                )
        } else {
            Modifier
        }
        val spreadPages = remember(
            pagerPage,
            spreadStarts,
            pageCount,
            useTwoPageSpread,
            firstPageStandaloneInSpread,
            rightToLeftPagination
        ) {
            PdfSpreadLayout.visiblePageIndicesForDisplay(
                pageIndex = spreadStarts.getOrElse(pagerPage) { 0 },
                pageCount = pageCount,
                settings = ReaderSettings(
                    pageSpreadMode = if (useTwoPageSpread) {
                        ReaderPageSpreadMode.TWO_PAGE
                    } else {
                        ReaderPageSpreadMode.SINGLE
                    },
                    pdfFirstPageStandaloneInSpread = firstPageStandaloneInSpread
                ),
                isRightToLeft = rightToLeftPagination
            )
        }
        SharedMobilePdfZoomViewport(
            camera = zoomCamera,
            onCameraChanged = onZoomCameraChanged,
            zoomEnabled = userScrollEnabled && state.selectedTool == PdfInkTool.NONE && !paginatedSelectionDragActive,
            tapGesturesEnabled = state.selectedTool == PdfInkTool.NONE || state.selectedTool == PdfInkTool.TEXT || isStylusOnlyMode,
            maxScale = PDF_MAX_ZOOM_SCALE,
            onSingleTap = { offset ->
                val viewportWidthForTap = paginationViewportSize.width.toFloat()
                val edge = viewportWidthForTap * 0.25f
                // Android parity (PdfViewerScreen.onPaginationPreSingleTap): an edge
                // tap turns pages only while the page is unzoomed (1.02 tolerance) or
                // the scroll lock pins the camera, it counts as handled even at the
                // first/last spread (so the chrome stays put), and single-step turns
                // snap unless the realistic curl is playing.
                val canTurnPagesByTap = tapToTurnPages && (zoomCamera.scale <= 1.02f || isScrollLocked)
                fun turnPager(target: Int) {
                    if (target == pagerState.currentPage) return
                    onManualPageTurnStarted()
                    scope.launch {
                        if (shouldPlayRealisticPdfPageTurn(latestRealisticTurnActive, pagerState.currentPage, target)) {
                            pagerState.animateScrollToPage(target, animationSpec = RealisticPdfPageTurnAnimationSpec)
                        } else {
                            pagerState.scrollToPage(target)
                        }
                    }
                }
                fun edgeTarget(tappedLeftEdge: Boolean): Int? = pdfPaginationEdgeTarget(
                    currentPage = pagerPage,
                    lastPage = spreadStarts.lastIndex,
                    tappedLeftEdge = tappedLeftEdge,
                    rightToLeft = rightToLeftPagination,
                )
                when {
                    !canTurnPagesByTap -> onToggleChrome()
                    offset.x < edge -> turnPager(edgeTarget(tappedLeftEdge = true) ?: pagerPage)
                    offset.x > viewportWidthForTap - edge -> turnPager(edgeTarget(tappedLeftEdge = false) ?: pagerPage)
                    else -> onToggleChrome()
                }
            },
            modifier = turnSlotModifier
                .fillMaxSize()
                .onSizeChanged { paginationViewportSize = it }
        ) { activeZoomCamera ->
          val zoomScale = activeZoomCamera.scale
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val pageGap = if (spreadPages.size > 1) 8.dp else 0.dp
                val viewportHeight = maxHeight
                val slotWidth = (maxWidth - pageGap * (spreadPages.size - 1)) / spreadPages.size
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(pageGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    spreadPages.forEach { displayPage ->
                        val pdfPage = sharedPdfPdfPageIndexAt(virtualLayout, displayPage)
                        if (pdfPage == null) {
                            val insertion = (virtualLayout[displayPage] as SharedPdfVirtualPage.BlankPage).insertion
                            val aspectRatio = (insertion.widthPx / insertion.heightPx.coerceAtLeast(1f)).coerceIn(0.1f, 10f)
                            val widthLimited = slotWidth.value / viewportHeight.value <= aspectRatio
                            val fittedWidth = if (widthLimited) slotWidth else viewportHeight * aspectRatio
                            val fittedHeight = fittedWidth / aspectRatio
                            Box(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                SharedMobilePdfBlankPageSurface(
                                    insertion = insertion,
                                    displayIndex = displayPage,
                                    displayPageCount = pageCount,
                                    activeTheme = activeTheme,
                                    showPageNumberOverlay = showPageNumberOverlay,
                                    richTextController = richTextController,
                                    isRichTextEditingEnabled = isRichTextEditingEnabled,
                                    modifier = Modifier.size(fittedWidth, fittedHeight).then(turnSheetModifier)
                                )
                            }
                        } else {
                            val render = rememberSharedMobilePdfPageRender(
                                book, pdfPage, zoomScale, pdfPassword,
                                reverseColorMode, preserveImageColors,
                            )
                            val aspectRatio = render.aspectRatio.coerceIn(0.1f, 10f)
                            val widthLimited = slotWidth.value / viewportHeight.value <= aspectRatio
                            val fittedWidth = if (widthLimited) slotWidth else viewportHeight * aspectRatio
                            val fittedHeight = fittedWidth / aspectRatio
                            Box(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                SharedMobilePdfPageSurface(
                                    book = book,
                                    pdfPassword = pdfPassword,
                                    pageIndex = pdfPage,
                                    pageCount = pageCount,
                                    overlayPageNumber = displayPage + 1,
                                    overlayPageCount = pageCount,
                                    pageRender = render,
                                    zoomCamera = activeZoomCamera,
                                    activeTheme = activeTheme,
                                    reverseColorMode = reverseColorMode,
                                    preserveImageColors = preserveImageColors,
                                    textureAlpha = textureAlpha,
                                    showPageNumberOverlay = showPageNumberOverlay,
                                    searchResults = searchResults.filter { it.pageIndex == pdfPage },
                                    focusedSearchResult = searchResults.getOrNull(state.activeSearchResultIndex)
                                        ?.takeIf { it.pageIndex == pdfPage },
                                    searchHighlightMode = state.searchHighlightMode,
                                    // Same zoom parity as the vertical list above.
                                    ttsHighlights = if (ttsPageIndex == pdfPage) ttsHighlightBounds else emptyList(),
                                    annotations = state.annotations.filter { it.pageIndex == pdfPage },
                                    activeStroke = activeStroke,
                                    customFontFamilies = customFontFamilies,
                                    highlighterSnapEnabled = highlighterSnapEnabled,
                                    isStylusOnlyMode = isStylusOnlyMode,
                                    selectedTool = state.selectedTool,
                                    selectedColorArgb = state.selectedColorArgb,
                                    strokeWidth = state.strokeWidth,
                                    textDraft = textDraft,
                                    onTextDraftChange = onTextDraftChange,
                                    onTextPageTap = onTextPageTap,
                                    onTextDraftParagraphUiStateChanged = onTextDraftParagraphUiStateChanged,
                                    textDraftPendingSelection = textDraftPendingSelection,
                                    onPageCanvasSizeChanged = onPageCanvasSizeChanged,
                                    richTextController = richTextController,
                                    isRichTextEditingEnabled = isRichTextEditingEnabled,
                                    displayPageIndex = displayPage,
                                    onTextDragStart = ::startTextDrag,
                                    onTextDrag = ::updateTextDrag,
                                    onTextDragEnd = ::endTextDrag,
                                    onTextDragCancel = ::cancelTextDrag,
                                    isTextDraftDragging = textDrag?.draftId == textDraft?.id,
                                    containerWindowRect = pagerWindowRect,
                                    onExternalLink = onExternalLink,
                                    onInternalLink = onInternalLink,
                                    onExistingHighlightTap = onExistingHighlightTap,
                                    onHighlight = onHighlight,
                                    onReadAloud = onReadAloud,
                                    onAiDefine = onAiDefine,
                                    onOpenPaletteManager = onOpenPaletteManager,
                                    onClipboardError = onClipboardError,
                                    onCanvasSizeChanged = onCanvasSizeChanged,
                                    onFinishInkStroke = onFinishInkStroke,
                                    showAllTextHighlights = showAllTextHighlights,
                                    onAllTextHighlightsLoadingChange = onAllTextHighlightsLoadingChange,
                                    onSelectionDragActiveChange = { paginatedSelectionDragActive = it },
                                    textSelectionClearTrigger = textSelectionClearTrigger,
                                    onTextSelectionActiveChange = onTextSelectionActiveChange,
                                    isTextSelectionActiveElsewhere = isTextSelectionActiveElsewhere,
                                    eraserStrokeWidth = eraserStrokeWidth,
                                    onInkStrokeStart = onInkStrokeStart,
                                    onEraseAnnotations = onEraseAnnotations,
                                    isActiveStrokeOwner = activeStrokeOwnerPdfPage == null || activeStrokeOwnerPdfPage == pdfPage,
                                    onInkStrokeEnd = onInkStrokeEnd,
                                    selectionHost = selectionHost,
                                    onSurfaceWindowRectChanged = { rect ->
                                        pageSurfaceWindowRects[displayPage] = rect
                                        onPageSurfaceWindowRectChanged(pdfPage, rect)
                                    },
                                    onTextBoxMenuAction = onTextBoxMenuAction,
                                    modifier = Modifier.size(fittedWidth, fittedHeight).then(turnSheetModifier)
                                )
                            }
                        }
          }
        }
    }
}
            }
        }
            textDrag?.let { drag ->
                val draft = textDraft?.takeIf { it.id == drag.draftId } ?: return@let
                val leftInPager = (drag.dragOffset.x - (pagerWindowRect?.left ?: 0f)).roundToInt()
                val topInPager = (drag.dragOffset.y - (pagerWindowRect?.top ?: 0f)).roundToInt()
                val widthDp = with(LocalDensity.current) { drag.dragWidthPx.toDp() }
                val heightDp = with(LocalDensity.current) { drag.dragHeightPx.toDp() }
                Box(
                    modifier = Modifier
                        .zIndex(10f)
                        .offset { IntOffset(leftInPager, topInPager) }
                        .graphicsLayer {
                            scaleX = drag.dragCameraScale
                            scaleY = drag.dragCameraScale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .size(widthDp, heightDp)
                        .background(Color(0xFFFFFFFF), RoundedCornerShape(2.dp))
                        .border(1.dp, Color(0xFF444444), RoundedCornerShape(2.dp))
                ) {
                    Box(Modifier.padding(6.dp)) {
                        Text(
                            text = draft.text,
                            color = Color(0xFF111111),
                            fontSize = with(LocalDensity.current) { draft.style.sharedPdfTextFontSizePx(drag.originCanvasSize).toSp() },
                            fontFamily = sharedPdfFontFamily(draft.style.fontPath, customFontFamilies)
                                ?: sharedPdfFontFamily(draft.style.fontName, customFontFamilies),
                            textAlign = TextAlign.Start
                        )
                }
            }
        }
    }
}

/**
 * Box-chrome sizes in page px (mirror the overlay visuals so touch matches
 * sight): resize handles, drag pill + gap, action menu + buttons, bottom
 * space that flips pill/menu ends, resize minimum, menu-tap slop.
 */
private data class TextBoxChromeSizes(
    val handleSizePx: Float,
    val handleTouchPx: Float,
    val pillTouchWidthPx: Float,
    val pillTouchHeightPx: Float,
    val gapPx: Float,
    val menuWidthPx: Float,
    val menuHeightPx: Float,
    val menuButtonPx: Float,
    val menuDividerPx: Float,
    val bottomSpacePx: Float,
    val resizeMinPx: Float,
    val menuTapSlopPx: Float,
)

internal fun sharedMobilePdfSpreadStarts(
    pageCount: Int,
    useTwoPageSpread: Boolean,
    firstPageStandalone: Boolean
): List<Int> {
    return PdfSpreadLayout.spreadStartPageIndices(
        pageCount = pageCount,
        settings = ReaderSettings(
            pageSpreadMode = if (useTwoPageSpread) ReaderPageSpreadMode.TWO_PAGE else ReaderPageSpreadMode.SINGLE,
            pdfFirstPageStandaloneInSpread = firstPageStandalone
        )
    ).ifEmpty { listOf(0) }
}

internal fun sharedMobilePdfPageLabel(
    pageIndex: Int,
    pageCount: Int,
    useTwoPageSpread: Boolean,
    firstPageStandalone: Boolean
): String {
    return PdfSpreadLayout.pageRangeLabel(
        pageIndex = pageIndex,
        pageCount = pageCount,
        settings = ReaderSettings(
            pageSpreadMode = if (useTwoPageSpread) ReaderPageSpreadMode.TWO_PAGE else ReaderPageSpreadMode.SINGLE,
            pdfFirstPageStandaloneInSpread = firstPageStandalone
        )
    )
}

/**
 * Renders the highlight-all overlay, mirroring Android's PdfHighlightsLayer:
 * merged text-line rects, filled over the text; in light mode a full-page
 * scrim dims everything except the text (punched out with BlendMode.Clear).
 */
@Composable
internal fun SharedMobilePdfAllTextHighlightOverlay(
    bounds: List<PdfPageBounds>,
    isDarkMode: Boolean,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    if (bounds.isEmpty()) return
    val merged = remember(bounds) { sharedPdfMergeRectsIntoLines(bounds) }
    val colors = remember(isDarkMode, primaryColor) {
        sharedPdfHighlightAllColors(isDarkMode, primaryColor)
    }
    Canvas(modifier) {
        val canvasSize = size
        if (colors.scrimColor.alpha > 0f) {
            with(drawContext.canvas) {
                saveLayer(Rect(Offset.Zero, canvasSize), Paint())
                drawRect(colors.scrimColor, Offset.Zero, size)
                merged.forEach { item ->
                    val left = item.left * size.width
                    val top = item.top * size.height
                    val right = item.right * size.width
                    val bottom = item.bottom * size.height
                    if (right > left && bottom > top) {
                        drawRect(
                            color = Color.Transparent,
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                            blendMode = BlendMode.Clear,
                        )
                    }
                }
                restore()
            }
        }
        merged.forEach { item ->
            val left = item.left * size.width
            val top = item.top * size.height
            val right = item.right * size.width
            val bottom = item.bottom * size.height
            if (right > left && bottom > top) {
                drawRect(colors.rectColor, Offset(left, top), Size(right - left, bottom - top))
            }
        }
    }
}

@Composable
internal fun SharedMobilePdfSearchHighlightOverlay(
    backgroundBounds: List<PdfPageBounds>,
    focusedBounds: List<PdfPageBounds>,
    modifier: Modifier = Modifier
) {
    if (backgroundBounds.isEmpty() && focusedBounds.isEmpty()) return
    val focusedStrokeWidth = with(LocalDensity.current) { 3.dp.toPx() }
    Canvas(modifier) {
        fun drawSearchBounds(
            bounds: List<PdfPageBounds>,
            padding: Float,
            fill: Color,
            border: Color? = null,
        ) {
            bounds.forEach { item ->
                val left = item.left * size.width
                val top = item.top * size.height
                val right = item.right * size.width
                val bottom = item.bottom * size.height
                if (right > left && bottom > top) {
                    val paddedLeft = (left - padding).coerceAtLeast(0f)
                    val paddedTop = (top - padding).coerceAtLeast(0f)
                    val paddedRight = (right + padding).coerceAtMost(size.width)
                    val paddedBottom = (bottom + padding).coerceAtMost(size.height)
                    val paddedSize = androidx.compose.ui.geometry.Size(
                        paddedRight - paddedLeft,
                        paddedBottom - paddedTop,
                    )
                    drawRect(fill, Offset(paddedLeft, paddedTop), paddedSize)
                    if (border != null) {
                        drawRect(
                            color = border,
                            topLeft = Offset(paddedLeft, paddedTop),
                            size = paddedSize,
                            style = Stroke(width = focusedStrokeWidth),
                        )
                    }
                }
            }
        }
        drawSearchBounds(backgroundBounds, 3f, Color(0x66FFEB3B))
        drawSearchBounds(
            bounds = focusedBounds,
            padding = 5f,
            fill = Color(0x66FF6D00),
            border = Color(0xE6FF6D00),
        )
    }
}

@Composable
internal fun SharedMobilePdfTtsHighlightOverlay(
    bounds: List<PdfPageBounds>,
    modifier: Modifier = Modifier
) {
    if (bounds.isEmpty()) return
    Canvas(modifier) {
        bounds.forEach { item ->
            val left = item.left * size.width
            val top = item.top * size.height
            val right = item.right * size.width
            val bottom = item.bottom * size.height
            if (right > left && bottom > top) {
                drawRect(
                    color = Color(0x66FFCC33),
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(right - left, bottom - top)
                )
            }
        }
    }
}

/**
 * Jump-history bar: back / clear / forward, each weighted equally. Android
 * benchmark (`pdf/PdfToolbars.kt`).
 *
 * Visibility animation is the caller's responsibility so each host can keep its
 * own enter/exit spec.
 *
 * @param labels localized captions and content descriptions.
 */
@Composable
fun SharedMobilePdfJumpHistoryBar(
    backPage: Int?,
    forwardPage: Int?,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onClear: () -> Unit,
    labels: SharedPdfJumpHistoryBarLabels,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack, enabled = backPage != null, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = labels.jumpBack,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = backPage?.let { labels.page(it + 1) }.orEmpty(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onClear, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = labels.clear,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(labels.clear, maxLines = 1)
            }
            TextButton(onClick = onForward, enabled = forwardPage != null, modifier = Modifier.weight(1f)) {
                Text(
                    text = forwardPage?.let { labels.page(it + 1) }.orEmpty(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = labels.jumpForward,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** Localized strings for [SharedMobilePdfJumpHistoryBar]. */
data class SharedPdfJumpHistoryBarLabels(
    val jumpBack: String,
    val jumpForward: String,
    val clear: String,
    /** 1-based page caption, e.g. `"Page 7"`. */
    val page: (Int) -> String
)

enum class SharedPdfTtsOverlaySize { LARGE, MEDIUM, SMALL }

@Composable
internal fun SharedMobilePdfTtsControls(
    tts: SharedMobileEpubLocalTts,
    pageIndex: Int,
    pageCount: Int,
    chunkIndex: Int,
    chunkCount: Int,
    onPauseResume: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onLocate: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    overlaySize: SharedPdfTtsOverlaySize = SharedPdfTtsOverlaySize.LARGE,
    onOverlaySizeChange: (SharedPdfTtsOverlaySize) -> Unit = {},
) {
    var rate by remember(tts.speechRate) { mutableStateOf(tts.speechRate) }
    var pitch by remember(tts.speechPitch) { mutableStateOf(tts.speechPitch) }
    val isSpeaking = tts.state == SharedMobileEpubLocalTtsState.SPEAKING
    val isPreparing = chunkIndex < 0 || chunkCount <= 0
    val canPrevious = !isPreparing && (chunkIndex > 0 || pageIndex > 0)
    val canNext = !isPreparing && (chunkIndex < chunkCount - 1 || pageIndex < pageCount - 1)
    val status = if (isPreparing) "Preparing" else "Part ${chunkIndex + 1} of $chunkCount"

    Surface(
        modifier = modifier
            .widthIn(max = if (overlaySize == SharedPdfTtsOverlaySize.MEDIUM) 560.dp else 400.dp)
            .animateContentSize(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
    ) {
        AnimatedContent(
            targetState = overlaySize,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
            label = "PdfTtsOverlayUnified"
        ) { size ->
            when (size) {
                SharedPdfTtsOverlaySize.SMALL -> Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.LARGE) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.KeyboardArrowUp, "Expand TTS player", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.MEDIUM) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.KeyboardArrowLeft, "Expand TTS player", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    PdfTtsPlayButton(isSpeaking, isPreparing, onPauseResume, 36.dp, 20.dp)
                }

                SharedPdfTtsOverlaySize.MEDIUM -> Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onLocate)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Page ${pageIndex + 1}", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    IconButton(onClick = onPreviousPage, enabled = canPrevious, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.SkipPrevious, "Previous reading part")
                    }
                    PdfTtsPlayButton(isSpeaking, isPreparing, onPauseResume, 48.dp, 22.dp)
                    IconButton(onClick = onNextPage, enabled = canNext, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.SkipNext, "Next reading part")
                    }
                    IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.LARGE) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.KeyboardArrowUp, "Expand TTS player", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.SMALL) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.KeyboardArrowRight, "Collapse TTS player", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                SharedPdfTtsOverlaySize.LARGE -> Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                            Text("Device native", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onLocate, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.PushPin, "Locate current part", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.MEDIUM) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.KeyboardArrowDown, "Collapse TTS player", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onOverlaySizeChange(SharedPdfTtsOverlaySize.SMALL) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.KeyboardArrowRight, "Collapse TTS player", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onStop, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, "Stop reading", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Page ${pageIndex + 1}", style = MaterialTheme.typography.labelLarge)
                            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onPreviousPage, enabled = canPrevious, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.SkipPrevious, "Previous reading part")
                        }
                        PdfTtsPlayButton(isSpeaking, isPreparing, onPauseResume, 56.dp, 28.dp)
                        IconButton(onClick = onNextPage, enabled = canNext, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.SkipNext, "Next reading part")
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PdfTtsParameterSlider("Speed", rate, 0.5f..3f) {
                                rate = it
                                tts.setSpeechParameters(rate, pitch)
                            }
                            PdfTtsParameterSlider("Pitch", pitch, 0.5f..2f) {
                                pitch = it
                                tts.setSpeechParameters(rate, pitch)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PdfTtsPlayButton(
    isSpeaking: Boolean,
    isPreparing: Boolean,
    onClick: () -> Unit,
    buttonSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp
) {
    Box(Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
        FilledIconButton(
            onClick = onClick,
            enabled = !isPreparing,
            modifier = Modifier.size(buttonSize.coerceAtMost(56.dp)),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(if (isSpeaking) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause", modifier = Modifier.size(iconSize))
        }
        if (isPreparing) CircularProgressIndicator(Modifier.size(buttonSize), strokeWidth = 2.dp)
    }
}

@Composable
internal fun PdfTtsParameterSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text("$label ${((value * 10).roundToInt() / 10f)}×", style = MaterialTheme.typography.labelMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.height(20.dp))
    }
}

internal fun List<PdfPageBounds>.centerYFraction(): Float {
    if (isEmpty()) return 0.5f
    return ((minOf { it.top } + maxOf { it.bottom }) / 2f).coerceIn(0f, 1f)
}

@Composable
internal fun SharedMobilePdfPageSlider(
    pageIndex: Int,
    pageCount: Int,
    onPageChange: (Int) -> Unit,
    onScrubPreview: (Int?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var sliderValue by remember(pageCount) { mutableStateOf(pageIndex.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(pageIndex, isScrubbing) {
        if (!isScrubbing) sliderValue = pageIndex.toFloat()
    }
    DisposableEffect(Unit) {
        onDispose { scrubJob?.cancel() }
    }
    val maxPage = (pageCount - 1).coerceAtLeast(0)
    // PDF pages have no reader theme — they render on a light (white) page,
    // so derive chrome from a light page. Content (arrows) resolves to black
    // and stays visible regardless of the app/material theme.
    val sliderChrome = sharedReaderSliderChromeColors(
        pageBackground = androidx.compose.ui.graphics.Color.White,
        pageText = androidx.compose.ui.graphics.Color.Black,
        themePrimary = MaterialTheme.colorScheme.primary,
    )
    val activeColor = sliderChrome.activeTrackColor
    val inactiveColor = sliderChrome.inactiveTrackColor
    val contentColor = sliderChrome.contentColor
    // Android parity (PdfViewerScreen slider): bare bottom-chrome bar with
    // prev/next steppers flanking a ReaderMinimalSlider — no card surface.
    // Outer stacking padding stays caller-owned so the bar sits above the
    // jump bar exactly like the benchmark.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            ) {},
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    scrubJob?.cancel()
                    val target = pageIndex - 1
                    onPageChange(target.coerceIn(0, maxPage))
                    onScrubPreview(null)
                },
                enabled = pageCount > 1 && pageIndex > 0,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.NavigateBefore,
                    contentDescription = "Previous page",
                    tint = contentColor.copy(alpha = if (pageIndex > 0) 0.9f else 0.32f)
                )
            }
            ReaderMinimalSlider(
                value = (if (pageCount > 1) sliderValue else 0f).coerceIn(0f, maxPage.toFloat()),
                onValueChange = { next ->
                    isScrubbing = true
                    sliderValue = next
                    onScrubPreview(next.roundToInt().coerceIn(0, maxPage))
                    scrubJob?.cancel()
                    scrubJob = scope.launch {
                        delay(200)
                        onPageChange(next.roundToInt().coerceIn(0, maxPage))
                    }
                },
                onValueChangeFinished = {
                    scrubJob?.cancel()
                    onPageChange(sliderValue.roundToInt().coerceIn(0, maxPage))
                    isScrubbing = false
                    onScrubPreview(null)
                },
                valueRange = 0f..maxPage.coerceAtLeast(1).toFloat(),
                enabled = pageCount > 1,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                thumbColor = activeColor,
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
            )
            IconButton(
                onClick = {
                    scrubJob?.cancel()
                    val target = pageIndex + 1
                    onPageChange(target.coerceIn(0, maxPage))
                    onScrubPreview(null)
                },
                enabled = pageCount > 1 && pageIndex < maxPage,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.NavigateNext,
                    contentDescription = "Next page",
                    tint = contentColor.copy(alpha = if (pageIndex < maxPage) 0.9f else 0.32f)
                )
            }
        }
    }
}

/**
 * Full-bleed tap-swallowing overlay shown while page-scrubbing, with a centred
 * page-range card. Android benchmark (`pdf/PdfNavigationUI.kt:156`).
 */
@Composable
fun SharedMobilePdfPageScrubbingOverlay(
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .background(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Icon(
                SharedReaderIcons.Slider,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun SharedMobilePdfPageSurface(
    book: BookItem,
    pdfPassword: String?,
    pageIndex: Int,
    pageCount: Int,
    pageRender: SharedMobilePdfPageRender,
    zoomCamera: PdfZoomCamera,
    activeTheme: ReaderTheme,
    reverseColorMode: PdfReverseColorMode,
    preserveImageColors: Boolean,
    textureAlpha: Float,
    showPageNumberOverlay: Boolean,
    overlayPageNumber: Int = pageIndex + 1,
    overlayPageCount: Int = pageCount,
    searchResults: List<SharedPdfSearchResult>,
    focusedSearchResult: SharedPdfSearchResult?,
    searchHighlightMode: SearchHighlightMode,
    ttsHighlights: List<PdfPageBounds>,
    annotations: List<SharedPdfAnnotation>,
    activeStroke: List<PdfPagePoint>,
    customFontFamilies: Map<String, FontFamily> = emptyMap(),
    highlighterSnapEnabled: Boolean = false,
    isStylusOnlyMode: Boolean = false,
    selectedTool: PdfInkTool,
    selectedColorArgb: Int,
    strokeWidth: Float,
    textDraft: SharedPdfTextDraft?,
    onTextDraftChange: (SharedPdfTextDraft) -> Unit,
    onTextPageTap: (hit: SharedPdfAnnotation?, pageIndex: Int, xRel: Float, yRel: Float, canvasSize: IntSize) -> Unit,
    richTextController: SharedPdfRichTextController?,
    isRichTextEditingEnabled: Boolean,
    displayPageIndex: Int,
    onTextDraftParagraphUiStateChanged: (RichParagraphUiState, TextRange) -> Unit = { _, _ -> },
    textDraftPendingSelection: SharedPdfTextBoxPendingSelection? = null,
    onPageCanvasSizeChanged: (Int, IntSize) -> Unit = { _, _ -> },
    onTextDragStart: (Offset, IntSize, Int) -> Unit = { _, _, _ -> },
    onTextDrag: (Offset) -> Unit = {},
    onTextDragEnd: () -> Unit = {},
    onTextDragCancel: () -> Unit = {},
    isTextDraftDragging: Boolean = false,
    containerWindowRect: Rect? = null,
    onSurfaceWindowRectChanged: (Rect) -> Unit = {},
    onExternalLink: (String) -> Unit,
    onInternalLink: (Int) -> Unit,
    onExistingHighlightTap: (SharedPdfAnnotation) -> Unit,
    onHighlight: (Int, com.aryan.reader.shared.pdf.PdfTextSelectionRange, String, List<PdfPageBounds>, Int, HighlightStyle, Boolean) -> Unit,
    onReadAloud: (Int, Int) -> Unit,
    onAiDefine: ((String) -> Unit)? = null,
    onOpenPaletteManager: (() -> Unit)? = null,
    onClipboardError: ((String) -> Unit)? = null,
    onCanvasSizeChanged: (IntSize) -> Unit,
    onFinishInkStroke: (Int, Boolean) -> Unit,
    showAllTextHighlights: Boolean = false,
    onAllTextHighlightsLoadingChange: (Boolean) -> Unit = {},
    onSelectionDragActiveChange: (Boolean) -> Unit = {},
    textSelectionClearTrigger: Long = 0L,
    onTextSelectionActiveChange: (pageIndex: Int, active: Boolean) -> Unit = { _, _ -> },
    isTextSelectionActiveElsewhere: (pageIndex: Int) -> Boolean = { false },
    modifier: Modifier = Modifier,
    eraserStrokeWidth: Float = SharedPdfAnnotationDefaults.configFor(PdfInkTool.ERASER).strokeWidth,
    onInkStrokeStart: (Int) -> Boolean = { false },
    onEraseAnnotations: (Int, Set<String>) -> Unit = { _, _ -> },
    /**
     * SELECT-tool host (benchmark: Android `PdfVerticalReader` selection
     * wiring). Null when selection UI is inactive. Carries the selection,
     * live transform preview and all selection callbacks; the gesture
     * detector reads it through updated-state so in-flight gestures survive
     * the recompositions caused by live previews.
     */
    selectionHost: SharedPdfInkSelectionPageHost? = null,
    /**
     * True when this page may append to [activeStroke]: no stroke is in
     * flight anywhere, or this page owns it. Like Android's single
     * drawingState, one stroke runs at a time, but it may start on ANY
     * visible page. Read through [latestIsActiveStrokeOwner] inside the
     * gesture so an in-flight stroke survives recomposition.
     */
    isActiveStrokeOwner: Boolean = true,
    /**
     * Releases the stroke ownership claimed via [onInkStrokeStart]. Always
     * invoked when the gesture ends (finished, cancelled or swallowed) so a
     * stale owner can never block later strokes.
     */
    onInkStrokeEnd: (Int) -> Unit = {},
    /**
     * Compact text-box action menu handler (Android benchmark
     * onTextBoxMenuAction: delete / duplicate / lock). Null hides the menu.
     */
    onTextBoxMenuAction: ((SharedPdfTextBoxMenuAction) -> Unit)? = null,
) {
    var localCanvasSize by remember(pageIndex) { mutableStateOf(IntSize.Zero) }
    var pageSurfaceWindowRect by remember(pageIndex) { mutableStateOf(Rect.Zero) }
    var isEraserOverrideActive by remember(pageIndex) { mutableStateOf(false) }
    var eraserOverridePosition by remember(pageIndex) { mutableStateOf<Offset?>(null) }
    // Latest callbacks: the ink pointerInput block below is keyed on tool /
    // canvas / page (NOT on these lambdas) so an in-flight stroke survives the
    // recompositions caused by live eraser removal; updated-state reads keep
    // the gesture calling the current screen handlers (not stale captures).
    val latestOnInkStrokeStart by rememberUpdatedState(onInkStrokeStart)
    val latestOnEraseAnnotations by rememberUpdatedState(onEraseAnnotations)
    val latestIsActiveStrokeOwner by rememberUpdatedState(isActiveStrokeOwner)
    val latestOnInkStrokeEnd by rememberUpdatedState(onInkStrokeEnd)
    val latestSelectionHost by rememberUpdatedState(selectionHost)
    // Android parity (PdfVerticalReader globalDrawingModifier): the stroke
    // gesture is NOT re-keyed when the page's pixel size changes. Android keys
    // its drawing modifier on the document layout, so a re-measure (tile
    // re-render, zoom settle, inset change) never cancels an in-flight stroke
    // and wipes it. Read the current size through updated-state instead of
    // capturing it, so the geometry always matches the canvas being drawn on.
    val latestCanvasSize by rememberUpdatedState(localCanvasSize)
    // Android parity (scaledTouchSlop ≈ 8dp): floor the SELECT slop so taps
    // can't degrade into phantom moves on platforms reporting a tiny slop
    // (tap-to-select parity with `detectPdfInkSelectionGestures`).
    val selectionTouchSlopPx = sharedPdfSelectionTouchSlopPx(
        platformTouchSlopPx = LocalViewConfiguration.current.touchSlop,
        minTouchSlopPx = with(LocalDensity.current) { 8.dp.toPx() },
    )
    // Live transform preview overlaid on the stored annotations (same ids,
    // moved points). Only the selection page renders previews; everywhere
    // else the map lookup misses and base annotations show.
    val selectionPreviewById = selectionHost?.previewById.orEmpty()
    val effectiveAnnotations = remember(annotations, selectionPreviewById) {
        if (selectionPreviewById.isEmpty()) annotations
        else annotations.map { selectionPreviewById[it.id] ?: it }
    }
    // Fresh annotation reads for the gesture blocks below. Those
    // pointerInput blocks are keyed on tool/canvas/page (NOT on data) so an
    // in-flight gesture survives recompositions — but that also freezes the
    // lambdas captured at launch. Without updated-state indirection the
    // SELECT hit-tests keep reading the launch-era list after draws,
    // deletes, or undos: deleted ids stay hittable (a tap selects a ghost,
    // snapshots come back empty, no box/bar renders) and new strokes stay
    // unhittable until something restarts the block.
    val latestEffectiveAnnotations by rememberUpdatedState(effectiveAnnotations)
    val latestBaseAnnotations by rememberUpdatedState(annotations)
    // Fresh reads for the chrome/tap gesture block below. That pointerInput
    // block is keyed on page/canvas/display (NOT on data) so an in-flight
    // drag survives recompositions; updated-state reads keep it calling the
    // current handlers with current data.
    val latestTextTapDraft by rememberUpdatedState(textDraft)
    val latestTextTapAnnotations by rememberUpdatedState(annotations)
    val latestPageSurfaceWindowRect by rememberUpdatedState(pageSurfaceWindowRect)
    val latestContainerWindowRect by rememberUpdatedState(containerWindowRect)
    val textDensity = LocalDensity.current
    // Chrome sizes in page px (mirror the overlay visuals so touch matches
    // sight). Recomputed on zoom/density change; the gesture block is keyed
    // on zoom scale so it always captures fresh sizes.
    val textChromeSizes = remember(textDensity, zoomCamera.scale) {
        val s = zoomCamera.scale.takeIf { it.isFinite() && it > 0f } ?: 1f
        with(textDensity) {
            TextBoxChromeSizes(
                handleSizePx = (10f / s).dp.toPx(),
                handleTouchPx = (40f / s).dp.toPx(),
                pillTouchWidthPx = (72f / s).dp.toPx(),
                pillTouchHeightPx = (48f / s).dp.toPx(),
                gapPx = (8f / s).dp.toPx(),
                menuWidthPx = sharedPdfTextBoxActionMenuWidthDp().dp.toPx() / s,
                menuHeightPx = SharedPdfTextBoxActionMenuHeightDp.dp.toPx() / s,
                menuButtonPx = (24f / s).dp.toPx(),
                menuDividerPx = (1f / s).dp.toPx(),
                bottomSpacePx = 60.dp.toPx() / s,
                resizeMinPx = 50f / s,
                menuTapSlopPx = 12.dp.toPx(),
            )
        }
    }
    // Window-geometry snapshot behind this page (transformed page rect, the
    // camera that produced it, viewport rect). Scroll/layout re-fires the
    // observer that records it; zoom/pinch only moves camera state, so the
    // snapshot can lag the camera — liveVisiblePageBounds below repairs that
    // lag so high-res tiles always plan for the view on screen.
    var pageMeasure by remember(pageIndex) { mutableStateOf<PdfZoomWindowMeasure?>(null) }
    val liveVisiblePageBounds = remember(pageMeasure, zoomCamera) {
        pageMeasure?.let { livePdfPageVisibleBounds(it, zoomCamera) }
    }
    val textSession = rememberPdfTextPageSession(book, pageIndex, pdfPassword)
    var allTextHighlightBounds by remember(pageIndex) { mutableStateOf<List<PdfPageBounds>>(emptyList()) }
    LaunchedEffect(showAllTextHighlights, pageIndex, pageRender.bitmap, zoomCamera.scale, textSession) {
        if (zoomCamera.scale > 1f) {
            if (allTextHighlightBounds.isNotEmpty()) allTextHighlightBounds = emptyList()
            return@LaunchedEffect
        }
        if (!showAllTextHighlights) {
            if (allTextHighlightBounds.isNotEmpty()) allTextHighlightBounds = emptyList()
            return@LaunchedEffect
        }
        if (pageRender.bitmap == null) return@LaunchedEffect
        onAllTextHighlightsLoadingChange(true)
        val session = textSession
        val pdfiumBounds = if (session != null && session.pageCharCount > 0) {
            session.rectsForRangeNormalized(0, session.pageCharCount)
        } else {
            emptyList()
        }
        allTextHighlightBounds = if (pdfiumBounds.isNotEmpty()) {
            pdfiumBounds
        } else {
            sharedMobilePdfOcrTextBounds(book, pageIndex, pdfPassword)
        }
        onAllTextHighlightsLoadingChange(false)
    }
    fun searchResultBounds(result: SharedPdfSearchResult): List<PdfPageBounds> {
        return result.boundsList.ifEmpty {
            textSession?.rectsForRangeNormalized(result.matchIndex, result.matchLength).orEmpty()
        }
    }
    val allSearchHighlights = remember(textSession, searchResults, searchHighlightMode) {
        if (searchHighlightMode == SearchHighlightMode.ALL) searchResults.flatMap(::searchResultBounds)
        else emptyList()
    }
    val focusedSearchHighlights = remember(textSession, focusedSearchResult) { focusedSearchResult?.let(::searchResultBounds).orEmpty() }
    val embeddedAnnotations = rememberSharedMobilePdfEmbeddedAnnotations(book, pageIndex, pdfPassword)
    // A texture is dithering on an e-ink panel, not paper feel: the page is left solid.
    val textureBitmap = if (LocalEInkDisplay.current.enabled) null else sharedMobilePdfTextureBitmap(activeTheme)
    val highResolutionTiles = rememberSharedMobilePdfTileRenders(
        book = book,
        pageIndex = pageIndex,
        pageAspectRatio = pageRender.aspectRatio,
        zoomScale = zoomCamera.scale,
        visibleBounds = liveVisiblePageBounds,
        password = pdfPassword,
        reverseColorMode = reverseColorMode,
        preserveImageColors = preserveImageColors,
    )
    val pageColorFilter = sharedMobilePdfColorFilter(activeTheme, reverseColorMode)
        .takeUnless { pageRender.rasterizedReverseColorMode != null }
    // Install probe (behavior-neutral, fires once per page/tool/canvas key
    // change): proves whether the SELECT gesture block below is mounted for
    // this page. If these lines are absent while SELECT is active, the block
    // is never installed (tool/host/wiring) — no page.* log can ever follow.
    if (selectedTool == PdfInkTool.SELECT && selectionHost != null) {
        LaunchedEffect(pageIndex, localCanvasSize, isStylusOnlyMode) {
            pdfInkSelectionLog {
                "page.selectMount page=$pageIndex canvas=${localCanvasSize.width}x${localCanvasSize.height}"
            }
        }
    }
    // Box wrapper: the selection canvas below mounts as an unclipped sibling
    // so the box/handles/lasso stay visible past the page edge (benchmark:
    // Android's unclipped overlay), while the page content keeps its clip.
    Box(
        modifier = modifier.aspectRatio(pageRender.aspectRatio)
    ) {
    Surface(
        color = sharedMobilePdfPageBackground(activeTheme),
        contentColor = sharedMobilePdfPageTextColor(activeTheme),
        shape = RoundedCornerShape(2.dp),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged {
                localCanvasSize = it
                onCanvasSizeChanged(it)
                onPageCanvasSizeChanged(pageIndex, it)
            }
            .onGloballyPositioned { coordinates ->
                val page = coordinates.boundsInWindow()
                pageSurfaceWindowRect = page
                onSurfaceWindowRectChanged(page)
                val viewport = coordinates.findRootCoordinates().boundsInWindow()
                pageMeasure = PdfZoomWindowMeasure(
                    pageRect = PdfPageBounds(page.left, page.top, page.right, page.bottom),
                    camera = zoomCamera,
                    viewportRect = PdfPageBounds(viewport.left, viewport.top, viewport.right, viewport.bottom)
                )
            }
            .then(
                // SELECT never draws (benchmark: `canDraw` excludes SELECT);
                // its own gesture block below owns the finger instead.
                if (selectedTool == PdfInkTool.NONE || selectedTool == PdfInkTool.SELECT) Modifier
                else Modifier.pointerInput(selectedTool, pageIndex, isStylusOnlyMode) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!sharedPdfIsInkDownAllowed(isStylusOnlyMode, down.type)) {
                            return@awaitEachGesture
                        }
                        // Free drawing (Android parity): a stroke may start on
                        // ANY visible page. Single-stroke ownership is claimed
                        // in onInkStrokeStart and released in onInkStrokeEnd /
                        // onFinishInkStroke; every stroke-list clear below is
                        // owner-guarded so a concurrent gesture on another page
                        // can never wipe the in-flight stroke.
                        fun clearOwnedStroke() {
                            if (latestIsActiveStrokeOwner) {
                                (activeStroke as? MutableList<PdfPagePoint>)?.clear()
                            }
                        }
                        var eraserOverride = sharedPdfIsEraserOverride(down.type, false)
                        var strokeEraser = eraserOverride || selectedTool == PdfInkTool.ERASER
                        val isTextTool = selectedTool == PdfInkTool.TEXT
                        var committed = false
                        var lastEraserPoint: PdfPagePoint? = null
                        // Coalesced samples arrive in batches; track where the
                        // stroke last had geometry so the batch expansion can
                        // drop the duplicate the next batch repeats.
                        var lastEmittedScreenPosition: Offset? = null
                        val eventTimeOrigin = sharedPdfInkEventTimeOrigin(
                            epochMillis = currentTimestamp(),
                            uptimeMillis = down.uptimeMillis
                        )
                        fun hasCanvas(): Boolean =
                            latestCanvasSize.width > 0 && latestCanvasSize.height > 0
                        // Android parity (PdfViewerScreen onDrawStartStable /
                        // onDrawStable): the eraser deletes ink live during the
                        // drag via segment hit-testing, tracking the previous
                        // point exactly like the benchmark's lastEraserPoint.
                        fun eraseAtFinger(position: Offset, previous: PdfPagePoint?) {
                            if (!hasCanvas()) return
                            val point = position.toSharedMobilePdfPoint(latestCanvasSize)
                            val width = resolveEraserStrokeWidth(eraserOverride, strokeWidth, eraserStrokeWidth)
                            // Fresh list (same stale-capture trap as the SELECT
                            // providers above): the eraser must miss deleted
                            // strokes and hit newly drawn ones.
                            val hits = latestBaseAnnotations.filter { it.pageIndex == pageIndex && it.kind == PdfAnnotationKind.INK }
                                .filter {
                                    SharedPdfInkRenderer.isAnnotationHit(
                                        it,
                                        point,
                                        latestCanvasSize.width.toFloat(),
                                        pageRender.aspectRatio,
                                        width,
                                        previous
                                    )
                                }
                                .map { it.id }
                                .toSet()
                            if (hits.isNotEmpty()) latestOnEraseAnnotations(pageIndex, hits)
                            lastEraserPoint = point
                        }
                        // Android parity (PdfVerticalReader globalDrawingModifier):
                        // the stroke starts on the pointer DOWN. Android runs
                        // `onDrawStart` immediately and consumes the down; it
                        // never waits for the touch slop. The old slop gate both
                        // delayed the first ink and started the stroke from the
                        // previous event position, which is why iOS strokes could
                        // land away from the touch and short flicks drew nothing.
                        if (isTextTool) {
                            // Android never installs its drawing gesture for the
                            // text tool (the text layer owns the touch). Keep the
                            // popup-dismissal parity without drawing or consuming.
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: return@awaitEachGesture
                                if (change.changedToUp()) {
                                    if (latestOnInkStrokeStart(pageIndex)) clearOwnedStroke()
                                    return@awaitEachGesture
                                }
                            }
                        }
                        // Android parity (onDrawStartStable): a stroke that begins
                        // while the tool-settings popup is open only dismisses the
                        // popup — the touch draws nothing.
                        if (latestOnInkStrokeStart(pageIndex)) {
                            clearOwnedStroke()
                            return@awaitEachGesture
                        }
                        if (strokeEraser) {
                            if (hasCanvas()) {
                                eraserOverridePosition = down.position
                                isEraserOverrideActive = true
                                eraseAtFinger(down.position, null)
                            }
                        } else {
                            clearOwnedStroke()
                            if (hasCanvas()) {
                                (activeStroke as? MutableList<PdfPagePoint>)?.add(
                                    down.position.toSharedMobilePdfPoint(
                                        size = latestCanvasSize,
                                        timestamp = eventTimeOrigin + down.uptimeMillis
                                    )
                                )
                                if (eraserOverride) eraserOverridePosition = down.position
                            }
                        }
                        lastEmittedScreenPosition = down.position
                        // Android parity: the down is consumed so no parent
                        // scroll/pager gesture can steal a stroke that has
                        // already started drawing.
                        down.consume()
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                // Android exposes the stylus barrel button on
                                // the pointer event, while iOS exposes the
                                // equivalent Pencil shortcut as shared state.
                                if (!eraserOverride && down.type == PointerType.Stylus &&
                                    sharedPdfStylusBarrelPressed(event)
                                ) {
                                    eraserOverride = true
                                    strokeEraser = true
                                    if (hasCanvas()) {
                                        eraserOverridePosition = down.position
                                        isEraserOverrideActive = true
                                    }
                                }
                                if (event.changes.size > 1) {
                                    // Android parity (PdfVerticalReader): a second
                                    // pointer cancels the stroke (onDrawCancel
                                    // discards it), so a resting palm or a second
                                    // finger behaves the same on both platforms.
                                    clearOwnedStroke()
                                    return@awaitEachGesture
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                                if (change.changedToUp()) {
                                    change.consume()
                                    // Android parity (PdfPageComposable tap ->
                                    // onDrawStart -> onDrawEnd): the stroke list
                                    // already holds the down point, so a plain tap
                                    // commits a single-point ink dot here.
                                    onFinishInkStroke(pageIndex, eraserOverride)
                                    committed = true
                                    return@awaitEachGesture
                                }
                                if (!change.pressed) continue
                                // Android parity (onDrawStable): every movement
                                // feeds the in-flight stroke. Android never skips
                                // a change because something upstream consumed it,
                                // and neither do we — gating on isConsumed was the
                                // main reason iOS strokes stopped mid-line when a
                                // parent gesture claimed the pointer.
                                //
                                // Ownership is only lost through an external reset
                                // (tool switch, minimized dock, page turn): stop
                                // feeding a stroke that no longer previews or
                                // commits.
                                if (!latestIsActiveStrokeOwner) {
                                    return@awaitEachGesture
                                }
                                // A single change can carry a whole batch of
                                // coalesced samples; only the last one is in
                                // `position`. Feed all of them, or the curve
                                // between two of them is drawn as a chord.
                                val samples = sharedPdfInkSamplesForChange(
                                    historical = change.historical.map {
                                        SharedPdfInkSample(it.position, it.uptimeMillis)
                                    },
                                    current = SharedPdfInkSample(change.position, change.uptimeMillis),
                                    lastEmittedPosition = lastEmittedScreenPosition,
                                    minDistancePx = SHARED_PDF_INK_MIN_SAMPLE_DISTANCE_PX
                                )
                                if (samples.isEmpty()) continue
                                for (sample in samples) {
                                    if (!latestIsActiveStrokeOwner) {
                                        return@awaitEachGesture
                                    }
                                    if (strokeEraser) {
                                        if (hasCanvas()) {
                                            eraseAtFinger(sample.position, lastEraserPoint)
                                            eraserOverridePosition = sample.position
                                        }
                                    } else if (hasCanvas()) {
                                        val mutableStroke = activeStroke as? MutableList<PdfPagePoint>
                                        if (mutableStroke != null) {
                                            val point = sample.position.toSharedMobilePdfPoint(
                                                size = latestCanvasSize,
                                                timestamp = eventTimeOrigin + sample.eventTimeMillis
                                            )
                                            val snapped = if (
                                                highlighterSnapEnabled && selectedTool.isDesktopHighlighter &&
                                                !eraserOverride
                                            ) {
                                                sharedPdfSnapHighlighterPoint(
                                                    pageAspectRatio = pageRender.aspectRatio,
                                                    currentPoint = point,
                                                    startPoint = mutableStroke.firstOrNull(),
                                                )
                                            } else {
                                                point
                                            }
                                            mutableStroke.add(snapped)
                                        }
                                        if (eraserOverride) eraserOverridePosition = sample.position
                                    }
                                    lastEmittedScreenPosition = sample.position
                                }
                                change.consume()
                            }
                        } finally {
                            if (!committed) {
                                clearOwnedStroke()
                            }
                            latestOnInkStrokeEnd(pageIndex)
                            isEraserOverrideActive = false
                            eraserOverridePosition = null
                        }
                    }
                }
            )
            .then(
                // SELECT gesture stream (benchmark:
                // `detectPdfInkSelectionGestures`): tap-to-select,
                // drag-to-move, box-interior move, freeform lasso. Handles
                // are owned by the screen-level overlay (document-level like
                // Android), which consumes handle grabs in the Initial pass —
                // this Main-pass block only sees unclaimed downs. Keyed on
                // tool / canvas / page (NOT on the host) so an in-flight
                // gesture survives live-preview recompositions; updated-state
                // reads keep the gesture calling the current handlers.
                if (selectedTool != PdfInkTool.SELECT || selectionHost == null) Modifier
                else Modifier
                    .pointerInput(pageIndex, localCanvasSize, isStylusOnlyMode) {
                        // Down-arrival probe (behavior-neutral: Initial pass,
                        // requireUnconsumed=false, never consumes). Logs every
                        // down reaching this page node and whether it arrived
                        // already consumed upstream. If this fires with
                        // consumed=false but page.down never follows, event
                        // dispatch itself is broken; if consumed=true, a rival
                        // above the page ate it; if it never fires, the touch
                        // never reaches the page node (hit-test/structure).
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            pdfInkSelectionLog {
                                "page.probe page=$pageIndex pos=(${down.position.x.roundToInt()}," +
                                    "${down.position.y.roundToInt()}) consumed=${down.isConsumed}"
                            }
                        }
                    }
                    .pointerInput(pageIndex, localCanvasSize, isStylusOnlyMode, selectionTouchSlopPx) {
                    detectSharedPdfInkSelectionGestures(
                        pageIndex = pageIndex,
                        pageSizePx = localCanvasSize,
                        pageAspectRatio = pageRender.aspectRatio,
                        touchSlopPx = selectionTouchSlopPx,
                        isStylusOnlyMode = isStylusOnlyMode,
                        zoomProvider = { zoomCamera.scale },
                        handleTransformInFlightProvider = { latestSelectionHost?.isHandleTransformInFlight == true },
                        overlayOwnsPageProvider = { latestSelectionHost?.overlayOwnedPageIndex == pageIndex },
                        annotationsProvider = {                            val host = latestSelectionHost
                            val preview = host?.previewById.orEmpty()
                            val base = if (preview.isEmpty()) latestEffectiveAnnotations
                            else latestBaseAnnotations.map { preview[it.id] ?: it }
                            base.filter { it.pageIndex == pageIndex && it.kind == PdfAnnotationKind.INK }
                        },
                        selectionBoundsProvider = {
                            val host = latestSelectionHost
                            val sel = host?.selection
                            if (host == null || sel == null || sel.pageIndex != pageIndex || sel.isEmpty) {
                                null
                            } else {
                                val preview = host.previewById
                                val base = if (preview.isEmpty()) latestEffectiveAnnotations
                                else latestBaseAnnotations.map { preview[it.id] ?: it }
                                sharedPdfSelectionUnionBounds(
                                    base.filter { it.pageIndex == pageIndex && it.id in sel.selectedIds }
                                )
                            }
                        },
                        onTapResult = { tappedPage, annotationId ->
                            latestSelectionHost?.onTap?.invoke(tappedPage, annotationId)
                        },
                        onLassoResult = { lassoPage, annotationIds ->
                            latestSelectionHost?.onLasso?.invoke(lassoPage, annotationIds)
                        },
                        onLassoProgress = { trail ->
                            latestSelectionHost?.onLassoProgress?.invoke(pageIndex, trail)
                        },
                        onTransformStart = { transformPage ->
                            onSelectionDragActiveChange(true)
                            latestSelectionHost?.onTransformStart?.invoke(transformPage)
                        },
                        onTransformUpdate = { transformPage, transform, aspectRatio ->
                            latestSelectionHost?.onTransformUpdate?.invoke(transformPage, transform, aspectRatio)
                        },
                        onTransformEnd = { commit ->
                            onSelectionDragActiveChange(false)
                            latestSelectionHost?.onTransformEnd?.invoke(commit)
                        },
                    )
                }
            )
            .then(
                // Box-chrome + tap handling (TEXT mode, or any mode with a
                // draft open): chrome touches drive resize/move/menu right
                // here, on the page node proven live on iOS. Everything else
                // falls through to the original tap flow below, preserved
                // exactly (hit → select, draft open → dismiss, else create).
                if (selectedTool == PdfInkTool.TEXT || textDraft != null) {
                    Modifier.pointerInput(
                        pageIndex,
                        localCanvasSize,
                        displayPageIndex,
                        richTextController,
                        isRichTextEditingEnabled,
                        zoomCamera.scale
                    ) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val draft = latestTextTapDraft?.takeIf { it.pageIndex == pageIndex }
                            val cw = localCanvasSize.width.toFloat()
                            val ch = localCanvasSize.height.toFloat()
                            val target = if (draft != null && cw > 0f && ch > 0f) {
                                val sizes = textChromeSizes
                                val leftPx = draft.bounds.left * cw
                                val topPx = draft.bounds.top * ch
                                val widthPx = ((draft.bounds.right - draft.bounds.left) * cw).coerceAtLeast(50f)
                                val heightPx = ((draft.bounds.bottom - draft.bounds.top) * ch).coerceAtLeast(50f)
                                val halfHandlePx = sizes.handleSizePx / 2f
                                val handleAtTop = (ch - (topPx + heightPx)) < sizes.bottomSpacePx
                                val layout = calculateTextBoxChromeLayout(
                                    textBoundsPx = Rect(leftPx, topPx, leftPx + widthPx, topPx + heightPx),
                                    isSelected = true,
                                    isHandleAtTop = handleAtTop,
                                    handleSizePx = sizes.handleSizePx,
                                    dragPillWidthPx = sizes.pillTouchWidthPx,
                                    dragPillHeightPx = sizes.pillTouchHeightPx,
                                    dragPillGapPx = sizes.gapPx,
                                    hasActionMenu = onTextBoxMenuAction != null,
                                    actionMenuWidthPx = sizes.menuWidthPx,
                                    actionMenuHeightPx = sizes.menuHeightPx,
                                )
                                sharedPdfTextBoxChromeHitTest(
                                    position = down.position,
                                    contentLeftPx = layout.outerTranslationX + layout.contentOffsetX,
                                    contentTopPx = layout.outerTranslationY + layout.contentOffsetY,
                                    halfHandlePx = halfHandlePx,
                                    widthPx = widthPx,
                                    heightPx = heightPx,
                                    handleTouchPx = sizes.handleTouchPx,
                                    pillLeftPx = layout.outerTranslationX + layout.dragPillLeftPx,
                                    pillTopPx = layout.outerTranslationY + layout.dragPillTopPx,
                                    pillTouchWidthPx = sizes.pillTouchWidthPx,
                                    pillTouchHeightPx = sizes.pillTouchHeightPx,
                                    menuLeftPx = layout.outerTranslationX + layout.actionMenuLeftPx,
                                    menuTopPx = layout.outerTranslationY + layout.actionMenuTopPx,
                                    menuButtonPx = sizes.menuButtonPx,
                                    menuDividerPx = sizes.menuDividerPx,
                                    menuHeightPx = sizes.menuHeightPx,
                                    allowGeometry = !draft.isLocked,
                                    menuActions = if (onTextBoxMenuAction != null) {
                                        SharedPdfTextBoxMenuAction.entries
                                    } else {
                                        null
                                    },
                                )
                            } else {
                                null
                            }
                            if (target == null) {
                                // Tap path (original behavior): wait for up;
                                // moves don't cancel, matching detectTapGestures.
                                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                                val offset = up.position
                                up.consume()
                                if (localCanvasSize.width > 0 && localCanvasSize.height > 0) {
                                    val point = offset.toSharedMobilePdfPoint(localCanvasSize)
                                    // Android parity: a tap anywhere on a text
                                    // box selects it — the padded content frame
                                    // and blank space inside the bounds count,
                                    // not just painted text. Strict interior
                                    // hits sent those taps to tap-to-create and
                                    // stacked a new box on the tapped one.
                                    val hit = latestTextTapAnnotations.firstOrNull {
                                        it.kind == PdfAnnotationKind.TEXT &&
                                            it.bounds?.isSharedPdfTextBoxTapHit(
                                                x = point.x,
                                                y = point.y,
                                                pageWidthPx = localCanvasSize.width.toFloat(),
                                                pageHeightPx = localCanvasSize.height.toFloat(),
                                                zoomScale = zoomCamera.scale,
                                            ) == true
                                    }
                                    iosTextBoxProbe { "tap page=$pageIndex offset=(${offset.x},${offset.y}) draft=${latestTextTapDraft?.id} hit=${hit?.id}" }
                                    if (hit != null) {
                                        onTextPageTap(hit, pageIndex, point.x, point.y, localCanvasSize)
                                        return@awaitEachGesture
                                    }
                                    if (latestTextTapDraft != null) {
                                        onTextPageTap(null, pageIndex, point.x, point.y, localCanvasSize)
                                        return@awaitEachGesture
                                    }
                                    // No box under the tap: parent-side tap-to-create
                                    // (page rich text is retired and never takes
                                    // taps; see SharedMobilePdfReaderScreen).
                                    onTextPageTap(null, pageIndex, point.x, point.y, localCanvasSize)
                                }
                                return@awaitEachGesture
                            }
                            val draftId = draft?.id ?: return@awaitEachGesture
                            down.consume()
                            iosTextBoxProbe { "chrome-down id=$draftId target=$target bounds=${draft?.bounds}" }
                            // Pagination drives cross-page moves through the
                            // global drag ghost; vertical moves the draft
                            // bounds directly. containerWindowRect is only set
                            // in pagination, so it selects the path.
                            val isGlobalMove = target is SharedPdfTextBoxChromeTarget.Move &&
                                latestContainerWindowRect != null
                            if (isGlobalMove) {
                                val container = latestContainerWindowRect
                                val surface = latestPageSurfaceWindowRect
                                val scale = zoomCamera.scale.coerceAtLeast(0.1f)
                                if (container != null && surface != Rect.Zero && draft != null) {
                                    onTextDragStart(
                                        Offset(
                                            surface.left + draft.bounds.left * localCanvasSize.width * scale,
                                            surface.top + draft.bounds.top * localCanvasSize.height * scale
                                        ),
                                        localCanvasSize,
                                        displayPageIndex
                                    )
                                }
                            }
                            var menuArmed = target is SharedPdfTextBoxChromeTarget.Menu
                            var traveled = 0f
                            var canceled = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    iosTextBoxProbe { "chrome-cancel id=$draftId target=$target reason=no-change" }
                                    canceled = true
                                    break
                                }
                                if (change.changedToUp()) {
                                    iosTextBoxProbe { "chrome-up id=$draftId target=$target menuArmed=$menuArmed" }
                                    change.consume()
                                    break
                                }
                                if (change.positionChanged()) {
                                    val delta = change.position - change.previousPosition
                                    traveled += delta.getDistance()
                                    if (traveled > textChromeSizes.menuTapSlopPx) menuArmed = false
                                    iosTextBoxProbe { "chrome-move id=$draftId target=$target delta=(${delta.x},${delta.y})" }
                                    change.consume()
                                    val current = latestTextTapDraft?.takeIf { it.id == draftId }
                                        ?: continue
                                    when (target) {
                                        is SharedPdfTextBoxChromeTarget.Resize -> {
                                            onTextDraftChange(
                                                current.withBounds(
                                                    current.bounds.resizedBy(
                                                        handle = target.handle,
                                                        deltaXPx = delta.x,
                                                        deltaYPx = delta.y,
                                                        canvasSize = localCanvasSize,
                                                        minWidthPx = textChromeSizes.resizeMinPx,
                                                        minHeightPx = textChromeSizes.resizeMinPx
                                                    )
                                                )
                                            )
                                        }
                                        is SharedPdfTextBoxChromeTarget.Move -> {
                                            if (isGlobalMove) {
                                                onTextDrag(
                                                    Offset(
                                                        delta.x * zoomCamera.scale,
                                                        delta.y * zoomCamera.scale
                                                    )
                                                )
                                            } else {
                                                onTextDraftChange(
                                                    current.withBounds(
                                                        current.bounds.movedBy(
                                                            deltaXPx = delta.x,
                                                            deltaYPx = delta.y,
                                                            canvasSize = localCanvasSize
                                                        )
                                                    )
                                                )
                                            }
                                        }
                                        is SharedPdfTextBoxChromeTarget.Menu -> Unit
                                    }
                                }
                            }
                            when {
                                canceled -> {
                                    if (isGlobalMove) {
                                        onTextDragCancel()
                                    } else if (target !is SharedPdfTextBoxChromeTarget.Menu) {
                                        latestTextTapDraft?.takeIf { it.id == draftId }?.let { current ->
                                            onTextDraftChange(current.withBounds(draft?.bounds ?: current.bounds))
                                        }
                                    }
                                }
                                target is SharedPdfTextBoxChromeTarget.Menu && menuArmed -> {
                                    iosTextBoxProbe { "chrome-menu id=$draftId action=${target.action}" }
                                    onTextBoxMenuAction?.invoke(target.action)
                                }
                                target is SharedPdfTextBoxChromeTarget.Move && isGlobalMove -> {
                                    onTextDragEnd()
                                }
                                target !is SharedPdfTextBoxChromeTarget.Menu -> {
                                    iosTextBoxProbe { "chrome-end id=$draftId target=$target" }
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Box(Modifier.fillMaxSize()) {
            if (pageRender.bitmap != null) {
                // Read once here: the tile Canvas below is not a composable scope.
                val tileColorFilter = sharedMobilePdfColorFilter(activeTheme, reverseColorMode)
                Image(
                    bitmap = pageRender.bitmap,
                    contentDescription = book.displayName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    colorFilter = pageColorFilter
                )
                if (highResolutionTiles.isNotEmpty()) {
                    Canvas(Modifier.fillMaxSize()) {
                        highResolutionTiles.forEach { tile ->
                            val bounds = tile.request.normalizedBounds
                            val left = (bounds.left * size.width).roundToInt()
                            val top = (bounds.top * size.height).roundToInt()
                            val right = (bounds.right * size.width).roundToInt()
                            val bottom = (bounds.bottom * size.height).roundToInt()
                            drawImage(
                                image = tile.bitmap,
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize((right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1)),
                                colorFilter = if (tile.rasterizedReverseColorMode == null) {
                                    tileColorFilter
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            } else {
                SharedMobilePdfPagePlaceholder(
                    book = book,
                    pageIndex = pageIndex,
                    errorMessage = pageRender.errorMessage,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (textureBitmap != null && textureAlpha > 0f) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(
                        brush = ShaderBrush(
                            ImageShader(
                                image = textureBitmap,
                                tileModeX = TileMode.Repeated,
                                tileModeY = TileMode.Repeated
                            )
                        ),
                        alpha = textureAlpha.coerceIn(0f, 1f),
                        blendMode = if (activeTheme.isDark || activeTheme.id == "reverse") BlendMode.Screen else BlendMode.Multiply
                    )
                }
            }
            SharedMobilePdfSearchHighlightOverlay(
                backgroundBounds = allSearchHighlights,
                focusedBounds = focusedSearchHighlights,
                modifier = Modifier.fillMaxSize()
            )
            if (showAllTextHighlights && allTextHighlightBounds.isNotEmpty()) {
                SharedMobilePdfAllTextHighlightOverlay(
                    bounds = allTextHighlightBounds,
                    isDarkMode = activeTheme.isDark,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxSize()
                )
            }
            SharedMobilePdfTtsHighlightOverlay(
                bounds = ttsHighlights,
                modifier = Modifier.fillMaxSize()
            )
            if (richTextController != null && localCanvasSize.width > 0 && localCanvasSize.height > 0) {
                // Retired editor (Android benchmark ENABLE_PAGE_RICH_TEXT):
                // legacy page text keeps rendering, but never edits.
                SharedPdfRichTextLayer(
                    pageIndex = displayPageIndex,
                    controller = richTextController,
                    pageWidth = localCanvasSize.width.toFloat(),
                    pageHeight = localCanvasSize.height.toFloat(),
                    isTextEditingEnabled = false,
                    isDarkMode = activeTheme.isDark,
                    tapHandlingEnabled = false
                )
            }
            SharedPdfAnnotationOverlay(
                // The open draft owns its box's pixels: the committed copy is
                // hidden while editing so the editor never double-renders
                // (ghost/offset text under the field, Android benchmark where
                // ResizableTextBox IS the rendering).
                annotations = effectiveAnnotations.filter {
                    !(it.kind == PdfAnnotationKind.TEXT && it.id == textDraft?.id)
                },
                // The gesture always mutates the shared list object (captured
                // at composition time), but only the owning page previews it:
                // a non-empty list always implies an owner, so this shows the
                // live stroke exactly once, on the page being drawn on.
                activeStroke = if (isActiveStrokeOwner) activeStroke else emptyList(),                canvasSize = localCanvasSize,
                customFontFamilies = customFontFamilies,
                zoomScale = zoomCamera.scale,
                activeTool = if (isEraserOverrideActive) PdfInkTool.ERASER else selectedTool,
                activeStrokeColorArgb = selectedColorArgb,
                activeStrokeWidth = strokeWidth,
                eraserPosition = eraserOverridePosition,
                // Android parity (PdfPageRendering eraser indicator): the
                // circle follows the finger for the ERASER tool as well as
                // the stylus override, sized by the resolved eraser width.
                showEraserIndicator = isEraserOverrideActive || selectedTool == PdfInkTool.ERASER,
                eraserStrokeWidth = resolveEraserStrokeWidth(isEraserOverrideActive, strokeWidth, eraserStrokeWidth)
            )
            SharedMobilePdfEmbeddedAnnotationLayer(embeddedAnnotations, localCanvasSize)
            textDraft?.takeIf { it.pageIndex == pageIndex }?.let { draft ->
                SharedPdfTextBoxEditorOverlay(
                    id = draft.id,
                    text = draft.text,
                    style = draft.style,
                    bounds = draft.bounds,
                    canvasSize = localCanvasSize,
                    customFontFamilies = customFontFamilies,
                    paragraphs = draft.paragraphs,
                    onTextChange = { nextText, nextParagraphs ->
                        onTextDraftChange(draft.withTextAndParagraphs(nextText, nextParagraphs, localCanvasSize))
                    },
                    onParagraphUiStateChanged = onTextDraftParagraphUiStateChanged,
                    pendingSelection = textDraftPendingSelection,
                    onBoundsChange = { nextBounds ->
                        onTextDraftChange(draft.withBounds(nextBounds))
                    },
                    isDarkMode = activeTheme.isDark,
                    zoomScale = zoomCamera.scale,
                    isLocked = draft.isLocked,
                    onMenuAction = onTextBoxMenuAction,
                    onGlobalDragStart = {
                        val container = containerWindowRect ?: return@SharedPdfTextBoxEditorOverlay
                        val scale = zoomCamera.scale.coerceAtLeast(0.1f)
                        val boxTopLeftInWindow = Offset(
                            pageSurfaceWindowRect.left + draft.bounds.left * localCanvasSize.width * scale,
                            pageSurfaceWindowRect.top + draft.bounds.top * localCanvasSize.height * scale
                        )
                        onTextDragStart(boxTopLeftInWindow, localCanvasSize, displayPageIndex)
                    },
                    onGlobalDrag = { delta ->
                        onTextDrag(Offset(delta.x * zoomCamera.scale, delta.y * zoomCamera.scale))
                    },
                    onGlobalDragEnd = { onTextDragEnd() },
                    onGlobalDragCancel = { onTextDragCancel() },
                    isDraggingGlobally = isTextDraftDragging,
                    modifier = Modifier.fillMaxSize()
                )
            }
            SharedMobilePdfTextSelectionOverlay(
                book = book,
                pageIndex = pageIndex,
                password = pdfPassword,
                textSession = textSession,
                canvasSize = localCanvasSize,
                selectedTool = selectedTool,
                pageRender = pageRender,
                zoomTiles = highResolutionTiles,
                zoomScale = zoomCamera.scale,
                magnifierColorFilter = sharedMobilePdfColorFilter(activeTheme, reverseColorMode),
                onExternalLink = onExternalLink,
                onInternalLink = onInternalLink,
                existingHighlights = annotations.filter { it.kind == PdfAnnotationKind.HIGHLIGHT },
                onExistingHighlightTap = onExistingHighlightTap,
                onHighlight = { range, text, bounds, color, style, note -> onHighlight(pageIndex, range, text, bounds, color, style, note) },
                onReadAloud = { charIndex -> onReadAloud(pageIndex, charIndex) },
                onAiDefine = onAiDefine,
                onClipboardError = onClipboardError,
                onSelectionDragActiveChange = onSelectionDragActiveChange,
                clearSelectionTrigger = textSelectionClearTrigger,
                onSelectionActiveChange = { active ->
                    onTextSelectionActiveChange(pageIndex, active)
                },
                isSelectionActiveElsewhere = { isTextSelectionActiveElsewhere(pageIndex) },
                modifier = Modifier.fillMaxSize()
            )
            if (showPageNumberOverlay) {
                SharedPdfPageNumberOverlay(
                    pageIndex = overlayPageNumber - 1,
                    pageCount = overlayPageCount,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        // Selection overlay: box + handles + lasso in page px (the same space
        // the gestures use), mounted unclipped past the page edge. Canvas
        // never consumes input; the SELECT pointerInput above owns touches.
        val selectHost = selectionHost
        if (selectedTool == PdfInkTool.SELECT && selectHost != null &&
            localCanvasSize.width > 0 && localCanvasSize.height > 0
        ) {
            val selectOnPage = selectHost.selection.pageIndex == pageIndex && !selectHost.selection.isEmpty
            SharedPdfInkSelectionCanvas(
                selectedAnnotations = if (selectOnPage) {
                    selectHost.selection.selectedIds.mapNotNull { id ->
                        selectHost.previewById[id] ?: effectiveAnnotations.firstOrNull { it.id == id }
                    }
                } else {
                    emptyList()
                },
                pageSizePx = localCanvasSize,
                lassoPagePoints = if (selectHost.lassoPageIndex == pageIndex) {
                    selectHost.lassoTrail
                } else {
                    emptyList()
                },
                zoom = zoomCamera.scale,
                activeRotationDegrees = if (selectOnPage) selectHost.activeRotationDegrees else null,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    }
}

@Composable
internal fun SharedMobilePdfBlankPageSurface(
    insertion: SharedPdfBlankPageInsertion,
    displayIndex: Int,
    displayPageCount: Int,
    activeTheme: ReaderTheme,
    showPageNumberOverlay: Boolean,
    richTextController: SharedPdfRichTextController? = null,
    isRichTextEditingEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    var blankCanvasSize by remember(displayIndex) { mutableStateOf(IntSize.Zero) }
    Surface(
        color = sharedMobilePdfPageBackground(activeTheme),
        shape = RoundedCornerShape(2.dp),
        shadowElevation = 4.dp,
        modifier = modifier
            .aspectRatio((insertion.widthPx / insertion.heightPx.coerceAtLeast(1f)).coerceIn(0.1f, 10f))
            .clipToBounds()
            .onSizeChanged { blankCanvasSize = it }
    ) {
        Box(Modifier.fillMaxSize()) {
            if (
                richTextController != null &&
                blankCanvasSize.width > 0 &&
                blankCanvasSize.height > 0
            ) {
                // Retired editor: legacy text renders, blank pages never
                // start new flowing text (text boxes only).
                SharedPdfRichTextLayer(
                    pageIndex = displayIndex,
                    controller = richTextController,
                    pageWidth = blankCanvasSize.width.toFloat(),
                    pageHeight = blankCanvasSize.height.toFloat(),
                    isTextEditingEnabled = false,
                    isDarkMode = activeTheme.isDark,
                    tapHandlingEnabled = false
                )
            }
            if (showPageNumberOverlay) {
                SharedPdfPageNumberOverlay(
                    pageIndex = displayIndex,
                    pageCount = displayPageCount,
                    modifier = Modifier.fillMaxSize(),
                    isDarkPage = sharedMobilePdfPageTextColor(activeTheme).luminance() < 0.5f
                )
            }
        }
    }
}

@Composable
internal fun sharedMobilePdfTextureBitmap(theme: ReaderTheme): ImageBitmap? {
    val resource = when (theme.textureId) {
        "asset:ep_naturalwhite.webp" -> Res.drawable.ep_naturalwhite
        "asset:retina_wood.webp" -> Res.drawable.retina_wood
        "asset:light-veneer.webp" -> Res.drawable.light_veneer
        "asset:grey_wash_wall.webp" -> Res.drawable.grey_wash_wall
        "asset:classy_fabric.webp" -> Res.drawable.classy_fabric
        "asset:retro_intro.webp" -> Res.drawable.retro_intro
        else -> null
    }
    return resource?.let { imageResource(it) }
}

@Composable
internal fun SharedMobilePdfPagePlaceholder(
    book: BookItem,
    pageIndex: Int,
    errorMessage: String?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val margin = size.width * 0.09f
        val lineStart = margin
        val lineEnd = size.width - margin
        val top = size.height * 0.16f
        val path = Path().apply {
            moveTo(lineStart, top)
            lineTo(lineEnd * 0.72f, top)
        }
        drawPath(
            path = path,
            color = Color(0xFF303030),
            style = Stroke(width = 3f)
        )
        repeat(10) { index ->
            val y = top + 44f + index * 34f
            val end = if (index % 4 == 3) lineEnd * 0.72f else lineEnd
            drawLine(
                color = Color(0xFF9E9E9E),
                start = Offset(lineStart, y),
                end = Offset(end, y),
                strokeWidth = 2f
            )
        }
        drawRect(
            color = Color(0xFFE0E0E0),
            topLeft = Offset(lineStart, size.height * 0.62f),
            size = androidx.compose.ui.geometry.Size(size.width - margin * 2f, size.height * 0.2f)
        )
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(28.dp)
        ) {
            Text(
                text = book.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = Color.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = errorMessage ?: "Rendering PDF page ${pageIndex + 1}",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF616161)
            )
        }
    }
}

internal fun Offset.toSharedMobilePdfPoint(size: IntSize, timestamp: Long = currentTimestamp()): PdfPagePoint {
    return PdfPagePoint(
        x = (x / size.width.toFloat()).coerceIn(0f, 1f),
        y = (y / size.height.toFloat()).coerceIn(0f, 1f),
        timestamp = timestamp
    )
}
