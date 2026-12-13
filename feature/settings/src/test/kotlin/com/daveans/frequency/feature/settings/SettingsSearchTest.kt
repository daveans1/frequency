package com.daveans.frequency.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    private val normalize = SettingText("Normalize volume", "Turn loud songs down so everything plays at a similar level", "Playback and audio › Sound", "loudness volume level replaygain")
    private val videoWifi = SettingText("Videos on Wi-Fi only", "On mobile data, music videos play as songs to save data.", "Music videos", "data saver mobile cellular metered")
    private val crossfade = SettingText("Fade between songs", "The end of a song fades out and the next one fades in.", "Playback and audio", "crossfade gapless transition")
    private val theme = SettingText("Theme", null, "Appearance", "dark light night mode colours colors")

    @Test fun `a word typed partly finds the setting`() {
        assertNotNull(settingScore("vol", normalize))
        assertNotNull(settingScore("NORMAL", normalize))
    }

    @Test fun `every word typed has to match`() {
        assertNotNull(settingScore("normalize sound", normalize))
        assertNull(settingScore("normalize captions", normalize))
    }

    @Test fun `wifi matches Wi-Fi either way it is typed`() {
        assertNotNull(settingScore("wifi", videoWifi))
        assertNotNull(settingScore("wi-fi", videoWifi))
    }

    @Test fun `everyday words find a setting by another name`() {
        assertNotNull(settingScore("dark mode", theme))
        assertNotNull(settingScore("crossfade", crossfade))
    }

    @Test fun `three letters or more match inside a word`() {
        assertNotNull(settingScore("fade", crossfade))
        assertNull(settingScore("ad", crossfade))
    }

    @Test fun `accents and case are ignored`() {
        assertNotNull(settingScore("thème", theme))
    }

    @Test fun `an empty search finds nothing`() {
        assertNull(settingScore("   ", theme))
    }

    @Test fun `a title match ranks above a match in the description`() {
        val found = searchSettings(listOf(videoWifi, normalize), "volume") { it }
        assertEquals(listOf(normalize), found)
        val data = searchSettings(listOf(normalize, videoWifi, theme), "data") { it }
        assertEquals(videoWifi, data.first())
        val songs = searchSettings(listOf(normalize, crossfade), "songs") { it }
        assertEquals(crossfade, songs.first())
    }

    @Test fun `words are split, lower case and without accents or hyphens`() {
        assertEquals(listOf("videos", "on", "wifi", "only"), searchWords("Videos on Wi-Fi only"))
        assertEquals(listOf("isnt", "cafe"), searchWords("Isn't café"))
        assertTrue(searchWords("— › ·").isEmpty())
    }
}
