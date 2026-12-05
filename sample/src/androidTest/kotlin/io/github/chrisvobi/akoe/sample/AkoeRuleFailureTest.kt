package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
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
        val file = File(context.filesDir, "akoe/Sample.fails.json").apply { delete() }
        val akoe = AkoeRule(createAndroidComposeRule<ListActivity>())
        val failing = object : Statement() {
            override fun evaluate() = akoe.session {
                focusOnTag("item-0")
                assertFocused(hasTestTag("item-1"))
            }
        }

        val error = assertThrows(AkoeAssertionError::class.java) {
            akoe.apply(failing, Description.createTestDescription("Sample", "fails")).evaluate()
        }

        val message = error.message!!
        assertTrue(message, message.startsWith("Expected TalkBack focus on TestTag = 'item-1'"))
        assertTrue(message, "\nTalkBack " in message && " on API " in message)
        val pull = "Pull it with: adb exec-out run-as ${context.packageName} cat ${file.path} > ${file.name}"
        assertTrue(message, message.endsWith(pull))
        val steps = JSONObject(file.readText()).getJSONArray("sessions").getJSONArray(0)
        assertEquals("wait for focus", steps.getJSONObject(steps.length() - 1).getString("action"))
    }
}
