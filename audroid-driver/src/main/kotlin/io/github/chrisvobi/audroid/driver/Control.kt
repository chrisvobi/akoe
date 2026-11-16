package io.github.chrisvobi.audroid.driver

import org.json.JSONArray
import org.json.JSONObject

internal const val PROTOCOL_VERSION = 1

internal class Control(private val allowlist: Allowlist, private val journal: Journal) {

    fun call(callerUid: Int, method: String, arg: String?): JSONObject {
        if (callerUid !in allowlist) {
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

            else -> error("unknown method: $method")
        }
    }

    private fun events(arg: String?): JSONObject {
        val afterSeq = if (arg == null) 0L else arg.toLongOrNull() ?: return error("afterSeq is not a number: $arg")
        val events = JSONArray()
        journal.since(afterSeq).forEach { event ->
            events.put(
                JSONObject(event.fields)
                    .put("seq", event.seq)
                    .put("time", event.time)
                    .put("type", event.type),
            )
        }
        return JSONObject().put("events", events)
    }

    private fun error(message: String) = JSONObject().put("error", message)
}
