package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.WalkEnd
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

    @Test
    fun aWalkEndsWhereTalkBackMovesIntoTheKeyboard() {
        val walk = akoe.session {
            focusOnTag("name")
            activate()
            walkWindow()
        }

        assertEquals(WalkEnd.OTHER_WINDOW, walk.end)
        walk.assertReaches(hasTestTag("submit"))
        val key = walk.exit!!
        assertTrue("$key", key.node.isKeyboard)
        assertFalse(akoe.matches(key, SemanticsMatcher("any node") { true }))
    }

    @Test
    fun assertFocusedFailsWhenFocusIsInTheKeyboard() {
        val error = assertThrows(AkoeAssertionError::class.java) {
            akoe.session {
                focusOnTag("name")
                activate()
                navigateTo { it.node.isKeyboard }
                assertFocused(hasTestTag("submit"))
            }
        }

        val expected = "Expected TalkBack focus on TestTag = 'submit', but it is in the on-screen keyboard"
        assertTrue(error.message, error.message!!.startsWith(expected))
    }
}
