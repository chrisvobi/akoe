package io.github.chrisvobi.akoe.core

/**
 * Where TalkBack's focus is after a step: the [node], and the [speech] TalkBack said during the step, in order, as
 * TalkBack sent it to the speech engine. How TalkBack splits a stop's speech into texts differs between versions.
 */
data class Stop(val node: FocusedNode, val speech: List<String>) {
    /**
     * True if TalkBack said [texts] at this stop, in this order, each as a whole piece of its speech: between the
     * start, the end, or ", " / ". ". Works whichever TalkBack version grouped it, e.g. `says("Save", "Button")`
     * matches both `["Save", "Button"]` and `["Save, Button"]`; `says("Save")` does not match "Save draft".
     * A label with its own commas or full stops matches by part: `says("Smith")` matches "Smith, John".
     */
    fun says(vararg texts: String): Boolean {
        require(texts.isNotEmpty() && texts.none { it.isEmpty() }) { "says needs at least one non-empty text" }
        val said = speech.joinToString(", ")
        var from = 0
        return texts.all { text ->
            val piece = Regex("""(?<=^|[,.] )${Regex.escape(text)}(?=[,.]( |$)|$)""").find(said, from)
            piece?.also { from = it.range.last + 1 } != null
        }
    }
}

/**
 * One navigation gesture. [moved] is false when TalkBack kept focus where it was, e.g. its pause at the
 * end of a window. [stop] is where focus is afterwards, or null if nothing has focus.
 */
data class Navigation(val moved: Boolean, val stop: Stop?)

/**
 * One step of a session: the [action], its start and end on the session clock in ms ([startMs], [endMs]),
 * whether focus [moved], the [stop] after it, whether it [timedOut] before TalkBack went quiet, and the
 * journal [events] it saw. A step that threw has the [error] message and nothing else.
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
    val error: String? = null,
)

private const val WARM_UP_SWIPES = 3
internal const val WAIT_FOR_FOCUS = "wait for focus"

private const val DEFAULT_MAX_WALK_STEPS = 100

// Why: TalkBack ignored swipes that took 511 ms longer than asked; real edge pauses came with up to 200 ms.
private const val SLOW_GESTURE_MS = 300L

// Why: the driver taps twice for 50 ms, 100 ms apart.
private const val DOUBLE_TAP_MS = 200L

/**
 * Drives real TalkBack one gesture at a time and waits for it to settle after each. Navigation that ends with
 * focus in another app is an environment error; the on-screen keyboard counts as part of the app. [onStop] sees every
 * step's stop as soon as TalkBack has settled on it.
 */
class AkoeSession internal constructor(
    private val driver: DriverClient,
    private val config: AkoeConfig,
    private val pump: FramePump,
    private val appPackage: String,
    private val onStop: (Stop) -> Unit,
    private val clock: Clock,
) {

    @InternalAkoeApi
    constructor(
        driver: DriverClient,
        config: AkoeConfig,
        pump: FramePump,
        appPackage: String,
        onStop: (Stop) -> Unit,
    ) : this(driver, config, pump, appPackage, onStop, MonotonicClock)

    private val steps = mutableListOf<TimelineStep>()

    /** Every step of this session, oldest first. */
    @InternalAkoeApi
    val timeline: List<TimelineStep> get() = steps.toList()

    /** The node that has TalkBack's focus now, in any window, or null. */
    fun currentFocus(): FocusedNode? = driver.focused()

    /** Swipes right: TalkBack's "next item". */
    fun navigateNext(): Navigation = swipe(SwipeDirection.RIGHT).navigation(appPackage)

    /** Swipes left: TalkBack's "previous item". */
    fun navigatePrevious(): Navigation = swipe(SwipeDirection.LEFT).navigation(appPackage)

    /**
     * Swipes "previous" back to the top of the focused window, then "next" until TalkBack wraps, at most [maxSteps]
     * swipes each way plus a few to find and hear the first stop. If it cannot get back to the top, the walk ends
     * [WalkEnd.MAX_STEPS], [WalkEnd.LOOP] or [WalkEnd.FOCUS_LOST] even if it wrapped. With nothing focused, the first
     * swipe that focuses something starts it. Moving into the keyboard or another window of the app, either way, ends
     * the walk ([WalkEnd.OTHER_WINDOW]); a start in the keyboard, or a start or an exit in system UI or another app, is
     * an environment error.
     */
    @InternalAkoeApi
    fun walkWindow(maxSteps: Int = DEFAULT_MAX_WALK_STEPS): Walk {
        require(maxSteps > 0) { "maxSteps must be positive, was $maxSteps" }
        val from = driver.focused()?.let { Stop(it, emptyList()) } ?: warmUp()
        requireWalkStart(from.node, appPackage)
        val rewound = rewind(from, maxSteps) { swipe(SwipeDirection.LEFT) }
        rewound.exit?.let { exit ->
            requireInApp(exit.node, appPackage)
            return Walk(listOfNotNull(rewound.top), WalkEnd.OTHER_WINDOW, exit)
        }
        val top = rewound.top ?: warmUp()
        // Why: a top that was focused before the walk has not been spoken; step off it and back to hear it.
        val start = top.takeIf { it.speech.isNotEmpty() }
            ?: run {
                swipe(SwipeDirection.RIGHT)
                swipe(SwipeDirection.LEFT).stop
            } ?: warmUp()
        requireWalkStart(start.node, appPackage)
        val walk = walk(start, maxSteps) { swipe(SwipeDirection.RIGHT) }
        walk.exit?.let { requireInApp(it.node, appPackage) }
        val complete = walk.end == WalkEnd.EDGE_THEN_WRAP || walk.end == WalkEnd.WRAP
        return rewound.missed?.takeIf { complete }?.let { walk.copy(end = it) } ?: walk
    }

    /**
     * Swipes "next" until TalkBack stops at a node [predicate] accepts, and returns that stop. Fails with
     * `AkoeAssertionError` if TalkBack comes back to nodes it already visited twice in a row, is stuck, or [maxSteps]
     * swipes pass.
     */
    fun navigateTo(maxSteps: Int = DEFAULT_MAX_WALK_STEPS, predicate: (Stop) -> Boolean): Stop {
        require(maxSteps > 0) { "maxSteps must be positive, was $maxSteps" }
        var last = driver.focused()?.identity
        val returns = Returns(last)
        val visited = mutableListOf<Stop>()
        var paused = false
        repeat(maxSteps) {
            val navigation = navigateNext()
            val stop = navigation.stop ?: fail("TalkBack focused nothing after a swipe.", visited)
            if (predicate(stop)) return stop
            val moved = navigation.moved || stop.node.identity != last
            if (moved) {
                visited += stop
                if (returns.loops(stop.node.identity)) fail("TalkBack went round the window.", visited)
            } else if (paused) {
                fail("Two swipes in a row left TalkBack focus where it was.", visited)
            }
            paused = !moved
            last = stop.node.identity
        }
        fail("No match within $maxSteps swipes.", visited)
    }

    /**
     * Waits until TalkBack's focus has stayed on one node for [AkoeConfig.quietMs] and, for a Compose node, its id is
     * readable, at most [AkoeConfig.stepTimeoutMs]. The wait is a step of the [timeline]. Focus outside the app is an
     * environment error.
     */
    @InternalAkoeApi
    fun settledFocus(): SettledFocus {
        val start = clock.nowMs()
        val settled = try {
            driver.settledFocus(config, pump, appPackage, clock)
        } catch (e: AkoeEnvironmentError) {
            steps += TimelineStep(WAIT_FOR_FOCUS, start, clock.nowMs(), false, null, false, emptyList(), e.message)
            throw e
        }
        return settled.also { focus ->
            val stop = focus.node?.let { Stop(it, emptyList()) }
            steps += TimelineStep(WAIT_FOR_FOCUS, start, clock.nowMs(), false, stop, !focus.settled, emptyList())
        }
    }

    /**
     * Double-taps: TalkBack activates the focused node. When nothing at all follows a double tap on a node with a
     * click action for [AkoeConfig.stepTimeoutMs], TalkBack missed it: Akoe double-taps once more, and a second miss
     * is an environment error. A node without a click action is never tapped twice. A click that arrives only after
     * the timeout is not told apart from a miss, so the node can be activated twice.
     */
    fun activate() {
        val doubleTap = { action: String ->
            record(action, activation = true) { driver.doubleTap().requireCompleted("double tap") }
        }
        var tap = doubleTap("double tap")
        if (tap.missedClick()) tap = doubleTap("double tap again")
        if (tap.missedClick()) {
            val node = tap.stop?.node?.describe() ?: "the focused node"
            throw AkoeEnvironmentError(
                "TalkBack did not react to two double taps on $node: no click, focus, speech or window event " +
                    "within ${config.stepTimeoutMs} ms of either. The device may be too slow for TalkBack to take " +
                    "the taps as a double tap.",
            )
        }
        tap.requireNotSlow(DOUBLE_TAP_MS, ignored = tap.events.none { it.isReaction })
    }

    /**
     * Moves TalkBack's focus straight to the node with this test tag, to set up a scenario. It bypasses
     * TalkBack's traversal, so it proves nothing about whether a user can reach the node. Throws
     * `AkoeEnvironmentError` if no node has the tag, the node does not take focus, or TalkBack moves focus
     * elsewhere twice before it settles.
     */
    fun focusOnTag(tag: String) {
        if (driver.focused()?.viewId == tag) return
        // Why: TalkBack 7 focuses a new window's first node ~50 ms after it appears, even over Akoe's focus.
        repeat(2) {
            val step = record("focus $tag", activation = false) { driver.focusTag(tag, config, pump, clock) }
            if (step.stop?.node?.viewId == tag) return
        }
        val thief = steps.last().stop?.node?.describe() ?: "no node"
        throw AkoeEnvironmentError(
            "TalkBack moved its focus from the node with testTag '$tag' to $thief twice after Akoe focused it. " +
                "Something on screen keeps taking TalkBack focus.",
        )
    }

    private fun warmUp(): Stop {
        repeat(WARM_UP_SWIPES) { swipe(SwipeDirection.RIGHT, retried = true).stop?.let { stop -> return stop } }
        throw AkoeEnvironmentError(
            "TalkBack focused nothing after $WARM_UP_SWIPES swipes right. It may not be ready, or the app " +
                "window is not on screen.",
        )
    }

    private fun swipe(direction: SwipeDirection, retried: Boolean = false): TimelineStep {
        val gesture = "swipe ${direction.name.lowercase()}"
        val start = driver.focused()
        return record(gesture, activation = false) {
            driver.swipe(direction, config.swipeMs).requireCompleted(gesture)
        }.also {
            it.requireNotSlow(config.swipeMs, ignored = !retried && !it.moved && !it.focusLeft())
            it.requireNotBehind(steps.dropLast(1), start)
        }
    }

    private fun record(action: String, activation: Boolean, gesture: () -> Unit): TimelineStep {
        val start = clock.nowMs()
        val result = try {
            driver.step(config, pump, activation, clock, gesture)
        } catch (e: AkoeEnvironmentError) {
            steps += TimelineStep(action, start, clock.nowMs(), false, null, false, emptyList(), e.message)
            throw e
        }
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

private val JournalEvent.isReaction
    get() = !isGesture && this !is JournalEvent.Speech && this !is JournalEvent.SpeechStopped

private fun TimelineStep.requireNotSlow(askedMs: Long, ignored: Boolean) {
    val times = events.filter { it.isGesture }.map { it.time }
    val tookMs = if (times.isEmpty()) 0 else times.last() - times.first()
    if (ignored && tookMs > askedMs + SLOW_GESTURE_MS) {
        throw AkoeEnvironmentError(
            "The $action took $tookMs ms instead of $askedMs ms, and TalkBack did not act on it in time. The device " +
                "is too slow for TalkBack to recognize the gesture, so this says nothing about the app. Wait until " +
                "the device has finished starting, or give the emulator more CPU, and run again.",
        )
    }
}

// Why: a scroll can outlast the step on a slow device; its focus move then lands after it and hides a stop.
private fun TimelineStep.requireNotBehind(before: List<TimelineStep>, start: FocusedNode?) {
    if (before.none { it.timedOut && !it.moved && it.action.startsWith("swipe") }) return
    val from = before.last().stop?.node?.identity
    val hidden = (listOfNotNull(start) + events.filterIsInstance<JournalEvent.Focused>().map { it.node })
        .firstOrNull { it.identity != from && it.identity != stop?.node?.identity } ?: return
    throw AkoeEnvironmentError(
        "TalkBack is behind: an earlier swipe did not move focus before the step timeout, and by the end of this " +
            "$action it had moved more than once, past ${hidden.describe()}. The device is too slow to tell which " +
            "stops TalkBack reached. Wait until it has finished starting, or raise AkoeConfig.stepTimeoutMs, and run " +
            "again.",
    )
}

internal fun TimelineStep.missedClick() = timedOut && events.all { it.isGesture }

private fun TimelineStep.navigation(appPackage: String): Navigation {
    requireInApp(stop?.node, appPackage)
    return Navigation(moved, stop)
}

internal fun requireInApp(node: FocusedNode?, appPackage: String) {
    if (node != null && !node.isKeyboard && node.packageName != appPackage) {
        throw AkoeEnvironmentError(
            "TalkBack focus is outside the app under test ($appPackage), in a window of ${node.packageName}: " +
                "${node.describe()}. A system dialog or another app is covering the screen.",
        )
    }
}

private fun requireWalkStart(node: FocusedNode, appPackage: String) {
    requireInApp(node, appPackage)
    if (node.isKeyboard) {
        throw AkoeEnvironmentError(
            "TalkBack focus is on ${node.describe()}, so the walk would cover the keyboard instead of the app. " +
                "Close the keyboard before walking, e.g. one an earlier test left open.",
        )
    }
}

private fun DriverClient.focusTag(tag: String, config: AkoeConfig, pump: FramePump, clock: Clock) {
    var last: TagFocus = TagFocus.Missing
    val focused = waitUntil(config.stepTimeoutMs, clock) {
        last = focusByTestTag(tag)
        (last is TagFocus.Focused).also { if (!it) pump.pump() }
    }
    if (focused) return
    throw AkoeEnvironmentError(
        if (last == TagFocus.Refused) {
            "The node with testTag '$tag' did not take TalkBack focus within ${config.stepTimeoutMs} ms. TalkBack " +
                "may still be starting; raise AkoeConfig.stepTimeoutMs on a slow device."
        } else {
            "No node has testTag '$tag'. Check the tag: tags are visible to TalkBack only under a root with " +
                "Modifier.semantics { testTagsAsResourceId = true }, which does not reach Dialog windows."
        },
    )
}

private fun fail(reason: String, visited: List<Stop>): Nothing = throw AkoeAssertionError(
    "navigateTo found no stop matching its predicate. $reason It visited ${visited.size} stops:\n" + visited.numbered(),
)

private fun GestureResult.requireCompleted(gesture: String) {
    if (outcome != GestureOutcome.COMPLETED) {
        throw AkoeEnvironmentError("The $gesture gesture ended $outcome, so TalkBack did not get it.")
    }
}
