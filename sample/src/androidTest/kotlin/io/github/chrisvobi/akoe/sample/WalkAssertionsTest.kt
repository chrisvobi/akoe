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
    fun anUnlabeledIconButtonIsNotReachable() {
        val walk = akoe.walkScreen()

        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("unlabeled-icon")) }

        assertTrue(error.message, error.message!!.startsWith("TalkBack never stopped at TestTag = 'unlabeled-icon'."))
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
