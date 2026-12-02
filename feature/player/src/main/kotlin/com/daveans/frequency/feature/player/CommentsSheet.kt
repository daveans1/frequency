package com.daveans.frequency.feature.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.QuietButton
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.Comment

/**
 * The playing song's YouTube comments, over the player. Sort by Top, Newest or By time; switch
 * to the linked music video's comments; tap a moment to jump there. Reading needs no account;
 * posting arrives with YouTube Music sign-in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
    viewModel: CommentsViewModel,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val position by playerViewModel.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    val actions = LocalMusicActions.current
    val listState = rememberLazyListState()
    val signInLater = stringResource(R.string.comments_sign_in_later)
    val hiddenMessage = stringResource(R.string.comments_hidden, "%s")
    val copied = stringResource(R.string.comments_copied)
    val canSeek = state.target == CommentsTarget.Song

    // Load the next page when the last rows come into view.
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, state.continuation) { if (nearEnd) viewModel.loadMore() }

    val onComment = CommentCallbacks(
        onSeek = { ms -> playerViewModel.connection.seekTo(ms) },
        onReplies = viewModel::loadReplies,
        onHideReplies = viewModel::hideReplies,
        onReport = { c -> openOnYouTube(context, state.videoId, c) },
        onHide = { c ->
            viewModel.hide(c)
            actions.showMessage(hiddenMessage.replace("%s", c.authorName)) { viewModel.unhide(c) }
        },
        onCopy = { c ->
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("comment", c.text))
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = FrequencyShapes.Sheet,
        containerColor = colors.background,
    ) {
        Column(Modifier.fillMaxHeight(0.9f).navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.comments_title), style = FrequencyTheme.type.title, color = colors.text)
                    state.countText?.let {
                        Text(it, style = FrequencyTheme.type.body, color = colors.textSecondary, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    CommentsOrder.entries.forEach { order ->
                        FrequencyChip(
                            label = stringResource(
                                when (order) {
                                    CommentsOrder.Top -> R.string.comments_sort_top
                                    CommentsOrder.Newest -> R.string.comments_sort_newest
                                    CommentsOrder.ByTime -> R.string.comments_sort_by_time
                                },
                            ),
                            selected = state.order == order,
                            onClick = { viewModel.setOrder(order) },
                        )
                    }
                }
                if (state.musicVideoId != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.comments_from), style = FrequencyTheme.type.caption, color = colors.textSecondary)
                        FrequencyChip(
                            stringResource(R.string.comments_from_song),
                            selected = state.target == CommentsTarget.Song,
                            onClick = { viewModel.setTarget(CommentsTarget.Song) },
                        )
                        FrequencyChip(
                            stringResource(R.string.comments_from_video),
                            selected = state.target == CommentsTarget.MusicVideo,
                            onClick = { viewModel.setTarget(CommentsTarget.MusicVideo) },
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider, modifier = Modifier.padding(top = 8.dp))

            LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                when (state.status) {
                    CommentsStatus.Idle, CommentsStatus.Loading -> items(5) { CommentPlaceholder() }
                    CommentsStatus.TurnedOff -> item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.comments_off), style = FrequencyTheme.type.bodyStrong, color = colors.text)
                            if (state.musicVideoId != null && state.target == CommentsTarget.Song) {
                                Spacer(Modifier.size(12.dp))
                                SecondaryButton(stringResource(R.string.comments_show_video), { viewModel.setTarget(CommentsTarget.MusicVideo) })
                            }
                        }
                    }
                    CommentsStatus.Offline -> item {
                        ErrorState(stringResource(R.string.comments_offline), stringResource(R.string.player_try_again), viewModel::retry)
                    }
                    CommentsStatus.Failed -> item {
                        ErrorState(stringResource(R.string.comments_failed), stringResource(R.string.player_try_again), viewModel::retry)
                    }
                    CommentsStatus.Ready -> {
                        if (state.comments.isEmpty()) {
                            item {
                                Text(
                                    if (state.order == CommentsOrder.ByTime) {
                                        stringResource(R.string.comments_no_moments)
                                    } else {
                                        stringResource(R.string.comments_empty, formatTime(position))
                                    },
                                    style = FrequencyTheme.type.body,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(vertical = 32.dp),
                                )
                            }
                        }
                        comments(state, canSeek, onComment)
                        if (state.loadingMore) item { CommentPlaceholder() }
                    }
                }
            }

            // Composer: reading is free; posting needs YouTube Music sign-in (a later phase).
            HorizontalDivider(color = colors.divider)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(FrequencyShapes.Pill)
                        .background(colors.surface)
                        .clickable { Toast.makeText(context, signInLater, Toast.LENGTH_SHORT).show() }
                        .padding(start = 16.dp, end = 6.dp)
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.comments_add), style = FrequencyTheme.type.body, color = colors.textSecondary, modifier = Modifier.weight(1f))
                    PrimaryButton(stringResource(R.string.comments_sign_in), { Toast.makeText(context, signInLater, Toast.LENGTH_SHORT).show() })
                }
                Text(
                    stringResource(R.string.comments_reading_free),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private class CommentCallbacks(
    val onSeek: (Long) -> Unit,
    val onReplies: (Comment) -> Unit,
    val onHideReplies: (Comment) -> Unit,
    val onReport: (Comment) -> Unit,
    val onHide: (Comment) -> Unit,
    val onCopy: (Comment) -> Unit,
)

private fun LazyListScope.comments(state: CommentsUiState, canSeek: Boolean, callbacks: CommentCallbacks) {
    state.comments.forEach { comment ->
        item(key = "c-${comment.id}") { CommentRow(comment, canSeek, callbacks, isReply = false) }
        val replies = state.replies[comment.id]
        if (replies != null) {
            items(replies.items, key = { "r-${comment.id}-${it.id}" }) { reply ->
                CommentRow(reply, canSeek, callbacks, isReply = true)
            }
            item(key = "rm-${comment.id}") {
                Row(Modifier.padding(start = 48.dp)) {
                    if (replies.loading) {
                        CommentPlaceholder()
                    } else {
                        if (replies.continuation != null) {
                            QuietButton(stringResource(R.string.comments_more_replies), { callbacks.onReplies(comment) })
                        }
                        QuietButton(stringResource(R.string.comments_hide_replies), { callbacks.onHideReplies(comment) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentRow(comment: Comment, canSeek: Boolean, callbacks: CommentCallbacks, isReply: Boolean) {
    val colors = FrequencyTheme.colors
    var menu by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { expanded = !expanded }, onLongClick = { menu = true })
            .padding(start = if (isReply) 44.dp else 0.dp, top = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Cover(comment.authorAvatarUrl, size = if (isReply) 28.dp else 36.dp, shape = CircleShape)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (comment.isPinned) {
                    Icon(Icons.Rounded.PushPin, stringResource(R.string.comments_pinned), tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    comment.authorName,
                    style = FrequencyTheme.type.label,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(" • ${comment.publishedText}", style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1)
            }
            comment.momentMs?.let { ms ->
                val time = formatTime(ms)
                val jump = stringResource(R.string.comments_jump_to, time)
                Text(
                    stringResource(R.string.comments_at, time),
                    style = FrequencyTheme.type.label,
                    color = if (canSeek) colors.text else colors.textSecondary,
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .clip(FrequencyShapes.Pill)
                        .background(colors.surface)
                        .then(if (canSeek) Modifier.clickable(onClickLabel = jump) { callbacks.onSeek(ms) } else Modifier)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                comment.text,
                style = FrequencyTheme.type.body,
                color = colors.text,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Icon(Icons.Rounded.ThumbUpOffAlt, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                Text(
                    comment.likeCountText.orEmpty(),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                )
                if (!isReply && comment.repliesToken != null && comment.replyCount > 0) {
                    QuietButton(
                        if (comment.replyCount == 1) stringResource(R.string.comments_one_reply)
                        else stringResource(R.string.comments_replies, comment.replyCount),
                        { callbacks.onReplies(comment) },
                    )
                }
            }
        }
        Box {
            FrequencyIconButton(Icons.Rounded.MoreVert, stringResource(R.string.comments_options), { menu = true }, tint = colors.textSecondary)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.comments_report)) }, onClick = { menu = false; callbacks.onReport(comment) })
                if (comment.authorChannelId != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.comments_hide_person)) }, onClick = { menu = false; callbacks.onHide(comment) })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.comments_copy)) }, onClick = { menu = false; callbacks.onCopy(comment) })
            }
        }
    }
}

@Composable
private fun CommentPlaceholder() {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Placeholder(Modifier.size(36.dp), CircleShape)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Placeholder(Modifier.fillMaxWidth(0.35f).heightIn(min = 12.dp))
            Placeholder(Modifier.fillMaxWidth(0.9f).heightIn(min = 14.dp))
            Placeholder(Modifier.fillMaxWidth(0.6f).heightIn(min = 14.dp))
        }
    }
}

/** Report goes to YouTube itself: signed out, that means opening the comment there. */
private fun openOnYouTube(context: Context, videoId: String?, comment: Comment) {
    if (videoId == null) return
    val url = "https://www.youtube.com/watch?v=$videoId&lc=${comment.id}"
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
