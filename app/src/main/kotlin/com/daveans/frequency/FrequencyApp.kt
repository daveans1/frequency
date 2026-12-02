package com.daveans.frequency

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import com.daveans.frequency.feature.settings.SettingsRoute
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
    val scope = rememberCoroutineScope()
    val appInfo = remember(appInfoVersionName, appInfoVersionCode) {
        AppInfo(versionName = appInfoVersionName, versionCode = appInfoVersionCode)
    }
    val openAccount = { showAccountMenu = true }
    val findMusic = { navController.navigateToTab(TopLevel.Search) }

    Box(
        Modifier
            .fillMaxSize()
            .background(FrequencyTheme.colors.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.fillMaxSize(),
        ) {
            homeScreen(onOpenAccount = openAccount, onFindMusic = findMusic)
            searchScreen(history = container.searchHistoryRepository, onOpenAccount = openAccount)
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

        AnimatedVisibility(
            visible = currentTab != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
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
                // The mini player joins the dock in phase 1, once something has played.
                miniPlayer = null,
            )
        }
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

private fun NavDestination?.isTab(tab: TopLevel): Boolean =
    this?.hierarchy?.any(tab.matches) == true

private fun NavHostController.navigateToTab(tab: TopLevel) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
