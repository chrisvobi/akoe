package io.github.chrisvobi.akoe.core

import org.json.JSONException
import org.json.JSONObject

internal const val PROTOCOL_VERSION = 1

private const val BOUNDS_EDGES = 4

// Why: a UID is userId * 100 000 + appId, and `pm list packages -U` reports the UID of user 0.
private const val PER_USER_RANGE = 100_000

internal class RemoteDriverClient(
    private val transport: (method: String, arg: String?) -> String?,
    talkBackUid: () -> Int,
) : DriverClient {
    private val talkBackUid by lazy(talkBackUid)

    fun requireProtocol() {
        val version = read("status") { it.getInt("protocolVersion") }
        if (version != PROTOCOL_VERSION) {
            throw AkoeEnvironmentError(
                "The installed Akoe driver speaks protocol $version, but this Akoe version needs " +
                    "$PROTOCOL_VERSION. Install the driver APK from the same Akoe release.",
            )
        }
    }

    override fun lastSeq(): Long = read("status") { it.getLong("lastSeq") }

    override fun events(afterSeq: Long): Events {
        val events = mutableListOf<JournalEvent>()
        var cursor = afterSeq
        // Why: the driver caps each page to stay under the Binder transaction limit.
        while (true) {
            val page = read("events", cursor.toString()) { it.getJSONArray("events") }
            if (page.length() == 0) return Events(events, cursor)
            parse("events", page) {
                for (i in 0 until page.length()) {
                    val json = page.getJSONObject(i)
                    val seq = json.getLong("seq")
                    if (seq > cursor + 1) throw journalGap(cursor, seq)
                    cursor = seq
                    parseEvent(json, talkBackUid)?.let(events::add)
                }
            }
        }
    }

    override fun swipe(direction: SwipeDirection, durationMs: Long): GestureResult {
        val arg = """{"direction":"${direction.name.lowercase()}","durationMs":$durationMs}"""
        return read("swipe", arg) { parseGesture(it) }
    }

    override fun doubleTap(): GestureResult = read("doubleTap") { parseGesture(it) }

    override fun focused(): FocusedNode? = read("focused") { it.optJSONObject("node")?.let(::parseNode) }

    override fun focusByTestTag(tag: String): FocusedNode? {
        val reply = request("focusByTestTag", tag)
        val error = reply.optString("error")
        // Why: right after TalkBack starts, a node can refuse focus for a moment; callers retry.
        if (error.startsWith("no node with testTag") || error.startsWith("could not focus testTag")) return null
        checked("focusByTestTag", reply)
        return parse("focusByTestTag", reply) { parseNode(reply.getJSONObject("node")) }
    }

    fun request(method: String, arg: String? = null): JSONObject {
        val json = try {
            transport(method, arg)
        } catch (e: SecurityException) {
            throw AkoeEnvironmentError(
                "The Akoe driver refused the app under test: the AUTHORIZE handshake is missing, " +
                    "or the driver restarted after it. ${e.message}",
                e,
            )
        } catch (e: IllegalArgumentException) {
            throw AkoeEnvironmentError(
                "The app under test cannot see the Akoe driver. Its manifest needs " +
                    "<queries><package android:name=\"$DRIVER\"/></queries>.",
                e,
            )
        }
        return parse(method, json) { JSONObject(json.orEmpty()) }
    }

    private fun <T> read(method: String, arg: String? = null, read: (JSONObject) -> T): T {
        val reply = checked(method, request(method, arg))
        return parse(method, reply) { read(reply) }
    }

    private fun checked(method: String, reply: JSONObject): JSONObject {
        if (reply.isNull("error")) return reply
        val error = reply.getString("error")
        if (error == "accessibility service is not connected") {
            throw AkoeEnvironmentError(
                "The Akoe driver's accessibility service is not connected, so it cannot reach TalkBack.",
            )
        }
        throw AkoeEnvironmentError("The Akoe driver failed $method: $error")
    }

    private fun <T> parse(method: String, reply: Any?, read: () -> T): T = try {
        read()
    } catch (e: JSONException) {
        throw AkoeEnvironmentError("The Akoe driver sent a malformed reply to $method: $reply", e)
    }
}

// Why: the driver keeps 10 000 events, so a gap means something flooded it between two reads.
internal fun journalGap(cursor: Long, seq: Long) = AkoeEnvironmentError(
    "The Akoe driver's journal discarded events ${cursor + 1} to ${seq - 1} before Akoe read them, so the " +
        "record of TalkBack's focus and speech is incomplete. Something on the device is flooding " +
        "accessibility events.",
)

private fun parseGesture(reply: JSONObject) =
    GestureResult(parseOutcome(reply.getString("outcome")), reply.getLong("startSeq"), reply.getLong("endSeq"))

internal fun parseEvent(json: JSONObject, talkBackUid: Int): JournalEvent? {
    val seq = json.getLong("seq")
    val time = json.getLong("time")
    val type = json.getString("type")
    if (json.has("error")) return JournalEvent.Unreadable(seq, time, type, json.getString("error"))
    // Why: one bad event must not fail every later read, since the cursor could never move past it.
    return try {
        parseFields(json, seq, time, type, talkBackUid)
    } catch (e: JSONException) {
        JournalEvent.Unreadable(seq, time, type, e.message.orEmpty())
    }
}

private fun parseFields(json: JSONObject, seq: Long, time: Long, type: String, talkBackUid: Int): JournalEvent? =
    when (type) {
        "a11y-focused" -> JournalEvent.Focused(seq, time, parseNode(json.getJSONObject("node")))

        "a11y-focus-cleared" -> JournalEvent.FocusCleared(seq, time)

        "clicked" -> JournalEvent.Clicked(seq, time, parseNode(json.getJSONObject("node")))

        // Why: any app can use the driver's TTS engine, so only TalkBack's requests are speech.
        "speech" -> if (json.getInt("callerUid") % PER_USER_RANGE != talkBackUid % PER_USER_RANGE) {
            null
        } else {
            JournalEvent.Speech(seq, time, json.stringOrNull("text"), json.stringOrNull("utteranceId"))
        }

        "speech-stop" -> JournalEvent.SpeechStopped(seq, time)

        "gesture-start" -> JournalEvent.GestureStarted(seq, time, json.getString("gesture"))

        "gesture-end" -> JournalEvent.GestureEnded(
            seq,
            time,
            json.getString("gesture"),
            parseOutcome(json.getString("outcome")),
        )

        else -> JournalEvent.Other(seq, time, type)
    }

// Why: a rectangle has four edges.
@Suppress("DestructuringDeclarationWithTooManyEntries")
internal fun parseNode(json: JSONObject): FocusedNode {
    val edges = json.getJSONArray("bounds")
    val (left, top, right, bottom) = IntArray(BOUNDS_EDGES, edges::getInt)
    return FocusedNode(
        identity = json.getInt("identity"),
        viewId = json.stringOrNull("viewId"),
        packageName = json.stringOrNull("packageName"),
        className = json.stringOrNull("className"),
        text = json.stringOrNull("text"),
        contentDescription = json.stringOrNull("contentDescription"),
        bounds = Bounds(left, top, right, bottom),
        windowId = json.getInt("windowId"),
    )
}

private fun parseOutcome(outcome: String): GestureOutcome =
    GestureOutcome.entries.firstOrNull { it.name.equals(outcome, ignoreCase = true) }
        ?: throw JSONException("unknown gesture outcome: $outcome")

// Why: optString turns JSON null into the string "null".
private fun JSONObject.stringOrNull(key: String): String? = if (isNull(key)) null else getString(key)
