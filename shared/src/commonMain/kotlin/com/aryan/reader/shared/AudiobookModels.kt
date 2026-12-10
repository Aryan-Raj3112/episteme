package com.aryan.reader.shared

/** One audio file inside a multi-part audiobook. */
data class SharedAudiobookPart(
    val partId: String,
    val filePath: String,
    val fileName: String,
    val title: String,
    val durationMs: Long,
    val startOffsetMs: Long,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val format: String = "AUDIOBOOK",
    val fileSize: Long = 0L,
    /** Original picker/SAF location; null for legacy rows and managed copies. */
    val sourceUri: String? = null,
)

enum class SharedAudiobookChapterSource { EMBEDDED, PART, MANUAL }

data class SharedAudiobookChapter(
    val chapterId: String,
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
    val partId: String? = null,
    val source: SharedAudiobookChapterSource = SharedAudiobookChapterSource.PART,
)

/** Platform-neutral audiobook state. Platform stores own the referenced local files. */
data class SharedAudiobook(
    val bookId: String,
    val filePath: String,
    val format: String,
    val title: String,
    val author: String? = null,
    val album: String? = null,
    val narrator: String? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val coverPath: String? = null,
    val addedAt: Long,
    val lastListenedAt: Long = 0L,
    val authors: List<String> = emptyList(),
    val narrators: List<String> = emptyList(),
    val seriesName: String? = null,
    val seriesIndex: Float? = null,
    val importKey: String? = null,
    val sourceFolderUri: String? = null,
    val sourceRelativePath: String? = null,
    val parts: List<SharedAudiobookPart> = emptyList(),
    val chapters: List<SharedAudiobookChapter> = emptyList(),
)

/**
 * Metadata returned by a platform audiobook decoder before an item is added
 * to the shared library.  The decoder may omit any field; the import adapter
 * supplies a filename-based title when no embedded title is available.
 */
data class SharedAudiobookImportMetadata(
    val title: String? = null,
    val author: String? = null,
    val album: String? = null,
    val narrator: String? = null,
    val durationMs: Long = 0L,
    val coverPath: String? = null,
)

enum class SharedAudiobookImportStatus {
    ADDED,
    DUPLICATE,
    INVALID,
    FAILED,
}

/**
 * Result of projecting one decoded audiobook into the shared state.
 * `DUPLICATE`, `INVALID`, and `FAILED` never mutate the supplied state.
 */
data class SharedAudiobookImportResult(
    val state: SharedReaderScreenState,
    val status: SharedAudiobookImportStatus,
    val audiobook: SharedAudiobook? = null,
    val message: String? = null,
) {
    val wasAdded: Boolean get() = status == SharedAudiobookImportStatus.ADDED
}

/**
 * Decoder-independent import request.  Platform adapters use this to keep
 * ID, file, metadata, and library projection semantics identical on mobile.
 */
data class SharedAudiobookImportRequest(
    val bookId: String,
    val filePath: String,
    val displayName: String,
    val format: String,
    val metadata: SharedAudiobookImportMetadata = SharedAudiobookImportMetadata(),
    val addedAt: Long,
    val fileSize: Long = 0L,
    val isAvailable: Boolean = true,
) {
    fun toAudiobook(): SharedAudiobook = SharedAudiobook(
        bookId = bookId,
        filePath = filePath,
        format = format,
        title = metadata.title?.takeIf { it.isNotBlank() }
            ?: displayName.substringBeforeLast('.').ifBlank { displayName },
        author = metadata.author,
        album = metadata.album,
        narrator = metadata.narrator,
        durationMs = metadata.durationMs.coerceAtLeast(0L),
        coverPath = metadata.coverPath,
        addedAt = addedAt,
    )
}

data class SharedBookTtsListeningProgress(
    val bookId: String,
    val chapterIndex: Int = 0,
    val chunkIndex: Int = 0,
    val sourceCfi: String? = null,
    val sourceOffset: Int = 0,
    val progressPercent: Float = 0f,
    val speechRate: Float = 1f,
    val pitch: Float = 1f,
    val voiceId: String? = null,
    val completed: Boolean = false,
    val updatedAt: Long = 0L,
)

enum class SharedAudiobookStatus { ALL, IN_PROGRESS, NOT_STARTED, COMPLETED }

enum class SharedAudiobookSort { RECENTLY_LISTENED, RECENTLY_ADDED, TITLE, AUTHOR, PROGRESS }

data class SharedAudiobookLibraryItem(
    val id: String,
    val progress: Float,
    val isTts: Boolean = false,
    val updatedAt: Long = 0L,
)

data class SharedAudiobookPlaybackState(
    val connected: Boolean = false,
    val bookId: String? = null,
    /**
     * Display title of the book being played, from the transport request.
     *
     * Carried on the playback state rather than looked up by id because the in-reader "Now
     * listening" bar has to name the book on both hosts, and the reader has no library entry for
     * an audiobook.
     */
    val title: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val sleepTimerRemainingMs: Long = 0L,
    val error: String? = null,
)

data class SharedAudiobookPlaybackRequest(
    val bookId: String,
    val filePath: String,
    val title: String,
    val author: String? = null,
    val narrator: String? = null,
    val album: String? = null,
    val coverPath: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val parts: List<SharedAudiobookPart> = emptyList(),
    val chapters: List<SharedAudiobookChapter> = emptyList(),
)

enum class SharedListeningTarget { IMPORTED_AUDIOBOOK, GENERATED_BOOK_TTS }

enum class SharedListeningHandoff { STOP_TTS, STOP_AUDIOBOOK }

/** Preserves Android's single-active-listening-source policy. */
fun sharedListeningHandoff(target: SharedListeningTarget): SharedListeningHandoff = when (target) {
    SharedListeningTarget.IMPORTED_AUDIOBOOK -> SharedListeningHandoff.STOP_TTS
    SharedListeningTarget.GENERATED_BOOK_TTS -> SharedListeningHandoff.STOP_AUDIOBOOK
}

val SharedAudiobook.progressFraction: Float
    get() {
        val total = effectiveDurationMs
        return if (total > 0L) (positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

/** Builds the transport request without losing the part/chapter timeline. */
fun SharedAudiobook.toPlaybackRequest(speed: Float = playbackSpeed): SharedAudiobookPlaybackRequest =
    SharedAudiobookPlaybackRequest(
        bookId = bookId,
        filePath = filePath,
        title = title,
        author = author,
        narrator = narrator,
        album = album,
        coverPath = coverPath,
        positionMs = positionMs,
        durationMs = effectiveDurationMs,
        speed = speed,
        parts = effectiveParts,
        chapters = effectiveChapters,
    )

/** The ordered playable files, synthesizing one part for legacy single-file rows. */
val SharedAudiobook.effectiveParts: List<SharedAudiobookPart>
    get() = parts.ifEmpty {
        if (filePath.isBlank()) emptyList() else listOf(
            SharedAudiobookPart(
                partId = bookId,
                filePath = filePath,
                fileName = filePath.substringAfterLast('/'),
                title = title,
                durationMs = durationMs.coerceAtLeast(0L),
                startOffsetMs = 0L,
                format = format,
            )
        )
    }

val SharedAudiobook.effectiveDurationMs: Long
    get() = effectiveParts.takeIf { it.isNotEmpty() }?.sumOf { it.durationMs.coerceAtLeast(0L) }
        ?: durationMs.coerceAtLeast(0L)

/** A chapter timeline even for older multi-part rows that predate chapter persistence. */
val SharedAudiobook.effectiveChapters: List<SharedAudiobookChapter>
    get() = chapters.ifEmpty {
        val ordered = effectiveParts
        if (ordered.size <= 1) emptyList() else ordered.map { part ->
            SharedAudiobookChapter(
                chapterId = "part-${part.partId}",
                title = part.title,
                startMs = part.startOffsetMs.coerceAtLeast(0L),
                endMs = (part.startOffsetMs + part.durationMs).coerceAtLeast(part.startOffsetMs),
                partId = part.partId,
                source = SharedAudiobookChapterSource.PART,
            )
        }
    }

fun SharedAudiobook.chapterAt(positionMs: Long): SharedAudiobookChapter? {
    val chapters = effectiveChapters
    if (chapters.isEmpty()) return null
    val position = positionMs.coerceAtLeast(0L)
    return chapters.lastOrNull { it.startMs <= position } ?: chapters.first()
}

fun SharedAudiobook.partIndexAt(positionMs: Long): Int {
    val ordered = effectiveParts
    if (ordered.isEmpty()) return 0
    val position = positionMs.coerceAtLeast(0L)
    return ordered.indexOfLast { it.startOffsetMs <= position }.coerceAtLeast(0)
}

fun SharedAudiobook.partLocalPosition(positionMs: Long): Long {
    val ordered = effectiveParts
    if (ordered.isEmpty()) return positionMs.coerceAtLeast(0L)
    val index = partIndexAt(positionMs).coerceIn(ordered.indices)
    val part = ordered[index]
    return (positionMs - part.startOffsetMs).coerceIn(0L, part.durationMs.coerceAtLeast(0L))
}

fun SharedAudiobook.bookPositionForPart(partIndex: Int, localPositionMs: Long): Long {
    val ordered = effectiveParts
    if (ordered.isEmpty()) return localPositionMs.coerceAtLeast(0L)
    val part = ordered[partIndex.coerceIn(ordered.indices)]
    return part.startOffsetMs + localPositionMs.coerceIn(0L, part.durationMs.coerceAtLeast(0L))
}

fun filterSharedAudiobooks(
    items: List<SharedAudiobookLibraryItem>,
    status: SharedAudiobookStatus,
): List<SharedAudiobookLibraryItem> = items.filter { item ->
    when (status) {
        SharedAudiobookStatus.ALL -> true
        SharedAudiobookStatus.IN_PROGRESS -> item.progress > 0f && item.progress < 1f
        SharedAudiobookStatus.NOT_STARTED -> item.progress <= 0f
        SharedAudiobookStatus.COMPLETED -> item.progress >= 1f
    }
}

fun sharedAudiobookContinueItem(
    imported: List<SharedAudiobookLibraryItem>,
    tts: List<SharedAudiobookLibraryItem>,
): SharedAudiobookLibraryItem? = (imported + tts)
    .filter { it.progress in 0.001f..<1f }
    .maxByOrNull { if (it.isTts) it.updatedAt else 0L }

fun sortSharedAudiobooks(
    items: List<SharedAudiobook>,
    sort: SharedAudiobookSort,
): List<SharedAudiobook> = when (sort) {
    SharedAudiobookSort.RECENTLY_LISTENED -> items.sortedWith(
        compareByDescending<SharedAudiobook> { it.lastListenedAt }.thenByDescending { it.addedAt }
    )
    SharedAudiobookSort.RECENTLY_ADDED -> items.sortedByDescending { it.addedAt }
    SharedAudiobookSort.TITLE -> items.sortedWith(compareByNatural { it.title })
    SharedAudiobookSort.AUTHOR -> items.sortedWith(
        Comparator { a, b ->
            val authorCmp = compareNatural(a.author.orEmpty(), b.author.orEmpty())
            if (authorCmp != 0) authorCmp else compareNatural(a.title, b.title)
        }
    )
    SharedAudiobookSort.PROGRESS -> items.sortedByDescending { it.progressFraction }
}

fun SharedAudiobook.matchesSharedAudiobookQuery(query: String): Boolean {
    val normalized = query.trim()
    if (normalized.isBlank()) return true
    return listOf(title, author, album, narrator)
        .any { it?.contains(normalized, ignoreCase = true) == true }
}

fun SharedAudiobook.toSharedAudiobookLibraryItem(): SharedAudiobookLibraryItem =
    SharedAudiobookLibraryItem(
        id = bookId,
        progress = progressFraction,
        isTts = false,
        updatedAt = lastListenedAt,
    )

fun formatSharedPlaybackTime(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}

fun calculateSharedTtsAudiobookProgress(
    chapterIndex: Int,
    chapterCount: Int,
    chunkIndex: Int,
    chunkCount: Int,
): Float {
    if (chapterCount <= 0) return 0f
    val chapterFraction = if (chunkCount > 0) {
        (chunkIndex.coerceAtLeast(0) + 1f) / chunkCount
    } else {
        0f
    }
    return ((chapterIndex.coerceIn(0, chapterCount - 1) + chapterFraction) / chapterCount)
        .coerceIn(0f, 1f)
}

fun sharedAudiobookResumePosition(savedPositionMs: Long, rewindMs: Long = 10_000L): Long =
    (savedPositionMs - rewindMs).coerceAtLeast(0L)

fun formatSharedAudiobookSleepTimer(remainingSeconds: Int): String {
    val safeSeconds = remainingSeconds.coerceAtLeast(0)
    return "${safeSeconds / 60}:${(safeSeconds % 60).toString().padStart(2, '0')}"
}

/**
 * "1 hr 30 min" style label for how much time is left in an audiobook,
 * mirroring the Listen row's remaining-time text on Android.
 */
fun sharedAudiobookRemainingLabel(durationMs: Long, positionMs: Long): String {
    if (durationMs <= 0L) return "Duration unavailable"
    val minutes = (durationMs - positionMs).coerceAtLeast(0L) / 60_000L
    return if (minutes >= 60L) {
        "${minutes / 60} hr ${minutes % 60} min"
    } else {
        "$minutes min"
    }
}

/**
 * "M:SS" countdown label for an active sleep timer, mirroring Android's
 * [sleepTimerLabel] format ("Sleep" being represented by the zero value).
 */
fun formatSharedSleepTimerLabel(remainingMs: Long): String =
    formatSharedAudiobookSleepTimer((remainingMs.coerceAtLeast(0L) / 1000L).toInt())

const val MAX_CUSTOM_SLEEP_TIMERS: Int = 3
const val MAX_CUSTOM_SLEEP_TIMER_MINUTES: Int = 24 * 60

fun sanitizeCustomSleepTimerMinutes(values: Iterable<Int>): List<Int> =
    values.asSequence()
        .filter { it in 1..MAX_CUSTOM_SLEEP_TIMER_MINUTES }
        .distinct()
        .take(MAX_CUSTOM_SLEEP_TIMERS)
        .toList()

fun addCustomSleepTimer(
    current: Iterable<Int>,
    hours: Int,
    minutes: Int,
): List<Int> {
    if (hours < 0 || minutes !in 0..59) return sanitizeCustomSleepTimerMinutes(current)
    val totalMinutesLong = hours.toLong() * 60L + minutes
    if (totalMinutesLong !in 1L..MAX_CUSTOM_SLEEP_TIMER_MINUTES.toLong()) return sanitizeCustomSleepTimerMinutes(current)
    val totalMinutes = totalMinutesLong.toInt()
    val sanitized = sanitizeCustomSleepTimerMinutes(current)
    if (totalMinutes in sanitized) return sanitized
    return (sanitized + totalMinutes).takeLast(MAX_CUSTOM_SLEEP_TIMERS)
}

fun removeCustomSleepTimer(current: Iterable<Int>, minutes: Int): List<Int> =
    sanitizeCustomSleepTimerMinutes(current).filterNot { it == minutes }

fun advanceSharedSleepTimer(remainingSeconds: Int, isPlaying: Boolean): Int =
    if (isPlaying) (remainingSeconds - 1).coerceAtLeast(0) else remainingSeconds.coerceAtLeast(0)

object SharedAudiobookFormats {
    val supportedExtensions: Set<String> = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac")

    fun supportsFileName(name: String): Boolean =
        name.substringAfterLast('.', missingDelimiterValue = "").lowercase() in supportedExtensions
}

/**
 * State of the "Listen with TTS" player (reading a library book as an audiobook
 * through the platform speech engine), mirroring the Android TtsState fields
 * used by the Listen UI. [progressPercent] is a 0..1 fraction of the whole book.
 */
data class SharedBookTtsListenState(
    val connected: Boolean = false,
    val bookId: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val chapterIndex: Int = 0,
    val chapterCount: Int = 0,
    val chunkIndex: Int = -1,
    val chunkCount: Int = 0,
    val chapterTitle: String? = null,
    val progressPercent: Float = 0f,
    val speechRate: Float = 1f,
    val pitch: Float = 1f,
    val sleepTimerRemainingMs: Long = 0L,
    val sessionFinished: Boolean = false,
    val sessionEndedByStop: Boolean = false,
    val error: String? = null,
    val transcriptStartIndex: Int = 0,
    val transcriptChunks: List<String> = emptyList(),
)

enum class SharedTtsListenStartPolicy { RESUME, BEGINNING, READING_POSITION, CHAPTER }

/**
 * Where a listen session should begin, as a pure function of the requested
 * policy and the available positions. Android benchmark
 * (`audiobook/BookTtsListening.kt:382`).
 *
 * @param savedChapterIndex chapter recorded in the saved listening progress.
 * @param requestedChapterIndex explicit chapter chosen in the UI, if any.
 * @param readingChapterIndex chapter the reader was last open at, if known.
 * @param lastPageIndex page the reader was last open at, used when no chapter
 *   is recorded (PDF-style books).
 * @param chapterCount total chapters; used to clamp the result.
 */
fun resolveSharedTtsListenChapter(
    policy: SharedTtsListenStartPolicy,
    savedChapterIndex: Int,
    requestedChapterIndex: Int?,
    readingChapterIndex: Int?,
    lastPageIndex: Int?,
    chapterCount: Int
): Int {
    if (chapterCount <= 0) return 0
    val resolved = when (policy) {
        SharedTtsListenStartPolicy.RESUME -> savedChapterIndex
        SharedTtsListenStartPolicy.BEGINNING -> 0
        // Android benchmark: with no recorded reading position this starts at
        // the first chapter rather than the saved listening chapter.
        SharedTtsListenStartPolicy.READING_POSITION ->
            readingChapterIndex ?: lastPageIndex ?: 0
        SharedTtsListenStartPolicy.CHAPTER -> requestedChapterIndex ?: savedChapterIndex
    }
    return resolved.coerceIn(0, chapterCount - 1)
}

/**
 * Chunk to resume from. Only a [SharedTtsListenStartPolicy.RESUME] session that
 * stayed on the saved chapter resumes mid-chapter; every other policy restarts
 * the chapter.
 */
fun resolveSharedTtsListenChunk(
    policy: SharedTtsListenStartPolicy,
    resolvedChapterIndex: Int,
    savedChapterIndex: Int,
    savedChunkIndex: Int
): Int =
    if (policy == SharedTtsListenStartPolicy.RESUME && resolvedChapterIndex == savedChapterIndex) {
        savedChunkIndex
    } else {
        0
    }

/** Stable wire values for [SharedTtsListenStartPolicy], used in Android intent extras. */
object SharedTtsListenStartPolicyWire {
    const val RESUME = "resume"
    const val BEGINNING = "beginning"
    const val READING_POSITION = "reading_position"
    const val CHAPTER = "chapter"

    fun encode(policy: SharedTtsListenStartPolicy): String = when (policy) {
        SharedTtsListenStartPolicy.RESUME -> RESUME
        SharedTtsListenStartPolicy.BEGINNING -> BEGINNING
        SharedTtsListenStartPolicy.READING_POSITION -> READING_POSITION
        SharedTtsListenStartPolicy.CHAPTER -> CHAPTER
    }

    /** Unknown or missing values fall back to [RESUME], matching Android's previous `else` branch. */
    fun decode(wire: String?): SharedTtsListenStartPolicy = when (wire) {
        BEGINNING -> SharedTtsListenStartPolicy.BEGINNING
        READING_POSITION -> SharedTtsListenStartPolicy.READING_POSITION
        CHAPTER -> SharedTtsListenStartPolicy.CHAPTER
        else -> SharedTtsListenStartPolicy.RESUME
    }
}

object SharedTtsListenCapabilities {
    val reflowTypes: Set<FileType> = setOf(
        FileType.EPUB,
        FileType.MOBI,
        FileType.FB2,
        FileType.ODT,
        FileType.FODT,
        FileType.MD,
        FileType.TXT,
        FileType.HTML,
        FileType.DOCX,
        FileType.DOC,
    )

    fun supports(type: FileType): Boolean = type == FileType.PDF || type in reflowTypes
}

data class SharedTtsListenItem(
    val book: BookItem,
    val progress: SharedBookTtsListeningProgress?,
    val mediaOverlay: SharedListenMediaOverlayInfo = SharedListenMediaOverlayInfo(),
) {
    val title: String
        get() = book.title?.takeIf { it.isNotBlank() }
            ?: book.displayName.substringBeforeLast('.').ifBlank { book.displayName }
    val author: String
        get() = book.author ?: "Unknown author"
    val hasMediaOverlayNarration: Boolean get() = mediaOverlay.hasNarration
}

enum class SharedListenAudioSource { TTS, MEDIA_OVERLAY }

/**
 * Publisher narration available to Listen for one book.
 *
 * Cheap by design: [narratedChapterIndices] are Listen chapter indices with a
 * playable SMIL document, computed once when the book is prepared. Empty when
 * the book has no overlays or the archive is unreachable.
 */
data class SharedListenMediaOverlayInfo(
    val hasNarration: Boolean = false,
    val narrator: String? = null,
    val narratedChapterIndices: Set<Int> = emptySet(),
)

/**
 * Initial Listen source. Prefers publisher narration when present; an explicit
 * saved choice always wins. No silent fallback: once chosen, the session stays
 * on that source until the user switches.
 */
fun resolveSharedListenAudioSource(
    hasNarration: Boolean,
    savedPreference: SharedListenAudioSource?,
): SharedListenAudioSource = when {
    savedPreference != null -> savedPreference
    hasNarration -> SharedListenAudioSource.MEDIA_OVERLAY
    else -> SharedListenAudioSource.TTS
}

fun SharedListenAudioSource.isOverlay(): Boolean = this == SharedListenAudioSource.MEDIA_OVERLAY

/**
 * Listen chapters with playable publisher narration.
 *
 * Shared-first so Android and iOS map chapters identically: spine items carry
 * the overlays, Listen chapters are the reader's re-flow. A chapter counts
 * when its spine item declares a SMIL document.
 */
fun sharedListenNarratedChapterIndices(
    chapterContentPaths: List<String>,
    overlayIndex: com.aryan.reader.shared.reader.SharedMediaOverlayIndex,
): Set<Int> {
    if (chapterContentPaths.isEmpty() || !overlayIndex.hasOverlays) return emptySet()
    val spineByChapter = com.aryan.reader.shared.reader.sharedMediaOverlaySpineItemIndexByChapter(
        chapterContentPaths = chapterContentPaths,
        overlayIndex = overlayIndex,
    )
    return spineByChapter
        .filter { (_, spineItemIndex) -> overlayIndex.smilPathBySpineItem.containsKey(spineItemIndex) }
        .keys
        .toSet()
}

fun sharedListenMediaOverlayInfo(
    chapterContentPaths: List<String>,
    overlayIndex: com.aryan.reader.shared.reader.SharedMediaOverlayIndex,
): SharedListenMediaOverlayInfo {
    val narrated = sharedListenNarratedChapterIndices(chapterContentPaths, overlayIndex)
    if (narrated.isEmpty()) return SharedListenMediaOverlayInfo()
    return SharedListenMediaOverlayInfo(
        hasNarration = true,
        narrator = overlayIndex.narrator,
        narratedChapterIndices = narrated,
    )
}

fun buildSharedTtsListenItems(
    books: List<BookItem>,
    progress: List<SharedBookTtsListeningProgress>,
    overlayInfoByBookId: Map<String, SharedListenMediaOverlayInfo> = emptyMap(),
): List<SharedTtsListenItem> {
    val progressByBook = progress.associateBy { it.bookId }
    return books
        .filter { it.type != FileType.AUDIOBOOK && SharedTtsListenCapabilities.supports(it.type) }
        .sortedByDescending { it.dateAddedTimestamp.coerceAtLeast(it.timestamp) }
        .map { SharedTtsListenItem(it, progressByBook[it.id], overlayInfoByBookId[it.id] ?: SharedListenMediaOverlayInfo()) }
}

/**
 * Transcript window centered on the current chunk (2 behind, current, 3 ahead),
 * mirroring Android's resolveTtsTranscriptWindow. Returns an empty range when
 * there are no chunks.
 */
fun sharedTtsTranscriptWindow(currentChunkIndex: Int, chunkCount: Int): IntRange {
    if (chunkCount <= 0) return 0..-1
    val center = currentChunkIndex.coerceIn(0, chunkCount - 1)
    return (center - 2).coerceAtLeast(0)..(center + 3).coerceAtMost(chunkCount - 1)
}

/**
 * Approximate transcript position for publisher narration.
 *
 * Narration is clip-sequenced (one SMIL par per line) while the transcript is
 * chunk-sequenced (the same sentence-grouped text TTS would speak), so there
 * is no exact index to project — only monotonic progress through the same
 * chapter. Mapping clip fraction onto chunk fraction keeps the highlight
 * moving with the voice without claiming a word-level sync that does not
 * exist.
 *
 * [clipFraction] is the intra-clip progress (0 at the clip boundary, 1 at its
 * end), so a long clip that spans several chunks moves the highlight through
 * them instead of pinning it to the clip's first chunk while the voice runs
 * ahead. Without it the highlight visibly trails the narration whenever TTS
 * chunks are finer than SMIL clips — the normal shape of a prose chapter,
 * where one par holds a whole long sentence that TTS hard-splits at word
 * boundaries.
 *
 * [spans] anchors each clip to its exact chunks (see
 * [sharedOverlayClipChunkSpans], the Listen equivalent of the reader's
 * per-line highlight) and always wins when it lines up with this chapter:
 * same length as the clip list, so a stale table from another chapter can
 * never leak in. Without spans this is the fractional estimate.
 *
 * @param clipPlaybackIndex index into the loaded chapter's playable clips.
 * @param clipCount playable clips in the loaded chapter; <= 0 means unknown.
 * @param chunkCount transcript chunks in the chapter; <= 0 means no transcript.
 * @param clipFraction progress through the active clip, 0..1. Clamped.
 * @return estimated absolute chunk index, or -1 when there is no transcript.
 */
fun sharedOverlayTranscriptChunkIndex(
    clipPlaybackIndex: Int,
    clipCount: Int,
    chunkCount: Int,
    clipFraction: Float = 0f,
    spans: List<SharedOverlayClipChunkSpan> = emptyList(),
): Int {
    if (chunkCount <= 0) return -1
    if (spans.size == clipCount && clipCount > 0 && clipPlaybackIndex in spans.indices) {
        return sharedSpanTranscriptChunkIndex(spans[clipPlaybackIndex], clipFraction, chunkCount)
    }
    if (clipCount <= 0) return 0
    val safeClip = clipPlaybackIndex.coerceIn(0, clipCount - 1)
    val safeFraction = clipFraction.coerceIn(0f, 1f)
    // Fractional clip position: clip N at fraction f has spoken past
    // N + f clips' worth of the chapter. Float precision is ample here
    // (counts are in the low thousands) and the clamp below absorbs any
    // rounding at the chapter end.
    val effective = (safeClip + safeFraction).coerceIn(0f, clipCount.toFloat())
    return ((effective * chunkCount.toFloat()) / clipCount.toFloat())
        .toInt()
        .coerceIn(0, chunkCount - 1)
}

fun SharedTtsListenItem.toSharedAudiobookLibraryItem(): SharedAudiobookLibraryItem =
    SharedAudiobookLibraryItem(
        id = book.id,
        progress = ((progress?.progressPercent ?: 0f) / 100f).coerceIn(0f, 1f),
        isTts = true,
        updatedAt = progress?.updatedAt ?: 0L,
    )

/**
 * Splits plain text into TTS chunks of at most [maxLength] characters, grouping
 * sentences and hard-splitting oversized sentences at word boundaries.
 *
 * Deliberately regex-free: the Kotlin/Native regex engine is ICU-backed, and
 * lookbehind-based sentence splits proved unreliable on device. The scan is
 * linear and engine-independent. Mirrors Android's chunking behavior.
 */
fun splitSharedTtsListenChunks(text: String, maxLength: Int = READER_TTS_CHUNK_MAX_LENGTH): List<String> {
    if (maxLength <= 0) return listOf(text).filter(String::isNotBlank)
    val normalized = text.replace("\r\n", "\n").trim()
    if (normalized.isBlank()) return emptyList()
    val sentences = splitSharedTtsSentences(normalized)
    if (sentences.isEmpty()) return emptyList()
    val chunks = mutableListOf<String>()
    var current = StringBuilder()
    fun flush() {
        if (current.isNotBlank()) {
            chunks += current.toString().trim()
            current = StringBuilder()
        }
    }
    for (sentence in sentences) {
        if (sentence.length <= maxLength) {
            if (current.isNotEmpty() && current.length + sentence.length + 1 > maxLength) flush()
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
            continue
        }
        flush()
        var remaining = sentence
        while (remaining.length > maxLength) {
            var cut = remaining.lastIndexOf(' ', maxLength)
            if (cut <= 0) cut = maxLength
            chunks += remaining.substring(0, cut).trim()
            remaining = remaining.substring(cut).trim()
        }
        if (remaining.isNotEmpty()) current.append(remaining)
    }
    flush()
    return chunks
}

private fun splitSharedTtsSentences(text: String): List<String> {
    // Sentence boundaries are runs of sentence punctuation (or a newline)
    // followed by whitespace.
    val sentences = mutableListOf<String>()
    var start = 0
    var index = 0
    while (index < text.length) {
        val char = text[index]
        if (char == '.' || char == '!' || char == '?' || char == '…' || char == '\n') {
            var end = index + 1
            while (end < text.length && (text[end] == '.' || text[end] == '!' || text[end] == '?' || text[end] == '…' || text[end] == '\n')) end++
            while (end < text.length && text[end].isWhitespace()) end++
            val sentence = text.substring(start, end).trim()
            if (sentence.isNotBlank()) sentences += sentence
            start = end
            index = end
        } else {
            index++
        }
    }
    if (start < text.length) {
        val tail = text.substring(start).trim()
        if (tail.isNotBlank()) sentences += tail
    }
    return sentences
}
