package com.daveans.frequency.core.innertube

import com.daveans.frequency.core.model.Comment
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads YouTube comments the way the old app and NewPipe do (docs/ARCHITECTURE.md › Comments).
 *
 * Finding the first page: the watch page's comment section, an item section inside it, then the
 * comments engagement panel. Reading a page: both formats YouTube sends today, the older
 * `commentRenderer` and the newer `commentViewModel` whose text lives in entity updates.
 */
internal object CommentParsers {

    private val LEADING_TIME = Regex("^\\s*(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})\\b")

    // ---- first page token ----

    fun start(root: JsonObject): CommentsStart? {
        val results = root.at("contents", "twoColumnWatchNextResults", "results", "results", "contents").objects

        // 1. The comment section on the watch page.
        val section = results.firstOrNull { it.at("itemSectionRenderer", "sectionIdentifier").str == "comment-item-section" }
            ?.get("itemSectionRenderer")
        if (section != null) {
            if (section.at("contents").objects.any { it["messageRenderer"] != null }) return CommentsStart.TurnedOff
            tokenIn(section)?.let { return CommentsStart.Ready(it, countText(root)) }
        }

        // 2. Any item section on the page that leads to comments.
        for (item in results) {
            val inner = item["itemSectionRenderer"] ?: continue
            val token = inner.at("contents").objects.firstNotNullOfOrNull { c ->
                c.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").str
            }
            if (token != null && inner.at("targetId").str?.contains("comment") == true) {
                return CommentsStart.Ready(token, countText(root))
            }
        }

        // 3. The comments engagement panel.
        val panel = root["engagementPanels"].objects
            .mapNotNull { it["engagementPanelSectionListRenderer"] }
            .firstOrNull {
                val id = it.at("panelIdentifier").str.orEmpty() + it.at("targetId").str.orEmpty()
                id.contains("comment")
            }
        if (panel != null) {
            tokenIn(panel)?.let { return CommentsStart.Ready(it, countText(root)) }
            if (panel.findFirst("messageRenderer") != null) return CommentsStart.TurnedOff
        }

        // A watch page with no comment section at all: made for kids, or comments off.
        return if (results.isNotEmpty()) CommentsStart.TurnedOff else null
    }

    private fun tokenIn(element: JsonElement?): String? =
        element.findAll("continuationCommand").firstNotNullOfOrNull { it.at("token").str }

    private fun countText(root: JsonObject): String? =
        root.findAll("commentsEntryPointHeaderRenderer").firstNotNullOfOrNull { it.at("commentCount").text() }
            ?: root["engagementPanels"].objects.firstNotNullOfOrNull {
                it.at("engagementPanelSectionListRenderer", "header", "engagementPanelTitleHeaderRenderer", "contextualInfo").text()
            }

    // ---- a page of comments (or of replies) ----

    fun page(root: JsonObject, videoId: String): CommentsPage {
        val entities = entityPayloads(root)
        val comments = mutableListOf<Comment>()
        var continuation: String? = null
        var countText: String? = null
        val sortTokens = mutableMapOf<CommentSort, String>()

        val actions = root["onResponseReceivedEndpoints"].objects.ifEmpty { root["onResponseReceivedActions"].objects }
        val items = actions.flatMap { action ->
            (action.at("reloadContinuationItemsCommand", "continuationItems")
                ?: action.at("appendContinuationItemsAction", "continuationItems")).objects
        }
        for (item in items) {
            item["commentsHeaderRenderer"]?.let { header ->
                countText = header.at("countText").text() ?: header.at("commentsCount").text()
                header.at("sortMenu", "sortFilterSubMenuRenderer", "subMenuItems").objects.forEachIndexed { i, entry ->
                    val token = entry.at("serviceEndpoint", "continuationCommand", "token").str ?: return@forEachIndexed
                    when (i) {
                        0 -> sortTokens[CommentSort.Top] = token
                        1 -> sortTokens[CommentSort.Newest] = token
                    }
                }
            }
            item["commentThreadRenderer"]?.let { thread ->
                runCatching { thread(thread, entities, videoId) }.getOrNull()?.let(comments::add)
            }
            // Replies come back as bare comments.
            item["commentViewModel"]?.let { vm ->
                runCatching { viewModelComment(vm, entities, videoId, repliesToken = null, pinned = false) }.getOrNull()?.let(comments::add)
            }
            item["commentRenderer"]?.let { r ->
                runCatching { rendererComment(r, videoId, repliesToken = null) }.getOrNull()?.let(comments::add)
            }
            item["continuationItemRenderer"]?.let { c ->
                continuation = c.at("continuationEndpoint", "continuationCommand", "token").str
                    ?: c.at("button", "buttonRenderer", "command", "continuationCommand", "token").str
                    ?: continuation
            }
        }
        return CommentsPage(
            comments = comments.distinctBy { it.id },
            continuation = continuation,
            countText = countText?.let(::cleanCount),
            sortTokens = sortTokens,
        )
    }

    private fun thread(thread: JsonElement, entities: Map<String, JsonElement>, videoId: String): Comment? {
        val repliesToken = thread.at("replies", "commentRepliesRenderer").let { replies ->
            replies.at("contents").objects.firstNotNullOfOrNull {
                it.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").str
            } ?: replies.findAll("continuationCommand").firstNotNullOfOrNull { it.at("token").str }
        }
        thread.at("commentViewModel", "commentViewModel")?.let { vm ->
            val pinned = thread.at("commentViewModel", "commentViewModel", "pinnedText") != null
            return viewModelComment(vm, entities, videoId, repliesToken, pinned)
        }
        thread.at("comment", "commentRenderer")?.let { return rendererComment(it, videoId, repliesToken) }
        return null
    }

    /** The older format: everything inside the renderer. */
    private fun rendererComment(r: JsonElement, videoId: String, repliesToken: String?): Comment? {
        val id = r.at("commentId").str ?: return null
        val runs = r.at("contentText", "runs").objects
        val text = r.at("contentText").text().orEmpty()
        val linkedSeconds = runs.firstNotNullOfOrNull { run ->
            val watch = run.at("navigationEndpoint", "watchEndpoint") ?: return@firstNotNullOfOrNull null
            if (watch.at("videoId").str.let { it == null || it == videoId }) watch.at("startTimeSeconds").long else null
        }
        return Comment(
            id = id,
            authorName = r.at("authorText").text()?.trim().orEmpty(),
            authorChannelId = r.at("authorEndpoint", "browseEndpoint", "browseId").str,
            authorAvatarUrl = r.at("authorThumbnail", "thumbnails").bestThumbnail(),
            text = text,
            publishedText = r.at("publishedTimeText").text().orEmpty(),
            likeCountText = r.at("voteCount").text()?.trim()?.ifEmpty { null },
            replyCount = r.at("replyCount").long?.toInt() ?: 0,
            momentMs = linkedSeconds?.times(1000) ?: leadingMomentMs(text),
            repliesToken = repliesToken,
            isPinned = r.at("pinnedCommentBadge") != null,
        )
    }

    /** The newer format: the view model points at an entity carrying the text and counts. */
    private fun viewModelComment(
        vm: JsonElement,
        entities: Map<String, JsonElement>,
        videoId: String,
        repliesToken: String?,
        pinned: Boolean,
    ): Comment? {
        val key = vm.at("commentKey").str ?: return null
        val payload = entities[key] ?: return null
        val props = payload.at("properties")
        val author = payload.at("author")
        val toolbar = payload.at("toolbar")
        val text = props.at("content", "content").str.orEmpty()
        val linkedSeconds = props.at("content", "commandRuns").objects.firstNotNullOfOrNull { run ->
            val watch = run.at("onTap", "innertubeCommand", "watchEndpoint") ?: return@firstNotNullOfOrNull null
            if (watch.at("videoId").str.let { it == null || it == videoId }) watch.at("startTimeSeconds").long else null
        }
        val likes = toolbar.at("likeCountNotliked").str?.trim()?.ifEmpty { null }
        return Comment(
            id = props.at("commentId").str ?: return null,
            authorName = author.at("displayName").str.orEmpty(),
            authorChannelId = author.at("channelId").str,
            authorAvatarUrl = author.at("avatarThumbnailUrl").str,
            text = text,
            publishedText = props.at("publishedTime").str.orEmpty(),
            likeCountText = likes?.takeUnless { it == "0" },
            replyCount = toolbar.at("replyCount").str?.let(::parseCount)
                ?: toolbar.at("replyCount").long?.toInt()
                ?: 0,
            momentMs = linkedSeconds?.times(1000) ?: leadingMomentMs(text),
            repliesToken = repliesToken,
            isPinned = pinned,
        )
    }

    private fun entityPayloads(root: JsonObject): Map<String, JsonElement> =
        root.at("frameworkUpdates", "entityBatchUpdate", "mutations").objects.mapNotNull { m ->
            val key = m["entityKey"].str ?: return@mapNotNull null
            val payload = m.at("payload", "commentEntityPayload") ?: return@mapNotNull null
            key to payload
        }.toMap()

    /** "2:21 the drop!" → 141 000 ms. Only a time at the very start counts as a moment. */
    fun leadingMomentMs(text: String): Long? {
        val m = LEADING_TIME.find(text) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0
        val min = m.groupValues[2].toLongOrNull() ?: return null
        val s = m.groupValues[3].toLongOrNull() ?: return null
        if (s >= 60) return null
        return ((h * 60 + min) * 60 + s) * 1000
    }

    /** "12", "1.2K", "3M" → a number. */
    fun parseCount(text: String): Int? {
        val t = text.trim().replace(",", "")
        val m = Regex("^(\\d+(?:\\.\\d+)?)\\s*([KkMm]?)").find(t) ?: return null
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        val factor = when (m.groupValues[2].uppercase()) { "K" -> 1_000; "M" -> 1_000_000; else -> 1 }
        return (n * factor).toInt()
    }

    private fun cleanCount(text: String): String = text.substringBefore(" ").trim()
}
