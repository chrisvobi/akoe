package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionAssertionsTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<DialogActivity>())

    @Test
    fun theDeleteDialogKeepsFocusInside() {
        akoe.session {
            focusOnTag("delete")
            activate()

            walkWindow().assertStaysInWindow().assertStopsSpeak("Are you sure?", "Cancel", "Confirm")
        }
    }

    @Test
    fun navigateToFindsTheNodeThatHasFocusWhenTheScreenOpens() {
        akoe.session {
            // Why: one swipe goes past Back, so this passes only if Akoe looks before it swipes.
            navigateTo(maxSteps = 1) { it.says("Back", "Button") }
            assertFocused(hasTestTag("back"))
        }
    }

    @Test
    fun navigationLandsOnTheDialogButtons() {
        akoe.session {
            focusOnTag("delete")
            activate()

            navigateTo { it.says("Cancel") }
            navigateNext().assertIs(hasText("Confirm"))
        }
    }

    @Test
    @KnownIssue("When the dialog closes, TalkBack moves focus to the first element, Back, not to Delete")
    fun cancelingTheDialogReturnsFocusToDelete() {
        akoe.session {
            focusOnTag("delete")
            activate()
            navigateTo { it.says("Cancel") }
            activate()

            assertFocused(hasTestTag("delete"))
        }
    }

    @Test
    fun cancelingTheDialogMovesFocusToBackNotDelete() {
        val error = assertThrows(AkoeAssertionError::class.java) {
            akoe.session {
                focusOnTag("delete")
                activate()
                navigateTo { it.says("Cancel") }
                activate()
                assertFocused(hasTestTag("delete"))
            }
        }

        val lines = error.message!!.lines()
        assertEquals(
            "Expected TalkBack focus on TestTag = 'delete', but it is on text \"Back\", testTag 'back'.",
            lines.first(),
        )
        assertEquals("TalkBack steps:", lines[1])
        assertTrue(error.message, lines.last().substringAfter(". ").startsWith("wait for focus -> [\"Back"))
    }
}
