package io.github.chrisvobi.akoe.sample

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.GestureOutcome
import io.github.chrisvobi.akoe.core.JournalEvent
import io.github.chrisvobi.akoe.core.SwipeDirection
import io.github.chrisvobi.akoe.core.TagFocus
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriverClientTest {

    private val driver = AkoeDevice.driver

    @Test
    fun swipeIsReportedAsTypedFocusAndTalkBackSpeech() {
        ActivityScenario.launch(ListActivity::class.java).use {
            poll("item-0 never got focus") {
                driver.focused()?.takeIf { it.viewId == "item-0" } ?: run {
                    driver.focusByTestTag("item-0")
                    null
                }
            }

            val swipe = driver.swipe(SwipeDirection.RIGHT, AkoeConfig().swipeMs)

            assertEquals(GestureOutcome.COMPLETED, swipe.outcome)
            val events = poll("no focus on item-1 and speech \"Item 1\" after the swipe") {
                driver.events(swipe.startSeq).events.takeIf { events ->
                    events.any { it is JournalEvent.Focused && it.node.viewId == "item-1" } &&
                        events.any { it is JournalEvent.Speech && it.text?.substringBefore(",") == "Item 1" }
                }
            }
            assertEquals(swipe.endSeq, events.filterIsInstance<JournalEvent.GestureEnded>().single().seq)
            assertEquals(TagFocus.Missing, driver.focusByTestTag("no-such-tag"))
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
