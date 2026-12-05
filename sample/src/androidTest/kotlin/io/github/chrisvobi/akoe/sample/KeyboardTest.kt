package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<FormActivity>())

    // Why: a keyboard left open moves TalkBack focus in the next test; Back only starts closing it, so races remain.
    @After
    fun closeTheKeyboard() {
        AkoeDevice.shell("input keyevent KEYCODE_BACK")
    }

    @Test
    fun aWalkEndsWhereTalkBackMovesIntoTheKeyboardAndFocusThereIsNotTheApp() {
        akoe.session {
            focusOnTag("name")
            activate()

            val walk = walkWindow()

            assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
            walk.assertReaches(hasTestTag("submit"))
            val key = walk.exit!!
            assertTrue("$key", key.node.isKeyboard)
            assertFalse(akoe.matches(key, SemanticsMatcher("any node") { true }))
            val error = assertThrows(AkoeAssertionError::class.java) { assertFocused(hasTestTag("submit")) }
            assertTrue(error.message, ", in the on-screen keyboard." in error.message!!.lines().first())
        }
    }
}
