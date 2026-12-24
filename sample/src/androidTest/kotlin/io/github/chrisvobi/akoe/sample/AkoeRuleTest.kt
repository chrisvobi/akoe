package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.ScreenWalk
import io.github.chrisvobi.akoe.compose.assertSpeech
import io.github.chrisvobi.akoe.core.AkoeAssertionError
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeEnvironmentError
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
        assumeTalkBackWalksLongLists()
        assertWalksEveryRow(akoe.walkScreen())
    }

    @Test
    fun aWalkStartedMidListRewindsToTheTopFirst() {
        assumeTalkBackWalksLongLists()
        assertWalksEveryRow(
            akoe.session {
                focusOnTag("item-5")
                walkWindow()
            },
        )
    }

    @Test
    fun aWalkAfterAnEdgePauseAtTheTopStillWalksEveryRow() {
        assumeTalkBackWalksLongLists()
        assertWalksEveryRow(
            akoe.session {
                focusOnTag("item-0")
                navigatePrevious()
                walkWindow()
            },
        )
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
        assumeTalkBackWalksLongLists()
        val walk = akoe.walkScreen()

        compose.onNodeWithTag("item-0").assertDoesNotExist()
        walk.assertSkips(hasTestTag("unlabeled-icon"))
        val error = assertThrows(AkoeAssertionError::class.java) { walk.assertReaches(hasTestTag("unlabeled-icon")) }
        assertTrue(error.message, "it can be clicked but has no text or contentDescription" in error.message!!)
    }

    @Test
    fun swipesMoveTalkBackFocusOneRowAtATime() {
        akoe.session {
            focusOnTag("item-0")

            val forward = List(3) { navigateNext() }
            val back = navigatePrevious()

            assertEquals(listOf(true, true, true, true), (forward + back).map { it.moved })
            assertEquals(listOf("item-1", "item-2", "item-3"), forward.map { it.stop?.node?.viewId })
            forward[0].stop!!.assertSpeech("Item 1", "Button")
            back.assertIs(hasTestTag("item-2"))
        }
    }

    @Test
    fun turningTalkBackOffDuringASessionIsAnEnvironmentError() = akoe.session {
        focusOnTag("item-0")
        InstrumentationRegistry.getInstrumentation().uiAutomation

        val error = assertThrows(AkoeEnvironmentError::class.java) { navigateNext() }

        assertTrue(error.message, "@get:Rule(order = 0)" in error.message!!)
    }
}

internal fun assumeTalkBackWalksLongLists() = assumeTalkBack16(
    "TalkBack before 16 (7.2, 12.2) can jump from a middle row of a long list to its last row and back, out of order",
)

internal fun assumeTalkBack16(why: String) {
    val major = Regex("""^TalkBack (\d+)\.""").find(AkoeDevice.description)?.groupValues?.get(1)?.toInt()
    assumeTrue(why, (major ?: 16) >= 16)
}

internal fun assertWalksEveryRow(walk: ScreenWalk) {
    val visited = walk.stops.map { it.node.viewId }
    assertEquals("$visited", WalkEnd.EDGE_THEN_WRAP, walk.end)
    assertEquals((0..39).map { "item-$it" }, visited)
}
