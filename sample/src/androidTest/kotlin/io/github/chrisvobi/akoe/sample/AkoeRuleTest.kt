package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class AkoeRuleTest {

    private val compose = createAndroidComposeRule<ListActivity>()

    @get:Rule
    val akoe = AkoeRule(compose)

    @Test
    fun walkScreenReachesEveryRowWhileTalkBackScrollsTheListUnderTheComposeClock() {
        val walk = akoe.walkScreen()

        val visited = walk.stops.map { it.node.viewId }
        assertEquals("$visited", WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals((0..39).map { "item-$it" }, visited)
    }

    @Test
    fun matchesARowThatScrolledOffScreenDuringTheWalk() {
        val first = akoe.walkScreen().stops.first()

        compose.onNodeWithTag("item-0").assertDoesNotExist()
        assertTrue(akoe.matches(first, hasText("Item 0")))
        assertTrue(akoe.matches(first, hasTestTag("item-0")))
        assertFalse(akoe.matches(first, hasText("Item 1")))
    }

    @Test
    fun assertSkipsAndItsCauseCoverARowThatScrolledOffScreenDuringTheWalk() {
        val walk = akoe.walkScreen()

        compose.onNodeWithTag("unlabeled-icon").assertDoesNotExist()
        walk.assertSkips(hasTestTag("unlabeled-icon"))
        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("unlabeled-icon")) }
        assertTrue(error.message, "it can be clicked but has no text or contentDescription" in error.message!!)
    }

    @Test
    fun sessionDrivesTalkBack() = akoe.session {
        focusOnTag("item-0")

        val navigation = navigateNext()

        assertEquals("item-1", navigation.stop?.node?.viewId)
        assertEquals(listOf("Item 1", "Button"), navigation.stop?.speech?.take(2))
    }
}
