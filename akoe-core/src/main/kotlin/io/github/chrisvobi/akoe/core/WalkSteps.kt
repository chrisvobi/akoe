package io.github.chrisvobi.akoe.core

// Why: the edge pause is silent (a late hint may land in it); a busy step that says something is only slow.
internal fun TimelineStep.isPause() = !focusLeft() && (!timedOut || stop?.speech.isNullOrEmpty())

// Why: in a list that scrolls without an event TalkBack pauses too, but the focused row moves on the screen.
internal fun TimelineStep.isPauseAt(node: FocusedNode) = isPause() && stop?.node?.bounds == node.bounds

internal fun TimelineStep.isBottom(node: FocusedNode, canScrollDown: () -> Boolean) =
    isPauseAt(node) && !canScrollDown()

internal fun TimelineStep.focusLeft() =
    events.any { it is JournalEvent.Focused && it.node.identity != stop?.node?.identity }

private fun TimelineStep.scrolled() = events.any { it is JournalEvent.Other && it.type == "scrolled" }

// Why: TalkBack waits 1000 ms for a scroll event. A list that sends none may have scrolled past rows it did not read.
private const val SILENT_SCROLL_MS = 900

private fun TimelineStep.scrolledSilently(): Boolean {
    val swiped = events.firstOrNull { it is JournalEvent.GestureEnded } ?: return false
    return !scrolled() && events.any { it is JournalEvent.Focused && it.time - swiped.time >= SILENT_SCROLL_MS }
}

internal fun List<TimelineStep>.mayGoOn() = last().scrolled() || any { it.scrolledSilently() }
