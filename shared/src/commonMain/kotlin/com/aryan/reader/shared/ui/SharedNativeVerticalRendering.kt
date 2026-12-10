package com.aryan.reader.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.aryan.reader.shared.eInkImageColorMatrix
import com.aryan.reader.paginatedreader.EpubChapterTextIndex
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.BlockStyle
import com.aryan.reader.paginatedreader.SemanticBlock
import com.aryan.reader.paginatedreader.SemanticFlexContainer
import com.aryan.reader.paginatedreader.SemanticHeader
import com.aryan.reader.paginatedreader.SemanticImage
import com.aryan.reader.paginatedreader.SemanticList
import com.aryan.reader.paginatedreader.SemanticListItem
import com.aryan.reader.paginatedreader.SemanticMath
import com.aryan.reader.paginatedreader.SemanticParagraph
import com.aryan.reader.paginatedreader.SemanticSpacer
import com.aryan.reader.paginatedreader.SemanticTable
import com.aryan.reader.paginatedreader.SemanticTextBlock
import com.aryan.reader.paginatedreader.SemanticWrappingBlock
import com.aryan.reader.paginatedreader.hasSelfAlignment
import com.aryan.reader.paginatedreader.imagePageHeightBudgetPx
import com.aryan.reader.paginatedreader.nativeFlexColumnChildAlignment
import com.aryan.reader.paginatedreader.nativeFlexRowChildVerticalAlignment
import com.aryan.reader.paginatedreader.isFlexRow
import com.aryan.reader.paginatedreader.NATIVE_LIST_MARKER_AREA_WIDTH_DP
import com.aryan.reader.paginatedreader.NATIVE_LIST_MARKER_END_PADDING_DP
import com.aryan.reader.paginatedreader.nativeImageContentAlignment
import com.aryan.reader.paginatedreader.nativeImageContentScale
import com.aryan.reader.paginatedreader.nativeInvertColorMatrix
import com.aryan.reader.paginatedreader.nativeMathSvgDimensionDp
import com.aryan.reader.paginatedreader.nativeTableCellWeight
import com.aryan.reader.paginatedreader.nativeListMarkerImageSizeSp
import com.aryan.reader.paginatedreader.nativeVerticalBlockKey
import com.aryan.reader.paginatedreader.nativeVerticalEmptyKey
import com.aryan.reader.paginatedreader.nativeVerticalGapKey
import com.aryan.reader.paginatedreader.nativeVerticalPageKey
import com.aryan.reader.paginatedreader.nativeVerticalSyntheticTextKey
import com.aryan.reader.paginatedreader.nativeVerticalTextRangeFromOffsets
import com.aryan.reader.paginatedreader.pickNativeVerticalFirstTextUnit
import com.aryan.reader.paginatedreader.resolveNativeVerticalFlowIndexInOrder
import com.aryan.reader.paginatedreader.shouldInsertNativeVerticalGap
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.sharedNativeFontSizeSp
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun buildSharedNativeVerticalFlowItems(
    book: SharedEpubBook,
    pages: List<ReaderPage>
): List<SharedNativeVerticalFlowItem> {
    val pagesByChapter = pages.groupBy { it.chapterIndex }
    return book.chapters.flatMapIndexed { chapterIndex, chapter ->
        val chapterPages = pagesByChapter[chapterIndex].orEmpty()
        val fallbackPage = chapterPages.firstOrNull()
            ?: chapter.toSharedNativeVerticalSyntheticPage(chapterIndex, pages.size + chapterIndex)
        val boundary = if (shouldInsertNativeVerticalGap(chapterIndex)) {
            listOf(
                SharedNativeVerticalFlowItem(
                    key = nativeVerticalGapKey(chapterIndex),
                    kind = SharedNativeVerticalFlowItemKind.CHAPTER_GAP,
                    page = fallbackPage
                )
            )
        } else {
            emptyList()
        }
        when {
            chapter.semanticBlocks.isNotEmpty() -> {
                boundary + chapter.semanticBlocks.mapIndexed { ordinal, block ->
                    val pageIndex = chapterPages.findSharedNativeVerticalPageIndexForBlock(block)
                        ?: fallbackPage.pageIndex
                    val range = block.sharedNativeVerticalTextRange()
                        ?: (0 to chapter.plainText.length)
                    SharedNativeVerticalFlowItem(
                        key = nativeVerticalBlockKey(chapterIndex, ordinal, block.blockIndex),
                        kind = SharedNativeVerticalFlowItemKind.BLOCK,
                        page = ReaderPage(
                            pageIndex = pageIndex,
                            chapterIndex = chapterIndex,
                            chapterTitle = chapter.title,
                            text = block.sharedNativeVerticalText().ifBlank { chapter.plainText },
                            startOffset = range.first,
                            endOffset = range.second.coerceAtLeast(range.first),
                            semanticBlocks = listOf(block)
                        ),
                        block = block
                    )
                }
            }

            chapterPages.isNotEmpty() -> {
                boundary + chapterPages.map { page ->
                    SharedNativeVerticalFlowItem(
                        key = nativeVerticalPageKey(chapterIndex, page.pageIndex),
                        kind = SharedNativeVerticalFlowItemKind.TEXT_PAGE,
                        page = page
                    )
                }
            }

            chapter.plainText.isNotBlank() -> {
                boundary + SharedNativeVerticalFlowItem(
                    key = nativeVerticalSyntheticTextKey(chapterIndex),
                    kind = SharedNativeVerticalFlowItemKind.TEXT_PAGE,
                    page = chapter.toSharedNativeVerticalSyntheticPage(chapterIndex, fallbackPage.pageIndex)
                )
            }

            else -> {
                boundary + SharedNativeVerticalFlowItem(
                    key = nativeVerticalEmptyKey(chapterIndex),
                    kind = SharedNativeVerticalFlowItemKind.EMPTY_CHAPTER,
                    page = fallbackPage
                )
            }
        }
    }
}

internal fun SharedEpubChapter.toSharedNativeVerticalSyntheticPage(
    chapterIndex: Int,
    pageIndex: Int
): ReaderPage {
    return ReaderPage(
        pageIndex = pageIndex.coerceAtLeast(0),
        chapterIndex = chapterIndex,
        chapterTitle = title,
        text = plainText,
        startOffset = 0,
        endOffset = plainText.length,
        semanticBlocks = emptyList()
    )
}

internal fun List<ReaderPage>.findSharedNativeVerticalPageIndexForBlock(block: SemanticBlock): Int? {
    val range = block.sharedNativeVerticalTextRange()
    val blockIndex = block.blockIndex
    if (range != null) {
        val (start, end) = range
        firstOrNull { page ->
            if (start == end) {
                page.containsNativeCollapsedOffset(start)
            } else {
                start < page.endOffset && end > page.startOffset
            }
        }?.let { return it.pageIndex }
    }
    firstOrNull { page ->
        page.semanticBlocks.flattenNativeSemanticBlocks().any { it.blockIndex == blockIndex }
    }?.let { return it.pageIndex }
    return firstOrNull()?.pageIndex
}

internal fun List<SharedNativeVerticalFlowItem>.sharedNativeVerticalItemIndexForLocator(
    locator: ReaderLocator
): Int? {
    val chapterIndex = locator.chapterIndex
    val sameBlock = if (chapterIndex != null) {
        locator.blockIndex?.let { blockIndex ->
            indexOfFirst { item ->
                item.page.chapterIndex == chapterIndex &&
                    item.page.semanticBlocks.flattenNativeSemanticBlocks().any { block -> block.blockIndex == blockIndex }
            }.takeIf { it >= 0 }
        }
    } else null
    val targetOffset = locator.charOffset ?: locator.startOffset
    val sameOffset = if (chapterIndex != null && targetOffset != null) {
        indexOfFirst { item ->
            item.page.chapterIndex == chapterIndex &&
                item.page.containsNativeCollapsedOffset(targetOffset)
        }.takeIf { it >= 0 }
    } else null
    val samePage = locator.pageIndex?.let { pageIndex ->
        indexOfFirst { item -> item.page.pageIndex == pageIndex }.takeIf { it >= 0 }
    }
    val sameChapter = if (chapterIndex != null) {
        indexOfFirst { item -> item.page.chapterIndex == chapterIndex }.takeIf { it >= 0 }
    } else null
    // Same four-level cascade as the ContentBlock stack, via the shared core.
    return resolveNativeVerticalFlowIndexInOrder(sameBlock, sameOffset, samePage, sameChapter)
}

internal fun List<SharedNativeVerticalFlowItem>.sharedNativeVerticalItemIndexForPage(pageIndex: Int): Int? {
    val samePage = indexOfFirst { item -> item.page.pageIndex == pageIndex }
    if (samePage >= 0) return samePage
    val nearestPage = filter { item -> item.kind != SharedNativeVerticalFlowItemKind.CHAPTER_GAP }
        .minByOrNull { item -> kotlin.math.abs(item.page.pageIndex - pageIndex) }
    return nearestPage?.let { indexOf(it) }
}

/**
 * The first content item of [chapterIndex], used by the chapter-top jump.
 *
 * A chapter is always prefixed by a `CHAPTER_GAP`; scrolling to that gap would leave a blank band
 * above the first line, so prefer the first real block. Fall back to any item of the chapter when
 * the chapter has no content (empty/unloaded placeholder).
 */
internal fun List<SharedNativeVerticalFlowItem>.sharedNativeVerticalItemIndexForChapterStart(
    chapterIndex: Int
): Int? {
    val firstContent = indexOfFirst { item ->
        item.page.chapterIndex == chapterIndex &&
            item.kind != SharedNativeVerticalFlowItemKind.CHAPTER_GAP
    }
    if (firstContent >= 0) return firstContent
    return indexOfFirst { item -> item.page.chapterIndex == chapterIndex }.takeIf { it >= 0 }
}

internal fun SharedNativeVerticalFlowItem.toNativeVerticalLocator(): ReaderLocator {
    return page.toNativeReaderLocator().withFallbacks(
        blockIndex = block?.blockIndex,
        cfi = block?.cfi
    )
}

internal fun SemanticBlock.sharedNativeVerticalTextRange(): Pair<Int, Int>? {
    val textBlocks = flattenNativeSemanticBlock().filterIsInstance<SemanticTextBlock>()
    return nativeVerticalTextRangeFromOffsets(
        textBlocks.map { it.startCharOffsetInSource to it.text.length }
    )
}

internal fun SemanticBlock.sharedNativeVerticalText(): String {
    return flattenNativeSemanticBlock()
        .filterIsInstance<SemanticTextBlock>()
        .joinToString(separator = "\n") { it.text }
        .trim()
}

internal fun ReaderPage.toNativeReaderLocator(): ReaderLocator {
    val blockPosition = firstNativeLocatorBlockPosition()
    // Field mapping lives in the shared conversion pair so pagination → canonical
    // cannot drift between the ContentBlock and SemanticBlock stacks. Null block
    // position is preserved so flow-item `withFallbacks` can still fill it.
    return com.aryan.reader.paginatedreader.buildNativeReaderLocator(
        chapterIndex = chapterIndex,
        pageIndex = pageIndex,
        startOffset = startOffset,
        endOffset = endOffset,
        blockIndex = blockPosition?.blockIndex,
        charOffset = blockPosition?.charOffset,
        textQuote = text.replace(Regex("\\s+"), " ").trim().take(160),
        cfi = blockPosition?.androidStyleCfi() ?: "desktop:$chapterIndex:$startOffset:$endOffset",
    )
}

internal data class SharedNativeLocatorBlockPosition(
    val blockIndex: Int,
    val charOffset: Int,
    val cfi: String? = null,
    val localCharOffset: Int = 0
) {
    fun androidStyleCfi(): String? {
        val base = cfi
            ?.takeIf { it.startsWith("/") }
            ?.substringBefore(':')
            ?: return null
        return "$base:${localCharOffset.coerceAtLeast(0)}"
    }
}

internal fun ReaderPage.firstNativeLocatorBlockPosition(): SharedNativeLocatorBlockPosition? {
    val blocks = semanticBlocks.flattenNativeSemanticBlocks()
    val textBlock = pickNativeVerticalFirstTextUnit(
        blocks.filterIsInstance<SemanticTextBlock>()
    ) { it.text }
    if (textBlock != null) {
        return SharedNativeLocatorBlockPosition(
            blockIndex = textBlock.blockIndex,
            charOffset = textBlock.startCharOffsetInSource,
            cfi = textBlock.cfi,
            localCharOffset = 0
        )
    }
    val firstBlock = blocks.firstOrNull() ?: return null
    return SharedNativeLocatorBlockPosition(firstBlock.blockIndex, 0, firstBlock.cfi, 0)
}

internal fun List<SemanticBlock>.flattenNativeSemanticBlocks(): List<SemanticBlock> {
    return flatMap { it.flattenNativeSemanticBlock() }
}

internal fun SemanticBlock.flattenNativeSemanticBlock(): List<SemanticBlock> {
    return when (this) {
        is SemanticList -> listOf(this) + items
        is SemanticTable -> listOf(this) + rows.flatMap { row -> row.flatMap { cell -> cell.content.flattenNativeSemanticBlocks() } }
        is SemanticFlexContainer -> listOf(this) + children.flattenNativeSemanticBlocks()
        is SemanticWrappingBlock -> listOf(this, floatedImage) + paragraphsToWrap
        is SemanticImage,
        is SemanticMath,
        is SemanticSpacer,
        is SemanticTextBlock -> listOf(this)
    }
}

internal fun String.toReaderAnnotatedString(
    searchQuery: String,
    searchHighlight: Color,
    chapterIndex: Int,
    pageIndex: Int,
    absoluteStartOffset: Int,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    /** See [SemanticTextBlock.toAnnotatedString]. Null keeps the legacy per-block chain. */
    chapterTextIndex: EpubChapterTextIndex? = null
): AnnotatedString {
    val normalized = searchQuery.trim()
    return buildAnnotatedString {
        append(this@toReaderAnnotatedString)
        applyHighlightsToTextRanges(
            highlights = highlights,
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
            textStartOffset = absoluteStartOffset,
            textLength = this@toReaderAnnotatedString.length,
            chapterTextIndex = chapterTextIndex
        )
        applySelectionToTextRange(
            selection = activeSelection,
            textStartOffset = absoluteStartOffset,
            textLength = this@toReaderAnnotatedString.length,
            color = selectionHighlight
        )
        if (normalized.length >= 2) {
            var startIndex = 0
            while (startIndex < this@toReaderAnnotatedString.length) {
                val index = this@toReaderAnnotatedString.indexOf(normalized, startIndex, ignoreCase = true)
                if (index < 0) break
                addStyle(
                    style = SpanStyle(background = searchHighlight),
                    start = index,
                    end = index + normalized.length
                )
                startIndex = index + normalized.length
            }
        }
    }
}

@Composable
internal fun SharedSemanticBlockStack(
    blocks: List<SemanticBlock>,
    page: ReaderPage,
    background: Color,
    foreground: Color,
    searchQuery: String,
    searchHighlight: Color,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    fallbackTextAlign: TextAlign,
    fallbackFontFamily: FontFamily,
    settings: ReaderSettings,
    includeTrailingBottomMargin: Boolean,
    /**
     * Cross-axis placement for each block. Only a flex container passes one; the
     * modifier is built in the container's scope so `Modifier.align` resolves.
     */
    itemModifier: (SemanticBlock) -> Modifier = { Modifier },
    /** False for a flex item sized to content rather than stretched to the line. */
    itemFillsWidth: (SemanticBlock) -> Boolean = { true },
    onReaderTap: () -> Unit,
    onReaderHorizontalTap: ((horizontalFraction: Float, touchY: Float) -> Unit)? = null,
    immediateDragSelectEnabled: Boolean = true,
    onSelectionChange: (SharedNativeReaderTextSelection?) -> Unit,
    onSelectionGestureActiveChange: (Boolean) -> Unit,
    onHighlightSelected: (String) -> Unit,
    onLinkClicked: (SharedNativeReaderLinkClick) -> Unit,
    selectionLayouts: MutableMap<String, SharedNativeTextLayoutInfo>,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    onTextLaidOut: ((SharedNativeTextFit) -> Unit)? = null,
    onBlockLaidOut: ((SharedNativeBlockFit) -> Unit)? = null,
    /** See [toReaderAnnotatedString]. Null keeps the legacy per-block chain. */
    chapterTextIndex: EpubChapterTextIndex? = null
) {
    var previous: SemanticBlock? = null
    blocks.forEachIndexed { index, block ->
        SharedSemanticBlockView(
            block = block,
            page = page,
            background = background,
            foreground = foreground,
            searchQuery = searchQuery,
            searchHighlight = searchHighlight,
            highlights = highlights,
            activeSelection = activeSelection,
            selectionHighlight = selectionHighlight,
            fallbackTextAlign = fallbackTextAlign,
            fallbackFontFamily = fallbackFontFamily,
            settings = settings,
            chapterTextIndex = chapterTextIndex,
            marginTop = block.collapsedTopMarginDp(previous, settings),
            marginBottom = if (includeTrailingBottomMargin && index == blocks.lastIndex) {
                block.effectiveBottomMarginDp(settings)
            } else {
                0.dp
            },
            flexItemModifier = itemModifier(block),
            fillWidth = itemFillsWidth(block),
            onReaderTap = onReaderTap,
            onReaderHorizontalTap = onReaderHorizontalTap,
            immediateDragSelectEnabled = immediateDragSelectEnabled,
            onSelectionChange = onSelectionChange,
            onSelectionGestureActiveChange = onSelectionGestureActiveChange,
            onHighlightSelected = onHighlightSelected,
            onLinkClicked = onLinkClicked,
            selectionLayouts = selectionLayouts,
            imageContent = imageContent,
            layoutIndex = index,
            onTextLaidOut = onTextLaidOut,
            onBlockLaidOut = onBlockLaidOut
        )
        previous = block
    }
}

@Composable
internal fun SharedSemanticBlockView(
    block: SemanticBlock,
    page: ReaderPage,
    background: Color,
    foreground: Color,
    searchQuery: String,
    searchHighlight: Color,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    fallbackTextAlign: TextAlign,
    fallbackFontFamily: FontFamily,
    settings: ReaderSettings,
    marginTop: Dp,
    marginBottom: Dp,
    onReaderTap: () -> Unit,
    onReaderHorizontalTap: ((horizontalFraction: Float, touchY: Float) -> Unit)? = null,
    immediateDragSelectEnabled: Boolean = true,
    onSelectionChange: (SharedNativeReaderTextSelection?) -> Unit,
    onSelectionGestureActiveChange: (Boolean) -> Unit,
    onHighlightSelected: (String) -> Unit,
    onLinkClicked: (SharedNativeReaderLinkClick) -> Unit,
    selectionLayouts: MutableMap<String, SharedNativeTextLayoutInfo>,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    layoutIndex: Int? = null,
    onTextLaidOut: ((SharedNativeTextFit) -> Unit)? = null,
    onBlockLaidOut: ((SharedNativeBlockFit) -> Unit)? = null,
    /** See [toReaderAnnotatedString]. Null keeps the legacy per-block chain. */
    chapterTextIndex: EpubChapterTextIndex? = null,
    /**
     * Alignment wrapper prepared by the caller. Only a flex parent can supply one,
     * because `Modifier.align` is scoped to the row/column that lays the item out.
     */
    flexItemModifier: Modifier = Modifier,
    /**
     * False when this block is a flex item that opts out of `stretch` through
     * `align-self`; such an item sizes to its content instead of the line.
     */
    fillWidth: Boolean = true
) {
    val blockStyle = block.style.blockStyle.sharedNativeThemeBlockStyle(
        isDarkTheme = settings.darkMode,
        background = background,
        foreground = foreground
    )
    val modifier = flexItemModifier
        .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
        .padding(
            start = blockStyle.margin.left.safeDp(),
            top = marginTop,
            end = blockStyle.margin.right.safeDp(),
            bottom = marginBottom
        )
        .sharedNativeCssBox(blockStyle)
        .padding(
            start = blockStyle.padding.left.safeDp(),
            top = blockStyle.padding.top.safeDp(),
            end = blockStyle.padding.right.safeDp(),
            bottom = blockStyle.padding.bottom.safeDp()
        )
        .sharedNativeVisibility(blockStyle)
    val measuredModifier = if (layoutIndex != null && onBlockLaidOut != null) {
        Modifier
            .onGloballyPositioned { coordinates ->
                onBlockLaidOut(block.toSharedNativeBlockFit(layoutIndex, coordinates))
            }
            .then(modifier)
    } else {
        modifier
    }

    SharedNativeCssBlockContainer(
        modifier = measuredModifier,
        blockStyle = blockStyle,
        blockIndex = block.blockIndex,
        imageContent = imageContent
    ) { contentModifier ->
        when (block) {
            is SemanticHeader -> {
                SharedSemanticTextView(
                    block = block,
                    page = page,
                    modifier = contentModifier,
                    imageContent = imageContent,
                    background = background,
                    foreground = foreground,
                    searchQuery = searchQuery,
                    searchHighlight = searchHighlight,
                    highlights = highlights,
                    activeSelection = activeSelection,
                    selectionHighlight = selectionHighlight,
                    fallbackTextAlign = fallbackTextAlign,
                    fallbackFontFamily = fallbackFontFamily,
                    settings = settings,
                    fontWeight = FontWeight.Bold,
                    onReaderTap = onReaderTap,
                    onReaderHorizontalTap = onReaderHorizontalTap,
                    immediateDragSelectEnabled = immediateDragSelectEnabled,
                    onSelectionChange = onSelectionChange,
                    onSelectionGestureActiveChange = onSelectionGestureActiveChange,
                    onHighlightSelected = onHighlightSelected,
                    onLinkClicked = onLinkClicked,
                    selectionLayouts = selectionLayouts,
                    onTextLaidOut = onTextLaidOut
                )
            }

            is SemanticParagraph -> SharedSemanticTextView(block, page, contentModifier, imageContent, background, foreground, searchQuery, searchHighlight, highlights, activeSelection, selectionHighlight, fallbackTextAlign, fallbackFontFamily, settings, onReaderTap = onReaderTap, onReaderHorizontalTap = onReaderHorizontalTap, immediateDragSelectEnabled = immediateDragSelectEnabled, onSelectionChange = onSelectionChange, onSelectionGestureActiveChange = onSelectionGestureActiveChange, onHighlightSelected = onHighlightSelected, onLinkClicked = onLinkClicked, selectionLayouts = selectionLayouts, onTextLaidOut = onTextLaidOut, chapterTextIndex = chapterTextIndex)
            is SemanticListItem -> SharedSemanticTextView(block, page, contentModifier, imageContent, background, foreground, searchQuery, searchHighlight, highlights, activeSelection, selectionHighlight, fallbackTextAlign, fallbackFontFamily, settings, onReaderTap = onReaderTap, onReaderHorizontalTap = onReaderHorizontalTap, immediateDragSelectEnabled = immediateDragSelectEnabled, onSelectionChange = onSelectionChange, onSelectionGestureActiveChange = onSelectionGestureActiveChange, onHighlightSelected = onHighlightSelected, onLinkClicked = onLinkClicked, selectionLayouts = selectionLayouts, onTextLaidOut = onTextLaidOut, chapterTextIndex = chapterTextIndex)
            is SemanticTextBlock -> SharedSemanticTextView(block, page, contentModifier, imageContent, background, foreground, searchQuery, searchHighlight, highlights, activeSelection, selectionHighlight, fallbackTextAlign, fallbackFontFamily, settings, onReaderTap = onReaderTap, onReaderHorizontalTap = onReaderHorizontalTap, immediateDragSelectEnabled = immediateDragSelectEnabled, onSelectionChange = onSelectionChange, onSelectionGestureActiveChange = onSelectionGestureActiveChange, onHighlightSelected = onHighlightSelected, onLinkClicked = onLinkClicked, selectionLayouts = selectionLayouts, onTextLaidOut = onTextLaidOut, chapterTextIndex = chapterTextIndex)

            is SemanticList -> {
                Column(modifier = contentModifier, verticalArrangement = Arrangement.Top) {
                    var previous: SemanticBlock? = null
                    block.items.forEachIndexed { index, item ->
                        val itemBlockStyle = item.style.blockStyle.sharedNativeThemeBlockStyle(
                            isDarkTheme = settings.darkMode,
                            background = background,
                            foreground = foreground
                        )
                        val markerImage = item.itemMarkerImage
                            ?: block.style.blockStyle.listStyleImage?.takeIf { it.isNotBlank() }
                        val markerText = item.markerText ?: sharedNativeListMarker(
                            index = index,
                            isOrdered = block.isOrdered,
                            listStyleType = block.style.blockStyle.listStyleType
                        )
                        val hasMarker = markerImage != null || markerText.isNotEmpty()
                        Row(
                            modifier = Modifier
                                .padding(
                                    start = itemBlockStyle.margin.left.safeDp(),
                                    top = item.collapsedTopMarginDp(previous, settings),
                                    end = itemBlockStyle.margin.right.safeDp(),
                                    bottom = if (index == block.items.lastIndex) item.effectiveBottomMarginDp(settings) else 0.dp
                                )
                                .sharedNativeCssBox(itemBlockStyle)
                                .padding(
                                    start = itemBlockStyle.padding.left.safeDp(),
                                    top = itemBlockStyle.padding.top.safeDp(),
                                    end = itemBlockStyle.padding.right.safeDp(),
                                    bottom = itemBlockStyle.padding.bottom.safeDp()
                                )
                                .sharedNativeVisibility(itemBlockStyle),
                            verticalAlignment = Alignment.Top
                        ) {
                            val markerModifier = Modifier
                                .width(NATIVE_LIST_MARKER_AREA_WIDTH_DP.dp)
                                .padding(end = NATIVE_LIST_MARKER_END_PADDING_DP.dp)
                            if (markerImage != null && imageContent != null) {
                                // Android benchmark: marker images render at 0.8x (see
                                // NativeListMarkerGeometry); the base stays the native
                                // base, matching the header-scale split.
                                val markerSize = with(LocalDensity.current) {
                                    nativeListMarkerImageSizeSp(settings.sharedNativeFontSizeSp()).sp.toDp()
                                }
                                Box(
                                    modifier = markerModifier,
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    imageContent(
                                        SemanticImage(
                                            path = markerImage,
                                            altText = "",
                                            intrinsicWidth = null,
                                            intrinsicHeight = null,
                                            style = CssStyle(),
                                            elementId = null,
                                            cfi = null,
                                            blockIndex = item.blockIndex
                                        ),
                                        Modifier.size(markerSize)
                                    )
                                }
                            } else if (hasMarker) {
                                Text(
                                    text = markerText,
                                    color = foreground,
                                    modifier = markerModifier,
                                    textAlign = TextAlign.End,
                                    style = item.renderedTextStyle(
                                        settings = settings,
                                        fallbackFontFamily = fallbackFontFamily,
                                        fallbackTextAlign = TextAlign.End,
                                        background = background,
                                        foreground = foreground
                                    )
                                )
                            }
                            SharedSemanticTextView(
                                block = item,
                                page = page,
                                modifier = Modifier.weight(1f),
                                imageContent = imageContent,
                                background = background,
                                foreground = foreground,
                                searchQuery = searchQuery,
                                searchHighlight = searchHighlight,
                                highlights = highlights,
                                activeSelection = activeSelection,
                                selectionHighlight = selectionHighlight,
                                fallbackTextAlign = fallbackTextAlign,
                                fallbackFontFamily = fallbackFontFamily,
                                settings = settings,
                    chapterTextIndex = chapterTextIndex,
                    onReaderTap = onReaderTap,
                    onReaderHorizontalTap = onReaderHorizontalTap,
                    immediateDragSelectEnabled = immediateDragSelectEnabled,
                    onSelectionChange = onSelectionChange,
                    onSelectionGestureActiveChange = onSelectionGestureActiveChange,
                    onHighlightSelected = onHighlightSelected,
                    onLinkClicked = onLinkClicked,
                    selectionLayouts = selectionLayouts,
                    onTextLaidOut = onTextLaidOut
                )
                        }
                        previous = item
                    }
                }
            }

            is SemanticFlexContainer -> {
                if (blockStyle.isFlexRow) {
                    Row(
                        modifier = contentModifier.fillMaxWidth(),
                        horizontalArrangement = blockStyle.sharedNativeFlexHorizontalArrangement(),
                        verticalAlignment = blockStyle.sharedNativeFlexVerticalAlignment()
                    ) {
                        block.children.forEach { child ->
                            val alignment = nativeFlexRowChildVerticalAlignment(
                                child.style.blockStyle.alignSelf,
                                blockStyle.alignItems
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .align(alignment)
                            ) {
                                SharedSemanticBlockStack(
                                    blocks = listOf(child),
                                    page = page,
                                    background = background,
                                    foreground = foreground,
                                    searchQuery = searchQuery,
                                    searchHighlight = searchHighlight,
                                    highlights = highlights,
                                    activeSelection = activeSelection,
                                    selectionHighlight = selectionHighlight,
                                    fallbackTextAlign = fallbackTextAlign,
                                    fallbackFontFamily = fallbackFontFamily,
                                    settings = settings,
                                    includeTrailingBottomMargin = true,
                                    onReaderTap = onReaderTap,
                                    onReaderHorizontalTap = onReaderHorizontalTap,
                                    immediateDragSelectEnabled = immediateDragSelectEnabled,
                                    onSelectionChange = onSelectionChange,
                                    onSelectionGestureActiveChange = onSelectionGestureActiveChange,
                                    onHighlightSelected = onHighlightSelected,
                                    onLinkClicked = onLinkClicked,
                                    selectionLayouts = selectionLayouts,
                                    imageContent = imageContent,
                                    onTextLaidOut = onTextLaidOut
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = contentModifier.fillMaxWidth(),
                        verticalArrangement = blockStyle.sharedNativeFlexVerticalArrangement(),
                        horizontalAlignment = blockStyle.sharedNativeFlexHorizontalAlignment()
                    ) {
                        SharedSemanticBlockStack(
                            blocks = block.children,
                            page = page,
                            background = background,
                            foreground = foreground,
                            searchQuery = searchQuery,
                            searchHighlight = searchHighlight,
                            highlights = highlights,
                            activeSelection = activeSelection,
                            selectionHighlight = selectionHighlight,
                            fallbackTextAlign = fallbackTextAlign,
                            fallbackFontFamily = fallbackFontFamily,
                            settings = settings,
                            includeTrailingBottomMargin = true,
                            itemModifier = { child ->
                                Modifier.align(
                                    nativeFlexColumnChildAlignment(
                                        child.style.blockStyle.alignSelf,
                                        blockStyle.alignItems
                                    )
                                )
                            },
                            itemFillsWidth = { child -> !child.style.blockStyle.hasSelfAlignment() },
                            onReaderTap = onReaderTap,
                            onReaderHorizontalTap = onReaderHorizontalTap,
                            immediateDragSelectEnabled = immediateDragSelectEnabled,
                            onSelectionChange = onSelectionChange,
                            onSelectionGestureActiveChange = onSelectionGestureActiveChange,
                            onHighlightSelected = onHighlightSelected,
                            onLinkClicked = onLinkClicked,
                            selectionLayouts = selectionLayouts,
                            imageContent = imageContent,
                            onTextLaidOut = onTextLaidOut
                        )
                    }
                }
            }

            is SemanticWrappingBlock -> {
                SharedNativeWrappingBlock(
                    block = block,
                    page = page,
                    modifier = contentModifier,
                    background = background,
                    foreground = foreground,
                    searchQuery = searchQuery,
                    searchHighlight = searchHighlight,
                    highlights = highlights,
                    activeSelection = activeSelection,
                    selectionHighlight = selectionHighlight,
                    fallbackTextAlign = fallbackTextAlign,
                    fallbackFontFamily = fallbackFontFamily,
                    settings = settings,
                    imageContent = imageContent,
                    onReaderTap = onReaderTap,
                    onReaderHorizontalTap = onReaderHorizontalTap,
                    onSelectionChange = onSelectionChange,
                    onHighlightSelected = onHighlightSelected,
                    onLinkClicked = onLinkClicked
                )
            }

            is SemanticTable -> {
                Column(modifier = contentModifier, verticalArrangement = Arrangement.Top) {
                    block.rows.forEach { row ->
                        val hasFixedWidths = row.any { cell -> cell.style.blockStyle.width.isPositiveSpecified() }
                        val cellGap = if (blockStyle.borderCollapse == "collapse") {
                            0.dp
                        } else {
                            blockStyle.borderSpacing.takeIfPositiveSpecified() ?: 8.dp
                        }
                        val cellStyles = row.map { cell ->
                            cell.style.blockStyle.sharedNativeThemeBlockStyle(
                                isDarkTheme = settings.darkMode,
                                background = background,
                                foreground = foreground
                            )
                        }
                        val sizings = row.mapIndexed { index, cell ->
                            val themedWidth = cellStyles[index].width
                            if (hasFixedWidths && themedWidth.isPositiveSpecified()) {
                                SharedNativeTableCellSizing.Fixed(themedWidth)
                            } else {
                                SharedNativeTableCellSizing.Weighted(
                                    nativeTableCellWeight(cell.colspan)
                                )
                            }
                        }
                        // Equal-height row without IntrinsicSize.Min: the old
                        // Row(height(IntrinsicSize.Min)) crashed when a cell contained
                        // a SubcomposeLayout (BoxWithConstraints image, inline math),
                        // which does not support intrinsic measurement.
                        SharedNativeTableRow(
                            sizings = sizings,
                            cellGap = cellGap,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            row.forEachIndexed { index, cell ->
                                val cellBlockStyle = cellStyles[index]
                                val cellModifier = Modifier
                                    .fillMaxWidth()
                                    .sharedNativeCssBox(cellBlockStyle)
                                    .padding(
                                        start = cellBlockStyle.padding.left.safeDp(),
                                        top = cellBlockStyle.padding.top.safeDp(),
                                        end = cellBlockStyle.padding.right.safeDp(),
                                        bottom = cellBlockStyle.padding.bottom.safeDp()
                                    )
                                    .sharedNativeVisibility(cellBlockStyle)
                                val cellAlignment = when (cell.style.paragraphStyle.textAlign) {
                                    TextAlign.Center -> Alignment.CenterHorizontally
                                    TextAlign.End,
                                    TextAlign.Right -> Alignment.End
                                    else -> Alignment.Start
                                }
                                SharedNativeCssBlockContainer(
                                    modifier = cellModifier,
                                    blockStyle = cellBlockStyle,
                                    blockIndex = cell.content.firstOrNull()?.blockIndex ?: block.blockIndex,
                                    imageContent = imageContent,
                                    contentAlignment = cell.style.sharedNativeTableCellContentAlignment(cellAlignment)
                                ) { cellContentModifier ->
                                    Column(
                                        modifier = cellContentModifier,
                                        horizontalAlignment = cellAlignment
                                    ) {
                                        SharedSemanticBlockStack(
                                            blocks = cell.content,
                                            page = page,
                                            background = background,
                                            foreground = foreground,
                                            searchQuery = searchQuery,
                                            searchHighlight = searchHighlight,
                                            highlights = highlights,
                                            activeSelection = activeSelection,
                                            selectionHighlight = selectionHighlight,
                                            fallbackTextAlign = fallbackTextAlign,
                                            fallbackFontFamily = fallbackFontFamily,
                                            settings = settings,
                                            includeTrailingBottomMargin = true,
                                            onReaderTap = onReaderTap,
                                            onReaderHorizontalTap = onReaderHorizontalTap,
                                            immediateDragSelectEnabled = immediateDragSelectEnabled,
                                            onSelectionChange = onSelectionChange,
                                            onSelectionGestureActiveChange = onSelectionGestureActiveChange,
                                            onHighlightSelected = onHighlightSelected,
                                            onLinkClicked = onLinkClicked,
                                            selectionLayouts = selectionLayouts,
                                            imageContent = imageContent,
                                            onTextLaidOut = onTextLaidOut
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is SemanticImage -> {
                SharedNativeImageBlock(
                    block = block,
                    foreground = foreground,
                    settings = settings,
                    imageContent = imageContent,
                    modifier = contentModifier
                )
            }

            is SemanticMath -> {
                SharedNativeMathBlock(
                    block = block,
                    foreground = foreground,
                    settings = settings,
                    imageContent = imageContent,
                    modifier = contentModifier
                )
            }

            // Android benchmark parity (`SharedContentStyler` spacer heights):
            // a break spacer is one base-font line, anything else (hr) is a
            // fixed 8.dp box — the same values the measured paginator reserves,
            // so rules paginate where they draw. An hr with no authored border
            // or background additionally draws the browser-default rule both
            // WebViews get for free (see BlockStyle.needsDefaultHrRule).
            is SemanticSpacer -> {
                val spacerHeight = if (block.isExplicitLineBreak) {
                    with(LocalDensity.current) { settings.sharedNativeFontSizeSp().sp.toDp() }
                } else {
                    8.dp
                }
                if (!block.isExplicitLineBreak && blockStyle.needsDefaultHrRule()) {
                    val ruleColor = defaultHrRuleColor(settings.darkMode)
                    Spacer(
                        contentModifier.height(spacerHeight).drawBehind {
                            val stroke = 1.dp.toPx()
                            val y = size.height / 2f
                            drawLine(ruleColor, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
                        }
                    )
                } else {
                    Spacer(contentModifier.height(spacerHeight))
                }
            }
        }
    }
}

internal fun CssStyle.sharedNativeTableCellContentAlignment(horizontalAlignment: Alignment.Horizontal): Alignment {
    val horizontal = when (horizontalAlignment) {
        Alignment.CenterHorizontally -> "center"
        Alignment.End -> "end"
        else -> "start"
    }
    val vertical = when (verticalAlign?.lowercase()) {
        "middle", "center" -> "center"
        "bottom", "text-bottom" -> "bottom"
        else -> "top"
    }
    return when (vertical to horizontal) {
        "center" to "center" -> Alignment.Center
        "center" to "end" -> Alignment.CenterEnd
        "center" to "start" -> Alignment.CenterStart
        "bottom" to "center" -> Alignment.BottomCenter
        "bottom" to "end" -> Alignment.BottomEnd
        "bottom" to "start" -> Alignment.BottomStart
        "top" to "center" -> Alignment.TopCenter
        "top" to "end" -> Alignment.TopEnd
        else -> Alignment.TopStart
    }
}

@Composable
internal fun SharedNativeCssBlockContainer(
    modifier: Modifier,
    blockStyle: BlockStyle,
    blockIndex: Int,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable (Modifier) -> Unit
) {
    Box(modifier = modifier, contentAlignment = contentAlignment) {
        val backgroundImage = remember(
            blockStyle.backgroundImage,
            blockStyle.objectFit,
            blockStyle.objectPosition,
            blockStyle.filter,
            blockIndex
        ) {
            blockStyle.toSharedNativeBackgroundImage(blockIndex)
        }
        if (backgroundImage != null && imageContent != null) {
            imageContent(backgroundImage, Modifier.matchParentSize())
        }
        content(Modifier.fillMaxWidth())
    }
}

internal fun BlockStyle.toSharedNativeBackgroundImage(blockIndex: Int): SemanticImage? {
    val path = sharedNativeBackgroundImagePath() ?: return null
    return SemanticImage(
        path = path,
        altText = "",
        intrinsicWidth = null,
        intrinsicHeight = null,
        style = CssStyle(
            blockStyle = BlockStyle(
                objectFit = objectFit,
                objectPosition = objectPosition,
                filter = filter
            )
        ),
        elementId = null,
        cfi = null,
        blockIndex = blockIndex
    )
}

internal fun BlockStyle.sharedNativeBackgroundImagePath(): String? {
    val raw = backgroundImage?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (raw.contains("gradient(", ignoreCase = true)) return null
    val value = SharedNativeCssUrlRegex.find(raw)?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() } ?: raw
    return value
        .trim()
        .removeSurrounding("\"")
        .removeSurrounding("'")
        .takeIf { it.isNotBlank() && !it.equals("none", ignoreCase = true) }
}

internal data class SharedNativeWrappedTextLine(
    val text: AnnotatedString,
    val layout: TextLayoutResult,
    val topLeft: Offset
)

internal data class SharedNativeWrappedParagraph(
    val text: AnnotatedString,
    val style: TextStyle
)

@Composable
internal fun SharedNativeWrappingBlock(
    block: SemanticWrappingBlock,
    page: ReaderPage,
    modifier: Modifier,
    background: Color,
    foreground: Color,
    searchQuery: String,
    searchHighlight: Color,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    fallbackTextAlign: TextAlign,
    fallbackFontFamily: FontFamily,
    settings: ReaderSettings,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    onReaderTap: () -> Unit,
    onReaderHorizontalTap: ((horizontalFraction: Float, touchY: Float) -> Unit)? = null,
    onSelectionChange: (SharedNativeReaderTextSelection?) -> Unit,
    onHighlightSelected: (String) -> Unit,
    onLinkClicked: (SharedNativeReaderLinkClick) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var wrappedLines by remember(block, page.pageIndex) {
        mutableStateOf<List<SharedNativeWrappedTextLine>>(emptyList())
    }
    val latestWrappedLines = rememberUpdatedState(wrappedLines)
    val latestActiveSelection = rememberUpdatedState(activeSelection)
    val fullText = remember(block.paragraphsToWrap) {
        block.paragraphsToWrap.joinToString(separator = "\n\n") { it.text }
    }
    val wrappedParagraphs = mutableListOf<SharedNativeWrappedParagraph>()
    for (paragraph in block.paragraphsToWrap) {
        val textStyle = paragraph.renderedTextStyle(
            settings = settings,
            fallbackFontFamily = fallbackFontFamily,
            fallbackTextAlign = fallbackTextAlign,
            background = background,
            foreground = foreground
        )
        wrappedParagraphs += SharedNativeWrappedParagraph(
            text = paragraph.toAnnotatedString(
                query = searchQuery,
                highlightColor = searchHighlight,
                highlights = highlights,
                activeSelection = activeSelection,
                selectionHighlight = selectionHighlight,
                fallbackTextAlign = fallbackTextAlign,
                blockFontSizeSp = textStyle.fontSize.value,
                chapterIndex = page.chapterIndex,
                pageIndex = page.pageIndex,
                blockCfi = paragraph.cfi,
                blockIndex = paragraph.blockIndex,
                blockCharOffset = paragraph.startCharOffsetInSource,
                background = background,
                foreground = foreground,
                isDarkTheme = settings.darkMode
            ),
            style = textStyle
        )
    }

    Layout(
        content = {
            if (imageContent != null) {
                imageContent(block.floatedImage, Modifier.fillMaxSize())
            } else {
                Text(
                    text = block.floatedImage.altText?.takeIf { it.isNotBlank() }
                        ?: block.floatedImage.path.substringAfterLast('/').substringAfterLast('\\'),
                    color = foreground.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        modifier = modifier
            .drawBehind {
                wrappedLines.forEach { line ->
                    drawText(line.layout, topLeft = line.topLeft)
                }
            }
            .pointerInput(block.blockIndex, wrappedLines) {
                detectTapGestures(
                    onTap = { offset ->
                        latestWrappedLines.value.firstNotNullOfOrNull { line ->
                            line.hitAnnotation(offset)
                        }?.let { annotation ->
                            when (annotation.tag) {
                                ReaderNativeAnnotationUrl -> {
                                    onSelectionChange(null)
                                    onLinkClicked(
                                        SharedNativeReaderLinkClick(
                                            href = annotation.item,
                                            chapterIndex = page.chapterIndex,
                                            text = fullText
                                        )
                                    )
                                    return@detectTapGestures
                                }

                                ReaderNativeAnnotationHighlight -> {
                                    onSelectionChange(null)
                                    onHighlightSelected(annotation.item)
                                    return@detectTapGestures
                                }
                            }
                        }
                        if (latestActiveSelection.value == null) {
                            val tapWidth = size.width
                            if (onReaderHorizontalTap != null && tapWidth > 0) {
                                onReaderHorizontalTap(
                                    sharedNativeTapHorizontalFraction(offset.x, tapWidth.toFloat()),
                                    offset.y
                                )
                            } else {
                                onReaderTap()
                            }
                        }
                        onSelectionChange(null)
                    }
                )
            }
    ) { measurables, constraints ->
        val maxWidthPx = constraints.maxWidth.coerceAtLeast(0)
        val imageScale = settings.imageScale.coerceIn(0.5f, 2f)
        val imageSize = sharedNativeImageRenderSizePxOrFallback(
            block = block.floatedImage,
            density = density,
            maxWidthPx = maxWidthPx.toFloat(),
            imageScale = imageScale,
            settings = settings,
            maxHeightPx = constraints.maxHeight.coerceAtLeast(0).toFloat()
        )
        val imageWidthPx = imageSize.first.roundToInt().coerceIn(0, maxWidthPx)
        val imageHeightPx = imageSize.second.roundToInt().coerceAtLeast(0)
        val imagePlaceable = if (imageWidthPx > 0 && imageHeightPx > 0 && measurables.isNotEmpty()) {
            measurables.first().measure(Constraints.fixed(imageWidthPx, imageHeightPx))
        } else {
            null
        }
        val effectiveImageWidth = imagePlaceable?.width ?: 0
        val effectiveImageHeight = imagePlaceable?.height ?: 0
        val floatLeft = block.floatedImage.style.blockStyle.float != "right"

        var currentY = 0f
        val lines = mutableListOf<SharedNativeWrappedTextLine>()
        wrappedParagraphs.forEachIndexed { paragraphIndex, paragraph ->
            currentY = layoutSharedNativeWrappedLines(
                text = paragraph.text,
                style = paragraph.style,
                textMeasurer = textMeasurer,
                constraints = constraints,
                currentY = currentY,
                effectiveImageWidth = effectiveImageWidth,
                effectiveImageHeight = effectiveImageHeight,
                floatLeft = floatLeft,
                lines = lines
            )
            if (paragraphIndex < block.paragraphsToWrap.lastIndex) {
                currentY += block.paragraphsToWrap.sharedNativeCollapsedParagraphGapPx(
                    index = paragraphIndex,
                    settings = settings,
                    density = density
                )
            }
        }
        if (wrappedLines.sharedNativeWrappedLineSignature() != lines.sharedNativeWrappedLineSignature()) {
            wrappedLines = lines
        }
        val height = maxOf(currentY.roundToInt(), effectiveImageHeight).coerceAtLeast(0)
        layout(maxWidthPx, height) {
            imagePlaceable?.let { placeable ->
                val x = if (floatLeft) 0 else maxWidthPx - placeable.width
                placeable.placeRelative(x = x.coerceAtLeast(0), y = 0)
            }
        }
    }
}

internal fun layoutSharedNativeWrappedLines(
    text: AnnotatedString,
    style: TextStyle,
    textMeasurer: TextMeasurer,
    constraints: Constraints,
    currentY: Float,
    effectiveImageWidth: Int,
    effectiveImageHeight: Int,
    floatLeft: Boolean,
    lines: MutableList<SharedNativeWrappedTextLine>
): Float {
    var y = currentY
    var textOffset = 0
    while (textOffset < text.length) {
        val isBesideImage = y < effectiveImageHeight
        val currentMaxWidth = if (isBesideImage) {
            (constraints.maxWidth - effectiveImageWidth).coerceAtLeast(0)
        } else {
            constraints.maxWidth
        }
        if (currentMaxWidth <= 0) {
            if (isBesideImage) {
                y = effectiveImageHeight.toFloat()
                continue
            }
            break
        }

        val lineConstraints = constraints.copy(minWidth = 0, maxWidth = currentMaxWidth)
        val remainingText = text.subSequence(textOffset, text.length)
        val measuredRemaining = textMeasurer.measure(
            text = remainingText,
            style = style,
            constraints = lineConstraints
        )
        val firstLineEndOffset = measuredRemaining.getLineEnd(0, visibleEnd = true)
        if (firstLineEndOffset == 0 && remainingText.length > 0) {
            textOffset++
            continue
        }
        if (firstLineEndOffset == 0) break

        val lineText = remainingText.subSequence(0, firstLineEndOffset)
        val lineLayout = textMeasurer.measure(
            text = lineText,
            style = style,
            constraints = lineConstraints
        )
        val x = if (isBesideImage && floatLeft) effectiveImageWidth.toFloat() else 0f
        lines += SharedNativeWrappedTextLine(
            text = lineText,
            layout = lineLayout,
            topLeft = Offset(x, y)
        )
        y += lineLayout.size.height
        textOffset += firstLineEndOffset
        while (textOffset < text.length && text.text[textOffset].isWhitespace()) {
            textOffset++
        }
    }
    return y
}

internal data class SharedNativeWrappedAnnotation(
    val tag: String,
    val item: String
)

internal fun List<SharedNativeWrappedTextLine>.sharedNativeWrappedLineSignature(): String {
    return joinToString(separator = "|") { line ->
        "${line.text.hashCode()}:${line.layout.size.width}x${line.layout.size.height}@" +
            "${line.topLeft.x.roundToInt()},${line.topLeft.y.roundToInt()}"
    }
}

internal fun SharedNativeWrappedTextLine.hitAnnotation(offset: Offset): SharedNativeWrappedAnnotation? {
    val local = Offset(offset.x - topLeft.x, offset.y - topLeft.y)
    if (
        local.x < 0f ||
        local.y < 0f ||
        local.x > layout.size.width.toFloat() ||
        local.y > layout.size.height.toFloat()
    ) {
        return null
    }
    val textOffset = layout.getOffsetForPosition(local).coerceIn(0, text.length)
    return text.stringAnnotationAt(ReaderNativeAnnotationUrl, textOffset)?.let { href ->
        SharedNativeWrappedAnnotation(ReaderNativeAnnotationUrl, href)
    } ?: text.stringAnnotationAt(ReaderNativeAnnotationHighlight, textOffset)?.let { highlightId ->
        SharedNativeWrappedAnnotation(ReaderNativeAnnotationHighlight, highlightId)
    }
}

internal fun List<SemanticParagraph>.sharedNativeCollapsedParagraphGapPx(
    index: Int,
    settings: ReaderSettings,
    density: Density
): Float {
    val current = getOrNull(index) ?: return 0f
    val next = getOrNull(index + 1) ?: return 0f
    val explicitGap = maxOf(
        current.style.blockStyle.margin.bottom.safeDp(),
        next.style.blockStyle.margin.top.safeDp()
    )
    return with(density) {
        if (explicitGap != 0.dp) {
            explicitGap.toPx()
        } else {
            (settings.sharedNativeFontSizeSp() * settings.paragraphSpacing).sp.toPx()
        }
    }
}

@Composable
internal fun SharedNativeMathBlock(
    block: SemanticMath,
    foreground: Color,
    settings: ReaderSettings,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val fontSizeSp = settings.sharedNativeFontSizeSp()
    val image = remember(block.svgContent, block.svgWidth, block.svgHeight, block.svgViewBox, block.style, fontSizeSp, density) {
        block.toSharedNativeSvgImage(fontSizeSp, density)
    }
    if (image != null && imageContent != null) {
        SharedNativeImageBlock(
            block = image,
            foreground = foreground,
            settings = settings,
            imageContent = imageContent,
            modifier = modifier
        )
    } else {
        Text(
            text = block.altText ?: "Equation",
            color = foreground,
            modifier = modifier,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
internal fun SharedNativeImageBlock(
    block: SemanticImage,
    foreground: Color,
    settings: ReaderSettings,
    imageContent: (@Composable (SemanticImage, Modifier) -> Unit)?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = block.imageContentAlignment()
    ) {
        // Android's `boundedImageMaxHeightDp` uses the box's own max height when it is specified,
        // finite and positive. Its second branch falls back to the paginator's stored
        // `ImageBlock.expectedHeight`; `SemanticImage` has no such field, so a wrapping-content
        // block here reports an unbounded max height and is left unclamped -- exactly what Android
        // does when it has no measured height either.
        val imageModifier = Modifier.sharedNativeImageSize(block, settings, maxWidth, maxHeight)
        if (imageContent != null) {
            imageContent(block, imageModifier)
        } else {
            Text(
                text = block.altText?.takeIf { it.isNotBlank() } ?: block.path.substringAfterLast('/').substringAfterLast('\\'),
                color = foreground.copy(alpha = 0.7f),
                modifier = imageModifier,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun SemanticMath.toSharedNativeSvgImage(
    fontSizeSp: Float,
    density: Density,
): SemanticImage? {
    val svg = svgContent?.takeIf { it.isNotBlank() } ?: return null
    val viewBoxSize = svgViewBox.sharedNativeSvgViewBoxSize()
    return SemanticImage(
        path = "data:image/svg+xml;base64,${Base64.Default.encode(svg.encodeToByteArray())}",
        altText = altText ?: "SVG Image",
        // px/pt/unitless resolve in dp-space as before; em/ex now resolve against
        // the ambient font via Android's own parser instead of dropping to viewBox.
        intrinsicWidth = svgWidth.sharedNativeSvgDimensionPx()
            ?: nativeMathSvgDimensionDp(svgWidth, fontSizeSp, density)
            ?: viewBoxSize?.first,
        intrinsicHeight = svgHeight.sharedNativeSvgDimensionPx()
            ?: nativeMathSvgDimensionDp(svgHeight, fontSizeSp, density)
            ?: viewBoxSize?.second,
        style = style,
        elementId = elementId,
        cfi = cfi,
        blockIndex = blockIndex
    )
}

internal fun String?.sharedNativeSvgDimensionPx(): Float? {
    val trimmed = this?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val numeric = trimmed
        .removeSuffix("px")
        .removeSuffix("PX")
        .toFloatOrNull()
        ?.takeIf { it > 0f }
    if (numeric != null) return numeric
    val pointValue = trimmed
        .removeSuffix("pt")
        .removeSuffix("PT")
        .toFloatOrNull()
        ?.takeIf { it > 0f }
    return pointValue?.let { it * 1.3333334f }
}

internal fun String?.sharedNativeSvgViewBoxSize(): Pair<Float, Float>? {
    val parts = this
        ?.trim()
        ?.split(Regex("[,\\s]+"))
        ?.mapNotNull { it.toFloatOrNull() }
        ?: return null
    if (parts.size < 4) return null
    val width = parts[2]
    val height = parts[3]
    return if (width > 0f && height > 0f) width to height else null
}

internal fun SemanticImage.imageContentAlignment(): Alignment =
    nativeImageContentAlignment(style.blockStyle)

internal fun SemanticImage.sharedNativeImageContentScale(): ContentScale =
    nativeImageContentScale(style.blockStyle)

internal fun SemanticImage.sharedNativeImageColorMatrix(): FloatArray? {
    if (style.blockStyle.filter != "invert(100%)") return null
    return nativeInvertColorMatrix()
}

/**
 * The filter a native image is drawn with.
 *
 * An e-ink panel dithers any colour it is handed, so a mono profile greys the bitmap
 * itself rather than tinting the whole surface (a root colour matrix would also grey the
 * reader's chrome and the page chrome it is told to draw). Desaturation wins over the
 * book's invert filter: the image is being flattened either way, and inverting first
 * would just turn a photograph into its negative on a resting page.
 */
internal fun SemanticImage.sharedNativeImageColorFilter(eInk: Boolean = false): ColorFilter? {
    val matrix = if (eInk) eInkImageColorMatrix() else sharedNativeImageColorMatrix() ?: return null
    return ColorFilter.colorMatrix(ColorMatrix(matrix))
}

@Composable
internal fun Modifier.sharedNativeImageSize(
    block: SemanticImage,
    settings: ReaderSettings,
    maxWidth: Dp,
    maxHeight: Dp = Dp.Unspecified
): Modifier {
    val density = LocalDensity.current
    val style = block.style.blockStyle
    val imageScale = settings.imageScale.coerceIn(0.5f, 2f)
    val scaledSize = sharedNativeImageRenderSizeDp(
        block = block,
        density = density,
        maxWidth = maxWidth,
        imageScale = imageScale,
        maxHeightPx = sharedNativeImageMaxHeightPx(density, maxHeight)
    )

    return this
        .then(
            if (scaledSize != null) {
                Modifier
                    .width(scaledSize.first)
                    .height(scaledSize.second)
            } else if (style.width.isPositiveSpecified()) {
                Modifier.width(style.width)
            } else {
                Modifier.fillMaxWidth()
            }
        )
        .then(
            if (scaledSize == null && style.maxWidth.isPositiveSpecified()) {
                Modifier.widthIn(max = style.maxWidth)
            } else {
                Modifier
            }
        )
        .then(
            if (scaledSize == null) {
                val fallbackHeight = style.height.takeIfPositiveSpecified()
                    ?: with(density) { (settings.sharedNativeFontSizeSp() * 8f).sp.toDp() }
                Modifier.height(fallbackHeight)
            } else {
                Modifier
            }
        )
}
