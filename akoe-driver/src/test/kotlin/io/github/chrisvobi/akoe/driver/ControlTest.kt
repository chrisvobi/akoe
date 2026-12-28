package io.github.chrisvobi.akoe.driver

import org.json.JSONString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlTest {

    private val allowlist = Allowlist().apply { authorize("app", APP_UID) }
    private val journal = Journal(capacity = 10) { 500 }
    private val device = FakeDevice()
    private val control = Control(allowlist, journal) { device }

    @Test
    fun unauthorizedCallerIsRefusedBeforeAnythingRuns() {
        assertThrows(SecurityException::class.java) {
            control.call(OTHER_UID, APP, "swipe", """{"direction":"right"}""")
        }
        assertTrue(device.dispatched.isEmpty())
        assertTrue(journal.since(0).isEmpty())
    }

    @Test
    fun statusReportsProtocolVersionAndLastSeq() {
        journal.record("a")

        val status = control.call(APP_UID, APP, "status", null)

        assertEquals(PROTOCOL_VERSION, status.getInt("protocolVersion"))
        assertEquals(1, status.getLong("lastSeq"))
    }

    @Test
    fun eventsReturnsEventsAfterTheGivenSeq() {
        journal.record("focus", mapOf("node" to "Search"))
        journal.record("speech", mapOf("text" to "Button"))

        val events = control.call(APP_UID, APP, "events", "1").getJSONArray("events")

        assertEquals(1, events.length())
        assertEquals(2, control.call(APP_UID, APP, "events", "1").getLong("lastSeq"))
        val event = events.getJSONObject(0)
        assertEquals(2, event.getLong("seq"))
        assertEquals(500, event.getLong("time"))
        assertEquals("speech", event.getString("type"))
        assertEquals("Button", event.getString("text"))
    }

    @Test
    fun eventsWithoutArgReturnsEverything() {
        journal.record("a")

        assertEquals(1, control.call(APP_UID, APP, "events", null).getJSONArray("events").length())
    }

    @Test
    fun eventsArePagedToStayUnderTheBinderLimit() {
        val big = Journal(capacity = 10_000) { 0 }
        repeat(MAX_EVENTS_PER_CALL + 1) { big.record("e") }
        val control = Control(allowlist, big) { null }

        val events = control.call(APP_UID, APP, "events", "0").getJSONArray("events")

        assertEquals(MAX_EVENTS_PER_CALL, events.length())
        assertEquals(1, events.getJSONObject(0).getLong("seq"))
    }

    @Test
    fun eventsArePagedBySizeAndTheNextPageContinues() {
        repeat(5) { journal.record("speech", mapOf("text" to "x".repeat(MAX_CHARS_PER_CALL / 3 - 100))) }

        val first = control.call(APP_UID, APP, "events", "0").getJSONArray("events")
        val second = control.call(APP_UID, APP, "events", "3").getJSONArray("events")

        assertEquals(3, first.length())
        assertEquals(listOf(4L, 5L), (0 until second.length()).map { second.getJSONObject(it).getLong("seq") })
    }

    @Test
    fun anEventLargerThanThePageIsStillReturned() {
        journal.record("speech", mapOf("text" to "x".repeat(MAX_CHARS_PER_CALL)))

        assertEquals(1, control.call(APP_UID, APP, "events", "0").getJSONArray("events").length())
    }

    @Test
    fun eventsThatCannotBeSerializedAreReturnedWithAnErrorAndTheNextOneStillArrives() {
        journal.record("rejected", mapOf("value" to Double.NaN))
        // Why: JVM org.json rejects NaN up front; this takes the path Android takes for NaN: toString() returns null.
        journal.record("unprintable", mapOf("value" to JSONString { throw IllegalStateException("cannot print") }))
        journal.record("good")

        val events = control.call(APP_UID, APP, "events", "0").getJSONArray("events")
        val pages = (0 until events.length()).map(events::getJSONObject)

        assertEquals(listOf("rejected", "unprintable", "good"), pages.map { it.getString("type") })
        assertEquals(listOf(true, true, false), pages.map { it.has("error") })
    }

    @Test
    fun eventsWithInvalidArgReturnsAnError() {
        assertTrue(control.call(APP_UID, APP, "events", "abc").has("error"))
    }

    @Test
    fun unknownMethodReturnsAnError() {
        assertEquals("unknown method: fly", control.call(APP_UID, APP, "fly", null).getString("error"))
    }

    @Test
    fun canScrollAsksTheDeviceForTheDirection() {
        val replies = listOf("up", "down").map { control.call(APP_UID, APP, "canScroll", it).getBoolean("canScroll") }

        assertEquals(listOf(true, false), replies)
        assertTrue(control.call(APP_UID, APP, "canScroll", "left").has("error"))
    }

    @Test
    fun swipeDispatchesTheStrokesBetweenGestureEvents() {
        val result = control.call(APP_UID, APP, "swipe", """{"direction":"right","durationMs":300}""")

        assertEquals(listOf(swipeStrokes("right", 1000, 2000, 300)), device.dispatched)
        assertEquals("completed", result.getString("outcome"))
        val events = journal.since(0)
        assertEquals(listOf("gesture-start", "gesture-end"), events.map { it.type })
        assertEquals(mapOf("gesture" to "swipe-right", "outcome" to "completed"), events[1].fields)
        assertEquals(events[0].seq, result.getLong("startSeq"))
        assertEquals(events[1].seq, result.getLong("endSeq"))
    }

    @Test
    fun swipeDefaultsTo200Ms() {
        control.call(APP_UID, APP, "swipe", """{"direction":"left"}""")

        assertEquals(DEFAULT_SWIPE_MS, device.dispatched.single().single().durationMs)
    }

    @Test
    fun gestureOutcomeIsReported() {
        device.outcome = "rejected"

        assertEquals("rejected", control.call(APP_UID, APP, "doubleTap", null).getString("outcome"))
        assertEquals(listOf(doubleTapStrokes(1000, 2000)), device.dispatched)
    }

    @Test
    fun invalidSwipeArgsAreErrorsAndDispatchNothing() {
        val invalid = listOf(
            null,
            "right",
            """{"direction":"sideways"}""",
            """{"direction":"up","durationMs":0}""",
            """{"direction":"up","durationMs":"slow"}""",
            """{"direction":"up","durationMs":1.5}""",
        )
        for (arg in invalid) {
            assertTrue(arg.toString(), control.call(APP_UID, APP, "swipe", arg).has("error"))
        }
        assertTrue(device.dispatched.isEmpty())
        assertTrue(journal.since(0).isEmpty())
    }

    @Test
    fun deviceMethodsFailWhenTheServiceIsNotConnected() {
        val control = Control(allowlist, journal) { null }

        for (method in listOf("swipe", "doubleTap", "focused", "focusByTestTag")) {
            val reply = control.call(APP_UID, APP, method, "x")
            assertEquals("accessibility service is not connected", reply.getString("error"))
            assertEquals("not-connected", reply.getString("code"))
        }
    }

    @Test
    fun focusedReturnsTheNodeOrNull() {
        assertTrue(control.call(APP_UID, APP, "focused", null).isNull("node"))

        device.focusedNode = mapOf("text" to "Search")

        assertEquals("Search", control.call(APP_UID, APP, "focused", null).getJSONObject("node").getString("text"))
    }

    @Test
    fun focusByTestTagReturnsTheNodeOrWhyNot() {
        val missing = control.call(APP_UID, APP, "focusByTestTag", "missing")
        assertTrue(missing.isNull("node"))
        assertEquals("missing", missing.getString("reason"))
        assertEquals("missing testTag", control.call(APP_UID, APP, "focusByTestTag", null).getString("error"))

        val result = control.call(APP_UID, APP, "focusByTestTag", "search")

        assertEquals("search", result.getJSONObject("node").getString("viewId"))
    }

    @Test
    fun focusByTestTagThatCannotTakeFocusIsRefused() {
        device.focusOk = false

        val result = control.call(APP_UID, APP, "focusByTestTag", "search")

        assertTrue(result.isNull("node"))
        assertEquals("refused", result.getString("reason"))
    }

    private class FakeDevice : Device {
        override val screenWidth = 1000
        override val screenHeight = 2000
        var outcome = "completed"
        var focusedNode: Map<String, Any?>? = null
        var focusOk = true
        val dispatched = mutableListOf<List<Stroke>>()

        override fun dispatch(strokes: List<Stroke>): String {
            dispatched += strokes
            return outcome
        }

        override fun focused() = focusedNode

        override fun canScroll(up: Boolean) = up

        override fun focusByTestTag(tag: String) = when {
            tag != "search" -> TagFocus.Missing
            focusOk -> TagFocus.Focused(mapOf("viewId" to tag))
            else -> TagFocus.Refused
        }
    }

    private companion object {
        const val APP_UID = 10_001
        val APP = listOf("app")
        const val OTHER_UID = 10_002
    }
}
