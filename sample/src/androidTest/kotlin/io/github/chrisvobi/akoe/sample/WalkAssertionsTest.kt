package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
            .assertOrder(hasTestTag("save"), hasText("Ada Lovelace"), hasText("Plain text"), hasTestTag("open-dialog"))

        walk.stopFor(hasTestTag("save")).assertSpeech("Save", "Button")
    }

    @Test
    fun anUnlabeledIconButtonIsAnnouncedOnlyAsButton() {
        val icon = akoe.walkScreen().stopFor(hasTestTag("unlabeled-icon"))

        val error = assertThrows(AkoeAssertionError::class.java) { icon.assertSpeech("Delete", "Button") }

        assertTrue(error.message, error.message!!.endsWith("it said [Button, Double-tap to activate]."))
    }

    @Test
    fun theDialogSpeaksItsTextAndButton() {
        akoe.session {
            focusOnTag("open-dialog")
            activate()
        }

        akoe.walkScreen().assertStopsSpeak("Delete it?", "Confirm")
    }
}
