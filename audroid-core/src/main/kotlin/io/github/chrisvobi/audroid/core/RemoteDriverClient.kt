package io.github.chrisvobi.audroid.core

import org.json.JSONException
import org.json.JSONObject

internal const val PROTOCOL_VERSION = 1

private const val BOUNDS_EDGES = 4

internal class RemoteDriverClient(
    private val transport: (method: String, arg: String?) -> String?,
    private val talkBackUid: Int,
) : DriverClient {

    fun requireProtocol() {
        val version = read("status") { it.getInt("protocolVersion") }
        if (version != PROTOCOL_VERSION) {
            throw AudroidEnvironmentError(
                "The installed Audroid driver speaks protocol $version, but this Audroid version needs " +
                    "$PROTOCOL_VERSION. Install the driver APK from the same Audroid release.",
            )
        }
    }

    override fun lastSeq(): Long = read("status") { it.getLong("lastSeq") }

    override fun events(afterSeq: Long): Events {
        val events = mutableListOf<JournalEvent>()
        var cursor = afterSeq
        // Why: the driver caps each page to stay under the Binder transaction limit.
        while (true) {
            val page = read("events", cursor.toString()) { reply ->
                val array = reply.getJSONArray("events")
                (0 until array.length()).map(array::getJSONObject).map {
                    it.getLong("seq") to parseEvent(it, talkBackUid)
                }
            }
            if (page.isEmpty()) return Events(events, cursor)
            cursor = page.last().first
            page.mapNotNullTo(events) { it.second }
        }
    }

    override fun swipe(direction: SwipeDirection, durationMs: Long): GestureResult {
        val arg = """{"direction":"${direction.name.lowercase()}","durationMs":$durationMs}"""
        return read("swipe", arg, connected = true) { parseGesture(it) }
    }

    override fun doubleTap(): GestureResult = read("doubleTap", connected = true) { parseGesture(it) }

    override fun focused(): FocusedNode? =
        read("focused", connected = true) { it.optJSONObject("node")?.let(::parseNode) }

    override fun focusByTestTag(tag: String): FocusedNode? {
        val reply = request("focusByTestTag", tag)
        val error = reply.optString("error")
        // Why: right after TalkBack starts, a node can refuse focus for a moment; callers retry.
        if (error.startsWith("no node with testTag") || error.startsWith("could not focus testTag")) return null
        checked("focusByTestTag", reply, connected = true)
        return parse("focusByTestTag", reply) { parseNode(reply.getJSONObject("node")) }
    }

    /** The raw reply, `{"error": ...}` included. Throws for transport failures and malformed JSON. */
    fun request(method: String, arg: String? = null): JSONObject {
        val json = try {
            transport(method, arg)
        } catch (e: SecurityException) {
            throw transportFailure(e)
        } catch (e: IllegalArgumentException) {
            throw transportFailure(e)
        }
        return parse(method, json) { JSONObject(json.orEmpty()) }
    }

    private fun <T> read(method: String, arg: String? = null, connected: Boolean = false, read: (JSONObject) -> T): T {
        val reply = checked(method, request(method, arg), connected)
        return parse(method, reply) { read(reply) }
    }

    private fun checked(method: String, reply: JSONObject, connected: Boolean): JSONObject {
        if (reply.isNull("error")) return reply
        val error = reply.getString("error")
        if (connected && error == "accessibility service is not connected") {
            throw AudroidEnvironmentError(
                "The Audroid driver's accessibility service is not connected, so it cannot reach TalkBack.",
            )
        }
        throw AudroidEnvironmentError("The Audroid driver failed $method: $error")
    }

    private fun <T> parse(method: String, reply: Any?, read: () -> T): T = try {
        read()
    } catch (e: JSONException) {
        throw AudroidEnvironmentError("The Audroid driver sent a malformed reply to $method: $reply", e)
    }
}

private fun transportFailure(e: RuntimeException) = when (e) {
    is SecurityException -> AudroidEnvironmentError(
        "The Audroid driver refused the app under test: the AUTHORIZE handshake is missing, " +
            "or the driver restarted after it. ${e.message}",
        e,
    )

    else -> AudroidEnvironmentError(
        "The app under test cannot see the Audroid driver. Its manifest needs " +
            "<queries><package android:name=\"$DRIVER\"/></queries>.",
        e,
    )
}

private fun parseGesture(reply: JSONObject) =
    GestureResult(parseOutcome(reply.getString("outcome")), reply.getLong("startSeq"), reply.getLong("endSeq"))

internal fun parseEvent(json: JSONObject, talkBackUid: Int): JournalEvent? {
    val seq = json.getLong("seq")
    val time = json.getLong("time")
    val type = json.getString("type")
    if (json.has("error")) return JournalEvent.Unreadable(seq, time, type, json.getString("error"))
    return when (type) {
        "a11y-focused" -> JournalEvent.Focused(seq, time, parseNode(json.getJSONObject("node")))

        "a11y-focus-cleared" -> JournalEvent.FocusCleared(seq, time)

        "clicked" -> JournalEvent.Clicked(seq, time, parseNode(json.getJSONObject("node")))

        // Why: any app can use the driver's TTS engine, so only TalkBack's requests are speech.
        "speech" -> if (json.getInt("callerUid") != talkBackUid) {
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
