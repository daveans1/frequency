package com.daveans.frequency.core.datastore

import com.daveans.frequency.core.model.ColorStyle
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
    fun `video downloads default to 480p and ignore a height the app doesn't offer`() {
        assertEquals(480, StoredSettings().toUserSettings().videoDownloadQuality)
        assertEquals(480, StoredSettings(videoDownloadQuality = 333).toUserSettings().videoDownloadQuality)
        assertEquals(720, StoredSettings(videoDownloadQuality = 720).toUserSettings().videoDownloadQuality)
    }

    @Test
    fun `the storage limit starts at 10 GB`() {
        assertEquals(10L * 1024, StoredSettings().toUserSettings().downloadLimitMb)
    }

    @Test
    fun `an unknown theme falls back to system`() {
        assertEquals(ThemeMode.System, StoredSettings(themeMode = "Sepia").toUserSettings().themeMode)
    }

    @Test
    fun `the colour style starts as Tide and survives a write and read`() = runTest {
        assertEquals(ColorStyle.Tide, StoredSettings().toUserSettings().colorStyle)
        assertEquals(ColorStyle.Tide, StoredSettings(colorStyle = "Neon").toUserSettings().colorStyle)
        val out = ByteArrayOutputStream()
        StoredSettingsSerializer.writeTo(StoredSettings.from(StoredSettings().toUserSettings().copy(colorStyle = ColorStyle.SoftMono)), out)
        val read = StoredSettingsSerializer.readFrom(ByteArrayInputStream(out.toByteArray()))
        assertEquals(ColorStyle.SoftMono, read.toUserSettings().colorStyle)
    }
}
