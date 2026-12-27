package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Navigation
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.quoted
import io.github.chrisvobi.akoe.core.transcript

/**
 * Drives real TalkBack one gesture at a time and checks where its focus lands, with Compose matchers. Every
 * gesture waits for TalkBack to settle. Get one from `AkoeRule.session`.
 */
class ScreenSession internal constructor(private val session: AkoeSession, private val nodes: StopLookup) {
    /** The node that has TalkBack's focus now, in any window, or null. It does not wait for focus to settle. */
    fun currentFocus(): FocusedNode? = session.currentFocus()

    /** Swipes right: TalkBack's "next item". */
    fun navigateNext(): Navigation = session.navigateNext()

    /** Swipes left: TalkBack's "previous item". */
    fun navigatePrevious(): Navigation = session.navigatePrevious()

    /**
     * Double-taps: TalkBack activates the focused node. Throws `AkoeEnvironmentError` if TalkBack does not click a node
     * with a click action, or if focus is no longer where the last swipe or focus check left it. After the test moves
     * focus itself, e.g. by opening a screen, call [assertFocused] first.
     */
    fun activate() = session.activate()

    /**
     * Moves TalkBack's focus straight to the node with this test tag, to set up a scenario. It bypasses
     * TalkBack's traversal, so it proves nothing about whether a user can reach the node. The app must set
     * `Modifier.semantics { testTagsAsResourceId = true }` on a parent of the node, and that does not reach into
     * dialogs; without it, swipe there with [navigateTo]. Throws `AkoeEnvironmentError` if no node has the tag or the
     * node does not take focus.
     */
    fun focusOnTag(tag: String) = session.focusOnTag(tag)

    /**
     * Waits for TalkBack to settle on a node and speak it, and returns that stop if [predicate] accepts it, else swipes
     * "next" until TalkBack stops at a node it accepts, and returns that stop. The first stop's speech is all TalkBack
     * has said since it focused the node. To go on from a match to the next one, call [navigateNext] first. Fails if
     * TalkBack makes the same move between two nodes again, is stuck, or [maxSteps] swipes pass.
     */
    fun navigateTo(maxSteps: Int = 100, predicate: (Stop) -> Boolean): Stop {
        session.settledFocus()
        return session.navigateTo(maxSteps, predicate)
    }

    /**
     * Waits for TalkBack's focus to settle, then walks the window that has it, e.g. a dialog, like
     * `AkoeRule.walkScreen`: "previous" back to its top, then "next" until TalkBack wraps. It reads the screen when the
     * walk ends, so Compose not going idle then is an `AkoeEnvironmentError`.
     */
    fun walkWindow(maxSteps: Int = 100): ScreenWalk {
        // Why: right after activate() opens a dialog, focus can still be on the screen behind it.
        session.settledFocus()
        return ScreenWalk(session.walkWindow(maxSteps), nodes.forWalk())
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
                    "${nodes.describe(node)}.",
            )
        }
        if (!nodes.matches(Stop(node, emptyList()), matcher)) {
            fail("$expected, but it is on ${nodes.describe(node)}.")
        }
    }

    /** Fails unless TalkBack's focus after this gesture is on a node [matcher] matches. */
    fun Navigation.assertIs(matcher: SemanticsMatcher): Navigation = apply {
        val at = stop ?: fail("Expected the gesture to focus ${matcher.description}, but nothing has TalkBack focus.")
        if (!nodes.matches(at, matcher)) {
            fail(
                "Expected the gesture to focus ${matcher.description}, but TalkBack is on " +
                    "${nodes.describe(at.node)}, saying ${at.speech.quoted()}.",
            )
        }
    }

    private fun fail(message: String): Nothing =
        throw AkoeAssertionError("$message\n${session.timeline.transcript(nodes::describe)}")
}
