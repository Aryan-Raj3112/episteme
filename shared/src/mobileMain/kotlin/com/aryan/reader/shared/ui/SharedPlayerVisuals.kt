package com.aryan.reader.shared.ui

import com.aryan.reader.shared.readerShadowColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Palette sampling decodes far smaller than a displayed cover: 32px is enough
 * for hue statistics and cheap enough to redo whenever a cover changes.
 */
private const val SharedCoverPaletteDecodeDimension = 32

/** The backdrop is intentionally soft and scaled 1.7x; decoding it at hero size is wasted. */
private const val SharedCoverBackdropMaxDimensionPx = 512

private val SharedHeroShape = RoundedCornerShape(24.dp)

/**
 * Room around the cover for the progress ring and its chapter ticks.
 */
private val SharedHeroGutter = 18.dp

/**
 * Cover-derived tones keyed by path and file stamp, mirroring
 * [BookCoverImageCache]: `peek` is a lock-free read for the composition thread,
 * a decode happens at most once per stamped cover, and a rewritten cover is
 * resampled instead of serving the previous book's colours.
 *
 * Entries are never evicted. The table is capped by the number of books a
 * reader opens in a session and each entry is two colours, so eviction would
 * cost more code than it saves.
 */
internal object SharedCoverPaletteCache {
    private class Entry(val stamp: String, val palette: SharedCoverPalette)

    private var entries by mutableStateOf<Map<String, Entry>>(emptyMap())

    fun peek(path: String): SharedCoverPalette? = entries[path]?.palette

    suspend fun load(path: String): SharedCoverPalette? {
        if (path.isBlank()) return null
        val stamp = bookCoverFileStamp(path) ?: return null
        entries[path]?.let { cached ->
            if (cached.stamp == stamp) return cached.palette
        }
        val bitmap = decodeBookCoverBitmap(
            path = path,
            targetWidthPx = SharedCoverPaletteDecodeDimension,
            targetHeightPx = SharedCoverPaletteDecodeDimension,
        ) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.readPixels(pixels)
        val palette = sharedCoverPaletteFromPixels(pixels, bitmap.width, bitmap.height) ?: return null
        entries = entries + (path to Entry(stamp, palette))
        return palette
    }
}

/**
 * The palette for [path], or null until the first decode lands. Null is a
 * normal state: callers fall back to theme tones so the first frame is never
 * blank or visibly late.
 */
@Composable
internal fun rememberSharedCoverPalette(path: String?): SharedCoverPalette? {
    // A cover rewritten in place must re-tint the player, exactly like the
    // image cache above it re-decodes.
    val coverRevision = BookCoverImageCache.revision
    var palette by remember(path, coverRevision) {
        mutableStateOf(path?.takeIf { it.isNotBlank() }?.let(SharedCoverPaletteCache::peek))
    }
    LaunchedEffect(path, coverRevision) {
        val target = path?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.Default) { SharedCoverPaletteCache.load(target) }
        if (loaded != null) palette = loaded
    }
    return palette
}

/**
 * Full-bleed player backdrop: a heavily softened crop of the cover, two radial
 * washes mixed from its palette, and a scrim that hands the lower half back to
 * `surface` so titles and controls keep theme contrast.
 *
 * Deliberately no `Modifier.blur`: that needs API 31 while the app supports 26.
 * A 512px cover scaled to the screen already reads as a soft colour field at
 * ~10% alpha, which is all this layer is for.
 */
@Composable
internal fun SharedPlayerBackdrop(
    coverPath: String?,
    palette: SharedCoverPalette,
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val primaryWash = sharedCoverWashColor(palette.primary, isDark)
    val secondaryWash = sharedCoverWashColor(palette.secondary, isDark)
    val clampedIntensity = intensity.coerceIn(0f, 1f)
    val reflectionAlpha = (if (isDark) 0.20f else 0.10f) * clampedIntensity

    Box(modifier) {
        if (!coverPath.isNullOrBlank()) {
            LocalBookCoverImage(
                path = coverPath,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = reflectionAlpha
                    scaleX = 1.7f
                    scaleY = 1.7f
                },
                maxDecodeDimensionPx = SharedCoverBackdropMaxDimensionPx,
            )
        }
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val canvasSize = size
                val washAlpha = (if (isDark) 0.42f else 0.50f) * clampedIntensity
                val primaryBrush = Brush.radialGradient(
                    colors = listOf(primaryWash.copy(alpha = washAlpha), Color.Transparent),
                    center = Offset(canvasSize.width * 0.06f, canvasSize.height * 0.01f),
                    radius = canvasSize.height * 0.85f,
                )
                val secondaryBrush = Brush.radialGradient(
                    colors = listOf(secondaryWash.copy(alpha = washAlpha * 0.8f), Color.Transparent),
                    center = Offset(canvasSize.width * 1.02f, canvasSize.height * 0.10f),
                    radius = canvasSize.height * 0.70f,
                )
                val coreBrush = Brush.radialGradient(
                    colors = listOf(primaryWash.copy(alpha = washAlpha * 0.45f), Color.Transparent),
                    center = Offset(canvasSize.width * 0.5f, canvasSize.height * 0.34f),
                    radius = canvasSize.height * 0.55f,
                )
                onDrawBehind {
                    drawRect(primaryBrush)
                    drawRect(secondaryBrush)
                    drawRect(coreBrush)
                }
            },
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.00f to colors.surface.copy(alpha = 0.04f),
                    0.28f to colors.surface.copy(alpha = 0.34f),
                    0.58f to colors.surface.copy(alpha = 0.82f),
                    1.00f to colors.surface,
                ),
            ),
        )
    }
}

/**
 * The cover as the screen's hero: a rounded card on a palette-gradient pad for
 * art-less books, a soft accent glow behind it, and the listening progress as a
 * rule in the gutter under the artwork.
 *
 * The rule is drawn in the gutter instead of being stacked below it, so the hero
 * keeps one fixed aspect and nothing under it moves as the narrator advances. A
 * ring was the first sketch, but a circle around a rectangular cover always
 * crosses its corners; the rule reads from any art and keeps the art unobstructed.
 */
@Composable
internal fun SharedPlayerHero(
    coverPath: String?,
    title: String,
    palette: SharedCoverPalette,
    progress: Float = 0f,
    modifier: Modifier = Modifier,
    showProgress: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val accent = sharedCoverAccentColor(palette.primary, isDark)

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.matchParentSize().drawWithCache {
                val canvasSize = size
                val glow = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(canvasSize.width / 2f, canvasSize.height / 2f),
                    radius = canvasSize.minDimension * 0.62f,
                )
                onDrawBehind { drawRect(glow) }
            },
        )
        Box(
            Modifier
                .padding(SharedHeroGutter)
                .fillMaxSize()
                .shadow(
                    elevation = 22.dp,
                    shape = SharedHeroShape,
                    // The accent glow is a colour effect: on an e-ink panel the shadow colour
                    // is transparent, so it turns into nothing rather than a grey blob.
                    ambientColor = readerShadowColor().let {
                        if (it == Color.Transparent) it else accent.copy(alpha = 0.25f)
                    },
                    spotColor = readerShadowColor().let {
                        if (it == Color.Transparent) it else accent.copy(alpha = 0.45f)
                    },
                )
                .clip(SharedHeroShape)
                .background(Brush.linearGradient(listOf(palette.primary, palette.secondary))),
        ) {
            if (!coverPath.isNullOrBlank()) {
                LocalBookCoverImage(
                    path = coverPath,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(38.dp),
                        tint = Color.White.copy(alpha = 0.92f),
                    )
                    Text(
                        text = title,
                        modifier = Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showProgress) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 3.5.dp.toPx()
                val inset = SharedHeroGutter.toPx()
                val startX = inset + stroke / 2f
                val endX = size.width - inset - stroke / 2f
                if (endX <= startX) return@Canvas
                // Sits in the bottom gutter, a thumb's width under the artwork.
                val centerY = (size.height - inset + 10.dp.toPx())
                    .coerceAtMost(size.height - stroke / 2f)
                drawLine(
                    color = colors.onSurface.copy(alpha = 0.12f),
                    start = Offset(startX, centerY),
                    end = Offset(endX, centerY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                val clamped = progress.coerceIn(0f, 1f)
                if (clamped > 0f) {
                    drawLine(
                        color = accent,
                        start = Offset(startX, centerY),
                        end = Offset(startX + (endX - startX) * clamped, centerY),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/**
 * The cover, shrunk into the header while chapters or the transcript are open,
 * so switching panels never removes the book from the screen.
 */
@Composable
internal fun SharedPlayerCoverThumb(
    visible: Boolean,
    coverPath: String?,
    palette: SharedCoverPalette,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(180)) + expandHorizontally(tween(220), expandFrom = Alignment.Start),
        exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180), shrinkTowards = Alignment.Start),
    ) {
        Box(
            Modifier.padding(end = 10.dp)
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(palette.primary, palette.secondary))),
            contentAlignment = Alignment.Center,
        ) {
            if (!coverPath.isNullOrBlank()) {
                LocalBookCoverImage(
                    path = coverPath,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = Color.White.copy(alpha = 0.9f),
                )
            }
        }
    }
}
