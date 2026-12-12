package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.currentTimestamp
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Looking at the screen and pressing things on it.
 *
 * These ops exist so an agent can find a bug the way a person does — go to a screen, read
 * what it says, tap the switch, look again — without guessing pixel coordinates that mean
 * nothing after the next layout change. Every one of them refuses on a host with no screen
 * rather than pretending, and `ui.tree` is the read that makes the rest need no coordinates.
 */
object AgentUiCommands {

    /** A screen exists on the phone and on iOS; a desktop host publishes its own surface. */
    private val ScreenPlatforms = setOf(ReaderPlatform.ANDROID, ReaderPlatform.IOS)

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "ui.tree",
            summary = "The screen as data: nodes with their labels, roles, values, and state.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.tree"),
            args = listOf(
                AgentArg(
                    name = "compact",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Drop nodes that neither say nor do anything. On by default.",
                ),
                AgentArg(
                    name = "maxNodes",
                    kind = AgentValueKind.INT,
                    summary = "Upper bound on returned nodes.",
                    minimum = 1.0,
                    maximum = 2000.0,
                ),
                AgentArg(
                    name = "role",
                    kind = AgentValueKind.STRING,
                    summary = "Only nodes with this role, e.g. button or text field.",
                ),
                AgentArg(
                    name = "label",
                    kind = AgentValueKind.STRING,
                    summary = "Only nodes whose label or text matches this.",
                ),
            ),
        ) { context, args ->
            val tree = context.requireUi("ui.tree").capture()
            val wanted = AgentUiTarget(
                label = args.string("label"),
                role = args.string("role"),
            )
            val narrowed = if (wanted.isEmpty) tree else tree.copy(nodes = tree.find(wanted))
            val visible = if (args.boolean("compact", true)) narrowed.compact(args.int("maxNodes", 300)) else narrowed
            AgentOutcome(treeJson(visible, total = narrowed.nodes.size))
        },

        AgentCommandSpec(
            id = "ui.tap",
            summary = "Tap a node, addressed by label, text, role, or id — never by coordinate.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.tap"),
            args = targetArgs() + listOf(
                AgentArg(
                    name = "dryRun",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Report what would be tapped without tapping it.",
                ),
            ),
        ) { context, args ->
            val tree = context.requireUi("ui.tap").capture()
            val target = args.target()
            val matches = tree.find(target)
            val named = matches.getOrNull(target.index.coerceAtLeast(0))
                ?: throw missing(target, tree)
            // A switch usually sits inside the row that owns its click, so climb to it.
            val node = tree.nearestClickable(named)
                ?: throw AgentFailure(
                    code = AgentErrorCode.InvalidArgument,
                    message = "${describe(named)} is on screen but neither it nor anything " +
                        "around it takes taps.",
                    field = "label",
                )
            val dryRun = args.boolean("dryRun", false)
            if (!dryRun) {
                val tapped = context.requireUi("ui.tap").tap(node)
                if (!tapped) {
                    throw AgentFailure(
                        code = AgentErrorCode.Internal,
                        message = "${describe(node)} stopped taking taps before the tap landed; it may have gone away.",
                        field = "label",
                    )
                }
            }
            AgentOutcome(
                buildJsonObject {
                    put("tapped", node.toJson())
                    if (node.id != named.id) {
                        put("named", named.toJson())
                        put("note", "${describe(named)} has no click of its own; tapped ${describe(node)}.")
                    }
                    put("matched", matches.size)
                    if (matches.size > 1) {
                        put(
                            "note",
                            "${matches.size} nodes matched; index ${target.index} was used. " +
                                "Use ui.tree to see the others.",
                        )
                    }
                },
            )
        },

        AgentCommandSpec(
            id = "ui.scroll",
            summary = "Scroll the node that holds the content, forwards or backwards.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.scroll"),
            args = targetArgs() + listOf(
                AgentArg(
                    name = "direction",
                    kind = AgentValueKind.ENUM,
                    summary = "Which way to move through the content.",
                    values = listOf("forward", "backward"),
                ),
            ),
        ) { context, args ->
            val surface = context.requireUi("ui.scroll")
            val tree = surface.capture()
            val target = args.target(allowEmpty = true)
            val node = if (target.isEmpty) {
                tree.nodes.lastOrNull { it.scrollable } ?: firstScrollable(tree)
            } else {
                tree.locate(target) ?: throw missing(target, tree)
            }
            val forward = args.string("direction") != "backward"
            if (!surface.scroll(node, forward)) {
                throw AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = "${describe(node)} did not scroll; it may already be at the end.",
                    field = "direction",
                )
            }
            AgentOutcome(buildJsonObject { put("scrolled", node.toJson()) })
        },

        AgentCommandSpec(
            id = "ui.setText",
            summary = "Type into a text field, replacing whatever it held.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.setText"),
            args = targetArgs() + listOf(
                AgentArg(
                    name = "value",
                    kind = AgentValueKind.STRING,
                    summary = "The text to put in the field.",
                    required = true,
                    nullable = true,
                ),
            ),
        ) { context, args ->
            val surface = context.requireUi("ui.setText")
            val tree = surface.capture()
            val target = args.target()
            val node = tree.locate(target)
                ?: throw missing(target, tree)
            if (!node.editable) {
                throw AgentFailure(
                    code = AgentErrorCode.InvalidArgument,
                    message = "${describe(node)} is on screen but is not a text field.",
                    field = "label",
                )
            }
            val text = args.string("value").orEmpty()
            if (!surface.setText(node, text)) {
                throw AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = "${describe(node)} did not take the text.",
                    field = "text",
                )
            }
            AgentOutcome(
                buildJsonObject {
                    put("set", text)
                    put("on", node.toJson())
                },
            )
        },

        AgentCommandSpec(
            id = "ui.back",
            summary = "The system back gesture, for sheets and screens that have no back button.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.back"),
        ) { context, _ ->
            val done = context.requireUi("ui.back").back()
            if (!done) {
                throw AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = "Back did nothing; this is already the first screen.",
                )
            }
            AgentOutcome(buildJsonObject { put("back", true) })
        },

        AgentCommandSpec(
            id = "ui.wait",
            summary = "Wait for a node to appear or disappear, instead of sleeping and hoping.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.wait"),
            args = targetArgs() + listOf(
                AgentArg(
                    name = "for",
                    kind = AgentValueKind.ENUM,
                    summary = "Whether the node should show up or go away.",
                    values = listOf("present", "absent"),
                ),
                AgentArg(
                    name = "timeoutMs",
                    kind = AgentValueKind.LONG,
                    summary = "How long to wait before giving up.",
                    minimum = 1.0,
                    maximum = 120_000.0,
                ),
                AgentArg(
                    name = "intervalMs",
                    kind = AgentValueKind.LONG,
                    summary = "How often to look. 120ms is a good default.",
                    minimum = 16.0,
                    maximum = 5000.0,
                ),
            ),
        ) { context, args ->
            val surface = context.requireUi("ui.wait")
            val target = args.target()
            val present = args.string("for") != "absent"
            val timeout = args.long("timeoutMs", 5000L).coerceIn(1L, 120_000L)
            val interval = args.long("intervalMs", 120L).coerceIn(16L, 5000L)
            val (tree, waited) = await(
                surface = surface,
                target = target,
                present = present,
                timeoutMillis = timeout,
                intervalMillis = interval,
            )
            AgentOutcome(
                buildJsonObject {
                    put("satisfied", true)
                    put("waitedMs", waited)
                    put("tree", treeJson(tree.compact()))
                },
            )
        },

        AgentCommandSpec(
            id = "ui.screenshot",
            summary = "A PNG of the screen, for what a tree cannot describe.",
            domain = "ui",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = ScreenPlatforms,
            available = uiGate("ui.screenshot"),
            args = listOf(
                AgentArg(
                    name = "scale",
                    kind = AgentValueKind.FLOAT,
                    summary = "Fraction of the screen's size; 0.5 keeps the payload small.",
                    minimum = 0.05,
                    maximum = 1.0,
                ),
            ),
        ) { context, args ->
            val shot = context.requireUi("ui.screenshot").screenshot(args.float("scale", 0.5f))
                ?: throw AgentFailure(
                    code = AgentErrorCode.UnsupportedOnPlatform,
                    message = "This host cannot capture the screen.",
                )
            AgentOutcome(
                buildJsonObject {
                    put("mimeType", "image/png")
                    put("width", shot.width)
                    put("height", shot.height)
                    put("bytes", shot.bytes)
                    put("base64", shot.base64)
                },
            )
        },
    )

    /**
     * Looks until the screen agrees or the clock runs out. Pulled out of the op so the loop
     * has one exit and one failure, which is also what keeps the compiler happy: a labeled
     * return inside a much larger lambda is where overload resolution goes to die.
     */
    private suspend fun await(
        surface: AgentUiSurface,
        target: AgentUiTarget,
        present: Boolean,
        timeoutMillis: Long,
        intervalMillis: Long,
    ): Pair<AgentUiTree, Long> {
        val startedAt = currentTimestamp()
        val deadline = startedAt + timeoutMillis
        var last = surface.capture()
        while (true) {
            val found = if (target.isEmpty) last.nodes.isNotEmpty() else last.find(target).isNotEmpty()
            if (found == present) return last to (currentTimestamp() - startedAt)
            if (currentTimestamp() >= deadline) {
                throw AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = if (present) {
                        "${if (target.isEmpty) "nothing" else target.describe()} never appeared " +
                            "within ${timeoutMillis}ms. The screen shows: ${labels(last)}"
                    } else {
                        "${if (target.isEmpty) "nothing" else target.describe()} never went away " +
                            "within ${timeoutMillis}ms."
                    },
                    field = "for",
                )
            }
            delay(intervalMillis)
            last = surface.capture()
        }
    }

    private fun uiGate(op: String): suspend (AgentContext) -> Unit = { context ->
        context.requireUi(op)
    }

    /**
     * The ways to name a node. None is required on its own — a node can be named by what it
     * says, by its text, by its kind, or by the id `ui.tree` gave it — but an op that acts on
     * a node needs one, which [AgentArguments.target] enforces with a message that lists them.
     */
    private fun targetArgs(): List<AgentArg> = listOf(
        AgentArg(
            name = "label",
            kind = AgentValueKind.STRING,
            summary = "What the node says, as a screen reader would read it.",
        ),
        AgentArg(
            name = "text",
            kind = AgentValueKind.STRING,
            summary = "The node's own text, when it differs from its label.",
        ),
        AgentArg(
            name = "role",
            kind = AgentValueKind.STRING,
            summary = "button, text field, switch, tab, ... narrows by kind.",
        ),
        AgentArg(
            name = "id",
            kind = AgentValueKind.STRING,
            summary = "The id from ui.tree, for a node whose words change.",
        ),
        AgentArg(
            name = "index",
            kind = AgentValueKind.INT,
            summary = "Which match to act on when several exist. 0 is the first.",
            minimum = 0.0,
            maximum = 1000.0,
        ),
    )

    /** [allowEmpty] is for the ops that act on the screen itself when nothing is named. */
    private fun AgentArguments.target(allowEmpty: Boolean = false): AgentUiTarget {
        val target = AgentUiTarget(
            id = string("id"),
            label = string("label"),
            text = string("text"),
            role = string("role"),
            index = int("index", 0).coerceAtLeast(0),
        )
        if (!allowEmpty &&
            target.label == null && target.text == null && target.id == null && target.role == null
        ) {
            throw AgentFailure.invalidArgument(
                field = "label",
                expected = "what the node says, or its id, text, or role",
            )
        }
        return target
    }

    private fun missing(target: AgentUiTarget, tree: AgentUiTree): AgentFailure = AgentFailure(
        code = AgentErrorCode.NotFound,
        message = "No node matched ${target.describe()}." +
            (if (target.index > 0) " There were not that many matches." else "") +
            " On screen: ${labels(tree)}",
        field = if (target.label != null) "label" else "id",
    )

    /** The nearest thing a person could act on, so a scroll need not name a container. */
    private fun firstScrollable(tree: AgentUiTree): AgentUiNode =
        tree.nodes.firstOrNull { it.scrollable }
            ?: throw AgentFailure(
                code = AgentErrorCode.NotFound,
                message = "This screen has nothing to scroll.",
            )

    private fun labels(tree: AgentUiTree?): String {
        val names = tree?.nodes.orEmpty().mapNotNull { it.spoken }.filter { it.isNotBlank() }.distinct()
        if (names.isEmpty()) return "no labelled nodes"
        val shown = names.take(12).joinToString("; ")
        return if (names.size > 12) "$shown; … ${names.size - 12} more" else shown
    }

    private fun describe(node: AgentUiNode): String =
        node.spoken?.let { "\"$it\"" } ?: "the ${node.role ?: "node"} ${node.id}"
}

/** The screen a host is showing, in the shape every agent tool reads it as. */
internal fun treeJson(tree: AgentUiTree, total: Int = tree.nodes.size) = buildJsonObject {
    put("width", tree.width)
    put("height", tree.height)
    put("capturedAt", tree.capturedAtMillis)
    put("count", tree.nodes.size)
    if (total != tree.nodes.size) put("total", total)
    put("nodes", JsonArray(tree.nodes.map { it.toJson() }))
}
