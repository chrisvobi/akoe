package io.github.chrisvobi.audroid.sample

import android.os.SystemClock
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

            val visited = (1..20).map {
                val swipe = control("swipe", """{"direction":"right"}""")
                assertEquals(swipe.toString(), "completed", swipe.getString("outcome"))
                awaitEvent(swipe.getLong("startSeq"), "a11y-focused").getJSONObject("node").getString("viewId")
            }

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

    private fun focusItem0() {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (control("focused").optJSONObject("node")?.optString("viewId") != "item-0") {
            assertTrue("item-0 never got focus", SystemClock.elapsedRealtime() < deadline)
            control("focusByTestTag", "item-0")
            SystemClock.sleep(POLL_MS)
        }
    }

    private fun awaitEvent(afterSeq: Long, type: String): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            val events = control("events", afterSeq.toString()).getJSONArray("events")
            (0 until events.length()).map(events::getJSONObject).firstOrNull { it.getString("type") == type }
                ?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("no $type event after seq $afterSeq")
    }

    companion object {
        private const val TALKBACK = "com.google.android.marvin.talkback"
        private const val SERVICES = "$TALKBACK/$TALKBACK.TalkBackService:$DRIVER/$DRIVER.DriverService"
        private const val TIMEOUT_MS = 5_000L
        private const val STARTUP_TIMEOUT_MS = 30_000L
        private const val POLL_MS = 100L
        private val SETTINGS = listOf("enabled_accessibility_services", "accessibility_enabled")
        private val saved = mutableMapOf<String, String>()

        @JvmStatic
        @BeforeClass
        fun enableTalkBackAndDriver() {
            assertTrue("TalkBack is not installed", shell("pm list packages $TALKBACK").contains(TALKBACK))
            SETTINGS.forEach { saved[it] = shell("settings get secure $it").trim() }
            shell("pm grant $TALKBACK android.permission.POST_NOTIFICATIONS")
            driverBroadcast("AUTHORIZE")
            shell("settings put secure enabled_accessibility_services $SERVICES")
            shell("settings put secure accessibility_enabled 1")

            val accessibility = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(AccessibilityManager::class.java)
            val deadline = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS
            while (!accessibility.isTouchExplorationEnabled || control("focused").has("error")) {
                assertTrue("TalkBack or the driver service did not start", SystemClock.elapsedRealtime() < deadline)
                SystemClock.sleep(POLL_MS)
            }
        }

        @JvmStatic
        @AfterClass
        fun restoreSettings() {
            saved.forEach { (key, value) ->
                shell(if (value == "null" || value.isEmpty()) "settings delete secure $key" else "settings put secure $key $value")
            }
            driverBroadcast("REVOKE")
        }
    }
}
