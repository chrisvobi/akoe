package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmptyComposeRuleTest {

    @get:Rule
    val akoe = AkoeRule(createEmptyComposeRule())

    @Test
    fun walkScreenWorksOnAnActivityTheTestLaunchesItself() {
        assumeTalkBackWalksLongLists()
        ActivityScenario.launch(ListActivity::class.java).use {
            assertWalksEveryRow(akoe.walkScreen())
        }
    }
}
