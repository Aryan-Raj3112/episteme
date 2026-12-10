package com.aryan.reader.shared

/**
 * Input to the shared audiobook import planner.
 *
 * Platform code is responsible only for discovering files and reading their
 * metadata; every grouping and ordering decision is made here so Android and
 * iOS cannot drift apart.
 */
data class SharedAudiobookProbe(
    val sourceUri: String,
    val displayName: String,
    val folderPath: String = "",
    val rootFolderPath: String = "",
    val relativePath: String = "",
    val sizeBytes: Long = 0L,
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val composer: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long = 0L,
    val seriesName: String? = null,
    val seriesIndex: Float? = null,
    val publisher: String? = null,
    val publishedYear: Int? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val description: String? = null,
    val chapters: List<SharedAudiobookChapter> = emptyList(),
)

data class SharedAudiobookPlannedPart(
    val sourceUri: String,
    val displayName: String,
    val relativePath: String,
    val title: String,
    val format: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
)

data class SharedAudiobookPlannedBook(
    val bookId: String,
    val importKey: String,
    val title: String,
    val authors: List<String>,
    val narrators: List<String>,
    val album: String?,
    val seriesName: String?,
    val seriesIndex: Float?,
    val publisher: String?,
    val publishedYear: Int?,
    val language: String?,
    val genres: List<String>,
    val description: String?,
    val parts: List<SharedAudiobookPlannedPart>,
    val chapters: List<SharedAudiobookChapter>,
    val sourceFolderUri: String?,
    val sourceRelativePath: String?,
) {
    val durationMs: Long get() = parts.sumOf { it.durationMs.coerceAtLeast(0L) }
    val format: String get() = parts.firstOrNull()?.format ?: "AUDIOBOOK"
    val displayName: String get() = parts.firstOrNull()?.displayName ?: title
}

data class SharedAudiobookImportPlan(
    val books: List<SharedAudiobookPlannedBook>,
    val warnings: List<String> = emptyList(),
)

/** Materializes a planned aggregate for a platform store that persists the shared model directly. */
fun SharedAudiobookPlannedBook.toSharedAudiobook(
    addedAt: Long,
    coverPath: String? = null,
    positionMs: Long = 0L,
    playbackSpeed: Float = 1f,
): SharedAudiobook {
    val ordered = parts
    return SharedAudiobook(
        bookId = bookId,
        filePath = ordered.firstOrNull()?.let { it.sourceUri } ?: "",
        format = format,
        title = title,
        author = authors.firstOrNull(),
        album = album,
        narrator = narrators.firstOrNull(),
        durationMs = durationMs,
        positionMs = positionMs.coerceAtLeast(0L),
        playbackSpeed = playbackSpeed,
        coverPath = coverPath,
        addedAt = addedAt,
        authors = authors,
        narrators = narrators,
        seriesName = seriesName,
        seriesIndex = seriesIndex,
        importKey = importKey,
        sourceFolderUri = sourceFolderUri,
        sourceRelativePath = sourceRelativePath,
        parts = ordered.mapIndexed { index, part ->
            SharedAudiobookPart(
                partId = "part-$index",
                filePath = part.sourceUri,
                fileName = part.displayName,
                title = part.title,
                durationMs = part.durationMs,
                startOffsetMs = ordered.take(index).sumOf { it.durationMs.coerceAtLeast(0L) },
                trackNumber = part.trackNumber,
                discNumber = part.discNumber,
                format = part.format,
                fileSize = part.sizeBytes,
                sourceUri = part.sourceUri,
            )
        },
        chapters = chapters,
    )
}

enum class SharedAudiobookGroupingMode {
    AUTO,
    SINGLE_BOOK,
    EACH_FOLDER,
    AUTHOR_FOLDERS,
    EACH_FILE,
}

enum class SharedAudiobookTagRoleConvention {
    /** Audiobookshelf convention: artist/album-artist = author, composer = narrator. */
    STANDARD,

    /** The convention used by the supplied German sample: artist = narrator, composer = author. */
    PERFORMER_FIRST,

    /** Only artist/album-artist is meaningful. */
    SINGLE_FIELD,
}

/**
 * Pure grouping/ordering/metadata projection. No file is copied and no state
 * is mutated, so the import preview can call this again whenever the user
 * changes a grouping mode or tag-role convention.
 */
fun planSharedAudiobookImport(
    probes: List<SharedAudiobookProbe>,
    mode: SharedAudiobookGroupingMode = SharedAudiobookGroupingMode.AUTO,
    roleConvention: SharedAudiobookTagRoleConvention = SharedAudiobookTagRoleConvention.STANDARD,
): SharedAudiobookImportPlan {
    val usable = probes.filter { it.displayName.isNotBlank() && it.sourceUri.isNotBlank() }
    if (usable.isEmpty()) return SharedAudiobookImportPlan(emptyList())

    val groups: List<List<SharedAudiobookProbe>> = when (mode) {
        SharedAudiobookGroupingMode.SINGLE_BOOK -> listOf(usable)
        SharedAudiobookGroupingMode.EACH_FILE -> usable.map { listOf(it) }
        SharedAudiobookGroupingMode.EACH_FOLDER,
        SharedAudiobookGroupingMode.AUTHOR_FOLDERS -> groupByBookFolder(usable)
        SharedAudiobookGroupingMode.AUTO -> autoGroups(usable)
    }

    val warnings = mutableListOf<String>()
    val books = groups.mapNotNull { group ->
        buildPlannedBook(group, roleConvention, warnings)
    }
    return SharedAudiobookImportPlan(
        books = books.sortedBy { it.title.lowercase() },
        warnings = warnings.distinct(),
    )
}

private fun autoGroups(probes: List<SharedAudiobookProbe>): List<List<SharedAudiobookProbe>> {
    if (probes.size <= 1) return listOf(probes)
    val albums = probes.map { normalizeMetadata(it.album) }.filter { it.isNotBlank() }.distinct()
    val albumArtists = probes.map { normalizeMetadata(it.albumArtist ?: it.artist) }
        .filter { it.isNotBlank() }.distinct()
    if (albums.size == 1 && albumArtists.size <= 1) return listOf(probes)

    val byFolder = groupByBookFolder(probes)
    if (byFolder.size > 1) return byFolder

    // A flat folder with a shared title prefix and track/part numbers is one
    // book. Without either signal, separate files are safer than a wrong merge.
    val hasOrdering = probes.all { it.trackNumber != null } ||
        probes.all { naturalPartNumber(it.displayName.substringBeforeLast('.')) != null }
    if (hasOrdering && commonTitlePrefix(probes) != null) return listOf(probes)
    return probes.map { listOf(it) }
}

private fun groupByBookFolder(probes: List<SharedAudiobookProbe>): List<List<SharedAudiobookProbe>> {
    val keyed = probes.groupBy { probe ->
        val folder = probe.folderPath.trim().ifBlank {
            probe.relativePath.substringBeforeLast('/', "").trim()
        }
        collapseDiscFolder(folder).ifBlank { "root" }
    }
    return keyed.values.toList()
}

private fun buildPlannedBook(
    group: List<SharedAudiobookProbe>,
    roleConvention: SharedAudiobookTagRoleConvention,
    warnings: MutableList<String>,
): SharedAudiobookPlannedBook? {
    val ordered = group.sortedWith(
        compareBy<SharedAudiobookProbe> { it.discNumber ?: Int.MAX_VALUE }
            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            .thenComparator { a, b -> compareNatural(a.displayName, b.displayName) }
    )
    if (ordered.isEmpty()) return null
    val first = ordered.first()
    val album = ordered.firstNotNullOfOrNull { it.album?.takeIf(String::isNotBlank) }
    val title = album
        ?: commonTitlePrefix(ordered)
        ?: first.title?.takeIf { it.isNotBlank() }
        ?: first.displayName.substringBeforeLast('.').ifBlank { first.displayName }

    val (authors, narrators) = resolveContributors(ordered, roleConvention)
    if (authors.isEmpty()) warnings += "No author tag found for ${title.ifBlank { first.displayName }}"
    if (narrators.isEmpty()) warnings += "No narrator tag found for ${title.ifBlank { first.displayName }}"

    var offset = 0L
    val parts = ordered.map { probe ->
        val duration = probe.durationMs.coerceAtLeast(0L)
        val part = SharedAudiobookPlannedPart(
            sourceUri = probe.sourceUri,
            displayName = probe.displayName,
            relativePath = probe.relativePath,
            title = partTitle(probe),
            format = probe.displayName.substringAfterLast('.', "").uppercase().ifBlank { "AUDIOBOOK" },
            durationMs = duration,
            sizeBytes = probe.sizeBytes.coerceAtLeast(0L),
            trackNumber = probe.trackNumber,
            discNumber = probe.discNumber,
        )
        offset += duration
        part
    }

    val chapters = buildChapters(ordered, parts)
    val parsedSeries = parseSeries(album ?: title)
    val seriesName = ordered.firstNotNullOfOrNull { it.seriesName?.takeIf(String::isNotBlank) }
        ?: parsedSeries?.first
    val seriesIndex = ordered.firstNotNullOfOrNull { it.seriesIndex } ?: parsedSeries?.second
    val importKey = buildImportKey(ordered, album, title, authors, narrators)
    return SharedAudiobookPlannedBook(
        bookId = stableSharedAudiobookId("ab", importKey),
        importKey = importKey,
        title = title,
        authors = authors,
        narrators = narrators,
        album = album,
        seriesName = seriesName,
        seriesIndex = seriesIndex,
        publisher = ordered.firstNotNullOfOrNull { it.publisher?.takeIf(String::isNotBlank) },
        publishedYear = ordered.firstNotNullOfOrNull { it.publishedYear },
        language = ordered.firstNotNullOfOrNull { it.language?.takeIf(String::isNotBlank) },
        genres = ordered.flatMap { it.genres }.distinct(),
        description = ordered.firstNotNullOfOrNull { it.description?.takeIf(String::isNotBlank) },
        parts = parts,
        chapters = chapters,
        sourceFolderUri = first.rootFolderPath.takeIf { it.isNotBlank() },
        sourceRelativePath = first.relativePath.takeIf { it.isNotBlank() },
    )
}

private fun resolveContributors(
    probes: List<SharedAudiobookProbe>,
    roleConvention: SharedAudiobookTagRoleConvention,
): Pair<List<String>, List<String>> {
    val artist = probes.firstNotNullOfOrNull { (it.albumArtist ?: it.artist)?.takeIf(String::isNotBlank) }
    val composer = probes.firstNotNullOfOrNull { it.composer?.takeIf(String::isNotBlank) }
    val authors: List<String>
    val narrators: List<String>
    when (roleConvention) {
        SharedAudiobookTagRoleConvention.STANDARD -> {
            authors = splitContributors(artist)
            narrators = splitContributors(composer)
        }
        SharedAudiobookTagRoleConvention.PERFORMER_FIRST -> {
            authors = splitContributors(composer)
            narrators = splitContributors(artist)
        }
        SharedAudiobookTagRoleConvention.SINGLE_FIELD -> {
            authors = splitContributors(artist)
            narrators = emptyList()
        }
    }
    return authors.distinct() to narrators.distinct()
}

private fun buildChapters(
    probes: List<SharedAudiobookProbe>,
    parts: List<SharedAudiobookPlannedPart>,
): List<SharedAudiobookChapter> {
    val embedded = mutableListOf<SharedAudiobookChapter>()
    var offset = 0L
    probes.forEachIndexed { index, probe ->
        probe.chapters.forEach { chapter ->
            embedded += chapter.copy(
                chapterId = chapter.chapterId.ifBlank { "ch-$index-${embedded.size}" },
                startMs = offset + chapter.startMs.coerceAtLeast(0L),
                endMs = chapter.endMs?.let { offset + it.coerceAtLeast(0L) },
                partId = "part-$index",
            )
        }
        offset += probe.durationMs.coerceAtLeast(0L)
    }
    if (embedded.isNotEmpty()) return embedded.sortedBy { it.startMs }
    if (parts.size <= 1) return emptyList()
    var start = 0L
    return parts.mapIndexed { index, part ->
        val end = start + part.durationMs
        SharedAudiobookChapter(
            chapterId = "part-$index",
            title = part.title,
            startMs = start,
            endMs = end,
            partId = "part-$index",
            source = SharedAudiobookChapterSource.PART,
        ).also { start = end }
    }
}

internal fun parseSeries(value: String?): Pair<String, Float?>? {
    val text = value?.trim().orEmpty()
    if (text.isBlank()) return null
    val regex = Regex(
        """(?i)^(.+?)\s*(?:[-–—:]\s*)?(?:band|book|vol\.?|volume)\s*(\d+(?:[.,]\d+)?)\b(.*)$"""
    )
    val match = regex.matchEntire(text) ?: return null
    val name = match.groupValues[1].trim().trimEnd('-', '–', '—', ':').trim()
    if (name.isBlank()) return null
    val index = match.groupValues[2].replace(',', '.').toFloatOrNull() ?: return null
    return name to index
}

private fun commonTitlePrefix(probes: List<SharedAudiobookProbe>): String? {
    if (probes.size <= 1) return probes.firstOrNull()?.title
    val bases = probes.map { (it.title ?: it.displayName.substringBeforeLast('.')).trim() }
    if (bases.any(String::isBlank)) return null
    var prefix = bases.first()
    for (base in bases.drop(1)) {
        while (prefix.isNotEmpty() && !base.startsWith(prefix, ignoreCase = true)) {
            prefix = prefix.dropLast(1)
        }
        if (prefix.length < 4) return null
    }
    val cleaned = prefix.trim().trimEnd('-', '–', '—', ':', '_', ' ').trim()
    return cleaned.takeIf { it.length >= 4 }
}

private fun partTitle(probe: SharedAudiobookProbe): String {
    val title = probe.title?.takeIf { it.isNotBlank() }
    if (title != null) return title
    val base = probe.displayName.substringBeforeLast('.').trim()
    return base.ifBlank { "Part" }
}

private fun buildImportKey(
    probes: List<SharedAudiobookProbe>,
    album: String?,
    title: String,
    authors: List<String>,
    narrators: List<String>,
): String {
    val tagged = probes.any { it.album != null || it.artist != null || it.composer != null || it.albumArtist != null }
    return if (tagged) {
        listOf(
            normalizeMetadata(album ?: title),
            normalizeMetadata(authors.firstOrNull().orEmpty()),
            normalizeMetadata(narrators.firstOrNull().orEmpty()),
        ).joinToString("|")
    } else {
        val folder = probes.firstOrNull()?.folderPath.orEmpty()
        listOf("folder", normalizeMetadata(folder), normalizeMetadata(probes.firstOrNull()?.relativePath.orEmpty()))
            .joinToString("|")
    }
}

private fun normalizeMetadata(value: String?): String = (value ?: "")
    .trim()
    .lowercase()
    .replace("ä", "ae")
    .replace("ö", "oe")
    .replace("ü", "ue")
    .replace("ß", "ss")
    .replace(Regex("""\s+"""), " ")

private fun collapseDiscFolder(path: String): String {
    val cleaned = path.trim().trimEnd('/')
    val parts = cleaned.split('/')
    if (parts.size <= 1) return cleaned
    val tail = parts.last()
    val isDisc = Regex("""(?i)^(cd|disc|disk)\s*\d+$""").matches(tail)
    return if (isDisc) parts.dropLast(1).joinToString("/") else cleaned
}

private fun splitContributors(value: String?): List<String> {
    val text = value?.trim().orEmpty()
    if (text.isBlank()) return emptyList()
    return text.split(Regex("""\s*[;&]\s*|\s+and\s+""", RegexOption.IGNORE_CASE))
        .map(String::trim)
        .filter(String::isNotBlank)
}

private fun naturalPartNumber(value: String): Int? {
    val match = Regex("""(?i)(?:part|teil|chapter|kapitel|track|disc|cd)\s*0*(\d{1,4})""")
        .find(value) ?: return null
    return match.groupValues[1].toIntOrNull()
}

/** Stable, dependency-free FNV-1a-derived identifier. */
internal fun stableSharedAudiobookId(prefix: String, value: String): String {
    var hash = 1125899906842597L
    for (char in value) {
        hash = 31L * hash + char.code
    }
    val positive = hash and Long.MAX_VALUE
    return prefix + "_" + positive.toString(16).padStart(16, '0')
}
