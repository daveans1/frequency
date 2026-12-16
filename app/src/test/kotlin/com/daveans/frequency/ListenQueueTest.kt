package com.daveans.frequency

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ListenQueueTest {
    private val dir = Files.createTempDirectory("listens").toFile()
    private val file = File(dir, "pending-listens.json")
    private var now = 100L * 24 * 60 * 60 * 1000

    private fun play(id: String, at: Long = now) = PendingListen(id, "Song $id", 40, 200, at)

    @Test
    fun `plays wait in order and survive a restart`() = runBlocking {
        val queue = ListenQueue(file) { now }
        queue.add(play("a"))
        queue.add(play("b"))
        queue.add(play("c"))
        queue.remove(play("b"))
        // A new queue on the same file, as after the app restarts.
        assertEquals(listOf("a", "c"), ListenQueue(file) { now }.pending().map { it.videoId })
    }

    @Test
    fun `old plays are dropped and the queue is capped`() = runBlocking {
        val queue = ListenQueue(file) { now }
        queue.add(play("old", at = now - ListenQueue.MAX_AGE_MS - 1))
        repeat(ListenQueue.MAX + 5) { queue.add(play("p$it")) }
        val pending = queue.pending()
        assertEquals(ListenQueue.MAX, pending.size)
        assertEquals("p5", pending.first().videoId)
        assertFalse(pending.any { it.videoId == "old" })
    }

    @Test
    fun `clearing removes the file`() = runBlocking {
        val queue = ListenQueue(file) { now }
        queue.add(play("a"))
        queue.clear()
        assertEquals(emptyList<PendingListen>(), queue.pending())
        assertFalse(file.exists())
    }

    @Test
    fun `a damaged file reads as empty`() = runBlocking {
        file.writeText("{not json")
        assertEquals(emptyList<PendingListen>(), ListenQueue(file) { now }.pending())
    }
}
