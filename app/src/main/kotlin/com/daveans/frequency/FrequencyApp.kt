package com.daveans.frequency

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.daveans.frequency.core.database.LibraryRepository
import com.daveans.frequency.core.design.component.Dock
import com.daveans.frequency.core.design.component.DockTab
import com.daveans.frequency.core.design.component.FrequencySnackbarHost
import com.daveans.frequency.core.design.component.LocalPageOpenings
import com.daveans.frequency.core.design.component.LocalTourAnchors
import com.daveans.frequency.core.design.component.PageOpenings
import com.daveans.frequency.core.design.component.TourAnchor
import com.daveans.frequency.core.design.component.TourAnchors
import com.daveans.frequency.core.design.component.dismissMessageOnTapElsewhere
import com.daveans.frequency.core.design.component.rememberMessageArea
import com.daveans.frequency.core.design.component.LocalAccountPhoto
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.component.tourAnchor
import com.daveans.frequency.core.design.music.DownloadsView
import com.daveans.frequency.core.design.music.LocalDownloads
import com.daveans.frequency.core.design.music.LocalMusicActions
import com.daveans.frequency.core.design.music.LocalNotInterested
import com.daveans.frequency.core.design.music.LocalNowPlayingGlow
import com.daveans.frequency.core.design.music.NowPlayingGlow
import com.daveans.frequency.core.design.music.ShareLinks
import com.daveans.frequency.core.design.music.open
import com.daveans.frequency.core.design.theme.CoverAccent
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.design.theme.LocalDockClearance
import com.daveans.frequency.core.design.theme.isSideways
import com.daveans.frequency.core.model.AlbumItem
import com.daveans.frequency.core.model.ArtistItem
import com.daveans.frequency.core.model.BrowseItem
import com.daveans.frequency.core.model.ColorStyle
import com.daveans.frequency.core.model.DownloadState
import com.daveans.frequency.core.model.DownloadedVideo
import com.daveans.frequency.core.model.PlaylistItem
import com.daveans.frequency.core.model.QueueSource
import com.daveans.frequency.core.model.Song
import com.daveans.frequency.core.model.SongItem
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.core.model.withPages
import com.daveans.frequency.core.model.without
import com.daveans.frequency.feature.browse.BrowseDependencies
import com.daveans.frequency.feature.browse.PlaylistRoute
import com.daveans.frequency.feature.browse.browseGraph
import com.daveans.frequency.feature.home.HomeRoute
import com.daveans.frequency.feature.home.homeScreen
import com.daveans.frequency.feature.library.LibraryRoute
import com.daveans.frequency.feature.library.libraryScreen
import com.daveans.frequency.feature.player.CommentPosting
import com.daveans.frequency.feature.player.CommentsSheet
import com.daveans.frequency.feature.player.CommentsViewModel
import com.daveans.frequency.feature.player.EqualizerSheet
import com.daveans.frequency.feature.player.LyricsViewModel
import com.daveans.frequency.feature.player.MiniPlayer
import com.daveans.frequency.feature.player.PlayerOverlay
import com.daveans.frequency.feature.player.PlayerViewModel
import com.daveans.frequency.feature.player.SleepTimerSheet
import com.daveans.frequency.feature.player.UpNextSheet
import com.daveans.frequency.feature.player.VideoOptions
import com.daveans.frequency.feature.player.hasPhoneEqualizer
import com.daveans.frequency.feature.player.openPhoneEqualizer
import com.daveans.frequency.feature.player.rememberAuraColors
import com.daveans.frequency.feature.player.rememberCoverAccentSeed
import com.daveans.frequency.feature.player.rememberPlayerSheetState
import com.daveans.frequency.feature.search.SearchRoute
import com.daveans.frequency.feature.search.searchScreen
import com.daveans.frequency.feature.settings.AccountMenuSheet
import com.daveans.frequency.feature.settings.AccountSummary
import com.daveans.frequency.feature.settings.AppInfo
import com.daveans.frequency.feature.settings.ChannelChoice
import com.daveans.frequency.feature.settings.StreamingMethodRoute
import com.daveans.frequency.feature.settings.SettingsExtras
import com.daveans.frequency.feature.settings.SettingsRoute
import com.daveans.frequency.feature.settings.SignInRoute
import com.daveans.frequency.feature.settings.settingsGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class TopLevel(val route: Any, val matches: (NavDestination) -> Boolean) {
    Home(HomeRoute, { it.hasRoute<HomeRoute>() }),
    Search(SearchRoute, { it.hasRoute<SearchRoute>() }),
    Library(LibraryRoute, { it.hasRoute<LibraryRoute>() }),
}

@Composable
fun FrequencyApp(
    container: AppContainer,
    settings: UserSettings,
    appInfoVersionName: String,
    appInfoVersionCode: Int,
    /** The first start after installing, not after an update: the tour introduces the app. */
    newInstall: Boolean = false,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val currentTab = TopLevel.entries.firstOrNull { destination.isTab(it) }
    // The tab a page was opened from, so the dock keeps it selected on album and artist pages.
    var lastTab by rememberSaveable { mutableStateOf(TopLevel.Home) }
    if (currentTab != null && currentTab != lastTab) lastTab = currentTab
    val playerSheet = rememberPlayerSheetState()
    var showAccountMenu by rememberSaveable { mutableStateOf(false) }
    var showUpNext by rememberSaveable { mutableStateOf(false) }
    var showComments by rememberSaveable { mutableStateOf(false) }
    val trail = rememberSaveable(saver = BackTrail.Saver) { BackTrail() }
    /** Closes the player and the sheets over the page, and says what of it Back should bring back. */
    fun uncoverPage(): Overlay {
        val overlay = when {
            !playerSheet.isExpanded -> Overlay.None
            showComments -> Overlay.Comments
            else -> Overlay.Player
        }
        showUpNext = false
        showComments = false
        showAccountMenu = false
        playerSheet.collapse()
        return overlay
    }
    // Switching tabs can restore a tab straight onto one of its pages (an album opened from
    // Library, say), so the tab is remembered when it is chosen, not only when its root shows.
    fun selectTab(tab: TopLevel) {
        trail.switchedTab(from = lastTab, to = tab, overlay = uncoverPage())
        lastTab = tab
        navController.navigateToTab(tab)
    }
    /** Opens a page with [open]. Opened from the player, Back from it returns to the player. */
    fun openPage(open: () -> Unit) {
        val overlay = uncoverPage()
        val from = navController.currentBackStackEntry?.id
        open()
        val page = navController.currentBackStackEntry?.id
        if (from != null && page != null) trail.openedPage(page, from, overlay)
    }
    var tourStep by rememberSaveable {
        mutableStateOf(if (newInstall && !settings.hasFinishedWelcome) TourStep.Welcome else null)
    }
    val tourAnchors = remember { TourAnchors() }
    fun showTourStep(step: TourStep) {
        tourStep = step
        if (navController.currentDestination.isTab(step.tab)) return
        lastTab = step.tab
        trail.forgetTabs()
        // Unlike a tap on the dock, this doesn't bring back pages that were open on the tab: the
        // tour shows the tab itself.
        navController.navigate(step.tab.route) {
            popUpTo(navController.graph.findStartDestination().id)
            launchSingleTop = true
        }
    }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    val playerViewModel = viewModel { PlayerViewModel(container.playerConnection, container.libraryRepository) }
    val commentsViewModel = viewModel { CommentsViewModel(container.commentSource, container.youTubeMusic, container.libraryRepository) }
    val lyricsViewModel = viewModel { LyricsViewModel(container.lyrics) }
    // Download markers and progress for every screen. The download manager starts only when needed.
    val downloadStates by container.downloadRepository.states().collectAsStateWithLifecycle(initialValue = emptyMap())
    val downloadsActive = downloadStates.values.any { it == DownloadState.Queued || it == DownloadState.Downloading }
    val progressFlow = remember(downloadsActive) {
        if (downloadsActive) container.downloads.progress else MutableStateFlow<Map<String, Float>>(emptyMap())
    }
    val downloadProgress by progressFlow.collectAsStateWithLifecycle()
    // Saved music videos live in the download manager's own list, read a moment after start so
    // opening the app stays quick.
    var videosFlow by remember { mutableStateOf<StateFlow<Map<String, DownloadedVideo>>?>(null) }
    LaunchedEffect(Unit) {
        delay(VIDEO_DOWNLOADS_DELAY_MS)
        videosFlow = container.downloads.videos
    }
    val savedVideos by (videosFlow ?: NO_VIDEOS).collectAsStateWithLifecycle()
    val downloadsView = remember(downloadStates, downloadProgress, savedVideos) { DownloadsView(downloadStates, downloadProgress, savedVideos) }
    // Download progress shows in a notification; Android 13+ asks once, the first time.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val playback by playerViewModel.state.collectAsStateWithLifecycle()
    /** Puts the player back over a page Back returned to, if there is still something playing. */
    fun coverPage(overlay: Overlay) {
        if (overlay == Overlay.None || playerViewModel.state.value.current == null) return
        playerSheet.expand()
        showComments = overlay == Overlay.Comments
    }
    DisposableEffect(navController) {
        var shown = navController.currentBackStackEntry?.id
        val listener = NavController.OnDestinationChangedListener { controller, _, _ ->
            val left = shown
            val now = controller.currentBackStackEntry?.id
            shown = now
            if (left != null && now != null) coverPage(trail.leftPage(left, now))
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val messageArea = rememberMessageArea()
    val context = LocalContext.current
    val appInfo = remember(appInfoVersionName, appInfoVersionCode) {
        AppInfo(versionName = appInfoVersionName, versionCode = appInfoVersionCode)
    }
    val pageOpenings = remember { PageOpenings() }
    val actions = remember(navController) {
        AppMusicActions(
            context = context.applicationContext,
            container = container,
            navController = navController,
            scope = scope,
            snackbar = snackbar,
            openPage = ::openPage,
            openTab = { tab ->
                selectTab(
                    when (tab) {
                        AppMusicActions.Tab.Search -> TopLevel.Search
                        AppMusicActions.Tab.Library -> TopLevel.Library
                        AppMusicActions.Tab.Home -> TopLevel.Home
                    },
                )
            },
            requestNotifications = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
            },
            pageOpenings = pageOpenings,
        )
    }
    val settingsExtras = remember {
        SettingsExtras(
            downloadBytes = container.downloadRepository.bytesUsed(),
            // Read when Settings asks, so the download manager doesn't start just for this.
            videoBytes = flow { emitAll(container.downloads.videos.map { videos -> videos.values.sumOf { it.bytes } }) },
            openDownloads = { actions.openDownloads() },
            backup = container.backupManager,
            account = container.accountActions,
            updates = container.updateManager,
            nameNotInterested = container::nameNotInterested,
        )
    }
    val browseDeps = remember {
        BrowseDependencies(
            youTube = container.youTubeMusic,
            library = container.libraryRepository,
            downloads = container.downloadRepository,
            offlinePages = container.offlinePages,
            downloadLimitMb = container.downloadLimitMb,
            historyPaused = container.historyPaused,
            setHistoryPaused = { paused -> container.appScope.launch { container.settingsRepository.setHistoryPaused(paused) } },
        )
    }
    // Pages come in from the end edge, so the direction flips for right-to-left languages.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pageShiftPx = with(LocalDensity.current) { FrequencyMotion.PageShift.roundToPx() } * (if (rtl) -1 else 1)
    val pageTransitions = remember(pageOpenings, pageShiftPx) { PageTransitions(pageOpenings, pageShiftPx) }
    val openAccount = { showAccountMenu = true }
    // Both remembered: the NavHost builds its pages again when something it is given changes.
    val findMusic: () -> Unit = remember(navController) { { selectTab(TopLevel.Search) } }
    // Part of each tab's page, so the page's own Back (closing recent searches) comes first.
    val tabBack: @Composable () -> Unit = remember(navController) {
        {
            BackHandler(enabled = trail.hasEarlierTab && !playerSheet.isExpanded && tourStep == null) {
                trail.previousTab()?.let { (tab, overlay) ->
                    lastTab = tab
                    navController.navigateToTab(tab)
                    coverPage(overlay)
                }
            }
        }
    }

    // The daily update check found a new version: a banner with Update.
    val updateReady = stringResource(R.string.update_banner, "%s")
    val updateAction = stringResource(R.string.update_banner_action)
    LaunchedEffect(Unit) {
        container.updateManager.announcements.collect { update ->
            container.updateManager.announced()
            val result = snackbar.showSnackbar(
                message = updateReady.replace("%s", update.versionName),
                actionLabel = updateAction,
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) container.updateManager.download()
        }
    }

    // The app closed unexpectedly last time: offer to share what went wrong.
    val crashMessage = stringResource(R.string.crash_banner)
    val crashAction = stringResource(R.string.crash_banner_action)
    LaunchedEffect(Unit) {
        val report = withContext(Dispatchers.IO) { CrashReports.takePending(context) } ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = crashMessage,
            actionLabel = crashAction,
            withDismissAction = true,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) CrashReports.share(context, report)
    }

    val storedAccount by container.accountStore.account.collectAsStateWithLifecycle()
    val accountExpired by container.syncManager.expired.collectAsStateWithLifecycle()
    val lastListen by container.syncManager.lastListen.collectAsStateWithLifecycle()
    val youTubeChannels by container.channels.collectAsStateWithLifecycle()
    val account = storedAccount?.let { stored ->
        AccountSummary(
            stored.name,
            stored.handle,
            stored.photoUrl,
            expired = accountExpired,
            lastListen = lastListen,
            channels = youTubeChannels.mapNotNull { channel ->
                val key = channel.key ?: return@mapNotNull null
                ChannelChoice(key, channel.name, channel.handle, channel.photoUrl, current = stored.isUsing(channel))
            },
        )
    }
    // Signing in or out changes what comments offer (like, reply, delete), so they reload.
    val signedInCookie = storedAccount?.cookie
    var commentsAccount by remember { mutableStateOf(signedInCookie) }
    LaunchedEffect(signedInCookie) {
        if (signedInCookie != commentsAccount) {
            commentsAccount = signedInCookie
            commentsViewModel.reloadIfLoaded()
        }
    }
    // The aura: a slow glow in the cover's colours around the dock, and around the playing song's
    // cover and the collection it was started from, wherever they appear, while music plays.
    val auraColors = rememberAuraColors(
        if (settings.glowWhilePlaying) resizeThumbnail(playback.current?.thumbnailUrl, 120) else null,
    )
    // Cover colour style: the app's accent follows the playing song's cover.
    val coverAccentSeed = if (settings.colorStyle == ColorStyle.Cover) {
        rememberCoverAccentSeed(resizeThumbnail(playback.current?.thumbnailUrl, 120))
    } else {
        null
    }
    val playingSource by playerViewModel.source.collectAsStateWithLifecycle()
    val nowPlayingGlow = remember(playback.current?.id, playingSource, playback.isPlaying, auraColors) {
        NowPlayingGlow(playback.current?.id, playingSource, playback.isPlaying, auraColors)
    }
    CompositionLocalProvider(
        LocalMusicActions provides actions,
        LocalDownloads provides downloadsView,
        LocalNotInterested provides settings.notInterested,
        LocalNowPlayingGlow provides nowPlayingGlow,
        LocalAccountPhoto provides account?.photoUrl,
        LocalPageOpenings provides pageOpenings,
        LocalTourAnchors provides tourAnchors.takeIf { tourStep != null },
    ) {
        CoverAccent(coverAccentSeed) {
            Box(
                // During the tour, screen readers read only its card.
                (if (tourStep != null) Modifier.clearAndSetSemantics { } else Modifier)
                    .fillMaxSize()
                    .dismissMessageOnTapElsewhere(snackbar, messageArea)
                    .background(FrequencyTheme.colors.background),
            ) {
                val dockShown = currentTab != null || destination.isBrowsePage() || destination.isSettingsPage()
                // Held sideways, the tabs stand beside the page and only the mini player is over it.
                val sideways = isSideways()
                val beside = if (sideways && dockShown) FrequencyDimens.SideBarWidth else 0.dp
                val clearance = clearanceAboveDock(playback.current != null, sideways) +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                CompositionLocalProvider(LocalDockClearance provides clearance) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        // Clear of a camera cutout, and of a navigation bar that is at the side.
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(start = beside),
                        enterTransition = { pageTransitions.enter(this) },
                        exitTransition = { pageTransitions.exit(this) },
                        popEnterTransition = { pageTransitions.popEnter(this) },
                        popExitTransition = { pageTransitions.popExit(this) },
                    ) {
                        homeScreen(
                            youTube = container.youTubeMusic,
                            library = container.libraryRepository,
                            notInterested = { container.settings.value.notInterested },
                            onOpenAccount = openAccount,
                            onFindMusic = findMusic,
                            tabBack = tabBack,
                        )
                        searchScreen(
                            history = container.searchHistoryRepository,
                            youTube = container.youTubeMusic,
                            hideVideoOnly = { container.settings.value.hideVideoOnlyResults },
                            onOpenAccount = openAccount,
                            tabBack = tabBack,
                        )
                        libraryScreen(
                            library = container.libraryRepository,
                            sync = container.syncManager,
                            onOpenAccount = openAccount,
                            onFindMusic = findMusic,
                            tabBack = tabBack,
                        )
                        browseGraph(
                            deps = browseDeps,
                            onBack = { navController.popBackStack() },
                            onFindMusic = findMusic,
                        )
                        settingsGraph(
                            navController = navController,
                            settingsRepository = container.settingsRepository,
                            library = container.libraryRepository,
                            appInfo = appInfo,
                            extras = settingsExtras,
                            onTakeTour = { showTourStep(TourStep.Welcome) },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = dockShown,
                    enter = fadeIn(FrequencyMotion.enter()) + slideInVertically(FrequencyMotion.enter()) { if (sideways) 0 else it },
                    exit = fadeOut(FrequencyMotion.exit(FrequencyMotion.SHORT)) +
                        slideOutVertically(FrequencyMotion.exit(FrequencyMotion.SHORT)) { if (sideways) 0 else it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Dock(
                        tabs = listOf(
                            DockTab(stringResource(R.string.tab_home), Icons.Outlined.Home, Icons.Filled.Home, TourAnchor.Home),
                            DockTab(stringResource(R.string.tab_search), Icons.Outlined.Search, Icons.Filled.Search, TourAnchor.Search),
                            DockTab(stringResource(R.string.tab_library), Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic, TourAnchor.Library),
                        ),
                        selectedIndex = (currentTab ?: lastTab).ordinal,
                        onSelect = { index -> selectTab(TopLevel.entries[index]) },
                        // The mini player only appears once something has played.
                        miniPlayer = if (playback.current != null) {
                            { MiniPlayer(viewModel = playerViewModel, sheet = playerSheet, modifier = tourAnchor(TourAnchor.MiniPlayer)) }
                        } else {
                            null
                        },
                        aura = auraColors,
                        auraActive = settings.glowWhilePlaying && playback.isPlaying && playback.current != null,
                        // The mini player's card becomes the full player's.
                        cardModifier = playerSheet.cardPlace(),
                        expansion = { playerSheet.fraction },
                    )
                }

                PlayerOverlay(
                    viewModel = playerViewModel,
                    sheet = playerSheet,
                    comments = commentsViewModel,
                    lyrics = lyricsViewModel,
                    tintFromCover = settings.tintPlayerFromCover,
                    showCommentDots = settings.commentDotsOnSeekBar,
                    onOpenUpNext = { showUpNext = true },
                    onOpenComments = { showComments = true },
                    onOpenSleepTimer = { showSleepTimer = true },
                    onOpenEqualizer = { showEqualizer = true },
                    onTryAnotherMethod = { openPage { navController.navigate(StreamingMethodRoute) } },
                    covered = showUpNext || showComments || showSleepTimer || showEqualizer || actions.options != null,
                    videoOptions = VideoOptions(
                        captions = settings.videoCaptions,
                        quality = settings.videoQuality,
                        onCaptionsChange = { on -> container.appScope.launch { container.settingsRepository.update { it.copy(videoCaptions = on) } } },
                        onQualityChange = { lines -> container.appScope.launch { container.settingsRepository.update { it.copy(videoQuality = lines) } } },
                        gesturesLocked = settings.videoGesturesLocked,
                        onGesturesLockedChange = { on -> container.appScope.launch { container.settingsRepository.update { it.copy(videoGesturesLocked = on) } } },
                        holdSpeed = settings.videoHoldSpeed,
                        pictureInPicture = settings.videoPictureInPicture,
                        onHoldSpeedChange = { speed -> container.appScope.launch { container.settingsRepository.update { it.copy(videoHoldSpeed = speed) } } },
                    ),
                )

                FrequencySnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .navigationBarsPadding()
                        .padding(
                            bottom = clearanceAboveDock(playback.current != null && !playerSheet.isExpanded, sideways),
                            start = 16.dp + beside,
                            end = 16.dp,
                        ),
                    area = messageArea,
                )
            }

            // Over the whole app, dock and all.
            AppTour(
                step = tourStep,
                anchors = tourAnchors,
                onStep = ::showTourStep,
                onFinish = {
                    tourStep = null
                    container.appScope.launch { container.settingsRepository.setHasFinishedWelcome(true) }
                },
            )

            if (showUpNext) {
                UpNextSheet(
                    viewModel = playerViewModel,
                    autoplay = settings.autoplay,
                    onAutoplayChange = { enabled -> scope.launch { container.settingsRepository.setAutoplay(enabled) } },
                    loadAutoplayPreview = { id -> container.youTubeMusic.radio(id).items.without(container.settings.value.notInterested) },
                    onDismiss = { showUpNext = false },
                )
            }

            if (showComments) {
                val remote by container.remoteConfig.config.collectAsStateWithLifecycle()
                val posting = when {
                    storedAccount == null || accountExpired -> CommentPosting.SignedOut
                    !remote.features.postComments -> CommentPosting.Paused
                    else -> CommentPosting.SignedIn(storedAccount?.let { it.handle ?: it.name })
                }
                CommentsSheet(
                    viewModel = commentsViewModel,
                    playerViewModel = playerViewModel,
                    posting = posting,
                    onSignIn = { openPage { navController.navigate(SignInRoute) } },
                    onDismiss = { showComments = false },
                )
            }

            if (showSleepTimer) {
                SleepTimerSheet(viewModel = playerViewModel, onDismiss = { showSleepTimer = false })
            }

            if (showEqualizer) {
                val phoneEqualizer = remember { hasPhoneEqualizer(context) }
                EqualizerSheet(
                    viewModel = playerViewModel,
                    settings = settings,
                    onUpdate = { transform -> container.appScope.launch { container.settingsRepository.update(transform) } },
                    onOpenPhoneEqualizer = if (phoneEqualizer) {
                        { openPhoneEqualizer(context, playback.audioSessionId) }
                    } else {
                        null
                    },
                    onDismiss = { showEqualizer = false },
                )
            }

            if (showAccountMenu) {
                AccountMenuSheet(
                    account = account,
                    onSignIn = {
                        showAccountMenu = false
                        navController.navigate(SignInRoute)
                    },
                    onSignOut = {
                        showAccountMenu = false
                        scope.launch { container.accountActions.signOut() }
                    },
                    onSwitchChannel = { key -> container.accountActions.switchChannel(key) },
                    themeMode = settings.themeMode,
                    onThemeModeChange = { mode -> scope.launch { container.settingsRepository.setThemeMode(mode) } },
                    onOpenSettings = {
                        showAccountMenu = false
                        navController.navigate(SettingsRoute)
                    },
                    onOpenHistory = {
                        showAccountMenu = false
                        actions.openHistory()
                    },
                    onOpenDownloads = {
                        showAccountMenu = false
                        actions.openDownloads()
                    },
                    onDismiss = { showAccountMenu = false },
                )
            }

            actions.options?.let { request ->
                val song = request.song
                // Songs from some lists don't carry their album; look it up so "Go to album" can show.
                var albumId by remember(song.id) { mutableStateOf(song.album?.id) }
                LaunchedEffect(song.id) {
                    if (albumId == null) {
                        // A music video has no album itself; its linked studio song version does.
                        albumId = runCatching {
                            val ytm = container.youTubeMusic
                            val playId = song.songVersionId ?: ytm.songVersionOf(song.id)
                            val items = ytm.next(playId).items
                            (items.firstOrNull { it.id == playId } ?: items.firstOrNull())?.album?.id
                        }.getOrNull()
                    }
                }
                val removedFromLikedText = stringResource(R.string.options_removed_from_liked)
                val liked by container.libraryRepository.isLiked(song.id).collectAsStateWithLifecycle(initialValue = false)
                val downloadState = downloadStates[song.id]
                SongOptionsSheet(
                    song = song,
                    liked = liked,
                    downloadState = downloadState,
                    extras = request.extras,
                    handlers = SongOptionHandlers(
                        addToPlaylist = { actions.addToPlaylist(listOf(song)) },
                        // The sheet offers the song or its music video, and removing either.
                        download = { actions.chooseDownload(listOf(song)) },
                        share = { actions.share(song.title, ShareLinks.song(song.id)) },
                        playNext = { actions.playNext(song) },
                        addToQueue = { actions.addToQueue(song) },
                        toggleLike = {
                            val unliking = liked
                            scope.launch { container.libraryRepository.setLiked(song, !unliking) }
                            if (unliking) {
                                actions.showMessage(removedFromLikedText) {
                                    container.appScope.launch { container.libraryRepository.setLiked(song, true) }
                                }
                            }
                        },
                        startRadio = { actions.startRadio(song) },
                        goToAlbum = albumId?.let { id -> { actions.openAlbum(id) } },
                        goToArtist = song.artists.withPages().takeIf { it.isNotEmpty() }?.let { artists -> { actions.chooseArtist(artists) } },
                        notInterested = { actions.markNotInterested(SongItem(song)) },
                        suggestAgain = { actions.suggestAgain(SongItem(song)) }.takeIf { SongItem(song) in settings.notInterested },
                        details = { actions.showSongDetails(song) },
                    ),
                    fromPlayer = request.fromPlayer,
                    videoSaved = downloadsView.videoFor(song.id)?.state == DownloadState.Done,
                    onDismiss = { actions.options = null },
                )
            }

            actions.itemOptions?.let { item ->
                ItemOptionsHost(item, item in settings.notInterested, actions, container)
            }

            actions.artistChoice?.let { artists ->
                ArtistChoiceSheet(
                    artists = artists,
                    onPick = { id ->
                        actions.artistChoice = null
                        actions.openArtist(id)
                    },
                    onDismiss = { actions.artistChoice = null },
                )
            }

            actions.songInfo?.let { song ->
                val stream = playback.stream?.takeIf { playback.current?.id == song.id }
                SongInfoSheet(
                    song = song,
                    audio = stream?.let { stringResource(R.string.song_info_audio_value, it.codec, it.kbps) },
                    onDismiss = { actions.songInfo = null },
                    facts = { container.youTubeMusic.songFacts(it.id, creditsId = it.songVersionId) },
                )
            }

            actions.downloadChoice?.let { songs ->
                DownloadSheet(
                    songs = songs,
                    container = container,
                    actions = actions,
                    downloads = downloadsView,
                    onDismiss = { actions.downloadChoice = null },
                )
            }

            actions.addingToPlaylist?.let { songs ->
                val playlists by container.libraryRepository.playlists().collectAsStateWithLifecycle(initialValue = emptyList())
                val addedTemplate = stringResource(R.string.playlist_added, "%s")
                val alreadyTemplate = stringResource(R.string.playlist_already, "%s")
                AddToPlaylistSheet(
                    playlists = playlists,
                    onPick = { playlist ->
                        actions.addingToPlaylist = null
                        scope.launch {
                            val added = container.libraryRepository.addToPlaylist(playlist.id, songs)
                            actions.showMessage((if (added > 0) addedTemplate else alreadyTemplate).replace("%s", playlist.title))
                        }
                    },
                    onCreate = { name ->
                        actions.addingToPlaylist = null
                        scope.launch {
                            container.libraryRepository.createPlaylist(name, songs)
                            actions.showMessage(addedTemplate.replace("%s", name))
                        }
                    },
                    onDismiss = { actions.addingToPlaylist = null },
                )
            }
    
        }
}
}

/** The room the dock takes at the bottom. Held [sideways], that is only the mini player, when it shows. */
private fun clearanceAboveDock(withMiniPlayer: Boolean, sideways: Boolean) =
    (if (sideways) FrequencyDimens.MiniPlayerGap else FrequencyDimens.DockClearance) +
        (if (withMiniPlayer) FrequencyDimens.MiniPlayerHeight else 0.dp)

internal fun NavDestination.isAnyTab(): Boolean = TopLevel.entries.any { isTab(it) }

private fun NavDestination?.isTab(tab: TopLevel): Boolean =
    this?.hierarchy?.any(tab.matches) == true

/** Album, artist, playlist, mood and history pages keep the dock, so the mini player stays in reach. */
private fun NavDestination?.isBrowsePage(): Boolean {
    val route = this?.route ?: return false
    return route.startsWith("com.daveans.frequency.feature.browse.")
}

/**
 * Settings pages keep the dock and mini player too, so music stays in reach while changing a
 * setting (David's report, 13 December 2026). Sign-in is left out: it is a full-screen web page.
 */
private fun NavDestination?.isSettingsPage(): Boolean {
    val route = this?.route ?: return false
    return route.startsWith("com.daveans.frequency.feature.settings.") && !route.contains("SignInRoute")
}

private fun NavHostController.navigateToTab(tab: TopLevel) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private const val VIDEO_DOWNLOADS_DELAY_MS = 1_500L

private val NO_VIDEOS: StateFlow<Map<String, DownloadedVideo>> = MutableStateFlow(emptyMap())

/** The options sheet for a long-pressed album, playlist or artist, wired to the app's actions. */
@Composable
private fun ItemOptionsHost(item: BrowseItem, notInterested: Boolean, actions: AppMusicActions, container: AppContainer) {
    val library = container.libraryRepository
    val savedFlow = remember(item) {
        when (item) {
            is AlbumItem -> library.isAlbumSaved(item.id)
            is ArtistItem -> library.isArtistSaved(item.id)
            is PlaylistItem -> library.isPlaylistSaved(item.id)
            is SongItem -> flowOf(false)
        }
    }
    val saved by savedFlow.collectAsStateWithLifecycle(initialValue = false)
    val savedText = stringResource(R.string.item_options_saved)
    val removedText = stringResource(R.string.item_options_removed)
    // Liked songs and playlists made on this phone are already the library's own.
    val own = item is PlaylistItem && (item.id == PlaylistRoute.LIKED || LibraryRepository.isLocalPlaylist(item.id))
    val source = when (item) {
        is AlbumItem -> QueueSource(item.title, QueueSource.Kind.Album, item.id)
        is PlaylistItem -> if (item.id == PlaylistRoute.LIKED) {
            QueueSource(item.title, QueueSource.Kind.LikedSongs)
        } else {
            QueueSource(item.title, QueueSource.Kind.Playlist, item.id)
        }
        else -> null
    }
    val songs = item is AlbumItem || item is PlaylistItem
    fun withSongs(block: (List<Song>) -> Unit): (() -> Unit)? = if (songs) { { actions.withSongs(item, block) } } else null
    ItemOptionsSheet(
        item = item,
        saved = saved,
        handlers = ItemOptionHandlers(
            play = withSongs { actions.play(it, 0, source) },
            shuffle = withSongs { actions.play(it, 0, source, shuffle = true) }
                ?: { actions.playArtist(item.id, radio = false) },
            startRadio = if (item is ArtistItem) { { actions.playArtist(item.id, radio = true) } } else null,
            playNext = withSongs(actions::playNextAll),
            addToQueue = withSongs(actions::addAllToQueue),
            addToPlaylist = withSongs { actions.addToPlaylist(it) },
            download = withSongs { actions.chooseDownload(it) },
            share = when {
                own -> null
                item is AlbumItem -> { { actions.share(item.title, ShareLinks.album(item.id)) } }
                item is ArtistItem -> { { actions.share(item.title, ShareLinks.artist(item.id)) } }
                else -> { { actions.share(item.title, ShareLinks.playlist(item.id)) } }
            },
            toggleSaved = if (own) {
                null
            } else {
                {
                    val save = !saved
                    container.appScope.launch {
                        when (item) {
                            is AlbumItem -> library.setAlbumSaved(item.album, save)
                            is ArtistItem -> library.setArtistSaved(item.artist, save)
                            is PlaylistItem -> library.setPlaylistSaved(item.playlist, item.author, save)
                            is SongItem -> Unit
                        }
                    }
                    actions.showMessage(if (save) savedText else removedText)
                }
            },
            goToArtist = (item as? AlbumItem)?.album?.artists?.withPages()?.takeIf { it.isNotEmpty() }?.let { artists -> { actions.chooseArtist(artists) } },
            open = { actions.open(item) }.takeUnless { actions.itemOptionsFromPage },
            notInterested = { actions.markNotInterested(item) }.takeIf { item is AlbumItem || item is ArtistItem },
            suggestAgain = { actions.suggestAgain(item) }.takeIf { notInterested },
        ),
        onDismiss = { actions.itemOptions = null },
    )
}
