package com.aryan.reader.shared

/**
 * Result of folding a newly imported audiobook into one that already exists.
 * [addedPartIds] contains only the parts that were not present before, which
 * lets platform stores copy just those files instead of re-copying the book.
 */
data class SharedAudiobookMergeResult(
    val audiobook: SharedAudiobook,
    val addedPartIds: Set<String>,
    val addedPartCount: Int = addedPartIds.size,
) {
    val didAddParts: Boolean get() = addedPartCount > 0
}

/**
 * Merges [incoming] parts into [existing] without losing the existing book's
 * identity, playback position, speed, cover, or metadata.
 *
 * Additional files are exactly what a user produces when they add one chapter
 * first and the remaining chapters later. The merged timeline is re-sorted by
 * disc/track (then natural filename order), every offset is recomputed, and
 * the current listening point is translated to the part that was active before
 * the merge. Re-importing the same files is idempotent.
 */
fun mergeSharedAudiobook(
    existing: SharedAudiobook,
    incoming: SharedAudiobook,
): SharedAudiobookMergeResult {
    val oldParts = existing.effectiveParts
    val oldPosition = existing.positionMs.coerceAtLeast(0L)
    val oldPart = oldParts.getOrNull(existing.partIndexAt(oldPosition))
    val oldLocalPosition = if (oldPart == null) {
        oldPosition
    } else {
        (oldPosition - oldPart.startOffsetMs).coerceIn(0L, oldPart.durationMs.coerceAtLeast(0L))
    }

    val knownAliases = oldParts.flatMapTo(mutableSetOf()) { it.mergeAliases() }
    val newParts = mutableListOf<SharedAudiobookPart>()
    val existingPartIds = oldParts.mapTo(mutableSetOf()) { it.partId }
    val assignedIds = existingPartIds.toMutableSet()
    incoming.effectiveParts.forEach { candidate ->
        val aliases = candidate.mergeAliases()
        if (aliases.any { it in knownAliases }) return@forEach
        var partId = candidate.partId.takeIf { it.isNotBlank() && it !in assignedIds }
            ?: stableSharedAudiobookId(
                "part",
                existing.bookId + "|" + aliases.firstOrNull().orEmpty() + "|" + newParts.size,
            )
        while (!assignedIds.add(partId)) {
            partId = stableSharedAudiobookId("part", partId + "|" + newParts.size)
        }
        newParts += candidate.copy(partId = partId)
        knownAliases += aliases
    }

    if (newParts.isEmpty()) {
        return SharedAudiobookMergeResult(audiobook = existing, addedPartIds = emptySet())
    }

    val ordered = orderAudiobookParts(oldParts + newParts)
    var offset = 0L
    val mergedParts = ordered.map { part ->
        val duration = part.durationMs.coerceAtLeast(0L)
        val normalized = part.copy(startOffsetMs = offset, durationMs = duration)
        offset += duration
        normalized
    }
    val newDuration = offset

    val activePartId = oldPart?.partId
    val newPosition = if (activePartId == null) {
        oldPosition.coerceIn(0L, newDuration)
    } else {
        val active = mergedParts.firstOrNull { it.partId == activePartId }
        if (active == null) {
            existing.positionMs.coerceIn(0L, newDuration)
        } else {
            active.startOffsetMs + oldLocalPosition.coerceAtMost(active.durationMs)
        }
    }

    val addedIds = newParts.mapTo(mutableSetOf()) { it.partId }
    val mergedChapters = mergeChapters(
        existing = existing,
        incoming = incoming,
        oldParts = oldParts,
        mergedParts = mergedParts,
        addedPartIds = addedIds,
    )

    val merged = existing.copy(
        filePath = mergedParts.first().filePath,
        format = mergedParts.first().format.ifBlank { existing.format },
        title = existing.title.ifBlank { incoming.title },
        author = existing.author ?: incoming.author,
        album = existing.album ?: incoming.album,
        narrator = existing.narrator ?: incoming.narrator,
        durationMs = newDuration,
        positionMs = newPosition.coerceIn(0L, newDuration),
        coverPath = existing.coverPath ?: incoming.coverPath,
        authors = existing.authors.ifEmpty { incoming.authors },
        narrators = existing.narrators.ifEmpty { incoming.narrators },
        seriesName = existing.seriesName ?: incoming.seriesName,
        seriesIndex = existing.seriesIndex ?: incoming.seriesIndex,
        importKey = existing.importKey ?: incoming.importKey,
        sourceFolderUri = existing.sourceFolderUri ?: incoming.sourceFolderUri,
        sourceRelativePath = existing.sourceRelativePath ?: incoming.sourceRelativePath,
        parts = mergedParts,
        chapters = mergedChapters,
    )
    return SharedAudiobookMergeResult(
        audiobook = merged,
        addedPartIds = addedIds,
        addedPartCount = addedIds.size,
    )
}

/**
 * Stable duplicate identity for one imported file. The original source URI is
 * strongest; managed paths cover iOS, and the display title plus duration
 * covers rows created before source URIs were stored.
 */
internal fun SharedAudiobookPart.mergeAliases(): Set<String> = buildSet {
    sourceUri?.normalizedMergePath()?.takeIf(String::isNotBlank)?.let {
        add("source:$it")
        add("path:$it")
    }
    filePath.normalizedMergePath().takeIf(String::isNotBlank)?.let { add("path:$it") }
    val name = fileName.normalizedMergeLabel()
    if (name.isNotBlank() && durationMs > 0L) {
        add("label:$name|$durationMs")
    }
    val partTitle = title.normalizedMergeLabel()
    if (partTitle.isNotBlank() && durationMs > 0L) {
        add("label:$partTitle|$durationMs")
    }
}

/**
 * Book-level key for a filename or title that contains a part marker, e.g.
 * "Die Erbin - Teil 02.mp3" becomes "dieerbin". Returns null when the value
 * has no part marker, so unrelated files called "Track 01" never collapse a
 * whole library into one book.
 */
fun sharedAudiobookSeriesKey(title: String): String? {
    val withoutExtension = title.trim().withoutAudioExtension()
    val withoutLeadingTrack = withoutExtension.replace(Regex("""^\s*\d{1,3}\s*[-._)]+\s*"""), "")
    if (!AUDIOBOOK_PART_MARKER.containsMatchIn(withoutLeadingTrack)) return null
    val base = withoutLeadingTrack
        .replace(AUDIOBOOK_PART_MARKER, " ")
        .trim(' ', '-', '–', '—', ':', '_', ',', '.')
    val key = base.filter(Char::isLetterOrDigit).lowercase()
    return key.takeIf { it.length >= 4 }
}

/** Normalized base title used to compare against [sharedAudiobookSeriesKey]. */
fun sharedAudiobookBaseTitleKey(title: String): String =
    title.trim()
        .withoutAudioExtension()
        .replace(Regex("""^\s*\d{1,3}\s*[-._)]+\s*"""), "")
        .replace(AUDIOBOOK_PART_MARKER, " ")
        .filter(Char::isLetterOrDigit)
        .lowercase()

private val AUDIOBOOK_PART_MARKER = Regex(
    """(?i)\b(?:part|teil|chapter|kapitel|track|disc|disk|cd|band)\s*#?\s*0*\d{1,4}\b""",
)

private fun String.withoutAudioExtension(): String =
    if (SharedAudiobookFormats.supportsFileName(this)) substringBeforeLast('.') else this

private fun String.normalizedMergePath(): String =
    trim().removePrefix("file://").removePrefix("/private").lowercase()

private fun String.normalizedMergeLabel(): String =
    normalizedMergePath()
        .substringBeforeLast('.')
        .replace(Regex("""0+(\d)"""), "$1")
        .filter(Char::isLetterOrDigit)

private fun orderAudiobookParts(parts: List<SharedAudiobookPart>): List<SharedAudiobookPart> =
    parts.sortedWith(
        compareBy<SharedAudiobookPart> { it.discNumber ?: Int.MAX_VALUE }
            .thenBy { it.trackNumber ?: inferredPartNumber(it) ?: Int.MAX_VALUE }
            .thenComparator { a, b -> compareNatural(a.mergeSortName, b.mergeSortName) }
            .thenBy { it.fileName.lowercase() },
    )

private val SharedAudiobookPart.mergeSortName: String
    get() = fileName.ifBlank { title }.ifBlank { partId }

private fun inferredPartNumber(part: SharedAudiobookPart): Int? {
    val pattern = Regex("""(?i)(?:part|teil|chapter|kapitel|track)\s*0*(\d{1,4})""")
    for (value in listOf(part.fileName, part.title)) {
        val match = pattern.find(value) ?: continue
        match.groupValues.getOrNull(1)?.toIntOrNull()?.let { return it }
    }
    return null
}

private fun mergeChapters(
    existing: SharedAudiobook,
    incoming: SharedAudiobook,
    oldParts: List<SharedAudiobookPart>,
    mergedParts: List<SharedAudiobookPart>,
    addedPartIds: Set<String>,
): List<SharedAudiobookChapter> {
    val existingPreserved = existing.chapters
        .filter { it.source != SharedAudiobookChapterSource.PART }
        .mapNotNull { it.remapChapter(oldParts, mergedParts) }
    val incomingPreserved = incoming.chapters
        .filter { it.source != SharedAudiobookChapterSource.PART }
        .filter { chapter -> chapter.partId == null || chapter.partId in addedPartIds }
        .mapNotNull { it.remapChapter(incoming.effectiveParts, mergedParts) }

    val preserved = (existingPreserved + incomingPreserved)
        .distinctBy { chapter -> chapter.partId + "|" + chapter.startMs + "|" + chapter.title }
    if (preserved.isEmpty()) {
        return if (mergedParts.size <= 1) emptyList() else syntheticPartChapters(mergedParts)
    }

    val coveredPartIds = preserved.mapNotNullTo(mutableSetOf()) { it.partId }
    val synthetic = mergedParts
        .filter { it.partId !in coveredPartIds }
        .mapNotNull { part ->
            val coveredByTime = preserved.any { chapter ->
                chapter.startMs >= part.startOffsetMs &&
                    chapter.startMs < part.startOffsetMs + part.durationMs.coerceAtLeast(1L)
            }
            if (coveredByTime) null else part.toSyntheticChapter()
        }
    val usedIds = mutableSetOf<String>()
    return (preserved + synthetic)
        .sortedBy { it.startMs }
        .mapIndexed { index, chapter ->
            val id = chapter.chapterId.takeIf { it.isNotBlank() && usedIds.add(it) }
                ?: "merged-chapter-$index".also(usedIds::add)
            chapter.copy(chapterId = id)
        }
}

private fun SharedAudiobookChapter.remapChapter(
    sourceParts: List<SharedAudiobookPart>,
    targetParts: List<SharedAudiobookPart>,
): SharedAudiobookChapter? {
    val sourcePart = partId?.let { id -> sourceParts.firstOrNull { it.partId == id } }
        ?: sourceParts.getOrNull(
            sourceParts.indexOfLast { it.startOffsetMs <= startMs.coerceAtLeast(0L) }.coerceAtLeast(0),
        )
        ?: return null
    val target = targetParts.firstOrNull { it.partId == sourcePart.partId }
        ?: targetParts.firstOrNull { it.mergeAliases().any(sourcePart.mergeAliases()::contains) }
        ?: return null
    val delta = startMs - sourcePart.startOffsetMs
    return copy(
        startMs = (target.startOffsetMs + delta).coerceAtLeast(target.startOffsetMs),
        endMs = endMs?.let { chapterEnd ->
            target.startOffsetMs + (chapterEnd - sourcePart.startOffsetMs).coerceAtLeast(0L)
        },
        partId = target.partId,
    )
}

private fun syntheticPartChapters(parts: List<SharedAudiobookPart>): List<SharedAudiobookChapter> =
    parts.mapNotNull { it.toSyntheticChapter() }

private fun SharedAudiobookPart.toSyntheticChapter(): SharedAudiobookChapter = SharedAudiobookChapter(
    chapterId = "part-chapter-$partId",
    title = title.ifBlank { fileName },
    startMs = startOffsetMs,
    endMs = startOffsetMs + durationMs.coerceAtLeast(0L),
    partId = partId,
    source = SharedAudiobookChapterSource.PART,
)
