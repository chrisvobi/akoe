package io.github.chrisvobi.audroid.sample

import android.view.accessibility.AccessibilityManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.AfterClass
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
                awaitEvent(swipe.getLong("startSeq"), "a11y-focused") { it.getJSONObject("node").optString("viewId") != previous }
                    .getJSONObject("node").getString("viewId")
            }.drop(1)

            assertEquals((1..20).map { "item-$it" }, visited)
        }
    }

    @Test
    fun doubleTapMakesTalkBackClickTheFocusedItem() {
        ActivityScenario.launch(ListActivity::class.java).use {
            focusItem0()

            val tap = control("doubleTap")

            assertEquals(tap.toString(), "completed", tap.getString("outcome"))
            assertEquals("item-0", awaitEvent(tap.getLong("startSeq"), "clicked").getJSONObject("node").getString("viewId"))
        }
    }

    @Test
    fun talkBackSpeaksTheNewlyFocusedItemThroughTheDriverEngine() {
        ActivityScenario.launch(ListActivity::class.java).use {
            focusItem0()

            val swipe = control("swipe", """{"direction":"right"}""")

            val speech = awaitEvent(swipe.getLong("startSeq"), "speech") { it.optString("text") == "Item 1" }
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

    private fun awaitEvent(
        afterSeq: Long,
        type: String,
        matches: (JSONObject) -> Boolean = { true },
    ): JSONObject = poll("no $type event after seq $afterSeq") {
        val events = control("events", afterSeq.toString()).getJSONArray("events")
        (0 until events.length()).map(events::getJSONObject).firstOrNull { it.getString("type") == type && matches(it) }
    }

    companion object {
        private const val TALKBACK = "com.google.android.marvin.talkback"
        private const val SERVICES = "$TALKBACK/$TALKBACK.TalkBackService:$DRIVER/$DRIVER.DriverService"
        private const val STARTUP_TIMEOUT_MS = 30_000L
        private val SETTINGS = listOf("enabled_accessibility_services", "accessibility_enabled", "tts_default_synth")
        private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
        private val saved = mutableMapOf<String, String>()
        private var notificationsGranted = true

        @JvmStatic
        @BeforeClass
        fun enableTalkBackAndDriver() {
            assertTrue("TalkBack is not installed", shell("pm list packages $TALKBACK").contains(TALKBACK))
            SETTINGS.forEach { saved[it] = shell("settings get secure $it").trim() }
            notificationsGranted = shell("dumpsys package $TALKBACK").contains("$POST_NOTIFICATIONS: granted=true")
            shell("pm grant $TALKBACK $POST_NOTIFICATIONS")
            shell("settings put secure tts_default_synth $DRIVER")
            shell("settings put secure enabled_accessibility_services $SERVICES")
            shell("settings put secure accessibility_enabled 1")

            val accessibility = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(AccessibilityManager::class.java)
            poll("TalkBack did not start", STARTUP_TIMEOUT_MS) { accessibility.takeIf { it.isTouchExplorationEnabled } }
            // Why: the driver clears its allowlist when its service unbinds, so authorize after enabling it.
            val authorize = driverBroadcast("AUTHORIZE")
            assertTrue(authorize, authorize.contains("result=-1"))
            poll("the driver service did not connect", STARTUP_TIMEOUT_MS) { control("focused").takeUnless { it.has("error") } }
        }

        @JvmStatic
        @AfterClass
        fun restoreSettings() {
            saved.forEach { (key, value) ->
                shell(if (value == "null" || value.isEmpty()) "settings delete secure $key" else "settings put secure $key $value")
            }
            driverBroadcast("REVOKE")
            if (!notificationsGranted) shell("pm revoke $TALKBACK $POST_NOTIFICATIONS")
        }
    }
}
