package com.aryan.reader.pdf

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import com.aryan.reader.pdf.data.PdfAnnotation
import com.aryan.reader.pdf.data.PdfAnnotationRepository
import com.aryan.reader.pdf.data.PdfHighlightRepository
import com.aryan.reader.pdf.data.PdfTextBox
import com.aryan.reader.pdf.data.PdfTextBoxRepository
import com.aryan.reader.shared.PdfDisplayMode
import com.aryan.reader.shared.pdf.SharedPdfAnnotationSessionPhase
import com.aryan.reader.shared.pdf.SharedPdfAnnotationSessionState
import com.aryan.reader.shared.reader.ReaderPageSpreadMode
import com.aryan.reader.shared.reader.ReaderSettings
import io.mockk.mockk
import io.mockk.coVerify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class PdfReaderPersistenceTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `removed annotations of every kind are tombstoned on the next save`() = runTest {
        val bookId = "folder/book.pdf"
        val annotationRepository = mockk<PdfAnnotationRepository>(relaxed = true)
        val textBoxRepository = mockk<PdfTextBoxRepository>(relaxed = true)
        val highlightRepository = mockk<PdfHighlightRepository>(relaxed = true)
        val persistence = PdfReaderPersistence(
            annotationRepository = annotationRepository,
            textBoxRepository = textBoxRepository,
            highlightRepository = highlightRepository,
            onBookmarksChanged = {},
            onSavePosition = { _, _, _, _ -> },
            onSidecarsCommitted = { _, _, _ -> },
        )
        val annotation = PdfAnnotation(
            type = AnnotationType.INK,
            pageIndex = 0,
            points = listOf(PdfPoint(0.1f, 0.2f, 1L)),
            color = Color.Black,
            strokeWidth = 3f,
            id = "ink-to-delete",
        )
        val textBox = PdfTextBox(
            id = "box-to-delete",
            pageIndex = 0,
            relativeBounds = Rect(0.1f, 0.2f, 0.3f, 0.4f),
            text = "text",
            color = Color.Black,
            backgroundColor = Color.White,
            fontSize = 0.04f,
        )
        val highlight = PdfUserHighlight(
            id = "highlight-to-delete",
            pageIndex = 0,
            bounds = emptyList(),
            color = PdfHighlightColor.GREEN,
            text = "text",
            range = 1 to 2,
        )
        persistence.recordLoadedSidecars(
            bookId = bookId,
            annotations = mapOf(0 to listOf(annotation)),
            textBoxes = listOf(textBox),
            highlights = listOf(highlight),
        )

        persistence.save(
            snapshot = PdfReaderSaveSnapshot(
                bookId = bookId,
                annotationSession = SharedPdfAnnotationSessionState(
                    bookId = bookId,
                    phase = SharedPdfAnnotationSessionPhase.READY,
                ),
                isDocumentReady = true,
                initialRestorationComplete = true,
                pdfUri = mockk(),
                annotations = emptyMap(),
                textBoxes = emptyList(),
                highlights = emptyList(),
                bookmarks = emptySet(),
                totalPages = 1,
                currentPage = 0,
                pendingRestorePage = null,
            ),
            force = false,
        )

        coVerify(exactly = 1) {
            annotationRepository.markAnnotationsDeleted(bookId, setOf("ink-to-delete"), any())
        }
        coVerify(exactly = 1) {
            annotationRepository.markAnnotationsDeleted(bookId, setOf("box-to-delete"), any())
        }
        coVerify(exactly = 1) {
            annotationRepository.markAnnotationsDeleted(bookId, setOf("highlight-to-delete"), any())
        }
        coVerify(exactly = 1) {
            annotationRepository.saveAnnotations(bookId, emptyMap())
        }
        coVerify(exactly = 1) {
            textBoxRepository.saveTextBoxes(bookId, emptyList())
        }
        coVerify(exactly = 1) {
            highlightRepository.saveHighlights(bookId, emptyList())
        }
    }

    @Test
    fun `pdf progress counts the visible spread and refreshes when layout changes`() = runTest {
        val bookId = "folder/book.pdf"
        val saved = mutableListOf<Triple<Int, Int, Float>>()
        val persistence = PdfReaderPersistence(
            annotationRepository = mockk(relaxed = true),
            textBoxRepository = mockk(relaxed = true),
            highlightRepository = mockk(relaxed = true),
            onBookmarksChanged = {},
            onSavePosition = { _, page, total, progress ->
                saved += Triple(page, total, progress)
            },
            onSidecarsCommitted = { _, _, _ -> },
        )
        fun snapshot(totalPages: Int, page: Int, spreadSettings: ReaderSettings) = PdfReaderSaveSnapshot(
            bookId = bookId,
            annotationSession = SharedPdfAnnotationSessionState(
                bookId = bookId,
                phase = SharedPdfAnnotationSessionPhase.READY,
            ),
            isDocumentReady = true,
            initialRestorationComplete = true,
            pdfUri = mockk(),
            annotations = emptyMap(),
            textBoxes = emptyList(),
            highlights = emptyList(),
            bookmarks = emptySet(),
            totalPages = totalPages,
            currentPage = page,
            pendingRestorePage = null,
            displayMode = PdfDisplayMode.PAGINATION,
            spreadSettings = spreadSettings,
        )
        val twoPage = ReaderSettings(pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE)
        val singlePage = ReaderSettings(pageSpreadMode = ReaderPageSpreadMode.SINGLE)

        persistence.save(snapshot(totalPages = 5, page = 2, spreadSettings = twoPage), force = false)
        persistence.save(snapshot(totalPages = 5, page = 2, spreadSettings = twoPage), force = false)
        persistence.save(snapshot(totalPages = 5, page = 2, spreadSettings = singlePage), force = false)
        persistence.save(snapshot(totalPages = 10, page = 2, spreadSettings = singlePage), force = false)

        assertEquals(3, saved.size)
        assertEquals(2, saved[0].first)
        assertEquals(5, saved[0].second)
        assertEquals(80f, saved[0].third, 0.001f)
        assertEquals(2, saved[1].first)
        assertEquals(5, saved[1].second)
        assertEquals(60f, saved[1].third, 0.001f)
        assertEquals(2, saved[2].first)
        assertEquals(10, saved[2].second)
        assertEquals(30f, saved[2].third, 0.001f)
    }
}
