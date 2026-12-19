package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<FormActivity>())

    @Test
    fun aWalkEndsWhereTalkBackMovesIntoTheKeyboardAndFocusThereIsNotTheApp() {
        assumeTrue(
            "TalkBack before 16 (7.2, 12.2) never moves from a text field into the keyboard",
            (talkBackMajor() ?: 16) >= 16,
        )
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
