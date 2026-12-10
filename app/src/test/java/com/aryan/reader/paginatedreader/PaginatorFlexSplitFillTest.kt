package com.aryan.reader.paginatedreader

import android.content.Context
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Regression for a flex container under-filling its page by more than half.
 *
 * The split walker used to measure every container child with the centred-text safety line,
 * which is a page-level reserve. Exhalation's copyright page is one flex container with
 * nineteen centred paragraphs, so the walker believed it had used ~600px more than the
 * fragment actually laid out and broke the page roughly a third of the way down.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaginatorFlexSplitFillTest {

    @Test
    fun `centred paragraphs fill the page before the container is split`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            runTest {
                val context = RuntimeEnvironment.getApplication() as Context
                val density = Density(1f)
                val textStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
                val paragraphMargin = BoxBorders(top = 8.dp, bottom = 8.dp)
                val children = (1..10).map { index ->
                    ParagraphBlock(
                        content = AnnotatedString("Line " + index),
                        textAlign = TextAlign.Center,
                        style = BlockStyle(margin = paragraphMargin),
                        blockIndex = index
                    )
                }
                val container = FlexContainerBlock(
                    children = children,
                    blockIndex = 0
                )
                val measurementProvider = SuspendingAndroidBlockMeasurementProvider(
                    textMeasurer = TextMeasurer(
                        defaultFontFamilyResolver = createFontFamilyResolver(context),
                        defaultDensity = density,
                        defaultLayoutDirection = LayoutDirection.Ltr
                    ),
                    constraints = Constraints(maxWidth = 400),
                    textStyle = textStyle,
                    density = density,
                    imageSizeMultiplier = 1f
                )

                val pages = paginate(
                    blocks = listOf(container),
                    pageHeight = 400,
                    measurementProvider = measurementProvider,
                    density = density
                )

                val placedPerPage = pages.map { page ->
                    page.content
                        .filterIsInstance<FlexContainerBlock>()
                        .sumOf { it.children.size }
                }
                assertEquals(
                    "every paragraph must land on exactly one page, got " + placedPerPage,
                    children.size,
                    placedPerPage.sum()
                )
                assertTrue(
                    "the page that holds the container's head must not stop before it is full, got " +
                        placedPerPage,
                    (placedPerPage.firstOrNull() ?: 0) >= 8
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
