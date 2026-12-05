package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.Walk
import io.github.chrisvobi.akoe.core.WalkEnd
import io.github.chrisvobi.akoe.core.numbered

/**
 * A walk of the screen, with assertions over what TalkBack recorded; they never move TalkBack again. Each assertion
 * returns the walk, so they chain. [assertSkips], [assertOrder] and [assertStopsSpeak] need the whole window and fail
 * unless the walk [end]ed with [WalkEnd.EDGE_THEN_WRAP] or [WalkEnd.WRAP]. On a [WalkEnd.MAX_STEPS] walk they throw
 * `AkoeEnvironmentError` instead, because the step cap is a test setting, not an accessibility failure.
 */
class ScreenWalk internal constructor(
    private val walk: Walk,
    private val matches: (Stop, SemanticsMatcher) -> Boolean,
    private val exists: (SemanticsMatcher, List<Stop>) -> Boolean,
    private val describe: (FocusedNode) -> String,
    private val skipCause: (SemanticsMatcher, List<Stop>) -> String?,
) {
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
        if (!exists(matcher, stops)) {
            fail("No node matched ${matcher.description} during the walk, so Akoe cannot tell it was skipped.")
        }
        val at = stops.indexOfFirst { matches(it, matcher) }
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

    /** Fails unless the walk has exactly one stop per text, each saying its text as one utterance. */
    fun assertStopsSpeak(vararg texts: String): ScreenWalk = apply {
        requireComplete("assertStopsSpeak")
        if (stops.size != texts.size || stops.zip(texts).any { (stop, text) -> text !in stop.speech }) {
            fail("Expected the walk's stops to say ${texts.toList()}, one text per stop.")
        }
    }

    /**
     * Fails unless TalkBack went round the window and came back without its focus moving to another window, e.g. from
     * a dialog to the screen behind it.
     */
    fun assertStaysInWindow(): ScreenWalk = apply {
        exit?.let {
            fail(
                "Expected TalkBack to stay in the window, it moved to another window: ${describe(it.node)}, " +
                    "saying ${it.speech}.",
            )
        }
        requireComplete("assertStaysInWindow")
    }

    /** The first stop at a node [matcher] matches; fails if TalkBack never stopped at one. */
    fun stopFor(matcher: SemanticsMatcher): Stop = stops.firstOrNull { matches(it, matcher) } ?: fail(
        "TalkBack never stopped at ${matcher.description}." +
            (if (complete()) "" else " The walk did not cover the whole window.") +
            guess(matcher),
    )

    private fun guess(matcher: SemanticsMatcher): String = skipCause(matcher, stops)
        ?.let { "\nLikely cause (Akoe's guess from the Compose semantics, not TalkBack's): $it" }
        .orEmpty()

    private fun complete() = end == WalkEnd.EDGE_THEN_WRAP || end == WalkEnd.WRAP

    private fun requireComplete(assertion: String) {
        val needs = "$assertion needs a walk of the whole window"
        if (end == WalkEnd.MAX_STEPS) throw AkoeEnvironmentError(withStops("$needs; raise maxSteps."))
        if (!complete()) fail("$needs, but this one ended $end.")
    }

    private fun fail(message: String): Nothing = throw AkoeAssertionError(withStops(message))

    private fun withStops(message: String) =
        "$message\nThe walk ended $end after ${stops.size} stops:\n" + stops.numbered(describe)
}

/** Fails unless TalkBack said [utterances] at this stop, in this order; it may have said more around them. */
fun Stop.assertSpeech(vararg utterances: String): Stop = apply {
    require(utterances.isNotEmpty()) { "assertSpeech needs at least one utterance" }
    val said = speech.iterator()
    if (!utterances.all { expected -> said.asSequence().any { it == expected } }) {
        throw AkoeAssertionError("Expected TalkBack to say ${utterances.toList()} in this order, it said $speech.")
    }
}
