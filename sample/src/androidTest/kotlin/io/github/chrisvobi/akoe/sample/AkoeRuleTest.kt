package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AkoeRuleTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<ListActivity>())

    @Test
    fun walkScreenReachesEveryRowWhileTalkBackScrollsTheListUnderTheComposeClock() {
        val walk = akoe.walkScreen()

        val visited = walk.stops.map { it.node.viewId }
        assertEquals("$visited", WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals((0..39).map { "item-$it" }, visited)
    }

    @Test
    fun sessionDrivesTalkBack() = akoe.session {
        focusOnTag("item-0")

        val navigation = navigateNext()

        assertEquals("item-1", navigation.stop?.node?.viewId)
        assertEquals(listOf("Item 1", "Button"), navigation.stop?.speech?.take(2))
    }
}
