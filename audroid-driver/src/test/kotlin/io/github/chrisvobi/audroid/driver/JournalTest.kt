package io.github.chrisvobi.audroid.driver

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class JournalTest {

    private var now = 100L
    private val journal = Journal(capacity = 3) { now++ }

    @Test
    fun recordsEventsInOrderWithSequenceAndTime() {
        journal.record("a", mapOf("x" to 1))
        journal.record("b")

        assertEquals(
            listOf(Journal.Event(1, 100, "a", mapOf("x" to 1)), Journal.Event(2, 101, "b", emptyMap())),
            journal.since(0),
        )
        assertEquals(2, journal.lastSeq())
    }

    @Test
    fun sinceReturnsOnlyLaterEvents() {
        repeat(3) { journal.record("e$it") }

        assertEquals(listOf(3L), journal.since(2).map { it.seq })
        assertEquals(emptyList<Journal.Event>(), journal.since(3))
    }

    @Test
    fun dropsOldestEventsBeyondCapacity() {
        repeat(5) { journal.record("e$it") }

        assertEquals(listOf(3L, 4L, 5L), journal.since(0).map { it.seq })
        assertEquals(listOf(4L, 5L), journal.since(3).map { it.seq })
        assertEquals(emptyList<Journal.Event>(), journal.since(9))
        assertEquals(listOf(3L, 4L, 5L), journal.since(Long.MIN_VALUE).map { it.seq })
    }

    @Test
    fun sinceReturnsAtMostLimitOldestFirst() {
        repeat(3) { journal.record("e$it") }

        assertEquals(listOf(2L, 3L), journal.since(1, limit = 5).map { it.seq })
        assertEquals(listOf(1L, 2L), journal.since(0, limit = 2).map { it.seq })
    }

    @Test
    fun recordedFieldsDoNotChangeWhenTheCallerReusesItsMap() {
        val fields = mutableMapOf<String, Any?>("text" to "Search")
        journal.record("speech", fields)
        fields["text"] = "Button"

        assertEquals("Search", journal.since(0).single().fields["text"])
    }

    @Test
    fun clearKeepsSequenceRunning() {
        journal.record("a")
        journal.clear()
        journal.record("b")

        assertEquals(listOf(2L), journal.since(0).map { it.seq })
        assertEquals(2, journal.lastSeq())
    }

    @Test
    fun concurrentRecordsGetUniqueSequenceNumbers() {
        val big = Journal(capacity = 10_000) { 0 }
        val pool = Executors.newFixedThreadPool(8)
        repeat(8) { pool.execute { repeat(1_000) { big.record("e") } } }
        pool.shutdown()
        pool.awaitTermination(10, TimeUnit.SECONDS)

        assertEquals((1L..8_000L).toList(), big.since(0).map { it.seq })
    }
}
