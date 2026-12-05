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
import org.junit.Test

class ScreenSessionTest {

    private val unused = object : DriverClient {
        override fun lastSeq() = error("unused")

        override fun events(afterSeq: Long) = error("unused")

        override fun swipe(direction: SwipeDirection, durationMs: Long) = error("unused")

        override fun doubleTap() = error("unused")

        override fun focused() = error("unused")

        override fun focusByTestTag(tag: String) = error("unused")
    }

    private val back = FocusedNode(1, null, "app", "android.widget.Button", null, "Back", Bounds(0, 0, 1, 1), 0)
    private val delete = FocusedNode(2, "delete", "app", "android.view.View", "Delete", null, Bounds(0, 0, 1, 1), 0)

    private var focus: FocusedNode? = back

    private val session = ScreenSession(
        AkoeSession(unused, AkoeConfig(), {}, "app"),
        matches = { stop, matcher -> stop.node.viewId == matcher.description },
        exists = { false },
        settledFocus = { focus },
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
    fun assertFocusedNamesWhereFocusIs() {
        assertEquals(
            "Expected TalkBack focus on delete, but it is on contentDescription \"Back\".",
            failure { session.assertFocused(tag("delete")) },
        )
    }

    @Test
    fun assertFocusedFailsWhenNothingHasFocus() {
        focus = null

        assertEquals(
            "Expected TalkBack focus on delete, but nothing has TalkBack focus.",
            failure { session.assertFocused(tag("delete")) },
        )
    }

    @Test
    fun navigateToAndWalkWindowWaitForFocusToSettleFirst() {
        val settling = ScreenSession(
            AkoeSession(unused, AkoeConfig(), {}, "app"),
            matches = { _, _ -> false },
            exists = { false },
            settledFocus = { error("settled") },
        )

        val settledFirst = { call: () -> Unit -> assertThrows(IllegalStateException::class.java, call).message }
        assertEquals("settled", settledFirst { settling.navigateTo { true } })
        assertEquals("settled", settledFirst { settling.walkWindow() })
    }

    @Test
    fun navigationAssertIsChecksTheStopAfterTheGesture() = with(session) {
        val toDelete = Navigation(moved = true, Stop(delete, listOf("Delete", "Button")))

        toDelete.assertIs(tag("delete"))
        assertEquals(
            "Expected the gesture to focus back, but TalkBack is on text \"Delete\", testTag 'delete', saying " +
                "[Delete, Button].",
            failure { toDelete.assertIs(tag("back")) },
        )
        assertEquals(
            "Expected the gesture to focus back, but nothing has TalkBack focus.",
            failure { Navigation(moved = false, stop = null).assertIs(tag("back")) },
        )
    }
}
