package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmptyComposeRuleTest {

    @get:Rule
    val akoe = AkoeRule(createEmptyComposeRule())

    @Test
    fun walkScreenWorksOnAnActivityTheTestLaunchesItself() {
        ActivityScenario.launch(ListActivity::class.java).use {
            val walk = akoe.walkScreen()

            assertEquals(WalkEnd.EDGE_THEN_WRAP, walk.end)
            assertEquals((0..39).map { "item-$it" }, walk.stops.map { it.node.viewId })
        }
    }
}
