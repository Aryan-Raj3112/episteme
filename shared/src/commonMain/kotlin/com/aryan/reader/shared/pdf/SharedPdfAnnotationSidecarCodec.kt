package com.aryan.reader.shared.pdf

import com.aryan.reader.shared.HighlightStyle
import com.aryan.reader.shared.localFolderSyncSha256ShortHex
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

object SharedPdfAnnotationSidecarCodec {
    const val KEY_PDF_ANNOTATIONS = "pdfAnnotations"
    const val KEY_PDF_ANNOTATION_DELETIONS = "pdfAnnotationDeletions"
    const val KEY_LEGACY_INK = "ink"
    const val KEY_LEGACY_TEXT_BOXES = "textBoxes"
    const val KEY_LEGACY_HIGHLIGHTS = "highlights"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeAnnotationsElement(annotations: List<SharedPdfAnnotation>): JsonElement {
        return json.encodeToJsonElement(SharedPdfAnnotationStore.serializer(), SharedPdfAnnotationStore(annotations = annotations))
    }

    fun decodeAnnotationsElement(element: JsonElement): List<SharedPdfAnnotation> {
        // Decodes straight from the element tree. Re-encoding the element to a string just to
        // run the typed decoder allocated multi-megabyte transient copies and OOMed on large
        // ink-heavy sidecars.
        val annotations = runCatching {
            json.decodeFromJsonElement(SharedPdfAnnotationStore.serializer(), element).annotations
        }.getOrElse {
            runCatching {
                json.decodeFromJsonElement(ListSerializer(SharedPdfAnnotation.serializer()), element)
            }.getOrDefault(emptyList())
        }
        return annotations.map { it.sanitizedSharedPdfTextAnnotation() }
    }

    fun annotationsFromData(data: JsonObject): List<SharedPdfAnnotation> {
        val deletedIds = annotationDeletionsFromData(data).keys
        data[KEY_PDF_ANNOTATIONS]?.let { return decodeAnnotationsElement(it).filterNot { annotation -> annotation.id in deletedIds } }

        data[KEY_LEGACY_INK]?.let { ink ->
            val decoded = decodeAnnotationsElement(ink)
            if (decoded.isNotEmpty() || ink.looksLikeSharedAnnotationStore()) {
                return decoded.filterNot { annotation -> annotation.id in deletedIds }
            }
        }

        return legacyAndroidAnnotationsFromData(data).filterNot { annotation -> annotation.id in deletedIds }
    }

    fun withCanonicalAnnotations(data: JsonObject): JsonObject {
        val deletions = annotationDeletionsFromData(data)
        if (data[KEY_PDF_ANNOTATIONS] != null) {
            // Canonical annotations are authoritative. When a delete exists, old readers and
            // the Android artifact files still consume the legacy mirrors, so repair those
            // mirrors instead of leaving deleted IDs behind in `ink`/`textBoxes`/`highlights`.
            if (deletions.isEmpty() || !data.hasLegacyAndroidAnnotationPayload()) return data
            return legacyAndroidDataFromAnnotations(annotationsFromData(data), data)
        }
        val annotations = annotationsFromData(data)
        if (annotations.isEmpty() && !data.hasLegacyAndroidAnnotationPayload() && deletions.isEmpty()) return data
        val canonical = JsonObject(data + (KEY_PDF_ANNOTATIONS to encodeAnnotationsElement(annotations)))
        return if (deletions.isEmpty()) canonical else legacyAndroidDataFromAnnotations(annotations, canonical)
    }

    fun canonicalizeDataJson(rawDataJson: String): String {
        val data = parseObjectOrNull(rawDataJson) ?: return rawDataJson
        return json.encodeToString(JsonElement.serializer(), withCanonicalAnnotations(data))
    }

    /**
     * Returns whether the payload explicitly represents annotation state.  An
     * empty canonical array and empty legacy arrays are meaningful state too:
     * they are different from a sidecar which predates annotation support.
     */
    fun hasExplicitAnnotationPayload(rawDataJson: String?): Boolean {
        val data = parseObjectOrNull(rawDataJson.orEmpty())?.sidecarDataObject() ?: return false
        return data[KEY_PDF_ANNOTATIONS] != null || data.hasLegacyAndroidAnnotationPayload()
    }

    /**
     * Returns whether an explicit clear has already been persisted.  Legacy
     * arrays are checked as well so a malformed canonical/legacy combination
     * cannot suppress a repair write and resurrect stale annotations in an
     * older Android reader.
     */
    fun hasExplicitEmptyAnnotationPayload(rawDataJson: String?): Boolean {
        val data = parseObjectOrNull(rawDataJson.orEmpty())?.sidecarDataObject() ?: return false
        val annotationsEmpty = runCatching { annotationsFromData(data).isEmpty() }.getOrDefault(false)
        if (!annotationsEmpty) return false

        if (data[KEY_PDF_ANNOTATIONS] != null) {
            return listOf(
                data[KEY_LEGACY_INK],
                data[KEY_LEGACY_TEXT_BOXES],
                data[KEY_LEGACY_HIGHLIGHTS]
            ).all { it == null || it.jsonArrayOrNull()?.isEmpty() == true }
        }
        return data.hasLegacyAndroidAnnotationPayload()
    }

    /**
     * Creates an explicit empty annotation snapshot from the last known
     * sidecar.  Every still-live annotation in that snapshot becomes a
     * deletion tombstone, so merging this clear with the previous remote
     * snapshot cannot reintroduce those annotations.  Unknown concurrent
     * additions are intentionally left untouched and are handled by the
     * normal conflict/merge semantics.
     */
    fun clearAllAnnotationsDataJson(
        previousDataJson: String?,
        deletedAt: Long
    ): String {
        val previousData = parseObjectOrNull(previousDataJson.orEmpty())
            ?.sidecarDataObject()
            ?: JsonObject(emptyMap())
        val deletionTimestamp = deletedAt.coerceAtLeast(1L)
        val deletions = annotationDeletionsFromData(previousData).toMutableMap()
        annotationsFromData(previousData).forEach { annotation ->
            deletions[annotation.id] = maxOf(
                deletions[annotation.id] ?: 0L,
                deletionTimestamp
            )
        }

        val cleared = previousData.toMutableMap().apply {
            this[KEY_PDF_ANNOTATIONS] = encodeAnnotationsElement(emptyList())
            if (deletions.isEmpty()) {
                remove(KEY_PDF_ANNOTATION_DELETIONS)
            } else {
                this[KEY_PDF_ANNOTATION_DELETIONS] = encodeAnnotationDeletionsElement(deletions)
            }
        }

        // Keep old Android readers in sync with the canonical clear.  In
        // particular, do not leave stale legacy arrays beside pdfAnnotations=[]
        // because old readers do not know which representation is authoritative.
        val legacyCompatible = legacyAndroidDataFromAnnotations(
            annotations = emptyList(),
            existingData = JsonObject(cleared)
        )
        return json.encodeToString(JsonElement.serializer(), legacyCompatible)
    }

    fun mergeAnnotationDataJson(
        localDataJson: String,
        remoteDataJson: String,
        preferRemoteOnConflict: Boolean
    ): String {
        val localData = parseObjectOrNull(localDataJson)?.sidecarDataObject() ?: JsonObject(emptyMap())
        val remoteData = parseObjectOrNull(remoteDataJson)?.sidecarDataObject() ?: JsonObject(emptyMap())
        val localCanonical = withCanonicalAnnotations(localData)
        val remoteCanonical = withCanonicalAnnotations(remoteData)
        val localAnnotations = annotationsFromData(localCanonical)
        val remoteAnnotations = annotationsFromData(remoteCanonical)
        val mergedDeletions = mergeAnnotationDeletions(
            annotationDeletionsFromData(localCanonical),
            annotationDeletionsFromData(remoteCanonical)
        )
        val mergedById = linkedMapOf<String, SharedPdfAnnotation>()
        val first = if (preferRemoteOnConflict) localAnnotations else remoteAnnotations
        val second = if (preferRemoteOnConflict) remoteAnnotations else localAnnotations
        first.forEach { annotation ->
            if (annotation.id !in mergedDeletions) mergedById[annotation.id] = annotation
        }
        second.forEach { annotation ->
            if (annotation.id !in mergedDeletions) mergedById[annotation.id] = annotation
        }
        val preferredBase = if (preferRemoteOnConflict) remoteCanonical else localCanonical
        val fallbackBase = if (preferRemoteOnConflict) localCanonical else remoteCanonical
        val base = (fallbackBase + preferredBase).toMutableMap()
        base[KEY_PDF_ANNOTATIONS] = encodeAnnotationsElement(mergedById.values.toList().sortedForSync())
        if (mergedDeletions.isNotEmpty()) {
            base[KEY_PDF_ANNOTATION_DELETIONS] = encodeAnnotationDeletionsElement(mergedDeletions)
        } else {
            base.remove(KEY_PDF_ANNOTATION_DELETIONS)
        }
        // Repair the legacy mirrors against the merged canonical snapshot. Merging without this
        // can keep a deleted annotation in `ink`/`textBoxes`/`highlights` even though the
        // tombstone removed it from `pdfAnnotations`, so the other device imports stale files.
        val merged = withCanonicalAnnotations(JsonObject(base))
        return json.encodeToString(JsonElement.serializer(), merged)
    }

    fun mergeAnnotationSnapshots(
        snapshots: List<SharedPdfAnnotationSidecarSnapshot>
    ): SharedPdfAnnotationSidecarSnapshot? {
        val ordered = snapshots.sortedWith(
            compareBy<SharedPdfAnnotationSidecarSnapshot> { it.timestamp }.thenBy { it.name }
        )
        val first = ordered.firstOrNull() ?: return null
        return ordered.drop(1).fold(first) { accumulated, next ->
            SharedPdfAnnotationSidecarSnapshot(
                name = next.name,
                timestamp = maxOf(accumulated.timestamp, next.timestamp),
                data = mergeAnnotationDataJson(
                    localDataJson = accumulated.data,
                    remoteDataJson = next.data,
                    preferRemoteOnConflict = true
                )
            )
        }
    }

    fun annotationCountFromDataJson(rawDataJson: String): Int {
        val data = parseObjectOrNull(rawDataJson)?.sidecarDataObject() ?: return 0
        return annotationsFromData(withCanonicalAnnotations(data)).size
    }

    fun annotationDeletionsFromData(data: JsonObject): Map<String, Long> {
        return data[KEY_PDF_ANNOTATION_DELETIONS].parseAnnotationDeletions()
    }

    fun annotationDeletionsFromJson(rawJson: String): Map<String, Long> {
        val element = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyMap()
        return when (element) {
            is JsonObject -> {
                val data = element.sidecarDataObject()
                annotationDeletionsFromData(data).ifEmpty { element.parseAnnotationDeletions() }
            }
            else -> element.parseAnnotationDeletions()
        }
    }

    fun annotationDeletionsJson(deletions: Map<String, Long>): String {
        return json.encodeToString(JsonElement.serializer(), encodeAnnotationDeletionsElement(deletions))
    }

    fun encodeAnnotationDeletionsElement(deletions: Map<String, Long>): JsonElement {
        return JsonArray(
            deletions
                .filterKeys { it.isNotBlank() }
                .toList()
                .sortedBy { (id, _) -> id }
                .map { (id, deletedAt) ->
                    JsonObject(
                        mapOf(
                            "id" to JsonPrimitive(id),
                            "deletedAt" to JsonPrimitive(deletedAt)
                        )
                    )
                }
        )
    }

    fun legacyAndroidDataFromAnnotations(
        annotations: List<SharedPdfAnnotation>,
        existingData: JsonObject = JsonObject(emptyMap())
    ): JsonObject {
        val next = existingData.toMutableMap()
        val replaceLegacyFromCanonical = existingData[KEY_PDF_ANNOTATIONS] != null
        if (annotations.isEmpty() && !replaceLegacyFromCanonical) return existingData

        if (replaceLegacyFromCanonical || !existingData[KEY_LEGACY_INK].isLegacyAndroidInkArray()) {
            next[KEY_LEGACY_INK] = annotations.toLegacyAndroidInkArray()
        }
        if (replaceLegacyFromCanonical || !existingData[KEY_LEGACY_TEXT_BOXES].isJsonArray()) {
            next[KEY_LEGACY_TEXT_BOXES] = annotations.toLegacyAndroidTextBoxArray()
        }
        if (replaceLegacyFromCanonical || !existingData[KEY_LEGACY_HIGHLIGHTS].isJsonArray()) {
            next[KEY_LEGACY_HIGHLIGHTS] = annotations.toLegacyAndroidHighlightArray()
        }
        return JsonObject(next)
    }

    fun legacyAndroidDataJsonFromCanonical(rawDataJson: String): String {
        val data = parseObjectOrNull(rawDataJson) ?: return rawDataJson
        // A deletion-only payload is meaningful even when it has no live annotations: peers
        // must receive explicit empty artifact arrays or their deleted copies survive import.
        val canonical = withCanonicalAnnotations(data)
        val annotations = annotationsFromData(canonical)
        if (annotations.isEmpty() && canonical[KEY_PDF_ANNOTATIONS] == null) return rawDataJson
        return json.encodeToString(
            JsonElement.serializer(),
            legacyAndroidDataFromAnnotations(annotations, canonical)
        )
    }

    private fun legacyAndroidAnnotationsFromData(data: JsonObject): List<SharedPdfAnnotation> {
        return buildList {
            addAll(data[KEY_LEGACY_INK].parseLegacyAndroidInk())
            addAll(data[KEY_LEGACY_TEXT_BOXES].parseLegacyAndroidTextBoxes())
            addAll(data[KEY_LEGACY_HIGHLIGHTS].parseLegacyAndroidHighlights())
        }.map { it.sanitizedSharedPdfTextAnnotation() }
    }

    private fun JsonElement?.parseLegacyAndroidInk(): List<SharedPdfAnnotation> {
        val array = this?.jsonArrayOrNull() ?: return emptyList()
        if (!this.isLegacyAndroidInkArray()) return emptyList()
        return array.mapNotNull { element ->
            val obj = element.jsonObjectOrNull() ?: return@mapNotNull null
            val points = obj.array("points")
                ?.mapNotNull { pointElement ->
                    val point = pointElement.jsonObjectOrNull() ?: return@mapNotNull null
                    PdfPagePoint(
                        x = point.float("x") ?: return@mapNotNull null,
                        y = point.float("y") ?: return@mapNotNull null,
                        timestamp = point.long("t") ?: point.long("timestamp") ?: 0L
                    )
                }
                .orEmpty()
            if (points.isEmpty()) return@mapNotNull null

            val tool = obj.string("inkType")
                ?: obj.string("type")
                ?: PdfInkTool.PEN.name
            SharedPdfAnnotation(
                id = obj.string("id") ?: stableAnnotationId("ink", element),
                pageIndex = obj.int("pageIndex") ?: return@mapNotNull null,
                kind = PdfAnnotationKind.INK,
                tool = tool.toPdfInkTool(),
                points = points,
                note = obj.string("note"),
                colorArgb = obj.int("color") ?: SharedPdfAnnotationDefaults.configFor(PdfInkTool.PEN).colorArgb,
                strokeWidth = obj.float("strokeWidth") ?: SharedPdfAnnotationDefaults.configFor(PdfInkTool.PEN).strokeWidth,
                createdAt = points.firstOrNull()?.timestamp ?: 0L
            )
        }
    }

    private fun JsonElement?.parseLegacyAndroidTextBoxes(): List<SharedPdfAnnotation> {
        val array = this?.jsonArrayOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.jsonObjectOrNull() ?: return@mapNotNull null
            val bounds = obj.objectValue("bounds")?.toPdfPageBoundsOrNull() ?: return@mapNotNull null
            val rawFontSize = obj.float("fontSize") ?: 16f
            val boxText = obj.string("text").orEmpty()
            SharedPdfAnnotation(
                id = obj.string("id") ?: stableAnnotationId("text", element),
                pageIndex = obj.int("pageIndex") ?: return@mapNotNull null,
                kind = PdfAnnotationKind.TEXT,
                tool = PdfInkTool.TEXT,
                bounds = bounds,
                text = boxText,
                colorArgb = obj.int("color") ?: 0xFF000000.toInt(),
                backgroundArgb = obj.int("backgroundColor") ?: 0x00000000,
                strokeWidth = SharedPdfAnnotationDefaults.configFor(PdfInkTool.TEXT).strokeWidth,
                fontSize = SharedPdfTextAnnotationDefaults.pageRelativeFontSizeToDisplay(rawFontSize),
                pageRelativeFontSize = SharedPdfTextAnnotationDefaults.legacyFontSizeToPageRelative(rawFontSize),
                isBold = obj.boolean("isBold") ?: false,
                isItalic = obj.boolean("isItalic") ?: false,
                isUnderline = obj.boolean("isUnderline") ?: false,
                isStrikeThrough = obj.boolean("isStrikeThrough") ?: false,
                fontPath = obj.string("fontPath"),
                fontName = obj.string("fontName"),
                paragraphs = sharedPdfTextBoxParagraphsFromJson(
                    obj["paragraphs"],
                    sharedPdfTextBoxParagraphCount(boxText),
                ),
                isLocked = obj.boolean("isLocked") ?: false,
            )
        }
    }

    private fun JsonElement?.parseLegacyAndroidHighlights(): List<SharedPdfAnnotation> {
        val array = this?.jsonArrayOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.jsonObjectOrNull() ?: return@mapNotNull null
            val boundsList = obj.array("bounds")
                ?.mapNotNull { it.jsonObjectOrNull()?.toPdfPageBoundsOrNull() }
                ?.filter { it.isNormalizedPageBounds() }
                .orEmpty()
            val rangeStart = obj.int("rangeStart")
            val rangeEnd = obj.int("rangeEnd")
            if (boundsList.isEmpty() && (rangeStart == null || rangeEnd == null)) return@mapNotNull null
            val inclusiveRangeEnd = if (rangeStart != null && rangeEnd != null) {
                (rangeEnd - 1).coerceAtLeast(rangeStart)
            } else {
                rangeEnd
            }

            val colorName = obj.string("color") ?: "YELLOW"
            SharedPdfAnnotation(
                id = obj.string("id") ?: stableAnnotationId("highlight", element),
                pageIndex = obj.int("pageIndex") ?: return@mapNotNull null,
                kind = PdfAnnotationKind.HIGHLIGHT,
                tool = PdfInkTool.HIGHLIGHTER,
                bounds = boundsList.firstOrNull(),
                boundsList = boundsList,
                text = obj.string("text").orEmpty(),
                note = obj.string("note"),
                comments = obj.array("comments").toSharedPdfAnnotationComments(),
                colorArgb = SharedPdfAndroidHighlightColors.argbForName(colorName),
                highlightStyle = HighlightStyle.fromId(obj.string("style")),
                rangeStartIndex = rangeStart,
                rangeEndIndex = inclusiveRangeEnd
            )
        }
    }

    private fun List<SharedPdfAnnotation>.toLegacyAndroidInkArray(): JsonArray {
        return JsonArray(
            filter { it.kind == PdfAnnotationKind.INK && it.points.isNotEmpty() }
                .map { annotation ->
                    JsonObject(
                        buildMap {
                            put("id", JsonPrimitive(annotation.id))
                            put("pageIndex", JsonPrimitive(annotation.pageIndex))
                            put("annotationType", JsonPrimitive("INK"))
                            put("inkType", JsonPrimitive(annotation.tool.name))
                            put("color", JsonPrimitive(annotation.colorArgb))
                            put("strokeWidth", JsonPrimitive(annotation.strokeWidth.toDouble()))
                            annotation.note?.takeIf { it.isNotBlank() }?.let { put("note", JsonPrimitive(it)) }
                            put(
                                "points",
                                JsonArray(
                                    annotation.points.map { point ->
                                        JsonObject(
                                            mapOf(
                                                "x" to JsonPrimitive(point.x.toDouble()),
                                                "y" to JsonPrimitive(point.y.toDouble()),
                                                "t" to JsonPrimitive(point.timestamp)
                                            )
                                        )
                                    }
                                )
                            )
                        }
                    )
                }
        )
    }

    private fun List<SharedPdfAnnotation>.toLegacyAndroidTextBoxArray(): JsonArray {
        return JsonArray(
            filter { it.kind == PdfAnnotationKind.TEXT && it.bounds != null }
                .map { annotation ->
                    val bounds = requireNotNull(annotation.bounds)
                    JsonObject(
                        buildMap {
                            put("id", JsonPrimitive(annotation.id))
                            put("pageIndex", JsonPrimitive(annotation.pageIndex))
                            put("text", JsonPrimitive(annotation.text))
                            put("color", JsonPrimitive(annotation.colorArgb))
                            put("backgroundColor", JsonPrimitive(annotation.backgroundArgb))
                            put("fontSize", JsonPrimitive(annotation.sharedPdfTextPageRelativeFontSize().toDouble()))
                            put("isBold", JsonPrimitive(annotation.isBold))
                            put("isItalic", JsonPrimitive(annotation.isItalic))
                            put("isUnderline", JsonPrimitive(annotation.isUnderline))
                            put("isStrikeThrough", JsonPrimitive(annotation.isStrikeThrough))
                            annotation.fontPath?.let { put("fontPath", JsonPrimitive(it)) }
                            annotation.fontName?.let { put("fontName", JsonPrimitive(it)) }
                            sharedPdfTextBoxParagraphsToJson(annotation.paragraphs)?.let { put("paragraphs", it) }
                            if (annotation.isLocked) put("isLocked", JsonPrimitive(true))
                            put("bounds", bounds.toJsonObject())
                        }
                    )
                }
        )
    }

    private fun List<SharedPdfAnnotation>.toLegacyAndroidHighlightArray(): JsonArray {
        return JsonArray(
            filter { it.kind == PdfAnnotationKind.HIGHLIGHT }
                .map { annotation ->
                    JsonObject(
                        buildMap {
                            put("id", JsonPrimitive(annotation.id))
                            put("pageIndex", JsonPrimitive(annotation.pageIndex))
                            put("color", JsonPrimitive(SharedPdfAndroidHighlightColors.nearestName(annotation.colorArgb)))
                            put("style", JsonPrimitive(annotation.highlightStyle.id))
                            put("text", JsonPrimitive(annotation.text))
                            val rangeStart = annotation.rangeStartIndex ?: 0
                            val rangeEnd = annotation.rangeEndIndex?.plus(1)?.coerceAtLeast(rangeStart) ?: rangeStart
                            put("rangeStart", JsonPrimitive(rangeStart))
                            put("rangeEnd", JsonPrimitive(rangeEnd))
                            annotation.note?.takeIf { it.isNotBlank() }?.let { put("note", JsonPrimitive(it)) }
                            annotation.comments.toJsonArrayOrNull()?.let { put("comments", it) }
                            put("bounds", JsonArray(emptyList()))
                        }
                    )
                }
        )
    }

    private fun parseObjectOrNull(raw: String): JsonObject? {
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    private fun List<SharedPdfAnnotation>.sortedForSync(): List<SharedPdfAnnotation> {
        return sortedWith(
            compareBy<SharedPdfAnnotation> { it.pageIndex }
                .thenBy { it.createdAt.takeIf { timestamp -> timestamp > 0L } ?: Long.MAX_VALUE }
                .thenBy { it.id }
        )
    }

    private fun mergeAnnotationDeletions(
        local: Map<String, Long>,
        remote: Map<String, Long>
    ): Map<String, Long> {
        if (local.isEmpty()) return remote
        if (remote.isEmpty()) return local
        return buildMap {
            (local.keys + remote.keys).forEach { id ->
                put(id, maxOf(local[id] ?: 0L, remote[id] ?: 0L))
            }
        }
    }

    private fun JsonElement?.parseAnnotationDeletions(): Map<String, Long> {
        val element = this ?: return emptyMap()
        val array = element.jsonArrayOrNull()
            ?: element.jsonObjectOrNull()?.array(KEY_PDF_ANNOTATION_DELETIONS)
            ?: return emptyMap()
        return buildMap {
            array.forEach { item ->
                val primitiveId = item.jsonPrimitiveOrNull()?.contentOrNull
                val obj = item.jsonObjectOrNull()
                val id = primitiveId?.takeIf { it.isNotBlank() } ?: obj?.string("id")
                if (id.isNullOrBlank()) return@forEach
                val deletedAt = obj?.long("deletedAt")
                    ?: obj?.long("timestamp")
                    ?: obj?.long("ts")
                    ?: 0L
                put(id, maxOf(this[id] ?: 0L, deletedAt))
            }
        }
    }

    private fun stableAnnotationId(prefix: String, element: JsonElement): String {
        return "${prefix}_${localFolderSyncSha256ShortHex(json.encodeToString(JsonElement.serializer(), element))}"
    }

    private fun JsonElement.looksLikeSharedAnnotationStore(): Boolean {
        val obj = jsonObjectOrNull()
        if (obj?.array("annotations") != null) return true
        val array = jsonArrayOrNull() ?: return false
        val first = array.firstOrNull()?.jsonObjectOrNull() ?: return false
        return first["kind"] != null && first["colorArgb"] != null
    }

    private fun JsonElement?.isLegacyAndroidInkArray(): Boolean {
        val array = this?.jsonArrayOrNull() ?: return false
        if (array.isEmpty()) return true
        return array.all { element ->
            val obj = element.jsonObjectOrNull() ?: return@all false
            obj["kind"] == null &&
                obj["points"] != null &&
                (obj["annotationType"] != null || obj["inkType"] != null || obj["type"] != null)
        }
    }

    private fun JsonElement?.isJsonArray(): Boolean = this?.jsonArrayOrNull() != null

    private fun JsonObject.hasLegacyAndroidAnnotationPayload(): Boolean {
        return this[KEY_LEGACY_INK] != null ||
            this[KEY_LEGACY_TEXT_BOXES] != null ||
            this[KEY_LEGACY_HIGHLIGHTS] != null
    }

    private fun JsonObject.sidecarDataObject(): JsonObject {
        return this["data"]?.jsonObjectOrNull() ?: this
    }

    private fun JsonElement.jsonArrayOrNull(): JsonArray? {
        if (this is JsonNull) return null
        return runCatching { jsonArray }.getOrNull()
    }

    private fun JsonElement.jsonObjectOrNull(): JsonObject? {
        if (this is JsonNull) return null
        return runCatching { jsonObject }.getOrNull()
    }

    private fun JsonElement.jsonPrimitiveOrNull(): JsonPrimitive? {
        if (this is JsonNull) return null
        return runCatching { jsonPrimitive }.getOrNull()
    }

    private fun JsonObject.array(name: String): JsonArray? = this[name]?.jsonArrayOrNull()

    private fun JsonObject.objectValue(name: String): JsonObject? = this[name]?.jsonObjectOrNull()

    private fun JsonArray?.toSharedPdfAnnotationComments(): List<SharedPdfAnnotationComment> {
        return this?.mapNotNull { element ->
            val obj = element.jsonObjectOrNull() ?: return@mapNotNull null
            val contents = obj.string("contents")
                ?: obj.string("text")
                ?: obj.string("comment")
                ?: return@mapNotNull null
            SharedPdfAnnotationComment(
                id = obj.string("id") ?: stableAnnotationId("comment", element),
                parentId = obj.string("parentId") ?: obj.string("inReplyTo"),
                author = obj.string("author").orEmpty(),
                contents = contents,
                createdAt = obj.long("createdAt") ?: obj.long("created") ?: 0L,
                modifiedAt = obj.long("modifiedAt")
                    ?: obj.long("modified")
                    ?: obj.long("createdAt")
                    ?: obj.long("created")
                    ?: 0L
            )
        }.orEmpty()
    }

    private fun List<SharedPdfAnnotationComment>.toJsonArrayOrNull(): JsonArray? {
        val comments = mapNotNull { comment ->
            val contents = comment.contents.trim()
            if (contents.isBlank()) return@mapNotNull null
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(comment.id))
                    comment.parentId?.takeIf { it.isNotBlank() }?.let { put("parentId", JsonPrimitive(it)) }
                    comment.author.takeIf { it.isNotBlank() }?.let { put("author", JsonPrimitive(it)) }
                    put("contents", JsonPrimitive(contents))
                    if (comment.createdAt > 0L) put("createdAt", JsonPrimitive(comment.createdAt))
                    val modifiedAt = comment.modifiedAt.takeIf { it > 0L } ?: comment.createdAt
                    if (modifiedAt > 0L) put("modifiedAt", JsonPrimitive(modifiedAt))
                }
            )
        }
        return JsonArray(comments).takeIf { comments.isNotEmpty() }
    }

    private fun JsonObject.string(name: String): String? {
        return runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.int(name: String): Int? {
        return runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull }.getOrNull()
    }

    private fun JsonObject.long(name: String): Long? {
        return runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.longOrNull }.getOrNull()
    }

    private fun JsonObject.float(name: String): Float? {
        return runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.doubleOrNull?.toFloat() }.getOrNull()
    }

    private fun JsonObject.boolean(name: String): Boolean? {
        return runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.booleanOrNull }.getOrNull()
    }

    private fun JsonObject.toPdfPageBoundsOrNull(): PdfPageBounds? {
        val left = float("left") ?: return null
        val top = float("top") ?: return null
        val right = float("right") ?: return null
        val bottom = float("bottom") ?: return null
        return PdfPageBounds(
            left = minOf(left, right),
            top = minOf(top, bottom),
            right = maxOf(left, right),
            bottom = maxOf(top, bottom)
        ).sanitizedForSharedPdf(allowEmpty = true)
    }

    private fun PdfPageBounds.toJsonObject(): JsonObject {
        return JsonObject(
            mapOf(
                "left" to JsonPrimitive(left.toDouble()),
                "top" to JsonPrimitive(top.toDouble()),
                "right" to JsonPrimitive(right.toDouble()),
                "bottom" to JsonPrimitive(bottom.toDouble())
            )
        )
    }

    private fun PdfPageBounds.isNormalizedPageBounds(): Boolean {
        return left in 0f..1f &&
            top in 0f..1f &&
            right in 0f..1f &&
            bottom in 0f..1f &&
            right >= left &&
            bottom >= top
    }

    private fun String.toPdfInkTool(): PdfInkTool {
        return runCatching { PdfInkTool.valueOf(this) }.getOrDefault(PdfInkTool.PEN)
    }

}

data class SharedPdfAnnotationSidecarSnapshot(
    val name: String,
    val timestamp: Long,
    val data: String
)
