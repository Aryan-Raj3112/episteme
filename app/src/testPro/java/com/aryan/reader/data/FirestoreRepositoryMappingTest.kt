package com.aryan.reader.data

import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreRepositoryMappingTest {
    @Test
    fun `book metadata map includes content reading and annotation timestamps`() {
        val metadata = BookMetadata(
            bookId = "book-1",
            displayName = "Book.epub",
            type = "EPUB",
            lastModifiedTimestamp = 2_000L,
            readingPositionModifiedTimestamp = 1_750L,
            annotationModifiedTimestamp = 1_650L,
            fileContentModifiedTimestamp = 1_500L
        )

        val fields = metadata.toFirestoreMap(originDeviceId = "device-1")

        assertTrue(fields.containsKey("fileContentModifiedTimestamp"))
        assertTrue(fields.containsKey("readingPositionModifiedTimestamp"))
        assertTrue(fields.containsKey("annotationModifiedTimestamp"))
        assertEquals(1_500L, fields["fileContentModifiedTimestamp"])
        assertEquals(1_750L, fields["readingPositionModifiedTimestamp"])
        assertEquals(1_650L, fields["annotationModifiedTimestamp"])
        assertEquals("device-1", fields["originDeviceId"])
    }

    @Test
    fun `server-only document keys are ignored instead of warned per document`() {
        val metadata = BookMetadata(bookId = "book-1", displayName = "Book.epub", type = "EPUB")
        val fields = metadata.toFirestoreMap(originDeviceId = "device-1")

        val decoded = CustomClassMapper.convertToCustomClass(fields, BookMetadata::class.java, null)

        assertEquals("book-1", decoded.bookId)
        assertEquals("Book.epub", decoded.displayName)
        // `originDeviceId` / `fcmToken` are written for server-side fan-out and have no
        // model property. Without @IgnoreExtraProperties Firestore formats a warning
        // string for every such key of every document on each read (#239).
        listOf(BookMetadata::class.java, ShelfMetadata::class.java, DeviceItem::class.java).forEach {
            assertTrue(
                "${it.simpleName} must ignore extra Firestore properties",
                it.isAnnotationPresent(IgnoreExtraProperties::class.java),
            )
        }
    }
}
