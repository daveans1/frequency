package com.daveans.frequency.feature.player

import com.daveans.frequency.core.innertube.LyricLine
import com.daveans.frequency.core.innertube.Lyrics
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.player.PlaybackState
import com.daveans.frequency.core.player.VideoState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The captions on a video, in the app and in the small floating windows. */
class CaptionsTest {
    private val timed = LyricsState.Ready(
        Lyrics(listOf(LyricLine(1_000, "First"), LyricLine(5_000, ""), LyricLine(8_000, "Second")), plain = null, source = "test"),
    )

    @Test
    fun `the caption is the line being sung`() {
        assertNull(timed.captionAt(0))
        assertEquals("First", timed.captionAt(1_500))
        assertNull("nothing during a break", timed.captionAt(6_000))
        assertEquals("Second", timed.captionAt(60_000))
    }

    @Test
    fun `no caption without timed lyrics`() {
        assertNull(LyricsState.Loading.captionAt(1_500))
        assertNull(LyricsState.None.captionAt(1_500))
        assertNull(LyricsState.Ready(Lyrics(null, plain = "First", source = "test")).captionAt(1_500))
    }

    @Test
    fun `captions stay small in a small window`() {
        assertEquals(8f, smallWindowCaptionSp(100f), 0.01f)
        assertEquals(10.08f, smallWindowCaptionSp(240f), 0.01f)
        assertEquals(12f, smallWindowCaptionSp(600f), 0.01f)
        assertEquals(1, smallWindowCaptionLines(16f / 9f))
        assertEquals(2, smallWindowCaptionLines(9f / 16f))
    }

    @Test
    fun `lyrics follow the video for as long as its sound plays`() {
        val song = Song(id = "song1", title = "Song", artists = emptyList(), durationMs = 180_000)
        fun state(video: VideoState) = PlaybackState(current = song, durationMs = 200_000, durationKnown = true, video = video)

        assertEquals("video1", lyricsSongFor(song, state(VideoState(videoId = "video1", playing = true))).id)
        assertEquals("video1", lyricsSongFor(song, state(VideoState(videoId = "video1", soundOnly = true))).id)
        assertEquals("song1", lyricsSongFor(song, state(VideoState(videoId = "video1"))).id)
    }
}
