package com.daveans.frequency.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.innertube.CommentSort
import com.daveans.frequency.core.innertube.CommentSource
import com.daveans.frequency.core.innertube.CommentsPage
import com.daveans.frequency.core.innertube.CommentsStart
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.Comment
import com.daveans.frequency.core.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

/** Which comments the sheet shows. Playback is always the song; this only changes the comments. */
enum class CommentsTarget { Song, MusicVideo }

enum class CommentsOrder { Top, Newest, ByTime }

sealed interface CommentsStatus {
    data object Idle : CommentsStatus
    data object Loading : CommentsStatus
    data object Ready : CommentsStatus
    data object TurnedOff : CommentsStatus
    data object Offline : CommentsStatus
    data object Failed : CommentsStatus
}

/** What happened to something the person posted or did, for a short message. */
sealed interface CommentEvent {
    data object Posted : CommentEvent
    data object HeldForReview : CommentEvent
    data class TooSoon(val seconds: Int) : CommentEvent
    data object Deleted : CommentEvent
    data object Failed : CommentEvent
}

data class RepliesState(val items: List<Comment>, val continuation: String?, val loading: Boolean)

data class CommentsUiState(
    val songId: String? = null,
    val musicVideoId: String? = null,
    val target: CommentsTarget = CommentsTarget.Song,
    val order: CommentsOrder = CommentsOrder.Top,
    val status: CommentsStatus = CommentsStatus.Idle,
    val countText: String? = null,
    val comments: List<Comment> = emptyList(),
    val continuation: String? = null,
    val loadingMore: Boolean = false,
    val replies: Map<String, RepliesState> = emptyMap(),
    /** Moments from the playing song's own comments, for the seek-bar dots. */
    val songMoments: List<Long> = emptyList(),
    /** Parameters for posting here; null when signed out or YouTube doesn't take new comments. */
    val createParams: String? = null,
    /** A comment or reply is on its way to YouTube. */
    val posting: Boolean = false,
) {
    val videoId: String? get() = if (target == CommentsTarget.MusicVideo) musicVideoId else songId
}

/**
 * The playing song's YouTube comments. Loads the first page when the player opens (for the
 * count and the seek-bar dots), more pages as the sheet scrolls, and replies on request.
 * Nothing loads in the background or for songs that are not on screen.
 */
class CommentsViewModel(
    private val source: CommentSource,
    private val youTube: YouTubeMusic,
    private val library: LibraryRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CommentsUiState())
    private var job: Job? = null
    private var sortTokens: Map<CommentSort, String> = emptyMap()

    /** The order YouTube last sent; "By time" re-sorts it on the phone. */
    private var loadedSort: CommentSort = CommentSort.Top

    /** The comments behind [CommentsUiState.songMoments], kept to re-filter when someone is hidden. */
    private var songMomentComments: List<Comment> = emptyList()

    private val hidden: StateFlow<Set<String>> = library.hiddenCommentAuthors()
        .map { rows -> rows.map { it.channelId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** The state with hidden people filtered out and the chosen order applied. */
    val state: StateFlow<CommentsUiState> = combine(_state, hidden) { s, hiddenIds ->
        fun visible(list: List<Comment>) = list.filter { it.authorChannelId == null || it.authorChannelId !in hiddenIds }
        val shown = visible(s.comments).let { list ->
            // "Song moments": only comments that mention a time in the song, in song order.
            if (s.order == CommentsOrder.ByTime) list.filter { it.momentMs != null }.sortedBy { it.momentMs } else list
        }
        s.copy(
            comments = shown,
            replies = s.replies.mapValues { (_, r) -> r.copy(items = visible(r.items)) },
            songMoments = if (hiddenIds.isEmpty()) s.songMoments else visible(songMomentComments).mapNotNull { it.momentMs },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CommentsUiState())

    /** Loads the first page for [song] unless it is already showing. */
    fun ensureFor(song: Song) {
        if (_state.value.songId == song.id && _state.value.status != CommentsStatus.Failed) return
        songMomentComments = emptyList()
        sortTokens = emptyMap()
        _state.value = CommentsUiState(songId = song.id, musicVideoId = song.musicVideoId, status = CommentsStatus.Loading)
        load(reset = true)
        if (song.musicVideoId == null && !song.isVideo) {
            viewModelScope.launch {
                val linked = runCatching { youTube.next(song.id).items.firstOrNull { it.id == song.id }?.musicVideoId }.getOrNull()
                if (linked != null) _state.update { if (it.songId == song.id) it.copy(musicVideoId = linked) else it }
            }
        }
    }

    fun setTarget(target: CommentsTarget) {
        if (target == _state.value.target) return
        if (target == CommentsTarget.MusicVideo && _state.value.musicVideoId == null) return
        sortTokens = emptyMap()
        _state.update { it.copy(target = target, order = CommentsOrder.Top) }
        load(reset = true)
    }

    fun setOrder(order: CommentsOrder) {
        val current = _state.value
        if (order == current.order) return
        _state.update { it.copy(order = order) }
        // By time sorts what is loaded; Top and Newest ask YouTube when it sent the other order.
        val wanted = when (order) {
            CommentsOrder.ByTime -> return
            CommentsOrder.Top -> CommentSort.Top
            CommentsOrder.Newest -> CommentSort.Newest
        }
        if (wanted != loadedSort || current.status != CommentsStatus.Ready) load(reset = true, sort = wanted)
    }

    /** Loads the shown comments again, for a sign-in or sign-out. */
    fun reloadIfLoaded() {
        if (_state.value.videoId != null && _state.value.status != CommentsStatus.Idle) retry()
    }

    fun retry() = load(reset = true, sort = if (_state.value.order == CommentsOrder.Newest) CommentSort.Newest else CommentSort.Top)

    private fun load(reset: Boolean, sort: CommentSort = CommentSort.Top) {
        val s = _state.value
        val videoId = s.videoId ?: return
        val songId = s.songId
        val target = s.target
        job?.cancel()
        loadedSort = sort
        if (reset) {
            _state.update {
                it.copy(
                    status = CommentsStatus.Loading,
                    comments = emptyList(),
                    continuation = null,
                    replies = emptyMap(),
                    createParams = if (it.videoId == videoId) it.createParams else null,
                )
            }
        }
        job = viewModelScope.launch {
            val result = runCatching {
                val sortToken = if (sort == CommentSort.Newest) sortTokens[CommentSort.Newest] else null
                val token = sortToken ?: when (val start = source.start(videoId)) {
                    CommentsStart.TurnedOff -> return@runCatching null
                    is CommentsStart.Ready -> start.token
                }
                val page = source.page(token, videoId)
                if (sort == CommentSort.Newest || page.sortTokens.isEmpty()) page
                else page.also { sortTokens = it.sortTokens }
            }
            _state.update { current ->
                if (current.songId != songId || current.target != target) return@update current
                result.fold(
                    onSuccess = { page: CommentsPage? ->
                        if (page == null) {
                            current.copy(status = CommentsStatus.TurnedOff)
                        } else {
                            if (target == CommentsTarget.Song) songMomentComments = page.comments.filter { it.momentMs != null }
                            current.copy(
                                status = CommentsStatus.Ready,
                                comments = page.comments,
                                continuation = page.continuation,
                                countText = page.countText ?: current.countText,
                                createParams = page.createParams ?: current.createParams,
                                songMoments = if (target == CommentsTarget.Song) songMomentComments.mapNotNull { it.momentMs } else current.songMoments,
                            )
                        }
                    },
                    onFailure = { e ->
                        current.copy(status = if (e is IOException && e !is com.daveans.frequency.core.innertube.InnerTubeException) CommentsStatus.Offline else CommentsStatus.Failed)
                    },
                )
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        val token = s.continuation ?: return
        val videoId = s.videoId ?: return
        if (s.loadingMore || s.status != CommentsStatus.Ready) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            val page = runCatching { source.page(token, videoId) }.getOrNull()
            _state.update { current ->
                if (current.videoId != videoId) return@update current
                if (page == null) return@update current.copy(loadingMore = false)
                if (current.target == CommentsTarget.Song) {
                    songMomentComments = songMomentComments + page.comments.filter { it.momentMs != null }
                }
                current.copy(
                    comments = (current.comments + page.comments).distinctBy { it.id },
                    continuation = page.continuation,
                    loadingMore = false,
                    songMoments = if (current.target == CommentsTarget.Song) songMomentComments.mapNotNull { it.momentMs } else current.songMoments,
                )
            }
        }
    }

    /** Loads (or loads more of) a comment's replies. */
    fun loadReplies(comment: Comment) {
        val s = _state.value
        val videoId = s.videoId ?: return
        val existing = s.replies[comment.id]
        val token = existing?.continuation ?: if (existing == null) comment.repliesToken else null
        if (token == null || existing?.loading == true) return
        _state.update { it.copy(replies = it.replies + (comment.id to RepliesState(existing?.items.orEmpty(), token, loading = true))) }
        viewModelScope.launch {
            val page = runCatching { source.page(token, videoId) }.getOrNull()
            _state.update { current ->
                val before = current.replies[comment.id] ?: return@update current
                current.copy(
                    replies = current.replies + (
                        comment.id to RepliesState(
                            items = (before.items + page?.comments.orEmpty()).distinctBy { it.id },
                            continuation = page?.continuation,
                            loading = false,
                        )
                        ),
                )
            }
        }
    }

    fun hideReplies(comment: Comment) {
        _state.update { it.copy(replies = it.replies - comment.id) }
    }

    fun hide(comment: Comment) {
        val channel = comment.authorChannelId ?: return
        viewModelScope.launch { library.hideCommentAuthor(channel, comment.authorName) }
    }

    fun unhide(comment: Comment) {
        val channel = comment.authorChannelId ?: return
        viewModelScope.launch { library.unhideCommentAuthor(channel) }
    }

    // ---- signed in: posting, replying, liking, deleting ----

    private val _events = MutableSharedFlow<CommentEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<CommentEvent> = _events.asSharedFlow()

    /** When the last comment or reply went out; one every 30 seconds keeps clear of spam filters. */
    private var lastPostAt = 0L

    /**
     * Posts [text] as a new comment, or as a reply to [replyTo] shown under [thread]. [atMs] puts
     * the moment at the start ("2:21 …"), which YouTube turns into a link. Returns false when
     * nothing was sent.
     */
    fun post(text: String, replyTo: Comment?, thread: Comment?, atMs: Long?): Boolean {
        val s = _state.value
        val videoId = s.videoId ?: return false
        val body = text.trim().ifEmpty { return false }
        if (s.posting) return false
        val wait = POST_INTERVAL_MS - (System.currentTimeMillis() - lastPostAt)
        if (wait > 0) {
            _events.tryEmit(CommentEvent.TooSoon(((wait + 999) / 1000).toInt()))
            return false
        }
        val params = (if (replyTo != null) replyTo.actions?.reply else s.createParams) ?: return false
        val full = if (atMs != null && replyTo == null) "${formatTime(atMs)} $body" else body
        _state.update { it.copy(posting = true) }
        viewModelScope.launch {
            val result = runCatching {
                if (replyTo != null) source.reply(params, full, videoId) else source.post(params, full, videoId)
            }
            if (result.isSuccess) lastPostAt = System.currentTimeMillis()
            val posted = result.getOrNull()
            _state.update { current ->
                val done = current.copy(posting = false)
                if (posted == null || current.videoId != videoId) return@update done
                val mine = posted.copy(isOwn = true)
                if (replyTo == null) {
                    done.copy(comments = listOf(mine) + done.comments)
                } else {
                    val threadId = (thread ?: replyTo).id
                    // Replies not opened yet: show the new one, with "more replies" loading the rest.
                    val before = done.replies[threadId] ?: RepliesState(emptyList(), (thread ?: replyTo).repliesToken, loading = false)
                    done.copy(
                        replies = done.replies + (threadId to before.copy(items = before.items + mine)),
                        comments = done.comments.map { if (it.id == threadId) it.copy(replyCount = it.replyCount + 1) else it },
                    )
                }
            }
            _events.tryEmit(
                when {
                    result.isFailure -> CommentEvent.Failed
                    posted == null -> CommentEvent.HeldForReview
                    else -> CommentEvent.Posted
                },
            )
        }
        return true
    }

    /** Likes or unlikes [comment], showing the change at once and undoing it if YouTube refuses. */
    fun toggleLike(comment: Comment) {
        val liked = !comment.isLiked
        val action = (if (liked) comment.actions?.like else comment.actions?.unlike) ?: return
        val flipped = comment.copy(isLiked = liked, likeCountText = adjustCount(comment.likeCountText, if (liked) 1 else -1))
        replaceComment(flipped)
        viewModelScope.launch {
            if (runCatching { source.act(action) }.isFailure) {
                replaceComment(comment)
                _events.tryEmit(CommentEvent.Failed)
            }
        }
    }

    /** Deletes the person's own [comment] from YouTube. */
    fun delete(comment: Comment) {
        val action = comment.actions?.delete ?: return
        viewModelScope.launch {
            if (runCatching { source.act(action) }.isFailure) {
                _events.tryEmit(CommentEvent.Failed)
                return@launch
            }
            _state.update { s ->
                s.copy(
                    comments = s.comments.filter { it.id != comment.id },
                    replies = s.replies.mapValues { (_, r) -> r.copy(items = r.items.filter { it.id != comment.id }) } - comment.id,
                )
            }
            _events.tryEmit(CommentEvent.Deleted)
        }
    }

    private fun replaceComment(updated: Comment) {
        _state.update { s ->
            s.copy(
                comments = s.comments.map { if (it.id == updated.id) updated else it },
                replies = s.replies.mapValues { (_, r) -> r.copy(items = r.items.map { if (it.id == updated.id) updated else it }) },
            )
        }
    }

    private companion object {
        const val POST_INTERVAL_MS = 30_000L

        /** "4" → "5"; counts YouTube rounds ("1.2K") are left as they are. */
        fun adjustCount(text: String?, by: Int): String? {
            val n = (text ?: "0").toIntOrNull() ?: return text
            return (n + by).takeIf { it > 0 }?.toString()
        }
    }
}
