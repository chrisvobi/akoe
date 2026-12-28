package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.ScreenWalk
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingButtonListTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<FloatingButtonListActivity>())

    @Test
    fun aWalkReadsEveryCardWhenTalkBackComesBackToTheTopBeforeTheListEnds() {
        assumeTalkBackWalksLongLists()

        assertReadsEveryCard(akoe.walkScreen())
    }

    @Test
    fun aWalkFromTheEndOfTheListRewindsToTheFirstCard() {
        assumeTalkBackWalksLongLists()
        akoe.walkScreen()

        assertReadsEveryCard(akoe.walkScreen())
    }

    private fun assertReadsEveryCard(walk: ScreenWalk) {
        val cards = walk.stops.mapNotNull { it.node.viewId }.filter { it.startsWith("card-") }
        assertEquals("$walk", (0..24).map { "card-$it" }, cards)
        assertEquals("$walk", WalkEnd.EDGE_THEN_WRAP, walk.end)
    }
}
