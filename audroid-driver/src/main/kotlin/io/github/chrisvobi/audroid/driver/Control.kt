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

            else -> failure("unknown method: $method")
        }
    }

    private fun events(arg: String?): JSONObject {
        val afterSeq = if (arg == null) 0L else arg.toLongOrNull() ?: return failure("afterSeq is not a number: $arg")
        val events = journal.since(afterSeq).map {
            JSONObject(it.fields).put("seq", it.seq).put("time", it.time).put("type", it.type)
        }
        return JSONObject().put("events", JSONArray(events))
    }

    private fun failure(message: String) = JSONObject().put("error", message)
}
