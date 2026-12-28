package io.github.chrisvobi.akoe.driver

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val PROTOCOL_VERSION = 7

internal const val MAX_EVENTS_PER_CALL = 500

// Why: one Binder transaction is limited to about 1 MB and Bundle strings are UTF-16.
internal const val MAX_CHARS_PER_CALL = 200_000

internal const val DEFAULT_SWIPE_MS = 200L
internal const val MAX_GESTURE_MS = 10_000L

internal class Control(
    private val allowlist: Allowlist,
    private val journal: Journal,
    private val device: () -> Device?,
) {

    fun call(callerUid: Int, callerPackages: Collection<String>, method: String, arg: String?): JSONObject {
        if (!allowlist.allows(callerUid, callerPackages)) {
            throw SecurityException("UID $callerUid is not authorized; send the AUTHORIZE broadcast from the shell")
        }
        return when (method) {
            "status" -> JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("lastSeq", journal.lastSeq())

            "events" -> events(arg)

            "swipe" -> withDevice { swipe(it, arg) }

            "doubleTap" -> withDevice { gesture(it, "double-tap", doubleTapStrokes(it.screenWidth, it.screenHeight)) }

            "focused" -> withDevice {
                JSONObject().put(
                    "node",
                    it.focused()?.let { node -> JSONObject(node) } ?: JSONObject.NULL,
                )
            }

            "canScroll" -> withDevice { canScroll(it, arg) }

            "focusByTestTag" -> withDevice { focusByTestTag(it, arg) }

            else -> failure("unknown method: $method")
        }
    }

    private fun withDevice(block: (Device) -> JSONObject): JSONObject =
        device()?.let(block) ?: failure("accessibility service is not connected").put("code", "not-connected")

    private fun canScroll(device: Device, direction: String?): JSONObject = when (direction) {
        "up", "down" -> JSONObject().put("canScroll", device.canScroll(up = direction == "up"))
        else -> failure("unknown direction: $direction")
    }

    private fun focusByTestTag(device: Device, tag: String?): JSONObject {
        if (tag.isNullOrEmpty()) return failure("missing testTag")
        return when (val result = device.focusByTestTag(tag)) {
            TagFocus.Missing -> JSONObject().put("node", JSONObject.NULL).put("reason", "missing")
            TagFocus.Refused -> JSONObject().put("node", JSONObject.NULL).put("reason", "refused")
            is TagFocus.Focused -> JSONObject().put("node", JSONObject(result.node))
        }
    }

    private fun swipe(device: Device, arg: String?): JSONObject {
        val params = arg?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return failure("swipe arg is not a JSON object: $arg")
        val direction = params.optString("direction")
        val rawDuration = params.opt("durationMs") ?: DEFAULT_SWIPE_MS
        val durationMs = (rawDuration as? Int)?.toLong() ?: rawDuration as? Long ?: 0L
        val strokes = swipeStrokes(direction, device.screenWidth, device.screenHeight, durationMs)
        return when {
            durationMs !in 1..MAX_GESTURE_MS ->
                failure("durationMs must be an integer in 1..$MAX_GESTURE_MS: $rawDuration")

            strokes == null -> failure("unknown direction: $direction")

            else -> gesture(device, "swipe-$direction", strokes)
        }
    }

    private fun gesture(device: Device, name: String, strokes: List<Stroke>): JSONObject {
        val startSeq = journal.record("gesture-start", mapOf("gesture" to name))
        val outcome = device.dispatch(strokes)
        val endSeq = journal.record("gesture-end", mapOf("gesture" to name, "outcome" to outcome))
        return JSONObject().put("outcome", outcome).put("startSeq", startSeq).put("endSeq", endSeq)
    }

    private fun events(arg: String?): JSONObject {
        val afterSeq = if (arg == null) 0L else arg.toLongOrNull() ?: return failure("afterSeq is not a number: $arg")
        val events = JSONArray()
        var chars = 0
        for (event in journal.since(afterSeq, MAX_EVENTS_PER_CALL)) {
            val (json, text) = serialize(event)
            chars += text.length
            if (chars > MAX_CHARS_PER_CALL && events.length() > 0) break
            events.put(json)
        }
        return JSONObject().put("events", events).put("lastSeq", journal.lastSeq())
    }

    // Why: Android's JSONObject(Map) accepts a NaN and its toString() then returns null instead of throwing.
    private fun serialize(event: Journal.Event): Pair<JSONObject, String> {
        val json = try {
            withHeader(JSONObject(event.fields), event)
        } catch (_: JSONException) {
            null
        }
        val text: String? = json?.toString()
        if (json != null && text != null) return json to text
        val error = withHeader(JSONObject().put("error", "fields cannot be serialized"), event)
        return error to error.toString()
    }

    private fun withHeader(json: JSONObject, event: Journal.Event) =
        json.put("seq", event.seq).put("time", event.time).put("type", event.type)

    private fun failure(message: String) = JSONObject().put("error", message)
}
