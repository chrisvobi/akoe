package io.github.chrisvobi.akoe.core

/** Lets the UI toolkit make progress while Akoe waits for TalkBack, e.g. by advancing a test clock. */
@InternalAkoeApi
fun interface FramePump {
    /** Called on every poll while a step waits. */
    fun pump()
}

// Why: before it scrolls, TalkBack can stay silent for its 1000 ms scroll timeout and longer (1334 ms seen).
internal const val NO_REACTION_MS = 2_000L

internal const val HEARD_EVENTS = 500

internal class StepResult(
    val moved: Boolean,
    val focused: FocusedNode?,
    val speech: List<String>,
    val events: List<JournalEvent>,
    val timedOut: Boolean,
)

internal class Settle(
    private val from: Int?,
    private val expectFocusChange: Boolean,
    private val quietMs: Long,
    private val startedAt: Long,
    private val awaitReaction: Boolean = false,
    private val silentMs: Long = 0,
) {
    val events = mutableListOf<JournalEvent>()

    var hintEndsIt = true

    var moved = false
        private set

    // Why: a move just before the step timeout still needs time to be spoken.
    var waitsFrom = startedAt
        private set

    private var changedAt = startedAt
    private var activity = false
    private var saidFrom: Int? = null

    fun add(new: List<JournalEvent>) {
        for (event in new) {
            events += event
            changedAt = maxOf(changedAt, event.time)
            // Why: TalkBack reacts once the gesture ends; speech before that and before the focus is the stop before's.
            if (saidFrom == null && event is JournalEvent.GestureEnded) saidFrom = events.size
            // Why: a late focus event for the node focused before the action can land after the cursor.
            val stale = event is JournalEvent.Focused && event.node.identity == from
            if (stale || event.isGesture) continue
            if (event is JournalEvent.Focused) {
                if (!moved && expectFocusChange) waitsFrom = maxOf(startedAt, event.time)
                moved = true
                if (saidFrom == null) saidFrom = events.lastIndex
            }
            // Why: a late hint or an opening keyboard can land in TalkBack's edge pause; neither means focus will move.
            if (event !is JournalEvent.Speech && !event.isWindowEvent) activity = true
        }
    }

    val speech: List<String> get() = spoken().mapNotNull { it.text }

    fun settled(now: Long): Boolean {
        val quiet = now - changedAt
        // Why: silentMs counts from the swipe, because a screen can keep speaking on its own.
        // Why: after a double tap or on a new window TalkBack can say a title and a node before the hint.
        return when {
            // Why: a late hint from before the double tap is no reaction to it.
            awaitReaction && events.all { it.isGesture || it.isSpeech } -> false

            // Why: a stop without speech usually means TalkBack is late, and the next swipe would cut it off.
            moved && expectFocusChange -> (hintEndsIt && hintHeard()) || (quiet >= quietMs && utterances().isNotEmpty())

            moved -> quiet >= quietMs

            expectFocusChange && activity -> false

            else -> quiet >= quietMs && now - startedAt >= silentMs
        }
    }

    fun missedMove(focused: () -> FocusedNode?): Boolean =
        expectFocusChange && !moved && focused().let { it != null && it.identity != from }

    private fun spoken() = events.drop(saidFrom ?: 0).filterIsInstance<JournalEvent.Speech>()

    // Why: TalkBack says a node in one utterance and its usage hint ~500 ms later in another; nothing follows a hint.
    private fun hintHeard() = utterances().size >= 2

    private fun utterances() = spoken().filterNot { it.text.isNullOrEmpty() }.distinctBy { it.utteranceId }
}

private val JournalEvent.isWindowEvent get() = this is JournalEvent.Other && type.startsWith("window")

internal val JournalEvent.isGesture get() = this is JournalEvent.GestureStarted || this is JournalEvent.GestureEnded

internal val JournalEvent.isSpeech get() = this is JournalEvent.Speech || this is JournalEvent.SpeechStopped

internal fun DriverClient.step(
    config: AkoeConfig,
    pump: FramePump,
    activation: Boolean,
    clock: Clock,
    action: () -> Unit,
): StepResult {
    val start = focused()
    val from = start?.identity
    val cursor = lastSeq()
    action()
    // Why: Android sends a click event whenever TalkBack clicks a node with a click action, so a double tap on one
    // that nothing follows was missed.
    val awaitReaction = activation && start?.isClickable == true
    // Why: a silent swipe must end before the step timeout, even after a late hint, to count as the edge pause.
    val silentMs = if (activation) 0 else minOf(NO_REACTION_MS, config.stepTimeoutMs - config.quietMs)
    val settle = Settle(from, !activation, config.quietMs, clock.nowMs(), awaitReaction, silentMs)
    val settled = awaitSettled(settle, cursor, config.stepTimeoutMs, pump, clock)
    val focused = focused()
    return StepResult(
        // Why: focus can leave the start node and come back within one step.
        // Why: focus can also land after the last poll, with no event in this step.
        moved = (settle.moved || focused != null) && (from == null || focused?.identity != from),
        focused = focused,
        speech = settle.speech,
        events = settle.events,
        timedOut = !settled,
    )
}

private fun DriverClient.awaitSettled(
    settle: Settle,
    from: Long,
    timeoutMs: Long,
    pump: FramePump,
    clock: Clock,
): Boolean {
    var cursor = from
    val calledAt = clock.nowMs()
    return waitUntil({ maxOf(calledAt, settle.waitsFrom) + timeoutMs }, clock) {
        val page = events(cursor)
        cursor = page.lastSeq
        settle.add(page.events)
        // Why: focus can move just before its event reaches the journal.
        (settle.settled(clock.nowMs()) && !settle.missedMove(::focused)).also { if (!it) pump.pump() }
    }
}

/**
 * Waits until the journal has been quiet for [AkoeConfig.quietMs] since its newest event, at most
 * [AkoeConfig.stepTimeoutMs]. A screen that never goes quiet is not an error: the steps have their own timeouts.
 */
@InternalAkoeApi
fun DriverClient.waitForQuiet(config: AkoeConfig, pump: FramePump) = waitForQuiet(config, pump, MonotonicClock)

internal fun DriverClient.waitForQuiet(config: AkoeConfig, pump: FramePump, clock: Clock) {
    val cursor = lastSeq()
    // Why: the newest event can be another app's speech, which events() drops, so its time is unknown.
    val changedAt = if (cursor > 0) {
        events(cursor - 1).events.lastOrNull()?.time ?: clock.nowMs()
    } else {
        clock.nowMs() - config.quietMs
    }
    val settle = Settle(null, false, config.quietMs, changedAt)
    awaitSettled(settle, cursor, config.stepTimeoutMs, pump, clock)
}

/** Where TalkBack focus was when the wait ended ([node], or null) and whether it had [settled] there. */
@InternalAkoeApi
data class SettledFocus(val node: FocusedNode?, val settled: Boolean)

// Why: right after a window closes TalkBack has no focus for a moment, so a single read gives wrong answers.
internal fun DriverClient.settledFocus(
    config: AkoeConfig,
    pump: FramePump,
    appPackage: String,
    clock: Clock,
): SettledFocus {
    var node: FocusedNode? = null
    var since = clock.nowMs()
    val settled = waitUntil(config.stepTimeoutMs, clock) {
        val now = clock.nowMs()
        val latest = focused()
        if (latest?.identity != node?.identity) since = now
        node = latest
        // Why: right after a window closes, a Compose node can be focused before its id is readable.
        val readable = latest != null &&
            (latest.packageName != appPackage || !latest.isCompose || latest.composeId != null)
        (readable && now - since >= config.quietMs).also { if (!it) pump.pump() }
    }
    requireInApp(node, appPackage)
    return SettledFocus(node, settled)
}

// Why: focus can land before the session or between its steps, e.g. on a new screen, so no step has its speech.
internal fun DriverClient.heard(node: FocusedNode): List<String> =
    sinceFocus(node).filterIsInstance<JournalEvent.Speech>().mapNotNull { it.text }

// Why: on a slow device TalkBack speaks a node seconds after it focused it.
internal fun DriverClient.awaitHeard(config: AkoeConfig, pump: FramePump, clock: Clock) {
    val focus = focused()?.let(::sinceFocus)?.firstOrNull() ?: return
    val settle = Settle(null, true, config.quietMs, focus.time)
    // Why: TalkBack says typed text in two utterances before the hint, unlike a node it was swiped to.
    settle.hintEndsIt = false
    awaitSettled(settle, focus.seq - 1, config.stepTimeoutMs, pump, clock)
}

private fun DriverClient.sinceFocus(node: FocusedNode): List<JournalEvent> {
    val events = mutableListOf<JournalEvent>()
    val newest = lastSeq()
    var cursor = (newest - HEARD_EVENTS).coerceAtLeast(0)
    while (cursor < newest) {
        val page = events(cursor)
        events += page.events
        cursor = page.lastSeq
    }
    val at = events.indexOfLast { it is JournalEvent.Focused }
    val focus = events.getOrNull(at) as? JournalEvent.Focused
    return if (focus?.node?.identity == node.identity) events.drop(at) else emptyList()
}
