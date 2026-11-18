package io.github.chrisvobi.akoe.core

/** Lets the UI toolkit make progress while Akoe waits for TalkBack, e.g. by advancing a test clock. */
@InternalAkoeApi
fun interface FramePump {
    /** Called on every poll while a step waits. */
    fun pump()
}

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
    private var changedAt: Long,
) {
    val events = mutableListOf<JournalEvent>()

    var moved = false
        private set

    fun add(new: List<JournalEvent>, now: Long) {
        if (new.isEmpty()) return
        events += new
        changedAt = now
        // Why: a late focus event for the node focused before the action can land after the cursor.
        moved = moved || new.any { it is JournalEvent.Focused && it.node.identity != from }
    }

    fun settled(now: Long): Boolean {
        val ready = if (expectFocusChange) moved else events.any { !it.isGesture() }
        return ready && now - changedAt >= quietMs
    }

    private fun JournalEvent.isGesture() = this is JournalEvent.GestureStarted || this is JournalEvent.GestureEnded
}

internal fun DriverClient.step(
    config: AkoeConfig,
    pump: FramePump,
    expectFocusChange: Boolean,
    clock: Clock = MonotonicClock,
    action: () -> Unit,
): StepResult {
    val from = focused()?.identity
    var cursor = lastSeq()
    action()
    val settle = Settle(from, expectFocusChange, config.quietMs, clock.nowMs())
    val settled = waitUntil(config.stepTimeoutMs, clock) {
        val page = events(cursor)
        if (page.lost > 0) {
            throw AkoeEnvironmentError(
                "The Akoe driver's journal discarded ${page.lost} events before Akoe read them, so the record " +
                    "of TalkBack's focus and speech for this step is incomplete. Something on the device is " +
                    "flooding accessibility events.",
            )
        }
        cursor = page.lastSeq
        settle.add(page.events, clock.nowMs())
        settle.settled(clock.nowMs()).also { if (!it) pump.pump() }
    }
    return StepResult(
        moved = settle.moved,
        focused = focused(),
        speech = settle.events.filterIsInstance<JournalEvent.Speech>().mapNotNull { it.text },
        events = settle.events,
        timedOut = !settled,
    )
}
