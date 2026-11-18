package io.github.chrisvobi.akoe.core

/** Where TalkBack's focus is after a step: the [node], and the [speech] TalkBack said during the step, in order. */
@InternalAkoeApi
data class Stop(val node: FocusedNode, val speech: List<String>)

/**
 * One navigation gesture. [moved] is false when TalkBack kept focus where it was, e.g. its pause at the
 * end of a window. [stop] is where focus is afterwards, or null if nothing has focus.
 */
@InternalAkoeApi
data class Navigation(val moved: Boolean, val stop: Stop?)

/**
 * One step of a session: the [action], its start and end on the session clock in ms ([startMs], [endMs]),
 * whether focus [moved], the [stop] after it, whether it [timedOut] before TalkBack went quiet, and the
 * journal [events] it saw.
 */
@InternalAkoeApi
data class TimelineStep(
    val action: String,
    val startMs: Long,
    val endMs: Long,
    val moved: Boolean,
    val stop: Stop?,
    val timedOut: Boolean,
    val events: List<JournalEvent>,
)

/**
 * Drives TalkBack one gesture at a time and waits for it to settle after each. Every step is kept in
 * [timeline]. Navigation that lands focus in another package than [appPackage] is an environment error.
 */
@InternalAkoeApi
class AkoeSession internal constructor(
    private val driver: DriverClient,
    private val config: AkoeConfig,
    private val pump: FramePump,
    private val appPackage: String,
    private val clock: Clock,
) {
    constructor(driver: DriverClient, config: AkoeConfig, pump: FramePump, appPackage: String) :
        this(driver, config, pump, appPackage, MonotonicClock)

    private val steps = mutableListOf<TimelineStep>()

    /** Every step of this session, oldest first. */
    val timeline: List<TimelineStep> get() = steps.toList()

    /** The node that has TalkBack's focus now, in any window, or null. */
    fun currentFocus(): FocusedNode? = driver.focused()

    /** Swipes right: TalkBack's "next item". */
    fun navigateNext(): Navigation = navigate(SwipeDirection.RIGHT)

    /** Swipes left: TalkBack's "previous item". */
    fun navigatePrevious(): Navigation = navigate(SwipeDirection.LEFT)

    /** Double-taps: TalkBack activates the focused node. */
    fun activate() {
        record("double tap", expectFocusChange = false) { driver.doubleTap().requireCompleted("double tap") }
    }

    /**
     * Moves TalkBack's focus straight to the node with this test tag, to set up a scenario. It bypasses
     * TalkBack's traversal, so it proves nothing about whether a user can reach the node.
     */
    fun focusOnTag(tag: String) {
        if (driver.focused()?.viewId == tag) return
        record("focus $tag", expectFocusChange = true) { focus(tag) }
    }

    private fun navigate(direction: SwipeDirection): Navigation {
        val gesture = "swipe ${direction.name.lowercase()}"
        val step = record(gesture, expectFocusChange = true) {
            driver.swipe(direction, config.swipeMs).requireCompleted(gesture)
        }
        val node = step.stop?.node
        if (step.moved && node?.packageName != null && node.packageName != appPackage) {
            throw AkoeEnvironmentError(
                "TalkBack focus left the app under test ($appPackage) for a window of ${node.packageName}: " +
                    "$node. A system dialog or another app is covering the screen.",
            )
        }
        return Navigation(step.moved, step.stop)
    }

    private fun focus(tag: String) {
        var last: TagFocus = TagFocus.Missing
        val focused = waitUntil(config.stepTimeoutMs, clock) {
            last = driver.focusByTestTag(tag)
            // Why: TalkBack can focus the node itself meanwhile, and a node that has focus refuses to take it again.
            val done = last is TagFocus.Focused || (last == TagFocus.Refused && driver.focused()?.viewId == tag)
            done.also { if (!it) pump.pump() }
        }
        if (focused) return
        error(
            if (last == TagFocus.Refused) {
                "The node with testTag '$tag' did not take TalkBack focus within ${config.stepTimeoutMs} ms."
            } else {
                "No node has testTag '$tag'. Tags are visible to TalkBack only under a root with " +
                    "Modifier.semantics { testTagsAsResourceId = true }, which does not reach Dialog windows."
            },
        )
    }

    private fun record(action: String, expectFocusChange: Boolean, gesture: () -> Unit): TimelineStep {
        val start = clock.nowMs()
        val result = driver.step(config, pump, expectFocusChange, clock, gesture)
        return TimelineStep(
            action = action,
            startMs = start,
            endMs = clock.nowMs(),
            moved = result.moved,
            stop = result.focused?.let { Stop(it, result.speech) },
            timedOut = result.timedOut,
            events = result.events,
        ).also(steps::add)
    }

    private fun GestureResult.requireCompleted(gesture: String) {
        if (outcome != GestureOutcome.COMPLETED) {
            throw AkoeEnvironmentError("The $gesture gesture ended $outcome, so TalkBack did not get it.")
        }
    }
}
