package io.github.chrisvobi.akoe.compose

import androidx.compose.ui.test.SemanticsMatcher
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.Bounds
import io.github.chrisvobi.akoe.core.DriverClient
import io.github.chrisvobi.akoe.core.FocusedNode
import io.github.chrisvobi.akoe.core.Navigation
import io.github.chrisvobi.akoe.core.Stop
import io.github.chrisvobi.akoe.core.SwipeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSessionTest {

    private var focus: FocusedNode? = null
    private var read: () -> FocusedNode? = { focus }

    private val driver = object : DriverClient {
        override fun lastSeq() = error("unused")

        override fun events(afterSeq: Long) = error("unused")

        override fun swipe(direction: SwipeDirection, durationMs: Long) = error("unused")

        override fun doubleTap() = error("unused")

        override fun focused() = read()

        override fun focusByTestTag(tag: String) = error("unused")
    }

    private val back = FocusedNode(1, null, "app", "android.widget.Button", null, "Back", Bounds(0, 0, 1, 1), 0)
    private val delete = FocusedNode(2, "delete", "app", "android.view.View", "Delete", null, Bounds(0, 0, 1, 1), 0)

    private val fast = AkoeConfig(quietMs = 1, stepTimeoutMs = 300)

    private val session = ScreenSession(
        AkoeSession(driver, fast, {}, "app"),
        matches = { stop, matcher -> stop.node.viewId == matcher.description },
        exists = { _, _ -> false },
        describe = { "node ${it.identity}" },
        skipCause = { _, _ -> null },
    )

    private fun tag(tag: String) = SemanticsMatcher(tag) { false }

    private fun failure(assertion: () -> Unit): String =
        assertThrows(AkoeAssertionError::class.java, assertion).message!!

    @Test
    fun assertFocusedPassesOnTheSettledFocus() {
        focus = delete

        session.assertFocused(tag("delete"))
    }

    @Test
    fun assertFocusedNamesWhereFocusIsAndListsTheSteps() {
        focus = back

        assertEquals(
            "Expected TalkBack focus on delete, but it is on node 1.\n" +
                "TalkBack steps:\n" +
                "  1. wait for focus -> node 1",
            failure { session.assertFocused(tag("delete")) },
        )
    }

    @Test
    fun assertFocusedSaysWhenFocusIsInTheKeyboard() {
        focus = FocusedNode(3, null, "keyboard", null, "q", null, Bounds(0, 0, 1, 1), 5, isKeyboard = true)

        val message = failure { session.assertFocused(tag("delete")) }

        assertEquals(
            "Expected TalkBack focus on delete, but it is in the on-screen keyboard, on node 3.",
            message.lines()[0],
        )
    }

    @Test
    fun assertFocusedFailsWhenFocusKeepsMoving() {
        val moving = generateSequence(back) { if (it == back) delete else back }.iterator()
        read = { moving.next() }

        val message = failure { session.assertFocused(tag("delete")) }

        assertTrue(message, message.startsWith("Expected TalkBack focus on delete, but focus kept moving"))
    }

    @Test
    fun assertFocusedFailsWhenNothingHasFocus() {
        focus = null

        assertEquals(
            "Expected TalkBack focus on delete, but focus did not settle within AkoeConfig.stepTimeoutMs and " +
                "nothing has it now.\nTalkBack steps:\n" +
                "  1. wait for focus -> nothing has focus (focus did not settle)",
            failure { session.assertFocused(tag("delete")) },
        )
    }

    @Test
    fun navigateToAndWalkWindowWaitForFocusToSettleFirst() {
        read = { error("settled") }

        val settledFirst = { call: () -> Unit -> assertThrows(IllegalStateException::class.java, call).message }
        assertEquals("settled", settledFirst { session.navigateTo { true } })
        assertEquals("settled", settledFirst { session.walkWindow() })
    }

    @Test
    fun navigationAssertIsChecksTheStopAfterTheGesture() = with(session) {
        val toDelete = Navigation(moved = true, Stop(delete, listOf("Delete", "Button")))

        toDelete.assertIs(tag("delete"))
        assertEquals(
            "Expected the gesture to focus back, but TalkBack is on node 2, saying " +
                "[Delete, Button].\nNo TalkBack steps yet.",
            failure { toDelete.assertIs(tag("back")) },
        )
        assertEquals(
            "Expected the gesture to focus back, but nothing has TalkBack focus.\nNo TalkBack steps yet.",
            failure { Navigation(moved = false, stop = null).assertIs(tag("back")) },
        )
    }
}
