package io.github.chrisvobi.akoe.core

internal class FakeClock : Clock {
    var now = 0L

    override fun nowMs() = now

    override fun sleep(ms: Long) {
        now += ms
    }
}

fun node(identity: Int, packageName: String = "app", windowId: Int = 1) =
    FocusedNode(identity, "tag-$identity", packageName, "View", null, null, Bounds(0, 0, 1, 1), windowId)

class FakeDriverClient : DriverClient {
    val journal = mutableListOf<JournalEvent>()
    var focused: FocusedNode? = null
    var read: () -> FocusedNode? = { focused }
    var nodesByTag = mapOf<String, FocusedNode>()
    var onGesture: (FakeDriverClient) -> Unit = {}
    var outcome = GestureOutcome.COMPLETED
    var gestureMs = 0L
    var refusals = 0
    var onFocusByTestTag: (FakeDriverClient) -> Unit = {}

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
        return Events(events, maxOf(afterSeq, lastSeq()))
    }

    override fun swipe(direction: SwipeDirection, durationMs: Long) = gesture("swipe-${direction.name.lowercase()}")

    override fun doubleTap() = gesture("double-tap")

    override fun focused() = read()

    override fun canScroll(direction: SwipeDirection) = false

    override fun focusByTestTag(tag: String): TagFocus {
        onFocusByTestTag(this)
        val node = nodesByTag[tag]
        return when {
            node == null -> TagFocus.Missing

            refusals-- > 0 -> TagFocus.Refused

            node == focused() -> TagFocus.Focused(node)

            else -> {
                focused = node
                record { JournalEvent.Focused(it, 0, node) }
                TagFocus.Focused(node)
            }
        }
    }

    private fun gesture(name: String): GestureResult {
        val start = JournalEvent.GestureStarted(nextSeq(), 0, name).also(journal::add)
        onGesture(this)
        val end = JournalEvent.GestureEnded(nextSeq(), gestureMs, name, outcome).also(journal::add)
        return GestureResult(outcome, start.seq, end.seq)
    }
}

fun testSession(driver: DriverClient, config: AkoeConfig) = AkoeSession(driver, config, {}, "app", {}, FakeClock())
