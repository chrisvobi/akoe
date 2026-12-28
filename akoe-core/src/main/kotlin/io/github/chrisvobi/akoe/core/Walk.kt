package io.github.chrisvobi.akoe.core

/** Why a walk stopped. */
enum class WalkEnd {
    /**
     * TalkBack paused at the end of the window, then wrapped to the start, or went round what is still on screen and
     * paused at the same place again without reaching a new stop. The usual end.
     */
    EDGE_THEN_WRAP,

    /** TalkBack went round from the start to the start again without pausing at an edge or reaching a new stop. */
    WRAP,

    /**
     * TalkBack goes round a few stops without the start or the edge among them. It is a loop only once TalkBack makes
     * the same move twice without reaching a new stop in between: after scrolling a list it can focus stops it visited
     * before, even the whole screen, and then go on to new ones.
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
    var wrapsNext = false
    var last = start.node
    var end: WalkEnd? = null
    var exit: Stop? = null
    val round = Round(start.node.identity)
    var steps = 0
    while (end == null && steps++ < maxSteps) {
        val step = next()
        val stop = step.stop
        if (stop == null) {
            end = WalkEnd.FOCUS_LOST
        } else if (step.moved || stop.node.identity != last.identity) {
            end = stops.arrive(stop, round, wrapped = wrapsNext && !step.scrolled())
            if (end == WalkEnd.OTHER_WINDOW) exit = stop
            paused = false
            wrapsNext = false
        } else {
            wrapsNext = step.isPauseAt(last)
            if (paused) {
                end = WalkEnd.STUCK
            } else if (step.isPause()) {
                if (round.pausesAgain()) end = WalkEnd.EDGE_THEN_WRAP else edgeAt = stops.size
            }
            paused = true
        }
        stop?.let { last = it.node }
    }
    if (end == WalkEnd.EDGE_THEN_WRAP) return Walk(stops.drop(edgeAt) + stops.take(edgeAt), end)
    return Walk(stops, end ?: WalkEnd.MAX_STEPS, exit)
}

// Why: after a scroll TalkBack can visit the whole screen again before new rows; only a round without any is the end.
internal class Round(start: Int? = null) {
    private val visited = setOfNotNull(start).toMutableSet()
    private val moves = mutableListOf<Pair<Int?, Int>>()
    private val pauses = mutableSetOf<Pair<Int?, Int?>>()
    private var from: Int? = null
    private var edge: Int? = null

    var at: Int? = start
        private set

    fun movesTo(identity: Int): List<Int?>? {
        val move = at to identity
        from = at
        at = identity
        if (visited.add(identity)) {
            moves.clear()
            edge = null
            return null
        }
        val before = moves.indexOf(move)
        moves += move
        return if (before == -1) null else moves.drop(before).map { it.first }
    }

    fun pausesAgain(): Boolean {
        edge = at
        return !pauses.add(from to at)
    }

    fun isEdge(identity: Int?) = identity != null && identity == edge
}

internal class Rewind(val top: Stop?, val missed: WalkEnd?, val exit: Stop? = null)

// Why: TalkBack's wrap after the edge does not scroll a list back, so a walk must start at the top.
internal fun rewind(from: Stop, maxSteps: Int, previous: () -> TimelineStep): Rewind {
    // Why: a leftover edge pause at the top makes the first "previous" wrap, so the rewind climbs back to its start.
    val round = Round()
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
                if (back.isPauseAt(top.node) || stalled) Rewind(top, null) else null.also { stalled = true }

            round.movesTo(stop.node.identity) != null -> Rewind(stop, WalkEnd.LOOP)

            else -> null.also {
                top = stop
                stalled = false
            }
        }
    }
    return result ?: Rewind(top, WalkEnd.MAX_STEPS)
}

// Why: the edge pause is silent (a late hint may land in it); a busy step that says something is only slow.
private fun TimelineStep.isPause() = !focusLeft() && (!timedOut || stop?.speech.isNullOrEmpty())

// Why: in a list that scrolls without an event TalkBack pauses too, but the focused row moves on the screen.
private fun TimelineStep.isPauseAt(node: FocusedNode) = isPause() && stop?.node?.bounds == node.bounds

internal fun TimelineStep.focusLeft() =
    events.any { it is JournalEvent.Focused && it.node.identity != stop?.node?.identity }

private fun TimelineStep.scrolled() = events.any { it is JournalEvent.Other && it.type == "scrolled" }

private fun MutableList<Stop>.arrive(stop: Stop, round: Round, wrapped: Boolean): WalkEnd? {
    val start = first().node
    if (stop.node.windowId != start.windowId) return WalkEnd.OTHER_WINDOW
    if (none { it.node.identity == stop.node.identity }) add(stop)
    val repeated = round.movesTo(stop.node.identity)
    return when {
        wrapped && stop.node.identity == start.identity -> WalkEnd.EDGE_THEN_WRAP.also { set(0, stop) }
        repeated == null -> null
        repeated.any(round::isEdge) -> WalkEnd.EDGE_THEN_WRAP
        start.identity in repeated -> WalkEnd.WRAP
        else -> WalkEnd.LOOP
    }
}
