package io.github.chrisvobi.akoe.core

/** Why a walk stopped. */
@InternalAkoeApi
enum class WalkEnd {
    /** TalkBack paused once at the end of the window, then came back to the start. The usual end. */
    EDGE_THEN_WRAP,

    /** TalkBack came back to the start without pausing at an edge. */
    WRAP,

    /** Focus came back to an earlier stop that is not the start: TalkBack's "next" never reaches the start. */
    LOOP,

    /** Two gestures in a row left focus where it was. */
    STUCK,

    /** The walk used all its steps before coming back to the start. */
    MAX_STEPS,

    /**
     * Focus moved into another window, e.g. the keyboard or a system dialog. Stops before the start are
     * missing when the walk did not start at the top of the window.
     */
    OTHER_WINDOW,

    /** A gesture left nothing with focus. */
    FOCUS_LOST,
}

/**
 * The [stops] TalkBack's "next" visited in one window, each once, and why the walk [end]ed. After an edge
 * pause the stops start at the first one after the edge, so they are in the window's reading order.
 */
@InternalAkoeApi
data class Walk(val stops: List<Stop>, val end: WalkEnd)

internal fun walk(start: Stop, maxSteps: Int, next: () -> Navigation): Walk {
    val stops = mutableListOf(start)
    var edgeAt = -1
    var paused = false
    var end: WalkEnd? = null
    var steps = 0
    while (end == null && steps++ < maxSteps) {
        val navigation = next()
        if (navigation.moved) {
            paused = false
            end = stops.arrive(navigation.stop, edged = edgeAt >= 0)
        } else {
            if (paused) end = WalkEnd.STUCK
            paused = true
            if (navigation.stop?.speech.isNullOrEmpty()) edgeAt = stops.size
        }
    }
    val ordered = if (edgeAt in 1 until stops.size) stops.drop(edgeAt) + stops.take(edgeAt) else stops
    return Walk(ordered, end ?: WalkEnd.MAX_STEPS)
}

private fun MutableList<Stop>.arrive(stop: Stop?, edged: Boolean): WalkEnd? {
    val start = first().node
    return when {
        stop == null -> WalkEnd.FOCUS_LOST

        stop.node.windowId != start.windowId -> WalkEnd.OTHER_WINDOW

        stop.node.identity == start.identity -> {
            set(0, stop)
            if (edged) WalkEnd.EDGE_THEN_WRAP else WalkEnd.WRAP
        }

        any { it.node.identity == stop.node.identity } -> WalkEnd.LOOP

        else -> {
            add(stop)
            null
        }
    }
}
