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
// RecentFileDao.kt
package com.aryan.reader.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.aryan.reader.FileType
import kotlinx.coroutines.flow.Flow

data class SearchIndexBookRow(
    val bookId: String,
    val uriString: String?,
    val type: FileType,
    val displayName: String,
    val fileSize: Long,
    val fileContentModifiedTimestamp: Long,
)

data class BookIdAndName(
    val bookId: String,
    val displayName: String,
)

/** Startup repair only needs paths and flags, not descriptions/bookmarks/cover JSON. */
data class LibraryRepairRow(
    val bookId: String,
    val uriString: String?,
    val isDeleted: Boolean,
    val isAvailable: Boolean,
)

@Dao
interface RecentFileDao {
    @Upsert
    suspend fun insertOrUpdateFile(file: RecentFileEntity)

    @Upsert
    suspend fun insertOrUpdateFiles(files: List<RecentFileEntity>)

    // The full-library projection spans multiple CursorWindows when the library is large, and
    // Room re-executes the query on every window refill. Without a transaction, a concurrent
    // write that shrinks the result set (e.g. markAsDeleted from sync or a cloud delete) makes
    // the cached row count stale and the refill lands past the last row, crashing with
    // "Couldn't read row N, col 0 from CursorWindow". A read transaction pins a single snapshot
    // for every refill, so the whole iteration observes one consistent result set.
    @Transaction
    @Query("SELECT bookId, uriString, type, displayName, timestamp, dateAddedTimestamp, coverImagePath, title, author, lastChapterIndex, lastPage, lastPositionCfi, progressPercentage, isRecent, isAvailable, lastModifiedTimestamp, isDeleted, locatorBlockIndex, locatorCharOffset, sourceFolderUri, isReflowPreferred, customName, fileSize, fileContentModifiedTimestamp, seriesName, seriesIndex, NULL AS description, originalTitle, originalAuthor, originalSeriesName, originalSeriesIndex, NULL AS originalDescription, readingPositionModifiedTimestamp FROM recent_files WHERE isDeleted = 0 ORDER BY timestamp DESC")
    fun getRecentFiles(): Flow<List<RecentFileSummary>>

    @Query("SELECT * FROM recent_files WHERE sourceFolderUri = :sourceFolderUri AND isDeleted = 0")
    suspend fun getFilesBySourceFolder(sourceFolderUri: String): List<RecentFileEntity>

    @Query("SELECT * FROM recent_files")
    suspend fun getAllFiles(): List<RecentFileEntity>

    @Query("SELECT bookId, uriString, isDeleted, isAvailable FROM recent_files WHERE isDeleted = 0")
    suspend fun getBooksForRepair(): List<LibraryRepairRow>

    /**
     * Book ids only. Maintenance tasks (cache sweeper, stale-artifact cleanup)
     * need nothing but the id set, and `getAllFiles()` is `SELECT *`: it drags
     * every JSON blob column (bookmarks, highlights, descriptions) plus ~40
     * mapped fields per row into memory, and the mapped `List<RecentFileItem>`
     * then doubles that while both lists are live.
     */
    @Query("SELECT bookId FROM recent_files")
    suspend fun getAllBookIds(): List<String>

    /**
     * Id and display name only, for callers that filter by file name. Skips the
     * JSON blob columns that [getAllFiles] drags through for every row.
     */
    @Query("SELECT bookId, displayName FROM recent_files")
    suspend fun getAllBookNames(): List<BookIdAndName>

    @Query("UPDATE recent_files SET isReflowPreferred = :isPreferred WHERE bookId = :bookId")
    suspend fun updateReflowPreference(bookId: String, isPreferred: Boolean)

    @Transaction
    @Query("SELECT bookId, uriString, type, displayName, timestamp, dateAddedTimestamp, coverImagePath, title, author, lastChapterIndex, lastPage, lastPositionCfi, progressPercentage, isRecent, isAvailable, lastModifiedTimestamp, isDeleted, locatorBlockIndex, locatorCharOffset, sourceFolderUri, isReflowPreferred, customName, fileSize, fileContentModifiedTimestamp, seriesName, seriesIndex, NULL AS description, originalTitle, originalAuthor, originalSeriesName, originalSeriesIndex, NULL AS originalDescription, readingPositionModifiedTimestamp FROM recent_files WHERE isDeleted = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentFilesList(limit: Int): List<RecentFileSummary>

    @Query("DELETE FROM recent_files WHERE bookId IN (:bookIds)")
    suspend fun deleteFilePermanently(bookIds: List<String>)

    @Query("UPDATE recent_files SET isDeleted = 1, isAvailable = 0, lastModifiedTimestamp = :timestamp WHERE bookId IN (:bookIds)")
    suspend fun markAsDeleted(bookIds: List<String>, timestamp: Long)

    @Query("SELECT * FROM recent_files WHERE lastModifiedTimestamp > :sinceTimestamp")
    suspend fun getModifiedSince(sinceTimestamp: Long): List<RecentFileEntity>

    /**
     * Which of [candidates] are still displayed; the cover cache pruner must never delete these.
     *
     * The pruner passes only the files it is about to consider, so this read stays proportional to
     * the orphan backlog instead of the whole library (docs/crashlytics-triage.md#270).
     */
    @Query("SELECT coverImagePath FROM recent_files WHERE coverImagePath IN (:candidates)")
    suspend fun getReferencedCoverPaths(candidates: List<String>): List<String>

    @Query("SELECT COUNT(*) FROM recent_files")
    suspend fun count(): Int

    @Query("SELECT * FROM recent_files WHERE bookId = :bookId")
    suspend fun getFileByBookId(bookId: String): RecentFileEntity?

    /** Minimal projection for batched search indexing; descriptions can be megabytes. */
    @Query(
        "SELECT bookId, uriString, type, displayName, fileSize, fileContentModifiedTimestamp " +
            "FROM recent_files WHERE bookId IN (:bookIds)"
    )
    suspend fun getSearchIndexBooks(bookIds: List<String>): List<SearchIndexBookRow>

    /** Mark exactly the generation observed by a cloud-delete worker. */
    @Query(
        """
        UPDATE recent_files
        SET isDeleted = 1, isAvailable = 0
        WHERE bookId = :bookId
          AND lastModifiedTimestamp = :lastModifiedTimestamp
          AND timestamp = :timestamp
          AND fileContentModifiedTimestamp = :fileContentModifiedTimestamp
          AND fileSize = :fileSize
          AND ((uriString IS NULL AND :uriString IS NULL) OR uriString = :uriString)
        """
    )
    suspend fun claimForCloudDelete(
        bookId: String,
        lastModifiedTimestamp: Long,
        timestamp: Long,
        fileContentModifiedTimestamp: Long,
        fileSize: Long,
        uriString: String?,
    ): Int

    /** Remove only a row still carrying the generation that was claimed. */
    @Query(
        """
        DELETE FROM recent_files
        WHERE bookId = :bookId
          AND isDeleted = 1
          AND lastModifiedTimestamp = :lastModifiedTimestamp
          AND timestamp = :timestamp
          AND fileContentModifiedTimestamp = :fileContentModifiedTimestamp
          AND fileSize = :fileSize
          AND ((uriString IS NULL AND :uriString IS NULL) OR uriString = :uriString)
        """
    )
    suspend fun deleteCloudDeleteClaimedGeneration(
        bookId: String,
        lastModifiedTimestamp: Long,
        timestamp: Long,
        fileContentModifiedTimestamp: Long,
        fileSize: Long,
        uriString: String?,
    ): Int

    @Query("SELECT * FROM recent_files WHERE uriString = :uriString")
    suspend fun getFileByUri(uriString: String): RecentFileEntity?

    @Query("SELECT bookId FROM recent_files WHERE uriString = :uriString")
    suspend fun getBookIdByUri(uriString: String): String?

    @Query("DELETE FROM recent_files WHERE sourceFolderUri = :sourceFolderUri")
    suspend fun deleteFilesBySourceFolder(sourceFolderUri: String)

    @Query("SELECT * FROM recent_files WHERE bookId LIKE :prefix || '%'")
    suspend fun getFilesWithIdPrefix(prefix: String): List<RecentFileEntity>

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()

    /**
     * Returns the number of updated rows (1 when the book exists, 0 otherwise) so callers can report
     * the outcome without a follow-up `SELECT *` — see [com.aryan.reader.data.RecentFilesRepository].
     */
    // Reading progress is not a library-metadata change: bumping timestamp/lastModifiedTimestamp
    // here reordered the library and invalidated every recent_files observer on every page turn.
    // Keep the position clock separate so cloud sync can track it without touching library rows.
    @Query("UPDATE recent_files SET lastPositionCfi = :cfi, lastChapterIndex = :chapterIndex, locatorBlockIndex = :blockIndex, locatorCharOffset = :charOffset, progressPercentage = :progress, readingPositionModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateEpubReadingPosition(bookId: String, cfi: String?, chapterIndex: Int, blockIndex: Int, charOffset: Int, progress: Float, timestamp: Long): Int

    /**
     * Mirrors [ReadingProgressEntity] into the legacy row. Called on reader close and at process
     * start, never on a page turn: this update invalidates every recent_files observer.
     */
    @Query("UPDATE recent_files SET lastPositionCfi = :cfi, lastChapterIndex = :chapterIndex, locatorBlockIndex = :blockIndex, locatorCharOffset = :charOffset, progressPercentage = :progress, readingPositionModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun applyEpubReadingProgress(bookId: String, cfi: String?, chapterIndex: Int?, blockIndex: Int?, charOffset: Int?, progress: Float?, timestamp: Long): Int

    /**
     * Brings library rows forward only when the dedicated progress row is newer, which is the
     * normal case after a process death. A clean close mirrors both rows, so this is a no-op on
     * most launches instead of rewriting every read book.
     */
    @Query(
        """
        UPDATE recent_files SET
            lastChapterIndex = (SELECT lastChapterIndex FROM reading_progress WHERE bookId = recent_files.bookId),
            lastPositionCfi = (SELECT lastPositionCfi FROM reading_progress WHERE bookId = recent_files.bookId),
            locatorBlockIndex = (SELECT locatorBlockIndex FROM reading_progress WHERE bookId = recent_files.bookId),
            locatorCharOffset = (SELECT locatorCharOffset FROM reading_progress WHERE bookId = recent_files.bookId),
            progressPercentage = (SELECT progressPercentage FROM reading_progress WHERE bookId = recent_files.bookId),
            readingPositionModifiedTimestamp = (SELECT readingPositionModifiedTimestamp FROM reading_progress WHERE bookId = recent_files.bookId)
        WHERE EXISTS (
            SELECT 1 FROM reading_progress
            WHERE reading_progress.bookId = recent_files.bookId
              AND reading_progress.readingPositionModifiedTimestamp >
                  recent_files.readingPositionModifiedTimestamp
        )
        """
    )
    suspend fun mirrorNewerReadingProgress(): Int

    /** Returns the number of updated rows; see [updateEpubReadingPosition]. */
    @Query("UPDATE recent_files SET lastPage = :page, progressPercentage = :progress, readingPositionModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updatePdfReadingPosition(bookId: String, page: Int, progress: Float, timestamp: Long): Int

    /**
     * Mirrors a derived Text View's reading progress onto its source PDF without
     * replacing the PDF's page-mode position, so the home card reflects the
     * document progress the reader was actually looking at.
     */
    @Query("UPDATE recent_files SET progressPercentage = :progress, readingPositionModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updatePdfReadingProgressFromReflow(bookId: String, progress: Float, timestamp: Long): Int

    @Query("UPDATE recent_files SET progressPercentage = :progress, timestamp = :timestamp, lastModifiedTimestamp = :timestamp, readingPositionModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateAudiobookPosition(bookId: String, progress: Float, timestamp: Long)

    @Query("UPDATE recent_files SET bookmarks = :bookmarksJson, lastModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateBookmarks(bookId: String, bookmarksJson: String, timestamp: Long)

    @Query("UPDATE recent_files SET customName = :customName, lastModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateCustomName(bookId: String, customName: String?, timestamp: Long)

    @Query("UPDATE recent_files SET isAvailable = 1, uriString = :uriString, timestamp = :timestamp, lastModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateBookAvailability(bookId: String, uriString: String, timestamp: Long)

    @Query("UPDATE recent_files SET uriString = :uriString, isAvailable = 1, lastModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateBookUri(bookId: String, uriString: String, timestamp: Long)

    @Query("UPDATE recent_files SET isAvailable = 0 WHERE bookId = :bookId AND isAvailable = 1")
    suspend fun markUnavailable(bookId: String): Int

    @Query("UPDATE recent_files SET isRecent = 0, lastModifiedTimestamp = :timestamp WHERE bookId IN (:bookIds)")
    suspend fun markAsNotRecent(bookIds: List<String>, timestamp: Long)

    @Query("""
        SELECT * FROM recent_files
        WHERE sourceFolderUri IS NOT NULL
        AND isDeleted = 0
        AND (
            (type IN ('PDF', 'EPUB', 'MOBI', 'FB2', 'ODT', 'FODT', 'DOCX', 'CBZ', 'CBR', 'CB7', 'CBT') AND folderTextMetadataParsed = 0)
            OR (type IN ('PDF', 'EPUB', 'TXT', 'MD', 'HTML', 'MOBI', 'FB2', 'CBZ', 'CBR', 'CB7', 'CBT', 'DOCX', 'DOC', 'ODT', 'FODT', 'PPTX') AND folderCoverMetadataParsed = 0 AND (coverImagePath IS NULL OR coverImagePath = ''))
        )
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    suspend fun getFolderBooksNeedingTextMetadata(limit: Int): List<RecentFileEntity>

    @Query("""
        SELECT * FROM recent_files
        WHERE sourceFolderUri = :sourceFolderUri
        AND isDeleted = 0
        AND (
            (type IN ('PDF', 'EPUB', 'MOBI', 'FB2', 'ODT', 'FODT', 'DOCX', 'CBZ', 'CBR', 'CB7', 'CBT') AND folderTextMetadataParsed = 0)
            OR (type IN ('PDF', 'EPUB', 'TXT', 'MD', 'HTML', 'MOBI', 'FB2', 'CBZ', 'CBR', 'CB7', 'CBT', 'DOCX', 'DOC', 'ODT', 'FODT', 'PPTX') AND folderCoverMetadataParsed = 0 AND (coverImagePath IS NULL OR coverImagePath = ''))
        )
        ORDER BY timestamp DESC
        LIMIT :limit
    """)
    suspend fun getFolderBooksNeedingTextMetadata(sourceFolderUri: String, limit: Int): List<RecentFileEntity>

    @Query("""
        SELECT COUNT(*) FROM recent_files
        WHERE sourceFolderUri IS NOT NULL
        AND isDeleted = 0
        AND (
            (type IN ('PDF', 'EPUB', 'MOBI', 'FB2', 'ODT', 'FODT', 'DOCX', 'CBZ', 'CBR', 'CB7', 'CBT') AND folderTextMetadataParsed = 0)
            OR (type IN ('PDF', 'EPUB', 'TXT', 'MD', 'HTML', 'MOBI', 'FB2', 'CBZ', 'CBR', 'CB7', 'CBT', 'DOCX', 'DOC', 'ODT', 'FODT', 'PPTX') AND folderCoverMetadataParsed = 0 AND (coverImagePath IS NULL OR coverImagePath = ''))
        )
    """)
    suspend fun countFolderBooksNeedingTextMetadata(): Int

    @Query("""
        SELECT COUNT(*) FROM recent_files
        WHERE sourceFolderUri = :sourceFolderUri
        AND isDeleted = 0
        AND (
            (type IN ('PDF', 'EPUB', 'MOBI', 'FB2', 'ODT', 'FODT', 'DOCX', 'CBZ', 'CBR', 'CB7', 'CBT') AND folderTextMetadataParsed = 0)
            OR (type IN ('PDF', 'EPUB', 'TXT', 'MD', 'HTML', 'MOBI', 'FB2', 'CBZ', 'CBR', 'CB7', 'CBT', 'DOCX', 'DOC', 'ODT', 'FODT', 'PPTX') AND folderCoverMetadataParsed = 0 AND (coverImagePath IS NULL OR coverImagePath = ''))
        )
    """)
    suspend fun countFolderBooksNeedingTextMetadata(sourceFolderUri: String): Int

    @Query("""
        UPDATE recent_files
        SET
            coverImagePath = COALESCE(:coverImagePath, coverImagePath),
            title = CASE
                WHEN :title IS NOT NULL AND (originalTitle IS NULL OR title IS NULL OR title = originalTitle OR title = displayName)
                THEN :title
                ELSE title
            END,
            author = CASE
                WHEN :author IS NOT NULL AND (originalAuthor IS NULL OR author IS NULL OR author = originalAuthor)
                THEN :author
                ELSE author
            END,
            seriesName = CASE
                WHEN :seriesName IS NOT NULL AND (originalSeriesName IS NULL OR seriesName IS NULL OR seriesName = originalSeriesName)
                THEN :seriesName
                ELSE seriesName
            END,
            seriesIndex = CASE
                WHEN :seriesIndex IS NOT NULL AND (originalSeriesIndex IS NULL OR seriesIndex IS NULL OR seriesIndex = originalSeriesIndex)
                THEN :seriesIndex
                ELSE seriesIndex
            END,
            description = CASE
                WHEN :description IS NOT NULL AND (originalDescription IS NULL OR description IS NULL OR description = originalDescription)
                THEN :description
                ELSE description
            END,
            originalTitle = CASE
                WHEN :title IS NOT NULL AND (originalTitle IS NULL OR originalTitle = title OR originalTitle = displayName)
                THEN :title
                ELSE originalTitle
            END,
            originalAuthor = CASE
                WHEN :author IS NOT NULL AND (originalAuthor IS NULL OR originalAuthor = author)
                THEN :author
                ELSE originalAuthor
            END,
            originalSeriesName = CASE
                WHEN :seriesName IS NOT NULL AND (originalSeriesName IS NULL OR originalSeriesName = seriesName)
                THEN :seriesName
                ELSE originalSeriesName
            END,
            originalSeriesIndex = CASE
                WHEN :seriesIndex IS NOT NULL AND (originalSeriesIndex IS NULL OR originalSeriesIndex = seriesIndex)
                THEN :seriesIndex
                ELSE originalSeriesIndex
            END,
            originalDescription = CASE
                WHEN :description IS NOT NULL AND (originalDescription IS NULL OR originalDescription = description)
                THEN :description
                ELSE originalDescription
            END,
            fileSize = CASE WHEN :fileSize > 0 THEN :fileSize ELSE fileSize END,
            fileContentModifiedTimestamp = CASE WHEN :fileContentModifiedTimestamp > 0 THEN :fileContentModifiedTimestamp ELSE fileContentModifiedTimestamp END,
            folderTextMetadataParsed = CASE WHEN :textMetadataParsed = 1 THEN 1 ELSE folderTextMetadataParsed END,
            folderCoverMetadataParsed = CASE WHEN :coverMetadataParsed = 1 THEN 1 ELSE folderCoverMetadataParsed END
        WHERE bookId = :bookId
    """)
    suspend fun updateExtractedMetadata(
        bookId: String,
        coverImagePath: String?,
        title: String?,
        author: String?,
        seriesName: String?,
        seriesIndex: Double?,
        description: String?,
        fileSize: Long,
        fileContentModifiedTimestamp: Long,
        textMetadataParsed: Boolean,
        coverMetadataParsed: Boolean
    )

    @Query("UPDATE recent_files SET sourceFolderUri = NULL WHERE sourceFolderUri IS NOT NULL")
    suspend fun detachAllFolderBooks()

    @Query("UPDATE recent_files SET highlights = :highlightsJson, lastModifiedTimestamp = :timestamp WHERE bookId = :bookId")
    suspend fun updateHighlights(bookId: String, highlightsJson: String, timestamp: Long)

    @Query("""
        UPDATE recent_files
        SET
            title = :title,
            author = :author,
            seriesName = :seriesName,
            seriesIndex = :seriesIndex,
            description = :description,
            coverImagePath = COALESCE(:coverImagePath, coverImagePath),
            customName = NULL,
            originalTitle = COALESCE(originalTitle, title),
            originalAuthor = COALESCE(originalAuthor, author),
            originalSeriesName = COALESCE(originalSeriesName, seriesName),
            originalSeriesIndex = COALESCE(originalSeriesIndex, seriesIndex),
            originalDescription = COALESCE(originalDescription, description),
            fileSize = CASE WHEN :fileSize > 0 THEN :fileSize ELSE fileSize END,
            fileContentModifiedTimestamp = CASE WHEN :fileContentModifiedTimestamp > 0 THEN :fileContentModifiedTimestamp ELSE fileContentModifiedTimestamp END,
            folderTextMetadataParsed = 1,
            folderCoverMetadataParsed = CASE WHEN :coverImagePath IS NOT NULL THEN 1 ELSE folderCoverMetadataParsed END,
            lastModifiedTimestamp = :timestamp
        WHERE bookId = :bookId
    """)
    suspend fun updateUserEditableMetadata(
        bookId: String,
        title: String?,
        author: String?,
        seriesName: String?,
        seriesIndex: Double?,
        description: String?,
        coverImagePath: String?,
        fileSize: Long,
        fileContentModifiedTimestamp: Long,
        timestamp: Long
    )

    @Query("""
        UPDATE recent_files
        SET
            title = COALESCE(originalTitle, displayName),
            author = originalAuthor,
            seriesName = originalSeriesName,
            seriesIndex = originalSeriesIndex,
            description = originalDescription,
            coverImagePath = COALESCE(:coverImagePath, coverImagePath),
            customName = NULL,
            fileSize = CASE WHEN :fileSize > 0 THEN :fileSize ELSE fileSize END,
            fileContentModifiedTimestamp = CASE WHEN :fileContentModifiedTimestamp > 0 THEN :fileContentModifiedTimestamp ELSE fileContentModifiedTimestamp END,
            folderTextMetadataParsed = 1,
            folderCoverMetadataParsed = CASE WHEN :coverImagePath IS NOT NULL THEN 1 ELSE folderCoverMetadataParsed END,
            lastModifiedTimestamp = :timestamp
        WHERE bookId = :bookId
    """)
    suspend fun restoreOriginalMetadata(
        bookId: String,
        coverImagePath: String?,
        fileSize: Long,
        fileContentModifiedTimestamp: Long,
        timestamp: Long
    )
}
