package io.github.chrisvobi.akoe.core

// Why: TalkBack ignored swipes that took 511 ms longer than asked; real edge pauses came with up to 200 ms.
private const val SLOW_GESTURE_MS = 300L

// Why: the driver taps twice for 50 ms, 100 ms apart.
internal const val DOUBLE_TAP_MS = 200L

private val TimelineStep.isStillSwipe get() = !moved && action.startsWith("swipe")

internal fun TimelineStep.missedClick() = timedOut && events.all { it.isGesture }

// Why: Android sends a click event whenever TalkBack clicks a clickable node; other events can be from anything.
internal fun TimelineStep.acted(start: FocusedNode?) = events.any {
    if (start?.isClickable == true) {
        it is JournalEvent.Clicked || it.isClickWithoutNode
    } else {
        !it.isGesture && !it.isSpeech
    }
}

// Why: a click that closes its window can arrive when Android no longer has the clicked node.
private val JournalEvent.isClickWithoutNode get() = this is JournalEvent.Unreadable && type == "clicked"

internal fun TimelineStep.requireNotSlow(askedMs: Long, ignored: Boolean) {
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

// Why: activate() reports no stop, so after one the test cannot expect focus on a node.
internal fun TimelineStep.requireStillOn(focused: FocusedNode?) {
    val expected = stop?.node?.takeUnless { action.startsWith("double tap") } ?: return
    if (focused?.identity != expected.identity) throw movedAway(expected, focused)
}

internal fun TimelineStep.requireClickOn(start: FocusedNode?) {
    val clicked = events.filterIsInstance<JournalEvent.Clicked>().firstOrNull()?.node ?: return
    if (start?.isClickable == true && clicked.identity != start.identity) throw movedAway(start, clicked)
}

// Why: a late hint from before the double tap can be all that follows one TalkBack ignored.
internal fun TimelineStep.requireReaction(start: FocusedNode?) {
    val onlySpeech = events.all { it.isGesture || it.isSpeech }
    if (start?.isClickable == true && timedOut && onlySpeech) {
        throw AkoeEnvironmentError(
            "TalkBack did not click ${start.describe()} in time after the double tap: only speech followed it. The " +
                "device may be too slow for TalkBack to take the taps as a double tap. Wait until it has finished " +
                "starting, or raise AkoeConfig.stepTimeoutMs, and run again.",
        )
    }
}

private fun movedAway(from: FocusedNode, to: FocusedNode?) = AkoeEnvironmentError(
    "TalkBack focus moved from ${from.describe()} to ${to?.describe() ?: "nothing"} before the double tap, which " +
        "would activate the wrong node. Either TalkBack acted late on an earlier swipe because the device is slow: " +
        "wait until it has finished starting, or raise AkoeConfig.stepTimeoutMs. Or the test moved focus itself: " +
        "check where it is, e.g. with assertFocused, before activate().",
)

// Why: a scroll can outlast the step on a slow device; its focus move then lands after it and hides a stop.
internal fun TimelineStep.requireNotBehind(before: List<TimelineStep>, start: FocusedNode?) {
    val last = before.lastOrNull()
    val between = listOfNotNull(start).takeIf { last?.isStillSwipe == true && last.stop != null }.orEmpty()
    val within = listOfNotNull(start) + events.filterIsInstance<JournalEvent.Focused>().map { it.node }
    val moves = if (before.any { it.timedOut && it.isStillSwipe }) within else between
    val from = last?.stop?.node?.identity
    val hidden = moves.firstOrNull { it.identity != from && it.identity != stop?.node?.identity } ?: return
    if (hidden.identity == start?.identity) {
        throw AkoeEnvironmentError(
            "TalkBack is behind, or the test moved focus itself: an earlier swipe ended before focus moved, and " +
                "focus was on ${hidden.describe()} when this $action began. If the test moved it, e.g. by opening a " +
                "screen, check where it is, e.g. with assertFocused, before the next swipe. If not, the device is " +
                "too slow: wait until it has finished starting, or raise AkoeConfig.stepTimeoutMs, and run again.",
        )
    }
    throw AkoeEnvironmentError(
        "TalkBack is behind: an earlier swipe ended before focus moved, and by the end of this $action it had moved " +
            "more than once, past ${hidden.describe()}. The device is too slow to tell which stops TalkBack reached. " +
            "Wait until it has finished starting, or raise AkoeConfig.stepTimeoutMs, and run again.",
    )
}
