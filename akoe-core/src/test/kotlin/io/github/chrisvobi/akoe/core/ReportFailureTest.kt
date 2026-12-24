package io.github.chrisvobi.akoe.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReportFailureTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val back = node(1)
    private val steps = listOf(
        TimelineStep(
            "swipe right",
            10,
            20,
            true,
            Stop(back, listOf("Back")),
            false,
            listOf(JournalEvent.Focused(4, 900, back), JournalEvent.Speech(5, 950, "Back", "u")),
        ),
    )

    private fun report(failure: Throwable, timelines: List<List<TimelineStep>> = listOf(steps)) = reportFailure(
        failure,
        timelines,
        listOf(folder.root.resolve("akoe/Test.method.json") to "Pull it with: adb pull"),
        "TalkBack 16.0 on API 36",
    )

    @Test
    fun anAssertionFailureGetsTheDeviceAndTheTimelineFile() {
        val failure = AkoeAssertionError("Expected X.")

        val report = report(failure)

        val file = folder.root.resolve("akoe/Test.method.json")
        assertTrue(report is AkoeAssertionError)
        assertEquals(
            "Expected X.\nTalkBack 16.0 on API 36.\nFull timeline: ${file.path}\nPull it with: adb pull",
            report.message,
        )
        assertEquals(failure.stackTrace.toList(), report.stackTrace.toList())
        val json = JSONObject(file.readText())
        assertEquals("TalkBack 16.0 on API 36", json.getString("device"))
        val step = json.getJSONArray("sessions").getJSONArray(0).getJSONObject(0)
        assertEquals("swipe right", step.getString("action"))
        assertEquals("Back", step.getJSONObject("stop").getJSONArray("speech").getString(0))
        assertFalse(step.has("error"))
        assertFalse(step.getJSONObject("stop").getJSONObject("node").getBoolean("isKeyboard"))
        val focused = step.getJSONArray("events").getJSONObject(0).getJSONObject("node")
        assertFalse(focused.has("isKeyboard") || focused.has("isCompose"))
        val speech = step.getJSONArray("events").getJSONObject(1)
        assertEquals("Speech", speech.getString("type"))
        assertEquals(950, speech.getLong("elapsedRealtimeMs"))
    }

    @Test
    fun aTimelineFileNameIsShortReadableAndUniquePerTest() {
        val method = "openingAddTaskFocusesTheTitleAndCancelReturnsToTheButton"

        val parameterized = timelineFileName("com.app.Test", "method[a b]")
        assertTrue(parameterized, Regex("""Test\.method_a_b_-[0-9a-f]+\.json""").matches(parameterized))
        val names = listOf(
            timelineFileName("com.app.AddTaskCardTalkBackTest", method),
            timelineFileName("com.app.AddTaskCardTalkBackTest", method + "2"),
            timelineFileName("com.app.two.AddTaskCardTalkBackTest", method),
        )
        assertEquals(names, names.distinct())
        assertTrue("$names", names.all { it.length <= 60 && it.startsWith("AddTaskCardTalkBackTest.openingAddTask") })
    }

    @Test
    fun anEnvironmentErrorStaysOneAndKeepsItsCause() {
        val cause = IllegalStateException("io")

        val report = report(AkoeEnvironmentError("Driver gone.", cause))

        assertTrue(report is AkoeEnvironmentError)
        assertSame(cause, report.cause)
        assertTrue(report.message!!.startsWith("Driver gone.\nTalkBack 16.0 on API 36.\nFull timeline: "))
    }

    @Test
    fun otherFailuresAndFailuresWithoutStepsComeBackUnchanged() {
        val other = AssertionError("plain")
        val early = AkoeEnvironmentError("TalkBack missing.")

        assertSame(other, report(other))
        assertSame(early, report(early, listOf(emptyList())))
        assertFalse(folder.root.resolve("akoe").exists())
    }

    @Test
    fun aTimelineThatCannotBeWrittenIsSaidInTheMessage() {
        folder.root.resolve("akoe").writeText("a file where the folder should be")

        val report = report(AkoeAssertionError("Expected X."))

        assertTrue(report.message, report.message!!.contains("Could not write the timeline to "))
    }

    @Test
    fun aTimelineThatCannotBeWrittenGoesToTheNextPlace() {
        folder.root.resolve("blocked").writeText("a file where the folder should be")
        val fallback = folder.root.resolve("files/akoe/Test.method.json")

        val report = reportFailure(
            AkoeAssertionError("Expected X."),
            listOf(steps),
            listOf(
                folder.root.resolve("blocked/akoe/Test.method.json") to "Gradle copies it.",
                fallback to "Pull it with: run-as",
            ),
            "TalkBack 7.2 on API 26",
        )

        val lines = report.message!!.lines()
        assertEquals(listOf("Expected X.", "TalkBack 7.2 on API 26."), lines.take(2))
        assertTrue(lines[2], lines[2].startsWith("Could not write the timeline to "))
        assertEquals(listOf("Full timeline: ${fallback.path}", "Pull it with: run-as"), lines.drop(3))
        assertTrue(fallback.exists())
    }
}
