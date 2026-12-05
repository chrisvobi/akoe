package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Navigation
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.transcript

/**
 * Drives real TalkBack one gesture at a time and checks where its focus lands, with Compose matchers. Every
 * gesture waits for TalkBack to settle. Get one from `AkoeRule.session`.
 */
class ScreenSession internal constructor(
    private val session: AkoeSession,
    private val matches: (Stop, SemanticsMatcher) -> Boolean,
    private val exists: (SemanticsMatcher, List<Stop>) -> Boolean,
    private val describe: (FocusedNode) -> String,
    private val skipCause: (SemanticsMatcher, List<Stop>) -> String?,
) {
    /** The node that has TalkBack's focus now, in any window, or null. It does not wait for focus to settle. */
    fun currentFocus(): FocusedNode? = session.currentFocus()

    /** Swipes right: TalkBack's "next item". */
    fun navigateNext(): Navigation = session.navigateNext()

    /** Swipes left: TalkBack's "previous item". */
    fun navigatePrevious(): Navigation = session.navigatePrevious()

    /** Double-taps: TalkBack activates the focused node. */
    fun activate() = session.activate()

    /**
     * Moves TalkBack's focus straight to the node with this test tag, to set up a scenario. It bypasses
     * TalkBack's traversal, so it proves nothing about whether a user can reach the node. Throws
     * `AkoeEnvironmentError` if no node has the tag or the node does not take focus.
     */
    fun focusOnTag(tag: String) = session.focusOnTag(tag)

    /**
     * Waits for TalkBack's focus to settle, then swipes "next" until TalkBack stops at a node [predicate] accepts, and
     * returns that stop. Fails if TalkBack comes back to a node it already visited, is stuck, or [maxSteps] swipes
     * pass.
     */
    fun navigateTo(maxSteps: Int = 100, predicate: (Stop) -> Boolean): Stop {
        session.settledFocus()
        return session.navigateTo(maxSteps, predicate)
    }

    /**
     * Waits for TalkBack's focus to settle, then walks the window that has it, e.g. a dialog, like
     * `AkoeRule.walkScreen`: "previous" back to its top, then "next" until TalkBack wraps.
     */
    fun walkWindow(maxSteps: Int = 100): ScreenWalk {
        // Why: right after activate() opens a dialog, focus can still be on the screen behind it.
        session.settledFocus()
        return ScreenWalk(session.walkWindow(maxSteps), matches, exists, describe, skipCause)
    }

    /**
     * Waits until TalkBack's focus stays on one node, then fails unless [matcher] matches it. TalkBack has no focus for
     * a moment after a window closes, so this waits for it to land instead of reading focus once. Focus that keeps
     * moving for `AkoeConfig.stepTimeoutMs` fails too, and so does focus in the on-screen keyboard.
     */
    fun assertFocused(matcher: SemanticsMatcher) {
        val expected = "Expected TalkBack focus on ${matcher.description}"
        val focus = session.settledFocus()
        val node = focus.node
            ?: fail("$expected, but focus did not settle within AkoeConfig.stepTimeoutMs and nothing has it now.")
        if (!focus.settled) {
            fail(
                "$expected, but focus kept moving and did not settle within AkoeConfig.stepTimeoutMs. It was last on " +
                    "${describe(node)}.",
            )
        }
        if (node.isKeyboard) fail("$expected, but it is in the on-screen keyboard, on ${describe(node)}.")
        if (!matches(Stop(node, emptyList()), matcher)) fail("$expected, but it is on ${describe(node)}.")
    }

    /** Fails unless TalkBack's focus after this gesture is on a node [matcher] matches. */
    fun Navigation.assertIs(matcher: SemanticsMatcher): Navigation = apply {
        val at = stop ?: fail("Expected the gesture to focus ${matcher.description}, but nothing has TalkBack focus.")
        if (!matches(at, matcher)) {
            fail(
                "Expected the gesture to focus ${matcher.description}, but TalkBack is on ${describe(at.node)}, " +
                    "saying ${at.speech}.",
            )
        }
    }

    private fun fail(message: String): Nothing =
        throw AkoeAssertionError("$message\n${session.timeline.transcript(describe)}")
}
