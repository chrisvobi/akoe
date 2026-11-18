package io.github.chrisvobi.akoe.sample

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.AkoeSession
import io.github.chrisvobi.akoe.core.JournalEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @Test
    fun navigatesThreeStepsAndActivatesTheFocusedButton() {
        ActivityScenario.launch(ListActivity::class.java).use {
            val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
            val session = AkoeSession(AkoeDevice.driver, AkoeConfig(), {}, appPackage)
            session.focusOnTag("item-0")

            val forward = List(3) { session.navigateNext() }
            val back = session.navigatePrevious()
            session.activate()

            assertEquals(listOf(true, true, true, true), (forward + back).map { it.moved })
            assertEquals(listOf("item-1", "item-2", "item-3"), forward.map { it.stop?.node?.viewId })
            assertTrue(forward[0].stop!!.speech.contains("Item 1"))
            assertEquals("item-2", back.stop?.node?.viewId)
            val clicked = session.timeline.last().events.filterIsInstance<JournalEvent.Clicked>()
            assertEquals(listOf("item-2"), clicked.map { it.node.viewId })
            assertEquals(
                listOf("swipe right", "swipe right", "swipe right", "swipe left", "double tap"),
                session.timeline.takeLast(5).map { it.action },
            )
        }
    }

    companion object {
        @JvmStatic
        @BeforeClass
        fun enableTalkBackAndDriver() {
            AkoeDevice.enable()
        }
    }
}
