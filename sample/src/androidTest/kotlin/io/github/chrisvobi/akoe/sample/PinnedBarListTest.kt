package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinnedBarListTest {

    private val compose = createAndroidComposeRule<PinnedBarListActivity>()

    @get:Rule
    val akoe = AkoeRule(compose)

    @Test
    fun aWalkFromTheBarOverAScrolledListStartsAtTheFirstCard() {
        assumeTalkBackWalksLongLists()
        akoe.session { navigateTo { it.says("Cards") } }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(LAST_CARD)

        val walk = akoe.walkScreen()

        val cards = walk.stops.mapNotNull { it.node.viewId }.filter { it.startsWith("card-") }
        assertEquals("$walk", (0..LAST_CARD).map { "card-$it" }, cards)
        assertEquals("$walk", WalkEnd.EDGE_THEN_WRAP, walk.end)
    }

    private companion object {
        const val LAST_CARD = 24
    }
}
