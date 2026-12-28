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

internal fun walk(start: Stop, maxSteps: Int, canScrollDown: () -> Boolean, next: () -> TimelineStep): Walk {
    require(maxSteps > 0) { "maxSteps must be positive, was $maxSteps" }
    val stops = mutableListOf(start)
    var edgeAt = 0
    var paused = false
    var atEnd = false
    var last = start.node
    var end: WalkEnd? = null
    val round = Round(start.node.identity)
    val steps = mutableListOf<TimelineStep>()
    while (end == null && steps.size < maxSteps) {
        val step = next().also(steps::add)
        val stop = step.stop
        if (stop == null) {
            end = WalkEnd.FOCUS_LOST
        } else if (step.moved || stop.node.identity != last.identity) {
            atEnd = atEnd && !steps.mayGoOn()
            end = stops.arrive(stop, round, walked = if (atEnd) edgeAt else 0)
            paused = false
        } else {
            atEnd = step.isBottom(last, canScrollDown)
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
    return Walk(stops, end ?: WalkEnd.MAX_STEPS, steps.last().stop.takeIf { end == WalkEnd.OTHER_WINDOW })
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
            pauses.clear()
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

// Why: TalkBack pauses on a bar that stays on screen while the list under it is still scrolled down.
private fun Round.isTop(paused: Boolean, canScrollUp: () -> Boolean) = (paused && !canScrollUp()) || pausesAgain()

private fun Round.loopsAt(identity: Int) = movesTo(identity)?.none(::isEdge) ?: false

internal class Rewind(val top: Stop?, val missed: WalkEnd?, val exit: Stop? = null)

// Why: TalkBack's wrap after the edge does not scroll a list back, so a walk must start at the top.
internal fun rewind(from: Stop, maxSteps: Int, canScrollUp: () -> Boolean, previous: () -> TimelineStep): Rewind {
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
                if (round.isTop(back.isPauseAt(top.node) || stalled, canScrollUp)) {
                    Rewind(top, null)
                } else {
                    null.also { stalled = true }
                }

            round.loopsAt(stop.node.identity) -> Rewind(stop, WalkEnd.LOOP)

            else -> null.also {
                top = stop
                stalled = false
            }
        }
    }
    return result ?: Rewind(top, WalkEnd.MAX_STEPS)
}

private fun MutableList<Stop>.arrive(stop: Stop, round: Round, walked: Int): WalkEnd? {
    val start = first().node
    if (stop.node.windowId != start.windowId) return WalkEnd.OTHER_WINDOW
    val known = indexOfFirst { it.node.identity == stop.node.identity }
    if (known == -1) add(stop)
    val repeated = round.movesTo(stop.node.identity)
    return when {
        known in 0 until walked -> WalkEnd.EDGE_THEN_WRAP.also { if (known == 0) set(0, stop) }
        repeated == null -> null
        repeated.any(round::isEdge) -> WalkEnd.EDGE_THEN_WRAP
        start.identity in repeated -> WalkEnd.WRAP
        else -> WalkEnd.LOOP
    }
}
