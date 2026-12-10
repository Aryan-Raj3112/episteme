package com.aryan.reader.shared.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import com.aryan.reader.paginatedreader.MATH_PLACEHOLDER_CHAR
import com.aryan.reader.shared.SharedNativePaginationBaseFontSizeSp
import com.aryan.reader.shared.sharedNativeFontSizeSp
import com.aryan.reader.shared.sharedNativeParagraphGapMultiplier
import com.aryan.reader.shared.sharedPaginationBaseLineHeightSp
import com.aryan.reader.shared.sharedPaginationLineHeightMultiplier
import com.aryan.reader.shared.ui.sharedNativeBaselineShift
import com.aryan.reader.shared.ui.sharedNativeInlineMathId
import com.aryan.reader.shared.ui.sharedNativeInlineMathMetrics
import com.aryan.reader.shared.ui.sharedNativeVerticalAlignEm
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.aryan.reader.paginatedreader.BlockStyle
import com.aryan.reader.paginatedreader.BlockStyleReset
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.resolveReaderLineHeight
import com.aryan.reader.paginatedreader.sharedPublicationLineHeight
import com.aryan.reader.paginatedreader.flexMainAxisGap
import com.aryan.reader.paginatedreader.isFlexRow
import com.aryan.reader.paginatedreader.imagePageHeightBudgetPx
import com.aryan.reader.paginatedreader.intrinsicImageWidthPx
import com.aryan.reader.paginatedreader.isProportionalImageWidth
import com.aryan.reader.paginatedreader.PaginationStackFragmentationPlan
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
import com.aryan.reader.paginatedreader.SemanticTableCell
import com.aryan.reader.paginatedreader.SemanticTextBlock
import com.aryan.reader.paginatedreader.SemanticWrappingBlock
import com.aryan.reader.paginatedreader.adjustPaginationSplitForSemanticRubies
import com.aryan.reader.paginatedreader.endOffsetForColumnPrefix
import com.aryan.reader.paginatedreader.isTateChuYoko
import com.aryan.reader.paginatedreader.isVerticalSemanticBlock
import com.aryan.reader.paginatedreader.segmentBlocksByWritingMode
import com.aryan.reader.paginatedreader.layoutVerticalParagraph
import com.aryan.reader.paginatedreader.isVerticalWriting
import com.aryan.reader.paginatedreader.lineHeightWithRubyReserve
import com.aryan.reader.paginatedreader.resolveReaderBlockFontFamily
import com.aryan.reader.paginatedreader.resolveReaderBlockFontWeight
import com.aryan.reader.paginatedreader.paginateVerticalFlow
import com.aryan.reader.paginatedreader.planPaginationStackFragmentation
import com.aryan.reader.paginatedreader.sliceSemanticRubies
import com.aryan.reader.paginatedreader.verticalGlyphCache
import com.aryan.reader.paginatedreader.verticalPitchPx
import com.aryan.reader.paginatedreader.RubyAnnotation
import com.aryan.reader.paginatedreader.toRubyAnnotation
import com.aryan.reader.paginatedreader.VerticalGlyphMeasurer
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

class SharedMeasuredEpubPaginator(
    private val textMeasurer: TextMeasurer,
    private val density: Density,
    private val fontFamily: FontFamily = FontFamily.Default,
    private val pageCache: SharedEpubPaginationCache? = null,
    private val cacheWriteScope: CoroutineScope? = null
) : SharedReaderPaginator {

    override suspend fun paginate(
        book: SharedEpubBook,
        settings: ReaderSettings,
        viewport: ReaderViewportSpec,
        readCache: Boolean
    ): List<ReaderPage> {
        currentCoroutineContext().ensureActive()
        if (readCache) {
            pageCache?.load(
                book = book,
                settings = settings,
                viewport = viewport,
                density = density.density,
                fontScale = density.fontScale
            )?.let { cached ->
                logEpubPagination {
                    "cache_hit book=\"${book.title.logPreview()}\" pages=${cached.size} " +
                        "viewport=${viewport.widthPx}x${viewport.heightPx} spread=${settings.pageSpreadMode}"
                }
                logEpubPageFit {
                    "page_fit layer=cache_hit book=\"${book.title.logPreview()}\" pages=${cached.size} " +
                        "note=clear_book_cache_to_capture_layer_measured"
                }
                return cached
            }
        }

        currentCoroutineContext().ensureActive()
        val geometryTerms = measuredPageGeometryTerms(settings, viewport, density.density)
        val geometry = geometryTerms.geometry
        logEpubPagination {
            "paginate_start book=\"${book.title.logPreview()}\" chapters=${book.chapters.size} " +
                "viewport=${viewport.widthPx}x${viewport.heightPx} page=${geometry.pageWidthPx}x${geometry.pageHeightPx} " +
                "spread=${settings.pageSpreadMode} font=${settings.fontSize} lineSpacing=${settings.lineSpacing} " +
                "margins=${settings.resolvedHorizontalMargin}x${settings.resolvedVerticalMargin} " +
                "pageWidthSetting=${settings.pageWidth} density=${density.density} fontScale=${density.fontScale}"
        }
        val baseStyle = measurementBaseStyle(settings, fontFamily)
        val liveStyling = livePaginationStyling(book, settings, viewport, geometry, density.density)
        val pages = mutableListOf<ReaderPage>()
        book.chapters.forEachIndexed { chapterIndex, chapter ->
            currentCoroutineContext().ensureActive()
            yield()
            pages += paginateChapter(
                chapter = chapter,
                chapterIndex = chapterIndex,
                firstPageIndex = pages.size,
                settings = settings,
                geometry = geometry,
                baseStyle = baseStyle,
                liveStyling = liveStyling
            )
        }
        currentCoroutineContext().ensureActive()
        val measuredPages = pages.mapIndexed { index, page -> page.copy(pageIndex = index) }
        pageCache?.let { cache ->
            val savePages = suspend {
                cache.save(
                    book = book,
                    settings = settings,
                    viewport = viewport,
                    pages = measuredPages,
                    density = density.density,
                    fontScale = density.fontScale
                )
            }
            if (cacheWriteScope != null) {
                cacheWriteScope.launch { savePages() }
            } else {
                savePages()
            }
        }
        logEpubPagination {
            "paginate_complete book=\"${book.title.logPreview()}\" pages=${measuredPages.size} " +
                "viewport=${viewport.widthPx}x${viewport.heightPx} page=${geometry.pageWidthPx}x${geometry.pageHeightPx}"
        }
        return measuredPages
    }

    suspend fun paginateChapterWindow(
        book: SharedEpubBook,
        settings: ReaderSettings,
        viewport: ReaderViewportSpec,
        chapterIndex: Int,
        firstPageIndex: Int
    ): List<ReaderPage> {
        currentCoroutineContext().ensureActive()
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return emptyList()
        val geometryTerms = measuredPageGeometryTerms(settings, viewport, density.density)
        val geometry = geometryTerms.geometry
        val baseStyle = measurementBaseStyle(settings, fontFamily)
        logEpubPagination {
            "chapter_window_start book=\"${book.title.logPreview()}\" chapter=$chapterIndex " +
                "firstPage=${firstPageIndex + 1} viewport=${viewport.widthPx}x${viewport.heightPx} " +
                "page=${geometry.pageWidthPx}x${geometry.pageHeightPx}"
        }
        val pages = paginateChapter(
            chapter = chapter,
            chapterIndex = chapterIndex,
            firstPageIndex = firstPageIndex,
            settings = settings,
            geometry = geometry,
            baseStyle = baseStyle,
            liveStyling = livePaginationStyling(book, settings, viewport, geometry, density.density)
        ).mapIndexed { index, page -> page.copy(pageIndex = firstPageIndex + index) }
        logEpubPagination {
            "chapter_window_complete book=\"${book.title.logPreview()}\" chapter=$chapterIndex " +
                "pages=${pages.size} firstPage=${firstPageIndex + 1}"
        }
        return pages
    }

    private suspend fun paginateChapter(
        chapter: SharedEpubChapter,
        chapterIndex: Int,
        firstPageIndex: Int,
        settings: ReaderSettings,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        liveStyling: LivePaginationStyling
    ): List<ReaderPage> {
        currentCoroutineContext().ensureActive()
        val sourceBlocks = restyleChapterBlocksForPagination(chapter, liveStyling)
            .ifEmpty { chapter.semanticBlocks.ifEmpty { chapter.plainText.toPlainSemanticBlocks() } }
        if (sourceBlocks.isEmpty()) {
            return listOf(
                ReaderPage(
                    pageIndex = firstPageIndex,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapter.title,
                    text = "",
                    startOffset = 0,
                    endOffset = 0
                )
            )
        }

        val pages = mutableListOf<ReaderPage>()
        val queue = ArrayDeque<SemanticBlock>()
        var pageBlocks = mutableListOf<SemanticBlock>()
        var pageBlockFits = mutableListOf<MeasuredPageBlockFit>()
        var usedHeight = 0

        logEpubPagination {
            "chapter_start chapter=$chapterIndex title=\"${chapter.title.logPreview()}\" " +
                "sourceBlocks=${sourceBlocks.size} plainChars=${chapter.plainText.length} pageHeightPx=${geometry.pageHeightPx}"
        }

        fun addPageBlock(block: SemanticBlock, blockHeight: Int, spaceBefore: Int) {
            pageBlocks += block
            pageBlockFits += block.toMeasuredPageBlockFit(
                order = pageBlockFits.size,
                blockHeightPx = blockHeight,
                spaceBeforePx = spaceBefore,
                topMarginPx = block.effectiveTopMarginPx(),
                bottomMarginPx = block.effectiveBottomMarginPx(settings)
            )
            usedHeight += blockHeight + spaceBefore
        }

        fun emitPage(reason: String) {
            if (pageBlocks.isEmpty()) return
            val page = pageBlocks.toReaderPage(
                pageIndex = firstPageIndex + pages.size,
                chapterIndex = chapterIndex,
                chapterTitle = chapter.title
            )
            logEpubPagination {
                "emit_page reason=$reason page=${page.pageIndex + 1} chapter=$chapterIndex " +
                    "usedPx=$usedHeight pageHeightPx=${geometry.pageHeightPx} remainingPx=${geometry.pageHeightPx - usedHeight} " +
                    "blocks=${pageBlocks.size} range=${page.startOffset}..${page.endOffset} textChars=${page.text.length}"
            }
            val remainingPx = geometry.pageHeightPx - usedHeight
            if (remainingPx < 0) {
                logEpubPageFit {
                    "page_fit layer=measured_overflow reason=$reason page=${page.pageIndex + 1} chapter=$chapterIndex " +
                        "usedPx=$usedHeight pageHeightPx=${geometry.pageHeightPx} remainingPx=$remainingPx " +
                        "blocks=${pageBlocks.size} range=${page.startOffset}..${page.endOffset} " +
                        "textChars=${page.text.length} tail=\"${pageBlockFits.measuredPageFitTail()}\""
                }
                logEpubCutoff {
                    "cutoff_probe layer=measured_overflow reason=$reason page=${page.pageIndex + 1} chapter=$chapterIndex " +
                        "usedPx=$usedHeight pageHeightPx=${geometry.pageHeightPx} remainingPx=$remainingPx " +
                        "overflowPx=${(-remainingPx).coerceAtLeast(0)} blocks=${pageBlocks.size} " +
                        "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length} " +
                        "tail=\"${pageBlockFits.measuredPageFitTail()}\""
                }
            }
            logReaderGapPagination {
                val firstTopMargin = pageBlocks.firstOrNull()?.effectiveTopMarginPx() ?: 0
                val trailingBottomMargin = pageBlocks.lastOrNull()?.effectiveBottomMarginPx(settings) ?: 0
                "paginator_page layer=measured_page reason=$reason page=${page.pageIndex + 1} " +
                    "chapter=$chapterIndex usedPx=$usedHeight pageHeightPx=${geometry.pageHeightPx} " +
                    "remainingPx=${geometry.pageHeightPx - usedHeight} blocks=${pageBlocks.size} " +
                    "firstTopMarginPx=$firstTopMargin trailingBottomMarginPx=$trailingBottomMargin " +
                    "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length}"
            }
            pages += page
            pageBlocks = mutableListOf()
            pageBlockFits = mutableListOf()
            usedHeight = 0
        }

        var processedBlocks = 0
        suspend fun drainHorizontalBlocks() {
            while (queue.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                processedBlocks += 1
                if (processedBlocks % 8 == 0) yield()
                val block = queue.removeFirst()
                val blockHeight = measureBlock(block, geometry, baseStyle, settings)
                val spaceBeforeBlock = block.collapsedMarginBefore(pageBlocks.lastOrNull(), settings)
                val requiredHeight = blockHeight + spaceBeforeBlock
                val fitsCurrent = requiredHeight <= geometry.pageHeightPx - usedHeight
                if (fitsCurrent) {
                    addPageBlock(block, blockHeight, spaceBeforeBlock)
                    continue
                }

                val remainingHeight = (geometry.pageHeightPx - usedHeight).coerceAtLeast(0)
                val splitAvailableHeight = (remainingHeight - spaceBeforeBlock).coerceAtLeast(0)
                val split = splitBlock(block, splitAvailableHeight, geometry, baseStyle, settings)
                if (split != null && split.first.hasReadableContent()) {
                    val splitHeight = measureBlock(split.first, geometry, baseStyle, settings)
                    if (spaceBeforeBlock + splitHeight <= remainingHeight) {
                        logEpubPagination {
                            "split_current block=${block.kindName()} blockPx=$blockHeight splitPx=$splitHeight " +
                                "spaceBeforePx=$spaceBeforeBlock remainingPx=$remainingHeight " +
                                "splitAvailablePx=$splitAvailableHeight usedPx=$usedHeight " +
                                "pageHeightPx=${geometry.pageHeightPx} chapter=$chapterIndex"
                        }
                        addPageBlock(split.first, splitHeight, spaceBeforeBlock)
                        if (split.second.hasReadableContent()) queue.addFirst(split.second)
                        emitPage("split_current")
                        continue
                    }
                    logEpubPageFit {
                        "page_fit layer=split_rejected block=${block.kindName()} chapter=$chapterIndex " +
                            "spaceBeforePx=$spaceBeforeBlock splitPx=$splitHeight remainingPx=$remainingHeight " +
                            "splitAvailablePx=$splitAvailableHeight pageHeightPx=${geometry.pageHeightPx}"
                    }
                }

                emitPage("before_block")
                val newPageSpaceBefore = block.collapsedMarginBefore(previous = null, settings)
                if (blockHeight + newPageSpaceBefore <= geometry.pageHeightPx) {
                    addPageBlock(block, blockHeight, newPageSpaceBefore)
                    continue
                }

                val oversizedAvailableHeight = (geometry.pageHeightPx - newPageSpaceBefore).coerceAtLeast(0)
                val oversizedSplit = splitBlock(block, oversizedAvailableHeight, geometry, baseStyle, settings)
                if (oversizedSplit != null && oversizedSplit.first.hasReadableContent()) {
                    val splitHeight = measureBlock(oversizedSplit.first, geometry, baseStyle, settings)
                    val page = listOf(oversizedSplit.first).toReaderPage(
                        pageIndex = firstPageIndex + pages.size,
                        chapterIndex = chapterIndex,
                        chapterTitle = chapter.title
                    )
                    logEpubPagination {
                        "emit_page reason=split_oversized page=${page.pageIndex + 1} chapter=$chapterIndex " +
                            "block=${block.kindName()} blockPx=$blockHeight splitPx=$splitHeight " +
                            "spaceBeforePx=$newPageSpaceBefore pageHeightPx=${geometry.pageHeightPx} " +
                            "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length}"
                    }
                    logOversizedMeasuredPageFit(
                        reason = "split_oversized",
                        page = page,
                        chapterIndex = chapterIndex,
                        block = oversizedSplit.first,
                        blockHeightPx = splitHeight,
                        spaceBeforePx = newPageSpaceBefore,
                        pageHeightPx = geometry.pageHeightPx,
                        topMarginPx = oversizedSplit.first.effectiveTopMarginPx(),
                        bottomMarginPx = oversizedSplit.first.effectiveBottomMarginPx(settings)
                    )
                    pages += page
                    if (oversizedSplit.second.hasReadableContent()) queue.addFirst(oversizedSplit.second)
                } else {
                    val page = listOf(block).toReaderPage(
                        pageIndex = firstPageIndex + pages.size,
                        chapterIndex = chapterIndex,
                        chapterTitle = chapter.title
                    )
                    logEpubPagination {
                        "emit_page reason=unsplittable_oversized page=${page.pageIndex + 1} chapter=$chapterIndex " +
                            "block=${block.kindName()} blockPx=$blockHeight pageHeightPx=${geometry.pageHeightPx} " +
                            "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length}"
                    }
                    logOversizedMeasuredPageFit(
                        reason = "unsplittable_oversized",
                        page = page,
                        chapterIndex = chapterIndex,
                        block = block,
                        blockHeightPx = blockHeight,
                        spaceBeforePx = newPageSpaceBefore,
                        pageHeightPx = geometry.pageHeightPx,
                        topMarginPx = block.effectiveTopMarginPx(),
                        bottomMarginPx = block.effectiveBottomMarginPx(settings)
                    )
                    pages += page
                }
            }
        }

        suspend fun drainVerticalBlocks() {
            if (queue.isEmpty()) return
            val glyphCaches = mutableMapOf<String, MutableMap<com.aryan.reader.paginatedreader.VerticalGlyphCacheKey, Size>>()
            fun cacheFor(params: VerticalSemanticTextParams) =
                glyphCaches.getOrPut(
                    listOf(
                        params.fontFamily.toString(),
                        params.fontWeight.toString(),
                        params.fontFeatureSettings.orEmpty(),
                        params.fontSizePx.toString()
                    ).joinToString("|")
                ) { verticalGlyphCache() }

            fun expandVerticalFlow(block: SemanticBlock): List<SemanticBlock> =
                if (block is SemanticFlexContainer && block.isVerticalSemanticBlock() &&
                    block.style.blockStyle.display != "reader-chant-flow"
                ) {
                    block.children.flatMap { expandVerticalFlow(it) }
                } else {
                    listOf(block)
                }

            suspend fun verticalFlowWidth(block: SemanticBlock): Int = when (block) {
                is SemanticTextBlock -> {
                    val params = block.verticalTextParams(baseStyle, settings, geometry)
                    measureVerticalSemanticText(
                        block, params,
                        verticalGlyphMeasurer(params), cacheFor(params)
                    ) + block.style.blockStyle.padding.horizontalPx() +
                        block.style.blockStyle.horizontalBorderPx()
                }
                is SemanticImage -> {
                    val columnHeightPx = (geometry.pageHeightPx -
                        block.style.blockStyle.padding.verticalPx() -
                        block.style.blockStyle.verticalBorderPx()).coerceAtLeast(48).toFloat()
                    measureVerticalSemanticImage(
                        block, geometry.pageWidthPx, columnHeightPx, settings
                    ) + block.style.blockStyle.padding.horizontalPx() +
                        block.style.blockStyle.horizontalBorderPx()
                }
                is SemanticSpacer -> 0
                else -> geometry.pageWidthPx
            }

            fun verticalSpaceBefore(previous: SemanticBlock?, current: SemanticBlock): Int {
                val left = current.style.blockStyle.margin.left.toPxIfSpecified()
                if (previous == null) return 0
                val previousRight = previous.style.blockStyle.margin.right.toPxIfSpecified()
                return maxOf(previousRight, left)
            }

            suspend fun verticalFlowSplit(
                block: SemanticBlock,
                availableWidthPx: Int
            ): Pair<SemanticBlock, SemanticBlock>? {
                if (block !is SemanticTextBlock || availableWidthPx <= 0) return null
                val params = block.verticalTextParams(baseStyle, settings, geometry)
                val padH = block.style.blockStyle.padding.horizontalPx() +
                    block.style.blockStyle.horizontalBorderPx()
                return splitVerticalSemanticText(
                    block, params, (availableWidthPx - padH).coerceAtLeast(0),
                    verticalGlyphMeasurer(params), cacheFor(params)
                )
            }

            // Horizontal fallbacks (tables, lists, …) are pre-split with the
            // tested horizontal path so they always fit their own page.
            val ready = ArrayDeque<SemanticBlock>()
            for (source in queue.flatMap { expandVerticalFlow(it) }) {
                currentCoroutineContext().ensureActive()
                if (source is SemanticTextBlock || source is SemanticImage || source is SemanticSpacer) {
                    ready.add(source)
                    continue
                }
                var pending: SemanticBlock? = source
                var guard = 0
                while (pending != null && guard++ < 32) {
                    currentCoroutineContext().ensureActive()
                    val fallback = pending
                    val height = measureBlock(fallback, geometry, baseStyle, settings) +
                        fallback.collapsedMarginBefore(null, settings)
                    if (height <= geometry.pageHeightPx) {
                        ready.add(fallback)
                        pending = null
                    } else {
                        val split = splitBlock(fallback, geometry.pageHeightPx, geometry, baseStyle, settings)
                        if (split == null || !split.first.hasReadableContent()) {
                            ready.add(fallback)
                            pending = null
                        } else {
                            ready.add(split.first)
                            pending = if (split.second.hasReadableContent()) split.second else null
                        }
                    }
                }
            }
            queue.clear()
            paginateVerticalFlow(
                blocks = ready.toList(),
                contentWidthPx = geometry.pageWidthPx,
                widthOf = { verticalFlowWidth(it) },
                spaceBefore = { previous, current -> verticalSpaceBefore(previous, current) },
                splitForWidth = { block, availableWidthPx -> verticalFlowSplit(block, availableWidthPx) },
                isFullWidth = { it !is SemanticTextBlock && it !is SemanticImage && it !is SemanticSpacer },
                hasContent = { it.hasReadableContent() },
                onEmitPage = { pageBlocks ->
                    pages += pageBlocks.toReaderPage(
                        pageIndex = firstPageIndex + pages.size,
                        chapterIndex = chapterIndex,
                        chapterTitle = chapter.title
                    )
                }
            )
        }

        for (segment in segmentBlocksByWritingMode(sourceBlocks, SemanticBlock::isVerticalSemanticBlock)) {
            currentCoroutineContext().ensureActive()
            queue.addAll(segment.blocks)
            if (segment.isVertical) {
                drainVerticalBlocks()
            } else {
                drainHorizontalBlocks()
            }
        }
        // Android benchmark parity: `paginateReaderBlocks` commits its trailing partial
        // page (`commitPage("final")`) and `paginateVerticalFlow` ends with `emit()`.
        // Without this flush a chapter whose last blocks land mid-page leaves them in
        // `pageBlocks` and returns one page short, so the chapter's tail is on no page
        // record at all — measured pagination hides the end of every such chapter.
        emitPage("final")
        val chapterPages = pages.ifEmpty {
            listOf(
                ReaderPage(
                    pageIndex = firstPageIndex,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapter.title,
                    text = chapter.plainText.trim(),
                    startOffset = 0,
                    endOffset = chapter.plainText.length
                )
            )
        }
        logEpubPagination {
            "chapter_complete chapter=$chapterIndex pages=${chapterPages.size} title=\"${chapter.title.logPreview()}\""
        }
        return chapterPages
    }

    private suspend fun measureBlock(
        block: SemanticBlock,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Int {
        currentCoroutineContext().ensureActive()
        val padding = block.style.blockStyle.padding.verticalPx()
        val borders = block.style.blockStyle.verticalBorderPx()
        val contentWidth = block.measuredTextContentWidthPx(geometry)
        val contentHeight = when (block) {
            is SemanticTextBlock -> measureTextBlock(block, contentWidth, baseStyle, settings)
            is SemanticList -> measureBlockStack(
                blocks = block.items,
                geometry = geometry,
                baseStyle = baseStyle,
                settings = settings,
                includeTrailingBottomMargin = true
            )
            is SemanticTable -> measureTable(block, geometry, baseStyle, settings)
            is SemanticFlexContainer -> measureBlockStack(
                blocks = block.children,
                geometry = geometry,
                baseStyle = baseStyle,
                settings = settings,
                includeTrailingBottomMargin = true
            ) + flexGapPx(block.style.blockStyle, block.children.size)
            is SemanticWrappingBlock -> measureWrapping(block, geometry, baseStyle, settings)
            is SemanticImage -> measureImage(block, geometry, settings)
            is SemanticMath -> measureMath(block, geometry, baseStyle, settings)
            // Android benchmark parity (`SharedContentStyler`: non-break spacer
            // is a fixed 8.dp box, break spacer is one base-font line): raw px
            // constants here measured density-blind and disagreed with both
            // Android and the 16.dp the renderer drew, so rules sat in the
            // wrong place and pagination could clip them.
            is SemanticSpacer -> with(density) {
                if (block.isExplicitLineBreak) settings.sharedNativeFontSizeSp().sp.toPx().roundToInt()
                else 8.dp.toPx().roundToInt()
            }
        }
        return (contentHeight + padding + borders).coerceAtLeast(1)
    }

    private suspend fun measureBlockStack(
        blocks: List<SemanticBlock>,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings,
        includeTrailingBottomMargin: Boolean
    ): Int {
        if (blocks.isEmpty()) return 0
        val items = mutableListOf<PaginationStackItem>()
        for (block in blocks) {
            items += PaginationStackItem(
                contentHeightPx = measureBlock(block, geometry, baseStyle, settings),
                marginTopPx = block.effectiveTopMarginPx(),
                marginBottomPx = block.effectiveBottomMarginPx(settings)
            )
        }
        return collapsedPaginationStackHeight(
            items = items,
            includeTrailingBottomMargin = includeTrailingBottomMargin
        )
    }

    private suspend fun measureTextBlock(
        block: SemanticTextBlock,
        widthPx: Int,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Int {
        currentCoroutineContext().ensureActive()
        val style = block.textStyle(baseStyle, settings)
        val annotated = block.toAnnotatedString(style.fontSize.value, style.textAlign, baseStyle.fontFamily)
        val minimumLineHeight = style.lineHeight.takeIfSpecified()
            ?.let { lineHeight -> with(density) { lineHeight.toPx().roundToInt() } }
            ?: with(density) { settings.sharedPaginationBaseLineHeightSp().sp.toPx().roundToInt() }
        if (annotated.text.isBlank()) return minimumLineHeight.coerceAtLeast(1)
        return measureTextLayout(annotated, style, widthPx, block.mathPlaceholderRanges(style.fontSize.value))
            .size
            .height
            .let { height ->
                height + centeredTextSafetyPaddingPx(style)
            }
            .coerceAtLeast(minimumLineHeight.coerceAtLeast(1))
    }

    private suspend fun measureTextLayout(
        text: AnnotatedString,
        style: TextStyle,
        widthPx: Int,
        placeholders: List<AnnotatedString.Range<Placeholder>> = emptyList()
    ): TextLayoutResult {
        currentCoroutineContext().ensureActive()
        return withContext(Dispatchers.Main) {
            textMeasurer.measure(
                text = text,
                style = style,
                placeholders = placeholders,
                constraints = Constraints(maxWidth = widthPx.coerceAtLeast(1))
            )
        }
    }

    private suspend fun measureTable(
        block: SemanticTable,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Int {
        if (block.rows.isEmpty()) return 1
        return block.rows.sumOf { row ->
            row.maxOfOrNull { cell ->
                measureBlockStack(
                    blocks = cell.content,
                    geometry = geometry,
                    baseStyle = baseStyle,
                    settings = settings,
                    includeTrailingBottomMargin = true
                )
            } ?: 1
        }
    }

    private suspend fun measureWrapping(
        block: SemanticWrappingBlock,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Int {
        val contentWidth = block.measuredTextContentWidthPx(geometry)
        val imageSize = measureImageSize(block.floatedImage, geometry, settings, maxWidthPx = contentWidth, density = density)
        if (imageSize.first <= 0 || imageSize.second <= 0) {
            return measureBlockStack(
                blocks = block.paragraphsToWrap,
                geometry = geometry,
                baseStyle = baseStyle,
                settings = settings,
                includeTrailingBottomMargin = true
            )
        }

        val wrappingWidth = (contentWidth - imageSize.first).coerceAtLeast(0)
        if (wrappingWidth <= 0) {
            val paragraphHeight = measureBlockStack(
                blocks = block.paragraphsToWrap,
                geometry = geometry,
                baseStyle = baseStyle,
                settings = settings,
                includeTrailingBottomMargin = true
            )
            return (imageSize.second + paragraphHeight).coerceAtLeast(1)
        }

        var currentY = 0f
        block.paragraphsToWrap.forEachIndexed { index, paragraph ->
            val style = paragraph.textStyle(baseStyle, settings)
            val annotated = paragraph.toAnnotatedString(style.fontSize.value, style.textAlign, baseStyle.fontFamily)
            currentY = measureWrappedParagraphLines(
                text = annotated,
                style = style,
                fullWidthPx = contentWidth,
                wrappingWidthPx = wrappingWidth,
                currentY = currentY,
                imageHeightPx = imageSize.second
            )
            if (index < block.paragraphsToWrap.lastIndex) {
                currentY += block.paragraphsToWrap.measuredCollapsedParagraphGapPx(index, settings)
            }
        }
        return maxOf(currentY.roundToInt(), imageSize.second).coerceAtLeast(1)
    }

    /**
     * Measures a paragraph that wraps beside a floated image. Each width region is laid out once
     * and its line metrics are summed; remeasuring the entire remaining suffix for every line made
     * this O(lines^2) in shaping work (a single 45-line paragraph took ~500 ms in the audit).
     */
    private suspend fun measureWrappedParagraphLines(
        text: AnnotatedString,
        style: TextStyle,
        fullWidthPx: Int,
        wrappingWidthPx: Int,
        currentY: Float,
        imageHeightPx: Int
    ): Float {
        if (text.text.isBlank()) {
            return currentY + (style.lineHeight.takeIfSpecified()?.let { with(density) { it.toPx() } } ?: 1f)
        }
        var y = currentY
        var textOffset = 0
        while (textOffset < text.length) {
            currentCoroutineContext().ensureActive()
            val isBesideImage = y < imageHeightPx
            val currentMaxWidth = if (isBesideImage) wrappingWidthPx else fullWidthPx
            if (currentMaxWidth <= 0) {
                if (isBesideImage) {
                    y = imageHeightPx.toFloat()
                    continue
                }
                break
            }
            val remaining = text.subSequence(textOffset, text.length)
            val layout = measureTextLayout(remaining, style, currentMaxWidth)
            var consumed = 0
            for (lineIndex in 0 until layout.lineCount) {
                // The image ends here: re-layout the rest at the full width instead of measuring
                // this line at the narrow width and the next one from scratch.
                if (isBesideImage && y >= imageHeightPx) break
                val lineEnd = layout.getLineEnd(lineIndex, visibleEnd = true)
                if (lineEnd == 0) {
                    if (remaining.length > 0) consumed = 1
                    break
                }
                val lineBottom = layout.getLineBottom(lineIndex)
                val previousBottom = if (lineIndex == 0) 0f else layout.getLineBottom(lineIndex - 1)
                y += lineBottom - previousBottom
                consumed = lineEnd
            }
            if (consumed == 0) {
                if (isBesideImage) {
                    y = imageHeightPx.toFloat()
                    continue
                }
                break
            }
            textOffset += consumed
            if (textOffset < text.length && text.text[textOffset].isWhitespace()) {
                while (textOffset < text.length && text.text[textOffset].isWhitespace()) {
                    textOffset++
                }
            }
        }
        return y
    }
    private fun List<SemanticParagraph>.measuredCollapsedParagraphGapPx(
        index: Int,
        settings: ReaderSettings
    ): Int {
        val current = getOrNull(index) ?: return 0
        val next = getOrNull(index + 1) ?: return 0
        return measuredCollapsedGapPx(
            current = current.style.blockStyle,
            next = next.style.blockStyle,
            fallbackSpacingPx = settings.renderedDefaultBlockSpacingPx()
        ) { margin -> margin.toPxIfSpecified() }
    }

    private suspend fun measureMath(
        block: SemanticMath,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Int {
        val explicit = block.svgHeight?.toCssPxOrNull(geometry.pageHeightPx)
        if (explicit != null) return explicit.coerceIn(16, geometry.pageHeightPx)
        return measureTextBlock(
            SemanticParagraph(
                text = block.altText ?: "Equation",
                spans = emptyList(),
                style = block.style,
                elementId = block.elementId,
                cfi = block.cfi,
                blockIndex = block.blockIndex
            ),
            geometry.pageWidthPx,
            baseStyle,
            settings
        )
    }

    private fun measureImage(block: SemanticImage, geometry: MeasuredPageGeometry, settings: ReaderSettings): Int {
        return measureImageSize(block, geometry, settings, maxWidthPx = geometry.pageWidthPx, density = density)
            .second
    }

    private suspend fun splitBlock(
        block: SemanticBlock,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        currentCoroutineContext().ensureActive()
        val minimumSplitHeight =
            with(density) { (settings.sharedPaginationBaseLineHeightSp() * 2f).sp.toPx().roundToInt() }
        if (availableHeight < minimumSplitHeight) return null
        return when (block) {
            is SemanticTextBlock -> splitTextBlock(block, availableHeight, geometry, baseStyle, settings)
            is SemanticList -> splitList(block, availableHeight, geometry, baseStyle, settings)
            is SemanticTable -> splitTable(block, availableHeight, geometry, baseStyle, settings)
            is SemanticFlexContainer -> splitFlex(block, availableHeight, geometry, baseStyle, settings)
            is SemanticWrappingBlock -> splitWrapping(block, availableHeight, geometry, baseStyle, settings)
            else -> null
        }
    }

    /**
     * Fragments a vertically stacked list of semantic blocks into (head, tail) under a height
     * budget, mirroring the Android engine's splitVerticalContentList. Whole children are
     * placed while they fit; the first overflowing child is fragmented in place when possible.
     *
     * Returns null when no progress is possible or when every child fits; a null second value
     * means the whole list fits within the budget.
     */
    private suspend fun splitSemanticStack(
        blocks: List<SemanticBlock>,
        availableHeightPx: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<List<SemanticBlock>, List<SemanticBlock>?>? {
        currentCoroutineContext().ensureActive()
        if (blocks.isEmpty() || availableHeightPx <= 0) return null

        val contentHeights = ArrayList<Int>(blocks.size)
        val collapsedGaps = ArrayList<Int>(blocks.size)
        val trailingBottomMargins = ArrayList<Int>(blocks.size)
        var previousBottom: Int? = null
        for (block in blocks) {
            val topMargin = block.effectiveTopMarginPx()
            contentHeights += measureBlock(block, geometry, baseStyle, settings)
            collapsedGaps += previousBottom?.let { maxOf(it, topMargin) } ?: topMargin
            val bottomMargin = block.effectiveBottomMarginPx(settings)
            trailingBottomMargins += bottomMargin
            previousBottom = bottomMargin
        }

        val fragmentResults = arrayOfNulls<Pair<SemanticBlock, SemanticBlock>>(blocks.size)
        val plan = planPaginationStackFragmentation(
            contentHeightsPx = contentHeights,
            collapsedGapsPx = collapsedGaps,
            trailingBottomMarginsPx = trailingBottomMargins,
            availableHeightPx = availableHeightPx,
            childCanFragment = { true },
            childFragmentHeadFits = { index, leftoverPx ->
                val fragments = splitBlock(blocks[index], leftoverPx, geometry, baseStyle, settings)
                if (fragments != null && fragments.first.hasReadableContent()) {
                    fragmentResults[index] = fragments
                    true
                } else {
                    false
                }
            }
        )

        return when (plan) {
            PaginationStackFragmentationPlan.FitsEntirely -> blocks to null
            PaginationStackFragmentationPlan.NothingFits -> null
            is PaginationStackFragmentationPlan.Fragmented -> {
                val head = ArrayList<SemanticBlock>(blocks.take(plan.headCount))
                val tail = mutableListOf<SemanticBlock>()
                if (plan.splitChildIndex != null) {
                    val fragments = fragmentResults[plan.splitChildIndex] ?: return null
                    head += fragments.first
                    if (fragments.second.hasReadableContent()) tail += fragments.second
                    tail += blocks.drop(plan.splitChildIndex + 1)
                } else {
                    tail += blocks.drop(plan.headCount)
                }
                head to tail
            }
        }
    }

    private suspend fun splitTextBlock(
        block: SemanticTextBlock,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        val text = block.text
        if (text.isBlank()) return null

        val style = block.textStyle(baseStyle, settings)
        val contentWidth = block.measuredTextContentWidthPx(geometry)
        val availableTextHeight = availableHeight - block.splitDecorationPx() - centeredTextSafetyPaddingPx(style)
        if (availableTextHeight <= 0) return null

        val layoutResult = measureTextLayout(
            text = block.toAnnotatedString(style.fontSize.value, style.textAlign, baseStyle.fontFamily),
            style = style,
            widthPx = contentWidth,
            placeholders = block.mathPlaceholderRanges(style.fontSize.value)
        )
        if (layoutResult.size.height <= availableTextHeight) return null
        // break-inside:avoid is best-effort; a block taller than a full page can never be
        // placed readably, so the hint is dropped and the text is fragmented like any other
        // oversized block.
        if (block.style.blockStyle.pageBreakInsideAvoid &&
            layoutResult.size.height + block.splitDecorationPx() <= geometry.pageHeightPx
        ) {
            return null
        }
        if (layoutResult.lineCount <= 1 || layoutResult.getLineBottom(0) > availableTextHeight) return null

        var lastVisibleLine = layoutResult
            .getLineForVerticalPosition(availableTextHeight.toFloat())
            .coerceIn(0, layoutResult.lineCount - 1)
        while (lastVisibleLine >= 0 && layoutResult.getLineBottom(lastVisibleLine) > availableTextHeight) {
            lastVisibleLine--
        }
        if (lastVisibleLine <= 0) return null

        var splitOffset = layoutResult.getLineEnd(lastVisibleLine, visibleEnd = true)
        val remaining = splitSemanticTextBlockAtOffsetForPagination(block, splitOffset)?.second
        if (remaining != null && remaining.text.isNotBlank()) {
            val remainingLayout = measureTextLayout(
                text = remaining.toAnnotatedString(style.fontSize.value, style.textAlign, baseStyle.fontFamily),
                style = style,
                widthPx = contentWidth
            )
            if (remainingLayout.lineCount == 1) {
                lastVisibleLine--
                if (lastVisibleLine <= 0) return null
                splitOffset = layoutResult.getLineEnd(lastVisibleLine, visibleEnd = true)
            }
        }

        return splitSemanticTextBlockAtOffsetForPagination(block, splitOffset)
    }

    private suspend fun splitList(
        block: SemanticList,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        val availableContentHeight = availableHeight - block.splitDecorationPx()
        if (availableContentHeight <= 0) return null
        val items = block.items.toPaginationStackItems(geometry, baseStyle, settings)
        val prefixCount = paginationStackPrefixCountThatFits(
            items = items,
            availableHeightPx = availableContentHeight,
            includeTrailingBottomMargin = true
        )
        if (prefixCount <= 0 || prefixCount >= block.items.size) return null
        return block.copy(items = block.items.take(prefixCount)) to block.copy(items = block.items.drop(prefixCount))
    }

    private suspend fun splitFlex(
        block: SemanticFlexContainer,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        val availableContentHeight = availableHeight - block.splitDecorationPx()
        if (availableContentHeight <= 0) return null
        val outcome = splitSemanticStack(
            blocks = block.children,
            availableHeightPx = availableContentHeight,
            geometry = geometry,
            baseStyle = baseStyle,
            settings = settings
        ) ?: return null
        val tail = outcome.second ?: return null
        if (outcome.first.isEmpty() || tail.isEmpty()) return null
        return block.copy(children = outcome.first) to block.copy(children = tail)
    }

    /**
     * Splits a table between rows; a single row taller than the remaining space is itself
     * fragmented by splitting each cell's content stack at the same vertical budget so
     * layout tables (publisher callout boxes) span pages instead of overflowing them.
     */
    private suspend fun splitTable(
        block: SemanticTable,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        currentCoroutineContext().ensureActive()
        val availableContentHeight = availableHeight - block.splitDecorationPx()
        if (availableContentHeight <= 0 || block.rows.isEmpty()) return null

        var usedHeight = 0
        for ((index, row) in block.rows.withIndex()) {
            val rowHeight = row.maxOfOrNull { cell ->
                measureBlockStack(
                    blocks = cell.content,
                    geometry = geometry,
                    baseStyle = baseStyle,
                    settings = settings,
                    includeTrailingBottomMargin = true
                )
            } ?: 1

            if (usedHeight + rowHeight <= availableContentHeight) {
                usedHeight += rowHeight
                continue
            }

            val availableForRow = (availableContentHeight - usedHeight).coerceAtLeast(0)
            splitTableRowCells(row, availableForRow, geometry, baseStyle, settings)?.let { (headRow, tailRow) ->
                return block.copy(rows = block.rows.take(index) + listOf(headRow)) to
                    block.copy(rows = listOf(tailRow) + block.rows.drop(index + 1))
            }
            if (index <= 0) return null
            return block.copy(rows = block.rows.take(index)) to block.copy(rows = block.rows.drop(index))
        }
        return null
    }

    private suspend fun splitTableRowCells(
        row: List<SemanticTableCell>,
        availableHeightPx: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<List<SemanticTableCell>, List<SemanticTableCell>>? {
        currentCoroutineContext().ensureActive()
        if (row.isEmpty() || availableHeightPx <= 0) return null
        // Every cell shares the same budget so column alignment survives the break; a cell
        // whose content places nothing aborts the fragmentation.
        val cellOutcomes = row.map { cell ->
            splitSemanticStack(cell.content, availableHeightPx, geometry, baseStyle, settings)
                ?: return null
        }
        var anyHeadContent = false
        var anyTailContent = false
        for (outcome in cellOutcomes) {
            anyHeadContent = anyHeadContent || outcome.first.any { it.hasReadableContent() }
            anyTailContent = anyTailContent || outcome.second.orEmpty().any { it.hasReadableContent() }
        }
        if (!anyHeadContent || !anyTailContent) return null
        val headCells = row.mapIndexed { index, cell -> cell.copy(content = cellOutcomes[index].first) }
        val tailCells = row.mapIndexed { index, cell -> cell.copy(content = cellOutcomes[index].second.orEmpty()) }
        return headCells to tailCells
    }

    private suspend fun splitWrapping(
        block: SemanticWrappingBlock,
        availableHeight: Int,
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): Pair<SemanticBlock, SemanticBlock>? {
        val availableContentHeight = availableHeight - block.splitDecorationPx()
        if (availableContentHeight <= 0) return null
        val children = listOf<SemanticBlock>(block.floatedImage) + block.paragraphsToWrap
        val items = children.toPaginationStackItems(geometry, baseStyle, settings)
        val prefixCount = paginationStackPrefixCountThatFits(
            items = items,
            availableHeightPx = availableContentHeight,
            includeTrailingBottomMargin = true
        )
        if (prefixCount <= 1 || prefixCount >= children.size) return null
        val firstParagraphs = block.paragraphsToWrap.take(prefixCount - 1)
        return block.copy(paragraphsToWrap = firstParagraphs) to
            block.copy(paragraphsToWrap = block.paragraphsToWrap.drop(firstParagraphs.size))
    }

    private suspend fun List<SemanticBlock>.toPaginationStackItems(
        geometry: MeasuredPageGeometry,
        baseStyle: TextStyle,
        settings: ReaderSettings
    ): List<PaginationStackItem> {
        return map { block ->
            PaginationStackItem(
                contentHeightPx = measureBlock(block, geometry, baseStyle, settings),
                marginTopPx = block.effectiveTopMarginPx(),
                marginBottomPx = block.effectiveBottomMarginPx(settings)
            )
        }
    }

    // ------------------------------------------------------------------
    // Vertical-rl pagination. Text flows top-to-bottom into columns stacked
    // right-to-left (see VerticalTextEngine); pages are assembled
    // width-first through paginateVerticalFlow. Measurement and rendering
    // share layoutVerticalParagraph, so they can never disagree.
    // ------------------------------------------------------------------

    private data class VerticalSemanticTextParams(
        val fontSizePx: Float,
        val lineHeightEm: Float,
        val columnHeightPx: Float,
        val fontFamily: FontFamily?,
        val fontWeight: FontWeight?,
        val fontFeatureSettings: String?,
        val textAlign: TextAlign,
        val tcyRanges: List<IntRange>
    )

    private fun SemanticTextBlock.verticalTextParams(
        baseStyle: TextStyle,
        settings: ReaderSettings,
        geometry: MeasuredPageGeometry
    ): VerticalSemanticTextParams {
        val resolved = textStyle(baseStyle, settings)
        val fontSize = resolved.fontSize.takeIf { it.isSpecified } ?: baseStyle.fontSize
        val fontSizePx = with(density) { fontSize.toPx() }.coerceAtLeast(1f)
        val lineHeightEm = resolved.lineHeight.takeIf { it.isSpecified }?.let { lineHeight ->
            when {
                lineHeight.isEm -> lineHeight.value
                lineHeight.isSp -> lineHeight.value / fontSize.value.coerceAtLeast(0.01f)
                else -> sharedPaginationLineHeightMultiplier(settings.lineSpacing)
            }
        } ?: sharedPaginationLineHeightMultiplier(settings.lineSpacing)
        val verticalDecorations = blockDecorationVerticalPx() + effectiveTopMarginPx() +
            effectiveBottomMarginPx(settings)
        val columnHeightPx = (geometry.pageHeightPx - verticalDecorations).coerceAtLeast(48).toFloat()
        val tcyRanges = spans.mapNotNull { span ->
            if (!span.style.isTateChuYoko() || span.end <= span.start) {
                null
            } else {
                span.start..(span.end - 1)
            }
        }
        // Advances use the reader font in both measurement and drawing so the
        // two can never disagree; CJK upright advances are em-based anyway.
        return VerticalSemanticTextParams(
            fontSizePx = fontSizePx,
            lineHeightEm = lineHeightEm,
            columnHeightPx = columnHeightPx,
            fontFamily = baseStyle.fontFamily,
            fontWeight = baseStyle.fontWeight,
            fontFeatureSettings = resolveSharedReaderFontFeatureSettings(
                this.style.spanStyle.fontFeatureSettings,
                blockStyleFontVariantNumeric()
            ),
            textAlign = resolveSharedReaderTextAlign(
                cssTextAlign = this.style.paragraphStyle.textAlign,
                fallbackTextAlign = baseStyle.textAlign
            ),
            tcyRanges = tcyRanges
        )
    }

    private fun SemanticTextBlock.blockStyleFontVariantNumeric(): String? = when (this) {
        is SemanticParagraph -> style.fontVariantNumeric
        is SemanticHeader -> style.fontVariantNumeric
        is SemanticListItem -> style.fontVariantNumeric
        else -> null
    }

    private fun SemanticTextBlock.blockDecorationVerticalPx(): Int {
        return style.blockStyle.padding.verticalPx() + style.blockStyle.verticalBorderPx()
    }

    private fun verticalGlyphMeasurer(params: VerticalSemanticTextParams): VerticalGlyphMeasurer =
        object : VerticalGlyphMeasurer {
            private fun uprightStyle(sizePx: Float): TextStyle = TextStyle(
                fontSize = with(density) { sizePx.toSp() },
                fontFamily = params.fontFamily,
                fontWeight = params.fontWeight,
                fontFeatureSettings = listOfNotNull(
                    params.fontFeatureSettings?.takeIf { it.isNotBlank() },
                    "\"vert\""
                ).joinToString(", ").takeIf { it.isNotBlank() }
            )

            private fun runStyle(sizePx: Float): TextStyle = TextStyle(
                fontSize = with(density) { sizePx.toSp() },
                fontFamily = params.fontFamily,
                fontWeight = params.fontWeight
            )

            // Called inside withContext(Dispatchers.Main) by pagination and
            // directly on Main by rendering; measurement itself is synchronous.
            override fun measureUpright(text: String, fontSizePx: Float): Size =
                textMeasurer.measure(text, uprightStyle(fontSizePx)).size.let { size ->
                    Size(size.width.toFloat(), size.height.toFloat())
                }

            override fun measureHorizontal(text: String, fontSizePx: Float): Size =
                textMeasurer.measure(text, runStyle(fontSizePx)).size.let { size ->
                    Size(size.width.toFloat(), size.height.toFloat())
                }
        }

    private fun SemanticTextBlock.toVerticalRubies(): List<RubyAnnotation> =
        rubies.map { it.toRubyAnnotation() }

    private suspend fun measureVerticalSemanticText(
        block: SemanticTextBlock,
        params: VerticalSemanticTextParams,
        measurer: VerticalGlyphMeasurer,
        glyphCache: MutableMap<com.aryan.reader.paginatedreader.VerticalGlyphCacheKey, Size>
    ): Int {
        if (block.text.isEmpty()) return 0
        // TextMeasurer is Main-bound; one hop per block (glyph sizes cached).
        val layout = withContext(Dispatchers.Main) {
            layoutVerticalParagraph(
                text = block.text,
                rubies = block.toVerticalRubies(),
                tcyRanges = params.tcyRanges,
                fontSizePx = params.fontSizePx,
                lineHeightEm = params.lineHeightEm,
                columnHeightPx = params.columnHeightPx,
                textAlign = params.textAlign,
                measurer = measurer,
                cache = glyphCache
            )
        }
        val horizontalDecorations = block.style.blockStyle.padding.horizontalPx() +
            block.style.blockStyle.horizontalBorderPx()
        return (layout.widthPx + horizontalDecorations).roundToInt().coerceAtLeast(0)
    }

    private suspend fun splitVerticalSemanticText(
        block: SemanticTextBlock,
        params: VerticalSemanticTextParams,
        availableWidthPx: Int,
        measurer: VerticalGlyphMeasurer,
        glyphCache: MutableMap<com.aryan.reader.paginatedreader.VerticalGlyphCacheKey, Size>
    ): Pair<SemanticTextBlock, SemanticTextBlock>? {
        if (block.text.isBlank() || availableWidthPx <= 0) return null
        val pitch = verticalPitchPx(params.fontSizePx, params.lineHeightEm, block.rubies.isNotEmpty())
        var headColumns = (availableWidthPx / pitch).toInt().coerceAtLeast(1)
        val full = withContext(Dispatchers.Main) {
            layoutVerticalParagraph(
                text = block.text,
                rubies = block.toVerticalRubies(),
                tcyRanges = params.tcyRanges,
                fontSizePx = params.fontSizePx,
                lineHeightEm = params.lineHeightEm,
                columnHeightPx = params.columnHeightPx,
                textAlign = params.textAlign,
                measurer = measurer,
                cache = glyphCache
            )
        }
        if (full.columns.size <= headColumns) return null
        val orphans = block.style.blockStyle.orphans.coerceAtLeast(1)
        val widows = block.style.blockStyle.widows.coerceAtLeast(1)
        if (headColumns < orphans) return null
        val tailColumns = full.columns.size - headColumns
        if (tailColumns < widows) {
            headColumns -= (widows - tailColumns)
            if (headColumns < orphans) return null
        }
        val endOffset = full.endOffsetForColumnPrefix(headColumns)
        if (endOffset <= 0 || endOffset >= block.text.length) return null
        // Column breaks from the engine are kinsoku/ruby legal by construction.
        val head = block.sliceText(0, endOffset)
        val tail = block.sliceText(endOffset, block.text.length).asPaginationContinuation()
        if (!head.hasReadableContent() || !tail.hasReadableContent()) return null
        return head to tail
    }

    private fun measureVerticalSemanticImage(
        block: SemanticImage,
        contentWidthPx: Int,
        columnHeightPx: Float,
        settings: ReaderSettings
    ): Int {
        if (settings.hideImages) return 0
        val intrinsicWidth = block.intrinsicWidth?.takeIf { it > 0f }
        val intrinsicHeight = block.intrinsicHeight?.takeIf { it > 0f }
        if (intrinsicWidth == null || intrinsicHeight == null) return contentWidthPx
        val imageScale = settings.imageScale.coerceIn(0.5f, 2.0f)
        val aspect = intrinsicHeight / intrinsicWidth
        var width = minOf(intrinsicWidth * imageScale, contentWidthPx.toFloat())
        var height = width * aspect
        if (height > columnHeightPx) {
            height = columnHeightPx
            width = (height / aspect).coerceAtLeast(1f)
        }
        return width.roundToInt().coerceAtLeast(1)
    }

    private fun Dp.toPxInt(): Int = with(density) { toPx().roundToInt() }

    /**
     * Space `gap` adds between stacked flex items. It is not a margin, so the
     * stack measurement cannot see it; omitting it under-measures every gapped
     * flex column and the last item gets clipped.
     */
    private fun flexGapPx(style: BlockStyle, childCount: Int): Int {
        if (style.isFlexRow || childCount < 2) return 0
        val gap = style.flexMainAxisGap
        return if (gap.isSpecified) gap.toPxInt() * (childCount - 1) else 0
    }

    private fun com.aryan.reader.paginatedreader.BoxBorders.verticalPx(): Int {
        return top.toPxIfSpecified() + bottom.toPxIfSpecified()
    }

    private fun com.aryan.reader.paginatedreader.BoxBorders.horizontalPx(): Int {
        return left.toPxIfSpecified() + right.toPxIfSpecified()
    }

    private fun com.aryan.reader.paginatedreader.BlockStyle.verticalBorderPx(): Int {
        return (borderTop?.width?.toPxIfSpecified() ?: 0) + (borderBottom?.width?.toPxIfSpecified() ?: 0)
    }

    private fun com.aryan.reader.paginatedreader.BlockStyle.horizontalBorderPx(): Int {
        return (borderLeft?.width?.toPxIfSpecified() ?: 0) + (borderRight?.width?.toPxIfSpecified() ?: 0)
    }

    private fun com.aryan.reader.paginatedreader.BlockStyle.horizontalOuterPx(): Int {
        return margin.horizontalPx() + padding.horizontalPx() + horizontalBorderPx()
    }

    private fun SemanticBlock.splitDecorationPx(): Int {
        val blockStyle = style.blockStyle
        return blockStyle.padding.verticalPx() + blockStyle.verticalBorderPx()
    }

    private fun SemanticBlock.measuredTextContentWidthPx(geometry: MeasuredPageGeometry): Int {
        val markerWidth = if (this is SemanticListItem && usesListMarkerArea()) {
            listItemMarkerAreaWidthPx()
        } else {
            0
        }
        return (geometry.pageWidthPx - style.blockStyle.horizontalOuterPx() - markerWidth)
            .coerceAtLeast(64)
    }

    private fun SemanticListItem.usesListMarkerArea(): Boolean {
        return itemMarkerImage != null || markerText?.isNotEmpty() != false
    }

    private fun listItemMarkerAreaWidthPx(): Int {
        return with(density) { MeasuredListItemMarkerAreaWidthDp.dp.toPx().roundToInt() }
    }

    private fun centeredTextSafetyPaddingPx(style: TextStyle): Int {
        if (style.textAlign != TextAlign.Center) return 0
        val fallbackLineHeight = if (style.fontSize.isSpecified) {
            style.fontSize * 1.2f
        } else {
            16.sp * 1.2f
        }
        val effectiveLineHeight = if (style.lineHeight.isSpecified) style.lineHeight else fallbackLineHeight
        return with(density) { effectiveLineHeight.toPx().roundToInt() }
    }

    private fun Dp.toPxIfSpecified(): Int = if (isSpecified) toPxInt() else 0

    private fun SemanticBlock.effectiveTopMarginPx(): Int {
        return style.blockStyle.margin.top.toPxIfSpecified()
    }

    private fun SemanticBlock.effectiveBottomMarginPx(settings: ReaderSettings): Int {
        return measuredBottomMarginPx(
            blockStyle = style.blockStyle,
            fallbackSpacingPx = renderedDefaultBottomSpacingPx(settings)
        ) { margin -> margin.toPxIfSpecified() }
    }

    private fun SemanticBlock.collapsedMarginBefore(
        previous: SemanticBlock?,
        settings: ReaderSettings
    ): Int {
        val top = effectiveTopMarginPx()
        return previous?.let { maxOf(it.effectiveBottomMarginPx(settings), top) } ?: top
    }

    private fun SemanticBlock.renderedDefaultBottomSpacingPx(settings: ReaderSettings): Int {
        return when (this) {
            is SemanticParagraph,
            is SemanticHeader,
            is SemanticList,
            is SemanticTable,
            is SemanticImage -> settings.renderedDefaultBlockSpacingPx()
            is SemanticMath -> if (svgContent == null) settings.renderedDefaultBlockSpacingPx() else 0
            else -> 0
        }
    }

    /**
     * The gap between blocks a publication left unspaced.
     *
     * A book that separates its own blocks keeps them: adding the reader's paragraph
     * spacing on top of a gap the publication never asked for draws space it did not
     * intend, so only a reader that actually chose a spacing multiplier scales this.
     * The renderer passes the same value as its paragraph-gap multiplier
     * (`sharedNativeParagraphGapMultiplier`), keeping measurement and drawing in step.
     */
    private fun ReaderSettings.renderedDefaultBlockSpacingPx(): Int {
        val multiplier = sharedNativeParagraphGapMultiplier()
        return with(density) { (sharedNativeFontSizeSp() * multiplier).sp.toPx().roundToInt() }.coerceAtLeast(0)
    }

}

/**
 * True when the publication itself decided this block's bottom margin.
 *
 * `BlockStyle` uses `0.dp` both for "no margin" and for "not declared", so only
 * [BlockStyle.explicitZero] can tell a book's `margin: 0` from an unspaced block.
 * The reader keeps that choice: `paragraphSpacing` scales the publication's own
 * rhythm, it does not add back spacing a book removed (the WebView shows none).
 */
internal fun BlockStyle.declaresBottomMargin(): Boolean =
    margin.bottom != 0.dp || explicitZero and BlockStyleReset.MARGIN_BOTTOM != 0L

internal fun BlockStyle.declaresTopMargin(): Boolean =
    margin.top != 0.dp || explicitZero and BlockStyleReset.MARGIN_TOP != 0L

/**
 * Space below a block: the publication's own margin when it declared one (even
 * zero), else the reader's fallback for blocks a book left unspaced.
 */
internal fun measuredBottomMarginPx(
    blockStyle: BlockStyle,
    fallbackSpacingPx: Int,
    toPx: (Dp) -> Int
): Int = if (blockStyle.declaresBottomMargin()) toPx(blockStyle.margin.bottom) else fallbackSpacingPx

/**
 * Collapsed vertical gap between two stacked blocks under the same rule: a
 * declared margin on either side wins, including an explicit zero.
 */
internal fun measuredCollapsedGapPx(
    current: BlockStyle,
    next: BlockStyle,
    fallbackSpacingPx: Int,
    toPx: (Dp) -> Int
): Int {
    if (!current.declaresBottomMargin() && !next.declaresTopMargin()) return fallbackSpacingPx
    return maxOf(toPx(current.margin.bottom), toPx(next.margin.top))
}

internal fun SharedReaderTextAlign.toComposeTextAlign(): TextAlign {
    return when (this) {
        SharedReaderTextAlign.START -> TextAlign.Start
        SharedReaderTextAlign.LEFT -> TextAlign.Left
        SharedReaderTextAlign.RIGHT -> TextAlign.Right
        SharedReaderTextAlign.JUSTIFY -> TextAlign.Justify
        SharedReaderTextAlign.CENTER -> TextAlign.Center
    }
}

/** The reader's alignment as a paragraph override, or null where it expressed none. */
internal fun SharedReaderTextAlign.toComposeTextAlignOverride(): TextAlign? =
    takeUnless { it == SharedReaderTextAlign.START }?.toComposeTextAlign()

internal data class MeasuredPageGeometry(
    val pageWidthPx: Int,
    val pageHeightPx: Int
) {
    companion object {
        fun from(
            settings: ReaderSettings,
            viewport: ReaderViewportSpec,
            densityScale: Float = 1f
        ): MeasuredPageGeometry {
            return measuredPageGeometryTerms(settings, viewport, densityScale).geometry
        }
    }
}

private data class MeasuredPageGeometryTerms(
    val safeWidthPx: Int,
    val safeHeightPx: Int,
    val pageHorizontalMarginPx: Int,
    val pageVerticalMarginPx: Int,
    val configuredPageWidthPx: Int,
    val spreadGutterPx: Int,
    val singlePageContentWidthPx: Int,
    val twoPageAvailableOuterWidthPx: Int,
    val twoPageAvailableContentWidthPx: Int,
    val geometry: MeasuredPageGeometry
)

private fun measuredPageGeometryTerms(
    settings: ReaderSettings,
    viewport: ReaderViewportSpec,
    densityScale: Float = 1f
): MeasuredPageGeometryTerms {
    val safeWidth = viewport.widthPx.takeIf { it > 0 } ?: 980
    val safeHeight = viewport.heightPx.takeIf { it > 0 } ?: 720
    val scale = densityScale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val pageHorizontalMargin = settings.resolvedHorizontalMargin.scaleCssPx(scale)
    val pageVerticalMargin = settings.resolvedVerticalMargin.scaleCssPx(scale)
    val configuredPageWidth = settings.pageWidth.scaleCssPx(scale).coerceAtLeast(1)
    val usesSpreadPageSlot = settings.usesMeasuredPaginatedSpreadPageSlot()
    val gutter = if (usesSpreadPageSlot) {
        (settings.pageSpreadGutterDp * scale).roundToInt().coerceAtLeast(0)
    } else {
        0
    }
    val singlePageContentWidth = (safeWidth - (pageHorizontalMargin * 2)).coerceAtLeast(1)
    val twoPageAvailableOuterWidth = ((safeWidth - gutter).coerceAtLeast(1) / 2).coerceAtLeast(1)
    val twoPageAvailableContentWidth = (twoPageAvailableOuterWidth - (pageHorizontalMargin * 2)).coerceAtLeast(1)
    val pageWidth = if (usesSpreadPageSlot) {
        twoPageAvailableContentWidth.coerceAtMost(configuredPageWidth).coerceAtLeast(1)
    } else {
        singlePageContentWidth.coerceAtMost(configuredPageWidth).coerceAtLeast(1)
    }
    val pageHeight = (safeHeight - (pageVerticalMargin * 2)).coerceAtLeast(1)
    return MeasuredPageGeometryTerms(
        safeWidthPx = safeWidth,
        safeHeightPx = safeHeight,
        pageHorizontalMarginPx = pageHorizontalMargin,
        pageVerticalMarginPx = pageVerticalMargin,
        configuredPageWidthPx = configuredPageWidth,
        spreadGutterPx = gutter,
        singlePageContentWidthPx = singlePageContentWidth,
        twoPageAvailableOuterWidthPx = twoPageAvailableOuterWidth,
        twoPageAvailableContentWidthPx = twoPageAvailableContentWidth,
        geometry = MeasuredPageGeometry(pageWidthPx = pageWidth, pageHeightPx = pageHeight)
    )
}

internal fun measuredPageGeometryFor(
    settings: ReaderSettings,
    viewport: ReaderViewportSpec,
    densityScale: Float = 1f
): MeasuredPageGeometry {
    return MeasuredPageGeometry.from(settings, viewport, densityScale)
}

/**
 * The width an image lays out at before the reader's image scale, given the
 * publication's own CSS for it.
 *
 * One implementation for both platforms, because the paginator's measure pass
 * and the reader's render pass must agree or an image is measured into one box
 * and drawn into another.
 *
 * - A CSS `width` that is a percentage (`60%`) or an absolute length is the
 *   publisher stating a size, so it wins as-is, capped at the content width.
 *   This is what makes a book's `figure img { width: 75% }` actually larger
 *   than the picture's own pixel size on a wide measure.
 * - Otherwise the image is contained: the image's own size is the base (see
 *   [intrinsicImageWidthPx]), capped at the content width.
 */
fun sharedNativeImageBaseWidthPx(
    intrinsicWidth: Float,
    style: BlockStyle,
    density: Density,
    maxWidthPx: Float
): Float {
    if (style.width.isSpecified && style.width > 0.dp) {
        val specifiedPx = with(density) { style.width.toPx() }.coerceAtMost(maxWidthPx)
        // A `width` declared for the image itself is the published size, so it beats the
        // image's own pixel size — that is what a book means by `figure img { width: 75% }`.
        // A `max-width` still contains it, exactly as the box it is resolved against does.
        if (isProportionalImageWidth(specifiedPx, maxWidthPx) || !style.maxWidth.isSpecified) {
            return specifiedPx
        }
    }
    return intrinsicImageWidthPx(intrinsicWidth, density, maxWidthPx)
}

internal fun measureImageSize(
    block: SemanticImage,
    geometry: MeasuredPageGeometry,
    settings: ReaderSettings,
    maxWidthPx: Int,
    density: Density
): Pair<Int, Int> {
    if (settings.hideImages) return 0 to 0
    val width = block.intrinsicWidth?.takeIf { it > 0f }
    val height = block.intrinsicHeight?.takeIf { it > 0f }
    val imageScale = settings.imageScale.coerceIn(0.5f, 2.0f)
    when {
        width != null && height != null -> {
            val style = block.style.blockStyle
            val contentMaxWidth = maxWidthPx.toFloat()
            // Contain-fit inside the page box: tall images shrink in width so
            // the aspect ratio survives and the image always fits the screen.
            // Mirrors computeImageRenderSizePx on Android so measure == render.
            val maxHeight = imagePageHeightBudgetPx(geometry.pageHeightPx)
            val aspect = height / width
            // Parity item B1, image base width — must stay identical to
            // `sharedNativeImageRenderSizePx`, or the image is measured into one box and rendered
            // into another. Mirrors Android's `measureScaledImageSizePx`: a CSS width the book
            // spelled out is the size, otherwise `intrinsicImageWidthPx` (the image's own size,
            // capped at the content width) rather than the content width outright.
            val baseWidth = if (style.width.isSpecified && style.width > 0.dp) {
                with(density) { style.width.toPx().roundToInt() }.toFloat()
            } else {
                sharedNativeImageBaseWidthPx(width, style, density, contentMaxWidth)
            }
            var scaledWidth = baseWidth * imageScale
            if (style.maxWidth.isSpecified && style.maxWidth > 0.dp) {
                scaledWidth = scaledWidth.coerceAtMost(with(density) { style.maxWidth.toPx().roundToInt() } * imageScale)
            }
            scaledWidth = scaledWidth.coerceAtMost(contentMaxWidth)
            var scaledHeight = scaledWidth * aspect
            if (scaledHeight > maxHeight) {
                scaledHeight = maxHeight
                scaledWidth = (scaledHeight / aspect).coerceAtLeast(1f)
            }
            return scaledWidth.roundToInt().coerceAtLeast(1) to scaledHeight.roundToInt().coerceIn(
                24,
                maxHeight.roundToInt()
            )
        }
    }
    val style = block.style.blockStyle
    val measuredWidth = when {
        style.width.isSpecified && style.width > 0.dp -> with(density) { style.width.toPx().roundToInt() }
        style.maxWidth.isSpecified && style.maxWidth > 0.dp -> minOf(maxWidthPx, with(density) { style.maxWidth.toPx().roundToInt() })
        else -> maxWidthPx
    }.coerceAtLeast(1)
    val measuredHeight = if (style.height.isSpecified && style.height > 0.dp) {
        with(density) { style.height.toPx().roundToInt() }
    } else {
        with(density) { (settings.sharedNativeFontSizeSp() * 8f).sp.toPx().roundToInt() }
    }
    val coercedHeight = measuredHeight.coerceIn(
        24,
        imagePageHeightBudgetPx(geometry.pageHeightPx).roundToInt()
    )
    return measuredWidth to coercedHeight
}

    private fun ReaderSettings.usesMeasuredPaginatedSpreadPageSlot(): Boolean {
    return isTwoPageSpreadEnabled()
}

private fun Int.scaleCssPx(scale: Float): Int {
    return (this * scale).roundToInt()
}

internal data class PaginationStackItem(
    val contentHeightPx: Int,
    val marginTopPx: Int,
    val marginBottomPx: Int
)

internal fun collapsedPaginationStackHeight(
    items: List<PaginationStackItem>,
    includeTrailingBottomMargin: Boolean
): Int {
    if (items.isEmpty()) return 0
    var total = 0
    var previousBottom: Int? = null
    for (item in items) {
        total += item.contentHeightPx.coerceAtLeast(0)
        total += previousBottom?.let { maxOf(it, item.marginTopPx.coerceAtLeast(0)) }
            ?: item.marginTopPx.coerceAtLeast(0)
        previousBottom = item.marginBottomPx.coerceAtLeast(0)
    }
    if (includeTrailingBottomMargin) {
        total += previousBottom ?: 0
    }
    return total
}

internal fun paginationStackPrefixCountThatFits(
    items: List<PaginationStackItem>,
    availableHeightPx: Int,
    includeTrailingBottomMargin: Boolean
): Int {
    if (items.isEmpty() || availableHeightPx < 0) return 0
    var totalWithoutTrailingBottom = 0
    var previousBottom: Int? = null
    var prefixCount = 0
    for (item in items) {
        totalWithoutTrailingBottom += item.contentHeightPx.coerceAtLeast(0)
        totalWithoutTrailingBottom += previousBottom?.let { maxOf(it, item.marginTopPx.coerceAtLeast(0)) }
            ?: item.marginTopPx.coerceAtLeast(0)
        previousBottom = item.marginBottomPx.coerceAtLeast(0)

        val candidateHeight = if (includeTrailingBottomMargin) {
            totalWithoutTrailingBottom + previousBottom
        } else {
            totalWithoutTrailingBottom
        }
        if (candidateHeight > availableHeightPx) break
        prefixCount++
    }
    return prefixCount
}

internal fun List<SemanticBlock>.toReaderPage(
    pageIndex: Int,
    chapterIndex: Int,
    chapterTitle: String
): ReaderPage {
    val textBlocks = flatMap { it.textBlocks() }.sortedBy { it.startCharOffsetInSource }
    val text = textBlocks.joinToString("\n\n") { it.text }.trim()
    val startOffset = textBlocks.minOfOrNull { it.startCharOffsetInSource } ?: 0
    val endOffset = textBlocks.maxOfOrNull { it.startCharOffsetInSource + it.text.length } ?: startOffset
    return ReaderPage(
        pageIndex = pageIndex,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        text = text,
        startOffset = startOffset,
        endOffset = endOffset,
        semanticBlocks = this
    )
}

private fun SemanticBlock.hasReadableContent(): Boolean {
    return when (this) {
        is SemanticTextBlock -> text.isNotBlank()
        is SemanticList -> items.any { it.hasReadableContent() }
        is SemanticTable -> rows.any { row -> row.any { cell -> cell.content.any { it.hasReadableContent() } } }
        is SemanticFlexContainer -> children.any { it.hasReadableContent() }
        is SemanticWrappingBlock -> floatedImage.hasReadableContent() || paragraphsToWrap.any { it.hasReadableContent() }
        is SemanticImage -> true
        is SemanticMath -> true
        is SemanticSpacer -> true
    }
}

private fun SemanticBlock.textBlocks(): List<SemanticTextBlock> {
    return when (this) {
        is SemanticTextBlock -> listOf(this)
        is SemanticList -> items
        is SemanticTable -> rows.flatMap { row -> row.flatMap { cell -> cell.content.flatMap { it.textBlocks() } } }
        is SemanticFlexContainer -> children.flatMap { it.textBlocks() }
        is SemanticWrappingBlock -> paragraphsToWrap
        else -> emptyList()
    }
}

private fun SemanticTextBlock.toAnnotatedString(
    blockFontSizeSp: Float,
    fallbackTextAlign: TextAlign,
    readerFontFamily: FontFamily? = null
): AnnotatedString {
    val mathSpans = spans.filter { it.isInlineMath }
    val inlineContents: Map<String, InlineTextContent> = if (mathSpans.isEmpty()) {
        emptyMap()
    } else {
        buildMap<String, InlineTextContent> {
            spans.forEachIndexed { index, span ->
                val svg = span.mathSvg?.takeIf(String::isNotBlank) ?: return@forEachIndexed
                val metrics = svg.sharedNativeInlineMathMetrics(blockFontSizeSp)
                put(
                    sharedNativeInlineMathId(index),
                    InlineTextContent(
                        placeholder = Placeholder(
                            width = metrics.widthSp.sp,
                            height = metrics.heightSp.sp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                        )
                    ) { }
                )
            }
        }
    }
    return buildAnnotatedString {
        withStyle(toMeasurementParagraphStyleForPagination(fallbackTextAlign)) {
            if (mathSpans.isEmpty()) {
                append(text)
            } else {
                var cursor = 0
                spans.forEachIndexed { index, span ->
                    if (!span.isInlineMath) return@forEachIndexed
                    val start = span.start.coerceIn(0, text.length)
                    val end = span.end.coerceIn(start, text.length)
                    if (start > cursor) append(text, cursor, start)
                    appendInlineContent(sharedNativeInlineMathId(index), MATH_PLACEHOLDER_CHAR)
                    cursor = end.coerceAtLeast(cursor)
                }
                if (cursor < text.length) append(text, cursor, text.length)
            }
        }
        spans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(start, text.length)
            if (start < end) {
                addStyle(span.style.toMeasurementSpanStyle(blockFontSizeSp, span.tag, readerFontFamily), start, end)
                addMeasurementWordSpacing(
                    text = text,
                    start = start,
                    end = end,
                    wordSpacing = span.style.wordSpacing
                )
            }
        }
    }.withoutForegroundColorSpans()
}

internal fun SemanticTextBlock.toMeasurementParagraphStyleForPagination(fallbackTextAlign: TextAlign): ParagraphStyle {
    return ParagraphStyle(
        textAlign = resolveSharedReaderTextAlign(
            cssTextAlign = style.paragraphStyle.textAlign,
            fallbackTextAlign = fallbackTextAlign
        ),
        textIndent = style.paragraphStyle.textIndent,
        // Android benchmark parity (PaginatedReader layoutTextStyle): Simple.
        lineBreak = LineBreak.Simple,
        hyphens = style.toMeasurementHyphens()
    )
}

private fun AnnotatedString.Builder.addMeasurementWordSpacing(
    text: String,
    start: Int,
    end: Int,
    wordSpacing: TextUnit
) {
    if (!wordSpacing.isSpecified || wordSpacing.value == 0f) return
    for (index in start until end) {
        if (text[index] == ' ') {
            addStyle(SpanStyle(letterSpacing = wordSpacing), index, index + 1)
        }
    }
}

private fun CssStyle.toMeasurementHyphens(): Hyphens {
    return if (hyphens == "auto") Hyphens.Auto else Hyphens.None
}

internal fun SemanticTextBlock.textStyle(baseStyle: TextStyle, settings: ReaderSettings): TextStyle {
    val fontSize = (style.fontSize.takeIfSpecified()
        ?: style.spanStyle.fontSize.takeIfSpecified())
        ?.resolveFontSizeSp(settings.sharedNativeFontSizeSp())
        ?: when (this) {
            is SemanticHeader -> (settings.sharedNativeFontSizeSp() * sharedHeadingFontScale(level)).sp
            else -> baseStyle.fontSize
        }
    // Android benchmark parity: the default leading is the reader base leading,
    // never the block size scaled — except for headers, where Android draws
    // `createHeaderTextStyle`'s level-scaled leading (base x heading scale) over
    // whatever the paragraph style carries. An unscaled base under a scaled
    // header font overlaps wrapped header lines that Android draws cleanly, so
    // measurement scales the fallback identically: measure and render must agree.
    // (Android measures headers with the unscaled base, but its pages are drawn
    // with the scaled one; matching the drawn value keeps this stack's
    // measure == render invariant, which is what prevents cut-off pages.)
    val headerScale = if (this is SemanticHeader) sharedHeadingFontScale(level) else 1f
    // The publication's own leading, scaled to the size this block is read at, beats
    // Episteme's base leading — and beats it after a font-size change too, because the
    // ratio is captured per block. The reader's own choice, when made, still wins.
    val readerLineHeight = style.paragraphStyle.lineHeight
        .takeIfSpecified()
        ?.resolveLineHeightSp(fontSize.value)
        ?.let { if (this is SemanticHeader) (it.value * headerScale).sp else it }
    val lineHeight = resolveReaderLineHeight(
        publicationLineHeight = style.sharedPublicationLineHeight(fontSize),
        readerLineHeight = readerLineHeight,
        fallbackLineHeight = baseStyle.lineHeight.takeIf { it.isSpecified }
            ?.let { (it.value * headerScale).sp }
            ?: (settings.sharedPaginationBaseLineHeightSp() * headerScale).sp
    )
    // Vertical furigana consumes real column pitch beside its base; reserve
    // it in measurement exactly as the renderer does so pages never mismatch.
    // Horizontal ruby overhangs into the leading like browsers, with no
    // reserved growth.
    val rubyAwareLineHeight = lineHeightWithRubyReserve(
        lineHeight,
        if (fontSize.isSpecified) fontSize else baseStyle.fontSize,
        rubies.isNotEmpty(),
        style.isVerticalWriting()
    )
    return baseStyle.copy(
        fontSize = fontSize,
        lineHeight = rubyAwareLineHeight,
        // Android benchmark parity (`resolveReaderBlockFontFamily`): a picked
        // reader typeface wins over publication families (monospace excepted);
        // with the default reader font the publication family applies.
        fontFamily = resolveReaderBlockFontFamily(
            style.spanStyle.fontFamily,
            baseStyle.fontFamily
        ) ?: baseStyle.fontFamily,
        // Android benchmark parity (`resolveReaderBlockFontWeight`): publication
        // weight wins, the user weight fills silence, headers ignore the user
        // weight and fall back to Bold. Font style rides the same whole-text
        // span on Android, so italic blocks measure italic here too.
        fontWeight = resolveReaderBlockFontWeight(
            cssWeight = style.spanStyle.fontWeight,
            userWeight = baseStyle.fontWeight,
            isHeader = this is SemanticHeader
        ),
        fontStyle = style.spanStyle.fontStyle,
        textAlign = resolveSharedReaderTextAlign(
            cssTextAlign = style.paragraphStyle.textAlign,
            fallbackTextAlign = baseStyle.textAlign
        )
    ).withAndroidPaginationTextMetrics()
}

private fun TextStyle.withAndroidPaginationTextMetrics(): TextStyle {
    return copy(
        // Android benchmark (PaginatedReader layoutTextStyle): Simple breaking.
        // Paragraph breaking wraps CJK/hyphenated text differently and paginates
        // the same book differently. Letter-spacing is preserved from the base
        // style so measurement matches rendering (both carry settings value).
        lineBreak = LineBreak.Simple,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None
        )
    )
}

/**
 * Base text style for measured pagination. Mirrors the Android benchmark
 * (`PaginatedReader.layoutTextStyle`) and the shared renderer
 * (`renderedTextStyle`): user font size/weight/spacing flow into measurement
 * so measured line breaks match what is drawn.
 */
internal fun measurementBaseStyle(settings: ReaderSettings, fontFamily: FontFamily): TextStyle {
    // This is the style a block inherits where the publication says nothing: the reader's
    // font size scales the book's `em`s, and its leading is the fallback a book with no
    // `line-height` of its own is set in. Declared publication values win over all of it.
    val overrides = settings.readerTypographicOverrides()
    return TextStyle(
        fontSize = settings.sharedNativeFontSizeSp().sp,
        // Android benchmark parity: native pagination converts the stored CSS line spacing to the
        // Compose multiplier (`paginationLineHeightMultiplierForWebViewSetting`), so a stored 1.45
        // measures as 1.2x here. Measuring looser than the renderer draws loses lines per page and
        // paginates the same settings into different pages than Android.
        lineHeight = settings.sharedPaginationBaseLineHeightSp().sp,
        fontFamily = fontFamily,
        fontWeight = (overrides.fontWeight ?: 0).takeIf { it > 0 }?.let(::FontWeight),
        letterSpacing = (overrides.letterSpacing ?: 0f).em,
        textAlign = TextAlign.Start
    ).withAndroidPaginationTextMetrics()
}

/**
 * Book CSS resolved against the live pagination config (Android benchmark
 * parity: `BookPaginator` re-parses chapter HTML per pagination with the live
 * reader size, density and viewport constraints, instead of reusing
 * load-time styles baked with nominal metrics).
 */
internal data class LivePaginationStyling(
    val css: SharedSemanticCssSnapshot,
    val baseFontSizeSp: Float,
    val density: Float,
    val constraints: Constraints
)


internal fun livePaginationStyling(
    book: SharedEpubBook,
    settings: ReaderSettings,
    viewport: ReaderViewportSpec,
    geometry: MeasuredPageGeometry,
    density: Float
): LivePaginationStyling {
    val baseFontSizeSp = settings.sharedNativeFontSizeSp()
    val constraints = Constraints(
        maxWidth = geometry.pageWidthPx.coerceAtLeast(1),
        maxHeight = geometry.pageHeightPx.coerceAtLeast(1)
    )
    return LivePaginationStyling(
        css = parseSharedSemanticCss(
            bookCss = book.css,
            baseFontSizeSp = baseFontSizeSp,
            density = density,
            constraints = constraints
        ),
        baseFontSizeSp = baseFontSizeSp,
        density = density,
        constraints = constraints
    )
}

/**
 * Rebuilds a chapter's semantic blocks from its stored HTML with the live
 * pagination styling. Text, CFIs, source offsets and block order are
 * structurally identical to the load-time blocks (same builder, same HTML),
 * so search, highlights and locators keep working; only metric-sensitive
 * values (% of viewport, em of the reader size) resolve live, exactly like
 * the Android paginator's per-config re-parse.
 */
internal fun restyleChapterBlocksForPagination(
    chapter: SharedEpubChapter,
    styling: LivePaginationStyling
): List<SemanticBlock> {
    if (chapter.htmlContent.isBlank()) return chapter.semanticBlocks
    return sharedEpubHtmlToSemanticBlocks(
        html = chapter.htmlContent,
        css = styling.css,
        baseFontSizeSp = styling.baseFontSizeSp,
        density = styling.density,
        constraints = styling.constraints
    )
}

private fun TextUnit.takeIfSpecified(): TextUnit? = if (isSpecified) this else null

private fun TextUnit.resolveFontSizeSp(baseFontSizeSp: Float): TextUnit {
    return when {
        isEm -> (baseFontSizeSp * value).sp
        else -> value.sp
    }
}

private fun TextUnit.resolveLineHeightSp(fontSizeSp: Float): TextUnit {
    return when {
        isEm -> (fontSizeSp * value).sp
        else -> value.sp
    }
}

/**
 * The span style measured for a run.
 *
 * [readerFontFamily] is the reader's picked typeface, so a publication family can
 * be resolved against it exactly as the renderer does.
 */
internal fun CssStyle.toMeasurementSpanStyle(
    parentFontSizeSp: Float,
    tag: String? = null,
    readerFontFamily: FontFamily? = null
): SpanStyle {
    val resolvedFontSize = (spanStyle.fontSize.takeIfSpecified() ?: fontSize.takeIfSpecified())
        ?.resolveFontSizeSp(parentFontSizeSp)
    return spanStyle.copy(
        fontSize = resolvedFontSize ?: spanStyle.fontSize,
        // Android benchmark parity: Android resolves the publication typeface against the
        // whole-text span the block style becomes (`resolveReaderBlockFontFamily`), so a
        // picked reader typeface wins over an element's own `font-family` unless the
        // element asks for monospace. Dropping families here let a book-drawn drop cap or
        // initial in its own serif measure at the reader font while the renderer drew it
        // in another ink, so the run paginated against a width it did not occupy.
        fontFamily = resolveReaderBlockFontFamily(spanStyle.fontFamily, readerFontFamily) ?: spanStyle.fontFamily,
        fontFeatureSettings = resolveSharedReaderFontFeatureSettings(
            existingSettings = spanStyle.fontFeatureSettings,
            fontVariantNumeric = fontVariantNumeric
        ),
        // Android benchmark parity: the same annotated string is measured and
        // drawn on Android, so sub/sup shift applies to both. The renderer
        // already shifts; measurement must shift identically or shifted runs
        // paginate differently from how they draw.
        // Book CSS wins over any style already carried by the span, matching the render path.
        baselineShift = sharedNativeBaselineShift(tag, verticalAlign?.let(::sharedNativeVerticalAlignEm))
            ?: spanStyle.baselineShift
    )
}

private fun SemanticTextBlock.sliceText(start: Int, end: Int): SemanticTextBlock {
    val safeStart = start.coerceIn(0, text.length)
    val safeEnd = end.coerceIn(safeStart, text.length)
    val slicedText = text.substring(safeStart, safeEnd)
    val slicedSpans = spans.mapNotNull { span ->
        val spanStart = span.start.coerceAtLeast(safeStart)
        val spanEnd = span.end.coerceAtMost(safeEnd)
        if (spanEnd <= spanStart) {
            null
        } else {
            span.copy(start = spanStart - safeStart, end = spanEnd - safeStart)
        }
    }
    val slicedRubies = sliceSemanticRubies(rubies, safeStart, safeEnd)
    val nextOffset = startCharOffsetInSource + safeStart
    return when (this) {
        is SemanticParagraph -> copy(
            text = slicedText,
            spans = slicedSpans,
            startCharOffsetInSource = nextOffset,
            rubies = slicedRubies
        )
        is SemanticHeader -> copy(
            text = slicedText,
            spans = slicedSpans,
            startCharOffsetInSource = nextOffset,
            rubies = slicedRubies
        )
        is SemanticListItem -> copy(
            text = slicedText,
            spans = slicedSpans,
            startCharOffsetInSource = nextOffset,
            rubies = slicedRubies
        )
        else -> SemanticParagraph(
            text = slicedText,
            spans = slicedSpans,
            style = style,
            elementId = elementId,
            cfi = cfi,
            startCharOffsetInSource = nextOffset,
            blockIndex = blockIndex,
            rubies = slicedRubies
        )
    }
}

internal fun splitSemanticTextBlockAtOffsetForPagination(
    block: SemanticTextBlock,
    splitOffset: Int
): Pair<SemanticTextBlock, SemanticTextBlock>? {
    // Ruby runs are atomic: never break between a base character and its reading.
    val rubySafeSplit = adjustPaginationSplitForSemanticRubies(block.rubies, splitOffset)
        ?: return null
    val safeSplit = rubySafeSplit.coerceIn(0, block.text.length)
    var firstEnd = safeSplit
    while (firstEnd > 0 && block.text[firstEnd - 1].isWhitespace()) {
        firstEnd--
    }
    var secondStart = safeSplit
    while (secondStart < block.text.length && block.text[secondStart].isWhitespace()) {
        secondStart++
    }
    if (firstEnd <= 0 || secondStart >= block.text.length) return null

    val first = block.sliceText(0, firstEnd)
    val second = block
        .sliceText(secondStart, block.text.length)
        .asPaginationContinuation()
    return first to second
}

private fun SemanticTextBlock.asPaginationContinuation(): SemanticTextBlock {
    val paragraphStyle = style.paragraphStyle
    val textIndent = paragraphStyle.textIndent
    val continuationParagraphStyle = if (textIndent != null) {
        paragraphStyle.copy(
            textIndent = TextIndent(
                firstLine = 0.sp,
                restLine = textIndent.restLine
            )
        )
    } else {
        paragraphStyle
    }
    val continuationStyle = style.copy(
        paragraphStyle = continuationParagraphStyle,
        blockStyle = style.blockStyle.copy(
            margin = style.blockStyle.margin.copy(top = 0.dp)
        )
    )
    return copyWithStyle(continuationStyle)
}

private fun SemanticTextBlock.copyWithStyle(style: CssStyle): SemanticTextBlock {
    return when (this) {
        is SemanticParagraph -> copy(style = style)
        is SemanticHeader -> copy(style = style)
        is SemanticListItem -> copy(style = style)
        else -> SemanticParagraph(
            text = text,
            spans = spans,
            style = style,
            elementId = elementId,
            cfi = cfi,
            startCharOffsetInSource = startCharOffsetInSource,
            blockIndex = blockIndex
        )
    }
}

private fun SemanticBlock.kindName(): String {
    return when (this) {
        is SemanticTextBlock -> when (this) {
            is SemanticHeader -> "header"
            is SemanticParagraph -> "paragraph"
            is SemanticListItem -> "list_item"
            else -> "text"
        }
        is SemanticList -> "list"
        is SemanticTable -> "table"
        is SemanticFlexContainer -> "flex"
        is SemanticWrappingBlock -> "wrapping"
        is SemanticImage -> "image"
        is SemanticMath -> "math"
        is SemanticSpacer -> "spacer"
    }
}

private data class MeasuredPageBlockFit(
    val order: Int,
    val kind: String,
    val blockIndex: Int,
    val blockHeightPx: Int,
    val spaceBeforePx: Int,
    val topMarginPx: Int,
    val bottomMarginPx: Int,
    val sourceRange: String
) {
    fun format(): String {
        return "#$order:$kind(block=$blockIndex,space=$spaceBeforePx,height=$blockHeightPx," +
            "top=$topMarginPx,bottom=$bottomMarginPx,range=$sourceRange)"
    }
}

private fun SemanticBlock.toMeasuredPageBlockFit(
    order: Int,
    blockHeightPx: Int,
    spaceBeforePx: Int,
    topMarginPx: Int,
    bottomMarginPx: Int
): MeasuredPageBlockFit {
    return MeasuredPageBlockFit(
        order = order,
        kind = kindName(),
        blockIndex = blockIndex,
        blockHeightPx = blockHeightPx,
        spaceBeforePx = spaceBeforePx,
        topMarginPx = topMarginPx,
        bottomMarginPx = bottomMarginPx,
        sourceRange = sourceRangeLabel()
    )
}

private fun List<MeasuredPageBlockFit>.measuredPageFitTail(): String {
    return takeLast(EpubPageFitTailBlockCount).joinToString("|") { it.format() }
}

private fun SemanticBlock.sourceRangeLabel(): String {
    return when (this) {
        is SemanticTextBlock -> {
            val start = startCharOffsetInSource
            "$start..${start + text.length}"
        }
        else -> cfi?.takeIf { it.isNotBlank() }
            ?: elementId?.takeIf { it.isNotBlank() }
            ?: "-"
    }.logPreview(maxLength = 80)
}

private fun logOversizedMeasuredPageFit(
    reason: String,
    page: ReaderPage,
    chapterIndex: Int,
    block: SemanticBlock,
    blockHeightPx: Int,
    spaceBeforePx: Int,
    pageHeightPx: Int,
    topMarginPx: Int,
    bottomMarginPx: Int
) {
    val usedPx = blockHeightPx + spaceBeforePx
    val remainingPx = pageHeightPx - usedPx
    if (remainingPx >= 0) return
    val fit = block.toMeasuredPageBlockFit(
        order = 0,
        blockHeightPx = blockHeightPx,
        spaceBeforePx = spaceBeforePx,
        topMarginPx = topMarginPx,
        bottomMarginPx = bottomMarginPx
    )
    logEpubPageFit {
        "page_fit layer=measured_overflow reason=$reason page=${page.pageIndex + 1} chapter=$chapterIndex " +
            "usedPx=$usedPx pageHeightPx=$pageHeightPx remainingPx=$remainingPx blocks=1 " +
            "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length} tail=\"${fit.format()}\""
    }
    logEpubCutoff {
        "cutoff_probe layer=measured_overflow reason=$reason page=${page.pageIndex + 1} chapter=$chapterIndex " +
            "usedPx=$usedPx pageHeightPx=$pageHeightPx remainingPx=$remainingPx " +
            "overflowPx=${(-remainingPx).coerceAtLeast(0)} blocks=1 " +
            "range=${page.startOffset}..${page.endOffset} textChars=${page.text.length} tail=\"${fit.format()}\""
    }
}

private fun String.toCssPxOrNull(containerPx: Int): Int? {
    val trimmed = trim().lowercase()
    if (trimmed.isBlank()) return null
    return when {
        trimmed.endsWith("px") -> trimmed.removeSuffix("px").toFloatOrNull()?.roundToInt()
        trimmed.endsWith("%") -> trimmed.removeSuffix("%").toFloatOrNull()?.let { (containerPx * it / 100f).roundToInt() }
        else -> trimmed.toFloatOrNull()?.roundToInt()
    }?.takeIf { it > 0 }
}

private fun String.toPlainSemanticBlocks(): List<SemanticBlock> {
    val normalized = replace("\r\n", "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    if (normalized.isBlank()) return emptyList()
    val blocks = mutableListOf<SemanticBlock>()
    var cursor = 0
    normalized.split(Regex("\\n\\s*\\n")).forEachIndexed { index, paragraph ->
        val clean = paragraph.trim()
        if (clean.isBlank()) return@forEachIndexed
        val start = normalized.indexOf(clean, cursor).takeIf { it >= 0 } ?: cursor
        blocks += SemanticParagraph(
            text = clean,
            spans = emptyList(),
            style = CssStyle(),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = start,
            blockIndex = index
        )
        cursor = start + clean.length
    }
    return blocks
}

private inline fun logEpubPagination(message: () -> String) {
    logSharedReaderDiagnostic("EpistemeEpubPagination", message)
}

private inline fun logEpubPageFit(message: () -> String) {
    logSharedReaderDiagnostic("EpistemeEpubPageFit", message)
}

private inline fun logEpubCutoff(message: () -> String) {
    logSharedReaderDiagnostic(SharedEpubCutoffDiagnosticsTag, message)
}

private inline fun logReaderGapPagination(message: () -> String) {
    logSharedReaderDiagnostic("EpistemeReaderGap", message)
}

private fun String.logPreview(maxLength: Int = 96): String {
    return replace(Regex("\\s+"), " ")
        .trim()
        .let { if (it.length <= maxLength) it else it.take(maxLength) + "..." }
        .replace("\"", "\\\"")
}

private const val EpubPageFitTailBlockCount = 4
private const val MeasuredListItemMarkerAreaWidthDp = 32

/** Placeholder geometry list matching the render-side inline math contents. */
internal fun SemanticTextBlock.mathPlaceholderRanges(
    blockFontSizeSp: Float
): List<AnnotatedString.Range<Placeholder>> {
    if (spans.none { it.isInlineMath }) return emptyList()
    return spans.mapIndexedNotNull { index, span ->
        val svg = span.mathSvg?.takeIf(String::isNotBlank) ?: return@mapIndexedNotNull null
        val metrics = svg.sharedNativeInlineMathMetrics(blockFontSizeSp)
        val start = span.start.coerceIn(0, text.length)
        val end = span.end.coerceIn(start, text.length)
        AnnotatedString.Range(
            Placeholder(
                width = metrics.widthSp.sp,
                height = metrics.heightSp.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            ),
            start,
            end
        )
    }
}
