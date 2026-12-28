package io.github.chrisvobi.akoe.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TALKBACK_UID = 10183

class RemoteDriverClientTest {

    private val calls = mutableListOf<Pair<String, String?>>()
    private val replies = mutableMapOf<Pair<String, String?>, () -> String?>()
    private val client = RemoteDriverClient(
        transport = { method, arg ->
            calls += method to arg
            (replies[method to arg] ?: error("unexpected call $method($arg)")).invoke()
        },
        talkBackUid = { TALKBACK_UID },
    )

    private fun reply(method: String, arg: String? = null, json: String) {
        replies[method to arg] = { json }
    }

    private fun fixture(name: String) = javaClass.getResource("/driver/$name")!!.readText()

    private fun page(vararg events: String, lastSeq: Int = 1_000) =
        """{"events":[${events.joinToString(",")}],"lastSeq":$lastSeq}"""

    @Test
    fun eventsParsesARecordedJournal() {
        reply("events", "0", fixture("events.json"))

        val result = client.events(0)

        assertEquals(27, result.lastSeq)
        val events = result.events.associateBy { it.seq }
        assertEquals(JournalEvent.Other(1, 95497625, "driver-connected"), events[1])
        assertEquals(JournalEvent.Speech(2, 95498679, "TalkBack on", "talkback_0"), events[2])
        val item0 = FocusedNode(
            identity = 34742,
            viewId = "item-0",
            packageName = "io.github.chrisvobi.akoe.sample",
            className = "android.view.View",
            text = null,
            contentDescription = null,
            bounds = Bounds(21, 85, 251, 211),
            windowId = 983,
        )
        assertEquals(JournalEvent.Focused(4, 95499540, item0), events[4])
        assertEquals(JournalEvent.Other(5, 95499541, "windows-changed"), events[5])
        assertEquals(JournalEvent.GestureStarted(9, 95505363, "double-tap"), events[9])
        assertEquals(JournalEvent.GestureEnded(10, 95505570, "double-tap", GestureOutcome.COMPLETED), events[10])
        assertEquals(JournalEvent.Clicked(11, 95505591, item0), events[11])
        assertEquals(JournalEvent.GestureStarted(12, 95508846, "swipe-right"), events[12])
        assertEquals(JournalEvent.FocusCleared(14, 95509103), events[14])
        assertEquals(JournalEvent.Speech(17, 95509159, "Item 1", "talkback_4"), events[17])
    }

    @Test
    fun eventsReadsOnePagePerCall() {
        reply("events", "0", page(event(1), event(2)))
        reply("events", "2", page(event(3)))

        val result = client.events(0)

        assertEquals(listOf(1L, 2L), result.events.map { it.seq })
        assertEquals(2, result.lastSeq)
        assertEquals(listOf("0"), calls.map { it.second })
    }

    @Test
    fun eventsKeepsOnlyTalkBackSpeechButAdvancesPastTheRest() {
        reply(
            "events",
            "5",
            page(
                speech(6, """"text":"from another app","callerUid":10050"""),
                speech(7, """"text":null,"callerUid":$TALKBACK_UID"""),
                speech(8, """"text":"from another app","callerUid":10050"""),
            ),
        )

        val result = client.events(5)

        assertEquals(listOf(JournalEvent.Speech(7, 0, null, "talkback_1")), result.events)
        assertEquals(8, result.lastSeq)
    }

    @Test
    fun eventsKeepsTalkBackSpeechFromAnotherUser() {
        reply(
            "events",
            "0",
            page(
                speech(1, """"text":"talkback","callerUid":${1_000_000 + TALKBACK_UID}"""),
                speech(2, """"text":"other app","callerUid":1010050"""),
            ),
        )

        assertEquals(listOf(JournalEvent.Speech(1, 0, "talkback", "talkback_1")), client.events(0).events)
    }

    @Test
    fun eventsAfterAGapInTheJournalAreAnEnvironmentError() {
        reply("events", "5", page(event(6), event(7), event(10)))

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.events(5) }

        assertTrue(error.message!!.contains("discarded events 8 to 9"))
    }

    @Test
    fun eventsWithoutNewEntriesKeepsTheCursor() {
        reply("events", "9", page())

        assertEquals(Events(emptyList(), 9), client.events(9))
    }

    @Test
    fun aJournalThatEndsBeforeTheCursorMeansTheDriverRestarted() {
        reply("events", "500", page(lastSeq = 3))

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.events(500) }

        assertTrue(error.message, error.message!!.startsWith("The Akoe driver restarted during the run"))
    }

    @Test
    fun anEventAtOrBeforeTheCursorIsAMalformedReply() {
        reply("events", "5", page(event(6), event(6)))

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.events(5) }

        assertTrue(error.message, error.message!!.contains("malformed reply to events"))
    }

    @Test
    fun swipeRejectsADurationTheDriverWouldRefuse() {
        assertThrows(IllegalArgumentException::class.java) { client.swipe(SwipeDirection.RIGHT, 0) }
        assertThrows(IllegalArgumentException::class.java) { client.swipe(SwipeDirection.RIGHT, 10_001) }
        assertTrue(calls.isEmpty())
    }

    @Test
    fun eventsReportsAnEventTheDriverCouldNotSerialize() {
        reply("events", "0", page("""{"seq":1,"time":2,"type":"a11y-focused","error":"fields cannot be serialized"}"""))

        assertEquals(
            listOf(JournalEvent.Unreadable(1, 2, "a11y-focused", "fields cannot be serialized")),
            client.events(0).events,
        )
    }

    @Test
    fun aFocusEventWithoutItsNodeIsUnreadableAndReadingMovesOn() {
        reply("events", "0", page("""{"seq":1,"time":2,"type":"a11y-focused","windowId":3}""", event(2)))

        val result = client.events(0)

        assertEquals("a11y-focused", (result.events.first() as JournalEvent.Unreadable).type)
        assertEquals(listOf(1L, 2L), result.events.map { it.seq })
        assertEquals(2, result.lastSeq)
    }

    @Test
    fun focusedParsesARecordedNode() {
        reply("focused", json = fixture("focused.json"))

        val node = client.focused()!!

        assertEquals("item-0", node.viewId)
        assertNull(node.text)
        assertEquals(Bounds(21, 85, 251, 211), node.bounds)
        assertEquals(34742, node.identity)
        assertNull(node.composeId)
        assertFalse(node.isCompose)
        assertFalse(node.isKeyboard)
        assertFalse(node.isClickable)
    }

    @Test
    fun focusedParsesTheClickableFlag() {
        val clickable = """"windowId":983,"isClickable":true"""
        reply("focused", json = fixture("focused.json").replace(""""windowId":983""", clickable))

        assertTrue(client.focused()!!.isClickable)
    }

    @Test
    fun focusedParsesTheKeyboardFlag() {
        val keyboard = """"windowId":983,"isKeyboard":true"""
        reply("focused", json = fixture("focused.json").replace(""""windowId":983""", keyboard))

        assertTrue(client.focused()!!.isKeyboard)
    }

    @Test
    fun focusedParsesTheComposeId() {
        val compose = """"windowId":983,"isCompose":true,"composeId":57"""
        reply("focused", json = fixture("focused.json").replace(""""windowId":983""", compose))

        val node = client.focused()!!

        assertEquals(57, node.composeId)
        assertTrue(node.isCompose)
    }

    @Test
    fun focusedIsNullWhenNothingHasFocus() {
        reply("focused", json = """{"node":null}""")

        assertNull(client.focused())
    }

    @Test
    fun swipeSendsTheDirectionAndParsesTheOutcome() {
        reply(
            "swipe",
            """{"direction":"left","durationMs":300}""",
            """{"outcome":"timeout","startSeq":252,"endSeq":253}""",
        )

        assertEquals(GestureResult(GestureOutcome.TIMEOUT, 252, 253), client.swipe(SwipeDirection.LEFT, 300))
    }

    @Test
    fun doubleTapParsesTheOutcome() {
        reply("doubleTap", json = """{"outcome":"cancelled","startSeq":1,"endSeq":2}""")

        assertEquals(GestureResult(GestureOutcome.CANCELLED, 1, 2), client.doubleTap())
    }

    @Test
    fun anUnknownGestureOutcomeIsAMalformedReply() {
        reply("doubleTap", json = """{"outcome":"exploded","startSeq":1,"endSeq":2}""")

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.doubleTap() }
        assertTrue(error.message, error.message!!.contains("malformed reply to doubleTap"))
    }

    @Test
    fun canScrollAsksForTheDirection() {
        reply("canScroll", "up", """{"canScroll":true}""")
        reply("canScroll", "down", """{"canScroll":false}""")

        assertEquals(listOf(true, false), listOf(SwipeDirection.UP, SwipeDirection.DOWN).map(client::canScroll))
    }

    @Test
    fun focusByTestTagIsMissingWhenNoNodeHasTheTag() {
        reply("focusByTestTag", "nope", """{"node":null,"reason":"missing"}""")

        assertEquals(TagFocus.Missing, client.focusByTestTag("nope"))
    }

    @Test
    fun focusByTestTagIsRefusedWhenTheNodeDidNotTakeFocus() {
        reply("focusByTestTag", "item-0", """{"node":null,"reason":"refused"}""")

        assertEquals(TagFocus.Refused, client.focusByTestTag("item-0"))
    }

    @Test
    fun focusByTestTagReturnsTheFocusedNode() {
        val node = fixture("focused.json").trim().removePrefix("{\"node\":").removeSuffix("}")
        reply("focusByTestTag", "title", """{"node":$node}""")

        assertEquals(34742, (client.focusByTestTag("title") as TagFocus.Focused).node.identity)
    }

    @Test
    fun focusByTestTagThrowsOnAnErrorItDoesNotKnow() {
        reply("focusByTestTag", "title", """{"error":"boom"}""")

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.focusByTestTag("title") }
        assertEquals("The Akoe driver failed focusByTestTag: boom", error.message)
    }

    @Test
    fun focusByTestTagThrowsOnAReasonItDoesNotKnow() {
        reply("focusByTestTag", "title", """{"node":null,"reason":"sleepy"}""")

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.focusByTestTag("title") }
        assertTrue(error.message, error.message!!.contains("malformed reply to focusByTestTag"))
    }

    @Test
    fun anErrorReplyIsAnEnvironmentErrorNamingTheMethod() {
        reply("doubleTap", json = """{"error":"unknown method: doubleTap"}""")

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.doubleTap() }
        assertEquals("The Akoe driver failed doubleTap: unknown method: doubleTap", error.message)
    }

    @Test
    fun aDisconnectedAccessibilityServiceIsAnEnvironmentError() {
        reply(
            "swipe",
            """{"direction":"right","durationMs":200}""",
            """{"error":"accessibility service is not connected","code":"not-connected"}""",
        )

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.swipe(SwipeDirection.RIGHT, 200) }
        assertTrue(error.message, error.message!!.contains("accessibility service is not connected"))
    }

    @Test
    fun aRefusedCallerIsAnEnvironmentErrorThatNamesTheHandshake() {
        replies["status" to null] = { throw SecurityException("UID 10200 is not authorized") }

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.lastSeq() }
        assertTrue(error.message, error.message!!.contains("AUTHORIZE handshake is missing"))
        assertTrue(error.message, error.message!!.contains("getUiAutomation()"))
    }

    @Test
    fun anInvisibleDriverIsAnEnvironmentErrorThatNamesTheQueriesElement() {
        replies["status" to null] = { throw IllegalArgumentException("Unknown authority") }

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.lastSeq() }
        assertTrue(error.message, error.message!!.contains("<queries>"))
    }

    @Test
    fun noReplyIsAnEnvironmentErrorThatSaysTheDriverStopped() {
        replies["status" to null] = { null }

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.lastSeq() }
        assertTrue(error.message, error.message!!.startsWith("The Akoe driver did not answer status"))
    }

    @Test
    fun malformedJsonIsAnEnvironmentError() {
        reply("status", json = "not json")

        assertThrows(AkoeEnvironmentError::class.java) { client.lastSeq() }
    }

    @Test
    fun requireProtocolAcceptsTheMatchingVersion() {
        reply("status", json = """{"protocolVersion":$PROTOCOL_VERSION,"lastSeq":251}""")

        client.requireProtocol()
        assertEquals(251, client.lastSeq())
    }

    @Test
    fun requireProtocolRejectsAnotherVersion() {
        reply("status", json = """{"protocolVersion":1,"lastSeq":0}""")

        val error = assertThrows(AkoeEnvironmentError::class.java) { client.requireProtocol() }
        assertTrue(error.message, error.message!!.contains("protocol 1"))
    }

    private fun event(seq: Int) = """{"seq":$seq,"time":0,"type":"windows-changed","packageName":null,"windowId":1}"""

    private fun speech(seq: Int, fields: String) =
        """{"seq":$seq,"time":0,"type":"speech","utteranceId":"talkback_1",$fields}"""
}
