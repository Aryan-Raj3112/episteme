/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.paginatedreader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val IMPORTANT_SPECIFICITY_BOOST = 10_000

private object ReaderCssLog {
    fun d(@Suppress("UNUSED_PARAMETER") message: String) = Unit
    fun w(@Suppress("UNUSED_PARAMETER") message: String) = Unit
    fun w(@Suppress("UNUSED_PARAMETER") throwable: Throwable, @Suppress("UNUSED_PARAMETER") message: String) = Unit
    fun e(@Suppress("UNUSED_PARAMETER") throwable: Throwable, @Suppress("UNUSED_PARAMETER") message: String) = Unit
}


private fun Char.isAsciiLetterOrDigit(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

private fun Char.isCssIdentifierChar(): Boolean =
    isAsciiLetterOrDigit() || this == '_' || this == '-'

private fun Color.luminance(): Float {
    if (!this.isSpecified) return 0f
    return (0.299f * red + 0.587f * green + 0.114f * blue)
}

private fun resolveCssRelativePath(cssPath: String, rawSrc: String): String {
    if (rawSrc.startsWith("/") || rawSrc.contains("://")) return rawSrc
    val normalizedBase = cssPath.replace('\\', '/').substringBeforeLast('/', "")
    val parts = ArrayDeque<String>()
    (if (normalizedBase.isBlank()) rawSrc else "$normalizedBase/$rawSrc")
        .replace('\\', '/')
        .split('/')
        .forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(part)
            }
        }
    return parts.joinToString("/")
}

object CssParser {
    private val URL_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { """url\((['"]?)(.*?)\1\)""".toRegex() }
    private val ID_SELECTOR_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("""#[^\s,]+""") }
    private val CLASS_ATTRIBUTE_SELECTOR_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("""\.[^\s,]+|\[[^]]+]|:(?!:)[^\s,]+""") }
    private val TYPE_PSEUDO_ELEMENT_SELECTOR_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("""(?<![.#\[])\b[a-zA-Z-]+|::[a-zA-Z-]+""") }
    private val MIN_WIDTH_QUERY_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("""min-width\s*:\s*([^)]+)""") }
    private val MAX_WIDTH_QUERY_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("""max-width\s*:\s*([^)]+)""") }
    private val TRANSIENT_PSEUDO_CLASSES = setOf("link", "visited", "hover", "active", "focus")
    private val UNSUPPORTED_PSEUDO_ELEMENTS = setOf("first-line", "marker", "selection")
    private data class FontSource(val url: String, val format: String?)

    private fun parseFontSources(srcString: String): List<FontSource> =
        splitCssList(srcString, ',').mapNotNull { part ->
            val trimmedPart = part.trim()
            ReaderCssLog.d("Processing src part: '$trimmedPart'")

            val url = extractCssFunctionValue(trimmedPart, "url") ?: return@mapNotNull null
            val format = extractCssFunctionValue(trimmedPart, "format")?.lowercase() ?: inferFontFormat(url)
            ReaderCssLog.d("Parsed font source. URL: '$url', format: '$format'")

            if (format != null) FontSource(url = url, format = format) else null
        }

    private fun inferFontFormat(url: String): String? {
        if (url.startsWith("data:", ignoreCase = true)) {
            val mediaType = url.substringAfter("data:").substringBefore(';')
            ReaderCssLog.d("Data URI detected. Media type: '$mediaType'")
            return when {
                mediaType.contains("opentype", ignoreCase = true) -> "opentype"
                mediaType.contains("truetype", ignoreCase = true) -> "truetype"
                mediaType.contains("woff2", ignoreCase = true) -> "woff2"
                mediaType.contains("woff", ignoreCase = true) -> "woff"
                else -> {
                    ReaderCssLog.w("Unknown data URI media type: $mediaType")
                    null
                }
            }
        }

        return when {
            url.endsWith(".woff2", ignoreCase = true) -> "woff2"
            url.endsWith(".woff", ignoreCase = true) -> "woff"
            url.endsWith(".otf", ignoreCase = true) -> "opentype"
            url.endsWith(".ttf", ignoreCase = true) -> "truetype"
            else -> {
                ReaderCssLog.w("Could not determine format from URL: $url")
                null
            }
        }
    }

    private fun extractCssFunctionValue(value: String, functionName: String): String? {
        val functionStart = value.indexOfCssFunction(functionName)
        if (functionStart < 0) return null

        var openParen = functionStart + functionName.length
        while (openParen < value.length && value[openParen].isWhitespace()) openParen++
        if (openParen >= value.length || value[openParen] != '(') return null

        val closeParen = findMatchingParen(value, openParen) ?: return null
        return value.substring(openParen + 1, closeParen)
            .trim()
            .stripCssQuotes()
            .takeIf { it.isNotBlank() }
    }

    private fun String.indexOfCssFunction(functionName: String): Int {
        val maxStart = length - functionName.length
        if (maxStart < 0) return -1

        for (index in 0..maxStart) {
            if (!regionMatches(index, functionName, 0, functionName.length, ignoreCase = true)) continue

            var next = index + functionName.length
            while (next < length && this[next].isWhitespace()) next++
            if (next < length && this[next] == '(') return index
        }
        return -1
    }

    private fun findMatchingParen(value: String, openParen: Int): Int? {
        var depth = 0
        var quote: Char? = null
        var escaped = false

        for (index in openParen until value.length) {
            val ch = value[index]
            when {
                escaped -> escaped = false
                ch == '\\' -> escaped = true
                quote != null -> if (ch == quote) quote = null
                ch == '\'' || ch == '"' -> quote = ch
                ch == '(' -> depth++
                ch == ')' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return null
    }

    private fun String.stripCssQuotes(): String {
        if (length < 2) return this
        val first = first()
        val last = last()
        return if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
            substring(1, lastIndex)
        } else {
            this
        }
    }

    // Simple, single-part selector checks for fast categorization without JNI regex matchers.
    private fun isSimpleTagSelector(selector: String): Boolean =
        selector.isNotEmpty() && selector.all { it.isAsciiLetterOrDigit() }

    private fun isSimpleClassSelector(selector: String): Boolean =
        selector.length > 1 && selector[0] == '.' && selector.drop(1).all { it.isCssIdentifierChar() }

    private fun isSimpleIdSelector(selector: String): Boolean =
        selector.length > 1 && selector[0] == '#' && selector.drop(1).all { it.isCssIdentifierChar() }

    private val BORDER_WIDTH_KEYWORDS = mapOf(
        "thin" to 1.dp,
        "medium" to 3.dp,
        "thick" to 5.dp
    )

    fun adaptColorForTheme(
        color: Color,
        isDarkTheme: Boolean,
        isBackground: Boolean,
        themeBackground: Color = Color.Unspecified,
        themeText: Color = Color.Unspecified
    ): Color {
        if (!color.isSpecified) return color
        if (color.alpha < 0.9f && color != Color.Transparent) return color
        if (color == Color.Transparent) return color

        if (!themeBackground.isSpecified || !themeText.isSpecified) {
            val luminance = color.luminance()
            return if (isDarkTheme) {
                if (isBackground) {
                    if (luminance > 0.9) Color.Transparent else color
                } else {
                    if (luminance < 0.2) Color.White.copy(alpha = 0.87f) else color
                }
            } else {
                if (isBackground) {
                    if (luminance < 0.1) Color.Transparent else color
                } else {
                    if (luminance > 0.8) Color.Black.copy(alpha = 0.87f) else color
                }
            }
        }

        val bgLuminance = themeBackground.luminance()
        val colorLuminance = color.luminance()

        val l1 = maxOf(bgLuminance, colorLuminance)
        val l2 = minOf(bgLuminance, colorLuminance)
        val contrast = (l1 + 0.05f) / (l2 + 0.05f)

        if (isBackground) {
            return if (isDarkTheme && colorLuminance > 0.5f) {
                Color.Transparent
            } else if (!isDarkTheme && colorLuminance < 0.2f) {
                Color.Transparent
            } else {
                color
            }
        } else {
            val chroma = maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)
            // Preserve deliberate author colors (rubrics, syntax colors, musical
            // notation, etc.). Replacing saturated colors with the reader text
            // color destroys meaning; neutral near-black/white text is the part
            // that should follow the selected reader theme.
            if (chroma >= 0.2f) return color
            if (contrast >= 4.5f) {
                return color
            }

            return themeText.takeIf { it.isSpecified } ?: color
        }
    }

    private data class CssBlock(val header: String, val body: String, val sourceOrder: Int)
    private data class ParsedSelector(val selector: String, val pseudoElement: String?)

    private fun splitDeclarations(declarations: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var escaped = false
        var parenDepth = 0
        var bracketDepth = 0

        declarations.forEach { ch ->
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' -> {
                    current.append(ch)
                    escaped = true
                }
                quote != null -> {
                    current.append(ch)
                    if (ch == quote) quote = null
                }
                ch == '"' || ch == '\'' -> {
                    current.append(ch)
                    quote = ch
                }
                ch == '(' -> {
                    current.append(ch)
                    parenDepth++
                }
                ch == ')' -> {
                    current.append(ch)
                    parenDepth = (parenDepth - 1).coerceAtLeast(0)
                }
                ch == '[' -> {
                    current.append(ch)
                    bracketDepth++
                }
                ch == ']' -> {
                    current.append(ch)
                    bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                }
                ch == ';' && parenDepth == 0 && bracketDepth == 0 -> {
                    result += current.toString()
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) result += current.toString()
        return result
    }

    private fun stripCssComments(css: String): String {
        val result = StringBuilder(css.length)
        var index = 0
        var quote: Char? = null
        var escaped = false
        while (index < css.length) {
            val ch = css[index]
            if (escaped) {
                result.append(ch)
                escaped = false
                index++
                continue
            }
            if (ch == '\\') {
                result.append(ch)
                escaped = true
                index++
                continue
            }
            if (quote != null) {
                result.append(ch)
                if (ch == quote) quote = null
                index++
                continue
            }
            if (ch == '"' || ch == '\'') {
                quote = ch
                result.append(ch)
                index++
                continue
            }
            if (ch == '/' && index + 1 < css.length && css[index + 1] == '*') {
                index += 2
                while (index + 1 < css.length && !(css[index] == '*' && css[index + 1] == '/')) {
                    index++
                }
                index = (index + 2).coerceAtMost(css.length)
                continue
            }
            result.append(ch)
            index++
        }
        return result.toString()
    }

    private fun parseCssBlocks(
        css: String,
        constraints: Constraints,
        isDarkTheme: Boolean,
        adaptThemeColors: Boolean,
        sourceCounter: IntArray = intArrayOf(0)
    ): Pair<List<CssBlock>, List<String>> {
        val blocks = mutableListOf<CssBlock>()
        val fontFaceBlocks = mutableListOf<String>()
        var index = 0

        fun skipWhitespace() {
            while (index < css.length && css[index].isWhitespace()) index++
        }

        fun findMatchingBrace(openBrace: Int): Int {
            var depth = 1
            var i = openBrace + 1
            var quote: Char? = null
            var escaped = false
            while (i < css.length) {
                val ch = css[i]
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    quote != null -> if (ch == quote) quote = null
                    ch == '"' || ch == '\'' -> quote = ch
                    ch == '{' -> depth++
                    ch == '}' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
                i++
            }
            return css.lastIndex
        }

        while (index < css.length) {
            skipWhitespace()
            if (index >= css.length) break
            val headerStart = index
            var quote: Char? = null
            var escaped = false
            var parenDepth = 0
            var bracketDepth = 0
            while (index < css.length) {
                val ch = css[index]
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    quote != null -> if (ch == quote) quote = null
                    ch == '"' || ch == '\'' -> quote = ch
                    ch == '(' -> parenDepth++
                    ch == ')' -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
                    ch == '[' -> bracketDepth++
                    ch == ']' -> bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                    ch == ';' && parenDepth == 0 && bracketDepth == 0 -> {
                        index++
                        break
                    }
                    ch == '{' && parenDepth == 0 && bracketDepth == 0 -> break
                }
                index++
            }
            if (index >= css.length || css[index] != '{') continue

            val header = css.substring(headerStart, index).trim()
            val close = findMatchingBrace(index)
            val body = css.substring(index + 1, close.coerceAtMost(css.length))
            index = close + 1

            when {
                header.startsWith("@media", ignoreCase = true) -> {
                    if (mediaQueryApplies(header, constraints, isDarkTheme, adaptThemeColors)) {
                        val nested = parseCssBlocks(body, constraints, isDarkTheme, adaptThemeColors, sourceCounter)
                        blocks += nested.first
                        fontFaceBlocks += nested.second
                    }
                }
                header.startsWith("@supports", ignoreCase = true) -> {
                    val nested = parseCssBlocks(body, constraints, isDarkTheme, adaptThemeColors, sourceCounter)
                    blocks += nested.first
                    fontFaceBlocks += nested.second
                }
                header.startsWith("@font-face", ignoreCase = true) -> fontFaceBlocks += body
                header.startsWith("@") -> Unit
                header.isNotBlank() -> blocks += CssBlock(header, body, sourceCounter[0]++)
            }
        }

        return blocks to fontFaceBlocks
    }

    private fun mediaQueryApplies(
        header: String,
        constraints: Constraints,
        isDarkTheme: Boolean,
        adaptThemeColors: Boolean
    ): Boolean {
        val query = header.removePrefix("@media").trim().lowercase()
        if (query.isBlank() || query == "all" || query == "screen") return true
        if (query.contains("print")) return false
        if (query.contains("prefers-color-scheme")) {
            val wantsDark = query.contains("prefers-color-scheme") && query.contains("dark")
            val wantsLight = query.contains("prefers-color-scheme") && query.contains("light")
            if (!adaptThemeColors) return !wantsDark
            if (wantsDark && !isDarkTheme) return false
            if (wantsLight && isDarkTheme) return false
        }
        MIN_WIDTH_QUERY_REGEX.findAll(query).forEach { match ->
            val minWidth = parseCssDimension(match.groupValues[1], 16f, 1f, constraints.maxWidth)
            if (minWidth.isSpecified && minWidth.value > constraints.maxWidth) return false
        }
        MAX_WIDTH_QUERY_REGEX.findAll(query).forEach { match ->
            val maxWidth = parseCssDimension(match.groupValues[1], 16f, 1f, constraints.maxWidth)
            if (maxWidth.isSpecified && maxWidth.value < constraints.maxWidth) return false
        }
        return true
    }

    private fun splitCssList(value: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var escaped = false
        var parenDepth = 0
        var bracketDepth = 0
        value.forEach { ch ->
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' -> {
                    current.append(ch)
                    escaped = true
                }
                quote != null -> {
                    current.append(ch)
                    if (ch == quote) quote = null
                }
                ch == '"' || ch == '\'' -> {
                    current.append(ch)
                    quote = ch
                }
                ch == '(' -> {
                    current.append(ch)
                    parenDepth++
                }
                ch == ')' -> {
                    current.append(ch)
                    parenDepth = (parenDepth - 1).coerceAtLeast(0)
                }
                ch == '[' -> {
                    current.append(ch)
                    bracketDepth++
                }
                ch == ']' -> {
                    current.append(ch)
                    bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                }
                ch == delimiter && parenDepth == 0 && bracketDepth == 0 -> {
                    result += current.toString()
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) result += current.toString()
        return result
    }

    private fun splitDeclarationNameAndValue(declaration: String): Pair<String, String>? {
        var quote: Char? = null
        var escaped = false
        var parenDepth = 0
        var bracketDepth = 0

        declaration.forEachIndexed { index, ch ->
            when {
                escaped -> escaped = false
                ch == '\\' -> escaped = true
                quote != null -> if (ch == quote) quote = null
                ch == '"' || ch == '\'' -> quote = ch
                ch == '(' -> parenDepth++
                ch == ')' -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
                ch == '[' -> bracketDepth++
                ch == ']' -> bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                ch == ':' && parenDepth == 0 && bracketDepth == 0 -> {
                    val name = declaration.substring(0, index).trim()
                    val value = declaration.substring(index + 1).trim()
                    if (name.isBlank()) return null
                    return name to value
                }
            }
        }

        return null
    }

    private fun splitCssTokens(value: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var escaped = false
        var parenDepth = 0
        value.forEach { ch ->
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' -> {
                    current.append(ch)
                    escaped = true
                }
                quote != null -> {
                    current.append(ch)
                    if (ch == quote) quote = null
                }
                ch == '"' || ch == '\'' -> {
                    current.append(ch)
                    quote = ch
                }
                ch == '(' -> {
                    current.append(ch)
                    parenDepth++
                }
                ch == ')' -> {
                    current.append(ch)
                    parenDepth = (parenDepth - 1).coerceAtLeast(0)
                }
                ch.isWhitespace() && parenDepth == 0 -> {
                    if (current.isNotBlank()) {
                        result += current.toString()
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) result += current.toString()
        return result
    }

    private fun parseSelector(selector: String): ParsedSelector {
        var pseudoElement: String? = null
        val sanitized = buildString(selector.length) {
            var index = 0
            while (index < selector.length) {
                val ch = selector[index]
                if (ch != ':') {
                    append(ch)
                    index++
                    continue
                }

                val hasDoubleColon = index + 1 < selector.length && selector[index + 1] == ':'
                val nameStart = index + if (hasDoubleColon) 2 else 1
                var nameEnd = nameStart
                while (nameEnd < selector.length) {
                    val nameChar = selector[nameEnd]
                    if (!nameChar.isLetter() && nameChar != '-') break
                    nameEnd++
                }

                if (nameEnd == nameStart) {
                    append(ch)
                    index++
                    continue
                }

                val name = selector.substring(nameStart, nameEnd).lowercase()
                when {
                    name == "before" || name == "after" || name == "first-letter" -> {
                        if (pseudoElement == null) pseudoElement = name
                        index = nameEnd
                    }
                    !hasDoubleColon && name in TRANSIENT_PSEUDO_CLASSES -> index = nameEnd
                    name in UNSUPPORTED_PSEUDO_ELEMENTS -> index = nameEnd
                    !hasDoubleColon && name == "root" -> {
                        append("html")
                        index = nameEnd
                    }
                    else -> {
                        append(ch)
                        index++
                    }
                }
            }
        }.trim()
        return ParsedSelector(sanitized, pseudoElement)
    }

    private fun calculateSpecificity(selector: String): Int {
        val ids = ID_SELECTOR_REGEX.findAll(selector).count()
        val classesAndAttributes = CLASS_ATTRIBUTE_SELECTOR_REGEX.findAll(selector).count()
        val elementsAndPseudos = TYPE_PSEUDO_ELEMENT_SELECTOR_REGEX.findAll(selector).count()
        val specificity = ids * 100 + classesAndAttributes * 10 + elementsAndPseudos
        return specificity
    }

    fun parse(
        cssContent: String,
        cssPath: String?,
        baseFontSizeSp: Float,
        density: Float,
        constraints: Constraints,
        isDarkTheme: Boolean,
        themeBackgroundColor: Color = Color.Unspecified,
        themeTextColor: Color = Color.Unspecified,
        adaptThemeColors: Boolean = true
    ): OptimizedCssParseResult {
        val byTag = mutableMapOf<String, MutableList<CssRule>>()
        val byClass = mutableMapOf<String, MutableList<CssRule>>()
        val byId = mutableMapOf<String, MutableList<CssRule>>()
        val otherComplex = mutableListOf<CssRule>()
        val fontFaces = mutableListOf<FontFaceInfo>()

        val cleanedCss = stripCssComments(cssContent)
        val (styleBlocks, fontFaceBlocks) = parseCssBlocks(
            css = cleanedCss,
            constraints = constraints,
            isDarkTheme = isDarkTheme,
            adaptThemeColors = adaptThemeColors
        )
        fontFaceBlocks.forEach { properties ->
            parseFontFace(properties, cssPath)?.let { fontFaces.add(it) }
        }

        val rootCustomProperties = styleBlocks
            .filter { block ->
                splitCssList(block.header, ',').any { selector ->
                    val normalized = selector.trim().lowercase()
                    normalized == ":root" || normalized == "html" || normalized == "body"
                }
            }
            .fold(emptyMap<String, String>()) { acc, block -> acc + extractCustomProperties(block.body, acc) }

        val allRules = mutableListOf<CssRule>()
        styleBlocks.forEach { block ->
            val selectorGroup = block.header.trim()
            val propertiesGroup = block.body.trim()
            val selectors = splitCssList(selectorGroup, ',').map { it.trim() }

            for (originalSelector in selectors) {
                if (originalSelector.isBlank()) {
                    continue
                }
                val parsedSelector = parseSelector(originalSelector)
                val sanitizedSelector = parsedSelector.selector
                if (sanitizedSelector.isBlank()) {
                    continue
                }
                val specificity = calculateSpecificity(originalSelector)
                val normalStyle = parseProperties(
                    properties = propertiesGroup,
                    baseFontSizeSp = baseFontSizeSp,
                    density = density,
                    constraints = constraints,
                    onlyImportant = false,
                    isDarkTheme = isDarkTheme,
                    themeBackgroundColor = themeBackgroundColor,
                    themeTextColor = themeTextColor,
                    adaptThemeColors = adaptThemeColors,
                    inheritedCustomProperties = rootCustomProperties
                )
                val importantStyle = parseProperties(
                    properties = propertiesGroup,
                    baseFontSizeSp = baseFontSizeSp,
                    density = density,
                    constraints = constraints,
                    onlyImportant = true,
                    isDarkTheme = isDarkTheme,
                    themeBackgroundColor = themeBackgroundColor,
                    themeTextColor = themeTextColor,
                    adaptThemeColors = adaptThemeColors,
                    inheritedCustomProperties = rootCustomProperties
                )

                fun addRule(style: CssStyle, spec: Int) {
                    if (style == CssStyle()) return
                    val rule = CssRule(
                        selector = CssSelector(sanitizedSelector, spec),
                        style = style,
                        pseudoElement = parsedSelector.pseudoElement,
                        sourceOrder = block.sourceOrder
                    )
                    allRules += rule
                    when {
                        parsedSelector.pseudoElement == null && isSimpleIdSelector(sanitizedSelector) ->
                            byId.getOrPut(sanitizedSelector.substring(1)) { mutableListOf() }.add(rule)
                        parsedSelector.pseudoElement == null && isSimpleClassSelector(sanitizedSelector) ->
                            byClass.getOrPut(sanitizedSelector.substring(1)) { mutableListOf() }.add(rule)
                        parsedSelector.pseudoElement == null && isSimpleTagSelector(sanitizedSelector) ->
                            byTag.getOrPut(sanitizedSelector) { mutableListOf() }.add(rule)
                        else -> otherComplex.add(rule)
                    }
                }

                addRule(normalStyle, specificity)
                addRule(importantStyle, specificity + IMPORTANT_SPECIFICITY_BOOST)
            }
        }
        val optimizedRules = OptimizedCssRules(byTag, byClass, byId, otherComplex, allRules)
        return OptimizedCssParseResult(optimizedRules, fontFaces)
    }

    fun parseFontFaces(
        cssContent: String,
        cssPath: String?,
        constraints: Constraints,
        isDarkTheme: Boolean,
        adaptThemeColors: Boolean = true
    ): List<FontFaceInfo> {
        val cleanedCss = stripCssComments(cssContent)
        val (_, fontFaceBlocks) = parseCssBlocks(
            css = cleanedCss,
            constraints = constraints,
            isDarkTheme = isDarkTheme,
            adaptThemeColors = adaptThemeColors
        )
        return fontFaceBlocks.mapNotNull { properties -> parseFontFace(properties, cssPath) }
    }

    private fun parseFontFace(properties: String, cssPath: String?): FontFaceInfo? {
        val propsMap = splitDeclarations(properties)
            .map { it.trim().split(':', limit = 2).map { part -> part.trim() } }
            .filter { it.size == 2 && it[0].isNotBlank() }
            .associate { it[0].lowercase() to it[1] }

        val fontFamily = propsMap["font-family"]?.removeSurrounding("\"")?.removeSurrounding("'")?.lowercase()
        val srcString = propsMap["src"]
        ReaderCssLog.d("Parsing font-face for family: $fontFamily. Raw src string: $srcString")

        if (fontFamily == null || srcString == null) {
            ReaderCssLog.w("Incomplete @font-face rule: missing font-family or src.")
            return null
        }

        val sources = parseFontSources(srcString)

        if (sources.isEmpty()) {
            ReaderCssLog.w("Could not parse any valid source from @font-face src: $srcString")
            return null
        }

        val preferredSource = sources.minByOrNull {
            when (it.format) {
                "opentype", "otf" -> 1
                "truetype", "ttf" -> 2
                "woff2" -> 3
                "woff" -> 4
                else -> 5
            }
        }!!

        val rawSrc = preferredSource.url
        ReaderCssLog.d("Selected font source for '$fontFamily': '${preferredSource.url}' with format '${preferredSource.format}'")

        val finalSrc = if (cssPath != null && !rawSrc.startsWith("data:")) {
            try {
                resolveCssRelativePath(cssPath, rawSrc)
            } catch (e: Exception) {
                ReaderCssLog.e(e, "Could not resolve font path for src '$rawSrc' in css '$cssPath'")
                rawSrc
            }
        } else {
            rawSrc
        }
        val fontWeight = when (propsMap["font-weight"]) {
            "bold" -> FontWeight.Bold
            "700" -> FontWeight.Bold
            "600" -> FontWeight.SemiBold
            "500" -> FontWeight.Medium
            "300" -> FontWeight.Light
            "200" -> FontWeight.ExtraLight
            "100" -> FontWeight.Thin
            else -> FontWeight.Normal
        }

        val fontStyle = when (propsMap["font-style"]) {
            "italic", "oblique" -> FontStyle.Italic
            else -> FontStyle.Normal
        }

        return FontFaceInfo(fontFamily, finalSrc, fontWeight, fontStyle)
    }

    internal fun parseProperties(
        properties: String,
        baseFontSizeSp: Float,
        density: Float,
        constraints: Constraints,
        onlyImportant: Boolean,
        isDarkTheme: Boolean,
        themeBackgroundColor: Color = Color.Unspecified,
        themeTextColor: Color = Color.Unspecified,
        adaptThemeColors: Boolean = true,
        inheritedCustomProperties: Map<String, String> = emptyMap()
    ): CssStyle {
        val localCustomProperties = if (!onlyImportant) extractCustomProperties(properties, inheritedCustomProperties) else emptyMap()
        val customProperties = inheritedCustomProperties + localCustomProperties
        var hasApplicableDeclaration = false
        var spanStyle = SpanStyle()
        var paragraphStyle = ParagraphStyle()
        var padding = BoxBorders()
        var width: Dp = Dp.Unspecified
        var maxWidth: Dp = Dp.Unspecified
        var height: Dp = Dp.Unspecified
        var minWidth: Dp = Dp.Unspecified
        var minHeight: Dp = Dp.Unspecified
        var maxHeight: Dp = Dp.Unspecified
        var backgroundColor: Color = Color.Unspecified

        var maxBorderWidthFound: Dp = 0.dp
        var finalBorderColor: Color? = null
        var finalBorderStyle: String? = null

        var fontFamilies: List<String> = emptyList()
        var fontSize: TextUnit = TextUnit.Unspecified
        var pageBreakInsideAvoid = false
        var listStyleType: String? = null
        var listStyleImage: String? = null
        var display: String? = null
        val containerWidthPx = constraints.maxWidth
        var pageBreakAfterAvoid = false
        var textTransform: String? = null
        var boxSizing: String? = null
        var float: String? = null
        var clear: String? = null
        var content: String? = null
        var position: String? = null
        var left: Dp = Dp.Unspecified
        var top: Dp = Dp.Unspecified
        var right: Dp = Dp.Unspecified
        var bottom: Dp = Dp.Unspecified
        var flexDirection: String? = null
        var justifyContent: String? = null
        var alignItems: String? = null
        var alignSelf: String? = null
        var gap: Dp = Dp.Unspecified
        var rowGap: Dp = Dp.Unspecified
        var columnGap: Dp = Dp.Unspecified
        var filter: String? = null
        var borderCollapse: String? = null
        var borderSpacing: Dp = 0.dp
        var borderRadius: Dp = 0.dp
        var overflow: String? = null
        var breakBefore: String? = null
        var breakAfter: String? = null
        var breakInside: String? = null
        var widows: Int = 2
        var orphans: Int = 2
        var visibility: String? = null
        var objectFit: String? = null
        var objectPosition: String? = null
        var backgroundImage: String? = null
        var whiteSpace: String? = null
        var verticalAlign: String? = null
        var writingMode: String? = null
        var textCombine: String? = null
        var wordBreak: String? = null
        var hyphens: String? = null
        var fontVariantNumeric: String? = null
        var textEmphasisStyleString: String? = null
        var textEmphasisColor: Color? = null
        var textEmphasisPositionString: String? = null
        var marginTopStr: String? = null
        var marginRightStr: String? = null
        var marginBottomStr: String? = null
        var marginLeftStr: String? = null

        // Resets and CSS-wide keywords cannot be folded into the values above:
        // a literal 0 is also the "unspecified" marker, and a keyword only has
        // meaning once the parent element's style is known.
        var explicitZero = 0L
        var cascadeDeclarations: MutableMap<String, String?>? = null

        var wordSpacing: TextUnit = TextUnit.Unspecified
        var textDecorationStyle: String? = null
        var textDecorationColor: Color = Color.Unspecified
        var textUnderlineOffset: Dp = Dp.Unspecified

        var borderTopWidth: Dp? = null
        var borderRightWidth: Dp? = null
        var borderBottomWidth: Dp? = null
        var borderLeftWidth: Dp? = null

        var borderTopStyle: String? = null
        var borderRightStyle: String? = null
        var borderBottomStyle: String? = null
        var borderLeftStyle: String? = null

        var borderTopColor: Color? = null
        var borderRightColor: Color? = null
        var borderBottomColor: Color? = null
        var borderLeftColor: Color? = null

        var borderTopLeftRadius: Dp = 0.dp
        var borderTopRightRadius: Dp = 0.dp
        var borderBottomRightRadius: Dp = 0.dp
        var borderBottomLeftRadius: Dp = 0.dp

        fun maybeAdaptColor(color: Color, isBackground: Boolean): Color {
            return if (adaptThemeColors) {
                this@CssParser.adaptColorForTheme(color, isDarkTheme, isBackground, themeBackgroundColor, themeTextColor)
            } else {
                color
            }
        }

        splitDeclarations(properties).filter { it.isNotBlank() }.forEach { prop ->
            val parts = splitDeclarationNameAndValue(prop)
            if (parts != null) {
                val key = parts.first.lowercase()
                val valueWithImportant = parts.second
                val isImportant = valueWithImportant.contains("!important", ignoreCase = true)
                if (key.startsWith("--")) {
                    return@forEach
                }

                if (isImportant != onlyImportant) {
                    return@forEach
                }
                hasApplicableDeclaration = true
                val rawValue = if (isImportant) {
                    valueWithImportant.replace(Regex("\\s*!important", RegexOption.IGNORE_CASE), "").trim()
                } else {
                    valueWithImportant.trim()
                }
                val value = resolveCssVariables(rawValue, customProperties)
                val valueLower = value.trim().lowercase()

                // Record keyword/ordinary declarations for the properties the
                // resolver understands, then skip parsing: `inherit` is not a
                // length and must not be read as 0.
                val wideKeyword = CssWideKeywords.keywordOrNull(valueLower)
                val propertyKey = if (key == "-webkit-text-fill-color") "color" else key
                if (propertyKey in CssWideKeywords.properties) {
                    (cascadeDeclarations ?: linkedMapOf<String, String?>().also {
                        cascadeDeclarations = it
                    })[propertyKey] = wideKeyword
                }
                if (wideKeyword != null) {
                    return@forEach
                }
                // A later declaration replaces the reset state of an earlier one
                // for the same property group (`padding: 0; padding: 5px` is not
                // a reset), so the bits are cleared before the new ones are set.
                val resetGroup = resetGroupMask(key)
                if (resetGroup != 0L) {
                    explicitZero = (explicitZero and resetGroup.inv()) or explicitResetBits(
                        key = key,
                        value = value,
                        baseFontSizeSp = baseFontSizeSp,
                        density = density,
                        containerWidthPx = containerWidthPx
                    )
                }

                fun updateUnifiedBorder(
                    widthStr: String?,
                    colorStr: String?,
                    styleStr: String?
                ) {
                    val parsedWidth = widthStr?.let { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) } ?: 0.dp
                    val parsedColor = colorStr?.let { parseColor(it, spanStyle.color) }?.let { maybeAdaptColor(it, isBackground = false) }

                    val isExplicitWidth = widthStr != null

                    if (parsedWidth > maxBorderWidthFound) {
                        maxBorderWidthFound = parsedWidth
                        if (parsedColor != null) finalBorderColor = parsedColor
                        if (styleStr != null) finalBorderStyle = styleStr
                    } else if (parsedWidth == maxBorderWidthFound && maxBorderWidthFound > 0.dp) {
                        if (parsedColor != null) finalBorderColor = parsedColor
                        if (styleStr != null) finalBorderStyle = styleStr
                    } else if (!isExplicitWidth) {
                        if (parsedColor != null) finalBorderColor = parsedColor
                        if (styleStr != null) finalBorderStyle = styleStr
                    }
                }

                when (key) {
                    "font-family" -> {
                        fontFamilies = splitCssList(value, ',')
                            .map { it.trim().removeSurrounding("\"").removeSurrounding("'").lowercase() }
                    }
                    "font-size" -> {
                        val trimmedValue = value.trim().lowercase()
                        fontSize = if (trimmedValue.endsWith("%")) {
                            val percentage = trimmedValue.removeSuffix("%").toFloatOrNull()
                            if (percentage != null) {
                                (percentage / 100f).em
                            } else {
                                TextUnit.Unspecified
                            }
                        } else {
                            parseCssDimensionToTextUnit(value, containerWidthPx, density, baseFontSizeSp)
                        }
                    }
                    "font-weight" -> {
                        spanStyle = spanStyle.copy(fontWeight = when (valueLower) {
                            "bold" -> FontWeight.Bold
                            "700" -> FontWeight.Bold
                            "600" -> FontWeight.SemiBold
                            "500" -> FontWeight.Medium
                            "300" -> FontWeight.Light
                            "200" -> FontWeight.ExtraLight
                            "100" -> FontWeight.Thin
                            "normal" -> FontWeight.Normal
                            "400" -> FontWeight.Normal
                            else -> valueLower.toIntOrNull()?.let { FontWeight(it) } ?: spanStyle.fontWeight
                        })
                    }
                    "font-style" -> {
                        if (valueLower == "italic" || valueLower == "oblique") spanStyle = spanStyle.copy(fontStyle = FontStyle.Italic)
                        else if (valueLower == "normal") spanStyle = spanStyle.copy(fontStyle = FontStyle.Normal)
                    }
                    // `-webkit-text-fill-color` is the same channel in this engine
                    // (it is what many styled books use instead of `color`).
                    "color", "-webkit-text-fill-color" -> {
                        parseColor(value, spanStyle.color)?.let {
                            spanStyle = spanStyle.copy(color = maybeAdaptColor(it, isBackground = false))
                        }
                    }
                    "text-align" -> {
                        val align = when (valueLower) {
                            "center" -> TextAlign.Center
                            "right", "end" -> TextAlign.End
                            "justify" -> TextAlign.Justify
                            "left", "start" -> TextAlign.Start
                            else -> TextAlign.Start
                        }
                        paragraphStyle = paragraphStyle.copy(textAlign = align)
                    }
                    "line-height" -> {
                        val trimmedValue = value.trim()
                        val lineHeight = when {
                            trimmedValue.endsWith("%") -> {
                                val percentage = trimmedValue.removeSuffix("%").toFloatOrNull()
                                if (percentage != null) {
                                    (percentage / 100f).em
                                } else {
                                    TextUnit.Unspecified
                                }
                            }
                            trimmedValue.toFloatOrNull() != null && trimmedValue.none { it.isLetter() } -> {
                                trimmedValue.toFloatOrNull()?.em ?: TextUnit.Unspecified
                            }
                            else -> parseCssDimensionToTextUnit(trimmedValue, containerWidthPx, density)
                        }
                        // CSS only allows non-negative line-heights. Broken books still ship
                        // `line-height: -5`, and Compose rejects the resulting ParagraphStyle
                        // ("lineHeight can't be negative") during composition. Treat the
                        // declaration like any other invalid value: ignore it and keep the
                        // inherited line height.
                        if (lineHeight.isSpecified && lineHeight.value >= 0f) {
                            paragraphStyle = paragraphStyle.copy(lineHeight = lineHeight)
                        }
                    }
                    "text-indent" -> {
                        val tokens = value.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
                        val isHanging = "hanging" in tokens
                        val lengthToken = tokens.firstOrNull { it != "hanging" && it != "each-line" }
                        // A percentage indent is a share of the containing block's width,
                        // not of the font size: InDesign exports `text-indent: 5.3%`, and
                        // resolving that against the font gave a sub-pixel indent that
                        // vanished. `em` stays font-relative either way.
                        val indentValue = lengthToken
                            ?.let { parseCssDimensionToTextUnit(it, containerWidthPx, density) }
                            ?: TextUnit.Unspecified
                        if (indentValue != TextUnit.Unspecified) {
                            paragraphStyle = paragraphStyle.copy(
                                textIndent = if (isHanging) {
                                    TextIndent(firstLine = 0f.sp, restLine = indentValue)
                                } else {
                                    TextIndent(firstLine = indentValue, restLine = 0f.sp)
                                }
                            )
                        }
                    }
                    "text-decoration" -> {
                        val parts = splitCssTokens(valueLower)
                        val decos = mutableListOf<TextDecoration>()

                        if (parts.contains("underline")) decos.add(TextDecoration.Underline)
                        if (parts.contains("line-through")) decos.add(TextDecoration.LineThrough)

                        if (parts.contains("none")) {
                            spanStyle = spanStyle.copy(textDecoration = TextDecoration.None)
                        } else if (decos.isNotEmpty()) {
                            spanStyle = spanStyle.copy(textDecoration = TextDecoration.combine(decos))
                        }

                        val styles = listOf("solid", "double", "dotted", "dashed", "wavy")
                        parts.firstOrNull { it in styles }?.let { textDecorationStyle = it }
                        parts.firstNotNullOfOrNull { parseColor(it, spanStyle.color) }?.let { color ->
                            textDecorationColor = maybeAdaptColor(color, isBackground = false)
                        }
                    }
                    "word-spacing" -> {
                        val trimmedValue = value.trim()
                        wordSpacing = if (trimmedValue.lowercase() == "normal") {
                            TextUnit.Unspecified
                        } else {
                            parseCssDimensionToTextUnit(value, containerWidthPx, density)
                        }
                    }
                    "text-decoration-style" -> {
                        textDecorationStyle = valueLower
                    }
                    "text-decoration-color" -> {
                        parseColor(value, spanStyle.color)?.let {
                            textDecorationColor = maybeAdaptColor(it, isBackground = false)
                        }
                    }
                    "text-underline-offset" -> {
                        textUnderlineOffset = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    }
                    "letter-spacing" -> {
                        val letterSpacing = parseCssDimensionToTextUnit(value, containerWidthPx, density)
                        if (letterSpacing != TextUnit.Unspecified) {
                            spanStyle = spanStyle.copy(letterSpacing = letterSpacing)
                        }
                    }
                    "text-transform" -> {
                        textTransform = when (valueLower) {
                            "uppercase", "lowercase", "capitalize", "none" -> valueLower
                            else -> null
                        }
                    }
                    "font-variant" -> {
                        if (value.contains("small-caps")) {
                            spanStyle = spanStyle.copy(fontFeatureSettings = "\"smcp\" on")
                        }
                    }
                    "font-feature-settings", "-webkit-font-feature-settings" -> {
                        if (valueLower != "normal" && value.isNotBlank()) {
                            spanStyle = spanStyle.copy(fontFeatureSettings = value)
                        }
                    }
                    "margin" -> {
                        val marginParts = splitCssTokens(value)
                        when (marginParts.size) {
                            1 -> {
                                marginTopStr = marginParts[0]; marginRightStr = marginParts[0]; marginBottomStr = marginParts[0]; marginLeftStr = marginParts[0]
                            }
                            2 -> {
                                marginTopStr = marginParts[0]; marginBottomStr = marginParts[0]
                                marginRightStr = marginParts[1]; marginLeftStr = marginParts[1]
                            }
                            3 -> {
                                marginTopStr = marginParts[0]
                                marginRightStr = marginParts[1]; marginLeftStr = marginParts[1]
                                marginBottomStr = marginParts[2]
                            }
                            4 -> {
                                marginTopStr = marginParts[0]; marginRightStr = marginParts[1]; marginBottomStr = marginParts[2]; marginLeftStr = marginParts[3]
                            }
                        }
                    }
                    "margin-top" -> marginTopStr = value
                    "margin-bottom" -> marginBottomStr = value
                    "margin-left" -> marginLeftStr = value
                    "margin-right" -> marginRightStr = value

                    "padding" -> padding = parseBoxBorders(value, baseFontSizeSp, density, containerWidthPx)
                    "padding-top" -> padding = padding.copy(top = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx))
                    "padding-bottom" -> padding = padding.copy(bottom = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx))
                    "padding-left" -> padding = padding.copy(left = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx))
                    "padding-right" -> padding = padding.copy(right = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx))

                    "width" -> width = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)
                    "max-width" -> maxWidth = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)
                    "height" -> height = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)
                    "min-width" -> minWidth = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)
                    "min-height" -> minHeight = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)
                    "max-height" -> maxHeight = parseCssDimension(value, baseFontSizeSp, density, containerWidthPx)

                    "background-color" -> {
                        val originalColor = parseColor(value, spanStyle.color) ?: Color.Unspecified
                        backgroundColor = maybeAdaptColor(originalColor, isBackground = true)
                    }
                    "background-image" -> backgroundImage = value.takeIf { valueLower != "none" }
                    "background" -> {
                        URL_REGEX.find(value)?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() }?.let {
                            backgroundImage = it
                        }
                        splitCssTokens(value).firstNotNullOfOrNull { token ->
                            parseColor(token, spanStyle.color)
                        }?.let { color ->
                            backgroundColor = maybeAdaptColor(color, isBackground = true)
                        }
                    }

                    // Border Properties
                    "border-width" -> {
                        val widths = parseShorthand4(value, baseFontSizeSp, density, containerWidthPx)
                        borderTopWidth = widths[0]; borderRightWidth = widths[1]; borderBottomWidth = widths[2]; borderLeftWidth = widths[3]
                    }
                    "border-style" -> {
                        val styles = parseShorthand4Strings(value)
                        borderTopStyle = styles[0]; borderRightStyle = styles[1]; borderBottomStyle = styles[2]; borderLeftStyle = styles[3]
                    }
                    "border-color" -> {
                        val colors = parseShorthand4Colors(value)
                        borderTopColor = colors[0]; borderRightColor = colors[1]; borderBottomColor = colors[2]; borderLeftColor = colors[3]
                    }

                    "border-top-width" -> borderTopWidth = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-right-width" -> borderRightWidth = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-bottom-width" -> borderBottomWidth = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-left-width" -> borderLeftWidth = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)

                    "border-top-style" -> borderTopStyle = valueLower
                    "border-right-style" -> borderRightStyle = valueLower
                    "border-bottom-style" -> borderBottomStyle = valueLower
                    "border-left-style" -> borderLeftStyle = valueLower

                    "border-top-color" -> borderTopColor = parseColor(value, spanStyle.color)
                    "border-right-color" -> borderRightColor = parseColor(value, spanStyle.color)
                    "border-bottom-color" -> borderBottomColor = parseColor(value, spanStyle.color)
                    "border-left-color" -> borderLeftColor = parseColor(value, spanStyle.color)

                    "border-top" -> {
                        val (w, s, c) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
                        if (w != null) borderTopWidth = w
                        if (s != null) borderTopStyle = s
                        if (c != null) borderTopColor = c
                    }
                    "border-right" -> {
                        val (w, s, c) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
                        if (w != null) borderRightWidth = w
                        if (s != null) borderRightStyle = s
                        if (c != null) borderRightColor = c
                    }
                    "border-bottom" -> {
                        val (w, s, c) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
                        if (w != null) borderBottomWidth = w
                        if (s != null) borderBottomStyle = s
                        if (c != null) borderBottomColor = c
                    }
                    "border-left" -> {
                        val (w, s, c) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
                        if (w != null) borderLeftWidth = w
                        if (s != null) borderLeftStyle = s
                        if (c != null) borderLeftColor = c
                    }

                    "border" -> {
                        val (w, s, c) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
                        if (w != null) { borderTopWidth = w; borderRightWidth = w; borderBottomWidth = w; borderLeftWidth = w }
                        if (s != null) { borderTopStyle = s; borderRightStyle = s; borderBottomStyle = s; borderLeftStyle = s }
                        if (c != null) { borderTopColor = c; borderRightColor = c; borderBottomColor = c; borderLeftColor = c }
                    }

                    "border-radius" -> {
                        val radii = parseShorthand4(value, baseFontSizeSp, density, containerWidthPx)
                        borderTopLeftRadius = radii[0]
                        borderTopRightRadius = radii[1]
                        borderBottomRightRadius = radii[2]
                        borderBottomLeftRadius = radii[3]
                    }
                    "border-top-left-radius" -> borderTopLeftRadius = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-top-right-radius" -> borderTopRightRadius = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-bottom-right-radius" -> borderBottomRightRadius = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "border-bottom-left-radius" -> borderBottomLeftRadius = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)

                    "border-collapse" -> {
                        if (valueLower in listOf("collapse", "separate")) {
                            borderCollapse = valueLower
                        }
                    }
                    "border-spacing" -> {
                        borderSpacing = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    }

                    "list-style-type" -> {
                        listStyleType = valueLower
                    }
                    "list-style-image" -> {
                        URL_REGEX.find(value)?.groupValues?.get(2)?.let {
                            listStyleImage = it
                        }
                    }
                    "list-style" -> {
                        URL_REGEX.find(value)?.groupValues?.get(2)?.takeIf { it.isNotBlank() }?.let {
                            listStyleImage = it
                        }
                        val positions = setOf("inside", "outside")
                        splitCssTokens(valueLower)
                            .firstOrNull { token -> token !in positions && !token.startsWith("url(") }
                            ?.let { listStyleType = it }
                    }
                    "page-break-inside" -> {
                        if (valueLower == "avoid") {
                            pageBreakInsideAvoid = true
                        }
                        breakInside = normalizeBreakValue(valueLower)
                    }
                    "page-break-after" -> {
                        if (valueLower == "avoid") {
                            pageBreakAfterAvoid = true
                        }
                        breakAfter = normalizeBreakValue(valueLower)
                    }
                    "page-break-before" -> breakBefore = normalizeBreakValue(valueLower)
                    "break-before" -> breakBefore = normalizeBreakValue(valueLower)
                    "break-after" -> breakAfter = normalizeBreakValue(valueLower)
                    "break-inside" -> breakInside = normalizeBreakValue(valueLower)
                    "display" -> display = valueLower
                    "flex-direction" -> flexDirection = valueLower
                    "justify-content" -> justifyContent = valueLower
                    "align-items" -> alignItems = valueLower
                    "align-self" -> alignSelf = valueLower
                    "gap" -> {
                        // One length sets both axes; two set row-gap then column-gap. A
                        // percentage resolves against the container width, the only axis
                        // the parser knows while reading a declaration.
                        val lengths = splitCssTokens(value)
                            .map { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) }
                            .filter { it.isSpecified }
                        when (lengths.size) {
                            1 -> gap = lengths[0]
                            in 2..Int.MAX_VALUE -> {
                                rowGap = lengths[0]
                                columnGap = lengths[1]
                            }
                        }
                    }
                    "row-gap", "grid-row-gap" ->
                        rowGap = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "column-gap", "grid-column-gap" ->
                        columnGap = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "filter" -> filter = valueLower
                    "box-sizing" -> boxSizing = valueLower
                    "content" -> content = value
                    "position" -> position = valueLower
                    "left" -> left = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "right" -> right = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "top" -> top = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "bottom" -> bottom = parseCssSizeToDp(value, baseFontSizeSp, density, containerWidthPx)
                    "float" -> {
                        if (valueLower in listOf("left", "right", "none")) {
                            float = valueLower
                        }
                    }
                    "hyphens", "-webkit-hyphens", "-moz-hyphens", "-epub-hyphens", "adobe-hyphenate" -> {
                        if (valueLower in listOf("auto", "manual", "none")) {
                            hyphens = valueLower
                        }
                    }
                    "white-space" -> {
                        if (valueLower in listOf("normal", "nowrap", "pre", "pre-wrap", "pre-line", "break-spaces")) {
                            whiteSpace = valueLower
                        }
                    }
                    "visibility" -> {
                        if (valueLower in listOf("visible", "hidden", "collapse")) visibility = valueLower
                    }
                    "overflow" -> {
                        if (valueLower in listOf("visible", "hidden", "clip", "scroll", "auto")) overflow = valueLower
                    }
                    "font-variant-numeric" -> {
                        fontVariantNumeric = valueLower
                    }
                    "widows" -> widows = valueLower.toIntOrNull()?.coerceAtLeast(1) ?: widows
                    "orphans" -> orphans = valueLower.toIntOrNull()?.coerceAtLeast(1) ?: orphans
                    "vertical-align" -> verticalAlign = valueLower
                    "writing-mode", "-webkit-writing-mode", "-epub-writing-mode", "-moz-writing-mode" -> {
                        writingMode = when (valueLower) {
                            "vertical-rl", "vertical-lr", "horizontal-tb", "sideways-rl", "sideways-lr" -> valueLower
                            else -> null
                        }
                    }
                    "text-combine-upright", "-webkit-text-combine-upright", "-epub-text-combine-upright" -> {
                        textCombine = rawValue.trim().takeIf { it.isNotBlank() }?.lowercase()
                    }
                    "-webkit-text-combine" -> {
                        // Legacy alias used by this book's `.tcy` (`-webkit-text-combine: horizontal`).
                        if (valueLower == "horizontal") textCombine = "all"
                    }
                    "word-break", "-webkit-word-break", "-epub-word-break", "-moz-word-break" -> {
                        if (valueLower in listOf("normal", "break-all", "keep-all", "break-word", "auto-phrase")) {
                            wordBreak = valueLower
                        }
                    }
                    "object-fit" -> objectFit = valueLower
                    "object-position" -> objectPosition = rawValue
                    "clear" -> {
                        if (valueLower in listOf("left", "right", "both", "none")) {
                            clear = valueLower
                        }
                    }
                    "text-emphasis", "-epub-text-emphasis" -> {
                        textEmphasisStyleString = value
                    }
                    "text-emphasis-style", "-epub-text-emphasis-style" -> {
                        textEmphasisStyleString = value
                    }
                    "text-emphasis-color", "-epub-text-emphasis-color" -> {
                        textEmphasisColor = parseColor(value, spanStyle.color)?.let { maybeAdaptColor(it, isBackground = false) }
                    }
                    "text-emphasis-position", "-epub-text-emphasis-position" -> {
                        if (valueLower in listOf("over", "under")) {
                            textEmphasisPositionString = valueLower
                        }
                    }
                }
            }
        }
        if (!hasApplicableDeclaration && localCustomProperties.isEmpty()) {
            return CssStyle()
        }
        val finalHorizontalAlign = if (marginLeftStr == "auto" && marginRightStr == "auto") "center" else null

        val margin = BoxBorders(
            top = marginTopStr?.let { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) } ?: 0.dp,
            bottom = marginBottomStr?.let { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) } ?: 0.dp,
            left = marginLeftStr.takeIf { it != "auto" }?.let { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) } ?: 0.dp,
            right = marginRightStr.takeIf { it != "auto" }?.let { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) } ?: 0.dp
        )

        // ... [TextEmphasis object creation code remains same] ...
        val textEmphasis = if (textEmphasisStyleString != null) {
            val parts = textEmphasisStyleString.split(' ').filter { it.isNotBlank() }
            var fill: String? = null
            var style: String? = null

            parts.forEach { part ->
                when (part) {
                    "filled", "open" -> fill = part
                    "dot", "circle", "double-circle", "triangle", "sesame" -> style = part
                    else -> {
                        style = part.removeSurrounding("'").removeSurrounding("\"")
                    }
                }
            }
            TextEmphasis(
                style = style,
                fill = fill,
                color = textEmphasisColor ?: Color.Unspecified,
                position = textEmphasisPositionString
            )
        } else {
            null
        }

        val finalBorder = if (maxBorderWidthFound > 0.dp && finalBorderStyle != null) {
            val borderColor = finalBorderColor ?: spanStyle.color.takeIf { it.isSpecified } ?: Color.Black
            BorderStyle(
                width = maxBorderWidthFound,
                color = borderColor,
                style = finalBorderStyle
            )
        } else null

        fun makeBorder(width: Dp?, style: String?, color: Color?): BorderStyle? {
            val finalWidth = width ?: if (style != null && style != "none" && style != "hidden") 3.dp else 0.dp
            val finalStyle = style ?: "none"
            val finalColor = color ?: spanStyle.color.takeIf { it.isSpecified } ?: Color.Black

            val adaptedColor = maybeAdaptColor(finalColor, isBackground = false)

            if (finalWidth > 0.dp && finalStyle != "none" && finalStyle != "hidden") {
                return BorderStyle(finalWidth, adaptedColor, finalStyle)
            }
            return null
        }

        val finalBorderTop = makeBorder(borderTopWidth, borderTopStyle, borderTopColor)
        val finalBorderRight = makeBorder(borderRightWidth, borderRightStyle, borderRightColor)
        val finalBorderBottom = makeBorder(borderBottomWidth, borderBottomStyle, borderBottomColor)
        val finalBorderLeft = makeBorder(borderLeftWidth, borderLeftStyle, borderLeftColor)

        val blockStyle = BlockStyle(
            margin = margin, padding = padding, width = width, maxWidth = maxWidth, height = height,
            backgroundColor = backgroundColor,
            borderTop = finalBorderTop,
            borderRight = finalBorderRight,
            borderBottom = finalBorderBottom,
            borderLeft = finalBorderLeft,
            borderTopLeftRadius = borderTopLeftRadius,
            borderTopRightRadius = borderTopRightRadius,
            borderBottomRightRadius = borderBottomRightRadius,
            borderBottomLeftRadius = borderBottomLeftRadius,
            listStyleType = listStyleType,
            listStyleImage = listStyleImage,
            pageBreakInsideAvoid = pageBreakInsideAvoid,
            pageBreakAfterAvoid = pageBreakAfterAvoid,
            boxSizing = boxSizing,
            float = float,
            clear = clear,
            position = position,
            left = left,
            right = right,
            top = top,
            bottom = bottom,
            display = display,
            flexDirection = flexDirection,
            justifyContent = justifyContent,
            alignItems = alignItems,
            alignSelf = alignSelf,
            gap = gap,
            rowGap = rowGap,
            columnGap = columnGap,
            horizontalAlign = finalHorizontalAlign,
            filter = filter,
            borderCollapse = borderCollapse,
            borderSpacing = borderSpacing,
            minWidth = minWidth,
            minHeight = minHeight,
            maxHeight = maxHeight,
            overflow = overflow,
            breakBefore = breakBefore,
            breakAfter = breakAfter,
            breakInside = breakInside,
            widows = widows,
            orphans = orphans,
            visibility = visibility,
            objectFit = objectFit,
            objectPosition = objectPosition,
            backgroundImage = backgroundImage,
            explicitZero = explicitZero
        )
        return CssStyle(
            spanStyle, clampedReaderParagraphStyle(paragraphStyle, padding, baseFontSizeSp, density), blockStyle, fontFamilies, display, fontSize, textTransform, boxSizing, content, hyphens, fontVariantNumeric, textEmphasis,
            wordSpacing, textDecorationStyle, textDecorationColor, textUnderlineOffset, whiteSpace, verticalAlign, customProperties,
            writingMode, textCombine, wordBreak,
            cascadeDeclarations = cascadeDeclarations ?: emptyMap()
        )
    }

    /**
     * Pages clip horizontally, so a negative first-line indent without a compensating
     * rest-line indent or left padding (Gutenberg `blockquote { text-indent: -2em }`) paints
     * off the page. Clamp the first line to the padded content box while preserving the
     * legitimate hanging-indent idiom (`text-indent: -2em; padding-left: 2em` stays intact).
     */
    private fun clampedReaderParagraphStyle(
        paragraphStyle: ParagraphStyle,
        padding: BoxBorders,
        baseFontSizeSp: Float,
        density: Float
    ): ParagraphStyle {
        val indent = paragraphStyle.textIndent ?: return paragraphStyle
        val firstPx = indent.firstLine.toReaderPxOrNull(baseFontSizeSp, density) ?: return paragraphStyle
        if (firstPx >= 0f) return paragraphStyle
        val restPx = indent.restLine.toReaderPxOrNull(baseFontSizeSp, density) ?: 0f
        val paddingLeftPx = if (padding.left.isSpecified) {
            padding.left.value.coerceAtLeast(0f) * density
        } else {
            0f
        }
        val minFirstPx = -(restPx + paddingLeftPx)
        if (firstPx >= minFirstPx) return paragraphStyle
        return paragraphStyle.copy(textIndent = indent.copy(firstLine = (minFirstPx / density).sp))
    }

    private fun TextUnit.toReaderPxOrNull(baseFontSizeSp: Float, density: Float): Float? = when {
        !isSpecified -> null
        isEm -> value * baseFontSizeSp * density
        isSp -> value * density
        else -> null
    }

    /**
     * Which box-model properties a declaration reset to zero/none. Only the
     * properties whose "unspecified" marker equals their initial value need
     * this: without it `padding: 0 !important` from a book's plain-text layer
     * silently loses to an earlier `padding: 1rem`.
     */
    private fun explicitResetBits(
        key: String,
        value: String,
        baseFontSizeSp: Float,
        density: Float,
        containerWidthPx: Int
    ): Long {
        fun isZeroLength(token: String): Boolean {
            val trimmed = token.trim().lowercase()
            if (trimmed.isEmpty()) return false
            if (trimmed in NON_LENGTH_KEYWORDS) return false
            return parseCssSizeToDp(trimmed, baseFontSizeSp, density, containerWidthPx) == 0.dp
        }

        fun sides(): List<String> = expandBoxSidesForReset(splitCssTokens(value))

        fun bitsForSides(bits: LongArray, predicate: (String) -> Boolean): Long {
            var mask = 0L
            sides().forEachIndexed { index, token ->
                if (predicate(token)) mask = mask or bits[index]
            }
            return mask
        }

        return when (key) {
            "margin" -> bitsForSides(MARGIN_RESET_BITS, ::isZeroLength)
            "padding" -> bitsForSides(PADDING_RESET_BITS, ::isZeroLength)
            "margin-top" -> if (isZeroLength(value)) BlockStyleReset.MARGIN_TOP else 0L
            "margin-right" -> if (isZeroLength(value)) BlockStyleReset.MARGIN_RIGHT else 0L
            "margin-bottom" -> if (isZeroLength(value)) BlockStyleReset.MARGIN_BOTTOM else 0L
            "margin-left" -> if (isZeroLength(value)) BlockStyleReset.MARGIN_LEFT else 0L
            "padding-top" -> if (isZeroLength(value)) BlockStyleReset.PADDING_TOP else 0L
            "padding-right" -> if (isZeroLength(value)) BlockStyleReset.PADDING_RIGHT else 0L
            "padding-bottom" -> if (isZeroLength(value)) BlockStyleReset.PADDING_BOTTOM else 0L
            "padding-left" -> if (isZeroLength(value)) BlockStyleReset.PADDING_LEFT else 0L
            "border" -> if (borderShorthandIsReset(value, baseFontSizeSp, density, containerWidthPx)) {
                CssWideKeywords.allBorderResetBits
            } else {
                0L
            }
            "border-top" -> if (borderShorthandIsReset(value, baseFontSizeSp, density, containerWidthPx)) BlockStyleReset.BORDER_TOP else 0L
            "border-right" -> if (borderShorthandIsReset(value, baseFontSizeSp, density, containerWidthPx)) BlockStyleReset.BORDER_RIGHT else 0L
            "border-bottom" -> if (borderShorthandIsReset(value, baseFontSizeSp, density, containerWidthPx)) BlockStyleReset.BORDER_BOTTOM else 0L
            "border-left" -> if (borderShorthandIsReset(value, baseFontSizeSp, density, containerWidthPx)) BlockStyleReset.BORDER_LEFT else 0L
            "border-width" -> bitsForSides(BORDER_RESET_BITS, ::isZeroLength)
            "border-style" -> bitsForSides(BORDER_RESET_BITS) { it.lowercase() in NONE_BORDER_STYLES }
            "border-top-width" -> if (isZeroLength(value)) BlockStyleReset.BORDER_TOP else 0L
            "border-right-width" -> if (isZeroLength(value)) BlockStyleReset.BORDER_RIGHT else 0L
            "border-bottom-width" -> if (isZeroLength(value)) BlockStyleReset.BORDER_BOTTOM else 0L
            "border-left-width" -> if (isZeroLength(value)) BlockStyleReset.BORDER_LEFT else 0L
            "border-radius" -> bitsForSides(RADIUS_RESET_BITS, ::isZeroLength)
            "border-top-left-radius" -> if (isZeroLength(value)) BlockStyleReset.RADIUS_TOP_LEFT else 0L
            "border-top-right-radius" -> if (isZeroLength(value)) BlockStyleReset.RADIUS_TOP_RIGHT else 0L
            "border-bottom-right-radius" -> if (isZeroLength(value)) BlockStyleReset.RADIUS_BOTTOM_RIGHT else 0L
            "border-bottom-left-radius" -> if (isZeroLength(value)) BlockStyleReset.RADIUS_BOTTOM_LEFT else 0L
            // `auto` is the initial value of every size property here; `none` only
            // exists for the maximums, but accepting it is harmless and cheaper
            // than a separate keyword set per property.
            "width", "height", "max-width", "max-height", "min-width", "min-height" -> {
                val keyword = value.trim().lowercase()
                if (isZeroLength(value) || keyword in AUTO_SIZE_KEYWORDS) {
                    SIZE_RESET_BITS.getValue(key)
                } else {
                    0L
                }
            }
            else -> 0L
        }
    }

    /** The reset bits a declaration of [key] is allowed to set or clear. */
    private fun resetGroupMask(key: String): Long = when (key) {
        "margin" -> CssWideKeywords.allMarginResetBits
        "padding" -> CssWideKeywords.allPaddingResetBits
        "margin-top" -> BlockStyleReset.MARGIN_TOP
        "margin-right" -> BlockStyleReset.MARGIN_RIGHT
        "margin-bottom" -> BlockStyleReset.MARGIN_BOTTOM
        "margin-left" -> BlockStyleReset.MARGIN_LEFT
        "padding-top" -> BlockStyleReset.PADDING_TOP
        "padding-right" -> BlockStyleReset.PADDING_RIGHT
        "padding-bottom" -> BlockStyleReset.PADDING_BOTTOM
        "padding-left" -> BlockStyleReset.PADDING_LEFT
        "border", "border-width", "border-style" -> CssWideKeywords.allBorderResetBits
        "border-top", "border-top-width", "border-top-style" -> BlockStyleReset.BORDER_TOP
        "border-right", "border-right-width", "border-right-style" -> BlockStyleReset.BORDER_RIGHT
        "border-bottom", "border-bottom-width", "border-bottom-style" -> BlockStyleReset.BORDER_BOTTOM
        "border-left", "border-left-width", "border-left-style" -> BlockStyleReset.BORDER_LEFT
        "border-radius" -> CssWideKeywords.allRadiusResetBits
        "border-top-left-radius" -> BlockStyleReset.RADIUS_TOP_LEFT
        "border-top-right-radius" -> BlockStyleReset.RADIUS_TOP_RIGHT
        "border-bottom-right-radius" -> BlockStyleReset.RADIUS_BOTTOM_RIGHT
        "border-bottom-left-radius" -> BlockStyleReset.RADIUS_BOTTOM_LEFT
        "width" -> BlockStyleReset.WIDTH
        "max-width" -> BlockStyleReset.MAX_WIDTH
        "min-width" -> BlockStyleReset.MIN_WIDTH
        "height" -> BlockStyleReset.HEIGHT
        "max-height" -> BlockStyleReset.MAX_HEIGHT
        "min-height" -> BlockStyleReset.MIN_HEIGHT
        else -> 0L
    }

    private fun borderShorthandIsReset(
        value: String,
        baseFontSizeSp: Float,
        density: Float,
        containerWidthPx: Int
    ): Boolean {
        val (width, style, _) = parseBorderShorthand(value, baseFontSizeSp, density, containerWidthPx)
        if (style == "none" || style == "hidden") return true
        return width != null && width == 0.dp
    }

    private fun expandBoxSidesForReset(tokens: List<String>): List<String> = when (tokens.size) {
        1 -> List(4) { tokens[0] }
        2 -> listOf(tokens[0], tokens[1], tokens[0], tokens[1])
        3 -> listOf(tokens[0], tokens[1], tokens[2], tokens[1])
        0 -> listOf("", "", "", "")
        else -> tokens.take(4)
    }

    private val MARGIN_RESET_BITS = longArrayOf(
        BlockStyleReset.MARGIN_TOP,
        BlockStyleReset.MARGIN_RIGHT,
        BlockStyleReset.MARGIN_BOTTOM,
        BlockStyleReset.MARGIN_LEFT
    )
    private val PADDING_RESET_BITS = longArrayOf(
        BlockStyleReset.PADDING_TOP,
        BlockStyleReset.PADDING_RIGHT,
        BlockStyleReset.PADDING_BOTTOM,
        BlockStyleReset.PADDING_LEFT
    )
    private val BORDER_RESET_BITS = longArrayOf(
        BlockStyleReset.BORDER_TOP,
        BlockStyleReset.BORDER_RIGHT,
        BlockStyleReset.BORDER_BOTTOM,
        BlockStyleReset.BORDER_LEFT
    )
    private val RADIUS_RESET_BITS = longArrayOf(
        BlockStyleReset.RADIUS_TOP_LEFT,
        BlockStyleReset.RADIUS_TOP_RIGHT,
        BlockStyleReset.RADIUS_BOTTOM_RIGHT,
        BlockStyleReset.RADIUS_BOTTOM_LEFT
    )

    private val NONE_BORDER_STYLES = setOf("none", "hidden")

    private val AUTO_SIZE_KEYWORDS = setOf("auto", "none")

    private val SIZE_RESET_BITS: Map<String, Long> = mapOf(
        "width" to BlockStyleReset.WIDTH,
        "height" to BlockStyleReset.HEIGHT,
        "max-width" to BlockStyleReset.MAX_WIDTH,
        "max-height" to BlockStyleReset.MAX_HEIGHT,
        "min-width" to BlockStyleReset.MIN_WIDTH,
        "min-height" to BlockStyleReset.MIN_HEIGHT
    )

    private val NON_LENGTH_KEYWORDS = setOf(
        "auto", "none", "normal", "inherit", "initial", "unset", "revert",
        "revert-layer", "min-content", "max-content", "fit-content"
    )

    private fun parseShorthand4(value: String, baseFontSize: Float, density: Float, containerWidth: Int): List<Dp> {
        val parts = splitCssTokens(value)
        val dps = parts.map { parseCssSizeToDp(it, baseFontSize, density, containerWidth) }
        return when (dps.size) {
            1 -> listOf(dps[0], dps[0], dps[0], dps[0])
            2 -> listOf(dps[0], dps[1], dps[0], dps[1]) // Top/Bottom, Left/Right
            3 -> listOf(dps[0], dps[1], dps[2], dps[1]) // Top, Left/Right, Bottom
            4 -> listOf(dps[0], dps[1], dps[2], dps[3]) // Top, Right, Bottom, Left
            else -> listOf(0.dp, 0.dp, 0.dp, 0.dp)
        }
    }

    private fun parseShorthand4Strings(value: String): List<String?> {
        val parts = splitCssTokens(value).map { it.lowercase() }
        return when (parts.size) {
            1 -> listOf(parts[0], parts[0], parts[0], parts[0])
            2 -> listOf(parts[0], parts[1], parts[0], parts[1])
            3 -> listOf(parts[0], parts[1], parts[2], parts[1])
            4 -> listOf(parts[0], parts[1], parts[2], parts[3])
            else -> listOf(null, null, null, null)
        }
    }

    private fun parseShorthand4Colors(value: String): List<Color?> {
        if (value.contains("(") || value.contains(",")) {
            val c = parseColor(value)
            return listOf(c, c, c, c)
        }
        val parts = splitCssTokens(value)
        val colors = parts.map { parseColor(it) }
        return when (colors.size) {
            1 -> listOf(colors[0], colors[0], colors[0], colors[0])
            2 -> listOf(colors[0], colors[1], colors[0], colors[1])
            3 -> listOf(colors[0], colors[1], colors[2], colors[1])
            4 -> listOf(colors[0], colors[1], colors[2], colors[3])
            else -> listOf(null, null, null, null)
        }
    }

    private fun parseBorderShorthand(value: String, baseFontSize: Float, density: Float, containerWidth: Int): Triple<Dp?, String?, Color?> {
        val parts = splitCssTokens(value)
        var w: Dp? = null
        var s: String? = null
        var c: Color? = null

        val keywords = mapOf("thin" to 1.dp, "medium" to 3.dp, "thick" to 5.dp)

        parts.forEach { part ->
            val lower = part.lowercase()
            if (keywords.containsKey(lower)) {
                w = keywords[lower]
            } else if (lower.endsWith("px") || lower.endsWith("em") || lower.endsWith("rem") || lower.endsWith("%") || lower.first().isDigit()) {
                val parsed = parseCssSizeToDp(part, baseFontSize, density, containerWidth)
                if (parsed > 0.dp || part == "0") w = parsed
            } else if (lower in listOf("solid", "dashed", "dotted", "double", "none", "hidden", "groove", "ridge", "inset", "outset")) {
                s = lower
            } else {
                val parsedColor = parseColor(part)
                if (parsedColor != null) c = parsedColor
            }
        }
        return Triple(w, s, c)
    }

    private fun extractCustomProperties(
        properties: String,
        inheritedCustomProperties: Map<String, String>
    ): Map<String, String> {
        val result = linkedMapOf<String, String>()
        splitDeclarations(properties).forEach { declaration ->
            val parts = splitDeclarationNameAndValue(declaration) ?: return@forEach
            if (!parts.first.startsWith("--")) return@forEach
            val rawValue = parts.second.replace(Regex("\\s*!important", RegexOption.IGNORE_CASE), "").trim()
            result[parts.first] = resolveCssVariables(rawValue, inheritedCustomProperties + result)
        }
        return result
    }

    private fun resolveCssVariables(value: String, customProperties: Map<String, String>): String {
        if (!value.contains("var(")) return value
        var resolved = value
        repeat(8) {
            val next = Regex("""var\(\s*(--[A-Za-z0-9_-]+)\s*(?:,\s*([^()]*))?\)""").replace(resolved) { match ->
                customProperties[match.groupValues[1]] ?: match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: ""
            }
            if (next == resolved) return resolved
            resolved = next
        }
        return resolved
    }

    private fun normalizeBreakValue(value: String): String? {
        return when (value.lowercase()) {
            "always" -> "page"
            "avoid", "avoid-page", "page", "left", "right", "recto", "verso" -> value.lowercase()
            "auto" -> null
            else -> null
        }
    }

    internal fun parseCssDimension(
        size: String,
        baseFontSizeSp: Float,
        density: Float,
        containerWidthPx: Int
    ): Dp {
        val trimmed = size.trim().lowercase()
        if (trimmed in listOf("auto", "none", "max-content", "min-content", "fit-content", "inherit", "initial", "unset", "revert")) {
            return Dp.Unspecified
        }
        if (trimmed == "0" || trimmed == "0px") return 0.dp
        if (trimmed.startsWith("calc(") && trimmed.endsWith(")")) {
            val px = evaluateCssLengthExpression(
                expression = trimmed.removePrefix("calc(").removeSuffix(")"),
                baseFontSizeSp = baseFontSizeSp,
                density = density,
                containerWidthPx = containerWidthPx
            )
            if (px != null) return (px / density).dp
        }

        return when {
            trimmed.endsWith("px") -> trimmed.removeSuffix("px").toFloatOrNull()?.dp ?: Dp.Unspecified
            trimmed.endsWith("dp") -> trimmed.removeSuffix("dp").toFloatOrNull()?.dp ?: Dp.Unspecified
            // `rem` must be tested before `em`: "1.2rem" also ends with "em", and the
            // first matching branch used to swallow it and leave "1.2r" unparsable.
            trimmed.endsWith("rem") -> trimmed.removeSuffix("rem").toFloatOrNull()?.let { (it * baseFontSizeSp).dp } ?: Dp.Unspecified
            trimmed.endsWith("em") -> trimmed.removeSuffix("em").toFloatOrNull()?.let { (it * baseFontSizeSp).dp } ?: Dp.Unspecified
            trimmed.endsWith("pt") -> trimmed.removeSuffix("pt").toFloatOrNull()?.let { (it * 1.33f).dp } ?: Dp.Unspecified
            trimmed.endsWith("%") -> {
                val percent = trimmed.removeSuffix("%").toFloatOrNull()
                if (percent != null && density > 0) {
                    ((percent / 100f) * containerWidthPx / density).dp
                } else {
                    Dp.Unspecified
                }
            }
            trimmed.endsWith("vw") -> {
                val percent = trimmed.removeSuffix("vw").toFloatOrNull()
                if (percent != null && density > 0) {
                    ((percent / 100f) * containerWidthPx / density).dp
                } else {
                    Dp.Unspecified
                }
            }
            trimmed.endsWith("vh") -> Dp.Unspecified
            trimmed.toFloatOrNull() != null -> trimmed.toFloat().dp
            else -> Dp.Unspecified
        }
    }

    private fun evaluateCssLengthExpression(
        expression: String,
        baseFontSizeSp: Float,
        density: Float,
        containerWidthPx: Int
    ): Float? {
        val tokens = Regex("""(\d*\.?\d+(?:px|dp|em|rem|pt|%)?)|([+\-*/()])""")
            .findAll(expression.replace("\\s+".toRegex(), ""))
            .map { it.value }
            .toList()
        if (tokens.isEmpty()) return null

        var index = 0
        var parseExpression: (() -> Float?)? = null
        fun parseNumber(token: String): Float? {
            // The expression evaluator works in physical pixel space (the result is converted
            // to dp by the caller), so density-independent units are scaled up here.
            return when {
                token.endsWith("px") -> token.removeSuffix("px").toFloatOrNull()?.let { it * density }
                token.endsWith("dp") -> token.removeSuffix("dp").toFloatOrNull()?.let { it * density }
                token.endsWith("rem") -> token.removeSuffix("rem").toFloatOrNull()?.let { it * baseFontSizeSp * density }
                token.endsWith("em") -> token.removeSuffix("em").toFloatOrNull()?.let { it * baseFontSizeSp * density }
                token.endsWith("pt") -> token.removeSuffix("pt").toFloatOrNull()?.let { it * 1.333f * density }
                token.endsWith("%") -> token.removeSuffix("%").toFloatOrNull()?.let { (it / 100f) * containerWidthPx }
                else -> token.toFloatOrNull()
            }
        }

        fun parseFactor(): Float? {
            val token = tokens.getOrNull(index++) ?: return null
            return when (token) {
                "+" -> parseFactor()
                "-" -> parseFactor()?.let { -it }
                "(" -> {
                    val value = parseExpression?.invoke() ?: return null
                    if (tokens.getOrNull(index) == ")") index++
                    value
                }
                else -> parseNumber(token)
            }
        }

        fun parseTerm(): Float? {
            var value = parseFactor() ?: return null
            while (true) {
                when (tokens.getOrNull(index)) {
                    "*" -> {
                        index++
                        value *= parseFactor() ?: return null
                    }
                    "/" -> {
                        index++
                        val divisor = parseFactor() ?: return null
                        if (divisor == 0f) return null
                        value /= divisor
                    }
                    else -> return value
                }
            }
        }

        parseExpression = fun(): Float? {
            var value = parseTerm() ?: return null
            while (true) {
                when (tokens.getOrNull(index)) {
                    "+" -> {
                        index++
                        value += parseTerm() ?: return null
                    }
                    "-" -> {
                        index++
                        value -= parseTerm() ?: return null
                    }
                    else -> return value
                }
            }
        }

        val result = parseExpression?.invoke()
        return if (result != null && index == tokens.size) result else null
    }

    internal fun parseCssSizeToDp(
        size: String,
        baseFontSizeSp: Float,
        density: Float,
        containerWidthPx: Int
    ): Dp {
        val trimmed = size.trim().lowercase()
        BORDER_WIDTH_KEYWORDS[trimmed]?.let { return it }
        val dim = parseCssDimension(size, baseFontSizeSp, density, containerWidthPx)
        return if (dim.isSpecified) dim else 0.dp
    }

    internal fun parseColor(colorString: String, currentColor: Color = Color.Unspecified): Color? {
        val sanitized = colorString.trim().lowercase()
        return when {
            sanitized == "currentcolor" -> currentColor.takeIf { it.isSpecified }
            sanitized.startsWith("#") -> {
                val hex = sanitized.substring(1)
                val colorLong = hex.toLongOrNull(16) ?: return null
                when (hex.length) {
                    3 -> { // #RGB
                        val r = (colorLong and 0xF00) shr 8
                        val g = (colorLong and 0x0F0) shr 4
                        val b = colorLong and 0x00F
                        Color((r * 17).toInt(), (g * 17).toInt(), (b * 17).toInt(), 255)
                    }
                    4 -> {
                        val r = (colorLong and 0xF000) shr 12
                        val g = (colorLong and 0x0F00) shr 8
                        val b = (colorLong and 0x00F0) shr 4
                        val a = colorLong and 0x000F
                        Color((r * 17).toInt(), (g * 17).toInt(), (b * 17).toInt(), (a * 17).toInt())
                    }
                    6 -> Color(
                        ((colorLong shr 16) and 0xFF).toInt(),
                        ((colorLong shr 8) and 0xFF).toInt(),
                        (colorLong and 0xFF).toInt(),
                        255
                    ) // #RRGGBB
                    8 -> Color(
                        ((colorLong shr 24) and 0xFF).toInt(),
                        ((colorLong shr 16) and 0xFF).toInt(),
                        ((colorLong shr 8) and 0xFF).toInt(),
                        (colorLong and 0xFF).toInt()
                    ) // CSS #RRGGBBAA
                    else -> null
                }
            }
            sanitized.startsWith("rgb") -> {
                val valuesString = sanitized.substringAfter('(').substringBefore(')')
                val alphaParts = valuesString.split('/').map { it.trim() }
                val values = if (alphaParts.first().contains(',')) {
                    alphaParts.first().split(',').map { it.trim() }
                } else {
                    splitCssTokens(alphaParts.first())
                }

                if (values.size < 3) return null

                fun channel(part: String): Int {
                    return if (part.endsWith("%")) {
                        (((part.removeSuffix("%").toFloatOrNull() ?: 0f) / 100f) * 255f).roundToInt()
                    } else {
                        part.toFloatOrNull()?.roundToInt() ?: 0
                    }.coerceIn(0, 255)
                }
                fun alpha(part: String?): Float {
                    if (part.isNullOrBlank()) return 1f
                    return if (part.endsWith("%")) {
                        ((part.removeSuffix("%").toFloatOrNull() ?: 100f) / 100f)
                    } else {
                        part.toFloatOrNull() ?: 1f
                    }.coerceIn(0f, 1f)
                }

                val r = channel(values[0])
                val g = channel(values[1])
                val b = channel(values[2])
                val a = alpha(alphaParts.getOrNull(1) ?: values.getOrNull(3))

                Color(r, g, b, (a * 255).roundToInt())
            }
            sanitized.startsWith("hsl") -> parseHslColor(sanitized)
            else -> when(sanitized) {
                "black" -> Color.Black
                "white" -> Color.White
                "red" -> Color.Red
                "green" -> Color(0, 128, 0)
                "lime" -> Color.Green
                "blue" -> Color.Blue
                "gray", "grey" -> Color.Gray
                "silver" -> Color(192, 192, 192)
                "maroon" -> Color(128, 0, 0)
                "olive" -> Color(128, 128, 0)
                "purple" -> Color(128, 0, 128)
                "teal" -> Color(0, 128, 128)
                "navy" -> Color(0, 0, 128)
                "orange" -> Color(255, 165, 0)
                "brown" -> Color(165, 42, 42)
                "pink" -> Color(255, 192, 203)
                "cyan" -> Color.Cyan
                "aqua" -> Color.Cyan
                "fuchsia" -> Color.Magenta
                "magenta" -> Color.Magenta
                "yellow" -> Color.Yellow
                "transparent" -> Color.Transparent
                else -> null
            }
        }
    }

    private fun parseHslColor(value: String): Color? {
        val valuesString = value.substringAfter('(').substringBefore(')')
        val alphaParts = valuesString.split('/').map { it.trim() }
        val values = if (alphaParts.first().contains(',')) {
            alphaParts.first().split(',').map { it.trim() }
        } else {
            splitCssTokens(alphaParts.first())
        }
        if (values.size < 3) return null
        val hue = values[0].removeSuffix("deg").toFloatOrNull() ?: return null
        val saturation = values[1].removeSuffix("%").toFloatOrNull()?.div(100f) ?: return null
        val lightness = values[2].removeSuffix("%").toFloatOrNull()?.div(100f) ?: return null
        val alpha = alphaParts.getOrNull(1)?.let {
            if (it.endsWith("%")) (it.removeSuffix("%").toFloatOrNull() ?: 100f) / 100f else it.toFloatOrNull() ?: 1f
        } ?: values.getOrNull(3)?.let {
            if (it.endsWith("%")) (it.removeSuffix("%").toFloatOrNull() ?: 100f) / 100f else it.toFloatOrNull() ?: 1f
        } ?: 1f

        val c = (1f - kotlin.math.abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
        val m = lightness - c / 2f
        val normalizedHue = ((hue % 360f) + 360f) % 360f
        val (r1, g1, b1) = when {
            normalizedHue < 60f -> Triple(c, x, 0f)
            normalizedHue < 120f -> Triple(x, c, 0f)
            normalizedHue < 180f -> Triple(0f, c, x)
            normalizedHue < 240f -> Triple(0f, x, c)
            normalizedHue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            ((r1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((g1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((b1 + m) * 255f).roundToInt().coerceIn(0, 255),
            (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        )
    }

    private fun parseBoxBorders(value: String, baseFontSizeSp: Float, density: Float, containerWidthPx: Int): BoxBorders {
        val parts = splitCssTokens(value)
        val dps = parts.map { parseCssSizeToDp(it, baseFontSizeSp, density, containerWidthPx) }
        return when (dps.size) {
            1 -> BoxBorders(top = dps[0], right = dps[0], bottom = dps[0], left = dps[0])
            2 -> BoxBorders(top = dps[0], bottom = dps[0], right = dps[1], left = dps[1])
            3 -> BoxBorders(top = dps[0], right = dps[1], left = dps[1], bottom = dps[2])
            4 -> BoxBorders(top = dps[0], right = dps[1], bottom = dps[2], left = dps[3])
            else -> BoxBorders()
        }
    }
}
