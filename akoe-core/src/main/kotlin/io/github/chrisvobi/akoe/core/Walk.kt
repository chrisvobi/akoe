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

    /** Focus came back to an earlier stop that is not the start, other than right after an edge pause. */
    LOOP,

    /** Two gestures in a row left focus where it was. */
    STUCK,

    /** The walk used all its steps before coming back to the start. */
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

internal fun walk(start: Stop, maxSteps: Int, next: () -> Navigation): Walk {
    require(maxSteps > 0) { "maxSteps must be positive, was $maxSteps" }
    val stops = mutableListOf(start)
    var edgeAt = 0
    var paused = false
    var end: WalkEnd? = null
    var exit: Stop? = null
    var steps = 0
    while (end == null && steps++ < maxSteps) {
        val navigation = next()
        val stop = navigation.stop
        if (stop == null) {
            end = WalkEnd.FOCUS_LOST
        } else if (navigation.moved || stop.node.identity != stops.last().node.identity) {
            paused = false
            end = stops.arrive(stop, edgeAt)
            if (end == WalkEnd.OTHER_WINDOW) exit = stop
        } else {
            if (paused) end = WalkEnd.STUCK
            paused = true
            if (stop.speech.isEmpty()) edgeAt = stops.size
        }
    }
    if (end == WalkEnd.EDGE_THEN_WRAP) return Walk(stops.drop(edgeAt) + stops.take(edgeAt), end)
    return Walk(stops, end ?: WalkEnd.MAX_STEPS, exit)
}

// Why: TalkBack's wrap after the edge does not scroll a list back, so a walk must start at the top.
internal fun rewind(from: Stop, maxSteps: Int, previous: () -> Navigation): Stop? {
    val seen = mutableSetOf(from.node.identity)
    var top = from
    repeat(maxSteps) {
        val back = previous()
        val stop = back.stop
        if (stop == null || !back.moved || !seen.add(stop.node.identity)) {
            return when {
                stop == null -> null
                stop.node.identity == top.node.identity -> top
                else -> stop
            }
        }
        top = stop
    }
    return top
}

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
