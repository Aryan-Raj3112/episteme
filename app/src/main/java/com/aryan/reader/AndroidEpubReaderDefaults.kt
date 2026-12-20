package com.aryan.reader

import android.content.Context
import com.aryan.reader.epubreader.FormatSettings as AndroidFormatSettings
import com.aryan.reader.epubreader.loadFormatSettings
import com.aryan.reader.epubreader.loadPageInfoMode
import com.aryan.reader.epubreader.loadPageInfoPosition
import com.aryan.reader.epubreader.loadPullToTurn
import com.aryan.reader.epubreader.loadPullToTurnMultiplier
import com.aryan.reader.epubreader.loadSystemUiMode
import com.aryan.reader.epubreader.savePageInfoMode
import com.aryan.reader.epubreader.savePageInfoPosition
import com.aryan.reader.epubreader.savePullToTurn
import com.aryan.reader.epubreader.savePullToTurnMultiplier
import com.aryan.reader.epubreader.saveReaderSettings
import com.aryan.reader.epubreader.saveSystemUiMode
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.readerThemeById
import com.aryan.reader.shared.toReaderSettings
import com.aryan.reader.shared.toSharedReaderTextAlign
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The EPUB reading defaults, between the shared model the settings screen edits and the
 * preferences the reader actually reads.
 *
 * Both directions live here because they must stay inverse. The settings screen loads a
 * [ReaderSettings] to show and writes one back; an agent's `settings.set` writes the same model
 * into the snapshot and the library store hands it back through
 * [saveAndroidEpubReaderDefaultSettings]. One mapping means an agent's write lands exactly where
 * a person's tap would, instead of in a JSON field no reader looks at.
 */
internal fun loadAndroidEpubReaderDefaultSettings(
    context: Context,
    renderMode: RenderMode
): ReaderSettings {
    val format = loadFormatSettings(context, ANDROID_SETTINGS_GLOBAL_BOOK_ID, isLocal = false)
    val horizontalMargin = (48f * format.horizontalMargin).roundToInt().coerceIn(0, 160)
    val verticalMargin = (48f * format.verticalMargin).roundToInt().coerceIn(0, 160)
    val base = ReaderSettings(
        fontSize = (18f * format.fontSize).roundToInt().coerceIn(12, 42),
        fontWeight = format.fontWeight,
        letterSpacing = format.letterSpacing,
        lineSpacing = (1.45f * format.lineHeight).coerceIn(1.0f, 2.8f),
        margin = max(horizontalMargin, verticalMargin),
        readingMode = renderMode.toSharedReaderReadingMode(),
        textAlign = format.textAlign.toSharedReaderTextAlign(),
        fontFamily = format.toSharedFontFamilyName(),
        paragraphSpacing = format.paragraphGap.coerceIn(0.5f, 2.5f),
        imageScale = format.imageSize.coerceIn(0.5f, 2.0f),
        horizontalMargin = horizontalMargin,
        verticalMargin = verticalMargin,
        themeId = loadReaderThemeId(context),
        textureAlpha = (1f - loadGlobalTextureTransparency(context)).coerceIn(0f, 1f),
        customFontPath = format.customPath?.takeIf { it.isNotBlank() },
        systemUiMode = loadSystemUiMode(context),
        pageInfoMode = loadPageInfoMode(context),
        pageInfoPosition = loadPageInfoPosition(context),
        seamlessChapterNavigation = loadPullToTurn(context),
        chapterTurnDragMultiplier = loadPullToTurnMultiplier(context)
    )
    return readerThemeById(base.themeId)?.toReaderSettings(base) ?: base
}

internal fun saveAndroidEpubReaderDefaultSettings(
    context: Context,
    settings: ReaderSettings
) {
    saveReaderSettings(
        context = context,
        fontSize = (settings.fontSize / 18f).coerceIn(0.65f, 2.4f),
        lineHeight = (settings.lineSpacing / 1.45f).coerceIn(0.7f, 2.0f),
        paragraphGap = settings.paragraphSpacing.coerceIn(0.5f, 2.5f),
        imageSize = settings.imageScale.coerceIn(0.5f, 2.0f),
        horizontalMargin = (settings.resolvedHorizontalMargin / 48f).coerceIn(0f, 3.4f),
        verticalMargin = (settings.resolvedVerticalMargin / 48f).coerceIn(0f, 3.4f),
        fontFamily = settings.toAndroidReaderFont(),
        customFontPath = settings.customFontPath,
        textAlign = settings.textAlign.toAndroidTextAlign(),
        fontWeight = settings.fontWeight,
        letterSpacing = settings.letterSpacing
    )
    saveSystemUiMode(context, settings.systemUiMode)
    savePageInfoMode(context, settings.pageInfoMode)
    savePageInfoPosition(context, settings.pageInfoPosition)
    savePullToTurn(context, settings.seamlessChapterNavigation)
    savePullToTurnMultiplier(context, settings.chapterTurnDragMultiplier)
    saveReaderThemeId(context, settings.themeId ?: "system")
    saveGlobalTextureTransparency(context, 1f - settings.textureAlpha.coerceIn(0f, 1f))
}
