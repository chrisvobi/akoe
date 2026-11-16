package io.github.chrisvobi.audroid.driver

internal class Journal(private val capacity: Int, private val clock: () -> Long) {

    data class Event(val seq: Long, val time: Long, val type: String, val fields: Map<String, Any?>)

    private val events = ArrayDeque<Event>()
    private var lastSeq = 0L

    @Synchronized
    fun record(type: String, fields: Map<String, Any?> = emptyMap()): Long {
        lastSeq++
        events.addLast(Event(lastSeq, clock(), type, fields))
        if (events.size > capacity) events.removeFirst()
        return lastSeq
    }

    @Synchronized
    fun since(afterSeq: Long): List<Event> = events.filter { it.seq > afterSeq }

    @Synchronized
    fun lastSeq(): Long = lastSeq

    @Synchronized
    fun clear() = events.clear()
}
