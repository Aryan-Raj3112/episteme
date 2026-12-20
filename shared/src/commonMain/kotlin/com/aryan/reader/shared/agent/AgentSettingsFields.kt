package com.aryan.reader.shared.agent

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.aryan.reader.shared.AppContrastOption
import com.aryan.reader.shared.AppFontPreference
import com.aryan.reader.shared.AppFontPreferenceKind
import com.aryan.reader.shared.AppThemeMode
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.PageInfoMode
import com.aryan.reader.shared.PageInfoPosition
import com.aryan.reader.shared.ReaderHighlightPalette
import com.aryan.reader.shared.ReaderTool
import com.aryan.reader.shared.ReadStatusFilter
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SortOrder
import com.aryan.reader.shared.SystemUiMode
import com.aryan.reader.shared.normalizedExternalFileBehavior
import com.aryan.reader.shared.pdf.PdfReverseColorMode
import com.aryan.reader.shared.pdf.SharedPdfHighlighterPalette
import com.aryan.reader.shared.reader.ReaderPageSpreadMode
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.SharedReaderFormatDefaults
import com.aryan.reader.shared.reader.SharedReaderTextAlign
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class AgentSettingScope {
    APP,
    EPUB_DEFAULTS,
    PDF_DEFAULTS,
    LIBRARY,
    READER_TOOLBAR,
    READER_PALETTE,
    PDF_PALETTE,
}

enum class AgentSettingKind {
    STRING,
    INT,
    LONG,
    FLOAT,
    BOOLEAN,
    ENUM,
    STRING_LIST,
    INT_LIST,
}

/**
 * One value an agent can read and write. The descriptor carries the whole contract
 * (kind, range, enum values, default) and the accessor pair, so `settings.list` can
 * never advertise a field the setter does not honour.
 */
class AgentSettingField(
    val id: String,
    val scope: AgentSettingScope,
    val kind: AgentSettingKind,
    val summary: String,
    val defaultValue: JsonElement,
    val values: List<String> = emptyList(),
    val minimum: Double? = null,
    val maximum: Double? = null,
    val nullable: Boolean = false,
    private val read: (SharedLibrarySnapshot) -> JsonElement,
    private val write: (SharedLibrarySnapshot, JsonElement) -> SharedLibrarySnapshot,
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("scope", scope.name.lowercase())
        put("kind", kind.name.lowercase())
        put("summary", summary)
        put("default", defaultValue)
        if (nullable) put("nullable", true)
        if (values.isNotEmpty()) put("values", JsonArray(values.map { JsonPrimitive(it) }))
        minimum?.let { put("minimum", it) }
        maximum?.let { put("maximum", it) }
    }

    fun expectedDescription(): String {
        val base = when (kind) {
            AgentSettingKind.STRING -> "a string"
            AgentSettingKind.INT, AgentSettingKind.LONG -> "an integer"
            AgentSettingKind.FLOAT -> "a number"
            AgentSettingKind.BOOLEAN -> "true or false"
            AgentSettingKind.ENUM -> "one of ${values.joinToString(", ")}"
            AgentSettingKind.STRING_LIST -> "an array of strings"
            AgentSettingKind.INT_LIST -> "an array of integers"
        }
        val range = when {
            minimum != null && maximum != null -> " between ${minimum.trimmed()} and ${maximum.trimmed()}"
            minimum != null -> " greater than or equal to ${minimum.trimmed()}"
            maximum != null -> " less than or equal to ${maximum.trimmed()}"
            else -> ""
        }
        val nullableSuffix = if (nullable) " or null" else ""
        return base + range + nullableSuffix
    }

    fun readValue(snapshot: SharedLibrarySnapshot): JsonElement = read(snapshot)

    fun writeValue(snapshot: SharedLibrarySnapshot, value: JsonElement): SharedLibrarySnapshot {
        validate(value)
        return write(snapshot, value)
    }

    fun validate(value: JsonElement) {
        if (value is JsonNull) {
            if (!nullable) throw invalid()
            return
        }
        val primitive = runCatching { value.jsonPrimitive }.getOrNull()
        when (kind) {
            AgentSettingKind.STRING -> if (primitive == null) throw invalid()
            AgentSettingKind.INT, AgentSettingKind.LONG -> {
                val number = primitive?.longOrNull ?: throw invalid()
                enforceRange(number.toDouble())
            }
            AgentSettingKind.FLOAT -> {
                val number = primitive?.floatOrNull ?: throw invalid()
                enforceRange(number.toDouble())
            }
            AgentSettingKind.BOOLEAN -> if (primitive?.booleanOrNull == null) throw invalid()
            AgentSettingKind.ENUM -> {
                val text = runCatching { primitive?.content }.getOrNull() ?: throw invalid()
                if (text !in values) throw invalid()
            }
            AgentSettingKind.STRING_LIST -> {
                val array = value as? JsonArray ?: throw invalid()
                array.forEach { entry ->
                    if (runCatching { entry.jsonPrimitive.content }.getOrNull() == null) throw invalid()
                }
            }
            AgentSettingKind.INT_LIST -> {
                val array = value as? JsonArray ?: throw invalid()
                array.forEach { entry ->
                    if (runCatching { entry.jsonPrimitive.intOrNull }.getOrNull() == null) throw invalid()
                }
            }
        }
    }

    private fun enforceRange(number: Double) {
        if (minimum != null && number < minimum) throw invalid()
        if (maximum != null && number > maximum) throw invalid()
    }

    private fun invalid(): AgentFailure = AgentFailure.invalidArgument(id, expectedDescription())

    private fun Double.trimmed(): String {
        val asLong = toLong()
        return if (asLong.toDouble() == this) asLong.toString() else toString()
    }
}

/**
 * The registry of every value an agent can change without the UI, keyed by a stable id.
 *
 * Android keeps the same ids over its own storage, and a host test asserts every id
 * resolves there too, so the listings can never drift apart.
 */
object AgentSettingsRegistry {

    val fields: List<AgentSettingField> = buildList {
        addAll(readerFields())
        addAll(appFields())
        addAll(libraryFields())
        addAll(toolbarFields())
        addAll(paletteFields())
    }

    private val fieldsById: Map<String, AgentSettingField> = fields.associateBy { it.id }

    fun find(id: String): AgentSettingField? = fieldsById[id.trim()]

    fun require(id: String): AgentSettingField = find(id) ?: throw AgentFailure.notFound("setting", id)

    fun get(snapshot: SharedLibrarySnapshot, id: String): JsonElement =
        require(id).readValue(snapshot)

    fun set(snapshot: SharedLibrarySnapshot, id: String, value: JsonElement): SharedLibrarySnapshot =
        require(id).writeValue(snapshot, value)

    fun reset(snapshot: SharedLibrarySnapshot, id: String): SharedLibrarySnapshot {
        val field = require(id)
        return field.writeValue(snapshot, field.defaultValue)
    }

    fun capabilitiesJson(): JsonArray = JsonArray(fields.map { it.toJson() })
}

/** Builds the reader-settings half: one value, two scopes (the EPUB and PDF defaults). */
private fun readerField(
    name: String,
    summary: String,
    kind: AgentSettingKind,
    defaultValue: JsonElement,
    values: List<String> = emptyList(),
    minimum: Double? = null,
    maximum: Double? = null,
    nullable: Boolean = false,
    get: (ReaderSettings) -> JsonElement,
    set: (ReaderSettings, JsonElement) -> ReaderSettings,
): List<AgentSettingField> = listOf(true, false).map { isEpub ->
    val prefix = if (isEpub) "reader.epub" else "reader.pdf"
    AgentSettingField(
        id = "$prefix.$name",
        scope = if (isEpub) AgentSettingScope.EPUB_DEFAULTS else AgentSettingScope.PDF_DEFAULTS,
        kind = kind,
        summary = summary,
        defaultValue = defaultValue,
        values = values,
        minimum = minimum,
        maximum = maximum,
        nullable = nullable,
        read = { snapshot ->
            get(if (isEpub) snapshot.readerDefaultSettings else snapshot.pdfReaderDefaultSettings)
        },
        write = { snapshot, value ->
            if (isEpub) {
                snapshot.copy(readerDefaultSettings = set(snapshot.readerDefaultSettings, value))
            } else {
                snapshot.copy(pdfReaderDefaultSettings = set(snapshot.pdfReaderDefaultSettings, value))
            }
        },
    )
}

private fun readerIntField(
    name: String,
    summary: String,
    minimum: Int,
    maximum: Int,
    default: Int,
    get: (ReaderSettings) -> Int,
    set: (ReaderSettings, Int) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.INT,
    defaultValue = JsonPrimitive(default),
    minimum = minimum.toDouble(),
    maximum = maximum.toDouble(),
    get = { settings -> JsonPrimitive(get(settings)) },
    set = { settings, value -> set(settings, value.asInt()) },
)

private fun readerNullableIntField(
    name: String,
    summary: String,
    get: (ReaderSettings) -> Int?,
    set: (ReaderSettings, Int?) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.INT,
    defaultValue = JsonNull,
    nullable = true,
    get = { settings -> get(settings)?.let { JsonPrimitive(it) } ?: JsonNull },
    set = { settings, value -> set(settings, value.asNullableInt()) },
)

private fun readerFloatField(
    name: String,
    summary: String,
    minimum: Float,
    maximum: Float,
    default: Float,
    get: (ReaderSettings) -> Float,
    set: (ReaderSettings, Float) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.FLOAT,
    defaultValue = JsonPrimitive(default),
    minimum = minimum.toDouble(),
    maximum = maximum.toDouble(),
    get = { settings -> JsonPrimitive(get(settings)) },
    set = { settings, value -> set(settings, value.asFloat()) },
)

private fun readerBoolField(
    name: String,
    summary: String,
    default: Boolean,
    get: (ReaderSettings) -> Boolean,
    set: (ReaderSettings, Boolean) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.BOOLEAN,
    defaultValue = JsonPrimitive(default),
    get = { settings -> JsonPrimitive(get(settings)) },
    set = { settings, value -> set(settings, value.asBoolean()) },
)

private fun readerEnumField(
    name: String,
    summary: String,
    values: List<String>,
    default: String,
    get: (ReaderSettings) -> String,
    set: (ReaderSettings, String) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.ENUM,
    values = values,
    defaultValue = JsonPrimitive(default),
    get = { settings -> JsonPrimitive(get(settings)) },
    set = { settings, value -> set(settings, value.requireText()) },
)

private fun readerNullableStringField(
    name: String,
    summary: String,
    get: (ReaderSettings) -> String?,
    set: (ReaderSettings, String?) -> ReaderSettings,
): List<AgentSettingField> = readerField(
    name = name,
    summary = summary,
    kind = AgentSettingKind.STRING,
    defaultValue = JsonNull,
    nullable = true,
    get = { settings -> get(settings)?.let { JsonPrimitive(it) } ?: JsonNull },
    set = { settings, value -> set(settings, value.asNullableString()) },
)

private fun readerFields(): List<AgentSettingField> = buildList {
    addAll(
        readerIntField(
            name = "fontSize",
            summary = "Body font size in the text and PDF reflow readers.",
            minimum = 12,
            maximum = 42,
            default = SharedReaderFormatDefaults.FontSize,
            get = { it.fontSize },
            set = { settings, value -> settings.copy(fontSize = value) },
        ),
    )
    addAll(
        readerIntField(
            name = "fontWeight",
            summary = "Font weight preset index; 0 keeps the publication's own weight.",
            minimum = 0,
            maximum = 1000,
            default = SharedReaderFormatDefaults.FontWeight,
            get = { it.fontWeight },
            set = { settings, value -> settings.copy(fontWeight = value) },
        ),
    )
    addAll(
        readerFloatField(
            name = "letterSpacing",
            summary = "Extra letter spacing in em units.",
            minimum = -1f,
            maximum = 5f,
            default = SharedReaderFormatDefaults.LetterSpacing,
            get = { it.letterSpacing },
            set = { settings, value -> settings.copy(letterSpacing = value) },
        ),
    )
    addAll(
        readerFloatField(
            name = "lineSpacing",
            summary = "Line height multiplier.",
            minimum = 0.5f,
            maximum = 4f,
            default = SharedReaderFormatDefaults.LineSpacing,
            get = { it.lineSpacing },
            set = { settings, value -> settings.copy(lineSpacing = value) },
        ),
    )
    addAll(
        readerIntField(
            name = "margin",
            summary = "Page margin in px when no per-axis override is set.",
            minimum = 0,
            maximum = 200,
            default = 16,
            get = { it.margin },
            set = { settings, value -> settings.copy(margin = value) },
        ),
    )
    addAll(
        readerNullableIntField(
            name = "horizontalMargin",
            summary = "Horizontal page margin override in px, or null to follow margin.",
            get = { it.horizontalMargin },
            set = { settings, value -> settings.copy(horizontalMargin = value) },
        ),
    )
    addAll(
        readerNullableIntField(
            name = "verticalMargin",
            summary = "Vertical page margin override in px, or null to follow margin.",
            get = { it.verticalMargin },
            set = { settings, value -> settings.copy(verticalMargin = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "darkMode",
            summary = "Reader dark mode for the text reader.",
            default = false,
            get = { it.darkMode },
            set = { settings, value -> settings.copy(darkMode = value) },
        ),
    )
    addAll(
        readerEnumField(
            name = "readingMode",
            summary = "Paged or continuous reading.",
            values = ReaderReadingMode.entries.map { it.name },
            default = ReaderReadingMode.VERTICAL.name,
            get = { it.readingMode.name },
            set = { settings, value -> settings.copy(readingMode = ReaderReadingMode.valueOf(value)) },
        ),
    )
    addAll(
        readerEnumField(
            name = "textAlign",
            summary = "Text alignment; JUSTIFY applies only where the reader forces it.",
            values = SharedReaderTextAlign.entries.map { it.name },
            default = SharedReaderTextAlign.START.name,
            get = { it.textAlign.name },
            set = { settings, value -> settings.copy(textAlign = SharedReaderTextAlign.valueOf(value)) },
        ),
    )
    addAll(
        readerIntField(
            name = "pageWidth",
            summary = "Column width in px for the paginated text reader.",
            minimum = 200,
            maximum = 4000,
            default = 760,
            get = { it.pageWidth },
            set = { settings, value -> settings.copy(pageWidth = value) },
        ),
    )
    addAll(
        readerField(
            name = "fontFamily",
            summary = "Font family name, or Default to keep the publication's own typeface.",
            kind = AgentSettingKind.STRING,
            defaultValue = JsonPrimitive(SharedReaderFormatDefaults.FontFamily),
            get = { settings -> JsonPrimitive(settings.fontFamily) },
            set = { settings, value ->
                val text = value.asNullableString()?.trim().orEmpty()
                if (text.isBlank()) {
                    throw AgentFailure.invalidArgument("value", "a non-blank font family")
                }
                settings.copy(fontFamily = text)
            },
        ),
    )
    addAll(
        readerFloatField(
            name = "paragraphSpacing",
            summary = "Multiplier applied to the publication's paragraph margins.",
            minimum = 0f,
            maximum = 5f,
            default = SharedReaderFormatDefaults.ParagraphSpacing,
            get = { it.paragraphSpacing },
            set = { settings, value -> settings.copy(paragraphSpacing = value) },
        ),
    )
    addAll(
        readerFloatField(
            name = "imageScale",
            summary = "Image width multiplier inside the page.",
            minimum = 0.25f,
            maximum = 5f,
            default = SharedReaderFormatDefaults.ImageScale,
            get = { it.imageScale },
            set = { settings, value -> settings.copy(imageScale = value) },
        ),
    )
    addAll(
        readerNullableStringField(
            name = "themeId",
            summary = "Reader theme id, or null for the built-in default.",
            get = { it.themeId },
            set = { settings, value -> settings.copy(themeId = value) },
        ),
    )
    addAll(
        readerNullableStringField(
            name = "textureId",
            summary = "Page texture id, or null for no texture.",
            get = { it.textureId },
            set = { settings, value -> settings.copy(textureId = value) },
        ),
    )
    addAll(
        readerFloatField(
            name = "textureAlpha",
            summary = "Page texture opacity.",
            minimum = 0f,
            maximum = 1f,
            default = 0.55f,
            get = { it.textureAlpha },
            set = { settings, value -> settings.copy(textureAlpha = value) },
        ),
    )
    addAll(
        readerNullableStringField(
            name = "customFontPath",
            summary = "Path of a custom font file, or null for none.",
            get = { it.customFontPath },
            set = { settings, value -> settings.copy(customFontPath = value) },
        ),
    )
    addAll(
        listOf(true, false).flatMap { isEpub ->
            val prefix = if (isEpub) "reader.epub" else "reader.pdf"
            listOf("backgroundColorArgb", "textColorArgb").map { name ->
                val isBackground = name == "backgroundColorArgb"
                AgentSettingField(
                    id = "$prefix.$name",
                    scope = if (isEpub) AgentSettingScope.EPUB_DEFAULTS else AgentSettingScope.PDF_DEFAULTS,
                    kind = AgentSettingKind.LONG,
                    summary = if (isBackground) {
                        "Background colour as a signed ARGB integer, or null for the theme's colour."
                    } else {
                        "Text colour as a signed ARGB integer, or null for the theme's colour."
                    },
                    defaultValue = JsonNull,
                    nullable = true,
                    read = { snapshot ->
                        val settings = if (isEpub) {
                            snapshot.readerDefaultSettings
                        } else {
                            snapshot.pdfReaderDefaultSettings
                        }
                        val argb = if (isBackground) settings.backgroundColorArgb else settings.textColorArgb
                        argb?.let { JsonPrimitive(it) } ?: JsonNull
                    },
                    write = { snapshot, value ->
                        val argb = runCatching { value.jsonPrimitive.longOrNull }.getOrNull()
                        if (isEpub) {
                            snapshot.copy(
                                readerDefaultSettings = if (isBackground) {
                                    snapshot.readerDefaultSettings.copy(backgroundColorArgb = argb)
                                } else {
                                    snapshot.readerDefaultSettings.copy(textColorArgb = argb)
                                },
                            )
                        } else {
                            snapshot.copy(
                                pdfReaderDefaultSettings = if (isBackground) {
                                    snapshot.pdfReaderDefaultSettings.copy(backgroundColorArgb = argb)
                                } else {
                                    snapshot.pdfReaderDefaultSettings.copy(textColorArgb = argb)
                                },
                            )
                        }
                    },
                )
            }
        },
    )
    addAll(
        readerEnumField(
            name = "systemUiMode",
            summary = "When system bars show inside the reader.",
            values = SystemUiMode.entries.map { it.name },
            default = SystemUiMode.DEFAULT.name,
            get = { it.systemUiMode.name },
            set = { settings, value -> settings.copy(systemUiMode = SystemUiMode.valueOf(value)) },
        ),
    )
    addAll(
        readerEnumField(
            name = "pageInfoMode",
            summary = "When the page-info footer shows.",
            values = PageInfoMode.entries.map { it.name },
            default = PageInfoMode.DEFAULT.name,
            get = { it.pageInfoMode.name },
            set = { settings, value -> settings.copy(pageInfoMode = PageInfoMode.valueOf(value)) },
        ),
    )
    addAll(
        readerEnumField(
            name = "pageInfoPosition",
            summary = "Where the page-info footer sits.",
            values = PageInfoPosition.entries.map { it.name },
            default = PageInfoPosition.BOTTOM.name,
            get = { it.pageInfoPosition.name },
            set = { settings, value -> settings.copy(pageInfoPosition = PageInfoPosition.valueOf(value)) },
        ),
    )
    addAll(
        readerEnumField(
            name = "pageSpreadMode",
            summary = "Single page or two-page spread in the PDF viewer.",
            values = ReaderPageSpreadMode.entries.map { it.name },
            default = ReaderPageSpreadMode.SINGLE.name,
            get = { it.pageSpreadMode.name },
            set = { settings, value -> settings.copy(pageSpreadMode = ReaderPageSpreadMode.valueOf(value)) },
        ),
    )
    addAll(
        readerFloatField(
            name = "pageSpreadGutterDp",
            summary = "Gutter between the two pages of a spread, in dp.",
            minimum = 0f,
            maximum = 200f,
            default = 8f,
            get = { it.pageSpreadGutterDp },
            set = { settings, value -> settings.copy(pageSpreadGutterDp = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "rightToLeftPagination",
            summary = "Right-to-left page order.",
            default = false,
            get = { it.rightToLeftPagination },
            set = { settings, value -> settings.copy(rightToLeftPagination = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "tapToNavigateEnabled",
            summary = "Tap zones turn pages.",
            default = true,
            get = { it.tapToNavigateEnabled },
            set = { settings, value -> settings.copy(tapToNavigateEnabled = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "pageTurnAnimationEnabled",
            summary = "Animate page turns.",
            default = false,
            get = { it.pageTurnAnimationEnabled },
            set = { settings, value -> settings.copy(pageTurnAnimationEnabled = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "pdfVerticalPageGapVisible",
            summary = "Show the gap between pages in the vertical PDF reader.",
            default = true,
            get = { it.pdfVerticalPageGapVisible },
            set = { settings, value -> settings.copy(pdfVerticalPageGapVisible = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "pdfPageNumberOverlayVisible",
            summary = "Show the page number overlay in the PDF viewer.",
            default = true,
            get = { it.pdfPageNumberOverlayVisible },
            set = { settings, value -> settings.copy(pdfPageNumberOverlayVisible = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "pdfFirstPageStandaloneInSpread",
            summary = "Show the cover alone before two-page spreads.",
            default = false,
            get = { it.pdfFirstPageStandaloneInSpread },
            set = { settings, value -> settings.copy(pdfFirstPageStandaloneInSpread = value) },
        ),
    )
    addAll(
        readerEnumField(
            name = "pdfReverseColorMode",
            summary = "Colour transform used by the PDF reverse theme.",
            values = PdfReverseColorMode.entries.map { it.name },
            default = PdfReverseColorMode.RGB.name,
            get = { it.pdfReverseColorMode.name },
            set = { settings, value ->
                settings.copy(pdfReverseColorMode = PdfReverseColorMode.valueOf(value))
            },
        ),
    )
    addAll(
        readerBoolField(
            name = "pdfPreserveImageColors",
            summary = "Keep image colours when the PDF is inverted.",
            default = false,
            get = { it.pdfPreserveImageColors },
            set = { settings, value -> settings.copy(pdfPreserveImageColors = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "seamlessChapterNavigation",
            summary = "Continue into the next chapter at the end of one.",
            default = true,
            get = { it.seamlessChapterNavigation },
            set = { settings, value -> settings.copy(seamlessChapterNavigation = value) },
        ),
    )
    addAll(
        readerFloatField(
            name = "chapterTurnDragMultiplier",
            summary = "Drag distance multiplier for a chapter turn.",
            minimum = 0.1f,
            maximum = 10f,
            default = 1.0f,
            get = { it.chapterTurnDragMultiplier },
            set = { settings, value -> settings.copy(chapterTurnDragMultiplier = value) },
        ),
    )
    addAll(
        readerBoolField(
            name = "hideImages",
            summary = "Hide images in the text reader.",
            default = false,
            get = { it.hideImages },
            set = { settings, value -> settings.copy(hideImages = value) },
        ),
    )
}

private fun snapshotField(
    id: String,
    scope: AgentSettingScope,
    kind: AgentSettingKind,
    summary: String,
    defaultValue: JsonElement,
    values: List<String> = emptyList(),
    minimum: Double? = null,
    maximum: Double? = null,
    nullable: Boolean = false,
    read: (SharedLibrarySnapshot) -> JsonElement,
    write: (SharedLibrarySnapshot, JsonElement) -> SharedLibrarySnapshot,
): AgentSettingField = AgentSettingField(
    id = id,
    scope = scope,
    kind = kind,
    summary = summary,
    defaultValue = defaultValue,
    values = values,
    minimum = minimum,
    maximum = maximum,
    nullable = nullable,
    read = read,
    write = write,
)

private fun appFields(): List<AgentSettingField> = listOf(
    snapshotField(
        id = "app.themeMode",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.ENUM,
        summary = "App theme: follow the system, or force light or dark.",
        values = AppThemeMode.entries.map { it.name },
        defaultValue = JsonPrimitive(AppThemeMode.SYSTEM.name),
        read = { snapshot -> JsonPrimitive(snapshot.appThemeMode.name) },
        write = { snapshot, value ->
            snapshot.copy(appThemeMode = AppThemeMode.valueOf(value.requireText()))
        },
    ),
    snapshotField(
        id = "app.contrastOption",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.ENUM,
        summary = "App text contrast.",
        values = AppContrastOption.entries.map { it.name },
        defaultValue = JsonPrimitive(AppContrastOption.STANDARD.name),
        read = { snapshot -> JsonPrimitive(snapshot.appContrastOption.name) },
        write = { snapshot, value ->
            snapshot.copy(appContrastOption = AppContrastOption.valueOf(value.requireText()))
        },
    ),
    snapshotField(
        id = "app.textDimFactorLight",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.FLOAT,
        summary = "Dim factor applied to app text in the light theme.",
        minimum = 0.2,
        maximum = 1.0,
        defaultValue = JsonPrimitive(1.0f),
        read = { snapshot -> JsonPrimitive(snapshot.appTextDimFactorLight) },
        write = { snapshot, value -> snapshot.copy(appTextDimFactorLight = value.asFloat()) },
    ),
    snapshotField(
        id = "app.textDimFactorDark",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.FLOAT,
        summary = "Dim factor applied to app text in the dark theme.",
        minimum = 0.2,
        maximum = 1.0,
        defaultValue = JsonPrimitive(1.0f),
        read = { snapshot -> JsonPrimitive(snapshot.appTextDimFactorDark) },
        write = { snapshot, value -> snapshot.copy(appTextDimFactorDark = value.asFloat()) },
    ),
    snapshotField(
        id = "app.seedColorArgb",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.LONG,
        summary = "Material seed colour as a signed ARGB integer, or null for the default.",
        nullable = true,
        defaultValue = JsonNull,
        read = { snapshot ->
            snapshot.appSeedColor?.toArgb()?.let { JsonPrimitive(it.toLong()) } ?: JsonNull
        },
        write = { snapshot, value ->
            snapshot.copy(
                appSeedColor = runCatching { value.jsonPrimitive.longOrNull }.getOrNull()
                    ?.let { Color(it.toInt()) },
            )
        },
    ),
    snapshotField(
        id = "app.winterThemeEnabled",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Winter home theme: falling snow and frosted book cards on Home.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.appWinterThemeEnabled) },
        write = { snapshot, value ->
            snapshot.copy(appWinterThemeEnabled = value.asBoolean())
        },
    ),
    snapshotField(
        id = "app.fontPreferenceKind",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.ENUM,
        summary = "App text typeface; CUSTOM uses the selected custom font.",
        values = AppFontPreferenceKind.entries.map { it.name },
        defaultValue = JsonPrimitive(AppFontPreferenceKind.SYSTEM.name),
        read = { snapshot -> JsonPrimitive(snapshot.appFontPreference.kind.name) },
        write = { snapshot, value ->
            snapshot.copy(
                appFontPreference = AppFontPreference(
                    kind = AppFontPreferenceKind.valueOf(value.requireText()),
                    customFontId = snapshot.appFontPreference.customFontId,
                ).sanitized(),
            )
        },
    ),
    snapshotField(
        id = "app.languageTag",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.STRING,
        summary = "App language tag, or null to follow the system language.",
        nullable = true,
        defaultValue = JsonNull,
        read = { snapshot -> snapshot.appLanguageTag?.let { JsonPrimitive(it) } ?: JsonNull },
        write = { snapshot, value -> snapshot.copy(appLanguageTag = value.asNullableString()) },
    ),
    snapshotField(
        id = "app.externalFileBehavior",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.ENUM,
        summary = "What happens to a file opened from outside the app.",
        values = listOf("ASK", "KEEP", "DELETE", "TEMPORARY"),
        defaultValue = JsonPrimitive("ASK"),
        read = { snapshot -> JsonPrimitive(snapshot.externalFileBehavior) },
        write = { snapshot, value ->
            snapshot.copy(externalFileBehavior = normalizedExternalFileBehavior(value.requireText()))
        },
    ),
    snapshotField(
        id = "app.hideReaderAi",
        scope = AgentSettingScope.APP,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Hide Reader AI surfaces inside the reader.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.hideReaderAi) },
        write = { snapshot, value -> snapshot.copy(hideReaderAi = value.asBoolean()) },
    ),
)

private fun libraryFields(): List<AgentSettingField> = listOf(
    snapshotField(
        id = "library.sortOrder",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.ENUM,
        summary = "Library and shelf sort order.",
        values = SortOrder.entries.map { it.name },
        defaultValue = JsonPrimitive(SortOrder.RECENT.name),
        read = { snapshot -> JsonPrimitive(snapshot.sortOrder.name) },
        write = { snapshot, value -> snapshot.copy(sortOrder = SortOrder.valueOf(value.requireText())) },
    ),
    snapshotField(
        id = "library.tabsEnabled",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Open books in tabs.",
        defaultValue = JsonPrimitive(true),
        read = { snapshot -> JsonPrimitive(snapshot.isTabsEnabled) },
        write = { snapshot, value -> snapshot.copy(isTabsEnabled = value.asBoolean()) },
    ),
    snapshotField(
        id = "library.folderSyncEnabled",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Keep synced folders mirrored locally.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.isFolderSyncEnabled) },
        write = { snapshot, value -> snapshot.copy(isFolderSyncEnabled = value.asBoolean()) },
    ),
    snapshotField(
        id = "library.strictFileFilter",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Hide files that are not readable books.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.useStrictFileFilter) },
        write = { snapshot, value -> snapshot.copy(useStrictFileFilter = value.asBoolean()) },
    ),
    snapshotField(
        id = "library.pdfFileNameAsDisplayName",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Use the PDF file name instead of embedded metadata as its title.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.usePdfFileNameAsDisplayName) },
        write = { snapshot, value -> snapshot.copy(usePdfFileNameAsDisplayName = value.asBoolean()) },
    ),
    snapshotField(
        id = "library.mainScreenStartPage",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.INT,
        summary = "Startup screen: 0 opens the home tab, 1 the library tab.",
        minimum = 0.0,
        maximum = 1.0,
        defaultValue = JsonPrimitive(0),
        read = { snapshot -> JsonPrimitive(snapshot.mainScreenStartPage) },
        write = { snapshot, value -> snapshot.copy(mainScreenStartPage = value.asInt()) },
    ),
    snapshotField(
        id = "library.libraryScreenStartPage",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.INT,
        summary = "Library sub-tab to start on.",
        minimum = 0.0,
        maximum = 3.0,
        defaultValue = JsonPrimitive(0),
        read = { snapshot -> JsonPrimitive(snapshot.libraryScreenStartPage) },
        write = { snapshot, value -> snapshot.copy(libraryScreenStartPage = value.asInt()) },
    ),
    snapshotField(
        id = "library.filters.fileTypes",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Library file-type filter; an empty array shows every type.",
        defaultValue = JsonArray(emptyList()),
        read = { snapshot ->
            JsonArray(snapshot.libraryFilters.fileTypes.map { JsonPrimitive(it.name) })
        },
        write = { snapshot, value ->
            val types = value.stringElements().mapNotNull { name ->
                runCatching { FileType.valueOf(name) }.getOrNull()
            }.toSet()
            snapshot.copy(libraryFilters = snapshot.libraryFilters.copy(fileTypes = types))
        },
    ),
    snapshotField(
        id = "library.filters.readStatus",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.ENUM,
        summary = "Library read-status filter.",
        values = ReadStatusFilter.entries.map { it.name },
        defaultValue = JsonPrimitive(ReadStatusFilter.ALL.name),
        read = { snapshot -> JsonPrimitive(snapshot.libraryFilters.readStatus.name) },
        write = { snapshot, value ->
            snapshot.copy(
                libraryFilters = snapshot.libraryFilters.copy(
                    readStatus = ReadStatusFilter.valueOf(value.requireText()),
                ),
            )
        },
    ),
    snapshotField(
        id = "library.filters.tagIds",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Library tag filter; an empty array shows every tag.",
        defaultValue = JsonArray(emptyList()),
        read = { snapshot ->
            JsonArray(snapshot.libraryFilters.tagIds.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            snapshot.copy(
                libraryFilters = snapshot.libraryFilters.copy(
                    tagIds = value.stringElements().toSet(),
                ),
            )
        },
    ),
    snapshotField(
        id = "library.filters.sourceFolders",
        scope = AgentSettingScope.LIBRARY,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Library source-folder filter; an empty array shows every folder.",
        defaultValue = JsonArray(emptyList()),
        read = { snapshot ->
            JsonArray(snapshot.libraryFilters.sourceFolders.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            snapshot.copy(
                libraryFilters = snapshot.libraryFilters.copy(
                    sourceFolders = value.stringElements().toSet(),
                ),
            )
        },
    ),
)

private fun toolbarFields(): List<AgentSettingField> = listOf(
    snapshotField(
        id = "reader.toolbar.hiddenTools",
        scope = AgentSettingScope.READER_TOOLBAR,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Reader tool ids hidden from the toolbar.",
        defaultValue = JsonArray(emptyList()),
        read = { snapshot ->
            JsonArray(snapshot.readerToolbarPreferences.hiddenToolIds.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            val known = ReaderTool.entries.mapTo(mutableSetOf()) { it.id }
            val hidden = value.stringElements().filterTo(mutableSetOf()) { it in known }
            snapshot.copy(
                readerToolbarPreferences = snapshot.readerToolbarPreferences
                    .copy(hiddenToolIds = hidden)
                    .sanitized(),
            )
        },
    ),
    snapshotField(
        id = "reader.toolbar.bottomTools",
        scope = AgentSettingScope.READER_TOOLBAR,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Reader tool ids placed in the bottom bar.",
        defaultValue = JsonArray(emptyList()),
        read = { snapshot ->
            JsonArray(snapshot.readerToolbarPreferences.bottomToolIds.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            val known = ReaderTool.entries.mapTo(mutableSetOf()) { it.id }
            val bottom = value.stringElements().filterTo(mutableSetOf()) { it in known }
            snapshot.copy(
                readerToolbarPreferences = snapshot.readerToolbarPreferences
                    .copy(bottomToolIds = bottom)
                    .sanitized(),
            )
        },
    ),
    snapshotField(
        id = "reader.toolbar.order",
        scope = AgentSettingScope.READER_TOOLBAR,
        kind = AgentSettingKind.STRING_LIST,
        summary = "Reader toolbar order, as tool ids.",
        defaultValue = JsonArray(ReaderTool.entries.map { JsonPrimitive(it.id) }),
        read = { snapshot ->
            JsonArray(snapshot.readerToolbarPreferences.toolOrder.map { JsonPrimitive(it.id) })
        },
        write = { snapshot, value ->
            val requested = value.stringElements().mapNotNull { ReaderTool.fromId(it) }
            val ordered = (requested + ReaderTool.entries.toList()).distinct()
            snapshot.copy(
                readerToolbarPreferences = snapshot.readerToolbarPreferences
                    .copy(toolOrder = ordered)
                    .sanitized(),
            )
        },
    ),
)

private fun paletteFields(): List<AgentSettingField> = listOf(
    snapshotField(
        id = "reader.palette.highlightColors",
        scope = AgentSettingScope.READER_PALETTE,
        kind = AgentSettingKind.INT_LIST,
        summary = "Text-highlight palette as signed ARGB integers, in slot order.",
        defaultValue = JsonArray(ReaderHighlightPalette().colors.map { JsonPrimitive(it) }),
        read = { snapshot ->
            JsonArray(snapshot.readerHighlightPalette.colors.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            snapshot.copy(
                readerHighlightPalette = ReaderHighlightPalette(colors = value.intElements()).sanitized(),
            )
        },
    ),
    snapshotField(
        id = "pdf.palette.highlighterColors",
        scope = AgentSettingScope.PDF_PALETTE,
        kind = AgentSettingKind.INT_LIST,
        summary = "PDF highlighter palette as signed ARGB integers, in slot order.",
        defaultValue = JsonArray(SharedPdfHighlighterPalette().colors.map { JsonPrimitive(it) }),
        read = { snapshot ->
            JsonArray(snapshot.pdfHighlighterPalette.colors.map { JsonPrimitive(it) })
        },
        write = { snapshot, value ->
            snapshot.copy(
                pdfHighlighterPalette = SharedPdfHighlighterPalette(
                    colors = value.intElements(),
                ).sanitized(),
            )
        },
    ),
    snapshotField(
        id = "pdf.highlighterSnapEnabled",
        scope = AgentSettingScope.PDF_PALETTE,
        kind = AgentSettingKind.BOOLEAN,
        summary = "Snap PDF highlights to the nearest text.",
        defaultValue = JsonPrimitive(false),
        read = { snapshot -> JsonPrimitive(snapshot.pdfHighlighterSnapEnabled) },
        write = { snapshot, value -> snapshot.copy(pdfHighlighterSnapEnabled = value.asBoolean()) },
    ),
)

private fun JsonElement.asInt(): Int = jsonPrimitive.intOrNull ?: 0
private fun JsonElement.asFloat(): Float = jsonPrimitive.floatOrNull ?: 0f
private fun JsonElement.asBoolean(): Boolean = jsonPrimitive.booleanOrNull ?: false
private fun JsonElement.asNullableInt(): Int? = runCatching { jsonPrimitive.intOrNull }.getOrNull()
private fun JsonElement.asNullableString(): String? {
    if (this is JsonNull) return null
    return runCatching { jsonPrimitive.content }.getOrNull()
}

private fun JsonElement.requireText(): String =
    runCatching { jsonPrimitive.content }.getOrNull()
        ?: throw AgentFailure.invalidArgument("value", "a string")

private fun JsonElement.stringElements(): List<String> {
    val array = this as? JsonArray ?: return emptyList()
    return array.mapNotNull { entry -> runCatching { entry.jsonPrimitive.content }.getOrNull() }
}

private fun JsonElement.intElements(): List<Int> {
    val array = this as? JsonArray ?: return emptyList()
    return array.mapNotNull { entry -> runCatching { entry.jsonPrimitive.intOrNull }.getOrNull() }
}
