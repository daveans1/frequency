package com.daveans.frequency.core.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.TimelineWithUpdatedMediaItem
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Builds what the player reads for each queue item. A song (`frequency://song/…`) goes through
 * the usual factory and its caches. A music video (`frequency://video/…`) is its sound and its
 * picture, two YouTube streams read side by side and played as one item.
 *
 * The picture is a separate track, so the service can switch it off (see
 * PlaybackService.setVideoShown) while nobody is looking: the player then stops downloading and
 * decoding it, and the sound plays on alone.
 */
@UnstableApi
internal class QueueMediaSourceFactory(
    songs: DataSource.Factory,
    videos: DataSource.Factory,
) : MediaSource.Factory {
    private val songFactory = DefaultMediaSourceFactory(songs).setLoadErrorHandlingPolicy(SongLoadErrorPolicy())
    private val videoFactory = ProgressiveMediaSource.Factory(videos)

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        songFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        videoFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        songFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        videoFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = songFactory.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        val videoId = uri?.playingVideoId() ?: return songFactory.createMediaSource(mediaItem)
        val height = uri.videoMaxHeight()
        val sound = videoFactory.createMediaSource(MediaItem.fromUri(videoSoundUri(videoId, height)))
        val picture = videoFactory.createMediaSource(MediaItem.fromUri(videoPictureUri(videoId, height)))
        return VideoMediaSource(mediaItem, MergingMediaSource(sound, picture))
    }
}

/**
 * The two parts of a music video, shown to the player as the queue item itself, so the queue,
 * the notification and the screens see the song's own id and details.
 */
@UnstableApi
private class VideoMediaSource(
    private var item: MediaItem,
    parts: MediaSource,
) : WrappingMediaSource(parts) {
    private var lastTimeline: Timeline? = null

    override fun getMediaItem(): MediaItem = item

    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        lastTimeline = newTimeline
        refreshSourceInfo(TimelineWithUpdatedMediaItem(newTimeline, item))
    }

    /** New details (a looked-up video, a title) keep playing; a new link needs a new source. */
    override fun canUpdateMediaItem(mediaItem: MediaItem): Boolean =
        mediaItem.localConfiguration?.uri == item.localConfiguration?.uri

    override fun updateMediaItem(mediaItem: MediaItem) {
        item = mediaItem
        lastTimeline?.let { refreshSourceInfo(TimelineWithUpdatedMediaItem(it, item)) }
    }
}
