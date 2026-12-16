package com.daveans.frequency

import android.util.Log
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.database.LocalOnly
import com.daveans.frequency.core.database.SyncKind
import com.daveans.frequency.core.datastore.AccountStore
import com.daveans.frequency.core.innertube.InnerTubeException
import com.daveans.frequency.core.innertube.LibraryList
import com.daveans.frequency.core.innertube.ListenReport
import com.daveans.frequency.core.innertube.StatsHost
import com.daveans.frequency.core.innertube.YouTubeMusic
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.feature.library.LibrarySync
import com.daveans.frequency.feature.settings.ListenNote
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the library in step with YouTube Music while signed in. Changes made on the phone wait
 * in the outbox and go up first; then the four lists come down and replace what's on the phone,
 * keeping anything still waiting to go up. Runs on start, after signing in, on Library's pull to
 * refresh, and shortly after each change on the phone.
 */
class SyncManager(
    private val scope: CoroutineScope,
    private val youTube: () -> YouTubeMusic,
    private val library: LibraryRepository,
    private val accounts: AccountStore,
    private val listenQueue: ListenQueue,
    private val isOnline: () -> Boolean,
) : LibrarySync {
    private val lock = Mutex()
    private var flushJob: Job? = null

    override val signedIn: StateFlow<Boolean> =
        accounts.account.map { it != null }.stateIn(scope, SharingStarted.Eagerly, accounts.account.value != null)

    private val _syncing = MutableStateFlow(false)
    override val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** YouTube Music no longer accepts the sign-in: the account menu asks to sign in again. */
    private val _expired = MutableStateFlow(false)
    val expired: StateFlow<Boolean> = _expired.asStateFlow()

    init {
        // A like, save or follow on the phone lands in the outbox; send it shortly after.
        scope.launch {
            library.pendingSyncCount().distinctUntilChanged().filter { it > 0 }.collect { flushSoon() }
        }
    }

    override fun syncNow() {
        if (accounts.account.value == null || _syncing.value) return
        scope.launch { sync() }
    }

    /** Sends waiting changes soon, batching a burst of likes into one pass. */
    fun flushSoon() {
        if (accounts.account.value == null) return
        flushJob?.cancel()
        flushJob = scope.launch {
            delay(FLUSH_DELAY_MS)
            lock.withLock { runCatching { flush() } }
        }
    }

    private val _lastListen = MutableStateFlow<ListenNote?>(null)

    /** What happened to the last play sent to YouTube Music history, shown in the account menu. */
    val lastListen: StateFlow<ListenNote?> = _lastListen.asStateFlow()

    /** Where listen reports go; switches to the other host if one doesn't reach the history. */
    @Volatile
    private var statsHost = StatsHost.AsGiven

    /** The report route whose plays last reached the history, tried first. */
    @Volatile
    private var goodRoute: String? = null

    /** Report routes whose plays YouTube took but never listed, skipped while others remain. */
    private val deadRoutes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * A song played for a while: counts it in the account's YouTube Music history, then checks the
     * history to see that it arrived, since YouTube accepts a report the same way whether it files
     * it or not. A report that fails (a timeout on a slow or VPN connection) or doesn't arrive is
     * tried again, up to [REPORT_ATTEMPTS] times, alternating between the two stats hosts; the
     * host that works is kept. The outcome is kept for the account menu and logged. A failure
     * doesn't mark the sign-in expired: the stats endpoints can refuse for other reasons, and the
     * next sync checks the sign-in anyway.
     */
    fun reportListen(song: Song, playedSeconds: Int) {
        if (accounts.account.value == null) return
        scope.launch {
            val tube = youTube()
            val lengthSeconds = song.durationMs?.let { (it / 1000).toInt() }
            val pending = PendingListen(song.id, song.title, playedSeconds, lengthSeconds, System.currentTimeMillis())
            var note: ListenNote? = null
            var lastError: Throwable? = null
            for (attempt in 0 until REPORT_ATTEMPTS) {
                if (attempt > 0) delay(RETRY_DELAYS_MS[attempt - 1])
                val host = if (attempt % 2 == 0) statsHost else statsHost.other()
                val result = runCatching {
                    tube.reportPlay(song.id, playedSeconds, lengthSeconds, host, prefer = goodRoute, avoid = deadRoutes.toSet())
                }
                val counted = result.getOrNull() as? ListenReport.Counted
                lastError = result.exceptionOrNull() ?: lastError
                note = noteFor(song, result)
                when (note.outcome) {
                    // Offline: no point retrying now; it's saved below for when the connection is back.
                    ListenNote.Outcome.Failed -> if (isOnline()) continue else break
                    ListenNote.Outcome.Counted -> {}
                    // Signed out, or YouTube gave no stats link at all: another try won't change it.
                    else -> break
                }
                // Where the report's links came from, and what the music player said if it gave none.
                val route = listOfNotNull(
                    counted?.via?.let { "via $it" },
                    counted?.refused?.let { "music player: $it" },
                ).joinToString(", ")
                when (arrived(tube, song.id)) {
                    true -> {
                        statsHost = host
                        goodRoute = counted?.via
                        counted?.via?.let(deadRoutes::remove)
                        break
                    }
                    null -> {
                        note = note.copy(outcome = ListenNote.Outcome.Unconfirmed, detail = "history unreadable, $route, ${profile(tube)}")
                        break
                    }
                    false -> {
                        // YouTube took it but didn't list it: try the next route.
                        counted?.via?.let(deadRoutes::add)
                        if (goodRoute == counted?.via) goodRoute = null
                        note = note.copy(outcome = ListenNote.Outcome.Unconfirmed, detail = "$route, ${profile(tube)}")
                    }
                }
            }
            var final = note ?: return@launch
            if (final.outcome == ListenNote.Outcome.Failed) {
                // Every try failed (offline, a timeout, or the connection dropped): keep it to send later.
                listenQueue.add(pending)
                if (!isOnline()) final = ListenNote(song.title, pending.atMs, ListenNote.Outcome.Saved, "${listenQueue.size()}")
            }
            _lastListen.value = final
            if (final.outcome != ListenNote.Outcome.Counted) {
                Log.w(TAG, "Listen not counted: ${final.outcome} ${final.detail.orEmpty()} ${lastError?.message.orEmpty()}")
            } else {
                // A play just went through, so the connection works: send any that were waiting.
                sendSavedListens()
            }
        }
    }

    private val savedLock = Mutex()

    /**
     * Sends the plays kept while offline or after a failed report, oldest first. Called when the
     * phone gets a connection, on start, and after a play goes through. Stops at the first one
     * that fails, since the rest would fail the same way; a play YouTube won't take at all is
     * dropped. These aren't checked against the history: YouTube lists them when they arrive,
     * not when they were heard, so they can't be found at the top.
     */
    fun sendSavedListens() {
        if (accounts.account.value == null) return
        scope.launch {
            if (!savedLock.tryLock()) return@launch
            try {
                val tube = youTube()
                var sent = 0
                for (listen in listenQueue.pending()) {
                    val result = runCatching {
                        tube.reportPlay(listen.videoId, listen.playedSeconds, listen.lengthSeconds, statsHost, goodRoute, deadRoutes.toSet())
                    }.recoverCatching {
                        tube.reportPlay(listen.videoId, listen.playedSeconds, listen.lengthSeconds, statsHost.other(), goodRoute, deadRoutes.toSet())
                    }
                    when (result.getOrNull()) {
                        is ListenReport.Counted -> {
                            listenQueue.remove(listen)
                            sent++
                        }
                        is ListenReport.NotOffered -> listenQueue.remove(listen)
                        // Signed out, or still failing: try again later.
                        else -> break
                    }
                    if (sent > 0) delay(SAVED_GAP_MS)
                }
                if (sent > 0) {
                    val left = listenQueue.size()
                    Log.i(TAG, "Sent $sent saved plays, $left left")
                    val shown = _lastListen.value
                    if (shown?.outcome == ListenNote.Outcome.Saved || shown?.outcome == ListenNote.Outcome.Failed) {
                        _lastListen.value = ListenNote(shown.title, System.currentTimeMillis(), ListenNote.Outcome.SavedSent, "$sent")
                    }
                }
            } finally {
                savedLock.unlock()
            }
        }
    }

    private fun StatsHost.other() = if (this == StatsHost.AsGiven) StatsHost.Music else StatsHost.AsGiven

    private fun noteFor(song: Song, result: Result<ListenReport>): ListenNote = result.fold(
        onSuccess = { report ->
            when (report) {
                is ListenReport.Counted -> ListenNote(song.title, System.currentTimeMillis(), ListenNote.Outcome.Counted)
                ListenReport.SignedOut -> ListenNote(song.title, System.currentTimeMillis(), ListenNote.Outcome.SignedOut)
                is ListenReport.NotOffered -> ListenNote(
                    song.title,
                    System.currentTimeMillis(),
                    ListenNote.Outcome.NotOffered,
                    listOfNotNull(report.status, report.reason).joinToString(": ").ifEmpty { null },
                )
            }
        },
        onFailure = { error ->
            // Says which step failed and how ("report to s.youtube.com: SocketTimeoutException").
            val detail = (error as? InnerTubeException)?.message
                ?: (error as? InnerTubeException)?.httpCode?.let { "HTTP $it" }
                ?: error.javaClass.simpleName
            ListenNote(song.title, System.currentTimeMillis(), ListenNote.Outcome.Failed, detail)
        },
    )

    /**
     * Whether [videoId] is now at the top of the account's YouTube Music history, checked twice
     * while YouTube catches up. Null when the history couldn't be read either time.
     */
    private suspend fun arrived(tube: YouTubeMusic, videoId: String): Boolean? {
        var read = false
        for (wait in HISTORY_CHECKS_MS) {
            delay(wait)
            val top = runCatching { tube.recentHistory(HISTORY_TOP) }.getOrNull() ?: continue
            read = true
            if (videoId in top) return true
        }
        return if (read) false else null
    }

    /** Which profile the reports spoke for, for the account menu: the account's own, or a channel. */
    private fun profile(tube: YouTubeMusic): String {
        val identity = tube.innerTube.identity
        return when {
            identity == null -> "profile unknown"
            identity.isChannel -> "sent as a channel"
            identity.confirmed -> "sent as your main profile"
            else -> "sent as your main profile, unconfirmed"
        }
    }

    fun markExpired(expired: Boolean) {
        _expired.value = expired
    }

    suspend fun sync() = lock.withLock {
        val account = accounts.account.value ?: return@withLock
        _syncing.value = true
        try {
            flush()
            pull(firstSync = account.lastSyncAt == null)
            accounts.account.value?.takeIf { it.cookie == account.cookie }?.let {
                accounts.save(it.copy(lastSyncAt = System.currentTimeMillis()))
            }
            _expired.value = false
        } catch (e: InnerTubeException) {
            if (e.httpCode == 401 || e.httpCode == 403) _expired.value = true
        } catch (_: Exception) {
            // Offline or a page YouTube changed; the next sync tries again.
        } finally {
            _syncing.value = false
        }
    }

    /** Clears what was waiting to go up, for signing out. */
    suspend fun reset() = lock.withLock {
        flushJob?.cancel()
        library.clearSync()
        listenQueue.clear()
        _lastListen.value = null
        _expired.value = false
    }

    private suspend fun pull(firstSync: Boolean) {
        val tube = youTube()
        val likes = tube.likedSongs()
        val albums = tube.libraryAlbums()
        val artists = tube.libraryArtists()
        val playlists = tube.libraryPlaylists()
        library.applyRemoteLikes(likes.items, rule(likes, firstSync))
        library.applyRemoteAlbums(albums.items.filterIsInstance<AlbumItem>().map { it.album }, rule(albums, firstSync))
        library.applyRemoteArtists(artists.items.filterIsInstance<ArtistItem>().map { it.artist }, rule(artists, firstSync))
        library.applyRemotePlaylists(
            playlists.items.filterIsInstance<PlaylistItem>()
                .filter { it.playlist.id.removePrefix("VL") !in SPECIAL_PLAYLISTS }
                .map { it.playlist.copy(id = it.playlist.id.removePrefix("VL")) to it.author },
            rule(playlists, firstSync),
        )
        // The first sync may have queued phone-only items to go up.
        if (firstSync) flush()
    }

    /**
     * The first sync sends phone-only items up. Later syncs follow YouTube, unless its list stopped
     * early or came back empty (a page it changed reads as empty), which could wrongly clear the library.
     */
    private fun rule(list: LibraryList<*>, firstSync: Boolean): LocalOnly = when {
        firstSync -> LocalOnly.SendUp
        !list.complete || list.items.isEmpty() -> LocalOnly.Keep
        else -> LocalOnly.Remove
    }

    /** Sends each waiting change, oldest first. One that keeps failing is dropped after a few tries. */
    private suspend fun flush() {
        val tube = youTube()
        for (action in library.pendingSync()) {
            val kind = SyncKind.entries.firstOrNull { it.name == action.kind }
            if (kind == null || action.attempts >= MAX_ATTEMPTS) {
                library.syncDone(action.id)
                continue
            }
            val sent = runCatching {
                when (kind) {
                    SyncKind.LikeSong -> tube.setLiked(action.targetId, true)
                    SyncKind.UnlikeSong -> tube.setLiked(action.targetId, false)
                    SyncKind.SavePlaylist -> tube.setPlaylistSaved(action.targetId, true)
                    SyncKind.RemovePlaylist -> tube.setPlaylistSaved(action.targetId, false)
                    SyncKind.FollowArtist -> tube.setSubscribed(action.targetId, true)
                    SyncKind.UnfollowArtist -> tube.setSubscribed(action.targetId, false)
                    // Albums are saved by their own playlist id, which only the album page has.
                    SyncKind.SaveAlbum, SyncKind.RemoveAlbum -> {
                        val playlistId = tube.album(action.targetId).playlistId ?: error("album has no playlist id")
                        tube.setPlaylistSaved(playlistId, kind == SyncKind.SaveAlbum)
                    }
                }
            }
            if (sent.isSuccess) {
                library.syncDone(action.id)
            } else {
                library.syncFailed(action.id)
                val error = sent.exceptionOrNull()
                if (error is InnerTubeException && (error.httpCode == 401 || error.httpCode == 403)) {
                    _expired.value = true
                    return
                }
                if (error is IOException && error !is InnerTubeException) return // offline: try later
            }
        }
    }

    private companion object {
        const val TAG = "SyncManager"
        const val FLUSH_DELAY_MS = 3_000L
        const val MAX_ATTEMPTS = 5

        /** When to look for a reported play in the history: YouTube can take a few seconds to list it. */
        val HISTORY_CHECKS_MS = listOf(8_000L, 20_000L)

        /**
         * Tries per play: a failed or unconfirmed report is sent again, alternating stats hosts,
         * and an unconfirmed one by the next route.
         */
        const val REPORT_ATTEMPTS = 4

        /** The waits before each try after the first. */
        val RETRY_DELAYS_MS = listOf(5_000L, 15_000L, 20_000L)

        /** A pause between saved plays, so a long offline stretch doesn't go up as one burst. */
        const val SAVED_GAP_MS = 1_500L

        /** A play just reported should be among the newest few entries. */
        const val HISTORY_TOP = 3

        /** Liked songs and Episodes for later show up as playlists but sync separately or not at all. */
        val SPECIAL_PLAYLISTS = setOf("LM", "SE")
    }
}
