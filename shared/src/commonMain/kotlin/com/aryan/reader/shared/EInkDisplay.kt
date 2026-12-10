package com.aryan.reader.shared

import androidx.compose.animation.core.snap
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aryan.reader.shared.reader.ReaderSettings
import kotlin.math.roundToInt

/**
 * A device-level display profile. This is not a colour theme: it changes how the app
 * paints and moves on an e-ink panel.
 *
 * It is deliberately device-local. Never add it to [SharedLibrarySnapshot]; a Boox
 * setting must not make a phone monochrome.
 */
@Immutable
data class EInkDisplayProfile(
    val enabled: Boolean = false,
    val panel: EInkPanelType = EInkPanelType.MONOCHROME,
    val appearance: EInkAppearance = EInkAppearance.PAPER,
    /** 0 disables periodic full refreshes. Only panels with a refresh API use this. */
    val ghostRefreshIntervalPages: Int = 0,
) {
    val monochromeContent: Boolean get() = enabled && panel == EInkPanelType.MONOCHROME
}

enum class EInkPanelType(val id: String) {
    MONOCHROME("monochrome"),
    COLOR("color");

    companion object {
        fun fromId(value: String?): EInkPanelType =
            entries.firstOrNull { it.id == value } ?: MONOCHROME
    }
}

enum class EInkAppearance(val id: String) {
    /** White paper, black ink. */
    PAPER("paper"),
    /** Black paper, white ink. */
    INK("ink");

    companion object {
        fun fromId(value: String?): EInkAppearance =
            entries.firstOrNull { it.id == value } ?: PAPER
    }
}

/**
 * Owns the profile and persists it through the platform callback. Kept in shared code
 * so Android, iOS, and desktop cannot drift on defaults or update semantics.
 */
@Stable
class EInkDisplayController(
    initial: EInkDisplayProfile = EInkDisplayProfile(),
    private val persist: (EInkDisplayProfile) -> Unit = {},
) {
    var profile by mutableStateOf(initial)
        private set

    /**
     * Counts the full-panel refreshes that have been requested since the process started.
     *
     * A clean refresh is the panel's job, not the app's: the app cannot paint one, and on
     * most e-ink hardware it cannot even ask for one. What it can do is make the request
     * visible in composition, so the one surface that *does* have the vendor hook (the
     * reader host) can service it, and so the reader's own page counter can drive the
     * schedule. A counter rather than a flag means a request raised while the previous one
     * is still settling is not lost.
     */
    var fullRefreshRequests by mutableIntStateOf(0)
        private set

    /**
     * Whether this device can be asked for a full refresh at all.
     *
     * Published by the host, not by the profile: it is a property of the panel driver the
     * app was built for, not of the reader's settings, so it is never persisted. The
     * cadence the reader picked stays in [EInkDisplayProfile.ghostRefreshIntervalPages] and
     * simply has nothing to drive while this is false.
     */
    var fullRefreshAvailable by mutableStateOf(false)
        private set

    fun update(transform: (EInkDisplayProfile) -> EInkDisplayProfile) {
        val next = transform(profile)
        if (next == profile) return
        profile = next
        persist(next)
    }

    /** Asks the panel for a full refresh: the next host to observe this will service it. */
    fun requestFullRefresh() {
        fullRefreshRequests += 1
    }

    /** Reports whether the platform driver this build ships can clean the panel. */
    fun reportFullRefreshAvailability(available: Boolean) {
        fullRefreshAvailable = available
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun setPanel(panel: EInkPanelType) = update { it.copy(panel = panel) }

    fun setAppearance(appearance: EInkAppearance) = update { it.copy(appearance = appearance) }
}

val LocalEInkDisplayController = staticCompositionLocalOf { EInkDisplayController() }
val LocalEInkDisplay = compositionLocalOf { EInkDisplayProfile() }

/**
 * The filter every content bitmap is drawn with, or null when colour may pass through.
 * Hosts apply it at the image, not to the whole surface: greying the surface would also
 * grey chrome that has already been painted in the device palette.
 */
val LocalEInkImageColorFilter = staticCompositionLocalOf<ColorFilter?> { null }

internal const val EInkPrefEnabled = "eink.enabled"
internal const val EInkPrefPanel = "eink.panel"
internal const val EInkPrefAppearance = "eink.appearance"
internal const val EInkPrefGhostRefreshPages = "eink.ghost_refresh_pages"

/**
 * Creates the controller from platform-local storage. The actuals are intentionally
 * small: only the preference keys and the native key-value API live there.
 */
@Composable
expect fun rememberEInkDisplayController(): EInkDisplayController

fun EInkDisplayProfile.withEnabled(enabled: Boolean): EInkDisplayProfile =
    copy(enabled = enabled)

/**
 * The app palette. Neutral only, on the 16-level grey grid (multiples of 17) so a
 * monochrome panel paints each token with one waveform level instead of dithering.
 *
 * This is intentionally a dedicated scheme rather than a desaturated seed: Material's
 * tonal palette can place a surface between two grey levels, and `surfaceTint` would
 * add an unplanned level on elevation.
 */
fun eInkColorScheme(appearance: EInkAppearance): ColorScheme = when (appearance) {
    EInkAppearance.PAPER -> lightColorScheme(
        primary = Color(0xFF000000),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDDDDDD),
        onPrimaryContainer = Color(0xFF000000),
        inversePrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF000000),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEEEEEE),
        onSecondaryContainer = Color(0xFF000000),
        tertiary = Color(0xFF000000),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDDDDDD),
        onTertiaryContainer = Color(0xFF000000),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF000000),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF000000),
        surfaceVariant = Color(0xFFEEEEEE),
        onSurfaceVariant = Color(0xFF222222),
        surfaceTint = Color.Transparent,
        inverseSurface = Color(0xFF000000),
        inverseOnSurface = Color(0xFFFFFFFF),
        error = Color(0xFF000000),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFEEEEEE),
        onErrorContainer = Color(0xFF000000),
        outline = Color(0xFF000000),
        outlineVariant = Color(0xFF666666),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFDDDDDD),
        surfaceContainerHigh = Color(0xFFCCCCCC),
        surfaceContainerHighest = Color(0xFFCCCCCC),
        surfaceContainerLow = Color(0xFFEEEEEE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFDDDDDD),
    )
    EInkAppearance.INK -> darkColorScheme(
        primary = Color(0xFFFFFFFF),
        onPrimary = Color(0xFF000000),
        primaryContainer = Color(0xFF333333),
        onPrimaryContainer = Color(0xFFFFFFFF),
        inversePrimary = Color(0xFF000000),
        secondary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFF000000),
        secondaryContainer = Color(0xFF222222),
        onSecondaryContainer = Color(0xFFFFFFFF),
        tertiary = Color(0xFFFFFFFF),
        onTertiary = Color(0xFF000000),
        tertiaryContainer = Color(0xFF333333),
        onTertiaryContainer = Color(0xFFFFFFFF),
        background = Color(0xFF000000),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF222222),
        onSurfaceVariant = Color(0xFFEEEEEE),
        surfaceTint = Color.Transparent,
        inverseSurface = Color(0xFFFFFFFF),
        inverseOnSurface = Color(0xFF000000),
        error = Color(0xFFFFFFFF),
        onError = Color(0xFF000000),
        errorContainer = Color(0xFF222222),
        onErrorContainer = Color(0xFFFFFFFF),
        outline = Color(0xFFFFFFFF),
        outlineVariant = Color(0xFF888888),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF333333),
        surfaceContainer = Color(0xFF222222),
        surfaceContainerHigh = Color(0xFF333333),
        surfaceContainerHighest = Color(0xFF333333),
        surfaceContainerLow = Color(0xFF111111),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceDim = Color(0xFF000000),
    )
}

/**
 * Material3's motion scheme is the one global switch that reaches the framework
 * components. Every spec snaps; app-authored animations are audited separately.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object EInkMotionScheme : MotionScheme {
    override fun <T> fastSpatialSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
    override fun <T> defaultSpatialSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = snap()
}

/**
 * Reduces an arbitrary opaque ARGB colour to the nearest level on the 16-step grey
 * grid. Uses sRGB luma (the same weights the image colour matrix uses), so a page
 * colour keeps its visual lightness and the text/background contrast survives.
 */
fun Long.toEInkGreyArgb(): Long {
    val alpha = (this ushr 24) and 0xFF
    val red = (this ushr 16) and 0xFF
    val green = (this ushr 8) and 0xFF
    val blue = this and 0xFF
    val luma = (0.2126f * red + 0.7152f * green + 0.0722f * blue)
    val level = ((luma / 17f).roundToInt() * 17).coerceIn(0, 255)
    return (alpha shl 24) or
        (level.toLong() shl 16) or
        (level.toLong() shl 8) or
        level.toLong()
}

fun Color.toEInkGrey(): Color {
    // Colors are stored as floats, so the alpha has to be rebuilt as a value rather than
    // OR-ed into the ARGB word: `Color(Long)` reads the packed 32-bit word, which drops
    // the top bits of the float alpha and leaves the result translucent.
    val argb = toArgb().toLong() and 0xFFFFFFFFL
    val grey = argb.toEInkGreyArgb()
    return Color(
        red = ((grey shr 16) and 0xFF).toInt() / 255f,
        green = ((grey shr 8) and 0xFF).toInt() / 255f,
        blue = (grey and 0xFF).toInt() / 255f,
        alpha = ((grey ushr 24) and 0xFF).toInt() / 255f,
    )
}

/**
 * The fill a highlight is painted with on a mono panel.
 *
 * A saturated highlight is a mid-tone on a 16-level panel: it dithers, greys the text
 * sitting in it, and ghosts. One flat level a step away from the page keeps the mark
 * legible without a colour, and the document styles add a dotted underline so the
 * highlight does not depend on the fill reading as a colour at all.
 */
fun eInkHighlightCssColor(darkPage: Boolean): String = if (darkPage) "#333333" else "#DDDDDD"

/**
 * The colour an elevation shadow is drawn with.
 *
 * On an e-ink panel a soft black gradient is a half-toned band: it dithers, it is the
 * most expensive thing on the screen to repaint, and it leaves a ghost when the element
 * moves. Elevation reads as a border instead, so the shadow is drawn with nothing at all.
 * Every explicit shadow in the shared UI takes its colour from here.
 */
@Composable
fun readerShadowColor(): Color =
    if (LocalEInkDisplay.current.enabled) {
        Color.Transparent
    } else {
        androidx.compose.ui.graphics.DefaultShadowColor
    }

/**
 * The fill for one swatch of a *palette*, as opposed to a hue wheel or a single accent.

 * A hue wheel asks "which colour", so on a panel that cannot show hue it becomes
 * [readerColorWheelBackground]. A palette asks "which of these four", and the slots
 * have to stay apart after the colour is gone — highlights are all one grey on the
 * page, so collapsing every slot to the same neutral would make the row unreadable.
 * Greying each slot by its own luminance keeps them distinct and keeps them honest:
 * what the swatch shows is what the page will look like.
 */
@Composable
fun readerPaletteSwatchColor(color: Color): Color =
    if (LocalEInkDisplay.current.monochromeContent) color.toEInkGrey() else color

/**
 * The reader's saved appearance, mapped for rendering. This never mutates saved
 * settings: turn the mode off and the previous theme is still there.
 */
fun ReaderSettings.forEInk(profile: EInkDisplayProfile): ReaderSettings {
    if (!profile.enabled) return this
    val mono = profile.monochromeContent
    return copy(
        // Paper and ink are the two polarities an e-ink panel actually has; the saved
        // light/dark theme must not leave a "paper" profile rendering dark pages.
        darkMode = profile.appearance == EInkAppearance.INK,
        textureId = null,
        textureAlpha = 0f,
        pageTurnAnimationEnabled = false,
        backgroundColorArgb = if (mono) backgroundColorArgb?.toEInkGreyArgb() else backgroundColorArgb,
        textColorArgb = if (mono) textColorArgb?.toEInkGreyArgb() else textColorArgb,
        pdfPreserveImageColors = if (mono) false else pdfPreserveImageColors,
    )
}

/** 4x5 matrix that desaturates while preserving alpha. */
fun eInkImageColorMatrix(): FloatArray = floatArrayOf(
    0.2126f, 0.7152f, 0.0722f, 0f, 0f,
    0.2126f, 0.7152f, 0.0722f, 0f, 0f,
    0.2126f, 0.7152f, 0.0722f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

/**
 * Applies the e-ink theme wrapper. Kept in shared code so Android and iOS use the
 * same palette, motion scheme, indication, and overscroll policy.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharedEInkTheme(
    colorScheme: ColorScheme,
    controller: EInkDisplayController,
    content: @Composable () -> Unit,
) {
    val profile = controller.profile
    val effectiveScheme = if (profile.enabled) eInkColorScheme(profile.appearance) else colorScheme
    val imageFilter = androidx.compose.runtime.remember(profile.monochromeContent) {
        if (profile.monochromeContent) {
            ColorFilter.colorMatrix(ColorMatrix(eInkImageColorMatrix()))
        } else {
            null
        }
    }
    MaterialTheme(
        colorScheme = effectiveScheme,
        motionScheme = if (profile.enabled) EInkMotionScheme else MaterialTheme.motionScheme,
    ) {
        val defaultIndication = LocalIndication.current
        val defaultOverscroll = LocalOverscrollFactory.current
        androidx.compose.runtime.CompositionLocalProvider(
            LocalEInkDisplay provides profile,
            LocalEInkDisplayController provides controller,
            LocalEInkImageColorFilter provides imageFilter,
            LocalIndication provides if (profile.enabled) EInkNoIndication else defaultIndication,
            LocalOverscrollFactory provides if (profile.enabled) null else defaultOverscroll,
            LocalCursorBlinkEnabled provides !profile.enabled,
            content = content,
        )
    }
}

/**
 * A hardware hook that can ask the panel for a clean, full-screen refresh.
 *
 * Android exposes no public API for this; every vendor patches it in differently (Onyx
 * `EpdController`, Boyue/Rockchip `requestEpdMode`, Freescale `postInvalidateDelayed`), so
 * the app ships no driver of its own and the contract lives here for the platforms that
 * grow one. Nothing on a device without a driver changes: there is no control, no
 * schedule, and no request is ever serviced.
 */
interface EInkFullRefreshDriver {
    /** False when the panel is absent or the hook is not available on this build. */
    val isAvailable: Boolean

    /** Requests a full-panel refresh. Must be safe to call from the main thread. */
    fun requestFullRefresh()

    companion object {
        val None: EInkFullRefreshDriver = object : EInkFullRefreshDriver {
            override val isAvailable: Boolean = false
            override fun requestFullRefresh() = Unit
        }
    }
}

/**
 * Schedules a full refresh every [intervalPages] turns once [turnedPages] crosses one.
 *
 * Pure so the schedule is testable without a panel. [turnedPages] is a running count, not
 * a page index: the counter has to survive back-and-forth navigation, because whether the
 * screen *looks* dirty depends on how many times it was repainted, not on where the reader
 * is. Zero (or negative) disables it.
 */
fun shouldFullRefresh(turnedPages: Int, intervalPages: Int): Boolean =
    intervalPages > 0 && turnedPages > 0 && turnedPages % intervalPages == 0

private object EInkNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): DelegatableNode =
        EInkNoIndicationNode()

    override fun hashCode(): Int = 0

    override fun equals(other: Any?): Boolean = other === this
}

private class EInkNoIndicationNode : Modifier.Node()
