package io.github.chrisvobi.akoe.core

class FakeDriverClient : DriverClient {
    val journal = mutableListOf<JournalEvent>()
    var focused: FocusedNode? = null
    var nodesByTag = mapOf<String, FocusedNode>()
    var onGesture: (FakeDriverClient) -> Unit = {}
    var outcome = GestureOutcome.COMPLETED

    private fun nextSeq(): Long = lastSeq() + 1

    override fun lastSeq(): Long = journal.lastOrNull()?.seq ?: 0

    var onEvents: (FakeDriverClient) -> Unit = {}
    val reads = mutableListOf<Long>()

    fun record(event: (seq: Long) -> JournalEvent) {
        journal += event(nextSeq())
    }

    override fun events(afterSeq: Long): Events {
        reads += afterSeq
        onEvents(this)
        val events = journal.filter { it.seq > afterSeq }
        (listOf(afterSeq) + events.map { it.seq }).zipWithNext()
            .firstOrNull { (previous, seq) -> seq > previous + 1 }
            ?.let { (previous, seq) -> throw journalGap(previous, seq) }
        return Events(events, maxOf(afterSeq, lastSeq()))
    }

    override fun swipe(direction: SwipeDirection, durationMs: Long) = gesture("swipe-${direction.name.lowercase()}")

    override fun doubleTap() = gesture("double-tap")

    override fun focused() = focused

    override fun focusByTestTag(tag: String) = nodesByTag[tag]?.also { focused = it }

    private fun gesture(name: String): GestureResult {
        val start = JournalEvent.GestureStarted(nextSeq(), 0, name).also(journal::add)
        onGesture(this)
        val end = JournalEvent.GestureEnded(nextSeq(), 0, name, outcome).also(journal::add)
        return GestureResult(outcome, start.seq, end.seq)
    }
}
