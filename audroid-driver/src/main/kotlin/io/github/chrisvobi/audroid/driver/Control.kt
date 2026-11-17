package io.github.chrisvobi.audroid.driver

import org.json.JSONArray
import org.json.JSONObject

internal const val PROTOCOL_VERSION = 1

internal const val MAX_EVENTS_PER_CALL = 500

// Why: one Binder transaction is limited to about 1 MB and Bundle strings are UTF-16.
internal const val MAX_CHARS_PER_CALL = 200_000

internal class Control(private val allowlist: Allowlist, private val journal: Journal) {

    fun call(callerUid: Int, callerPackages: Collection<String>, method: String, arg: String?): JSONObject {
        if (!allowlist.allows(callerUid, callerPackages)) {
            throw SecurityException("UID $callerUid is not authorized; send the AUTHORIZE broadcast from the shell")
        }
        return when (method) {
            "status" -> JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("lastSeq", journal.lastSeq())

            "events" -> events(arg)

            "clear" -> {
                journal.clear()
                JSONObject().put("ok", true)
            }

            else -> failure("unknown method: $method")
        }
    }

    private fun events(arg: String?): JSONObject {
        val afterSeq = if (arg == null) 0L else arg.toLongOrNull() ?: return failure("afterSeq is not a number: $arg")
        val events = JSONArray()
        var chars = 0
        for (event in journal.since(afterSeq, MAX_EVENTS_PER_CALL)) {
            val json = JSONObject(event.fields).put("seq", event.seq).put("time", event.time).put("type", event.type)
            chars += json.toString().length
            if (chars > MAX_CHARS_PER_CALL && events.length() > 0) break
            events.put(json)
        }
        return JSONObject().put("events", events)
    }

    private fun failure(message: String) = JSONObject().put("error", message)
}
