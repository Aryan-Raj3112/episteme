package com.aryan.reader.shared.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.aryan.reader.shared.ReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The debug-only "Episteme / Night Shift" marketing palette.
 *
 * This is deliberately not an M3 seed: the acid/cyan/magenta roles are chosen
 * by hand for screenshots and would not survive tonal generation (the seed
 * collapses to a desaturated olive). Keeping the literal tokens here means the
 * app chrome and both reader themes can be forced to the same reference
 * palette without changing any user preference.
 *
 * Never probe this object in release code paths: the settings row is behind
 * `isDebugBuild`, and the host store refuses to enable it outside debug builds.
 */
object DebugMarketingTheme {
    // Core surfaces and ink.
    val background = Color(0xFF13140D)
    val onBackground = Color(0xFFEAE9DC)
    val surface = background
    val onSurface = onBackground
    val surfaceVariant = Color(0xFF272921)
    val onSurfaceVariant = Color(0xFFB1B2A2)
    val surfaceDim = Color(0xFF0D0F08)
    val surfaceBright = Color(0xFF34352D)
    val surfaceContainerLowest = Color(0xFF0A0C06)
    val surfaceContainerLow = Color(0xFF171811)
    val surfaceContainer = Color(0xFF1B1C15)
    val surfaceContainerHigh = Color(0xFF21221B)
    val surfaceContainerHighest = Color(0xFF272921)
    val outline = Color(0xFF6D6E61)
    val outlineVariant = Color(0xFF3D3F33)
    val scrim = Color(0xFF000000)
    val inverseSurface = Color(0xFFEAE9DC)
    val inverseOnSurface = Color(0xFF2E2F27)
    val inversePrimary = Color(0xFF566422)

    // Accent roles. Acid is primary, cyan secondary, magenta tertiary.
    val primary = Color(0xFFD8FF3E)
    val onPrimary = Color(0xFF07080A)
    val primaryContainer = Color(0xFF2E3900)
    val onPrimaryContainer = Color(0xFFD7F56A)
    val secondary = Color(0xFF22D3EE)
    val onSecondary = Color(0xFF07080A)
    val secondaryContainer = Color(0xFF003B44)
    val onSecondaryContainer = Color(0xFFB7F2FF)
    val tertiary = Color(0xFFFF2D55)
    val onTertiary = Color(0xFF07080A)
    val tertiaryContainer = Color(0xFF731023)
    val onTertiaryContainer = Color(0xFFFFE1E2)

    // M3 error roles, plus the annotation extension the spec calls out.
    val error = Color(0xFFFFB4AB)
    val onError = Color(0xFF690005)
    val errorContainer = Color(0xFF93000A)
    val onErrorContainer = Color(0xFFFFDAD6)
    val annotation = Color(0xFFFFB020)
    val onAnnotation = Color(0xFF4A2F00)

    // Reader tokens: the page is darker than the app surface on purpose.
    val pageBackground = Color(0xFF0A0B09)
    val pageText = Color(0xFFD6D4C6)
    val readerHighlight = Color(0xFFD8FF3E)
    val readerLink = Color(0xFF22D3EE)
    val readerSelection = Color(0xFFFF2D55)

    /** Forced app chrome scheme for debug builds. Already dark: no dim pass. */
    val colorScheme = darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        // The reference uses flat, exact surface steps and hairline outlines;
        // M3 tonal elevation would otherwise tint every raised surface acid.
        surfaceTint = Color.Transparent,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = scrim,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        inversePrimary = inversePrimary,
        surfaceDim = surfaceDim,
        surfaceBright = surfaceBright,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
    )

    /** Forced EPUB/PDF reader theme for debug builds. */
    val readerTheme = ReaderTheme(
        id = "debug_marketing_night_shift",
        name = "Night Shift",
        backgroundColor = pageBackground,
        textColor = pageText,
        isDark = true,
    )
}

/**
 * Process-wide debug switch. Hosts own persistence and restore it before first
 * composition; the default is off so a release or fresh process is never tinted.
 */
object DebugMarketingThemeState {
    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    val isEnabled: Boolean get() = mutableEnabled.value

    fun setEnabled(enabled: Boolean) {
        mutableEnabled.value = enabled
    }
}

@Composable
fun rememberDebugMarketingThemeEnabled(): Boolean {
    val enabled by DebugMarketingThemeState.enabled.collectAsState()
    return enabled
}

/**
 * Display override for reader highlights while the debug palette is on.
 *
 * Renderers paint through this instead of the stored annotation colour, so an
 * old yellow highlight becomes Night Shift acid without rewriting the book's
 * annotations. It is read at paint time (not captured in theme objects) so the
 * override also covers highlights already loaded when the toggle changes.
 */
fun debugMarketingHighlightColorOrNull(): Color? =
    if (DebugMarketingThemeState.isEnabled) DebugMarketingTheme.readerHighlight else null

/** Display override for reader links while the debug palette is on. */
fun debugMarketingReaderLinkColorOrNull(): Color? =
    if (DebugMarketingThemeState.isEnabled) DebugMarketingTheme.readerLink else null
