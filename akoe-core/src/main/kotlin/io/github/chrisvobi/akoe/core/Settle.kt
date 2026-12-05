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

    private var effect = false

    fun add(new: List<JournalEvent>, now: Long) {
        if (new.isEmpty()) return
        events += new
        changedAt = now
        // Why: a late focus event for the node focused before the action can land after the cursor.
        val fresh = new.filterNot { it.isGesture() || (it is JournalEvent.Focused && it.node.identity == from) }
        moved = moved || fresh.any { it is JournalEvent.Focused }
        effect = effect || fresh.isNotEmpty()
    }

    fun settled(now: Long): Boolean = (if (expectFocusChange) moved else effect) && now - changedAt >= quietMs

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
        cursor = page.lastSeq
        val now = clock.nowMs()
        settle.add(page.events, now)
        settle.settled(now).also { if (!it) pump.pump() }
    }
    val focused = focused()
    return StepResult(
        // Why: focus can leave the start node and come back within one step.
        moved = settle.moved && (from == null || focused?.identity != from),
        focused = focused,
        speech = settle.events.filterIsInstance<JournalEvent.Speech>().mapNotNull { it.text },
        events = settle.events,
        timedOut = !settled,
    )
}

/**
 * Waits until the journal has been quiet for [AkoeConfig.quietMs], at most [AkoeConfig.stepTimeoutMs]. A screen
 * that never goes quiet is not an error: the steps have their own timeouts.
 */
@InternalAkoeApi
fun DriverClient.waitForQuiet(config: AkoeConfig, pump: FramePump) = waitForQuiet(config, pump, MonotonicClock)

internal fun DriverClient.waitForQuiet(config: AkoeConfig, pump: FramePump, clock: Clock) {
    var seq = lastSeq()
    var quietSince = clock.nowMs()
    waitUntil(config.stepTimeoutMs, clock) {
        val now = clock.nowMs()
        val latest = lastSeq()
        if (latest != seq) {
            seq = latest
            quietSince = now
        }
        (now - quietSince >= config.quietMs).also { if (!it) pump.pump() }
    }
}

/**
 * Waits until TalkBack focus has stayed on one node for [AkoeConfig.quietMs] and, for a Compose node, its id
 * is readable, at most [AkoeConfig.stepTimeoutMs]; returns the latest snapshot of it, or null if nothing has
 * focus. Focus outside [appPackage] is an environment error.
 */
@InternalAkoeApi
fun DriverClient.settledFocus(config: AkoeConfig, pump: FramePump, appPackage: String): FocusedNode? =
    settledFocus(config, pump, appPackage, MonotonicClock)

internal fun DriverClient.settledFocus(
    config: AkoeConfig,
    pump: FramePump,
    appPackage: String,
    clock: Clock,
): FocusedNode? {
    var node: FocusedNode? = null
    var since = clock.nowMs()
    waitUntil(config.stepTimeoutMs, clock) {
        val now = clock.nowMs()
        val latest = focused()
        if (latest?.identity != node?.identity) since = now
        node = latest
        // Why: right after a window closes, a Compose node can be focused before its id is readable.
        val readable = latest != null &&
            (latest.packageName != appPackage || !latest.isCompose || latest.composeId != null)
        (readable && now - since >= config.quietMs).also { if (!it) pump.pump() }
    }
    return node.also { requireInApp(it, appPackage) }
}
