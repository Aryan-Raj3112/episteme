package com.aryan.reader.agent

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import com.aryan.reader.shared.agent.AgentUiBounds
import com.aryan.reader.shared.agent.AgentUiNode
import com.aryan.reader.shared.agent.AgentUiScreenshot
import com.aryan.reader.shared.agent.AgentUiSurface
import com.aryan.reader.shared.agent.AgentUiTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * The phone's screen, read from Compose's semantics tree and pressed through its actions.
 *
 * A Compose screen is one Android view whose contents exist only as semantics nodes, so the
 * semantics tree is the one honest description of what is showing — it is what a screen
 * reader reads. Pressing goes through the same place: `SemanticsActions.OnClick`,
 * `SetText`, and `ScrollBy` are the handlers Compose itself would run, so a tap here is the
 * tap a person's finger produces, minus the coordinate that would have gone stale.
 *
 * Everything runs on the main thread: the tree is UI state, and reading or mutating it
 * off-thread is exactly the kind of bug this surface exists to find.
 */
internal class AndroidAgentUi(
    private val screen: () -> Activity?,
) : AgentUiSurface {

    override suspend fun capture(): AgentUiTree = withContext(Dispatchers.Main.immediate) {
        captureNow()
    }

    override suspend fun tap(node: AgentUiNode): Boolean = withContext(Dispatchers.Main.immediate) {
        val semantics = resolve(node.id) ?: return@withContext false
        val onClick = semantics.config.getOrNull(SemanticsActions.OnClick)?.action
        if (onClick == null) {
            // The row around a control usually owns the click; the shared layer already
            // climbed to it, so a missing handler here means the screen changed.
            false
        } else {
            runCatching { onClick() }.getOrElse { error ->
                Timber.w(error, "Agent tap on %s threw", node.id)
                false
            }
        }
    }

    override suspend fun scroll(node: AgentUiNode, forward: Boolean): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val semantics = resolve(node.id) ?: return@withContext false
            val scrollBy = semantics.config.getOrNull(SemanticsActions.ScrollBy)?.action
                ?: return@withContext false
            // Half a viewport is one comfortable page, and the sign is which way content moves.
            val step = (semantics.size.height / 2f).coerceAtLeast(48f)
            runCatching { scrollBy(0f, if (forward) -step else step) }.getOrDefault(false)
        }

    override suspend fun setText(node: AgentUiNode, text: String): Boolean =
        withContext(Dispatchers.Main.immediate) {
            val semantics = resolve(node.id) ?: return@withContext false
            val setText = semantics.config.getOrNull(SemanticsActions.SetText)?.action
                ?: return@withContext false
            runCatching { setText(AnnotatedString(text)) }.getOrDefault(false)
        }

    override suspend fun back(): Boolean = withContext(Dispatchers.Main.immediate) {
        val host = screen() as? ComponentActivity ?: return@withContext false
        host.onBackPressedDispatcher.onBackPressed()
        true
    }

    override suspend fun screenshot(scale: Float): AgentUiScreenshot? =
        withContext(Dispatchers.Main.immediate) {
            val host = screen() ?: return@withContext null
            val window = host.window ?: return@withContext null
            val decor = window.decorView
            if (decor.width <= 0 || decor.height <= 0) return@withContext null
            val full = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            if (!copyWindow(window, full)) {
                // A window that will not hand over its pixels still deserves a best effort:
                // this draws the hierarchy and only misses hardware layers.
                decor.draw(Canvas(full))
            }
            val fraction = scale.coerceIn(0.05f, 1f)
            val targetWidth = max(1, (decor.width * fraction).toInt())
            val targetHeight = max(1, (decor.height * fraction).toInt())
            val scaled = if (targetWidth == decor.width && targetHeight == decor.height) {
                full
            } else {
                Bitmap.createScaledBitmap(full, targetWidth, targetHeight, true)
            }
            val bytes = ByteArrayOutputStream().use { stream ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.toByteArray()
            }
            if (scaled !== full) scaled.recycle()
            full.recycle()
            AgentUiScreenshot(
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                width = targetWidth,
                height = targetHeight,
                bytes = bytes.size,
            )
        }

    private suspend fun copyWindow(window: android.view.Window, into: Bitmap): Boolean =
        suspendCancellableCoroutine { continuation ->
            val callback = PixelCopy.OnPixelCopyFinishedListener { result ->
                if (continuation.isActive) continuation.resume(result == PixelCopy.SUCCESS)
            }
            runCatching {
                PixelCopy.request(window, into, callback, Handler(Looper.getMainLooper()))
            }.onFailure {
                if (continuation.isActive) continuation.resume(false)
            }
        }

    // ---------------------------------------------------------------- reading the tree

    private fun captureNow(): AgentUiTree {
        val host = screen() ?: return AgentUiTree(emptyList())
        val roots = rootsOf(host)
        if (roots.isEmpty()) return AgentUiTree(emptyList())
        val nodes = ArrayList<AgentUiNode>(64)
        roots.forEach { root -> collect(root, parentId = null, depth = 0, out = nodes) }
        val metrics = host.resources.displayMetrics
        return AgentUiTree(nodes = nodes, width = metrics.widthPixels, height = metrics.heightPixels)
    }

    /**
     * Every window the app has on screen, the activity's own last.
     *
     * A Compose sheet or dialog is a window of its own, so its contents are not under the
     * activity's decor view — and "what am I looking at" has to include the sheet that is
     * covering the app. The window list is a platform internal, so this is best effort: with
     * no list the activity's window is still read, which is the whole screen most of the time.
     */
    private fun rootsOf(host: Activity): List<View> {
        val activityWindow = host.window?.decorView
        val extra = runCatching { WindowRoots.all() }.getOrDefault(emptyList())
        return (extra + listOfNotNull(activityWindow))
            .filter { it.visibility == View.VISIBLE }
            .distinctBy { System.identityHashCode(it) }
    }

    private fun collect(view: View, parentId: String?, depth: Int, out: MutableList<AgentUiNode>) {
        if (out.size >= MaxNodes || depth > MaxDepth) return
        if (view.visibility != View.VISIBLE) return
        val owner = semanticsOwnerOf(view)
        if (owner != null) {
            // A Compose surface: its children are semantics nodes, not views.
            val root = runCatching { owner.rootSemanticsNode }.getOrNull()
            if (root != null) {
                collectSemantics(view, root, parentId, depth + 1, out)
                return
            }
        }
        if (view is ViewGroup) {
            val id = viewId(view)
            val node = viewNode(view, id, parentId)
            if (node != null) out += node
            for (index in 0 until view.childCount) {
                if (out.size >= MaxNodes) break
                collect(view.getChildAt(index), node?.id ?: parentId, depth + 1, out)
            }
        }
    }

    /** The merged tree is what a screen reader sees: a button and its text are one node. */
    private fun collectSemantics(
        view: View,
        node: SemanticsNode,
        parentId: String?,
        depth: Int,
        out: MutableList<AgentUiNode>,
    ) {
        if (out.size >= MaxNodes || depth > MaxDepth) return
        val converted = node.toAgentNode(view, parentId)
        if (converted != null) out += converted
        for (child in node.children) {
            if (out.size >= MaxNodes) break
            collectSemantics(view, child, converted?.id ?: parentId, depth + 1, out)
        }
    }

    private fun SemanticsNode.toAgentNode(view: View, parentId: String?): AgentUiNode? {
        val config = config
        val text = config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(" ") { it.text }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val description = config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val editable = config.getOrNull(SemanticsProperties.EditableText)
            ?.text
            ?.takeIf { config.contains(SemanticsActions.SetText) }
        val toggle = config.getOrNull(SemanticsProperties.ToggleableState)
        val role = roleOf(config.getOrNull(SemanticsProperties.Role), config, toggle)
        val clickable = config.contains(SemanticsActions.OnClick)
        val scrollable = config.contains(SemanticsActions.ScrollBy)
        val stateDescription = config.getOrNull(SemanticsProperties.StateDescription)?.trim()?.takeIf { it.isNotEmpty() }
        val interesting = description != null || text != null || editable != null ||
            clickable || scrollable || editable != null || toggle != null || role in NamedRoles
        if (!interesting) return null
        return AgentUiNode(
            id = semanticsId(view, id),
            parentId = parentId,
            role = role,
            // A control's words are its label even when Compose only set them as text.
            label = description ?: if (clickable) text else null,
            text = text.takeIf { editable == null },
            value = editable ?: stateDescription ?: toggle?.let(::toggleValue),
            checked = when (toggle) {
                ToggleableState.On -> true
                ToggleableState.Off -> false
                else -> null
            },
            selected = config.getOrNull(SemanticsProperties.Selected),
            enabled = !config.contains(SemanticsProperties.Disabled),
            clickable = clickable,
            editable = editable != null,
            scrollable = scrollable,
            bounds = boundsInWindow.toAgentBounds(),
        )
    }

    private fun viewNode(view: View, id: String, parentId: String?): AgentUiNode? {
        val description = view.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val text = (view as? android.widget.TextView)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        if (description == null && text == null && !view.isClickable) return null
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return AgentUiNode(
            id = id,
            parentId = parentId,
            role = view.javaClass.simpleName,
            label = description,
            text = text,
            value = null,
            checked = null,
            selected = null,
            enabled = view.isEnabled,
            clickable = view.isClickable,
            editable = view is android.widget.EditText,
            scrollable = false,
            bounds = AgentUiBounds(
                location[0],
                location[1],
                location[0] + view.width,
                location[1] + view.height,
            ),
        )
    }

    private fun roleOf(
        role: Role?,
        config: androidx.compose.ui.semantics.SemanticsConfiguration,
        toggle: ToggleableState?,
    ): String? = when (role) {
        Role.Button -> "button"
        Role.Checkbox -> "check box"
        Role.Switch -> "switch"
        Role.RadioButton -> "radio button"
        Role.Tab -> "tab"
        Role.DropdownList -> "drop-down"
        Role.Image -> "image"
        null -> when {
            toggle != null -> "switch"
            config.contains(SemanticsActions.SetText) -> "text field"
            config.contains(SemanticsActions.ScrollBy) -> "scroll view"
            else -> null
        }
        else -> null
    }

    private fun toggleValue(state: ToggleableState): String = when (state) {
        ToggleableState.On -> "on"
        ToggleableState.Off -> "off"
        ToggleableState.Indeterminate -> "indeterminate"
    }

    // ---------------------------------------------------------------- acting on the tree

    /** Re-reads the tree so an id from an older capture still finds its node, or nothing. */
    private fun resolve(id: String): SemanticsNode? {
        val host = screen() ?: return null
        rootsOf(host).forEach { root -> resolveIn(root, id)?.let { return it } }
        return null
    }

    private fun resolveIn(view: View, wanted: String): SemanticsNode? {
        if (view.visibility != View.VISIBLE) return null
        val owner = semanticsOwnerOf(view)
        if (owner != null) {
            val root = runCatching { owner.rootSemanticsNode }.getOrNull()
            if (root != null) return resolveSemantics(view, root, wanted)
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                resolveIn(view.getChildAt(index), wanted)?.let { return it }
            }
        }
        return null
    }

    private fun resolveSemantics(view: View, node: SemanticsNode, wanted: String): SemanticsNode? {
        if (semanticsId(view, node.id) == wanted) return node
        for (child in node.children) {
            resolveSemantics(view, child, wanted)?.let { return it }
        }
        return null
    }

    /**
     * The Compose view's semantics owner.
     *
     * `Owner` is internal to Compose and cannot be cast to, but the view still exposes the
     * owner through a public getter, and [SemanticsOwner] itself is public: this is the same
     * tree a screen reader walks, reached without a hidden platform API or an accessibility
     * service. Looked up once per view class.
     */
    private fun semanticsOwnerOf(view: View): SemanticsOwner? {
        val accessor = ownerAccessors.getOrPut(view.javaClass) {
            runCatching { view.javaClass.getMethod("getSemanticsOwner") }.getOrNull()
        } ?: return null
        return runCatching { accessor.invoke(view) as? SemanticsOwner }.getOrNull()
    }

    private val ownerAccessors = HashMap<Class<*>, java.lang.reflect.Method?>()

    /**
     * The windows currently attached to the window manager.
     *
     * Reflection because there is no public API for it. Kept in one object with a hard
     * failure boundary: a platform that refuses the lookup reads the activity window only.
     */
    private object WindowRoots {

        private val cache = HashMap<Activity, List<View>>()

        fun all(): List<View> {
            val global = Class.forName("android.view.WindowManagerGlobal")
            val instance = global.getMethod("getInstance").invoke(null)
            val field = global.getDeclaredField("mViews").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            return (field.get(instance) as? List<View>).orEmpty()
        }
    }

    private fun Rect.toAgentBounds(): AgentUiBounds = AgentUiBounds(
        left = left.toInt(),
        top = top.toInt(),
        right = right.toInt(),
        bottom = bottom.toInt(),
    )

    private fun viewId(view: View): String = "v:${identity(view)}"

    private fun semanticsId(view: View, semantics: Int): String = "s:${identity(view)}:$semantics"

    /** Identity, not hash: two equal views must not answer to one name. */
    private fun identity(view: View): Int = identities.getOrPut(view) { nextIdentity++ }

    private val identities = java.util.WeakHashMap<View, Int>()
    private var nextIdentity = 0

    private companion object {
        const val MaxNodes = 1200
        const val MaxDepth = 48

        /** Roles worth reporting even when the node has no words of its own. */
        val NamedRoles = setOf(
            "button",
            "switch",
            "check box",
            "radio button",
            "text field",
            "tab",
            "drop-down",
            "scroll view",
        )
    }
}
