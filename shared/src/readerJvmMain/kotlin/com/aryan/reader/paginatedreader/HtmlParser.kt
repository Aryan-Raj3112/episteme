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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnitType
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.Evaluator
import org.jsoup.select.QueryParser
import org.jsoup.select.Selector
import java.util.ArrayDeque
import java.util.IdentityHashMap
import java.util.PriorityQueue

private val cssUrlRegex = Regex("""url\((['"]?)(.*?)\1\)""", RegexOption.IGNORE_CASE)
// Precompiled: normalizeTextForWhiteSpace runs once per text node, and
// compiling these per call burned main-adjacent worker CPU on node-heavy
// chapters (ANR-adjacent). Same patterns as before, compiled once.
private val whiteSpaceCollapseRegex = Regex("\\s+")
private val preLineWhiteSpaceCollapseRegex = Regex("[\\t\\x0B\\f\\r ]+")
private const val MAX_SEMANTIC_TEXT_BLOCK_CHARS = 32_000
private const val TEXT_APPEND_SLICE_CHARS = 2_048
private const val NULL_PSEUDO_ELEMENT_CACHE_KEY = ""
private val semanticBlockDescendantTags = setOf(
    "img",
    "svg",
    "math-placeholder",
    "table",
    "hr",
    "div",
    "p",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "ul",
    "ol",
    "li",
    "blockquote",
    "figure",
    "article",
    "aside",
    "header",
    "footer",
    "nav",
    "section",
    "main"
)
private val forcedStandaloneSemanticTags = setOf("img", "svg", "math-placeholder", "hr", "table")
/**
 * `display` values that lay an otherwise inline element out as its own block.
 * `inline-block`, `inline-flex`, `inline-grid` and `contents` keep it on the
 * current line, so they are deliberately absent.
 */
/**
 * Whether a container must keep its own box instead of being flattened into its
 * children's blocks.
 *
 * A container that only declares `margin` counts. Flattening it dropped the box
 * and with it the gesture that says "this is a quotation": `blockquote { margin:
 * 1.2em 0 1.2em 1.6em }` became an ordinary paragraph, and so did every pulling
 * quote or poem laid out with `margin-left`.
 */
private fun hasOwnBoxStyles(style: CssStyle): Boolean {
    val block = style.blockStyle
    return block.backgroundColor.isSpecified ||
        block.borderTop != null ||
        block.borderRight != null ||
        block.borderBottom != null ||
        block.borderLeft != null ||
        block.padding != BoxBorders() ||
        block.margin != BoxBorders() ||
        block.borderTopLeftRadius > 0.dp ||
        block.borderTopRightRadius > 0.dp ||
        block.borderBottomRightRadius > 0.dp ||
        block.borderBottomLeftRadius > 0.dp
}

private val blockBreakingInlineDisplays = setOf(
    "block",
    "flow-root",
    "list-item",
    "flex",
    "grid",
    "table",
    "table-row",
    "table-cell"
)
/** Inline math spans emitted by the Markdown pipeline (md4c `$...$`). */
private val inlineMathSpanTags = setOf("span.math-inline", "span.math-display")
private val nonRenderableHtmlTags = setOf("script", "style", "noscript", "template")

interface HtmlResourceResolver {
    fun resolvePath(chapterAbsPath: String, extractionBasePath: String, src: String): String?
    fun readText(path: String): String?
    fun imageDimensions(path: String): Pair<Float?, Float?>?
}

interface HtmlFontFamilyLoader {
    fun load(fontFaces: List<FontFaceInfo>, extractionBasePath: String): Map<String, FontFamily>
}

object NoOpHtmlResourceResolver : HtmlResourceResolver {
    override fun resolvePath(chapterAbsPath: String, extractionBasePath: String, src: String): String? = null
    override fun readText(path: String): String? = null
    override fun imageDimensions(path: String): Pair<Float?, Float?>? = null
}

object NoOpHtmlFontFamilyLoader : HtmlFontFamilyLoader {
    override fun load(fontFaces: List<FontFaceInfo>, extractionBasePath: String): Map<String, FontFamily> = emptyMap()
}

private object HtmlParserLog {
    fun d(@Suppress("UNUSED_PARAMETER") message: String) = Unit
    fun w(@Suppress("UNUSED_PARAMETER") throwable: Throwable, @Suppress("UNUSED_PARAMETER") message: String) = Unit
    fun e(@Suppress("UNUSED_PARAMETER") throwable: Throwable, @Suppress("UNUSED_PARAMETER") message: String) = Unit
}

private fun String.capitalizeWords(): String =
    split(' ').joinToString(" ") { word ->
        if (word.isNotEmpty()) word.replaceFirstChar { it.titlecase() } else ""
    }

private data class SemanticTextChunk(
    val text: String,
    val spans: List<SemanticSpan>,
    val startCharOffsetInSource: Int,
    val rubies: List<SemanticRuby> = emptyList()
)

/**
 * Furigana (`<ruby>`) base runs can be long, but a single base group is at most
 * a few dozen characters. Flushing the text buffer when a `<ruby>` starts this
 * close to the chunk cap keeps every ruby run atomic inside one chunk, so
 * readings never straddle a chunk boundary.
 */
private const val RUBY_CHUNK_FLUSH_GUARD_CHARS = 512

/**
 * The public entry point for converting HTML to a list of [SemanticBlock]s.
 * This function sets up a parsing context and delegates the work to a [SemanticHtmlParser] instance.
 */
fun htmlToSemanticBlocks(
    html: String,
    cssRules: OptimizedCssRules,
    textStyle: TextStyle,
    chapterAbsPath: String,
    extractionBasePath: String,
    density: Density,
    fontFamilyMap: Map<String, FontFamily>,
    constraints: Constraints,
    imageDimensionsCache: Map<String, Pair<Float, Float>> = emptyMap(),
    mathSvgCache: Map<String, String> = emptyMap(),
    resourceResolver: HtmlResourceResolver = NoOpHtmlResourceResolver,
    fontFamilyLoader: HtmlFontFamilyLoader = NoOpHtmlFontFamilyLoader,
    adaptThemeColors: Boolean = false
): List<SemanticBlock> {
    return SemanticHtmlParser(
        cssRules,
        textStyle,
        chapterAbsPath,
        extractionBasePath,
        density,
        fontFamilyMap,
        constraints,
        imageDimensionsCache,
        mathSvgCache,
        resourceResolver,
        fontFamilyLoader,
        adaptThemeColors
    ).parse(html)
}

private data class SortedCssRuleBuckets(
    val byTag: Map<String, List<CssRule>>,
    val byClass: Map<String, List<CssRule>>,
    val byId: Map<String, List<CssRule>>,
    val otherComplex: List<CssRule>
)

private val cssRuleCascadeComparator =
    compareBy<CssRule> { it.selector.specificity }.thenBy { it.sourceOrder }

private data class CssRuleMergeCursor(
    val listIndex: Int,
    val ruleIndex: Int,
    val rule: CssRule
)

private fun mergeCssRuleBuckets(lists: List<List<CssRule>>): List<CssRule> {
    if (lists.isEmpty()) return emptyList()
    if (lists.size == 1) return lists.single()

    val queue = PriorityQueue<CssRuleMergeCursor> { left, right ->
        cssRuleCascadeComparator.compare(left.rule, right.rule)
            .takeIf { it != 0 }
            ?: left.listIndex.compareTo(right.listIndex)
    }
    lists.forEachIndexed { listIndex, rules ->
        rules.firstOrNull()?.let { queue += CssRuleMergeCursor(listIndex, 0, it) }
    }
    val merged = ArrayList<CssRule>(lists.sumOf { it.size })
    val seen = HashSet<CssRule>()
    while (queue.isNotEmpty()) {
        val cursor = queue.remove()
        if (seen.add(cursor.rule)) merged += cursor.rule
        val nextIndex = cursor.ruleIndex + 1
        lists[cursor.listIndex].getOrNull(nextIndex)?.let { nextRule ->
            queue += CssRuleMergeCursor(cursor.listIndex, nextIndex, nextRule)
        }
    }
    return merged
}

private fun OptimizedCssRules.sortedForMatching(): SortedCssRuleBuckets {
    val hasBuckets = byTag.isNotEmpty() || byClass.isNotEmpty() || byId.isNotEmpty() || otherComplex.isNotEmpty()
    if (!hasBuckets) {
        return SortedCssRuleBuckets(
            byTag = emptyMap(),
            byClass = emptyMap(),
            byId = emptyMap(),
            otherComplex = toFlatList().sortedWith(cssRuleCascadeComparator)
        )
    }

    fun Map<String, List<CssRule>>.sortedValues(): Map<String, List<CssRule>> {
        return mapValues { (_, rules) -> rules.sortedWith(cssRuleCascadeComparator) }
    }

    /** Bucket keys are matched case-insensitively, as HTML tag and class names are. */
    fun Map<String, List<CssRule>>.sortedCaseInsensitiveValues(): Map<String, List<CssRule>> {
        return entries
            .groupBy({ it.key.lowercase() }, { it.value })
            .mapValues { (_, groupedRules) -> groupedRules.flatten().sortedWith(cssRuleCascadeComparator) }
    }

    return SortedCssRuleBuckets(
        byTag = byTag.sortedCaseInsensitiveValues(),
        byClass = byClass.sortedCaseInsensitiveValues(),
        byId = byId.sortedValues(),
        otherComplex = otherComplex.sortedWith(cssRuleCascadeComparator)
    )
}

private fun String.hasUnsupportedPseudoElement(): Boolean {
    val lower = lowercase()
    return lower.contains(":first-line") ||
        lower.contains("::first-line") ||
        lower.contains(":marker") ||
        lower.contains("::marker") ||
        lower.contains(":selection") ||
        lower.contains("::selection")
}

/**
 * A stateful parser that holds the context for a single HTML-to-SemanticBlock conversion.
 */
private class SemanticHtmlParser(
    cssRules: OptimizedCssRules,
    private val textStyle: TextStyle,
    private val chapterAbsPath: String,
    private val extractionBasePath: String,
    private val density: Density,
    fontFamilyMap: Map<String, FontFamily>,
    private val constraints: Constraints,
    private val imageDimensionsCache: Map<String, Pair<Float, Float>>,
    private val mathSvgCache: Map<String, String>,
    private val resourceResolver: HtmlResourceResolver,
    private val fontFamilyLoader: HtmlFontFamilyLoader,
    private val adaptThemeColors: Boolean
) {
    private val semanticBlockDescendantCache = IdentityHashMap<Element, Boolean>()
    private val matchedRulesCache = IdentityHashMap<Element, MutableMap<String, List<CssRule>>>()
    private val unsupportedSelectorCache = HashMap<String, Boolean>()
    private val compiledSelectorCache = HashMap<String, Evaluator>()
    private val cfiMeaningfulChildrenCache = IdentityHashMap<Node, List<Node>>()
    private var combinedRules: OptimizedCssRules = cssRules
    private var sortedRuleBuckets: SortedCssRuleBuckets = cssRules.sortedForMatching()
    private val currentFontFamilyMap: MutableMap<String, FontFamily> = fontFamilyMap.toMutableMap()
    private var nextBlockIndex = 0

    fun parse(html: String): List<SemanticBlock> {
        val document = Jsoup.parse(html, chapterAbsPath)
        val inlineCssContent = document.head().getElementsByTag("style").joinToString(separator = "\n") { it.data() }

        if (inlineCssContent.isNotBlank()) {
            HtmlParserLog.d("Found inline <style> content in $chapterAbsPath. Parsing...")
            val inlineParseResult = CssParser.parse(
                cssContent = inlineCssContent,
                cssPath = chapterAbsPath,
                baseFontSizeSp = textStyle.fontSize.value,
                density = density.density,
                constraints = constraints,
                isDarkTheme = false,
                adaptThemeColors = adaptThemeColors
            )

            if (inlineParseResult.fontFaces.isNotEmpty()) {
                val newFonts = fontFamilyLoader.load(inlineParseResult.fontFaces, extractionBasePath)
                if (newFonts.isNotEmpty()) {
                    currentFontFamilyMap.putAll(newFonts)
                }
            }
            combinedRules = combinedRules.merge(inlineParseResult.rules)
            sortedRuleBuckets = combinedRules.sortedForMatching()
            matchedRulesCache.clear()
        }

        document.select("script, style, noscript, template").remove()

        val body = document.body()
        // Every block records the `line-height` it ultimately inherits, so the reader
        // can keep it after the font size moves — the base style's own leading is only
        // Episteme's fallback for a book that declares none, not the book's.
        inheritedLineHeight = textStyle.lineHeight
        return parseContainer(
            body,
            getElementStyle(body)
                .resolveFontSizeAgainst(CssStyle(fontSize = textStyle.fontSize))
                .withResolvedFontFamily()
        )
    }

    /**
     * The `line-height` a block inherits when its own rules declare none: the style the
     * chapter is parsed with, overlaid by what an ancestor declared, which is plain CSS
     * inheritance.
     */
    private var inheritedLineHeight: TextUnit = TextUnit.Unspecified

    /** [style] stamped with the publication's leading; see [CssStyle.withPublicationLineHeight]. */
    private fun lineHeightAnnotated(style: CssStyle): CssStyle {
        val annotated = style.withPublicationLineHeight(
            inheritedLineHeight = inheritedLineHeight,
            fontSize = textStyle.fontSize
        )
        style.paragraphStyle.lineHeight.takeIf { it.isSpecified }?.let { inheritedLineHeight = it }
        return annotated
    }

    /**
     * Computes a structural CFI-style path from this element up to (excluding) the body element.
     *
     * Android benchmark parity (app/src/main/assets/epub_reader.js
     * getCfiPathForElement): siblings are ELEMENT nodes only, text nodes are
     * folded into the trailing `:charOffset`. Including non-blank TextNodes
     * here shifted every `/4/...` step vs the legacy WebView and broke
     * cross-mode CFI resolution, so this stays element-only.
     *
     * The per-parent element-children lookup is cached: every element in a
     * chapter walks the same ancestor chain, and re-filtering each ancestor's
     * children made parsing quadratic on large documents (ANR traces).
     */
    private fun Element.getCfiPath(): String {
        val path = mutableListOf<Int>()
        var currentNode: Node? = this
        while (currentNode != null && (currentNode !is Element || currentNode.tagName() != "body")) {
            val parent = currentNode.parent() ?: break
            val children = cfiMeaningfulChildrenCache.getOrPut(parent) {
                parent.childNodes().filter { node -> node is Element }
            }
            val nodeIndex = children.indexOf(currentNode)
            if (nodeIndex == -1) {
                currentNode = parent
                continue
            }
            path.add(0, (nodeIndex * 2) + 2)
            currentNode = parent
        }
        path.add(0, 4)
        return "/" + path.joinToString("/")
    }

    private inline fun Element.anyChildElement(predicate: (Element) -> Boolean): Boolean {
        childNodes().forEach { child ->
            if (child is Element && predicate(child)) {
                return true
            }
        }
        return false
    }

    private fun Element.hasSemanticBlockDescendant(): Boolean {
        semanticBlockDescendantCache[this]?.let { return it }

        if (anyChildElement { child -> child.tagName().lowercase() in semanticBlockDescendantTags && !child.isInlineMathSpan() }) {
            semanticBlockDescendantCache[this] = true
            return true
        }

        val stack = ArrayDeque<Element>()
        stack.add(this)
        val expanded = IdentityHashMap<Element, Boolean>()

        while (stack.isNotEmpty()) {
            val current = stack.peekLast() ?: continue
            if (semanticBlockDescendantCache.containsKey(current)) {
                stack.removeLast()
                continue
            }

            if (expanded.put(current, true) == null) {
                current.childNodes().forEach { child ->
                    if (child is Element && !semanticBlockDescendantCache.containsKey(child)) {
                        stack.add(child)
                    }
                }
                continue
            }

            stack.removeLast()
            val hasSemanticDescendant = current.anyChildElement { child ->
                (child.tagName().lowercase() in semanticBlockDescendantTags && !child.isInlineMathSpan()) ||
                        semanticBlockDescendantCache[child] == true
            }
            semanticBlockDescendantCache[current] = hasSemanticDescendant
        }

        return semanticBlockDescendantCache[this] == true
    }

    /**
     * An inline element that the stylesheet promotes to a block box. Browsers
     * break the line before and after such a box, but this engine renders the
     * heading or paragraph it lives in as a single run, so the break has to be
     * written into the text. Block *tags* never reach here (they are parsed as
     * blocks), and `inline-block`/`inline-flex` stay on the line by definition.
     */
    private fun isBlockBreakingInlineElement(element: Element, inheritedStyle: CssStyle): Boolean {
        if (element.isBlock || element.tagName().lowercase() in nonRenderableHtmlTags) return false
        val display = getElementStyle(element, inheritedStyle.customProperties).display
        return display?.trim()?.lowercase() in blockBreakingInlineDisplays
    }

    /**
     * Cheap guard before computing an inline element's style: only a rule or an
     * inline style that declares `display` can promote it to a block box. Rules
     * are cached per element, so ordinary inline runs cost one lookup here.
     */
    private fun Element.mayDeclareDisplay(): Boolean {
        if (isBlock) return false
        if (attr("style").contains("display", ignoreCase = true)) return true
        return rulesForElement(this).any { rule -> rule.style.blockStyle.display != null }
    }

    private fun Element.isEffectivelySemanticBlock(): Boolean {
        if (isInlineMathSpan()) return false
        val tagName = tagName().lowercase()
        if (tagName in nonRenderableHtmlTags) return false
        return isBlock ||
                tagName in forcedStandaloneSemanticTags ||
                (!isBlock && hasSemanticBlockDescendant())
    }

    /** Inline math spans (`span.math-inline` from md4c `$...$`) ride inside paragraph text. */
    private fun Element.isInlineMathSpan(): Boolean {
        return tagName().lowercase() == "span" && "math-inline" in classNames()
    }

    private fun parseNodeToSemanticBlocks(
        element: Element,
        inheritedStyle: CssStyle,
        inheritedLinkHref: String? = null
    ): List<SemanticBlock> {
        // Keywords are resolved before the inheritance merge below, so
        // `color: inherit` cancels an author color instead of inheriting it as
        // a literal value.
        val elementOwnStyle = getElementStyle(element, inheritedStyle.customProperties)
            .resolveCssWideKeywords(inheritedStyle)
        val finalBlockStyle = elementOwnStyle.blockStyle.copy(
            listStyleType = elementOwnStyle.blockStyle.listStyleType ?: inheritedStyle.blockStyle.listStyleType,
            listStyleImage = elementOwnStyle.blockStyle.listStyleImage ?: inheritedStyle.blockStyle.listStyleImage,
            visibility = elementOwnStyle.blockStyle.visibility ?: inheritedStyle.blockStyle.visibility
        )

        val finalStyle = elementOwnStyle.copy(
            spanStyle = inheritedStyle.spanStyle.merge(elementOwnStyle.spanStyle),
            paragraphStyle = inheritedStyle.paragraphStyle.merge(elementOwnStyle.paragraphStyle),
            blockStyle = finalBlockStyle,
            fontFamilies = elementOwnStyle.fontFamilies.ifEmpty { inheritedStyle.fontFamilies },
            fontSize = if (elementOwnStyle.fontSize.isSpecified) elementOwnStyle.fontSize else inheritedStyle.fontSize,
            textTransform = elementOwnStyle.textTransform ?: inheritedStyle.textTransform,
            hyphens = elementOwnStyle.hyphens ?: inheritedStyle.hyphens,
            fontVariantNumeric = elementOwnStyle.fontVariantNumeric ?: inheritedStyle.fontVariantNumeric,
            textEmphasis = elementOwnStyle.textEmphasis ?: inheritedStyle.textEmphasis,
            whiteSpace = elementOwnStyle.whiteSpace ?: inheritedStyle.whiteSpace,
            // CSS-inherited properties browsers propagate from ancestors
            // (body/html writing modes, word breaking, word spacing). Without
            // these, vertical chapters lose their mode on plain paragraphs
            // and paginate/render as horizontal fallbacks.
            writingMode = elementOwnStyle.writingMode ?: inheritedStyle.writingMode,
            wordBreak = elementOwnStyle.wordBreak ?: inheritedStyle.wordBreak,
            wordSpacing = if (elementOwnStyle.wordSpacing.isSpecified) {
                elementOwnStyle.wordSpacing
            } else {
                inheritedStyle.wordSpacing
            },
            customProperties = inheritedStyle.customProperties + elementOwnStyle.customProperties
        ).resolveFontSizeAgainst(inheritedStyle).withResolvedFontFamily()

        if (finalStyle.display == "none") return emptyList()

        val linkHref = element.linkHrefOrNull() ?: inheritedLinkHref
        return elementToSemanticBlocks(element, finalStyle.withResolvedBlockResources(), linkHref)
    }

    private fun CssRule.matchesElement(element: Element, pseudoElement: String? = null): Boolean {
        if (element.tagName().lowercase() in nonRenderableHtmlTags) return false
        if (this.pseudoElement != pseudoElement) return false
        if (unsupportedSelectorCache.getOrPut(selector.selector) {
                selector.selector.hasUnsupportedPseudoElement()
            }
        ) return false
        // The compiled evaluator is cached per selector: QueryParser.parse re-lexes the selector
        // and allocates a new evaluator tree on every call, which dominated parse time on large
        // chapters because this check runs per element × candidate rule.
        val evaluator = try {
            compiledSelectorCache.getOrPut(selector.selector) { QueryParser.parse(selector.selector) }
        } catch (e: Selector.SelectorParseException) {
            HtmlParserLog.w(e, "Jsoup failed to parse selector '${selector.selector}'.")
            return false
        }
        return element.`is`(evaluator)
    }

    private fun rulesForElement(element: Element, pseudoElement: String? = null): List<CssRule> {
        val cacheKey = pseudoElement ?: NULL_PSEUDO_ELEMENT_CACHE_KEY
        matchedRulesCache[element]?.get(cacheKey)?.let { return it }

        val matchedRules = rulesLikelyToMatch(element).filter { it.matchesElement(element, pseudoElement) }
        matchedRulesCache.getOrPut(element) { mutableMapOf() }[cacheKey] = matchedRules
        return matchedRules
    }

    private fun rulesLikelyToMatch(element: Element): List<CssRule> {
        val tagName = element.tagName().lowercase()
        val candidateBuckets = ArrayList<List<CssRule>>(element.classNames().size + 3)
        sortedRuleBuckets.byTag[tagName]?.let(candidateBuckets::add)
        // HTML class names are case-insensitive, and this stylesheet is authored in
        // lowercase (user-agent `strong`, book `.noindent`): a document written
        // `class="NoIndent"` matched no bucket and silently dropped the rule.
        element.classNames().forEach { className ->
            sortedRuleBuckets.byClass[className.lowercase()]?.let(candidateBuckets::add)
        }
        element.id().takeIf { it.isNotBlank() }?.let { id ->
            sortedRuleBuckets.byId[id]?.let(candidateBuckets::add)
        }
        if (sortedRuleBuckets.otherComplex.isNotEmpty()) {
            candidateBuckets += sortedRuleBuckets.otherComplex
        }
        return mergeCssRuleBuckets(candidateBuckets)
    }

    private fun getElementStyle(element: Element, inheritedCustomProperties: Map<String, String> = emptyMap()): CssStyle {
        val baseStyle = rulesForElement(element).fold(CssStyle(customProperties = inheritedCustomProperties)) { acc, rule ->
            acc.merge(rule.style)
        }
        var elementStyle = baseStyle
        val inlineStyleAttribute = element.attr("style")
        if (inlineStyleAttribute.isNotBlank()) {
            val inlineStyle = CssParser.parseProperties(
                inlineStyleAttribute,
                textStyle.fontSize.value,
                density.density,
                constraints,
                onlyImportant = false,
                isDarkTheme = false,
                adaptThemeColors = adaptThemeColors,
                inheritedCustomProperties = elementStyle.customProperties
            )
            elementStyle = elementStyle.merge(inlineStyle)
            val inlineImportantStyle = CssParser.parseProperties(
                inlineStyleAttribute,
                textStyle.fontSize.value,
                density.density,
                constraints,
                onlyImportant = true,
                isDarkTheme = false,
                adaptThemeColors = adaptThemeColors,
                inheritedCustomProperties = elementStyle.customProperties
            )
            elementStyle = elementStyle.merge(inlineImportantStyle)
        }

        element.attr("align").takeIf { it.isNotBlank() }?.let { align ->
            val textAlign = when (align.lowercase()) {
                "center" -> TextAlign.Center; "right" -> TextAlign.End
                "justify" -> TextAlign.Justify; "left" -> TextAlign.Start
                else -> null
            }
            if (textAlign != null) {
                elementStyle = elementStyle.merge(CssStyle(paragraphStyle = ParagraphStyle(textAlign = textAlign)))
            }
        }
        return elementStyle
    }

    private fun getPseudoElementStyle(
        element: Element,
        pseudoElement: String,
        inheritedStyle: CssStyle
    ): CssStyle {
        val pseudoStyle = rulesForElement(element, pseudoElement).fold(CssStyle()) { acc, rule ->
            acc.merge(rule.style)
        }
        return inheritedStyle.pseudoInheritedBase().merge(pseudoStyle)
            .resolveCssWideKeywords(inheritedStyle)
            .withResolvedFontFamily()
    }

    /**
     * The style a box hands to the content it lays out. A box paints its own
     * background, borders, padding, margin and explicit sizes, so children must
     * not paint them a second time. Book CSS relies on this: a bubble inside a
     * window is transparent unless it declares its own background.
     */
    private fun CssStyle.withoutOwnBoxModel(): CssStyle = copy(
        blockStyle = blockStyle.copy(
            backgroundColor = Color.Unspecified,
            borderTop = null,
            borderRight = null,
            borderBottom = null,
            borderLeft = null,
            borderTopLeftRadius = 0.dp,
            borderTopRightRadius = 0.dp,
            borderBottomRightRadius = 0.dp,
            borderBottomLeftRadius = 0.dp,
            padding = BoxBorders(),
            margin = BoxBorders(),
            width = Dp.Unspecified,
            maxWidth = Dp.Unspecified,
            height = Dp.Unspecified,
            minWidth = Dp.Unspecified,
            minHeight = Dp.Unspecified,
            maxHeight = Dp.Unspecified
        )
    )

    /**
     * Base for a pseudo-element: it inherits the element's inherited properties
     * but owns its box. `display` and box properties are not inherited, and the
     * pseudo's own `display` initial value is `inline`, so the element's box must
     * be cleared instead of leaking into generated content.
     */
    private fun CssStyle.pseudoInheritedBase(): CssStyle =
        withoutOwnBoxModel().copy(
            display = null,
            blockStyle = blockStyle.copy(display = null, position = null, float = null, clear = null)
        )

    private fun CssStyle.withResolvedFontFamily(): CssStyle {
        if (spanStyle.fontFamily != null) return this
        val resolvedFontFamily = fontFamilies.asSequence()
            .mapNotNull { name ->
                val normalized = name.trim().lowercase()
                currentFontFamilyMap[normalized] ?: FontFamilyMapper.nameToFontFamily(normalized)
            }
            .firstOrNull()
            ?: return this
        return copy(spanStyle = spanStyle.copy(fontFamily = resolvedFontFamily))
    }

    /**
     * EPUB-specified `<rt>` font size as a fraction of the ruby base size.
     * Browsers honor author `rt` sizing; when the author specifies nothing
     * (or nothing resolvable) this returns null so renderers fall back to the
     * browser default scale instead of guessing.
     */
    private fun readingScaleForRt(rtOwnStyle: CssStyle, rubyStyle: CssStyle): Float? {
        if (!rtOwnStyle.fontSize.isSpecified) return null
        val resolved = rubyStyle.merge(rtOwnStyle).resolveFontSizeAgainst(rubyStyle)
        val rtSize = resolved.fontSize.takeIf { it.isSpecified && it.type != TextUnitType.Em }
            ?: return null
        val baseSize = rubyStyle.fontSize.takeIf { it.isSpecified && it.type != TextUnitType.Em }
            ?: textStyle.fontSize
        if (!baseSize.isSpecified || baseSize.value <= 0f) return null
        return (rtSize.value / baseSize.value).takeIf { it.isFinite() && it > 0f }
    }

    private fun CssStyle.resolveFontSizeAgainst(parent: CssStyle): CssStyle {
        if (!fontSize.isSpecified) return copy(fontSize = parent.fontSize)
        if (fontSize.type != TextUnitType.Em) return this
        val parentSize = parent.fontSize.takeIf { it.isSpecified && it.type != TextUnitType.Em }
            ?: textStyle.fontSize
        return copy(fontSize = (parentSize.value * fontSize.value).sp)
    }

    private fun firstCssUrl(value: String): String? {
        return cssUrlRegex.find(value)?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun CssStyle.withResolvedBlockResources(): CssStyle {
        val resolvedBackgroundImage = blockStyle.backgroundImage?.let { raw ->
            val url = firstCssUrl(raw) ?: raw.takeIf { !it.contains("(") } ?: return@let raw
            resolveImagePath(url) ?: raw
        }
        return if (resolvedBackgroundImage == blockStyle.backgroundImage) {
            this
        } else {
            copy(blockStyle = blockStyle.copy(backgroundImage = resolvedBackgroundImage))
        }
    }

    private fun elementToSemanticBlocks(
        element: Element,
        elementStyle: CssStyle,
        inheritedLinkHref: String?
    ): List<SemanticBlock> {
        val elementId = element.id().ifBlank { null }
        val cfi = element.getCfiPath()

        // Byzantine chant EPUBs commonly encode every syllable as an inline grid whose
        // first row is a neume and whose second row is its lyric. Flattening the nested
        // divs destroys that relationship, so retain it as two nested native flex
        // containers. The renderer recognizes the private display markers and lays the
        // outer container out as a wrapping flow of atomic, vertically stacked units.
        if (element.hasClass("hymn-score-canvas") && element.directChantUnits().isNotEmpty()) {
            return listOf(parseChantScore(element, elementStyle, inheritedLinkHref, elementId, cfi))
        }

        if (element.tagName().equals("br", ignoreCase = true)) {
            return listOf(SemanticSpacer(style = elementStyle, elementId = elementId, cfi = cfi, isExplicitLineBreak = true, blockIndex = nextBlockIndex++))
        }

        if (elementStyle.blockStyle.display == "flex") {
            // Reuse the container walker so anonymous text items and generated
            // content survive; flex children must not repaint the container box.
            val children = parseContainer(element, elementStyle.withoutOwnBoxModel(), inheritedLinkHref)
            return listOf(SemanticFlexContainer(children, elementStyle, elementId, cfi, blockIndex = nextBlockIndex++))
        }

        val result = when (val tagName = element.tagName().lowercase()) {
            "div", "header", "section", "article", "aside", "main", "footer", "nav", "figure",
            "blockquote", "address" -> {
                if (hasOwnBoxStyles(elementStyle)) {
                    val children = parseContainer(element, elementStyle.withoutOwnBoxModel(), inheritedLinkHref)
                    listOf(SemanticFlexContainer(children, elementStyle, elementId, cfi, blockIndex = nextBlockIndex++))
                } else {
                    val children = parseContainer(element, elementStyle, inheritedLinkHref)
                    foldMissingFigureContainer(element, elementStyle, elementId, cfi, children)
                        ?: children
                }
            }

            "svg" -> parseSvgElementToSemantic(element, elementStyle)?.let { listOf(it) } ?: emptyList()
            "table" -> parseTableElementToSemantic(element, elementStyle, inheritedLinkHref)?.let { listOf(it) } ?: emptyList()
            "math-placeholder" -> parseMathPlaceholderToSemantic(element, elementStyle)
            "img" -> parseImageElementToSemantic(element, elementStyle)?.let { listOf(it) } ?: emptyList()
            "p" -> {
                if (element.hasSemanticBlockDescendant()) {
                    parseContainer(element, elementStyle, inheritedLinkHref)
                } else {
                    textElementToSemanticParagraphs(element, elementStyle, inheritedLinkHref)
                }
            }
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val hasNonTextChildren = element.hasSemanticBlockDescendant()
                if (hasNonTextChildren) {
                    val level = tagName.substring(1).toIntOrNull() ?: 1
                    val fontSizeMultiplier = when (level) {
                        1 -> 1.5f; 2 -> 1.4f; 3 -> 1.3f; 4 -> 1.2f; 5 -> 1.1f; else -> 1.0f
                    }
                    val headerStyle = elementStyle.copy(
                        spanStyle = elementStyle.spanStyle.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (textStyle.fontSize.value * fontSizeMultiplier).sp
                        )
                    )

                    if (hasOwnBoxStyles(headerStyle)) {
                        val children = parseContainer(element, headerStyle.withoutOwnBoxModel(), inheritedLinkHref)
                        listOf(SemanticFlexContainer(children, headerStyle, elementId, cfi, blockIndex = nextBlockIndex++))
                    } else {
                        parseContainer(element, headerStyle, inheritedLinkHref)
                    }
                } else {
                    val (text, spans, rubies) = buildSemanticTextAndSpans(element, elementStyle, inheritedLinkHref)
                    if (text.isNotBlank()) {
                        val level = tagName.substring(1).toIntOrNull() ?: 1
                        listOf(SemanticHeader(level, text, spans, lineHeightAnnotated(elementStyle), elementId, cfi, blockIndex = nextBlockIndex++, rubies = rubies))
                    } else emptyList()
                }
            }
            "hr" -> listOf(SemanticSpacer(style = elementStyle, elementId = elementId, cfi = cfi, blockIndex = nextBlockIndex++))
            "ul", "ol" -> parseListElementToSemantic(element, elementStyle, inheritedLinkHref)
            else -> {
                val hasBlockDescendant = !element.isBlock && element.hasSemanticBlockDescendant()
                if (element.isBlock || hasBlockDescendant) {
                    parseContainer(element, elementStyle, inheritedLinkHref)
                } else {
                    val (text, spans, rubies) = buildSemanticTextAndSpans(element, elementStyle, inheritedLinkHref)
                    if (text.isNotBlank()) {
                        listOf(SemanticParagraph(text, spans, lineHeightAnnotated(elementStyle), elementId, cfi, blockIndex = nextBlockIndex++, rubies = rubies))
                    } else emptyList()
                }
            }
        }

        return if (elementId != null && result.isNotEmpty()) {
            val first = result.first()
            if (first.elementId == null) {
                listOf(first.withElementId(elementId)) + result.drop(1)
            } else result
        } else result
    }

    private fun parseChantScore(
        score: Element,
        scoreStyle: CssStyle,
        inheritedLinkHref: String?,
        elementId: String?,
        cfi: String
    ): SemanticFlexContainer {
        fun parseUnit(unit: Element): SemanticFlexContainer {
            val unitStyle = getElementStyle(unit, scoreStyle.customProperties)
            val inheritedUnitStyle = scoreStyle.merge(unitStyle)
                .resolveFontSizeAgainst(scoreStyle)
                .withResolvedFontFamily()
            val rows = listOfNotNull(
                unit.children().firstOrNull { it.hasClass("neume-slot") && it.hasClass("dichrom-neumes") }
                    ?: unit.children().firstOrNull { it.hasClass("neume-slot") },
                unit.children().firstOrNull { it.hasClass("lyric-slot") }
            ).flatMap { row ->
                var rowStyle = inheritedUnitStyle.merge(
                    getElementStyle(row, inheritedUnitStyle.customProperties)
                ).resolveFontSizeAgainst(inheritedUnitStyle).withResolvedFontFamily()
                if (row.hasClass("dichrom-neumes")) {
                    rowStyle = rowStyle.copy(
                        display = "block",
                        blockStyle = rowStyle.blockStyle.copy(display = "block")
                    )
                }
                textElementToSemanticParagraphs(row, rowStyle, inheritedLinkHref)
            }
            val underlineBefore = unit.children().any { it.hasClass("pre-underscore") && it.hasClass("activated") }
            val underlineAfter = unit.children().any { it.hasClass("post-underscore") && it.hasClass("activated") }
            return SemanticFlexContainer(
                children = rows,
                style = inheritedUnitStyle.copy(
                    blockStyle = inheritedUnitStyle.blockStyle.copy(
                        display = buildString {
                            append("reader-chant-unit")
                            if (underlineBefore) append(":before")
                            if (underlineAfter) append(":after")
                        },
                        flexDirection = "column"
                    )
                ),
                elementId = unit.id().ifBlank { null },
                cfi = unit.getCfiPath(),
                blockIndex = nextBlockIndex++
            )
        }
        val units = score.children().flatMap { child ->
            when {
                child.hasClass("drop-cap-visual") -> {
                    val dropCapStyle = scoreStyle.merge(getElementStyle(child, scoreStyle.customProperties))
                        .resolveFontSizeAgainst(scoreStyle)
                        .withResolvedFontFamily()
                    listOf(
                        SemanticFlexContainer(
                            children = textElementToSemanticParagraphs(child, dropCapStyle, inheritedLinkHref),
                            style = dropCapStyle.copy(
                                blockStyle = dropCapStyle.blockStyle.copy(display = "reader-chant-dropcap", flexDirection = "column")
                            ),
                            elementId = child.id().ifBlank { null },
                            cfi = child.getCfiPath(),
                            blockIndex = nextBlockIndex++
                        )
                    )
                }
                child.hasClass("chant-unit") -> listOf(parseUnit(child))
                child.hasClass("non-breaking") -> {
                    val grouped = child.children().filter { it.hasClass("chant-unit") }.map(::parseUnit)
                    listOf(
                        SemanticFlexContainer(
                            children = grouped,
                            style = scoreStyle.copy(
                                blockStyle = scoreStyle.blockStyle.copy(
                                    display = "reader-chant-nonbreaking",
                                    flexDirection = "row",
                                    pageBreakInsideAvoid = true
                                )
                            ),
                            elementId = child.id().ifBlank { null },
                            cfi = child.getCfiPath(),
                            blockIndex = nextBlockIndex++
                        )
                    )
                }
                else -> emptyList()
            }
        }
        return SemanticFlexContainer(
            children = units,
            style = scoreStyle.copy(
                blockStyle = scoreStyle.blockStyle.copy(
                    display = "reader-chant-flow",
                    flexDirection = "row",
                    pageBreakInsideAvoid = false
                )
            ),
            elementId = elementId,
            cfi = cfi,
            blockIndex = nextBlockIndex++
        )
    }

    private fun Element.directChantUnits(): List<Element> = children().flatMap { child ->
        when {
            child.hasClass("chant-unit") -> listOf(child)
            child.hasClass("non-breaking") -> child.children().filter { it.hasClass("chant-unit") }
            else -> emptyList()
        }
    }

    private fun textElementToSemanticParagraphs(
        element: Element,
        style: CssStyle,
        inheritedLinkHref: String?
    ): List<SemanticBlock> {
        val textChunks = buildSemanticTextAndSpanChunksFromNodes(
            nodes = element.childNodes(),
            rootStyle = style,
            rootElement = element,
            inheritedLinkHref = inheritedLinkHref
        )
        val elementId = element.id().ifBlank { null }
        val cfi = element.getCfiPath()
        return textChunks.mapIndexedNotNull { chunkIndex, chunk ->
            if (chunk.text.isBlank()) {
                null
            } else {
                SemanticParagraph(
                    text = chunk.text,
                    spans = chunk.spans,
                    style = lineHeightAnnotated(style),
                    elementId = elementId.takeIf { chunkIndex == 0 },
                    cfi = cfi,
                    startCharOffsetInSource = chunk.startCharOffsetInSource,
                    blockIndex = nextBlockIndex++,
                    rubies = chunk.rubies
                )
            }
        }
    }

    /** Container display values that make `::before`/`::after` generate their own block. */
    private val blockLevelPseudoDisplays = setOf("block", "flex", "grid", "table", "list-item", "flow-root")

    private fun CssStyle.isBlockLevelPseudoDisplay(): Boolean =
        display?.trim()?.lowercase() in blockLevelPseudoDisplays

    /**
     * Materializes a container's `::before`/`::after` declaration together with the
     * style it renders in. Returns null when the pseudo has no content or is hidden.
     */
    private fun generatedPseudoText(
        element: Element,
        inheritedStyle: CssStyle,
        pseudoElement: String
    ): Pair<String, CssStyle>? {
        val pseudoStyle = getPseudoElementStyle(element, pseudoElement, inheritedStyle)
        if (pseudoStyle.display == "none") return null
        val raw = materializeCssGeneratedContent(pseudoStyle.content) { attribute ->
            element.attr(attribute).ifBlank { null }
        } ?: return null
        val collapsed = when (pseudoStyle.whiteSpace) {
            "pre", "pre-wrap", "break-spaces" -> raw
            else -> raw.replace(whiteSpaceCollapseRegex, " ")
        }.trim()
        if (collapsed.isEmpty()) return null
        val transformed = when (pseudoStyle.textTransform) {
            "uppercase" -> collapsed.uppercase()
            "lowercase" -> collapsed.lowercase()
            "capitalize" -> collapsed.capitalizeWords()
            else -> collapsed
        }
        return transformed.takeIf { it.isNotBlank() }?.let { it to pseudoStyle }
    }

    private fun generatedPseudoParagraph(
        pseudoElement: String,
        text: String,
        pseudoStyle: CssStyle,
        inheritedStyle: CssStyle
    ): SemanticParagraph {
        val resolvedStyle = pseudoStyle.resolveFontSizeAgainst(inheritedStyle).withResolvedFontFamily()
        return SemanticParagraph(
            text = text,
            spans = listOf(
                SemanticSpan(
                    start = 0,
                    end = text.length,
                    style = resolvedStyle,
                    linkHref = null,
                    tag = "::$pseudoElement",
                    elementId = null
                )
            ),
            // Generated content is not part of the source text, so it carries no
            // element id or CFI: anchors keep pointing at the element's own text.
            style = lineHeightAnnotated(resolvedStyle),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = 0,
            blockIndex = nextBlockIndex++
        )
    }

    private fun parseContainer(
        element: Element,
        style: CssStyle,
        inheritedLinkHref: String? = null
    ): List<SemanticBlock> {
        val children = mutableListOf<SemanticBlock>()
        val textNodesBuffer = mutableListOf<Node>()
        val linkHref = element.linkHrefOrNull() ?: inheritedLinkHref

        // Container ::before/::after were dropped entirely: only inline elements
        // and paragraph bodies emitted generated content. Block-level generated
        // text becomes its own block above the children; inline generated text
        // joins the first/last text run of the container.
        val beforePseudo = generatedPseudoText(element, style, "before")
        val afterPseudo = generatedPseudoText(element, style, "after")
        val blockBeforePseudo = beforePseudo?.takeIf { it.second.isBlockLevelPseudoDisplay() }
        val blockAfterPseudo = afterPseudo?.takeIf { it.second.isBlockLevelPseudoDisplay() }
        blockBeforePseudo?.let {
            children.add(generatedPseudoParagraph("before", it.first, it.second, style))
        }
        var attachInlineBefore = beforePseudo != null && blockBeforePseudo == null
        val attachInlineAfter = afterPseudo != null && blockAfterPseudo == null

        fun flushTextBuffer(
            attachGeneratedBefore: Boolean = false,
            attachGeneratedAfter: Boolean = false
        ) {
            if (textNodesBuffer.isEmpty() && !attachGeneratedBefore && !attachGeneratedAfter) return
            val textChunks = buildSemanticTextAndSpanChunksFromNodes(
                nodes = textNodesBuffer,
                rootStyle = style,
                rootElement = element.takeIf { attachGeneratedBefore || attachGeneratedAfter },
                inheritedLinkHref = linkHref,
                includeGeneratedBefore = attachGeneratedBefore,
                includeGeneratedAfter = attachGeneratedAfter
            )
            val containerElementId = element.id().ifBlank { null }
            val containerCfi = element.getCfiPath()
            textChunks.forEachIndexed { chunkIndex, chunk ->
                if (chunk.text.isBlank()) return@forEachIndexed

                children.add(
                    SemanticParagraph(
                        text = chunk.text,
                        spans = chunk.spans,
                        style = lineHeightAnnotated(style),
                        elementId = containerElementId.takeIf { chunkIndex == 0 },
                        cfi = containerCfi,
                        startCharOffsetInSource = chunk.startCharOffsetInSource,
                        blockIndex = nextBlockIndex++,
                        rubies = chunk.rubies
                    )
                )
            }
            textNodesBuffer.clear()
        }

        element.childNodes().forEach { node ->
            if (node is Element) {
                // A stylesheet can promote an inline tag to a block box
                // (`blockquote cite { display: block }` in every Standard Ebooks
                // title, `<a style="display:block">` chapter links). Those carry
                // their own alignment and margins, so buffering their text into
                // the container's paragraph silently dropped the book's layout:
                // an epigraph's `cite` lost its right alignment.
                val isEffectivelyBlock = node.isEffectivelySemanticBlock() ||
                    (node.mayDeclareDisplay() && isBlockBreakingInlineElement(node, style))

                if (isEffectivelyBlock) {
                    flushTextBuffer(attachGeneratedBefore = attachInlineBefore)
                    attachInlineBefore = false
                    children.addAll(parseNodeToSemanticBlocks(node, style, linkHref))
                } else {
                    textNodesBuffer.add(node)
                }
            } else {
                textNodesBuffer.add(node)
            }
        }

        flushTextBuffer(attachGeneratedBefore = attachInlineBefore, attachGeneratedAfter = attachInlineAfter)
        blockAfterPseudo?.let {
            children.add(generatedPseudoParagraph("after", it.first, it.second, style))
        }
        return children
    }

    private fun buildSemanticTextAndSpans(
        rootElement: Element,
        rootStyle: CssStyle,
        inheritedLinkHref: String? = null,
        excludedNodes: Set<Node> = emptySet()
    ): Triple<String, List<SemanticSpan>, List<SemanticRuby>> {
        val (text, spans, rubies) = buildSemanticTextAndSpansFromNodes(
            rootElement.childNodes(),
            rootStyle,
            rootElement,
            inheritedLinkHref,
            excludedNodes
        )
        return Triple(text, applyFirstLetterPseudoStyle(rootElement, rootStyle, text, spans), rubies)
    }

    /**
     * Applies `::first-letter` pseudo-element styling to the first non-whitespace grapheme.
     * CSS applies the pseudo element to the first letter including any preceding punctuation;
     * leading whitespace is skipped, matching the common browser behavior for indented text.
     */
    private fun applyFirstLetterPseudoStyle(
        element: Element?,
        inheritedStyle: CssStyle,
        text: String,
        spans: List<SemanticSpan>
    ): List<SemanticSpan> {
        if (element == null || text.isEmpty()) return spans
        if (rulesForElement(element, "first-letter").isEmpty()) return spans
        val styleStart = text.indexOfFirst { !it.isWhitespace() }
        if (styleStart < 0 || styleStart + 1 > text.length) return spans
        val firstLetterStyle = getPseudoElementStyle(element, "first-letter", inheritedStyle)

        val result = spans.toMutableList()
        val coveringIndex = result.indexOfFirst { it.start <= styleStart && it.end >= styleStart + 1 }
        if (coveringIndex >= 0) {
            val covering = result[coveringIndex]
            result[coveringIndex] = if (covering.end > styleStart + 1) {
                val head = covering.copy(
                    end = styleStart + 1,
                    style = covering.style.merge(firstLetterStyle)
                )
                val tail = covering.copy(start = styleStart + 1)
                result.add(coveringIndex + 1, tail)
                head
            } else {
                covering.copy(style = covering.style.merge(firstLetterStyle))
            }
        } else {
            result += SemanticSpan(
                start = styleStart,
                end = styleStart + 1,
                style = firstLetterStyle,
                tag = "::first-letter",
                elementId = element.id().ifBlank { null }
            )
        }
        return result
    }

    private fun buildSemanticTextAndSpansFromNodes(
        nodes: List<Node>,
        rootStyle: CssStyle,
        rootElement: Element? = null,
        inheritedLinkHref: String? = null,
        excludedNodes: Set<Node> = emptySet()
    ): Triple<String, List<SemanticSpan>, List<SemanticRuby>> {
        val chunks = buildSemanticTextAndSpanChunksFromNodes(
            nodes,
            rootStyle,
            rootElement,
            inheritedLinkHref,
            excludedNodes
        )
        val firstChunk = chunks.firstOrNull() ?: return Triple("", emptyList(), emptyList())
        return Triple(firstChunk.text, firstChunk.spans, firstChunk.rubies)
    }

    private fun buildSemanticTextAndSpanChunksFromNodes(
        nodes: List<Node>,
        rootStyle: CssStyle,
        rootElement: Element? = null,
        inheritedLinkHref: String? = null,
        excludedNodes: Set<Node> = emptySet(),
        includeGeneratedBefore: Boolean = true,
        includeGeneratedAfter: Boolean = true
    ): List<SemanticTextChunk> {
        val textBuilder = StringBuilder()
        val spans = mutableListOf<SemanticSpan>()
        val rubyRuns = mutableListOf<SemanticRuby>()
        val chunks = mutableListOf<SemanticTextChunk>()
        val activeSpans = mutableListOf<ActiveSemanticSpan>()
        var currentChunkStartOffset = 0

        fun addSpan(
            start: Int,
            end: Int,
            style: CssStyle,
            linkHref: String?,
            tag: String,
            elementId: String?,
            mathSvg: String? = null
        ) {
            if (start < end || elementId != null) {
                spans.add(
                    SemanticSpan(
                        start = start.coerceAtLeast(0),
                        end = end.coerceAtLeast(start),
                        style = style,
                        linkHref = linkHref,
                        tag = tag,
                        elementId = elementId,
                        mathSvg = mathSvg
                    )
                )
            }
        }

        fun trimTrailingWhitespace(
            text: String,
            sourceSpans: List<SemanticSpan>,
            sourceRubies: List<SemanticRuby>
        ): Triple<String, List<SemanticSpan>, List<SemanticRuby>> {
            var newLength = text.length
            while (newLength > 0 && text[newLength - 1].isWhitespace()) {
                newLength--
            }

            if (newLength == text.length) return Triple(text, sourceSpans.toList(), sourceRubies.toList())

            val adjustedSpans = sourceSpans.mapNotNull { span ->
                if (span.start >= newLength) {
                    null
                } else if (span.end > newLength) {
                    span.copy(end = newLength)
                } else {
                    span
                }
            }
            val adjustedRubies = sourceRubies.mapNotNull { ruby ->
                if (ruby.baseStart >= newLength) {
                    null
                } else if (ruby.baseEnd > newLength) {
                    ruby.copy(baseEnd = newLength)
                } else {
                    ruby
                }
            }
            return Triple(text.substring(0, newLength), adjustedSpans, adjustedRubies)
        }

        fun flushChunk(trimTrailing: Boolean) {
            if (textBuilder.isEmpty()) return

            activeSpans.forEach { active ->
                addSpan(
                    start = active.startInChunk,
                    end = textBuilder.length,
                    style = active.style,
                    linkHref = active.linkHref,
                    tag = active.tag,
                    elementId = active.elementId
                )
            }

            if (!inheritedLinkHref.isNullOrBlank()) {
                addSpan(
                    start = 0,
                    end = textBuilder.length,
                    style = rootStyle,
                    linkHref = inheritedLinkHref,
                    tag = "a",
                    elementId = rootElement?.id()?.ifBlank { null }
                )
            }

            val rawText = textBuilder.toString()
            val rawLength = rawText.length
            val (trimmedText, trimmedSpans, trimmedRubies) = if (trimTrailing) {
                trimTrailingWhitespace(rawText, spans, rubyRuns)
            } else {
                Triple(rawText, spans.toList(), rubyRuns.toList())
            }
            if (trimmedText.isNotBlank()) {
                chunks.add(
                    SemanticTextChunk(
                        text = trimmedText,
                        spans = trimmedSpans,
                        startCharOffsetInSource = currentChunkStartOffset,
                        rubies = trimmedRubies
                    )
                )
            }

            currentChunkStartOffset += rawLength
            textBuilder.clear()
            spans.clear()
            rubyRuns.clear()
            activeSpans.forEach { it.startInChunk = 0 }
        }

        fun appendText(text: String) {
            var offset = 0
            while (offset < text.length) {
                if (textBuilder.length >= MAX_SEMANTIC_TEXT_BLOCK_CHARS) {
                    flushChunk(trimTrailing = false)
                }
                val available = (MAX_SEMANTIC_TEXT_BLOCK_CHARS - textBuilder.length).coerceAtLeast(1)
                val end = (offset + available).coerceAtMost(text.length)
                textBuilder.append(text, offset, end)
                offset = end
                if (textBuilder.length >= MAX_SEMANTIC_TEXT_BLOCK_CHARS) {
                    flushChunk(trimTrailing = false)
                }
            }
        }

        /**
         * Starts a new line inside the run being built. Whitespace already at the
         * end of the buffer is dropped so a `<span style="display:block">`
         * that follows a space does not leave a trailing space on the previous
         * line; a newline is already a line break, so it is not doubled.
         */
        fun appendLineBreak() {
            while (textBuilder.isNotEmpty() && textBuilder.last().isWhitespace()) {
                textBuilder.setLength(textBuilder.length - 1)
            }
            if (textBuilder.isNotEmpty() && textBuilder.last() != '\n') textBuilder.append('\n')
        }

        fun normalizeTextForWhiteSpace(rawText: String, whiteSpace: String?): String {
            return when (whiteSpace) {
                "pre", "pre-wrap", "break-spaces" -> rawText
                "pre-line" -> rawText.replace(preLineWhiteSpaceCollapseRegex, " ")
                else -> rawText.replace(whiteSpaceCollapseRegex, " ")
            }
        }

        fun appendTransformedText(rawText: String, style: CssStyle) {
            val normalizedText = normalizeTextForWhiteSpace(rawText, style.whiteSpace)
            var start = 0
            while (start < normalizedText.length) {
                val end = (start + TEXT_APPEND_SLICE_CHARS).coerceAtMost(normalizedText.length)
                val normalizedSlice = buildString(end - start) {
                    for (i in start until end) {
                        append(if (normalizedText[i] == '\n' && style.whiteSpace !in listOf("pre", "pre-wrap", "pre-line", "break-spaces")) ' ' else normalizedText[i])
                    }
                }
                val transformedSlice = when (style.textTransform) {
                    "uppercase" -> normalizedSlice.uppercase()
                    "lowercase" -> normalizedSlice.lowercase()
                    "capitalize" -> normalizedSlice.capitalizeWords()
                    else -> normalizedSlice
                }
                appendText(transformedSlice)
                start = end
            }
        }

        fun appendGeneratedContent(element: Element, inheritedStyle: CssStyle, pseudoElement: String) {
            val generatedStyle = getPseudoElementStyle(element, pseudoElement, inheritedStyle)
            if (generatedStyle.display == "none") return
            val text = materializeCssGeneratedContent(generatedStyle.content) { attribute ->
                element.attr(attribute).ifBlank { null }
            } ?: return
            val start = textBuilder.length
            appendTransformedText(text, generatedStyle)
            val end = textBuilder.length
            addSpan(start, end, generatedStyle, null, "::$pseudoElement", element.id().ifBlank { null })
        }

        fun appendInlineMathSpan(element: Element, inheritedStyle: CssStyle) {
            val svgContent = element.selectFirst("svg")?.outerHtml() ?: return
            if (textBuilder.length >= MAX_SEMANTIC_TEXT_BLOCK_CHARS) {
                flushChunk(trimTrailing = false)
            }
            val style = inheritedStyle
            val start = textBuilder.length
            appendText(MATH_PLACEHOLDER_CHAR)
            val end = textBuilder.length
            addSpan(
                start = start,
                end = end,
                style = style,
                linkHref = null,
                tag = "span.math",
                elementId = element.id().ifBlank { null },
                mathSvg = svgContent
            )
        }

        /**
         * Shared inline-element body: merges [element]'s style, pushes an
         * [ActiveSemanticSpan], recurses into children via [recurse] and pops
         * the span. Returns the appended text range, or null when empty.
         */
        fun processElementBody(
            element: Element,
            inheritedStyle: CssStyle,
            tag: String,
            newStyle: CssStyle,
            href: String?,
            elementId: String?,
            recurse: (Node, CssStyle) -> Unit
        ): IntRange? {
            val activeSpan = ActiveSemanticSpan(
                startInChunk = textBuilder.length,
                style = newStyle,
                linkHref = href,
                tag = tag,
                elementId = elementId
            )
            activeSpans.add(activeSpan)
            appendGeneratedContent(element, newStyle, "before")
            element.childNodes().forEach { recurse(it, newStyle) }
            appendGeneratedContent(element, newStyle, "after")
            activeSpans.removeAt(activeSpans.lastIndex)
            val endIndex = textBuilder.length

            // Capture span if it has content OR if it has an ID (anchor)
            addSpan(
                start = activeSpan.startInChunk,
                end = endIndex,
                style = newStyle,
                linkHref = href,
                tag = tag,
                elementId = elementId
            )
            return if (endIndex > activeSpan.startInChunk) {
                activeSpan.startInChunk until endIndex
            } else {
                null
            }
        }

        // Local functions cannot forward-reference each other, so the ruby
        // branch below is reached through this reference (assigned after both
        // declarations); the ruby parser itself recurses via ::processNode,
        // which is a legal backward reference from its position.
        lateinit var processRubyFn: (Element, CssStyle) -> Unit

        fun processNode(node: Node, inheritedStyle: CssStyle) {
            if (node in excludedNodes) return
            when (node) {
                is TextNode -> {
                    appendTransformedText(node.wholeText, inheritedStyle)
                }
                is Element -> {
                    val tagName = node.tagName().lowercase()
                    if (tagName == "br") {
                        appendText("\n"); return
                    }
                    // An inline element promoted to a block box breaks the line
                    // before and after itself (CSS 2.1 anonymous block boxes).
                    // Books split a heading into `<span class="ti-first">` /
                    // `<span class="ti-second">` blocks to get two lines, so
                    // without this the parts join into one run.
                    if (isBlockBreakingInlineElement(node, inheritedStyle)) appendLineBreak()
                    // `<rp>` fallback parens are only meaningful without ruby
                    // support; this engine renders ruby itself, so skip them.
                    if (tagName == "rp") return
                    if (tagName in nonRenderableHtmlTags) return
                    if (node.isInlineMathSpan()) {
                        appendInlineMathSpan(node, inheritedStyle); return
                    }
                    if (tagName == "ruby") {
                        processRubyFn(node, inheritedStyle)
                        return
                    }
                    val currentElementStyle = getElementStyle(node, inheritedStyle.customProperties)
                    val newStyle = inheritedStyle.merge(currentElementStyle)
                        .resolveFontSizeAgainst(inheritedStyle)
                        .withResolvedFontFamily()
                    if (newStyle.display == "none") return
                    val href = node.linkHrefOrNull()
                        ?: activeSpans.asReversed().firstOrNull { !it.linkHref.isNullOrBlank() }?.linkHref
                        ?: inheritedLinkHref
                    val breaksBlock = isBlockBreakingInlineElement(node, inheritedStyle)
                    if (breaksBlock) appendLineBreak()
                    processElementBody(node, inheritedStyle, tagName, newStyle, href, node.id().ifBlank { null }, ::processNode)
                    if (breaksBlock) appendLineBreak()
                }
            }
        }

        /**
         * `<ruby>` pairing: base segments (`<rb>` elements or bare text)
         * followed by their `<rt>` reading. Only base text enters the flow;
         * readings are recorded as [SemanticRuby] runs. `<rp>` fallback parens
         * are skipped: this engine renders ruby itself.
         */
        fun processRubyElement(element: Element, inheritedStyle: CssStyle) {
            if (textBuilder.length >= MAX_SEMANTIC_TEXT_BLOCK_CHARS - RUBY_CHUNK_FLUSH_GUARD_CHARS) {
                flushChunk(trimTrailing = false)
            }
            val rubyStyle = inheritedStyle.merge(getElementStyle(element, inheritedStyle.customProperties))
                .resolveFontSizeAgainst(inheritedStyle)
                .withResolvedFontFamily()
            if (rubyStyle.display == "none") return
            val href = element.linkHrefOrNull()
                ?: activeSpans.asReversed().firstOrNull { !it.linkHref.isNullOrBlank() }?.linkHref
                ?: inheritedLinkHref
            val elementId = element.id().ifBlank { null }
            val rubySpan = ActiveSemanticSpan(
                startInChunk = textBuilder.length,
                style = rubyStyle,
                linkHref = href,
                tag = "ruby",
                elementId = elementId
            )
            activeSpans.add(rubySpan)
            appendGeneratedContent(element, rubyStyle, "before")
            val pendingBases = mutableListOf<IntRange>()
            fun commitReading(reading: String, readingScale: Float? = null) {
                if (reading.isBlank() || pendingBases.isEmpty()) {
                    pendingBases.clear()
                    return
                }
                val start = pendingBases.first().first
                val end = pendingBases.last().last + 1
                if (start < end) {
                    rubyRuns.add(
                        SemanticRuby(
                            baseStart = start,
                            baseEnd = end,
                            reading = reading,
                            readingScale = readingScale
                        )
                    )
                }
                pendingBases.clear()
            }
            element.childNodes().forEach { child ->
                if (child in excludedNodes) return@forEach
                when {
                    child is TextNode -> {
                        val start = textBuilder.length
                        appendTransformedText(child.wholeText, rubyStyle)
                        if (textBuilder.length > start) {
                            pendingBases.add(start until textBuilder.length)
                        }
                    }
                    child is Element && child.tagName().lowercase() == "rt" -> {
                        val rtOwnStyle = getElementStyle(child, rubyStyle.customProperties)
                        if (rtOwnStyle.blockStyle.display == "none") {
                            // Hidden readings contribute nothing; bases stay plain text.
                            pendingBases.clear()
                        } else {
                            commitReading(child.text(), readingScaleForRt(rtOwnStyle, rubyStyle))
                        }
                    }
                    child is Element && child.tagName().lowercase() == "rp" -> {
                        // Fallback parens for non-ruby agents; skipped, not rendered.
                    }
                    child is Element -> {
                        val baseStyle = rubyStyle.merge(getElementStyle(child, rubyStyle.customProperties))
                            .resolveFontSizeAgainst(rubyStyle)
                            .withResolvedFontFamily()
                        if (baseStyle.display != "none") {
                            val baseTag = child.tagName().lowercase()
                            val baseHref = child.linkHrefOrNull() ?: href
                            processElementBody(
                                child, rubyStyle, baseTag, baseStyle, baseHref,
                                child.id().ifBlank { null }, ::processNode
                            )?.let { pendingBases.add(it) }
                        }
                    }
                }
            }
            // Trailing bases without a reading stay plain base text.
            pendingBases.clear()
            appendGeneratedContent(element, rubyStyle, "after")
            activeSpans.removeAt(activeSpans.lastIndex)
            addSpan(
                start = rubySpan.startInChunk,
                end = textBuilder.length,
                style = rubyStyle,
                linkHref = href,
                tag = "ruby",
                elementId = elementId
            )
        }

        processRubyFn = ::processRubyElement

        if (includeGeneratedBefore) {
            rootElement?.let { appendGeneratedContent(it, rootStyle, "before") }
        }
        nodes.forEach { processNode(it, rootStyle) }
        if (includeGeneratedAfter) {
            rootElement?.let { appendGeneratedContent(it, rootStyle, "after") }
        }
        flushChunk(trimTrailing = true)
        return chunks
    }

    private data class ActiveSemanticSpan(
        var startInChunk: Int,
        val style: CssStyle,
        val linkHref: String?,
        val tag: String,
        val elementId: String?
    )

    private fun parseMathPlaceholderToSemantic(element: Element, style: CssStyle): List<SemanticBlock> {
        val uniqueId = element.id()
        val svgContent = mathSvgCache[uniqueId]
        val altText = element.attr("alttext").ifBlank { "Equation" }
        var svgWidth: String? = null
        var svgHeight: String? = null
        var svgViewBox: String? = null
        if (svgContent != null) {
            val svgDoc = Jsoup.parse(svgContent)
            svgDoc.getElementsByTag("svg").firstOrNull()?.let {
                svgWidth = it.attr("width")
                svgHeight = it.attr("height")
                svgViewBox = it.attr("viewBox")
            }
        }
        return listOf(
            SemanticMath(
                svgContent, altText, svgWidth, svgHeight, svgViewBox,
                isFromMathJax = true, style = style,
                elementId = element.id().ifBlank { null }, cfi = element.getCfiPath(), blockIndex = nextBlockIndex++
            )
        )
    }

    private fun parseSvgElementToSemantic(svgElement: Element, style: CssStyle): SemanticBlock? {
        val children = svgElement.children()
        val imageElement = children.firstOrNull()?.takeIf { children.size == 1 && it.tagName() == "image" }

        if (imageElement != null) {
            HtmlParserLog.d("Detected SVG acting as a wrapper for an image. Parsing as SemanticImage.")
            val href = imageElement.attr("href").ifBlank { imageElement.attr("xlink:href") }
            if (href.isBlank()) return null

            val imagePath = resolveImagePath(href) ?: return null

            val (width, height) = imageDimensionsCache[imagePath]
                ?: resourceResolver.imageDimensions(imagePath)
                ?: Pair(null, null)

            return SemanticImage(
                path = imagePath,
                altText = svgElement.getElementsByTag("title").firstOrNull()?.text() ?: "Cover Image",
                intrinsicWidth = width,
                intrinsicHeight = height,
                style = style,
                elementId = svgElement.id().ifBlank { null },
                cfi = svgElement.getCfiPath(),
                blockIndex = nextBlockIndex++
            )
        }

        HtmlParserLog.d("Parsing genuine SVG content into SemanticMath block.")
        val title = svgElement.getElementsByTag("title").firstOrNull()?.text()
        val desc = svgElement.getElementsByTag("desc").firstOrNull()?.text()
        val altText = title ?: desc ?: "SVG Image"

        return SemanticMath(
            svgContent = svgElement.outerHtml(),
            altText = altText,
            style = style,
            elementId = svgElement.id().ifBlank { null },
            cfi = svgElement.getCfiPath(),
            svgWidth = svgElement.attr("width").ifBlank { null },
            svgHeight = svgElement.attr("height").ifBlank { null },
            svgViewBox = svgElement.attr("viewBox").ifBlank { null },
            isFromMathJax = false,
            blockIndex = nextBlockIndex++
        )
    }

    private fun parseImageElementToSemantic(element: Element, style: CssStyle): SemanticBlock? {
        val src = element.attr("src")
        if (src.isBlank()) return null

        val imagePath = resolveImagePath(src) ?: return null

        if (imagePath.substringAfterLast('.', "").equals("svg", ignoreCase = true)) {
            return try {
                val svgContent = resourceResolver.readText(imagePath) ?: return null
                val svgElement = Jsoup.parseBodyFragment(svgContent).body().children().firstOrNull()
                svgElement?.let { parseSvgElementToSemantic(it, style) }
            } catch (e: Exception) {
                HtmlParserLog.e(e, "Failed to read SVG from <img> tag: $imagePath")
                null
            }
        }

        val (width, height) = imageDimensionsCache[imagePath]
            ?: resourceResolver.imageDimensions(imagePath)
            ?: Pair(null, null)

        return SemanticImage(
            path = imagePath,
            altText = element.attr("alt"),
            intrinsicWidth = width,
            intrinsicHeight = height,
            style = style,
            elementId = element.id().ifBlank { null },
            cfi = element.getCfiPath(),
            blockIndex = nextBlockIndex++
        )
    }

    private fun resolveImagePath(src: String): String? {
        if (src.isBlank()) return null
        return resourceResolver.resolvePath(chapterAbsPath, extractionBasePath, src)
    }

    /**
     * Folds an image-less figure (ebookmaker `<span id="img_...">` marker, no `<img>`) into a
     * single missing-figure placeholder. The placeholder borrows the first text block's
     * source offset so page clipping and text-range locators keep working, and replaces the
     * container's caption/page-ref paragraphs so the caption does not render twice.
     * Returns null when this is not a missing-figure container.
     */
    private fun foldMissingFigureContainer(
        element: Element,
        elementStyle: CssStyle,
        elementId: String?,
        cfi: String?,
        children: List<SemanticBlock>
    ): List<SemanticBlock>? {
        val tag = element.tagName().lowercase()
        if (tag != "figure" && !element.hasClass("figcenter")) return null
        if (element.select("img").isNotEmpty()) return null
        val marker = element.select("span[id]").firstOrNull { it.id().isEbookmakerImageMarkerId() }
            ?: return null
        if (children.any { it is SemanticTable || it is SemanticImage || it is SemanticList || it is SemanticFlexContainer }) {
            return null
        }
        val caption = element.select("span.caption").firstOrNull()?.text()?.takeIf { it.isNotBlank() }
            ?: marker.text().takeIf { it.isNotBlank() }
        val anchor = children.filterIsInstance<SemanticTextBlock>().firstOrNull()
        return listOf(
            SemanticParagraph(
                text = readerMissingFigureText(caption),
                spans = emptyList(),
                style = lineHeightAnnotated(elementStyle.withReaderMissingFigure()),
                elementId = elementId ?: marker.id().ifBlank { null },
                cfi = cfi,
                startCharOffsetInSource = anchor?.startCharOffsetInSource ?: 0,
                blockIndex = nextBlockIndex++
            )
        )
    }

    private fun parseListElementToSemantic(
        listElement: Element,
        listStyle: CssStyle,
        inheritedLinkHref: String?
    ): List<SemanticBlock> {
        val isOrdered = listElement.tagName().lowercase() == "ol"
        fun parseItems(element: Element, inheritedStyle: CssStyle): List<SemanticListItem> {
            val ordered = element.tagName().equals("ol", ignoreCase = true)
            val listType = inheritedStyle.blockStyle.listStyleType
            var ordinal = element.attr("start").toIntOrNull() ?: 1
            return element.children().flatMap { child ->
                if (!child.tagName().equals("li", ignoreCase = true)) return@flatMap emptyList()
                val itemStyle = inheritedStyle
                    .merge(getElementStyle(child, inheritedStyle.customProperties))
                    .withResolvedFontFamily()
                    .withResolvedBlockResources()
                val nestedLists = child.children().filter { nested ->
                    nested.tagName().equals("ol", true) || nested.tagName().equals("ul", true)
                }
                val (text, spans, rubies) = buildSemanticTextAndSpans(
                    rootElement = child,
                    rootStyle = itemStyle,
                    inheritedLinkHref = inheritedLinkHref,
                    excludedNodes = nestedLists.toSet()
                )
                val marker = when {
                    listType.equals("none", ignoreCase = true) -> ""
                    ordered -> "${child.attr("value").toIntOrNull() ?: ordinal}."
                    else -> "•"
                }
                ordinal = (child.attr("value").toIntOrNull() ?: ordinal) + 1
                val ownItem = SemanticListItem(
                    text = text,
                    spans = spans,
                    style = lineHeightAnnotated(itemStyle),
                    elementId = child.id().ifBlank { null },
                    cfi = child.getCfiPath(),
                    itemMarkerImage = itemStyle.blockStyle.listStyleImage?.let { resolveImagePath(it) },
                    blockIndex = nextBlockIndex++,
                    markerText = marker,
                    rubies = rubies
                )
                val nestedItems = nestedLists.flatMap { nested ->
                    if (nested.tagName().equals("ol", true) || nested.tagName().equals("ul", true)) {
                        val nestedStyle = itemStyle
                            .merge(getElementStyle(nested, itemStyle.customProperties))
                            .withResolvedFontFamily()
                            .withResolvedBlockResources()
                        parseItems(nested, nestedStyle)
                    } else emptyList()
                }
                listOf(ownItem) + nestedItems
            }
        }
        val items = parseItems(listElement, listStyle)
        return listOf(SemanticList(items, isOrdered, listStyle, listElement.id().ifBlank { null }, listElement.getCfiPath(), blockIndex = nextBlockIndex++))
    }

    private fun parseTableElementToSemantic(
        tableElement: Element,
        tableStyle: CssStyle,
        inheritedLinkHref: String?
    ): SemanticTable? {
        val rows = tableElement.getElementsByTag("tr").mapNotNull { rowElement ->
            val rowStyle = getElementStyle(rowElement, tableStyle.customProperties)
            if (rowStyle.display == "none") return@mapNotNull null

            val cells = rowElement.children().mapNotNull { cellElement ->
                val tagName = cellElement.tagName().lowercase()
                if (tagName !in listOf("td", "th")) return@mapNotNull null

                var cellCssStyle = getElementStyle(cellElement, rowStyle.customProperties)
                    .withResolvedFontFamily()
                    .withResolvedBlockResources()
                if (cellCssStyle.display == "none") return@mapNotNull null

                if (!cellCssStyle.blockStyle.backgroundColor.isSpecified) {
                    if (rowStyle.blockStyle.backgroundColor.isSpecified) {
                        cellCssStyle = cellCssStyle.copy(
                            blockStyle = cellCssStyle.blockStyle.copy(
                                backgroundColor = rowStyle.blockStyle.backgroundColor
                            )
                        )
                    }
                }

                val cellContent = parseContainer(cellElement, cellCssStyle, inheritedLinkHref)
                val colspan = cellElement.attr("colspan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                SemanticTableCell(cellContent, tagName == "th", colspan, cellCssStyle)
            }
            cells.ifEmpty { null }
        }
        if (rows.isEmpty()) return null
        return SemanticTable(rows, tableStyle, tableElement.id().ifBlank { null }, tableElement.getCfiPath(), blockIndex = nextBlockIndex++)
    }

    private fun Element.linkHrefOrNull(): String? {
        val normalizedTagName = tagName().substringAfter(':')
        if (!normalizedTagName.equals("a", ignoreCase = true)) return null

        return attr("href")
            .ifBlank { attr("xlink:href") }
            .ifBlank { attr("l:href") }
            .ifBlank { attr("epub:href") }
            .ifBlank { null }
    }
}
