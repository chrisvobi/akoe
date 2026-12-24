package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.timelineFileName
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import java.io.File

@RunWith(AndroidJUnit4::class)
class AkoeRuleFailureTest {

    @Test
    fun aFailedTestSavesItsTimelineAndSaysHowToPullIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val dir = File(outputDir ?: context.filesDir.path, "akoe")
        val file = dir.resolve(timelineFileName("Sample", "fails")).apply { delete() }
        val akoe = AkoeRule(createAndroidComposeRule<ListActivity>())
        val failing = object : Statement() {
            override fun evaluate() = akoe.session {
                focusOnTag("item-0")
                navigateNext()
                activate()
                assertFocused(hasTestTag("item-0"))
            }
        }

        val error = assertThrows(AkoeAssertionError::class.java) {
            akoe.apply(failing, Description.createTestDescription("Sample", "fails")).evaluate()
        }

        val message = error.message!!
        assertTrue(message, message.startsWith("Expected TalkBack focus on TestTag = 'item-0'"))
        assertTrue(message, "\nTalkBack " in message && " on API " in message)
        val pull = if (outputDir != null) {
            "connectedAndroidTest copies it to build/outputs/connected_android_test_additional_output/."
        } else {
            "Pull it with: adb exec-out run-as ${context.packageName} cat ${file.path} > ${file.name}"
        }
        assertTrue(message, message.endsWith("\nFull timeline: ${file.path}\n$pull"))
        val steps = JSONObject(file.readText()).getJSONArray("sessions").getJSONArray(0)
        val last = List(3) { steps.getJSONObject(steps.length() - 3 + it) }
        assertEquals(listOf("swipe right", "double tap", "wait for focus"), last.map { it.getString("action") })
        val events = last[1].getJSONArray("events")
        val clicked = List(events.length()) { events.getJSONObject(it) }.filter { it.getString("type") == "Clicked" }
        assertEquals(listOf("item-1"), clicked.map { it.getJSONObject("node").getString("viewId") })
    }
}
