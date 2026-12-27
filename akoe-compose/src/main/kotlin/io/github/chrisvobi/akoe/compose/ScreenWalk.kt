package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.Walk
import io.github.chrisvobi.akoe.core.WalkEnd
import io.github.chrisvobi.akoe.core.numbered
import io.github.chrisvobi.akoe.core.quoted

/**
 * A walk of the screen, with assertions over what TalkBack recorded; they never move TalkBack again, and they check
 * the nodes on screen when the walk ended. A merging node's semantics are still read live, so change the screen only
 * after asserting. Each assertion returns the walk, so they chain. [assertSkips],
 * [assertOrder] and [assertStopsSpeak] need the whole window and fail unless the walk [end]ed with
 * [WalkEnd.EDGE_THEN_WRAP] or [WalkEnd.WRAP]. On a [WalkEnd.MAX_STEPS] walk they throw `AkoeEnvironmentError` instead,
 * because the step cap is a test setting, not an accessibility failure.
 */
class ScreenWalk internal constructor(private val walk: Walk, private val nodes: StopLookup) {
    /** Every stop TalkBack visited, from the top of the window when the walk is complete; see [Walk.stops]. */
    val stops: List<Stop> get() = walk.stops

    /** Why the walk stopped. */
    val end: WalkEnd get() = walk.end

    /** The stop in another window that ended the walk, for [WalkEnd.OTHER_WINDOW]. */
    val exit: Stop? get() = walk.exit

    /**
     * Fails unless TalkBack stopped at a node [matcher] matches. The failure guesses a likely cause from the Compose
     * semantics, e.g. a clickable node with no label; it is a heuristic, not TalkBack's own reasoning.
     */
    fun assertReaches(matcher: SemanticsMatcher): ScreenWalk = apply { stopFor(matcher) }

    /**
     * Fails if TalkBack stopped at a node [matcher] matches. It also fails if no node matched [matcher] now or at any
     * stop of the walk, because then it proves nothing. A node that scrolled away is matched against the unmerged tree
     * only, so a matcher that needs merged semantics (text plus click action) does not find it.
     */
    fun assertSkips(matcher: SemanticsMatcher): ScreenWalk = apply {
        requireComplete("assertSkips")
        if (!nodes.exists(matcher, stops)) {
            fail("No node matched ${matcher.description} during the walk, so Akoe cannot tell it was skipped.")
        }
        val at = stops.indexOfFirst { nodes.matches(it, matcher) }
        if (at >= 0) fail("TalkBack stopped at ${matcher.description} (stop ${at + 1}), expected it to skip it.")
    }

    /** Fails unless TalkBack reached nodes matching [matchers] in this order; other stops may come between them. */
    fun assertOrder(vararg matchers: SemanticsMatcher): ScreenWalk = apply {
        require(matchers.size >= 2) { "assertOrder needs at least two matchers, got ${matchers.size}" }
        requireComplete("assertOrder")
        val at = matchers.map { matcher -> stops.indexOf(stopFor(matcher)) }
        if (at.zipWithNext().any { (before, after) -> before >= after }) {
            val expected = matchers.joinToString(", ") { it.description }
            fail("Expected TalkBack to reach $expected in this order, it reached them at stops ${at.map { it + 1 }}.")
        }
    }

    /**
     * Fails unless [texts] has one text for every stop of the whole walk, in order, and each stop says its text as a
     * whole piece (see [Stop.says]). To check only some stops, use [stopFor] with [assertSpeech].
     */
    fun assertStopsSpeak(vararg texts: String): ScreenWalk = apply {
        requireComplete("assertStopsSpeak")
        if (stops.size != texts.size) {
            fail(
                "Expected the walk's stops to say ${texts.toList().quoted()}, but assertStopsSpeak needs one text " +
                    "for every stop of the walk (texts: ${texts.size}, stops: ${stops.size}). To check a single " +
                    "stop, use stopFor(matcher).assertSpeech(text).",
            )
        }
        if (stops.zip(texts).any { (stop, text) -> !stop.says(text) }) {
            fail("Expected the walk's stops to say ${texts.toList().quoted()}, one text per stop.")
        }
    }

    /**
     * Fails unless TalkBack went round the window and came back without its focus moving to another window, e.g. from
     * a dialog to the screen behind it.
     */
    fun assertStaysInWindow(): ScreenWalk = apply {
        left?.let { fail("Expected TalkBack to stay in the window, it $it.") }
        requireComplete("assertStaysInWindow")
    }

    /** The first stop at a node [matcher] matches; fails if TalkBack never stopped at one. */
    fun stopFor(matcher: SemanticsMatcher): Stop = stops.firstOrNull { nodes.matches(it, matcher) } ?: fail(
        "TalkBack never stopped at ${matcher.description}." +
            (if (complete()) "" else " The walk did not cover the whole window.") +
            guess(matcher),
    )

    /**
     * Why the walk ended and what TalkBack said at each stop, one numbered line per stop, and the stop in another
     * window that ended it, to print or log.
     */
    override fun toString(): String =
        "The walk ended $end after ${stops.size} stops:\n" + stops.numbered(nodes::describe) +
            left?.let { "\nIt $it" }.orEmpty()

    private val left: String?
        get() = exit?.let { "moved to another window: ${nodes.describe(it.node)}, saying ${it.speech.quoted()}" }

    private fun guess(matcher: SemanticsMatcher): String = nodes.skipCause(matcher, stops, complete())
        ?.let { "\nLikely cause (Akoe's guess from the Compose semantics, not TalkBack's): $it" }
        .orEmpty()

    private fun complete() = end == WalkEnd.EDGE_THEN_WRAP || end == WalkEnd.WRAP

    private fun requireComplete(assertion: String) {
        val needs = "$assertion needs a walk of the whole window"
        if (end == WalkEnd.MAX_STEPS) throw AkoeEnvironmentError("$needs; raise maxSteps.\n$this")
        if (!complete()) fail("$needs, but this one ended $end.")
    }

    private fun fail(message: String): Nothing = throw AkoeAssertionError("$message\n$this")
}

/**
 * Fails unless TalkBack said [utterances] at this stop, in this order, each as a whole piece (see [Stop.says]); it may
 * have said more around them.
 */
fun Stop.assertSpeech(vararg utterances: String): Stop = apply {
    require(utterances.isNotEmpty()) { "assertSpeech needs at least one utterance" }
    if (!says(*utterances)) {
        throw AkoeAssertionError(
            "Expected TalkBack to say ${utterances.toList().quoted()} in this order, it said ${speech.quoted()}.",
        )
    }
}
