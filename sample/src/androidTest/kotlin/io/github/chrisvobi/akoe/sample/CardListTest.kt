package io.github.chrisvobi.akoe.sample

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardListTest {

    @get:Rule
    val akoe = AkoeRule(createAndroidComposeRule<CardListActivity>())

    @Test
    fun aWalkReadsEveryCardAndItsButtonUnderACollapsingTopBar() {
        assumeTalkBack16("In a Compose test TalkBack 7.2 jumps to the top when it scrolls under a collapsing top bar")

        val walk = akoe.walkScreen()

        val visited = walk.stops.mapNotNull { it.node.viewId }
        assertEquals("$visited", WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals((0..24).flatMap { listOf("card-$it", "delete-$it") }, visited)
    }
}
