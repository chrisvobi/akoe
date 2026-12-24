package io.github.chrisvobi.akoe.sample

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.compose.AkoeRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiDeviceBeforeAkoeRuleTest {

    // Why: GrantPermissionRule makes the first call; UiDevice, with the flag the README recommends, makes the others.
    @get:Rule(order = 0)
    val other = object : ExternalResource() {
        override fun before() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation
            val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            val info = automation.serviceInfo
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = info
        }
    }

    @get:Rule(order = 1)
    val akoe = AkoeRule(createAndroidComposeRule<ListActivity>())

    @Test
    fun akoeStillStartsTalkBack() {
        akoe.session {
            focusOnTag("item-0")
            navigateNext().assertIs(hasTestTag("item-1"))
        }
    }
}
