package com.daveans.frequency.feature.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.DetailsDivider
import com.daveans.frequency.core.design.component.ErrorState
import com.daveans.frequency.core.design.component.FrequencyChip
import com.daveans.frequency.core.design.component.FrequencyIconButton
import com.daveans.frequency.core.design.component.FrequencyMenu
import com.daveans.frequency.core.design.component.FrequencySnackbarHost
import com.daveans.frequency.core.design.component.Placeholder
import com.daveans.frequency.core.design.component.PrimaryButton
import com.daveans.frequency.core.design.component.SecondaryButton
import com.daveans.frequency.core.design.component.dismissMessageOnTapElsewhere
import com.daveans.frequency.core.design.component.rememberFrequencyMessages
import com.daveans.frequency.core.design.theme.FrequencyColors
import com.daveans.frequency.core.design.theme.FrequencyShapes
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.model.Comment
import kotlin.math.roundToInt

/** Whether the person can post, reply and like, and as whom. */
sealed interface CommentPosting {
    data object SignedOut : CommentPosting

    /** Signed in, but posting is switched off remotely (YouTube changed something). */
    data object Paused : CommentPosting

    data class SignedIn(val handle: String?) : CommentPosting
}

/**
 * The playing song's YouTube comments, over the player. Sort by Top, Newest or By time; switch
 * to the linked music video's comments; tap a moment to jump there. Reading needs no account;
 * posting, replying and liking use the YouTube Music sign-in.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommentsSheet(
    viewModel: CommentsViewModel,
    playerViewModel: PlayerViewModel,
    posting: CommentPosting,
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val position by playerViewModel.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val colors = FrequencyTheme.colors
    val context = LocalContext.current
    // The sheet covers the app's own message bar, so it shows its messages itself.
    val messages = rememberFrequencyMessages()
    val undoLabel = stringResource(R.string.up_next_undo)
    val listState = rememberLazyListState()
    val hiddenMessage = stringResource(R.string.comments_hidden, "%s")
    val copied = stringResource(R.string.comments_copied)
    val canSeek = state.target == CommentsTarget.Song
    val signedIn = posting is CommentPosting.SignedIn
    var draft by rememberSaveable { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<ReplyTarget?>(null) }
    // Off by default: most comments are about the whole song, so the time is added only when
    // the person turns on the "At 0:12" chip (David's request, 12 December 2026).
    var atMoment by rememberSaveable { mutableStateOf(false) }
    // The moment follows the song until the person starts writing, then stays where they began,
    // so the comment is stamped with the part they're writing about.
    var pinnedMs by rememberSaveable { mutableStateOf<Long?>(null) }
    val writing = draft.isNotEmpty()
    LaunchedEffect(writing) { pinnedMs = if (writing) position else null }
    val moment = pinnedMs ?: position
    var deleting by remember { mutableStateOf<Comment?>(null) }
    val focus = remember { FocusRequester() }
    val eventText = mapOf(
        CommentEvent.Posted to stringResource(R.string.comments_posted),
        CommentEvent.HeldForReview to stringResource(R.string.comments_held),
        CommentEvent.Deleted to stringResource(R.string.comments_deleted),
        CommentEvent.Failed to stringResource(R.string.comments_action_failed),
    )
    val tooSoon = stringResource(R.string.comments_too_soon, -1)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val text = if (event is CommentEvent.TooSoon) tooSoon.replace("-1", event.seconds.toString()) else eventText[event]
            text?.let { messages.show(it) }
        }
    }
    // The video changed under an open reply: drop it.
    LaunchedEffect(state.videoId) { replyingTo = null }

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
            messages.show(hiddenMessage.replace("%s", c.authorName), undoLabel) { viewModel.unhide(c) }
        },
        onCopy = { c ->
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("comment", c.text))
            messages.show(copied)
        },
        onLike = { c -> if (signedIn) viewModel.toggleLike(c) else onSignIn() },
        onReply = { c, thread ->
            if (!signedIn) {
                onSignIn()
            } else {
                replyingTo = ReplyTarget(c, thread)
                // Answering a reply names its author, as YouTube does.
                if (c.id != thread.id && c.authorName.startsWith("@") && draft.isBlank()) draft = "${c.authorName} "
                runCatching { focus.requestFocus() }
            }
        },
        onDelete = { c -> deleting = c },
        canAct = signedIn,
    )

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.comments_delete_title)) },
            text = { Text(stringResource(R.string.comments_delete_detail)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; viewModel.delete(target) }) {
                    Text(stringResource(R.string.comments_delete), color = colors.text)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.comments_cancel), color = colors.textSecondary)
                }
            },
            containerColor = colors.surface,
            titleContentColor = colors.text,
            textContentColor = colors.textSecondary,
        )
    }

    CommentsFrame(onDismiss) { below ->
        CommentsPage(
            below = below,
            listState = listState,
            // Sideways, the keyboard leaves room for the text being written and little else.
            topBar = { if (!isSideways() || !WindowInsets.isImeVisible) CommentsTopBar(state.order, state.countText, viewModel::setOrder) },
            message = { FrequencySnackbarHost(messages.hostState, Modifier.padding(16.dp), area = messages.area) },
            modifier = Modifier.dismissMessageOnTapElsewhere(messages.hostState, messages.area),
            bottomBar = {
                when (posting) {
                    is CommentPosting.SignedIn -> Composer(
                        draft = draft,
                        onDraftChange = { draft = it },
                        replyingTo = replyingTo?.comment,
                        onCancelReply = { replyingTo = null },
                        momentOn = atMoment,
                        showMoment = canSeek && replyingTo == null,
                        onMomentToggle = {
                            atMoment = !atMoment
                            // Turned back on: stamp the part playing now.
                            if (atMoment && writing) pinnedMs = position
                        },
                        momentLabel = formatTime(moment),
                        handle = posting.handle,
                        available = replyingTo != null || state.createParams != null,
                        loaded = state.status == CommentsStatus.Ready,
                        sending = state.posting,
                        focus = focus,
                        onSend = {
                            val at = moment.takeIf { canSeek && replyingTo == null && atMoment }
                            val target = replyingTo
                            if (viewModel.post(draft, target?.comment, target?.thread, at)) {
                                draft = ""
                                replyingTo = null
                            }
                        },
                    )
                    CommentPosting.Paused -> Text(
                        stringResource(R.string.comments_posting_paused),
                        style = FrequencyTheme.type.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                    CommentPosting.SignedOut -> Row(
                        Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth()
                            .clip(FrequencyShapes.Pill)
                            .background(colors.surface)
                            .clickable(onClick = onSignIn)
                            .padding(start = 16.dp, end = 6.dp)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.comments_reading_free),
                            style = FrequencyTheme.type.body,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        PrimaryButton(stringResource(R.string.comments_sign_in), onSignIn)
                    }
                }
            },
        ) {
            // Always the first row, empty without a music video: the switch then opens in place
            // when the video is found, instead of landing out of sight above the first comment.
            item(key = "from") {
                if (state.musicVideoId != null) CommentsFrom(state.target, viewModel::setTarget)
            }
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
    }
}

/** How far the fade of a bar reaches over the comments beside it. */
private val BarFade = 20.dp

/** Space between the top bar and the first comment, so the bar's fade doesn't touch it at rest. */
private val FirstCommentGap = 8.dp

/** The slim handle with the space around it. */
private val HandleHeight = 16.dp

/**
 * The sheet. It opens to half the screen, with the song still in view, and scrolling or dragging
 * up takes it to just under the status bar before the comments themselves scroll. Typing opens it
 * fully too, so the keyboard doesn't squeeze it. On a phone held sideways half the screen is too
 * little: there it opens fully at once, beside the cover.
 *
 * [content] is always laid out at full height. It's given how much of it is below the screen's
 * edge, so what belongs at the bottom can stay in view at any height.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CommentsFrame(onDismiss: () -> Unit, content: @Composable (below: () -> Int) -> Unit) {
    val colors = FrequencyTheme.colors
    val gap = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp
    val sideways = isSideways()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = sideways)
    val density = LocalDensity.current
    val gapPx = with(density) { gap.roundToPx() }
    val handlePx = with(density) { HandleHeight.roundToPx() }
    var pagePx by remember { mutableIntStateOf(0) }
    val below = remember(sheetState, gapPx, handlePx, sideways) {
        if (sideways) return@remember { 0 }
        {
            // Material rests a half-open sheet with its top at the middle of the screen. Further
            // down it is being put away, and the bottom bar then leaves with it.
            val atHalf = ((gapPx + handlePx + pagePx) / 2 - gapPx).coerceAtLeast(0)
            // No offset yet before the first layout: it opens half way.
            val top = runCatching { sheetState.requireOffset() }.getOrNull()
            if (top == null) atHalf else (top.roundToInt() - gapPx).coerceIn(0, atHalf)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = if (sideways) SideSheet else Modifier,
        sheetState = sheetState,
        sheetMaxWidth = if (sideways) sideSheetWidth() else BottomSheetDefaults.SheetMaxWidth,
        shape = FrequencyShapes.Sheet,
        containerColor = colors.sheet,
        dragHandle = {
            Box(Modifier.height(HandleHeight).padding(top = 8.dp)) {
                Box(
                    Modifier
                        .size(width = 32.dp, height = 4.dp)
                        .clip(FrequencyShapes.Pill)
                        .background(colors.textSecondary.copy(alpha = 0.6f)),
                )
            }
        },
        // The bottom bar keeps clear of the navigation bar itself, so comments show behind both.
        contentWindowInsets = { if (sideways) sideSheetInsets else WindowInsets(0) },
    ) {
        val typing = WindowInsets.isImeVisible
        LaunchedEffect(typing) { if (typing) sheetState.expand() }
        Box(
            Modifier.layout { measurable, constraints ->
                val height = (constraints.maxHeight - gapPx).coerceAtLeast(0)
                pagePx = height
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        ) { content(below) }
    }
}

/**
 * The comments fill the page and scroll behind both bars, which are see-through: the sheet's
 * colour, strongest at the outer edge and fading out over the comments. It's a plain gradient,
 * not a blur, so scrolling stays cheap.
 *
 * [below] is how much of the page hangs below the screen while the sheet is half open; the bottom
 * bar and the message move up by it.
 */
@Composable
internal fun CommentsPage(
    listState: LazyListState,
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    message: @Composable () -> Unit = {},
    below: () -> Int = { 0 },
    comments: LazyListScope.() -> Unit,
) {
    val sheet = FrequencyTheme.colors.sheet
    val title = stringResource(R.string.comments_title)
    Scaffold(
        modifier = modifier.semantics { paneTitle = title },
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        topBar = { Box(Modifier.fillMaxWidth().seeThroughBar(sheet, atTop = true)) { topBar() } },
        bottomBar = {
            Box(
                Modifier
                    .offset { IntOffset(0, -below()) }
                    .fillMaxWidth()
                    .seeThroughBar(sheet, atTop = false)
                    .navigationBarsPadding(),
            ) { bottomBar() }
        },
        snackbarHost = { Box(Modifier.offset { IntOffset(0, -below()) }) { message() } },
    ) { bars ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = bars.calculateTopPadding() + FirstCommentGap,
                bottom = bars.calculateBottomPadding(),
            ),
            modifier = Modifier.fillMaxSize(),
            content = comments,
        )
    }
}

private fun Modifier.seeThroughBar(color: Color, atTop: Boolean): Modifier = this
    .drawBehind {
        val fade = BarFade.toPx()
        val whole = size.height + fade
        // From the outer edge inwards: nearly solid, see-through behind the controls, then gone.
        val stops = listOf(0f to 0.98f, 0.3f to 0.95f, 0.6f to 0.82f, 1f to 0f)
        val brush = if (atTop) {
            Brush.verticalGradient(*stops.map { (at, alpha) -> at to color.copy(alpha = alpha) }.toTypedArray(), startY = 0f, endY = whole)
        } else {
            Brush.verticalGradient(*stops.map { (at, alpha) -> at to color.copy(alpha = alpha) }.toTypedArray(), startY = size.height, endY = -fade)
        }
        drawRect(brush, topLeft = Offset(0f, if (atTop) 0f else -fade), size = Size(size.width, whole))
    }
    // A tap between the controls stays on the bar instead of reaching the comment behind it.
    .pointerInput(Unit) {}

/** One line: the sort chips, and the number of comments at the end. */
@Composable
internal fun CommentsTopBar(order: CommentsOrder, countText: String?, onOrder: (CommentsOrder) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 8.dp),
        ) {
            CommentsOrder.entries.forEach { entry ->
                FrequencyChip(
                    label = stringResource(
                        when (entry) {
                            CommentsOrder.Top -> R.string.comments_sort_top
                            CommentsOrder.Newest -> R.string.comments_sort_newest
                            CommentsOrder.ByTime -> R.string.comments_sort_by_time
                        },
                    ),
                    selected = order == entry,
                    onClick = { onOrder(entry) },
                )
            }
        }
        if (countText != null) {
            val spoken = stringResource(R.string.player_comments_count, countText)
            Text(
                countText,
                style = FrequencyTheme.type.label,
                color = FrequencyTheme.colors.textSecondary,
                maxLines = 1,
                modifier = Modifier.padding(end = 16.dp).semantics { contentDescription = spoken },
            )
        }
    }
}

/** The song's comments or its music video's. It scrolls away with the comments. */
@Composable
private fun CommentsFrom(target: CommentsTarget, onTarget: (CommentsTarget) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.comments_from), style = FrequencyTheme.type.caption, color = FrequencyTheme.colors.textSecondary)
        FrequencyChip(
            stringResource(R.string.comments_from_song),
            selected = target == CommentsTarget.Song,
            onClick = { onTarget(CommentsTarget.Song) },
        )
        FrequencyChip(
            stringResource(R.string.comments_from_video),
            selected = target == CommentsTarget.MusicVideo,
            onClick = { onTarget(CommentsTarget.MusicVideo) },
        )
    }
}

/**
 * Writing a comment or a reply, on one line: the text, the "At 2:21" toggle and Send. Who it
 * posts as shows underneath from the moment the keyboard opens, so it's read before posting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Composer(
    draft: String,
    onDraftChange: (String) -> Unit,
    replyingTo: Comment?,
    onCancelReply: () -> Unit,
    momentOn: Boolean,
    showMoment: Boolean,
    onMomentToggle: () -> Unit,
    momentLabel: String,
    handle: String?,
    available: Boolean,
    loaded: Boolean,
    sending: Boolean,
    focus: FocusRequester,
    onSend: () -> Unit,
) {
    val colors = FrequencyTheme.colors
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (replyingTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    stringResource(R.string.comments_replying_to, replyingTo.authorName),
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                FrequencyIconButton(Icons.Rounded.Close, stringResource(R.string.comments_cancel_reply), onCancelReply, tint = colors.textSecondary)
            }
        }
        if (!available && loaded) {
            Text(
                stringResource(R.string.comments_posting_unavailable),
                style = FrequencyTheme.type.caption,
                color = colors.textSecondary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            return@Column
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(FrequencyShapes.Pill)
                .background(colors.surface)
                .padding(start = 16.dp, end = 4.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (draft.isEmpty()) {
                    Text(
                        stringResource(if (replyingTo != null) R.string.comments_add_reply else R.string.comments_add),
                        style = FrequencyTheme.type.body,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { if (it.length <= MAX_COMMENT_LENGTH) onDraftChange(it) },
                    textStyle = FrequencyTheme.type.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            // Lit when on: the comment will then start with this time.
            if (showMoment) {
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .clip(FrequencyShapes.Pill)
                        .heightIn(min = 48.dp)
                        .toggleable(value = momentOn, role = Role.Switch, onValueChange = { onMomentToggle() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.comments_at_toggle, momentLabel),
                        style = FrequencyTheme.type.caption.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = if (momentOn) colors.onAccent else colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(FrequencyShapes.Pill)
                            .background(if (momentOn) colors.accent else colors.sheet)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            FrequencyIconButton(
                Icons.AutoMirrored.Rounded.Send,
                stringResource(R.string.comments_send),
                onSend,
                enabled = draft.isNotBlank() && !sending && available,
            )
        }
        if (draft.isNotEmpty() || WindowInsets.isImeVisible) {
            Text(
                if (handle != null) stringResource(R.string.comments_public_as, handle) else stringResource(R.string.comments_public),
                style = FrequencyTheme.type.caption,
                color = colors.textSecondary,
                maxLines = 2,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp),
            )
        }
    }
}

/** YouTube's own limit on a comment's length. */
private const val MAX_COMMENT_LENGTH = 10_000

/** A reply being written: to [comment], shown in the thread of [thread]. */
private data class ReplyTarget(val comment: Comment, val thread: Comment)

internal class CommentCallbacks(
    val onSeek: (Long) -> Unit,
    val onReplies: (Comment) -> Unit,
    val onHideReplies: (Comment) -> Unit,
    val onReport: (Comment) -> Unit,
    val onHide: (Comment) -> Unit,
    val onCopy: (Comment) -> Unit,
    val onLike: (Comment) -> Unit,
    /** Replies to a comment (or a reply) in the thread of its top comment. */
    val onReply: (comment: Comment, thread: Comment) -> Unit,
    val onDelete: (Comment) -> Unit,
    /** Signed in: like and reply act; signed out they lead to sign-in. */
    val canAct: Boolean,
)

internal fun LazyListScope.comments(state: CommentsUiState, canSeek: Boolean, callbacks: CommentCallbacks) {
    state.comments.forEach { comment ->
        val replies = state.replies[comment.id]
        item(key = "c-${comment.id}") { CommentRow(comment, canSeek, callbacks, thread = null, open = replies != null) }
        if (replies != null) {
            items(replies.items, key = { "r-${comment.id}-${it.id}" }) { reply ->
                CommentRow(reply, canSeek, callbacks, thread = comment)
            }
            item(key = "rm-${comment.id}") { ThreadEnd(comment, replies, callbacks) }
        }
    }
}

/** The last branch of an open thread: more replies when there are any, and closing it. */
@Composable
private fun ThreadEnd(comment: Comment, replies: RepliesState, callbacks: CommentCallbacks) {
    Row(
        Modifier
            .fillMaxWidth()
            .threadLine(FrequencyTheme.colors.threadLine, center = 22.dp, branch = true, goesOn = false)
            .padding(start = ReplyIndent, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (replies.loading) {
            Placeholder(Modifier.size(ReplyAvatar), CircleShape)
            Spacer(Modifier.width(8.dp))
            Placeholder(Modifier.fillMaxWidth(0.6f).height(14.dp))
        } else {
            if (replies.continuation != null) {
                RowAction(stringResource(R.string.comments_more_replies), { callbacks.onReplies(comment) })
            }
            RowAction(stringResource(R.string.comments_hide_replies), { callbacks.onHideReplies(comment) })
        }
    }
}

/** Replies start where their comment's text does. */
private val ReplyIndent = 46.dp
private val ReplyAvatar = 24.dp

private val FrequencyColors.threadLine: Color get() = textSecondary.copy(alpha = 0.35f)

/**
 * The line that ties replies to their comment. It runs down from the middle of the comment's
 * picture; at a reply it [branch]es off to the reply's picture, [center] down from the row's top,
 * and [goesOn] to the next one. Without a branch it starts at [center], under the comment's picture.
 */
private fun Modifier.threadLine(color: Color, center: Dp, branch: Boolean, goesOn: Boolean): Modifier = drawBehind {
    val x = 18.dp.toPx()
    val y = center.toPx()
    val bend = 12.dp.toPx()
    val path = Path()
    if (branch) {
        path.moveTo(x, 0f)
        path.lineTo(x, y - bend)
        path.quadraticTo(x, y, x + bend, y)
        path.lineTo((ReplyIndent - 4.dp).toPx(), y)
    }
    if (goesOn) {
        path.moveTo(x, if (branch) y - bend else y)
        path.lineTo(x, size.height)
    }
    drawPath(path, color, style = Stroke(1.5.dp.toPx()))
}

/** A small text button in a comment's last line. Its touch area is larger than it looks. */
@Composable
private fun RowAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val color = FrequencyTheme.colors.textSecondary
    Row(
        modifier
            .clip(FrequencyShapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 32.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = FrequencyTheme.type.label, color = color, maxLines = 1)
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
    }
}

/** A reply that answers someone starts with their name: it stands out, so it's clear who is meant. */
internal fun replyText(text: String, mention: Color): AnnotatedString {
    val trimmed = text.trimStart()
    val name = Regex("^@\\S+").find(trimmed)?.value ?: return AnnotatedString(text)
    return buildAnnotatedString {
        withStyle(SpanStyle(color = mention, fontWeight = FontWeight.SemiBold)) { append(name) }
        append(trimmed.removePrefix(name).replace(Regex("^[ \\u00A0]+"), " "))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentRow(
    comment: Comment,
    canSeek: Boolean,
    callbacks: CommentCallbacks,
    /** The comment this one replies to. */
    thread: Comment?,
    /** Its replies are showing below it. */
    open: Boolean = false,
) {
    val isReply = thread != null
    val colors = FrequencyTheme.colors
    var menu by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                when {
                    isReply -> Modifier.threadLine(colors.threadLine, center = 20.dp, branch = true, goesOn = true)
                    open -> Modifier.threadLine(colors.threadLine, center = 52.dp, branch = false, goesOn = true)
                    else -> Modifier
                },
            )
            .combinedClickable(onClick = { expanded = !expanded }, onLongClick = { menu = true })
            .padding(start = if (isReply) ReplyIndent else 0.dp, top = if (isReply) 8.dp else 12.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(if (isReply) 8.dp else 10.dp),
    ) {
        Cover(comment.authorAvatarUrl, size = if (isReply) ReplyAvatar else 36.dp, shape = CircleShape)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (comment.isPinned) {
                    Icon(Icons.Rounded.PushPin, stringResource(R.string.comments_pinned), tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    comment.authorName,
                    style = FrequencyTheme.type.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                DetailsDivider(9.dp, Modifier.padding(horizontal = 7.dp))
                Text(comment.publishedText, style = FrequencyTheme.type.caption, color = colors.textSecondary, maxLines = 1)
            }
            comment.momentMs?.let { ms ->
                val time = formatTime(ms)
                val jump = stringResource(R.string.comments_jump_to, time)
                Text(
                    stringResource(R.string.comments_at, time),
                    style = FrequencyTheme.type.caption,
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
                if (isReply) replyText(comment.text, colors.accentStrong) else AnnotatedString(comment.text),
                style = if (isReply) FrequencyTheme.type.body.copy(fontSize = 14.sp, lineHeight = 19.sp) else FrequencyTheme.type.body,
                color = colors.text,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            // Pulled left so the thumb, not its touch area, lines up with the text.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.offset(x = (-6).dp)) {
                val canLike = !callbacks.canAct || comment.actions?.like != null
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(FrequencyShapes.Pill)
                        .then(
                            if (canLike) {
                                Modifier.clickable(
                                    onClickLabel = stringResource(if (comment.isLiked) R.string.comments_unlike else R.string.comments_like),
                                ) { callbacks.onLike(comment) }
                            } else {
                                Modifier
                            },
                        )
                        .heightIn(min = 32.dp)
                        .padding(horizontal = 6.dp),
                ) {
                    Icon(
                        if (comment.isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                        contentDescription = null,
                        tint = if (comment.isLiked) colors.accentStrong else colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        comment.likeCountText.orEmpty(),
                        style = FrequencyTheme.type.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                if (!callbacks.canAct || comment.actions?.reply != null) {
                    RowAction(stringResource(R.string.comments_reply), { callbacks.onReply(comment, thread ?: comment) })
                }
                if (!isReply && comment.repliesToken != null && comment.replyCount > 0) {
                    RowAction(
                        when {
                            open -> stringResource(R.string.comments_hide_replies)
                            comment.replyCount == 1 -> stringResource(R.string.comments_one_reply)
                            else -> stringResource(R.string.comments_replies, comment.replyCount)
                        },
                        { if (open) callbacks.onHideReplies(comment) else callbacks.onReplies(comment) },
                        icon = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    )
                }
            }
        }
        Box {
            // Level with the name, so the line of dots reads as part of the comment's first line.
            FrequencyIconButton(
                Icons.Rounded.MoreVert,
                stringResource(R.string.comments_options),
                { menu = true },
                modifier = Modifier.offset(x = 6.dp, y = (-8).dp),
                tint = colors.textSecondary,
                iconSize = 20.dp,
                buttonSize = 32.dp,
            )
            FrequencyMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.comments_report)) }, onClick = { menu = false; callbacks.onReport(comment) })
                if (comment.authorChannelId != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.comments_hide_person)) }, onClick = { menu = false; callbacks.onHide(comment) })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.comments_copy)) }, onClick = { menu = false; callbacks.onCopy(comment) })
                if (comment.actions?.delete != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.comments_delete)) }, onClick = { menu = false; callbacks.onDelete(comment) })
                }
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
