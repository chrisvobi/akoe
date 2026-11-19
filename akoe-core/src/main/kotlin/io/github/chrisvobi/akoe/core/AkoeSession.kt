package io.github.chrisvobi.akoe.core

/** Where TalkBack's focus is after a step: the [node], and the [speech] TalkBack said during the step, in order. */
data class Stop(val node: FocusedNode, val speech: List<String>)

/**
 * One navigation gesture. [moved] is false when TalkBack kept focus where it was, e.g. its pause at the
 * end of a window. [stop] is where focus is afterwards, or null if nothing has focus.
 */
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

private const val WARM_UP_SWIPES = 3
private const val DEFAULT_MAX_WALK_STEPS = 100

/**
 * Drives real TalkBack one gesture at a time and waits for it to settle after each. Navigation that ends with
 * focus in another app is an environment error. Get one from `AkoeRule.session`.
 */
class AkoeSession internal constructor(
    private val driver: DriverClient,
    private val config: AkoeConfig,
    private val pump: FramePump,
    private val appPackage: String,
    private val clock: Clock,
    private val onStop: (Stop) -> Unit,
) {
    /** [onStop] sees every step's stop as soon as TalkBack has settled on it. */
    @InternalAkoeApi
    constructor(
        driver: DriverClient,
        config: AkoeConfig,
        pump: FramePump,
        appPackage: String,
        onStop: (Stop) -> Unit = {},
    ) : this(driver, config, pump, appPackage, MonotonicClock, onStop)

    private val steps = mutableListOf<TimelineStep>()

    /** Every step of this session, oldest first. */
    @InternalAkoeApi
    val timeline: List<TimelineStep> get() = steps.toList()

    /** The node that has TalkBack's focus now, in any window, or null. */
    fun currentFocus(): FocusedNode? = driver.focused()

    /** Swipes right: TalkBack's "next item". */
    fun navigateNext(): Navigation = swipe(SwipeDirection.RIGHT).also { requireInApp(it.stop?.node) }

    /** Swipes left: TalkBack's "previous item". */
    fun navigatePrevious(): Navigation = swipe(SwipeDirection.LEFT).also { requireInApp(it.stop?.node) }

    /**
     * Swipes "next" from the current focus until TalkBack wraps, at most [maxSteps] times (about one per stop). With
     * nothing focused, the first swipe that focuses something is the start. Leaving the start's window ends
     * the walk ([WalkEnd.OTHER_WINDOW]); only a start outside the app is an environment error.
     */
    @InternalAkoeApi
    fun walkWindow(maxSteps: Int = DEFAULT_MAX_WALK_STEPS): Walk {
        val start = driver.focused()?.let { Stop(it, emptyList()).also(onStop) } ?: warmUp()
        requireInApp(start.node)
        return walk(start, maxSteps) { swipe(SwipeDirection.RIGHT) }
    }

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

    private fun warmUp(): Stop {
        repeat(WARM_UP_SWIPES) { swipe(SwipeDirection.RIGHT).stop?.let { return it } }
        throw AkoeEnvironmentError(
            "TalkBack focused nothing after $WARM_UP_SWIPES swipes right. It may not be ready, or the app " +
                "window is not on screen.",
        )
    }

    private fun swipe(direction: SwipeDirection): Navigation {
        val gesture = "swipe ${direction.name.lowercase()}"
        val step = record(gesture, expectFocusChange = true) {
            driver.swipe(direction, config.swipeMs).requireCompleted(gesture)
        }
        return Navigation(step.moved, step.stop)
    }

    private fun requireInApp(node: FocusedNode?) {
        if (node?.packageName != null && node.packageName != appPackage) {
            throw AkoeEnvironmentError(
                "TalkBack focus is outside the app under test ($appPackage), in a window of ${node.packageName}: " +
                    "$node. A system dialog or another app is covering the screen.",
            )
        }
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
        ).also { step ->
            steps.add(step)
            step.stop?.let(onStop)
        }
    }
}

private fun GestureResult.requireCompleted(gesture: String) {
    if (outcome != GestureOutcome.COMPLETED) {
        throw AkoeEnvironmentError("The $gesture gesture ended $outcome, so TalkBack did not get it.")
    }
}
