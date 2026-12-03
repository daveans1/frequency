package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.Comment

/**
 * Where comments come from. Today that is YouTube only; the screens talk to this interface so a
 * second source could be added later without touching them (docs/ARCHITECTURE.md › Comments).
 * Posting, replying and liking need the YouTube Music sign-in.
 */
interface CommentSource {
    suspend fun start(videoId: String): CommentsStart
    suspend fun page(token: String, videoId: String): CommentsPage
    suspend fun post(createParams: String, text: String, videoId: String): Comment?
    suspend fun reply(replyParams: String, text: String, videoId: String): Comment?
    suspend fun act(action: String)
}

class YouTubeCommentSource(private val youTube: YouTubeMusic) : CommentSource {
    override suspend fun start(videoId: String) = youTube.commentsStart(videoId)
    override suspend fun page(token: String, videoId: String) = youTube.comments(token, videoId)
    override suspend fun post(createParams: String, text: String, videoId: String) = youTube.postComment(createParams, text, videoId)
    override suspend fun reply(replyParams: String, text: String, videoId: String) = youTube.replyToComment(replyParams, text, videoId)
    override suspend fun act(action: String) = youTube.commentAction(action)
}
