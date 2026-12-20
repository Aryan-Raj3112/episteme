package com.aryan.reader.shared.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.LocalEInkDisplay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sleek winter decoration for Home: calm minimal snowfall, crisp crystalline corner hoarfrost
 * uniformly applied to the Continue Reading hero and every file card, and an undulating outer
 * snow ridge that slowly builds up under falling snow, briefly quivers under its weight, slides
 * off a rounded shoulder in a soft cascade of powder, and gently resets.
 *
 * Every timing and geometry decision comes from the pure functions below so Android, iOS and
 * tests agree on the motion; composables only cache static frost and paint each frame.
 */
internal const val SharedWinterCycleDurationMillis: Long = 22_000L
internal const val SharedWinterAccumulateEndFraction: Float = 0.72f
internal const val SharedWinterSlideEndFraction: Float = 0.88f
internal const val SharedWinterResidualSnowLevel: Float = 0.18f
internal const val SharedWinterStaticSnowLevel: Float = 0.74f

internal enum class SharedWinterSnowPhase {
    ACCUMULATING,
    SLIDING,
    RESTING,
}

internal data class SharedWinterSnowCycleState(
    val cycleIndex: Long,
    val phase: SharedWinterSnowPhase,
    /** Normalized top snow load in [SharedWinterResidualSnowLevel..1f]. */
    val snowLoad: Float,
    /** 0 outside [SharedWinterSnowPhase.SLIDING], ramps 0..1 while the slab slips off. */
    val slideProgress: Float,
    /** Small signed wobble in [-1..1] just before weight breaks loose. */
    val quiverOffset: Float,
    /** +1f slides off the right shoulder, -1f slides off the left shoulder. */
    val slideDirection: Float,
)

/** Uniform lush crystalline frost for every file card (top rows match bottom rows). */
internal fun sharedWinterCardFrostIntensity(): Float = 0.92f

/** Matching crisp crystalline frost for the Continue Reading hero card. */
internal fun sharedWinterHeroFrostIntensity(): Float = 0.86f

/** Sleek outer snow-ridge height sitting on the rounded top border. */
internal fun sharedWinterSnowRidgeHeightDp(snowLoad: Float): Float {
    val clamped = snowLoad.coerceIn(0f, 1f)
    return 1.2f + 4.8f * clamped
}

/** Gently cools the Home books sheet while keeping Material 3 contrast intact. */
internal fun sharedWinterSheetColor(base: Color, dark: Boolean): Color {
    val palette = if (dark) DarkWinterPalette else LightWinterPalette
    return lerp(base, palette.sheetMist, if (dark) 0.30f else 0.38f)
}

/**
 * Staggers each card's accumulation/slide cycle so cards never dump snow in robotic lockstep,
 * while ensuring some ridges already look full and ready to slide shortly after opening Home.
 */
internal fun sharedWinterCardCyclePhaseOffsetMillis(seed: Int): Long {
    if (seed == 0) return (SharedWinterCycleDurationMillis * 0.52f).toLong()
    return (sharedWinterHash(seed, 733) * SharedWinterCycleDurationMillis).toLong()
}

/** Deterministic snow-load & slide phase for a card at [elapsedMillis]. */
internal fun sharedWinterSnowCycleState(
    seed: Int,
    elapsedMillis: Long,
    staticMode: Boolean = false,
): SharedWinterSnowCycleState {
    if (staticMode) {
        return SharedWinterSnowCycleState(
            cycleIndex = 0L,
            phase = SharedWinterSnowPhase.ACCUMULATING,
            snowLoad = SharedWinterStaticSnowLevel,
            slideProgress = 0f,
            quiverOffset = 0f,
            slideDirection = 1f,
        )
    }
    val offset = sharedWinterCardCyclePhaseOffsetMillis(seed)
    val shifted = elapsedMillis.coerceAtLeast(0L) + offset
    val cycleIndex = shifted / SharedWinterCycleDurationMillis
    val phaseT = (shifted % SharedWinterCycleDurationMillis).toFloat() /
        SharedWinterCycleDurationMillis.toFloat()
    val slideDirection = if (sharedWinterHash(seed * 7 + cycleIndex.toInt(), 907) >= 0.5f) 1f else -1f

    return when {
        phaseT < SharedWinterAccumulateEndFraction -> {
            val u = (phaseT / SharedWinterAccumulateEndFraction).coerceIn(0f, 1f)
            val eased = 0.65f * u + 0.35f * u * u
            val snowLoad = SharedWinterResidualSnowLevel +
                (1f - SharedWinterResidualSnowLevel) * eased
            val quiverWindowStart = 0.88f
            val quiver = if (u > quiverWindowStart) {
                val q = ((u - quiverWindowStart) / (1f - quiverWindowStart)).coerceIn(0f, 1f)
                sin(q * 18f) * q
            } else {
                0f
            }
            SharedWinterSnowCycleState(
                cycleIndex = cycleIndex,
                phase = SharedWinterSnowPhase.ACCUMULATING,
                snowLoad = snowLoad.coerceIn(SharedWinterResidualSnowLevel, 1f),
                slideProgress = 0f,
                quiverOffset = quiver,
                slideDirection = slideDirection,
            )
        }

        phaseT < SharedWinterSlideEndFraction -> {
            val s = ((phaseT - SharedWinterAccumulateEndFraction) /
                (SharedWinterSlideEndFraction - SharedWinterAccumulateEndFraction))
                .coerceIn(0f, 1f)
            SharedWinterSnowCycleState(
                cycleIndex = cycleIndex,
                phase = SharedWinterSnowPhase.SLIDING,
                snowLoad = 1f,
                slideProgress = s,
                quiverOffset = 0f,
                slideDirection = slideDirection,
            )
        }

        else -> SharedWinterSnowCycleState(
            cycleIndex = cycleIndex,
            phase = SharedWinterSnowPhase.RESTING,
            snowLoad = SharedWinterResidualSnowLevel,
            slideProgress = 0f,
            quiverOffset = 0f,
            slideDirection = slideDirection,
        )
    }
}

internal data class SharedWinterSnowflakeSample(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val alpha: Float,
    val edgeFade: Float,
    val hasSoftHalo: Boolean,
)

/**
 * One ambient snowflake's position at [elapsedMillis]. Deterministic from [seed], so redraws
 * stay stable and tests can pin the motion without a frame clock.
 */
internal fun sharedWinterSnowflakeSample(seed: Int, elapsedMillis: Long): SharedWinterSnowflakeSample {
    val depth = sharedWinterHash(seed, 1)
    val lane = sharedWinterHash(seed, 2)
    val phase = sharedWinterHash(seed, 3) * SharedWinterTwoPi
    val start = sharedWinterHash(seed, 4)
    val speed = 0.028f + 0.044f * depth
    val seconds = elapsedMillis.coerceAtLeast(0L) / 1000f
    val fall = sharedWinterWrapUnit(start + seconds * speed)
    // Gentle diagonal arctic drift paired with soft harmonic sway.
    val breeze = seconds * (0.004f + 0.008f * depth)
    val swayPeriod = 6f + 5f * sharedWinterHash(seed, 5)
    val sway = sin(seconds * (SharedWinterTwoPi / swayPeriod) + phase) * (0.010f + 0.020f * depth)
    val x = sharedWinterWrapUnit(lane + breeze + sway)
    val twinkle = 0.80f + 0.20f * sin(seconds * (0.7f + 0.9f * depth) + phase * 1.7f)
    val edgeFade = sharedWinterSmoothFade(fall, inEnd = 0.06f, outStart = 0.92f)
    return SharedWinterSnowflakeSample(
        xFraction = x,
        yFraction = fall,
        radiusDp = 0.65f + 1.15f * depth,
        alpha = ((0.22f + 0.56f * depth) * twinkle * edgeFade).coerceIn(0f, 1f),
        edgeFade = edgeFade,
        hasSoftHalo = depth > 0.76f,
    )
}

private fun sharedWinterSmoothFade(y: Float, inEnd: Float, outStart: Float): Float {
    return when {
        y < inEnd -> (y / inEnd).coerceIn(0f, 1f)
        y > outStart -> ((1f - y) / (1f - outStart)).coerceIn(0f, 1f)
        else -> 1f
    }
}

private const val SharedWinterTwoPi = 6.2831855f
private const val SharedWinterFlakeCount = 38
private const val SharedWinterSlideParticleCount = 14

private fun sharedWinterWrapUnit(value: Float): Float {
    val wrapped = value % 1f
    return if (wrapped < 0f) wrapped + 1f else wrapped
}

/** Cheap deterministic hash in [0, 1] for stable snow and crystal geometry across redraws. */
private fun sharedWinterHash(seed: Int, salt: Int): Float {
    var value = seed * 374761393 + salt * 668265263
    value = (value xor (value shr 13)) * 1274126177
    value = value xor (value shr 16)
    return (value and 0x7fffffff).toFloat() / 0x7fffffff.toFloat()
}

private data class SharedWinterPalette(
    val snow: Color,
    val snowBase: Color,
    val frost: Color,
    val ice: Color,
    val rimIdle: Color,
    val sheetMist: Color,
    val flakeCore: Color,
    val flakeHalo: Color,
    val auroraTop: Color,
)

private val DarkWinterPalette = SharedWinterPalette(
    snow = Color(0xFFF3F8FF),
    snowBase = Color(0xFFB3D3EE),
    frost = Color(0xFFDCEEFF),
    ice = Color(0xFF8CC5F2),
    rimIdle = Color(0xFFDCEEFF),
    sheetMist = Color(0xFF0E1722),
    flakeCore = Color(0xFFF3F8FF),
    flakeHalo = Color(0xFF9ACCF4),
    auroraTop = Color(0xFF5A9AD6),
)

private val LightWinterPalette = SharedWinterPalette(
    snow = Color(0xFFFFFFFF),
    snowBase = Color(0xFFBDD8EE),
    frost = Color(0xFFEAF4FC),
    ice = Color(0xFF679AC4),
    rimIdle = Color(0xFF8AB0CF),
    sheetMist = Color(0xFFE6F1FA),
    flakeCore = Color(0xFFFFFFFF),
    flakeHalo = Color(0xFF7CA9CC),
    auroraTop = Color(0xFF9ACAEB),
)

private class SharedWinterRuntime(
    val clockMillis: State<Long>,
    val staticMode: Boolean,
)

/**
 * Provides the shared frame clock only while the winter theme is enabled. Reading the state
 * strictly in the draw phase keeps snowfall and snow slides running with zero recomposition.
 */
private val LocalSharedWinterRuntime = compositionLocalOf<SharedWinterRuntime?> { null }

/**
 * Wraps the Home content with the winter sky sheen, the shared clock its frosted cards read,
 * and the calm falling snow overlay. When [enabled] is false it only applies [modifier] and
 * composes [content] unchanged.
 */
@Composable
internal fun SharedWinterHomeContainer(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    val eInk = LocalEInkDisplay.current.enabled
    val staticSnow = eInk || reduceMotion
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(staticSnow) {
        if (staticSnow) {
            clock.longValue = 0L
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            clock.longValue = (nowNanos - startNanos) / 1_000_000L
        }
    }
    val runtime = remember(clock, staticSnow) { SharedWinterRuntime(clock, staticSnow) }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    CompositionLocalProvider(LocalSharedWinterRuntime provides runtime) {
        Box(
            modifier.drawWithCache {
                val atmosphereBrush = buildAtmosphereBrush(size, dark)
                val sheenCenter = Offset(size.width * 0.80f, size.height * 0.03f)
                val sheenRadius = (size.width * 0.72f).coerceAtLeast(1f)
                val palette = if (dark) DarkWinterPalette else LightWinterPalette
                val sheenBrush = Brush.radialGradient(
                    colors = listOf(
                        palette.ice.copy(alpha = if (dark) 0.08f else 0.11f),
                        Color.Transparent,
                    ),
                    center = sheenCenter,
                    radius = sheenRadius,
                )
                onDrawBehind {
                    drawRect(atmosphereBrush)
                    drawRect(sheenBrush)
                }
            },
        ) {
            content()
            SharedWinterWeatherOverlay(
                clock = clock,
                dark = dark,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

private fun buildAtmosphereBrush(size: Size, dark: Boolean): Brush {
    val palette = if (dark) DarkWinterPalette else LightWinterPalette
    val endY = (size.height * 0.52f).coerceAtLeast(1f)
    return Brush.verticalGradient(
        0f to palette.auroraTop.copy(alpha = if (dark) 0.09f else 0.16f),
        0.48f to palette.ice.copy(alpha = if (dark) 0.03f else 0.05f),
        1f to Color.Transparent,
        startY = 0f,
        endY = endY,
    )
}

/**
 * Draws the crystalline corner hoarfrost and the cycling top snow ridge (with gravity slide
 * and powder cascade) on a Continue Reading hero or file card. Outside the winter container
 * this is a plain box with zero drawing overhead.
 */
@Composable
internal fun SharedWinterFrosted(
    baseIntensity: Float,
    seed: Int,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SharedUiTokens.cardRadius),
    forceHeroCorners: Boolean = false,
    content: @Composable () -> Unit,
) {
    val runtime = LocalSharedWinterRuntime.current
    if (runtime == null) {
        Box(modifier) { content() }
        return
    }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(modifier) {
        content()
        Box(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val palette = if (dark) DarkWinterPalette else LightWinterPalette
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val clipOutlinePath = outline.toPath()
                    val cornerRadiusPx = resolveTopCornerRadiusPx(shape, size, this)
                    val frost = buildCornerFrostDecoration(
                        size = size,
                        amount = baseIntensity.coerceIn(0f, 1f),
                        seed = seed,
                        dark = dark,
                        palette = palette,
                        forceHeroCorners = forceHeroCorners,
                    )
                    // Reusable Path objects keep the per-frame ridge animation allocation-free.
                    val ridgeCrestPath = Path()
                    val ridgeFillPath = Path()
                    val phase1 = sharedWinterHash(seed, 31) * SharedWinterTwoPi
                    val phase2 = sharedWinterHash(seed, 37) * SharedWinterTwoPi

                    onDrawWithContent {
                        if (size.width <= 0f || size.height <= 0f) return@onDrawWithContent
                        val cycle = sharedWinterSnowCycleState(
                            seed = seed,
                            elapsedMillis = runtime.clockMillis.value,
                            staticMode = runtime.staticMode,
                        )
                        drawSharedWinterCornerFrost(
                            outlinePath = clipOutlinePath,
                            frost = frost,
                            palette = palette,
                            dark = dark,
                        )
                        drawSharedWinterCyclingRidge(
                            cycle = cycle,
                            seed = seed,
                            cornerRadiusPx = cornerRadiusPx,
                            phase1 = phase1,
                            phase2 = phase2,
                            palette = palette,
                            dark = dark,
                            crestPath = ridgeCrestPath,
                            fillPath = ridgeFillPath,
                        )
                    }
                },
        )
    }
}

private fun Outline.toPath(): Path = Path().apply {
    when (this@toPath) {
        is Outline.Rectangle -> addRect(rect)
        is Outline.Rounded -> addRoundRect(roundRect)
        is Outline.Generic -> addPath(path)
    }
}

private fun resolveTopCornerRadiusPx(
    shape: Shape,
    size: Size,
    density: Density,
): Float {
    val maxCorner = minOf(size.width, size.height) * 0.5f
    val raw = when (shape) {
        is CornerBasedShape -> maxOf(shape.topStart.toPx(size, density), shape.topEnd.toPx(size, density))
        else -> when (val outline = shape.createOutline(size, LayoutDirection.Ltr, density)) {
            is Outline.Rounded -> maxOf(outline.roundRect.topLeftCornerRadius.x, outline.roundRect.topRightCornerRadius.x)
            else -> 0f
        }
    }
    return raw.coerceIn(0f, maxCorner)
}

private data class CornerFrostCluster(
    val center: Offset,
    val radius: Float,
    val strength: Float,
    val mistBrush: Brush,
    val needles: List<FrostNeedle>,
    val faintDots: List<Offset>,
    val brightDots: List<Offset>,
)

private data class FrostNeedle(
    val start: Offset,
    val end: Offset,
    val widthPx: Float,
    val alpha: Float,
)

private class CachedCornerFrost(
    val borderBrush: Brush,
    val topBevelBrush: Brush,
    val topBevelHeight: Float,
    val clusters: List<CornerFrostCluster>,
)

private enum class FrostCorner {
    TOP_RIGHT,
    BOTTOM_LEFT,
    TOP_LEFT,
    BOTTOM_RIGHT,
}

private fun Density.buildCornerFrostDecoration(
    size: Size,
    amount: Float,
    seed: Int,
    dark: Boolean,
    palette: SharedWinterPalette,
    forceHeroCorners: Boolean,
): CachedCornerFrost {
    val width = size.width
    val height = size.height

    val topBevelHeight = (2.5f + 3.5f * amount).dp.toPx()
    val topBevelBrush = Brush.verticalGradient(
        0f to palette.frost.copy(alpha = (if (dark) 0.18f else 0.24f) * amount),
        1f to Color.Transparent,
        startY = 0f,
        endY = topBevelHeight,
    )

    // Asymmetric corner frost inspired by the reference: lush primary top corner, delicate
    // opposite corner, plus subtle tertiary wisp so every card feels richly frosted.
    val mirror = !forceHeroCorners && sharedWinterHash(seed, 11) > 0.72f
    val primaryCorner = if (mirror) FrostCorner.TOP_LEFT else FrostCorner.TOP_RIGHT
    val secondaryCorner = if (mirror) FrostCorner.BOTTOM_RIGHT else FrostCorner.BOTTOM_LEFT
    val tertiaryCorner = if (mirror) FrostCorner.TOP_RIGHT else FrostCorner.TOP_LEFT

    val clusters = buildList {
        add(
            buildCornerCluster(
                corner = primaryCorner,
                size = size,
                strength = (0.48f + 0.52f * amount).coerceIn(0f, 1f),
                reachScale = if (forceHeroCorners) 1.05f else 0.96f,
                seed = seed * 3 + 19,
                dark = dark,
                palette = palette,
                isHero = forceHeroCorners,
            ),
        )
        add(
            buildCornerCluster(
                corner = secondaryCorner,
                size = size,
                strength = (0.30f + 0.46f * amount).coerceIn(0f, 1f),
                reachScale = if (forceHeroCorners) 0.68f else 0.64f,
                seed = seed * 3 + 53,
                dark = dark,
                palette = palette,
                isHero = forceHeroCorners,
            ),
        )
        if (!forceHeroCorners && amount > 0.62f) {
            add(
                buildCornerCluster(
                    corner = tertiaryCorner,
                    size = size,
                    strength = 0.38f * amount,
                    reachScale = 0.46f,
                    seed = seed * 3 + 89,
                    dark = dark,
                    palette = palette,
                    isHero = false,
                ),
            )
        }
    }

    val borderStart = if (mirror) Offset(0f, 0f) else Offset(width, 0f)
    val borderEnd = if (mirror) Offset(width, height) else Offset(0f, height)
    val rimGlowAlpha = (if (dark) 0.38f else 0.48f) + (if (dark) 0.38f else 0.32f) * amount
    val rimMidAlpha = (if (dark) 0.17f else 0.22f) + (if (dark) 0.11f else 0.10f) * amount
    val borderBrush = Brush.linearGradient(
        0f to palette.snow.copy(alpha = rimGlowAlpha),
        0.26f to palette.ice.copy(alpha = rimMidAlpha + 0.10f),
        0.52f to palette.rimIdle.copy(alpha = rimMidAlpha * 0.72f),
        0.82f to palette.ice.copy(alpha = rimMidAlpha),
        1f to palette.frost.copy(alpha = rimGlowAlpha * 0.80f),
        start = borderStart,
        end = borderEnd,
    )

    return CachedCornerFrost(
        borderBrush = borderBrush,
        topBevelBrush = topBevelBrush,
        topBevelHeight = topBevelHeight,
        clusters = clusters,
    )
}

private fun Density.buildCornerCluster(
    corner: FrostCorner,
    size: Size,
    strength: Float,
    reachScale: Float,
    seed: Int,
    dark: Boolean,
    palette: SharedWinterPalette,
    isHero: Boolean,
): CornerFrostCluster {
    val width = size.width
    val height = size.height
    val maxDim = minOf(width, height)
    val reach = if (isHero) {
        (minOf(width * 0.30f, height * 0.92f) * (0.62f + 0.38f * strength) * reachScale)
            .coerceIn(22.dp.toPx(), 138.dp.toPx())
    } else {
        (maxDim * (0.36f + 0.38f * strength) * reachScale)
            .coerceIn(18.dp.toPx(), 96.dp.toPx())
    }

    val center = when (corner) {
        FrostCorner.TOP_RIGHT -> Offset(width, 0f)
        FrostCorner.BOTTOM_LEFT -> Offset(0f, height)
        FrostCorner.TOP_LEFT -> Offset(0f, 0f)
        FrostCorner.BOTTOM_RIGHT -> Offset(width, height)
    }
    val dirX = if (corner == FrostCorner.TOP_RIGHT || corner == FrostCorner.BOTTOM_RIGHT) -1f else 1f
    val dirY = if (corner == FrostCorner.BOTTOM_LEFT || corner == FrostCorner.BOTTOM_RIGHT) -1f else 1f

    val mistColor = if (dark) palette.frost else palette.ice
    val mistAlpha = if (dark) 0.16f * strength else 0.11f * strength
    val mistBrush = Brush.radialGradient(
        0f to mistColor.copy(alpha = mistAlpha),
        0.48f to palette.ice.copy(alpha = mistAlpha * 0.42f),
        1f to Color.Transparent,
        center = center,
        radius = reach,
    )

    val needleCount = (10 + (18 * strength).toInt()).coerceIn(8, 28)
    val needles = ArrayList<FrostNeedle>(needleCount * 2)
    for (i in 0 until needleCount) {
        val fromHorizontalEdge = i % 2 == 0
        val along = sharedWinterHash(seed, 100 + i).let { it * it * 0.92f }
        val start = if (fromHorizontalEdge) {
            Offset(center.x + dirX * along * reach * 1.15f, center.y)
        } else {
            Offset(center.x, center.y + dirY * along * reach * 0.92f)
        }
        val length = reach * (0.16f + 0.44f * sharedWinterHash(seed, 150 + i)) * (1f - along * 0.55f)
        if (length < 2.dp.toPx()) continue
        val baseAngle = if (fromHorizontalEdge) {
            if (dirY > 0) 90f else -90f
        } else {
            if (dirX > 0) 0f else 180f
        }
        val spread = (sharedWinterHash(seed, 200 + i) - 0.5f) * 108f
        val rad = (baseAngle + spread) * (PI.toFloat() / 180f)
        val end = Offset(start.x + cos(rad) * length, start.y + sin(rad) * length)
        val alpha = (0.16f + 0.36f * sharedWinterHash(seed, 250 + i)) * strength
        val widthPx = (0.45f + 0.38f * sharedWinterHash(seed, 300 + i)).dp.toPx()
        needles.add(FrostNeedle(start, end, widthPx, alpha))

        if (length > 9.dp.toPx() && sharedWinterHash(seed, 350 + i) > 0.38f) {
            val branchAt = 0.36f + 0.34f * sharedWinterHash(seed, 400 + i)
            val origin = Offset(
                start.x + (end.x - start.x) * branchAt,
                start.y + (end.y - start.y) * branchAt,
            )
            val forkSign = if (sharedWinterHash(seed, 450 + i) > 0.5f) 1f else -1f
            val forkRad = rad + forkSign * (0.48f + 0.38f * sharedWinterHash(seed, 500 + i))
            val forkLen = length * (0.28f + 0.24f * sharedWinterHash(seed, 550 + i))
            needles.add(
                FrostNeedle(
                    start = origin,
                    end = Offset(origin.x + cos(forkRad) * forkLen, origin.y + sin(forkRad) * forkLen),
                    widthPx = widthPx * 0.78f,
                    alpha = alpha * 0.76f,
                ),
            )
        }
    }

    val dotCount = (26 + (54 * strength).toInt()).coerceIn(22, 82)
    val faintDots = ArrayList<Offset>(dotCount)
    val brightDots = ArrayList<Offset>(dotCount / 3)
    for (i in 0 until dotCount) {
        val rawR = sharedWinterHash(seed, 600 + i)
        val dist = reach * (rawR * rawR) * 1.06f
        val angle = sharedWinterHash(seed, 700 + i) * (PI.toFloat() * 0.5f)
        val px = center.x + dirX * cos(angle) * dist
        val py = center.y + dirY * sin(angle) * dist
        if (px < 0f || px > width || py < 0f || py > height) continue
        val norm = hypot(px - center.x, py - center.y) / reach
        if (norm > 1.05f) continue
        val point = Offset(px, py)
        if (sharedWinterHash(seed, 800 + i) > 0.72f) {
            brightDots.add(point)
        } else {
            faintDots.add(point)
        }
    }

    return CornerFrostCluster(
        center = center,
        radius = reach,
        strength = strength,
        mistBrush = mistBrush,
        needles = needles,
        faintDots = faintDots,
        brightDots = brightDots,
    )
}

private fun DrawScope.drawSharedWinterCornerFrost(
    outlinePath: Path,
    frost: CachedCornerFrost,
    palette: SharedWinterPalette,
    dark: Boolean,
) {
    clipPath(outlinePath) {
        drawRect(
            brush = frost.topBevelBrush,
            topLeft = Offset.Zero,
            size = Size(size.width, frost.topBevelHeight),
        )
        val crystalColor = if (dark) palette.frost else palette.snow
        val shadowColor = palette.ice
        for (cluster in frost.clusters) {
            drawCircle(
                brush = cluster.mistBrush,
                radius = cluster.radius,
                center = cluster.center,
            )
            for (needle in cluster.needles) {
                if (!dark) {
                    drawLine(
                        color = shadowColor.copy(alpha = needle.alpha * 0.42f),
                        start = needle.start,
                        end = needle.end,
                        strokeWidth = needle.widthPx + 0.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawLine(
                    color = crystalColor.copy(alpha = needle.alpha * (if (dark) 0.90f else 0.95f)),
                    start = needle.start,
                    end = needle.end,
                    strokeWidth = needle.widthPx,
                    cap = StrokeCap.Round,
                )
            }
            if (cluster.faintDots.isNotEmpty()) {
                drawPoints(
                    points = cluster.faintDots,
                    pointMode = PointMode.Points,
                    color = (if (dark) palette.frost else palette.ice)
                        .copy(alpha = (if (dark) 0.24f else 0.19f) * cluster.strength),
                    strokeWidth = 1.0.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            if (cluster.brightDots.isNotEmpty()) {
                drawPoints(
                    points = cluster.brightDots,
                    pointMode = PointMode.Points,
                    color = palette.snow.copy(alpha = (if (dark) 0.56f else 0.72f) * cluster.strength),
                    strokeWidth = 1.35.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        drawPath(
            path = outlinePath,
            brush = frost.borderBrush,
            style = Stroke(width = 1.25.dp.toPx()),
        )
    }
}

private fun DrawScope.drawSharedWinterCyclingRidge(
    cycle: SharedWinterSnowCycleState,
    seed: Int,
    cornerRadiusPx: Float,
    phase1: Float,
    phase2: Float,
    palette: SharedWinterPalette,
    dark: Boolean,
    crestPath: Path,
    fillPath: Path,
) {
    val width = size.width
    val ridgeInset = (cornerRadiusPx * 0.42f).coerceAtMost(width * 0.14f)
    val span = (width - ridgeInset * 2f).coerceAtLeast(1f)
    val contactDip = 0.7.dp.toPx()

    if (cycle.phase == SharedWinterSnowPhase.SLIDING) {
        val s = cycle.slideProgress
        // Keep a thin fresh dusting beneath the slipping slab so the border never snaps bare.
        drawSnowRidgeBand(
            width = width,
            cornerRadiusPx = cornerRadiusPx,
            startX = ridgeInset,
            span = span,
            ridgeHeight = sharedWinterSnowRidgeHeightDp(SharedWinterResidualSnowLevel).dp.toPx(),
            contactDip = contactDip,
            phase1 = phase1,
            phase2 = phase2,
            alphaScale = 0.55f + 0.45f * s,
            shiftX = 0f,
            droopPx = 0f,
            slideDirection = cycle.slideDirection,
            palette = palette,
            dark = dark,
            crestPath = crestPath,
            fillPath = fillPath,
        )
        // Heavy slab shears sideways, hugs down over the shoulder curve, thins, and dissolves.
        val slideEase = s * s * (1.7f - 0.7f * s)
        val slabHeight = sharedWinterSnowRidgeHeightDp(1f).dp.toPx() * (1f - s * 0.68f).coerceAtLeast(0f)
        val slabAlpha = (1f - s).pow(1.45f).coerceIn(0f, 1f)
        if (slabHeight > 0.35f && slabAlpha > 0.02f) {
            drawSnowRidgeBand(
                width = width,
                cornerRadiusPx = cornerRadiusPx,
                startX = ridgeInset,
                span = span,
                ridgeHeight = slabHeight,
                contactDip = contactDip,
                phase1 = phase1,
                phase2 = phase2,
                alphaScale = slabAlpha,
                shiftX = cycle.slideDirection * slideEase * span * 0.40f,
                droopPx = slideEase * cornerRadiusPx * 0.48f,
                slideDirection = cycle.slideDirection,
                palette = palette,
                dark = dark,
                crestPath = crestPath,
                fillPath = fillPath,
            )
        }
        drawSnowSlideCascade(
            cycle = cycle,
            seed = seed,
            width = width,
            cornerRadiusPx = cornerRadiusPx,
            palette = palette,
            dark = dark,
        )
    } else {
        val quiverShift = cycle.quiverOffset * 0.7.dp.toPx()
        drawSnowRidgeBand(
            width = width,
            cornerRadiusPx = cornerRadiusPx,
            startX = ridgeInset,
            span = span,
            ridgeHeight = sharedWinterSnowRidgeHeightDp(cycle.snowLoad).dp.toPx(),
            contactDip = contactDip,
            phase1 = phase1,
            phase2 = phase2,
            alphaScale = 1f,
            shiftX = quiverShift,
            droopPx = 0f,
            slideDirection = cycle.slideDirection,
            palette = palette,
            dark = dark,
            crestPath = crestPath,
            fillPath = fillPath,
        )
    }
}

private fun DrawScope.drawSnowRidgeBand(
    width: Float,
    cornerRadiusPx: Float,
    startX: Float,
    span: Float,
    ridgeHeight: Float,
    contactDip: Float,
    phase1: Float,
    phase2: Float,
    alphaScale: Float,
    shiftX: Float,
    droopPx: Float,
    slideDirection: Float,
    palette: SharedWinterPalette,
    dark: Boolean,
    crestPath: Path,
    fillPath: Path,
) {
    if (ridgeHeight <= 0.1f || alphaScale <= 0.01f) return
    val steps = (span / 8.dp.toPx()).toInt().coerceIn(14, 40)
    val edgeBand = (cornerRadiusPx / span).coerceIn(0.06f, 0.22f)

    fun topBorderY(x: Float): Float {
        if (cornerRadiusPx <= 0.5f) return 0f
        val clamped = x.coerceIn(0f, width)
        val dx = when {
            clamped < cornerRadiusPx -> cornerRadiusPx - clamped
            clamped > width - cornerRadiusPx -> clamped - (width - cornerRadiusPx)
            else -> return 0f
        }
        return cornerRadiusPx - sqrt((cornerRadiusPx * cornerRadiusPx - dx * dx).coerceAtLeast(0f))
    }

    fun spillDropY(x: Float): Float {
        if (droopPx <= 0f) return 0f
        val overshoot = if (slideDirection > 0f) {
            (x - (width - cornerRadiusPx)).coerceAtLeast(0f)
        } else {
            (cornerRadiusPx - x).coerceAtLeast(0f)
        }
        if (overshoot <= 0f) return 0f
        val norm = (overshoot / maxOf(cornerRadiusPx * 1.4f, 1f)).coerceIn(0f, 1.8f)
        return norm * norm * droopPx
    }

    fun baseY(x: Float): Float = topBorderY(x) + spillDropY(x)

    fun crestY(t: Float, x: Float): Float {
        val edgeProgress = minOf((t / edgeBand).coerceIn(0f, 1f), ((1f - t) / edgeBand).coerceIn(0f, 1f))
        val edgeTaper = sqrt(edgeProgress)
        val wave = 0.70f +
            0.18f * sin(t * SharedWinterTwoPi * 3.1f + phase1) +
            0.12f * sin(t * SharedWinterTwoPi * 7.3f + phase2)
        return baseY(x) - ridgeHeight * wave * edgeTaper
    }

    crestPath.reset()
    val firstX = startX + shiftX
    var prevX = firstX
    var prevY = crestY(0f, prevX)
    crestPath.moveTo(prevX, prevY)
    for (i in 1..steps) {
        val t = i.toFloat() / steps.toFloat()
        val x = startX + span * t + shiftX
        val y = crestY(t, x)
        crestPath.quadraticTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
        prevX = x
        prevY = y
    }
    val lastX = startX + span + shiftX
    crestPath.lineTo(lastX, crestY(1f, lastX))

    fillPath.reset()
    fillPath.addPath(crestPath)
    for (i in steps downTo 0) {
        val t = i.toFloat() / steps.toFloat()
        val x = startX + span * t + shiftX
        fillPath.lineTo(x, baseY(x) + contactDip)
    }
    fillPath.close()

    if (!dark) {
        drawPath(
            path = crestPath,
            color = palette.ice.copy(alpha = 0.34f * alphaScale),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            0f to palette.snow.copy(alpha = (if (dark) 0.96f else 0.98f) * alphaScale),
            0.65f to palette.snow.copy(alpha = (if (dark) 0.88f else 0.92f) * alphaScale),
            1f to palette.snowBase.copy(alpha = (if (dark) 0.82f else 0.86f) * alphaScale),
            startY = -ridgeHeight,
            endY = contactDip + droopPx,
        ),
    )
    drawPath(
        path = crestPath,
        color = palette.snow.copy(alpha = (if (dark) 0.86f else 0.95f) * alphaScale),
        style = Stroke(width = 0.65.dp.toPx(), cap = StrokeCap.Round),
    )
}

/** Soft powder cascade spilling over the rounded shoulder as the heavy snow ridge breaks loose. */
private fun DrawScope.drawSnowSlideCascade(
    cycle: SharedWinterSnowCycleState,
    seed: Int,
    width: Float,
    cornerRadiusPx: Float,
    palette: SharedWinterPalette,
    dark: Boolean,
) {
    val s = cycle.slideProgress
    val dir = cycle.slideDirection
    val shoulderX = if (dir > 0f) width - cornerRadiusPx * 0.45f else cornerRadiusPx * 0.45f
    val shoulderY = cornerRadiusPx * 0.14f
    val saltBase = seed * 17 + cycle.cycleIndex.toInt() * 31

    for (i in 0 until SharedWinterSlideParticleCount) {
        val release = sharedWinterHash(saltBase, 1200 + i) * 0.36f
        if (s < release) continue
        val p = ((s - release) / (1f - release)).coerceIn(0f, 1f)
        val spreadX = (4f + 22f * sharedWinterHash(saltBase, 1300 + i)).dp.toPx()
        val dropY = (30f + 34f * sharedWinterHash(saltBase, 1400 + i)).dp.toPx()
        val wobble = sin(p * 6f + i) * 1.8.dp.toPx()
        val x = shoulderX + dir * spreadX * p.pow(0.75f) + wobble
        val y = shoulderY + dropY * (p * p * 0.85f + p * 0.15f)
        val baseRadius = (1.0f + 1.45f * sharedWinterHash(saltBase, 1500 + i)).dp.toPx()
        val radius = baseRadius * (1f - p * 0.52f)
        val fadeIn = (p / 0.12f).coerceIn(0f, 1f)
        val fadeOut = (1f - p).pow(1.35f)
        val alpha = fadeIn * fadeOut * (if (dark) 0.84f else 0.90f)
        if (alpha <= 0.01f) continue
        val center = Offset(x, y)
        if (!dark) {
            drawCircle(
                color = palette.ice.copy(alpha = alpha * 0.38f),
                radius = radius + 0.75.dp.toPx(),
                center = center,
            )
        }
        drawCircle(
            color = palette.snow.copy(alpha = alpha),
            radius = radius,
            center = center,
        )
    }
}

@Composable
private fun SharedWinterWeatherOverlay(
    clock: State<Long>,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = if (dark) DarkWinterPalette else LightWinterPalette
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val elapsed = clock.value
        val alphaScale = if (dark) 0.92f else 0.85f
        for (index in 0 until SharedWinterFlakeCount) {
            val sample = sharedWinterSnowflakeSample(index, elapsed)
            if (sample.alpha <= 0.01f) continue
            val center = Offset(sample.xFraction * width, sample.yFraction * height)
            val radius = sample.radiusDp.dp.toPx()
            val flakeAlpha = sample.alpha * alphaScale
            if (!dark) {
                // Thin cool halo keeps crisp white flakes visible against bright light surfaces.
                drawCircle(
                    color = palette.flakeHalo.copy(alpha = flakeAlpha * 0.42f),
                    radius = radius + 0.85.dp.toPx(),
                    center = center,
                )
            } else if (sample.hasSoftHalo) {
                drawCircle(
                    color = palette.flakeHalo.copy(alpha = flakeAlpha * 0.22f),
                    radius = radius * 2.15f,
                    center = center,
                )
            }
            drawCircle(
                color = palette.flakeCore.copy(alpha = flakeAlpha),
                radius = radius,
                center = center,
            )
        }
    }
}
