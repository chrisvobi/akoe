package io.github.chrisvobi.akoe.sample

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chrisvobi.akoe.core.AkoeConfig
import io.github.chrisvobi.akoe.core.AkoeDevice
import io.github.chrisvobi.akoe.core.waitForQuiet
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriverGestureTest {

    @Test
    fun everySwipeRightMovesTalkBackFocusToTheNextItem() {
        ActivityScenario.launch(ListActivity::class.java).use {
            focusItem0()

            val visited = (1..20).runningFold("item-0") { previous, _ ->
                val swipe = control("swipe", """{"direction":"right"}""")
                assertEquals(swipe.toString(), "completed", swipe.getString("outcome"))
                // Why: a late focus event for the item focused before the swipe can still land after startSeq.
                awaitEvent(
                    swipe.getLong("startSeq"),
                    "a11y-focused",
                ) { it.getJSONObject("node").optString("viewId") != previous }
                    .getJSONObject("node").getString("viewId")
            }.drop(1)

            assertEquals((1..20).map { n -> "item-$n" }, visited)
        }
    }

    @Test
    fun doubleTapMakesTalkBackClickTheFocusedItem() {
        ActivityScenario.launch(ListActivity::class.java).use {
            focusItem0()

            val tap = control("doubleTap")

            assertEquals(tap.toString(), "completed", tap.getString("outcome"))
            assertEquals(
                "item-0",
                awaitEvent(tap.getLong("startSeq"), "clicked").getJSONObject("node").getString("viewId"),
            )
        }
    }

    @Test
    fun talkBackSpeaksTheNewlyFocusedItemThroughTheDriverEngine() {
        ActivityScenario.launch(ListActivity::class.java).use {
            focusItem0()
            // Why: TalkBack 7.2 says the list and window title up to ~1 s after focus and drops a swipe meanwhile.
            AkoeDevice.driver.waitForQuiet(AkoeConfig()) {}

            val swipe = control("swipe", """{"direction":"right"}""")

            val speech = awaitEvent(swipe.getLong("startSeq"), "speech") { event ->
                event.optString("text").substringBefore(",") == "Item 1"
            }
            assertTrue(speech.toString(), speech.optString("utteranceId").isNotEmpty())
        }
    }

    private fun focusItem0() = poll("item-0 never got focus") {
        val node = control("focused").optJSONObject("node")
        if (node?.optString("viewId") == "item-0") {
            node
        } else {
            control("focusByTestTag", "item-0")
            null
        }
    }

    private fun awaitEvent(afterSeq: Long, type: String, matches: (JSONObject) -> Boolean = { true }): JSONObject {
        fun events() = control("events", afterSeq.toString()).getJSONArray("events").let { all ->
            (0 until all.length()).map(all::getJSONObject)
        }
        return try {
            poll("no $type event after seq $afterSeq") {
                events().firstOrNull { it.getString("type") == type && matches(it) }
            }
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}; the journal had: ${events()}", e)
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
