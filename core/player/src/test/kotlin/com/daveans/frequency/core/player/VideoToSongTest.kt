package com.daveans.frequency.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.RobolectricUtil.runMainLooperUntil
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daveans.frequency.core.model.Song
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Going from a music video to its song must not pause the music. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VideoToSongTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val song = Song(id = "song1", title = "Song", artists = emptyList(), musicVideoId = "video1").toMediaItem()
    private val video = song.playingAs("video1", 720)

    private lateinit var player: ExoPlayer
    private val states = mutableListOf<Int>()

    @Before
    fun setUp() {
        val sound = resource("sound.m4a")
        val picture = resource("picture.mp4")
        // Stands in for YouTube: a video's two parts, and the song's own stream.
        val streams = DataSource.Factory {
            ResolvingDataSource(FileDataSource()) { spec ->
                val file = if (spec.uri.videoPart()?.first == VideoPart.Picture) picture else sound
                spec.buildUpon().setUri(Uri.fromFile(file)).build()
            }
        }
        player = TestExoPlayerBuilder(RuntimeEnvironment.getApplication())
            .setMediaSourceFactory(QueueMediaSourceFactory(streams, streams))
            .build()
        player.setMediaItem(video)
        player.prepare()
        TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_READY)
        // Loaded to the end, so a slow test machine can't cause buffering of its own.
        runMainLooperUntil { !player.isLoading }
        TestPlayerRunHelper.playUntilPosition(player, 0, 2_000)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                states += playbackState
            }
        })
    }

    @After
    fun tearDown() = player.release()

    @Test
    fun `the playing video keeps its sound when the switch goes to song`() {
        assertSame(video, playingItemAfterSwitch(playing = video, wanted = song))
    }

    @Test
    fun `song to video, and another video quality, load the new link`() {
        val sharper = song.playingAs("video1", 1080)
        assertSame(video, playingItemAfterSwitch(playing = song, wanted = video))
        assertSame(sharper, playingItemAfterSwitch(playing = video, wanted = sharper))
    }

    @Test
    fun `switching the picture off never makes the player buffer`() {
        assertTrue("the picture plays at first", player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO))

        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        TestPlayerRunHelper.playUntilPosition(player, 0, 5_000)

        assertTrue("the sound plays on", player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO))
        assertTrue("the picture is off", !player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO))
        assertEquals("player states since the switch", emptyList<Int>(), states)
    }

    /** What the app did before: this is the pause people heard, and shows the test above can see it. */
    @Test
    fun `loading the song's own stream does buffer`() {
        player.replaceMediaItem(0, song)
        player.seekTo(0, 2_000)
        TestPlayerRunHelper.playUntilPosition(player, 0, 5_000)

        assertTrue("player states since the switch: $states", Player.STATE_BUFFERING in states)
    }

    private fun resource(name: String): File = folder.newFile(name).also { file ->
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
    }
}
