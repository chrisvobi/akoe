package io.github.chrisvobi.akoe.core

/** Why a walk stopped. */
enum class WalkEnd {
    /**
     * TalkBack paused at the end of the window, then wrapped to the start or, as its first move after the
     * edge, to another visited stop (in a scrolled list the first row still on screen). The usual end.
     */
    EDGE_THEN_WRAP,

    /** TalkBack came back to the start without pausing at an edge. */
    WRAP,

    /**
     * Focus came back to an earlier stop that is not the start, other than right after an edge pause, or came back
     * to a stop on the way to the top.
     */
    LOOP,

    /** Two gestures in a row left focus where it was. */
    STUCK,

    /** The walk used all its steps before reaching the top or coming back to the start. */
    MAX_STEPS,

    /** Focus moved into another window: the keyboard, or another window of the app such as a dialog. */
    OTHER_WINDOW,

    /** After a gesture nothing had focus. */
    FOCUS_LOST,
}

/**
 * The [stops] TalkBack's "next" visited in one window, each once, and why the walk [end]ed. After an edge
 * pause and wrap ([WalkEnd.EDGE_THEN_WRAP]) the stops start at the first one after the edge, so they are in the
 * window's reading order; otherwise they are in the order visited. With [WalkEnd.OTHER_WINDOW], [exit] is the
 * stop in the other window, e.g. to tell the keyboard from a dialog.
 */
data class Walk(val stops: List<Stop>, val end: WalkEnd, val exit: Stop? = null)

internal fun walk(start: Stop, maxSteps: Int, next: () -> TimelineStep): Walk {
    require(maxSteps > 0) { "maxSteps must be positive, was $maxSteps" }
    val stops = mutableListOf(start)
    var edgeAt = 0
    var paused = false
    var end: WalkEnd? = null
    var exit: Stop? = null
    var steps = 0
    while (end == null && steps++ < maxSteps) {
        val step = next()
        val stop = step.stop
        if (stop == null) {
            end = WalkEnd.FOCUS_LOST
        } else if (step.moved || stop.node.identity != stops.last().node.identity) {
            paused = false
            end = stops.arrive(stop, edgeAt)
            if (end == WalkEnd.OTHER_WINDOW) exit = stop
        } else {
            if (paused) end = WalkEnd.STUCK
            paused = true
            if (step.isPause()) edgeAt = stops.size
        }
    }
    if (end == WalkEnd.EDGE_THEN_WRAP) return Walk(stops.drop(edgeAt) + stops.take(edgeAt), end)
    return Walk(stops, end ?: WalkEnd.MAX_STEPS, exit)
}

internal class Rewind(val top: Stop?, val missed: WalkEnd?, val exit: Stop? = null)

// Why: TalkBack's wrap after the edge does not scroll a list back, so a walk must start at the top.
internal fun rewind(from: Stop, maxSteps: Int, previous: () -> TimelineStep): Rewind {
    // Why: a leftover edge pause at the top makes the first "previous" wrap, so the rewind climbs back to its start.
    val seen = mutableSetOf<Int>()
    var top = from
    var stalled = false
    var result: Rewind? = null
    var steps = 0
    while (result == null && steps++ < maxSteps) {
        val back = previous()
        val stop = back.stop
        result = when {
            stop == null -> Rewind(null, WalkEnd.FOCUS_LOST)

            stop.node.windowId != from.node.windowId -> Rewind(top, WalkEnd.OTHER_WINDOW, stop)

            !back.moved && stop.node.identity == top.node.identity ->
                if (back.isPause() || stalled) Rewind(top, null) else null.also { stalled = true }

            !seen.add(stop.node.identity) -> Rewind(stop, WalkEnd.LOOP)

            else -> null.also {
                top = stop
                stalled = false
            }
        }
    }
    return result ?: Rewind(top, WalkEnd.MAX_STEPS)
}

// Why: the edge pause is silent (a late hint may land in it); a busy step that says something is only slow.
private fun TimelineStep.isPause() =
    events.none { it is JournalEvent.Focused && it.node.identity != stop?.node?.identity } &&
        (!timedOut || stop?.speech.isNullOrEmpty())

private fun MutableList<Stop>.arrive(stop: Stop, edgeAt: Int): WalkEnd? {
    val start = first().node
    val edged = edgeAt > 0
    return when {
        stop.node.windowId != start.windowId -> WalkEnd.OTHER_WINDOW

        stop.node.identity == start.identity -> {
            set(0, stop)
            if (edged) WalkEnd.EDGE_THEN_WRAP else WalkEnd.WRAP
        }

        any { it.node.identity == stop.node.identity } ->
            if (edged && size == edgeAt) WalkEnd.EDGE_THEN_WRAP else WalkEnd.LOOP

        else -> {
            add(stop)
            null
        }
    }
}
