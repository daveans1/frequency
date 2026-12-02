package com.daveans.frequency.core.innertube

/**
 * Where comments come from. Today that is YouTube only; the screens talk to this interface so a
 * second source could be added later without touching them (docs/ARCHITECTURE.md › Comments).
 */
interface CommentSource {
    suspend fun start(videoId: String): CommentsStart
    suspend fun page(token: String, videoId: String): CommentsPage
}

class YouTubeCommentSource(private val youTube: YouTubeMusic) : CommentSource {
    override suspend fun start(videoId: String) = youTube.commentsStart(videoId)
    override suspend fun page(token: String, videoId: String) = youTube.comments(token, videoId)
}
