package com.daveans.frequency

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A play that couldn't reach YouTube Music yet (offline, or the connection timed out). */
@Serializable
data class PendingListen(
    val videoId: String,
    val title: String,
    val playedSeconds: Int,
    val lengthSeconds: Int?,
    /** When it was heard, on this phone's clock. */
    val atMs: Long,
)

/**
 * Plays waiting to be sent to YouTube Music history, oldest first, kept in a small file so they
 * survive the app closing. Holds at most [MAX] plays and none older than [MAX_AGE_MS]; past that
 * the oldest are dropped, since a very late report does little for history or recommendations.
 */
class ListenQueue(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PendingListen.serializer())
    private val lock = Mutex()

    suspend fun add(listen: PendingListen) = edit { it + listen }

    /** The plays waiting, oldest first. */
    suspend fun pending(): List<PendingListen> = lock.withLock { read() }

    suspend fun remove(listen: PendingListen) = edit { list -> list - listen }

    suspend fun size(): Int = pending().size

    /** Forgets every waiting play, for signing out. */
    suspend fun clear() = edit { emptyList() }

    private suspend fun edit(change: (List<PendingListen>) -> List<PendingListen>) = lock.withLock {
        write(change(read()))
    }

    private suspend fun read(): List<PendingListen> = withContext(Dispatchers.IO) {
        val list = runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())
        trim(list)
    }

    private suspend fun write(list: List<PendingListen>) = withContext(Dispatchers.IO) {
        val kept = trim(list)
        if (kept.isEmpty()) {
            file.delete()
        } else {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, kept))
            tmp.renameTo(file)
        }
        Unit
    }

    private fun trim(list: List<PendingListen>): List<PendingListen> {
        val oldest = now() - MAX_AGE_MS
        return list.filter { it.atMs >= oldest }.takeLast(MAX)
    }

    companion object {
        const val MAX = 500
        const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
}
