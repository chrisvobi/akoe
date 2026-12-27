package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportTest {

    private val bounds = Bounds(0, 0, 1, 1)
    private val back = FocusedNode(1, "back", "app", "android.widget.Button", null, "Back", bounds, 0)
    private val icon = FocusedNode(2, null, "app", "android.view.View", null, null, bounds, 0)

    private fun step(action: String, stop: Stop?, moved: Boolean = true, timedOut: Boolean = false) =
        TimelineStep(action, 0, 1, moved, stop, timedOut, emptyList())

    @Test
    fun describeNamesTextDescriptionAndIdOrElseTheClass() {
        assertEquals("contentDescription \"Back\", testTag 'back'", back.describe())
        assertEquals("a node with no text (android.view.View)", icon.describe())
        assertEquals("text \"q\", in the on-screen keyboard", icon.copy(text = "q", isKeyboard = true).describe())
        assertEquals(
            "text \"OK\", viewId 'com.example:id/ok'",
            icon.copy(text = "OK", viewId = "com.example:id/ok").describe(),
        )
    }

    @Test
    fun numberedListsWhatEachStopSaidOrItsNode() {
        assertEquals(
            "  1. [\"Back\", \"Button\"]\n  2. a node with no text (android.view.View)",
            listOf(Stop(back, listOf("Back", "Button")), Stop(icon, emptyList())).numbered(),
        )
    }

    @Test
    fun transcriptShowsEveryKindOfStep() {
        val steps = listOf(
            step("swipe right", Stop(back, listOf("Back", "Button"))),
            step("swipe right", Stop(back, emptyList()), moved = false),
            step("double tap", null, timedOut = true).copy(events = listOf(JournalEvent.FocusCleared(1, 0))),
            step("double tap again", Stop(back, emptyList()), timedOut = true),
            step("swipe right", Stop(back, emptyList()), timedOut = true),
            step("focus delete", null).copy(error = "No node has testTag 'delete'."),
        )

        assertEquals(
            """
            TalkBack steps:
              1. swipe right -> ["Back", "Button"]
              2. swipe right -> focus stayed, contentDescription "Back", testTag 'back'
              3. double tap -> nothing has focus (TalkBack did not go quiet in time)
              4. double tap again -> contentDescription "Back", testTag 'back' (TalkBack did not react)
              5. swipe right -> contentDescription "Back", testTag 'back' (TalkBack said nothing in time)
              6. focus delete -> failed: No node has testTag 'delete'.
            """.trimIndent(),
            steps.transcript(),
        )
    }

    @Test
    fun transcriptShowsANodeWithoutANameByWhatTalkBackLastSaidThere() {
        val steps = listOf(
            step("swipe right", Stop(icon, listOf("Search", "Button"))),
            step("swipe right", Stop(back, listOf("Back"))),
            step("swipe left", Stop(icon, listOf("Search, 2 filters", "Button"))),
            step("double tap", Stop(icon, emptyList()), moved = false),
            step("wait for focus", Stop(icon.copy(identity = 3), emptyList())),
        )

        val lines = steps.transcript().lines()

        assertEquals("  4. double tap -> [\"Search, 2 filters\", \"Button\"]", lines[4])
        assertEquals("  5. wait for focus -> a node with no text (android.view.View)", lines[5])
    }

    @Test
    fun transcriptKeepsTheLastTenStepsWithTheirNumbers() {
        val steps = (1..12).map { step("swipe right", Stop(back, listOf("Back $it"))) }

        val lines = steps.transcript().lines()

        assertEquals("The last 10 of 12 TalkBack steps:", lines.first())
        assertEquals("  3. swipe right -> [\"Back 3\"]", lines[1])
        assertEquals("  12. swipe right -> [\"Back 12\"]", lines.last())
        assertEquals("No TalkBack steps yet.", emptyList<TimelineStep>().transcript())
    }
}
