package com.aryan.reader.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.withTransaction
import com.aryan.reader.shared.SharedAudiobookChapter
import com.aryan.reader.shared.SharedAudiobookChapterSource
import com.aryan.reader.shared.SharedAudiobookGroupingMode
import com.aryan.reader.shared.SharedAudiobookPlannedBook
import com.aryan.reader.shared.SharedAudiobookProbe
import com.aryan.reader.shared.SharedAudiobookTagRoleConvention
import com.aryan.reader.shared.planSharedAudiobookImport
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Entity(tableName = "audiobooks")
data class AudiobookEntity(
    @PrimaryKey val bookId: String,
    val importKey: String?,
    val filePath: String,
    val format: String,
    val title: String,
    val author: String?,
    val album: String?,
    val narrator: String?,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val coverPath: String?,
    val addedAt: Long,
    val lastListenedAt: Long = 0L,
    val authors: String? = null,
    val narrators: String? = null,
    val seriesName: String? = null,
    val seriesIndex: Float? = null,
    val sourceFolderUri: String? = null,
    val sourceRelativePath: String? = null,
)

@Entity(
    tableName = "audiobook_parts",
    primaryKeys = ["partId"],
    foreignKeys = [ForeignKey(
        entity = AudiobookEntity::class,
        parentColumns = ["bookId"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("bookId")],
)
data class AudiobookPartEntity(
    val partId: String,
    val bookId: String,
    val filePath: String,
    val fileName: String,
    val title: String,
    val durationMs: Long,
    val startOffsetMs: Long,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val format: String,
    val fileSize: Long = 0L,
    val sourceUri: String? = null,
)

@Entity(
    tableName = "audiobook_chapters",
    primaryKeys = ["chapterId"],
    foreignKeys = [
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["bookId"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AudiobookPartEntity::class,
            parentColumns = ["partId"],
            childColumns = ["partId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId"), Index("partId")],
)
data class AudiobookChapterEntity(
    val chapterId: String,
    val bookId: String,
    val partId: String?,
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
    val source: String = SharedAudiobookChapterSource.PART.name,
)

data class AudiobookWithParts(
    @Embedded val audiobook: AudiobookEntity,
    @Relation(parentColumn = "bookId", entityColumn = "bookId")
    val parts: List<AudiobookPartEntity>,
    @Relation(parentColumn = "bookId", entityColumn = "bookId")
    val chapters: List<AudiobookChapterEntity>,
)

@Dao
interface AudiobookDao {
    @Transaction
    @Query("SELECT * FROM audiobooks ORDER BY lastListenedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<AudiobookWithParts>>

    @Transaction
    @Query("SELECT * FROM audiobooks WHERE bookId = :bookId")
    suspend fun findById(bookId: String): AudiobookWithParts?

    @Query("SELECT * FROM audiobooks WHERE importKey = :importKey LIMIT 1")
    suspend fun findByImportKey(importKey: String): AudiobookEntity?

    @Query("SELECT * FROM audiobooks WHERE album = :album COLLATE NOCASE LIMIT 1")
    suspend fun findByAlbum(album: String): AudiobookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: AudiobookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParts(parts: List<AudiobookPartEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<AudiobookChapterEntity>)

    @Query("UPDATE audiobooks SET positionMs = :positionMs, playbackSpeed = :speed, lastListenedAt = :lastListenedAt WHERE bookId = :bookId")
    suspend fun updatePlayback(bookId: String, positionMs: Long, speed: Float, lastListenedAt: Long)

    @Query("DELETE FROM audiobooks WHERE bookId = :bookId")
    suspend fun deleteById(bookId: String)

    @Query("DELETE FROM audiobooks")
    suspend fun clearAll()
}

data class ImportedAudiobook(
    val audio: AudiobookEntity,
    val parts: List<AudiobookPartEntity>,
    val chapters: List<AudiobookChapterEntity>,
)

class AudiobookImporter(private val context: Context) {
    private val database = AppDatabase.getDatabase(context)

    suspend fun import(
        uri: Uri,
        roleConvention: SharedAudiobookTagRoleConvention = SharedAudiobookTagRoleConvention.STANDARD,
    ): Result<ImportedAudiobook> = importAll(listOf(uri), roleConvention = roleConvention)
        .firstOrNull()
        ?: Result.failure(IllegalArgumentException("No audiobook file was selected"))

    suspend fun importAll(
        uris: List<Uri>,
        mode: SharedAudiobookGroupingMode = SharedAudiobookGroupingMode.AUTO,
        roleConvention: SharedAudiobookTagRoleConvention = SharedAudiobookTagRoleConvention.STANDARD,
    ): List<Result<ImportedAudiobook>> = withContext(Dispatchers.IO) {
        val discovered = mutableListOf<Discovered>()
        val failures = mutableListOf<Result<ImportedAudiobook>>()
        uris.distinct().forEach { uri ->
            runCatching {
                val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Audiobook"
                require(isSupportedAudiobookFileName(name)) {
                    "Unsupported audio format: .${name.substringAfterLast('.')}"
                }
                // SAF document ids carry the real relative path
                // ("primary:Books/Book/part1.mp3"). Keeping it lets AUTO group
                // untagged siblings without collapsing unrelated selections.
                val safPath = uri.lastPathSegment
                    ?.substringAfter(':', "")
                    ?.takeIf { it.contains('/') }
                Discovered(
                    uri = uri,
                    displayName = name,
                    relativePath = safPath?.substringAfterLast('/') ?: name,
                    folderPath = safPath?.substringBeforeLast('/', "") ?: "",
                    rootFolderUri = null,
                    sizeBytes = queryFileSize(uri),
                )
            }.onSuccess(discovered::add)
                .onFailure { failures += Result.failure(it) }
        }
        importDiscovered(discovered, mode, roleConvention) + failures
    }

    suspend fun importFolder(
        treeUri: Uri,
        mode: SharedAudiobookGroupingMode = SharedAudiobookGroupingMode.AUTO,
        roleConvention: SharedAudiobookTagRoleConvention = SharedAudiobookTagRoleConvention.STANDARD,
    ): List<Result<ImportedAudiobook>> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val discovered = mutableListOf<Discovered>()
        fun collect(directory: DocumentFile, prefix: String) {
            directory.listFiles().sortedBy { it.name.orEmpty() }.forEach { child ->
                val childName = child.name.orEmpty()
                val relative = if (prefix.isEmpty()) childName else "$prefix/$childName"
                when {
                    child.isDirectory -> collect(child, relative)
                    child.isFile && isSupportedAudiobookFileName(childName) -> {
                        discovered += Discovered(
                            uri = child.uri,
                            displayName = childName,
                            relativePath = relative,
                            folderPath = relative.substringBeforeLast('/', ""),
                            rootFolderUri = treeUri.toString(),
                            sizeBytes = child.length(),
                        )
                    }
                }
            }
        }
        collect(root, "")
        importDiscovered(discovered, mode, roleConvention)
    }

    suspend fun delete(bookId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val book = database.audiobookDao().findById(bookId)
            database.withTransaction { database.audiobookDao().deleteById(bookId) }
            File(context.filesDir, "audiobooks/$bookId").deleteRecursively()
            book?.audiobook?.coverPath?.let { cover -> File(cover).delete() }
            Unit
        }
    }

    private suspend fun importDiscovered(
        discovered: List<Discovered>,
        mode: SharedAudiobookGroupingMode,
        roleConvention: SharedAudiobookTagRoleConvention,
    ): List<Result<ImportedAudiobook>> {
        if (discovered.isEmpty()) return emptyList()
        val probed = mutableListOf<Probed>()
        val failures = mutableListOf<Result<ImportedAudiobook>>()
        discovered.forEach { item ->
            runCatching { probe(item) }
                .onSuccess(probed::add)
                .onFailure { failures += Result.failure(it) }
        }
        if (probed.isEmpty()) return failures
        val plan = planSharedAudiobookImport(
            probes = probed.map { it.probe },
            mode = mode,
            roleConvention = roleConvention,
        )
        val results = plan.books.map { book ->
            runCatching { commit(book, probed) }
        }
        return (results + failures).toList()
    }

    private fun probe(item: Discovered): Probed {
        val retriever = MediaMetadataRetriever()
        try {
            runCatching { retriever.setDataSource(context, item.uri) }
                .recoverCatching { item.uri.path?.let(retriever::setDataSource) }
                .getOrThrow()
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
            val genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val cover = retriever.embeddedPicture
            val titleNumber = partNumber(title)
            val folderNumber = discNumber(item.folderPath)
            return Probed(
                discovered = item,
                coverBytes = cover,
                probe = SharedAudiobookProbe(
                    sourceUri = item.uri.toString(),
                    displayName = item.displayName,
                    folderPath = item.folderPath,
                    rootFolderPath = item.rootFolderUri.orEmpty(),
                    relativePath = item.relativePath,
                    sizeBytes = item.sizeBytes,
                    title = title,
                    album = album,
                    artist = artist,
                    albumArtist = artist,
                    composer = composer,
                    trackNumber = titleNumber,
                    discNumber = folderNumber,
                    durationMs = duration,
                    publishedYear = year,
                    genres = genre?.split('/')?.map(String::trim)?.filter(String::isNotBlank).orEmpty(),
                ),
            )
        } finally {
            retriever.release()
        }
    }

    private suspend fun commit(book: SharedAudiobookPlannedBook, probed: List<Probed>): ImportedAudiobook {
        val existing = database.audiobookDao().findByImportKey(book.importKey)
            ?: book.album?.takeIf(String::isNotBlank)?.let { database.audiobookDao().findByAlbum(it) }
        existing?.let {
            throw IllegalStateException("This audiobook is already in Listen: ${it.title}")
        }
        val bookDir = File(context.filesDir, "audiobooks/${book.bookId}")
        bookDir.mkdirs()
        val bySource = probed.associateBy { it.probe.sourceUri }
        try {
            val partEntities = book.parts.mapIndexed { index, planned ->
                val partId = "${book.bookId}-p${index + 1}"
                val extension = planned.displayName.substringAfterLast('.', "").ifBlank { "audio" }
                val fileName = "%02d - %s.%s".format(
                    index + 1,
                    planned.title.replace(Regex("""[^A-Za-z0-9._ -]"""), "_").take(80).ifBlank { "part" },
                    extension,
                )
                val destination = File(bookDir, fileName)
                context.contentResolver.openInputStream(Uri.parse(planned.sourceUri)).use { input ->
                    requireNotNull(input) { "Unable to open ${planned.displayName}" }
                    destination.outputStream().use(input::copyTo)
                }
                AudiobookPartEntity(
                    partId = partId,
                    bookId = book.bookId,
                    filePath = destination.absolutePath,
                    fileName = fileName,
                    title = planned.title,
                    durationMs = planned.durationMs,
                    startOffsetMs = book.parts.take(index).sumOf { it.durationMs },
                    trackNumber = planned.trackNumber,
                    discNumber = planned.discNumber,
                    format = planned.format,
                    fileSize = destination.length(),
                    sourceUri = planned.sourceUri,
                )
            }
            val cover = book.parts.firstNotNullOfOrNull { bySource[it.sourceUri]?.coverBytes }
            val coverPath = cover?.let { bytes ->
                File(bookDir, "cover.jpg").also { it.writeBytes(bytes) }.absolutePath
            }
            val now = System.currentTimeMillis()
            val audio = AudiobookEntity(
                bookId = book.bookId,
                importKey = book.importKey,
                filePath = partEntities.first().filePath,
                format = book.format,
                title = book.title,
                author = book.authors.joinToString(", ").ifBlank { null },
                album = book.album,
                narrator = book.narrators.joinToString(", ").ifBlank { null },
                durationMs = book.durationMs,
                coverPath = coverPath,
                addedAt = now,
                lastListenedAt = 0L,
                authors = book.authors.joinToString(NAME_SEPARATOR),
                narrators = book.narrators.joinToString(NAME_SEPARATOR),
                seriesName = book.seriesName,
                seriesIndex = book.seriesIndex,
                sourceFolderUri = book.sourceFolderUri,
                sourceRelativePath = book.sourceRelativePath,
            )
            val chapterEntities = book.chapters.mapIndexed { index, chapter ->
                val sourceIndex = chapter.partId
                    ?.removePrefix("part-")
                    ?.toIntOrNull()
                    ?.takeIf { it in partEntities.indices }
                AudiobookChapterEntity(
                    chapterId = "${book.bookId}-c${index + 1}",
                    bookId = book.bookId,
                    partId = sourceIndex?.let { partEntities[it].partId },
                    title = chapter.title,
                    startMs = chapter.startMs,
                    endMs = chapter.endMs,
                    source = chapter.source.name,
                )
            }
            database.withTransaction {
                database.audiobookDao().upsert(audio)
                database.audiobookDao().upsertParts(partEntities)
                database.audiobookDao().upsertChapters(chapterEntities)
            }
            return ImportedAudiobook(audio, partEntities, chapterEntities)
        } catch (error: Throwable) {
            bookDir.deleteRecursively()
            throw error
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun queryFileSize(uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
        } ?: 0L

    private data class Discovered(
        val uri: Uri,
        val displayName: String,
        val relativePath: String,
        val folderPath: String,
        val rootFolderUri: String?,
        val sizeBytes: Long,
    )

    private data class Probed(
        val discovered: Discovered,
        val probe: SharedAudiobookProbe,
        val coverBytes: ByteArray?,
    )

    companion object {
        val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac")
        private const val NAME_SEPARATOR = "\u001F"

        fun isSupportedAudiobookFileName(name: String): Boolean =
            name.substringAfterLast('.', "").lowercase() in SUPPORTED_EXTENSIONS

        fun splitNames(value: String?): List<String> =
            value?.split(NAME_SEPARATOR)?.filter(String::isNotBlank).orEmpty()

        private fun partNumber(value: String?): Int? {
            val match = Regex("""(?i)(?:part|teil|chapter|kapitel|track)\s*0*(\d{1,4})""")
                .find(value.orEmpty()) ?: return null
            return match.groupValues[1].toIntOrNull()
        }

        private fun discNumber(folder: String): Int? {
            val match = Regex("""(?i)(?:^|/)(?:cd|disc|disk)\s*(\d{1,2})(?:/|$)""")
                .find(folder) ?: return null
            return match.groupValues[1].toIntOrNull()
        }
    }
}
