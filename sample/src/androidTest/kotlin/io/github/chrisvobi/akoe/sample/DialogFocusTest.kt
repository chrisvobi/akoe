package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DialogFocusTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<FocusRestoringDialogActivity>())

    @Test
    fun cancelingTheDialogReturnsFocusToDeleteWhenTheAppMovesFocusBack() {
        akoe.session {
            focusOnTag("delete")
            activate()
            navigateTo { "Cancel" in it.speech }
            activate()

            assertFocused(hasTestTag("delete"))
        }
    }
}
