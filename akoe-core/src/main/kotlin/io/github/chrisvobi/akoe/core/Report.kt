package io.github.chrisvobi.akoe.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TRANSCRIPT_STEPS = 10
private const val TIMELINE_NAME_CHARS = 46

/**
 * The node as failure messages name it: its text, content description and id, or else its class, and whether it is in
 * the on-screen keyboard.
 */
@InternalAkoeApi
fun FocusedNode.describe(): String {
    val name = listOfNotNull(
        text?.let { "text \"$it\"" },
        contentDescription?.let { "contentDescription \"$it\"" },
        viewId?.let { if (":id/" in it) "viewId '$it'" else "testTag '$it'" },
    ).ifEmpty { listOf("a node with no text ($className)") }.joinToString(", ")
    return if (isKeyboard) "$name, in the on-screen keyboard" else name
}

/** One numbered line per stop: what TalkBack said there, or the node, named by [describe], if it said nothing. */
@InternalAkoeApi
fun List<Stop>.numbered(describe: (FocusedNode) -> String = FocusedNode::describe): String =
    withIndex().joinToString("\n") { (i, stop) -> "  ${i + 1}. ${stop.said(describe)}" }

/**
 * The last steps of a timeline, one numbered line each, under a heading; [describe] names silent nodes. A node
 * without a name is shown by what TalkBack last said on it.
 */
@InternalAkoeApi
fun List<TimelineStep>.transcript(describe: (FocusedNode) -> String = FocusedNode::describe): String {
    if (isEmpty()) return "No TalkBack steps yet."
    val skipped = (size - TRANSCRIPT_STEPS).coerceAtLeast(0)
    val heading = if (skipped > 0) "The last $TRANSCRIPT_STEPS of $size TalkBack steps:" else "TalkBack steps:"
    fun name(node: FocusedNode, before: List<Stop>): String {
        val heard = before.lastOrNull { it.node.identity == node.identity && it.speech.isNotEmpty() }
        val unnamed = node.copy(text = null, contentDescription = null, viewId = null).describe()
        return describe(node).let { if (it == unnamed && heard != null) heard.speech.quoted() else it }
    }
    val lines = indices.drop(skipped).map { i ->
        "  ${i + 1}. ${this[i].line { name(it, take(i).mapNotNull(TimelineStep::stop)) }}"
    }
    return (listOf(heading) + lines).joinToString("\n")
}

private fun Stop.said(describe: (FocusedNode) -> String): String =
    if (speech.isEmpty()) describe(node) else speech.quoted()

private fun TimelineStep.line(describe: (FocusedNode) -> String): String {
    val outcome = when {
        error != null -> "failed: $error"
        stop == null -> "nothing has focus"
        !moved && action.startsWith("swipe") -> "focus stayed, ${stop.said(describe)}"
        else -> stop.said(describe)
    }
    val late = when {
        action == WAIT_FOR_FOCUS -> " (focus did not settle)"
        isSilentMove -> " (TalkBack said nothing in time)"
        missedClick() -> " (TalkBack did not react)"
        else -> " (TalkBack did not go quiet in time)"
    }
    return "$action -> $outcome" + if (timedOut) late else ""
}

private val TimelineStep.isSilentMove
    get() = moved && !action.startsWith("double tap") && stop?.speech?.all { it.isEmpty() } == true

/**
 * The timeline file name for a test, at most 60 characters: its simple class name and method, cut if long, and a hash
 * of its full name.
 */
@InternalAkoeApi
fun timelineFileName(className: String, methodName: String?): String {
    // Why: Windows cannot copy a file to a path over 260 characters, and Gradle's output folder takes about 180.
    val name = "${className.substringAfterLast('.')}.$methodName".take(TIMELINE_NAME_CHARS)
    val hash = Integer.toHexString("$className.$methodName".hashCode())
    return "${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}-$hash.json"
}

/**
 * Writes [timelines], one per session, as JSON to the first of [targets] that can be written, and returns [failure] as
 * the same Akoe error type with [device], the file and its target's text (how to get the file off the device) added to
 * its message. Other failures, and failures without steps, come back unchanged.
 */
@InternalAkoeApi
fun reportFailure(
    failure: Throwable,
    timelines: List<List<TimelineStep>>,
    targets: List<Pair<File, String>>,
    device: String,
): Throwable {
    val akoe = failure is AkoeAssertionError || failure is AkoeEnvironmentError
    if (!akoe || timelines.all { it.isEmpty() }) return failure
    val errors = mutableListOf<String>()
    // Why: any error here (IO, security, JSON) must not replace the test's real failure.
    val json = try {
        timelineJson(timelines, device)
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        errors += "Could not build the timeline: $e"
        null
    }
    val saved = json?.let { text ->
        targets.firstNotNullOfOrNull { (file, pull) ->
            try {
                file.parentFile?.mkdirs()
                file.writeText(text)
                "Full timeline: ${file.path}\n$pull"
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                errors += "Could not write the timeline to ${file.path}: $e"
                null
            }
        }
    }
    val message = (listOf("${failure.message}", "$device.") + errors + listOfNotNull(saved)).joinToString("\n")
    val report = when (failure) {
        is AkoeAssertionError -> AkoeAssertionError(message)
        else -> AkoeEnvironmentError(message, failure.cause)
    }
    return report.apply { stackTrace = failure.stackTrace }
}

internal fun timelineJson(timelines: List<List<TimelineStep>>, device: String): String = JSONObject()
    .put("device", device)
    .put("sessions", JSONArray(timelines.map { steps -> JSONArray(steps.map { it.json() }) }))
    .toString(2)

private fun TimelineStep.json() = JSONObject()
    .put("action", action)
    .put("startMs", startMs)
    .put("endMs", endMs)
    .put("moved", moved)
    .put("timedOut", timedOut)
    .put("error", error)
    .put("stop", stop?.let { JSONObject().put("node", it.node.json(flags = true)).put("speech", JSONArray(it.speech)) })
    .put("events", JSONArray(events.map { it.json() }))

// Why: the driver reads these flags only for the focused node; journal events never carry them.
private fun FocusedNode.json(flags: Boolean = false) = JSONObject()
    .put("identity", identity)
    .put("viewId", viewId)
    .put("packageName", packageName)
    .put("className", className)
    .put("text", text)
    .put("contentDescription", contentDescription)
    .put("bounds", JSONArray(listOf(bounds.left, bounds.top, bounds.right, bounds.bottom)))
    .put("windowId", windowId)
    .put("composeId", composeId)
    .apply { if (flags) put("isCompose", isCompose).put("isKeyboard", isKeyboard) }

private fun JournalEvent.json(): JSONObject {
    val json = JSONObject().put("seq", seq).put("elapsedRealtimeMs", time)
    return when (this) {
        is JournalEvent.Focused -> json.put("type", "Focused").put("node", node.json())

        is JournalEvent.Clicked -> json.put("type", "Clicked").put("node", node.json())

        is JournalEvent.Speech -> json.put("type", "Speech").put("text", text).put("utteranceId", utteranceId)

        is JournalEvent.GestureStarted -> json.put("type", "GestureStarted").put("gesture", gesture)

        is JournalEvent.GestureEnded ->
            json.put("type", "GestureEnded").put("gesture", gesture).put("outcome", outcome.name)

        is JournalEvent.Unreadable -> json.put("type", "Unreadable").put("driverType", type).put("error", error)

        is JournalEvent.Other -> json.put("type", "Other").put("driverType", type)

        is JournalEvent.FocusCleared -> json.put("type", "FocusCleared")

        is JournalEvent.SpeechStopped -> json.put("type", "SpeechStopped")
    }
}
