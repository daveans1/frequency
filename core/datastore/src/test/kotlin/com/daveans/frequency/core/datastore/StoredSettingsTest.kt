package com.daveans.frequency.core.datastore

import com.daveans.frequency.core.model.Album
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.AlbumRef
import com.daveans.frequency.core.model.Artist
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.ArtistRef
import com.daveans.frequency.core.model.ColorStyle
import com.daveans.frequency.core.model.NotInterested
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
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

    @Test
    fun `songs marked not interested by an older version are kept`() = runTest {
        val read = StoredSettingsSerializer.readFrom(ByteArrayInputStream("""{"notInterested":["a","b"]}""".toByteArray()))
        val settings = read.toUserSettings()
        assertEquals(listOf("a", "b"), settings.notInterested.songs.map { it.id })
        // Changing anything writes them the new way, still there and in order.
        val song = SongItem(Song("c", "Essence", listOf(ArtistRef("UCwiz", "Wizkid")), AlbumRef("MPREb", "Made in Lagos"), musicVideoId = "v"))
        val changed = settings.copy(notInterested = settings.notInterested + song)
        assertEquals(changed, StoredSettings.from(changed).toUserSettings())
        assertEquals(listOf("a", "b", "c"), changed.notInterested.songs.map { it.id })
    }

    @Test
    fun `albums and artists marked not interested survive a write and read`() = runTest {
        val marked = NotInterested() +
            AlbumItem(Album("MPREb", "Made in Lagos", listOf(ArtistRef(null, "Wizkid")), 2020, "cover")) +
            ArtistItem(Artist("UCwiz", "Wizkid", "photo"))
        val out = ByteArrayOutputStream()
        StoredSettingsSerializer.writeTo(StoredSettings.from(UserSettings(notInterested = marked)), out)
        assertEquals(marked, StoredSettingsSerializer.readFrom(ByteArrayInputStream(out.toByteArray())).toUserSettings().notInterested)
    }
}
