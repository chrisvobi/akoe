package io.github.chrisvobi.audroid.core

class FakeDriverClient : DriverClient {
    val journal = mutableListOf<JournalEvent>()
    val gestures = mutableListOf<String>()
    var focused: FocusedNode? = null
    var nodesByTag = mapOf<String, FocusedNode>()
    var onGesture: (FakeDriverClient) -> Unit = {}
    var outcome = GestureOutcome.COMPLETED

    fun nextSeq(): Long = lastSeq() + 1

    override fun lastSeq(): Long = journal.lastOrNull()?.seq ?: 0

    override fun events(afterSeq: Long) = Events(journal.filter { it.seq > afterSeq }, maxOf(afterSeq, lastSeq()))

    override fun swipe(direction: SwipeDirection, durationMs: Long) = gesture("swipe-${direction.name.lowercase()}")

    override fun doubleTap() = gesture("double-tap")

    override fun focused() = focused

    override fun focusByTestTag(tag: String) = nodesByTag[tag]?.also { focused = it }

    private fun gesture(name: String): GestureResult {
        gestures += name
        val start = JournalEvent.GestureStarted(nextSeq(), 0, name).also(journal::add)
        onGesture(this)
        val end = JournalEvent.GestureEnded(nextSeq(), 0, name, outcome).also(journal::add)
        return GestureResult(outcome, start.seq, end.seq)
    }
}
