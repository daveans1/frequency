package com.daveans.frequency.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signed-in comment pages: the tokens for liking, replying, deleting and posting are read. */
class CommentActionsTest {
    private fun parse(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a signed-in view-model comment carries its actions and like state`() {
        val root = parse(
            """{
              "onResponseReceivedEndpoints": [{"reloadContinuationItemsCommand": {"continuationItems": [
                {"commentsHeaderRenderer": {
                  "countText": {"runs": [{"text": "12"}]},
                  "createRenderer": {"commentSimpleboxRenderer": {"submitButton": {"buttonRenderer": {
                    "serviceEndpoint": {"createCommentEndpoint": {"createCommentParams": "CREATE"}}}}}}
                }},
                {"commentThreadRenderer": {"commentViewModel": {"commentViewModel": {
                  "commentKey": "ck", "toolbarStateKey": "tk", "toolbarSurfaceKey": "sk", "commentSurfaceKey": "mk"
                }}}}
              ]}}],
              "frameworkUpdates": {"entityBatchUpdate": {"mutations": [
                {"entityKey": "ck", "payload": {"commentEntityPayload": {
                  "properties": {"commentId": "c1", "content": {"content": "1:05 this part"}, "publishedTime": "1 day ago"},
                  "author": {"displayName": "@me", "channelId": "UCme"},
                  "toolbar": {"likeCountNotliked": "4", "likeCountLiked": "5", "replyCount": "0"}
                }}},
                {"entityKey": "tk", "payload": {"engagementToolbarStateEntityPayload": {"likeState": "TOOLBAR_LIKE_STATE_LIKED"}}},
                {"entityKey": "sk", "payload": {"engagementToolbarSurfaceEntityPayload": {
                  "likeCommand": {"innertubeCommand": {"performCommentActionEndpoint": {"action": "LIKE"}}},
                  "unlikeCommand": {"innertubeCommand": {"performCommentActionEndpoint": {"action": "UNLIKE"}}},
                  "replyCommand": {"innertubeCommand": {"createCommentReplyDialogEndpoint": {"dialog": {"commentReplyDialogRenderer": {
                    "replyButton": {"buttonRenderer": {"serviceEndpoint": {"createCommentReplyEndpoint": {"createReplyParams": "REPLY"}}}}}}}}}
                }}},
                {"entityKey": "mk", "payload": {"commentSurfaceEntityPayload": {"menuCommand": {"innertubeCommand": {"showSheetCommand": {
                  "panelLoadingStrategy": {"inlineContent": {"sheetViewModel": {"content": {"listViewModel": {"listItems": [
                    {"listItemViewModel": {"title": {"content": "Delete"}, "leadingImage": {"sources": [{"clientResource": {"imageName": "DELETE"}}]},
                      "rendererContext": {"commandContext": {"onTap": {"innertubeCommand": {"confirmDialogEndpoint": {"content": {"confirmDialogRenderer": {
                        "confirmButton": {"buttonRenderer": {"serviceEndpoint": {"performCommentActionEndpoint": {"action": "DELETE_IT"}}}}}}}}}}}}}
                  ]}}}}}}}}}}}
              ]}}
            }""",
        )
        val page = CommentParsers.page(root, "v")
        assertEquals("CREATE", page.createParams)
        val c = page.comments.single()
        assertTrue(c.isLiked)
        assertTrue(c.isOwn)
        assertEquals("5", c.likeCountText)
        assertEquals("LIKE", c.actions?.like)
        assertEquals("UNLIKE", c.actions?.unlike)
        assertEquals("REPLY", c.actions?.reply)
        assertEquals("DELETE_IT", c.actions?.delete)
    }

    @Test
    fun `a renderer comment carries its actions`() {
        val root = parse(
            """{"onResponseReceivedEndpoints": [{"appendContinuationItemsAction": {"continuationItems": [
              {"commentRenderer": {
                "commentId": "c2", "contentText": {"runs": [{"text": "nice"}]}, "authorText": {"simpleText": "@someone"},
                "actionButtons": {"commentActionButtonsRenderer": {
                  "likeButton": {"toggleButtonRenderer": {"isToggled": false,
                    "defaultServiceEndpoint": {"performCommentActionEndpoint": {"action": "L"}},
                    "toggledServiceEndpoint": {"performCommentActionEndpoint": {"action": "U"}}}},
                  "replyButton": {"buttonRenderer": {"navigationEndpoint": {"createCommentReplyDialogEndpoint": {"dialog": {"commentReplyDialogRenderer": {
                    "replyButton": {"buttonRenderer": {"serviceEndpoint": {"createCommentReplyEndpoint": {"createReplyParams": "R"}}}}}}}}}}
                }}
              }}
            ]}}]}""",
        )
        val c = CommentParsers.page(root, "v").comments.single()
        assertFalse(c.isLiked)
        assertFalse(c.isOwn)
        assertEquals("L", c.actions?.like)
        assertEquals("U", c.actions?.unlike)
        assertEquals("R", c.actions?.reply)
        assertNull(c.actions?.delete)
    }

    @Test
    fun `a signed-out comment has no actions and a posted comment is read back`() {
        val signedOut = parse(
            """{"onResponseReceivedEndpoints": [{"appendContinuationItemsAction": {"continuationItems": [
              {"commentRenderer": {"commentId": "c3", "contentText": {"runs": [{"text": "hi"}]}}}
            ]}}]}""",
        )
        assertNull(CommentParsers.page(signedOut, "v").comments.single().actions)

        val created = parse(
            """{"actions": [{"createCommentAction": {"contents": {"commentThreadRenderer": {"comment": {"commentRenderer": {
              "commentId": "new", "contentText": {"runs": [{"text": "0:42 love it"}]}}}}}}}]}""",
        )
        val c = CommentParsers.created(created, "v")
        assertEquals("new", c?.id)
        assertEquals(42_000L, c?.momentMs)
        assertNull(CommentParsers.created(parse("{}"), "v"))
    }
}
