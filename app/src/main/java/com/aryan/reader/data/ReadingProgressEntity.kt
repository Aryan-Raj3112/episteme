package com.aryan.reader.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * The reader's durable EPUB position.
 *
 * This is deliberately separate from [RecentFileEntity]: a page turn is a position write, not a
 * library change. Keeping it in its own table means a forty-page swipe updates forty tiny rows
 * without invalidating the library's 33-column projection or reordering the shelf.
 *
 * The mirror back into recent_files is written on reader close and at process start so every legacy
 * read path (cloud sync, sidecars, older screens) still sees a coherent row.
 */
@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = RecentFileEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
)
data class ReadingProgressEntity(
    @PrimaryKey val bookId: String,
    val lastChapterIndex: Int? = null,
    val lastPositionCfi: String? = null,
    val progressPercentage: Float? = null,
    val locatorBlockIndex: Int? = null,
    val locatorCharOffset: Int? = null,
    val readingPositionModifiedTimestamp: Long = 0L,
)
