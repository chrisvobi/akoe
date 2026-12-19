package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.assertSpeech
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalkAssertionsTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<MatchingActivity>())

    @Test
    fun theScreenReadsInOrderAndSkipsWhatItHides() {
        val walk = akoe.walkScreen()
            .assertReaches(hasTestTag("save"))
            .assertSkips(hasText("Hidden"))
            .assertSkips(hasTestTag("decorative-image"))
            .assertOrder(hasTestTag("save"), hasText("Ada Lovelace"), hasText("Plain text"), hasTestTag("open-dialog"))

        walk.stopFor(hasTestTag("save")).assertSpeech("Save", "Button")
        walk.stopFor(hasContentDescription("Search")).assertSpeech("Search", "Button")
        walk.stopFor(hasTestTag("checkout")).assertSpeech("Checkout", "Button", "disabled")
    }

    @Test
    fun anUnlabeledIconButtonIsNotReachable() {
        val walk = akoe.walkScreen()

        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("unlabeled-icon")) }

        assertTrue(
            error.message,
            error.message!!.startsWith(
                "TalkBack never stopped at TestTag = 'unlabeled-icon'.\n$GUESS it can be clicked but has no text or " +
                    "contentDescription",
            ),
        )
    }

    @Test
    fun aButtonThatClearsItsSemanticsIsNotReachable() {
        val walk = akoe.walkScreen().assertSkips(hasTestTag("cleared-button"))

        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("cleared-button")) }

        assertTrue(error.message, "$GUESS it clears its semantics with clearAndSetSemantics" in error.message!!)
    }

    @Test
    fun textInsideAClearedCardIsNotReachableAndTheCardIsNamed() {
        val error = assertThrows(AkoeAssertionError::class.java) { akoe.walkScreen().assertReaches(hasText("Hidden")) }

        assertTrue(error.message, "it reads the parent as \"Cleared card\" instead." in error.message!!)
    }

    @Test
    fun textHiddenFromAccessibilityIsNotReachable() {
        val walk = akoe.walkScreen().assertSkips(hasTestTag("hidden-text"))

        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("hidden-text")) }

        assertTrue(error.message, "$GUESS it is hidden from accessibility" in error.message!!)
    }

    private companion object {
        const val GUESS = "Likely cause (Akoe's guess from the Compose semantics, not TalkBack's):"
    }

    @Test
    fun theDialogSpeaksItsTextAndButton() {
        akoe.session {
            focusOnTag("open-dialog")
            activate()
        }

        akoe.walkScreen().assertStopsSpeak("Delete it?", "Confirm")
    }

    @Test
    fun assertSkipsOnlyLooksAtWhatItsOwnWalkSaw() {
        akoe.session {
            focusOnTag("open-dialog")
            activate()
            walkWindow().assertReaches(hasTestTag("confirm"))
            navigateTo { akoe.matches(it, hasTestTag("confirm")) }
            activate()
        }

        val screen = akoe.walkScreen()

        val error = assertThrows(AkoeAssertionError::class.java) { screen.assertSkips(hasTestTag("confirm")) }
        assertTrue(error.message, error.message!!.startsWith("No node matched TestTag = 'confirm' during the walk"))
    }
}
