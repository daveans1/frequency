package com.daveans.frequency.core.datastore

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.OutputStream

class SettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** DataStore before 1.3.0 never told that reader about the change. */
    @Test
    fun `a change reaches someone who starts reading while it is being saved`() = runBlocking {
        val saving = CompletableDeferred<Unit>()
        val disk = CompletableDeferred<Unit>()
        val slowDisk = object : Serializer<StoredSettings> by StoredSettingsSerializer {
            override suspend fun writeTo(t: StoredSettings, output: OutputStream) {
                saving.complete(Unit)
                disk.await()
                StoredSettingsSerializer.writeTo(t, output)
            }
        }
        val scope = CoroutineScope(Dispatchers.IO)
        val repository = SettingsRepository(
            DataStoreFactory.create(slowDisk, scope = scope) { folder.root.resolve("settings.json") },
        )
        try {
            assertFalse(repository.settings.first().hasFinishedWelcome)
            scope.launch { repository.setHasFinishedWelcome(true) }
            withTimeout(10_000) { saving.await() }

            val reading = CompletableDeferred<Unit>()
            val change = scope.async {
                repository.settings.onEach { reading.complete(Unit) }.first { it.hasFinishedWelcome }
            }
            withTimeout(10_000) { reading.await() }
            disk.complete(Unit)
            assertTrue(withTimeout(10_000) { change.await() }.hasFinishedWelcome)
        } finally {
            scope.cancel()
        }
    }
}
