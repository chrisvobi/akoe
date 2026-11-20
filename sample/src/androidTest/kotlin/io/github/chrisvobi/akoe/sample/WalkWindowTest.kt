package io.github.chrisvobi.akoe.sample

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.Walk
import io.github.chrisvobi.akoe.core.WalkEnd
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalkWindowTest {

    private fun walkFrom(tag: String, setUp: AkoeSession.() -> Unit = {}) =
        ActivityScenario.launch(ListActivity::class.java).use {
            val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
            val session = AkoeSession(AkoeDevice.driver, AkoeConfig(), {}, appPackage)
            session.focusOnTag(tag)
            session.setUp()
            session.walkWindow()
        }

    private fun assertWalksEveryRow(walk: Walk) {
        val visited = walk.stops.map { it.node.viewId }
        assertEquals("$visited", WalkEnd.EDGE_THEN_WRAP, walk.end)
        assertEquals((0..39).map { "item-$it" }, visited)
    }

    @Test
    fun walksEveryRowOfTheListAndWrapsAfterTheEdge() = assertWalksEveryRow(walkFrom("item-0"))

    @Test
    fun aWalkStartedMidListRewindsToTheTopFirst() = assertWalksEveryRow(walkFrom("item-5"))

    @Test
    fun aWalkAfterAnEdgePauseAtTheTopStillWalksEveryRow() =
        assertWalksEveryRow(walkFrom("item-0") { navigatePrevious() })

    companion object {
        @JvmStatic
        @BeforeClass
        fun enableTalkBackAndDriver() {
            AkoeDevice.enable()
        }
    }
}
