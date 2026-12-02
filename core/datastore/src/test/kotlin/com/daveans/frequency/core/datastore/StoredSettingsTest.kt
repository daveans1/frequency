package com.daveans.frequency.core.datastore

import com.daveans.frequency.core.model.ThemeMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class StoredSettingsTest {

    @Test
    fun `settings survive a write and read`() = runTest {
        val original = StoredSettings(themeMode = ThemeMode.Dark.name, tintPlayerFromCover = false)
        val out = ByteArrayOutputStream()
        StoredSettingsSerializer.writeTo(original, out)
        val read = StoredSettingsSerializer.readFrom(ByteArrayInputStream(out.toByteArray()))
        assertEquals(original, read)
    }

    @Test
    fun `an older file without new fields still reads`() = runTest {
        val read = StoredSettingsSerializer.readFrom(ByteArrayInputStream("""{"themeMode":"Light"}""".toByteArray()))
        assertEquals(ThemeMode.Light, read.toUserSettings().themeMode)
        assertEquals(true, read.toUserSettings().tintPlayerFromCover)
    }

    @Test
    fun `an unknown theme falls back to system`() {
        assertEquals(ThemeMode.System, StoredSettings(themeMode = "Sepia").toUserSettings().themeMode)
    }
}
