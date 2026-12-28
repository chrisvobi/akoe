package io.github.chrisvobi.akoe.driver

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val CALLBACK_GRACE_MS = 3_000L

// Why: Compose hands out its semantics node id as accessibility extra data under this key (Compose 1.7+).
private const val COMPOSE_ID_KEY = "androidx.compose.ui.semantics.id"

private val EVENT_TYPES = mapOf(
    AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED to "a11y-focused",
    AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED to "a11y-focus-cleared",
    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED to "window-state-changed",
    AccessibilityEvent.TYPE_WINDOWS_CHANGED to "windows-changed",
    AccessibilityEvent.TYPE_VIEW_SCROLLED to "scrolled",
    AccessibilityEvent.TYPE_VIEW_CLICKED to "clicked",
)

private val EVENTS_WITH_NODE = setOf(
    AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
    AccessibilityEvent.TYPE_VIEW_CLICKED,
)

internal class DriverService :
    AccessibilityService(),
    Device {

    private val callbackThread = HandlerThread("akoe-gestures").apply { start() }
    private val callbacks = Handler(callbackThread.looper)

    override val screenWidth get() = resources.displayMetrics.widthPixels
    override val screenHeight get() = resources.displayMetrics.heightPixels

    override fun onServiceConnected() {
        Driver.device = this
        Driver.journal.record("driver-connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (Driver.device === this) Driver.device = null
        // Why: the bound service keeps the process alive, so a run that dies before REVOKE would stay authorized.
        Driver.allowlist.clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (Driver.device === this) Driver.device = null
        callbackThread.quitSafely()
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val type = EVENT_TYPES[event.eventType] ?: return
        val fields = mutableMapOf<String, Any?>(
            "packageName" to event.packageName?.toString(),
            "windowId" to event.windowId,
        )
        if (event.eventType in EVENTS_WITH_NODE) event.source?.let { fields["node"] = snapshot(it) }
        Driver.journal.record(type, fields)
    }

    override fun dispatch(strokes: List<Stroke>): String {
        val gesture = GestureDescription.Builder().apply {
            for (stroke in strokes) {
                val path = Path().apply {
                    moveTo(stroke.startX, stroke.startY)
                    if (stroke.endX != stroke.startX || stroke.endY != stroke.startY) lineTo(stroke.endX, stroke.endY)
                }
                addStroke(GestureDescription.StrokeDescription(path, stroke.startMs, stroke.durationMs))
            }
        }.build()
        val outcome = AtomicReference("timeout")
        val done = CountDownLatch(1)
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                outcome.set("completed")
                done.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription) {
                outcome.set("cancelled")
                done.countDown()
            }
        }
        if (!dispatchGesture(gesture, callback, callbacks)) return "rejected"
        done.await(strokes.maxOf { it.startMs + it.durationMs } + CALLBACK_GRACE_MS, TimeUnit.MILLISECONDS)
        return outcome.get()
    }

    override fun focused(): Map<String, Any?>? = findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.let {
        val keyboard = windows.any { w -> w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD && w.id == it.windowId }
        snapshot(it) +
            ("isCompose" to (COMPOSE_ID_KEY in it.availableExtraData)) +
            ("composeId" to composeId(it)) +
            ("isKeyboard" to keyboard) +
            ("isClickable" to it.actionList.any { a -> a.id == AccessibilityNodeInfo.ACTION_CLICK })
    }

    override fun canScroll(up: Boolean): Boolean {
        // Why: a list that scrolls without an event leaves its old actions in the cache; refresh() reads them again.
        val root = findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.window?.root ?: return false
        val scroll = if (up) ACTION_SCROLL_UP else ACTION_SCROLL_DOWN
        return find(root) { it.isScrollable && it.refresh() && scroll in it.actionList } != null
    }

    override fun focusByTestTag(tag: String): TagFocus {
        val node = windows.firstNotNullOfOrNull { window ->
            window.root?.let { root -> find(root) { it.viewIdResourceName == tag } }
        }
            ?: return TagFocus.Missing
        // Why: Compose refuses focus for a node that has it; refresh() so a stale cached flag does not count.
        val focused = (node.refresh() && node.isAccessibilityFocused) ||
            node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        return if (focused) TagFocus.Focused(snapshot(node)) else TagFocus.Refused
    }

    private fun snapshot(node: AccessibilityNodeInfo): Map<String, Any?> {
        val bounds = Rect().also(node::getBoundsInScreen)
        return mapOf(
            "identity" to node.hashCode(),
            "viewId" to node.viewIdResourceName,
            "packageName" to node.packageName?.toString(),
            "className" to node.className?.toString(),
            "text" to node.text?.toString(),
            "contentDescription" to node.contentDescription?.toString(),
            "bounds" to listOf(bounds.left, bounds.top, bounds.right, bounds.bottom),
            "windowId" to node.windowId,
        )
    }

    private fun composeId(node: AccessibilityNodeInfo): Int? {
        if (COMPOSE_ID_KEY !in node.availableExtraData) return null
        node.refreshWithExtraData(COMPOSE_ID_KEY, Bundle())
        return node.extras.takeIf { it.containsKey(COMPOSE_ID_KEY) }?.getInt(COMPOSE_ID_KEY)
    }
}

private fun find(node: AccessibilityNodeInfo, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
    if (matches(node)) {
        node
    } else {
        (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let { find(it, matches) } }
    }
