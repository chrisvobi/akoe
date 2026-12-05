package io.github.chrisvobi.akoe.core

private const val TRANSCRIPT_STEPS = 10

/** The node as failure messages name it: its text, content description and id, or else its class. */
@InternalAkoeApi
fun FocusedNode.describe(): String = listOfNotNull(
    text?.let { "text \"$it\"" },
    contentDescription?.let { "contentDescription \"$it\"" },
    viewId?.let { if (":id/" in it) "viewId '$it'" else "testTag '$it'" },
).ifEmpty { listOf("a $className with no text") }.joinToString(", ")

/** One numbered line per stop: what TalkBack said there, or the node if it said nothing. */
@InternalAkoeApi
fun List<Stop>.numbered(): String = withIndex().joinToString("\n") { (i, stop) -> "  ${i + 1}. ${stop.said()}" }

/** The last steps of a timeline, one numbered line each, under a heading. */
@InternalAkoeApi
fun List<TimelineStep>.transcript(): String {
    if (isEmpty()) return "No TalkBack steps yet."
    val skipped = (size - TRANSCRIPT_STEPS).coerceAtLeast(0)
    val heading = if (skipped > 0) "The last $TRANSCRIPT_STEPS of $size TalkBack steps:" else "TalkBack steps:"
    val lines = drop(skipped).withIndex().map { (i, step) -> "  ${skipped + i + 1}. ${step.line()}" }
    return (listOf(heading) + lines).joinToString("\n")
}

private fun Stop.said(): String = if (speech.isEmpty()) node.describe() else speech.toString()

private fun TimelineStep.line(): String {
    val outcome = when {
        error != null -> "failed: $error"
        stop == null -> "nothing has focus"
        !moved && action.startsWith("swipe") -> "focus stayed, ${stop.said()}"
        else -> stop.said()
    }
    return "$action -> $outcome" + if (timedOut) " (TalkBack did not go quiet in time)" else ""
}
