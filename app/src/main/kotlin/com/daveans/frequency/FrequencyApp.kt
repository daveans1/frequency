package com.daveans.frequency

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.daveans.frequency.core.design.component.Dock
import com.daveans.frequency.core.design.component.DockTab
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyMotion
import com.daveans.frequency.core.design.theme.LocalDockClearance
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.UserSettings
import com.daveans.frequency.feature.home.HomeRoute
import com.daveans.frequency.feature.home.homeScreen
import com.daveans.frequency.feature.library.LibraryRoute
import com.daveans.frequency.feature.library.libraryScreen
import com.daveans.frequency.feature.search.SearchRoute
import com.daveans.frequency.feature.search.searchScreen
import com.daveans.frequency.feature.settings.AccountMenuSheet
import com.daveans.frequency.feature.settings.AppInfo
import com.daveans.frequency.feature.settings.PlaybackRoute
import com.daveans.frequency.feature.settings.SettingsRoute
import com.daveans.frequency.feature.player.MiniPlayer
import com.daveans.frequency.feature.player.PlayerOverlay
import com.daveans.frequency.feature.player.PlayerViewModel
import com.daveans.frequency.feature.player.UpNextSheet
import com.daveans.frequency.feature.player.rememberPlayerSheetState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daveans.frequency.feature.settings.settingsGraph
import kotlinx.coroutines.launch

private enum class TopLevel(val route: Any, val matches: (NavDestination) -> Boolean) {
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
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val currentTab = TopLevel.entries.firstOrNull { destination.isTab(it) }
    var showAccountMenu by rememberSaveable { mutableStateOf(false) }
    var showUpNext by rememberSaveable { mutableStateOf(false) }
    val playerViewModel = viewModel { PlayerViewModel(container.playerConnection, container.libraryRepository) }
    val playback by playerViewModel.state.collectAsStateWithLifecycle()
    val playerSheet = rememberPlayerSheetState()
    val scope = rememberCoroutineScope()
    val appInfo = remember(appInfoVersionName, appInfoVersionCode) {
        AppInfo(versionName = appInfoVersionName, versionCode = appInfoVersionCode)
    }
    // Pages come in from the end edge, so the direction flips for right-to-left languages.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pageShiftPx = with(LocalDensity.current) { FrequencyMotion.PageShift.roundToPx() } * (if (rtl) -1 else 1)
    val openAccount = { showAccountMenu = true }
    val findMusic = { navController.navigateToTab(TopLevel.Search) }

    Box(
        Modifier
            .fillMaxSize()
            .background(FrequencyTheme.colors.background),
    ) {
        val clearance = FrequencyDimens.DockClearance +
            (if (playback.current != null) FrequencyDimens.MiniPlayerHeight else 0.dp) +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        CompositionLocalProvider(LocalDockClearance provides clearance) {
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize(),
                // Tabs crossfade; pages slide a short way from the end edge while fading.
                enterTransition = {
                    if (initialState.destination.isAnyTab() && targetState.destination.isAnyTab()) {
                        fadeIn(FrequencyMotion.short())
                    } else {
                        fadeIn(FrequencyMotion.enter()) + slideInHorizontally(FrequencyMotion.enter()) { pageShiftPx }
                    }
                },
                exitTransition = {
                    if (initialState.destination.isAnyTab() && targetState.destination.isAnyTab()) {
                        fadeOut(FrequencyMotion.short())
                    } else {
                        fadeOut(FrequencyMotion.exit(FrequencyMotion.SHORT))
                    }
                },
                popEnterTransition = { fadeIn(FrequencyMotion.enter()) },
                popExitTransition = {
                    fadeOut(FrequencyMotion.exit()) + slideOutHorizontally(FrequencyMotion.exit()) { pageShiftPx }
                },
            ) {
                homeScreen(onOpenAccount = openAccount, onFindMusic = findMusic)
                searchScreen(
                    history = container.searchHistoryRepository,
                    youTube = container.youTubeMusic,
                    hideVideoOnly = { container.settings.value.hideVideoOnlyResults },
                    onPlay = { songs, index -> container.playerConnection.play(songs, index) },
                    onOpenAccount = openAccount,
                )
                libraryScreen(
                    library = container.libraryRepository,
                    onOpenAccount = openAccount,
                    onFindMusic = findMusic,
                )
                settingsGraph(
                    navController = navController,
                    settingsRepository = container.settingsRepository,
                    appInfo = appInfo,
                )
            }
        }

        AnimatedVisibility(
            visible = currentTab != null,
            enter = fadeIn(FrequencyMotion.enter()) + slideInVertically(FrequencyMotion.enter()) { it / 2 },
            exit = fadeOut(FrequencyMotion.exit(FrequencyMotion.SHORT)) +
                slideOutVertically(FrequencyMotion.exit(FrequencyMotion.SHORT)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        ) {
            Dock(
                tabs = listOf(
                    DockTab(stringResource(R.string.tab_home), Icons.Outlined.Home, Icons.Filled.Home),
                    DockTab(stringResource(R.string.tab_search), Icons.Outlined.Search, Icons.Filled.Search),
                    DockTab(stringResource(R.string.tab_library), Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
                ),
                selectedIndex = currentTab?.ordinal ?: 0,
                onSelect = { index -> navController.navigateToTab(TopLevel.entries[index]) },
                // The mini player only appears once something has played.
                miniPlayer = if (playback.current != null) {
                    { MiniPlayer(viewModel = playerViewModel, sheet = playerSheet) }
                } else {
                    null
                },
            )
        }

        PlayerOverlay(
            viewModel = playerViewModel,
            sheet = playerSheet,
            tintFromCover = settings.tintPlayerFromCover,
            onOpenUpNext = { showUpNext = true },
            onTryAnotherMethod = {
                playerSheet.collapse()
                navController.navigate(PlaybackRoute)
            },
        )
    }

    if (showUpNext) {
        UpNextSheet(viewModel = playerViewModel, onDismiss = { showUpNext = false })
    }

    if (showAccountMenu) {
        AccountMenuSheet(
            themeMode = settings.themeMode,
            onThemeModeChange = { mode -> scope.launch { container.settingsRepository.setThemeMode(mode) } },
            onOpenSettings = {
                showAccountMenu = false
                navController.navigate(SettingsRoute)
            },
            onDismiss = { showAccountMenu = false },
        )
    }
}

private fun NavDestination.isAnyTab(): Boolean = TopLevel.entries.any { isTab(it) }

private fun NavDestination?.isTab(tab: TopLevel): Boolean =
    this?.hierarchy?.any(tab.matches) == true

private fun NavHostController.navigateToTab(tab: TopLevel) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
