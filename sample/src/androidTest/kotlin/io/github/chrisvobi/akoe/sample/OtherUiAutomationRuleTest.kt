package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OtherUiAutomationRuleTest {

    // Why: GrantPermissionRule makes this call before each test, and it turns TalkBack off.
    @get:Rule(order = 0)
    val other = object : ExternalResource() {
        override fun before() {
            InstrumentationRegistry.getInstrumentation().uiAutomation
        }
    }

    @get:Rule(order = 1)
    val akoe = AkoeRule(createAndroidComposeRule<ListActivity>())

    @Test
    fun theFirstTestDrivesTalkBack() {
        assertSwipesMoveFocus(akoe)
    }

    @Test
    fun theSecondTestDrivesTalkBack() {
        assertSwipesMoveFocus(akoe)
    }

    @Test
    fun turningTalkBackOffDuringATestIsAnEnvironmentError() {
        InstrumentationRegistry.getInstrumentation().uiAutomation

        val error = assertThrows(AkoeEnvironmentError::class.java) { akoe.session { } }

        assertTrue(error.message, "@get:Rule(order = 0)" in error.message!!)
    }
}

internal fun assertSwipesMoveFocus(akoe: AkoeRule) = akoe.session {
    focusOnTag("item-0")
    navigateNext().assertIs(hasTestTag("item-1"))
}
