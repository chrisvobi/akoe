package io.github.chrisvobi.akoe.core

/** Typed access to the Akoe driver: TalkBack gestures, accessibility focus and the event journal. */
@InternalAkoeApi
interface DriverClient {
    /** The `seq` of the newest journal event; pass it to [events] to read only what happens next. */
    fun lastSeq(): Long

    /**
     * The next page of journal events after [afterSeq], oldest first; read again from [Events.lastSeq] for
     * more. Speech from apps other than TalkBack is dropped. Throws [AkoeEnvironmentError] if the journal
     * discarded events after [afterSeq] before they were read, if the driver restarted, or if it sent events
     * out of order.
     */
    fun events(afterSeq: Long): Events

    /** Swipes through the screen centre; TalkBack handles it as a user's navigation gesture. */
    fun swipe(direction: SwipeDirection, durationMs: Long): GestureResult

    /** Double-taps the screen centre; TalkBack activates the focused node. */
    fun doubleTap(): GestureResult

    /** The node that has accessibility focus in any window, or null. */
    fun focused(): FocusedNode?

    /**
     * Whether something in the window with accessibility focus can scroll [direction], e.g. up when a list is not at
     * its top. [direction] is [SwipeDirection.UP] or [SwipeDirection.DOWN].
     */
    fun canScroll(direction: SwipeDirection): Boolean

    /**
     * Moves accessibility focus straight to the node with this test tag. A node can refuse focus for a
     * moment after TalkBack starts. It bypasses TalkBack's traversal: use it to set up a scenario, never
     * as a reachability check.
     */
    fun focusByTestTag(tag: String): TagFocus
}

/** What [DriverClient.focusByTestTag] did. */
@InternalAkoeApi
sealed interface TagFocus {
    /** [node] has accessibility focus now, or had it already. */
    data class Focused(val node: FocusedNode) : TagFocus

    /** No node in any window has the tag. */
    data object Missing : TagFocus

    /** The node exists but did not take accessibility focus. */
    data object Refused : TagFocus
}

/**
 * The [events] after a cursor, and [lastSeq], the cursor to continue from. [lastSeq] also counts events
 * that were dropped, such as speech from other apps.
 */
@InternalAkoeApi
data class Events(val events: List<JournalEvent>, val lastSeq: Long)

// Why: the four directions explain themselves.
@Suppress("UndocumentedPublicClass", "UndocumentedPublicProperty")
@InternalAkoeApi
enum class SwipeDirection { RIGHT, LEFT, UP, DOWN }

/** How the system finished a gesture the driver dispatched. */
@InternalAkoeApi
enum class GestureOutcome {
    /** The whole gesture was performed. */
    COMPLETED,

    /** Something interrupted the gesture, e.g. another gesture started. */
    CANCELLED,

    /** The system refused to dispatch the gesture. */
    REJECTED,

    /** No result arrived within the gesture's duration plus 3 s. */
    TIMEOUT,
}

/** The gesture's [outcome]; [startSeq] and [endSeq] are the journal events around it. TalkBack may react during it. */
@InternalAkoeApi
data class GestureResult(val outcome: GestureOutcome, val startSeq: Long, val endSeq: Long)

/** A rectangle in screen pixels, like `android.graphics.Rect`. */
// Why: the edges explain themselves.
@Suppress("UndocumentedPublicProperty")
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * An accessibility node as the driver saw it. [identity] is stable for the node within a session. [composeId] is
 * the Compose semantics node id, unique within the app process. It is read only for the focused node (a [Stop],
 * `currentFocus`); it is null elsewhere, and for a node that Compose did not create. [isCompose] is true when
 * Compose created the node, even if its id could not be read. [isKeyboard] is true for a node in the on-screen
 * keyboard, [isClickable] for a node with a click action; like [composeId] both are read only for the focused node.
 */
// Why: the other fields mirror AccessibilityNodeInfo's getters of the same name.
@Suppress("UndocumentedPublicProperty")
data class FocusedNode(
    val identity: Int,
    val viewId: String?,
    val packageName: String?,
    val className: String?,
    val text: String?,
    val contentDescription: String?,
    val bounds: Bounds,
    val windowId: Int,
    val composeId: Int? = null,
    val isCompose: Boolean = false,
    val isKeyboard: Boolean = false,
    val isClickable: Boolean = false,
)

/**
 * One entry of the driver's journal. [seq] increases by one per event and never resets; [time] is
 * `SystemClock.elapsedRealtime()` on the device.
 */
@InternalAkoeApi
sealed interface JournalEvent {
    val seq: Long
    val time: Long

    /** Accessibility focus moved to [node]. */
    data class Focused(override val seq: Long, override val time: Long, val node: FocusedNode) : JournalEvent

    /** A node lost accessibility focus. */
    data class FocusCleared(override val seq: Long, override val time: Long) : JournalEvent

    /** [node] was clicked, e.g. by TalkBack after a double tap. */
    data class Clicked(override val seq: Long, override val time: Long, val node: FocusedNode) : JournalEvent

    /** One synthesis request from TalkBack to say [text]. One [utteranceId] can span several requests. */
    data class Speech(override val seq: Long, override val time: Long, val text: String?, val utteranceId: String?) :
        JournalEvent

    /** The speech engine was told to stop mid-utterance. */
    data class SpeechStopped(override val seq: Long, override val time: Long) : JournalEvent

    /** The driver started [gesture], e.g. `swipe-right` or `double-tap`. */
    data class GestureStarted(override val seq: Long, override val time: Long, val gesture: String) : JournalEvent

    /** The driver's [gesture] finished with [outcome]. */
    data class GestureEnded(
        override val seq: Long,
        override val time: Long,
        val gesture: String,
        val outcome: GestureOutcome,
    ) : JournalEvent

    /** An event the driver could not serialize; only its [type] and the [error] are known. */
    data class Unreadable(override val seq: Long, override val time: Long, val type: String, val error: String) :
        JournalEvent

    /** Window, scroll and driver events: only their [type] is kept, as a sign of activity. */
    data class Other(override val seq: Long, override val time: Long, val type: String) : JournalEvent
}
