package io.github.chrisvobi.audroid.driver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlTest {

    private val allowlist = Allowlist().apply { authorize("app", APP_UID) }
    private val journal = Journal(capacity = 10) { 500 }
    private val control = Control(allowlist, journal)

    @Test
    fun unauthorizedCallerIsRefusedBeforeAnythingRuns() {
        journal.record("speech")

        assertThrows(SecurityException::class.java) { control.call(OTHER_UID, APP, "clear", null) }
        assertEquals(1, journal.since(0).size)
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
        val control = Control(allowlist, big)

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
    fun eventsWithInvalidArgReturnsAnError() {
        assertTrue(control.call(APP_UID, APP, "events", "abc").has("error"))
    }

    @Test
    fun clearEmptiesTheJournal() {
        journal.record("a")

        assertTrue(control.call(APP_UID, APP, "clear", null).getBoolean("ok"))
        assertEquals(0, journal.since(0).size)
    }

    @Test
    fun unknownMethodReturnsAnError() {
        assertEquals("unknown method: fly", control.call(APP_UID, APP, "fly", null).getString("error"))
    }

    private companion object {
        const val APP_UID = 10_001
        val APP = listOf("app")
        const val OTHER_UID = 10_002
    }
}
