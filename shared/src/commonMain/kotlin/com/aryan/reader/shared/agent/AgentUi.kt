package com.aryan.reader.shared.agent

import com.aryan.reader.shared.currentTimestamp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What a screen is showing, as data an agent can reason about.
 *
 * Taps by pixel are a guessing game: a coordinate means nothing after a layout shifts or a
 * device rotates, and a tap that lands on the wrong control reports nothing. A semantics
 * tree fixes the first half — nodes carry what they say and what they do — and addressing
 * them by name or label fixes the second, because a miss is an error naming the label that
 * was not there instead of a silent tap into the void.
 *
 * The platform supplies the tree and performs the primitive actions ([AgentUiSurface]); the
 * matching, the waiting, and the wording live here so every host answers the same way.
 */
data class AgentUiNode(
    /** Opaque but stable while the node stays on screen; the host resolves it when acting. */
    val id: String,
    val parentId: String? = null,
    /** "button", "text field", "switch", "text", "image", "list", "scroll view", ... */
    val role: String? = null,
    /** What a screen reader would say: the content description. */
    val label: String? = null,
    val text: String? = null,
    /** The current value of an editable or toggleable node. */
    val value: String? = null,
    val checked: Boolean? = null,
    val selected: Boolean? = null,
    val enabled: Boolean = true,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val bounds: AgentUiBounds? = null,
) {

    /** The words a person would use to name this node, when it has any. */
    val spoken: String? get() = label?.takeIf { it.isNotBlank() } ?: text?.takeIf { it.isNotBlank() }

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        parentId?.let { put("parent", it) }
        role?.let { put("role", it) }
        label?.takeIf { it.isNotBlank() }?.let { put("label", it) }
        text?.takeIf { it.isNotBlank() }?.let { put("text", it) }
        value?.let { put("value", it) }
        checked?.let { put("checked", it) }
        selected?.let { put("selected", it) }
        if (!enabled) put("enabled", false)
        if (clickable) put("clickable", true)
        if (editable) put("editable", true)
        if (scrollable) put("scrollable", true)
        bounds?.let { box ->
            put("bounds", buildJsonArray {
                add(JsonPrimitive(box.left))
                add(JsonPrimitive(box.top))
                add(JsonPrimitive(box.right))
                add(JsonPrimitive(box.bottom))
            })
        }
    }
}

data class AgentUiBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** One capture of one screen. */
data class AgentUiTree(
    val nodes: List<AgentUiNode>,
    val width: Int = 0,
    val height: Int = 0,
    val capturedAtMillis: Long = currentTimestamp(),
)

/**
 * How an agent names the node it means. Every field that is set must match, and [index]
 * picks among the survivors, so a list of identical rows is reachable without inventing a
 * coordinate.
 */
data class AgentUiTarget(
    val id: String? = null,
    val label: String? = null,
    val text: String? = null,
    val role: String? = null,
    val index: Int = 0,
) {

    val isEmpty: Boolean get() = id == null && label == null && text == null && role == null

    fun describe(): String = buildList {
        id?.let { add("id \"$it\"") }
        label?.let { add("label \"$it\"") }
        text?.let { add("text \"$it\"") }
        role?.let { add("role \"$it\"") }
        if (isNotEmpty() && index > 0) add("index $index")
    }.joinToString(", ").ifEmpty { "anything" }

    private fun isNotEmpty(): Boolean = !isEmpty
}

/**
 * Finds the nodes a target names.
 *
 * A word matches exactly when something on screen carries it exactly, and as a substring
 * only when nothing does. So "Delete" finds the Delete button rather than the "Delete all
 * downloads?" paragraph, and "delete" still finds it when the label differs in case.
 */
fun AgentUiTree.find(target: AgentUiTarget): List<AgentUiNode> {
    var candidates = nodes
    target.id?.let { wanted -> candidates = candidates.filter { it.id == wanted } }
    target.role?.let { wanted ->
        candidates = candidates.filter { it.role?.equals(wanted, ignoreCase = true) == true }
    }
    target.label?.let { wanted ->
        candidates = candidates.narrowBy(wanted) { node -> node.label }
    }
    target.text?.let { wanted ->
        candidates = candidates.narrowBy(wanted) { node -> node.text }
    }
    return candidates
}

/**
 * Exact match wins over substring, applied to the set of nodes still in play rather than
 * field by field: a label that reads "Save" beats a paragraph mentioning "saved changes"
 * even when the paragraph comes first in the tree.
 */
private fun List<AgentUiNode>.narrowBy(
    wanted: String,
    read: (AgentUiNode) -> String?,
): List<AgentUiNode> {
    val exact = filter { read(it)?.equals(wanted, ignoreCase = true) == true }
    if (exact.isNotEmpty()) return exact
    val trimmed = wanted.trim()
    return filter { read(it)?.contains(trimmed, ignoreCase = true) == true }
}

/**
 * The one node a target names, with [AgentUiTarget.index] applied. A miss is null, so the
 * caller can word the failure around what the screen actually shows.
 */
fun AgentUiTree.locate(target: AgentUiTarget): AgentUiNode? =
    find(target).getOrNull(target.index.coerceAtLeast(0))

/**
 * The node a tap should land on: the one named, or the row around it.
 *
 * A switch inside a settings row is often the row's own click target, and Compose reports the
 * switch as unchecked-but-not-clickable. Tapping the row is what a person does, so the search
 * walks up instead of refusing — and the result says it did.
 */
fun AgentUiTree.nearestClickable(node: AgentUiNode): AgentUiNode? {
    if (node.clickable) return node
    val byId = nodes.associateBy { it.id }
    var current = node.parentId?.let(byId::get)
    var guard = 0
    while (current != null && guard++ < 32) {
        if (current.clickable) return current
        current = current.parentId?.let(byId::get)
    }
    return null
}

/**
 * The nodes worth showing: the ones that say or do something, plus the ancestors that give
 * them a place in the tree. A Compose surface emits a box for every row of every layout, and
 * an agent reading forty anonymous boxes learns nothing.
 */
fun AgentUiTree.compact(maxNodes: Int = 300): AgentUiTree {
    if (nodes.isEmpty()) return this
    val byId = nodes.associateBy { it.id }
    val keep = HashSet<String>(nodes.size)
    fun keepWithAncestors(node: AgentUiNode) {
        var current: AgentUiNode? = node
        while (current != null && keep.add(current.id)) {
            current = current.parentId?.let(byId::get)
        }
    }
    nodes.filter { it.speaks() }.forEach(::keepWithAncestors)
    val kept = nodes.filter { it.id in keep }.take(maxNodes.coerceAtLeast(1))
    return copy(nodes = kept)
}

private fun AgentUiNode.speaks(): Boolean =
    !spoken.isNullOrBlank() ||
        !value.isNullOrBlank() ||
        role in SpeakingRoles ||
        clickable || editable || scrollable || checked != null

/** Roles that carry meaning even when the node has no words of its own. */
private val SpeakingRoles = setOf("button", "switch", "check box", "text field", "slider", "tab", "radio button")

/** The primitive actions a host performs; everything above this line is shared. */
interface AgentUiSurface {

    suspend fun capture(): AgentUiTree

    /** Clicks [node] as a person would have. False when the node no longer takes clicks. */
    suspend fun tap(node: AgentUiNode): Boolean

    suspend fun scroll(node: AgentUiNode, forward: Boolean): Boolean

    suspend fun setText(node: AgentUiNode, text: String): Boolean

    /** The system back gesture. */
    suspend fun back(): Boolean

    /** A PNG of the screen, already scaled down, for the bugs a tree cannot describe. */
    suspend fun screenshot(scale: Float): AgentUiScreenshot?
}

/**
 * A PNG of the screen. The host encodes it, so the shared layer needs no image codec, and
 * the wire stays JSON — which is what every agent tool already speaks.
 */
class AgentUiScreenshot(val base64: String, val width: Int, val height: Int, val bytes: Int)

/** The message every surface-less host gives, worded once. */
internal fun AgentContext.requireUi(op: String): AgentUiSurface = ui ?: throw AgentFailure(
    code = AgentErrorCode.UnsupportedOnPlatform,
    message = "\"$op\" needs a screen, and this host has none.",
)
