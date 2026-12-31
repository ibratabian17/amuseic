package com.amuseic.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.ui.components.FloatingMiniPlayer
import com.amuseic.app.ui.components.FloatingNavBar
import com.amuseic.app.ui.components.TopMobileHeader
import com.amuseic.app.ui.player.NowPlayingSheet
import com.amuseic.app.ui.screens.CatalogTabScreen
import com.amuseic.app.ui.screens.LibraryScreen
import com.amuseic.app.ui.screens.SearchScreen

@Composable
fun AmuseicApp(viewModel: AmuseicViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissStatusMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 152.dp),
            )
        },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = state.currentRoute,
                label = "routeContent",
                modifier = Modifier.fillMaxSize(),
            ) { route ->
                when {
                    route == "/library" -> LibraryScreen(
                        page = state.activePage,
                        onCategoryClick = viewModel::navigateTo,
                        onNewPlaylistClick = { viewModel.notifyMessage("Sign in to create playlists") },
                        onItemClick = { item ->
                            if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
                        },
                    )

                    state.currentTab == NavTab.Search && route == "/search" -> SearchScreen(
                        query = state.searchQuery,
                        scope = state.searchScope,
                        page = state.activePage,
                        loading = state.isCurrentRouteLoading,
                        error = state.currentRouteError,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSubmit = { viewModel.submitSearch() },
                        onScopeChange = viewModel::setSearchScope,
                        onRetry = viewModel::refreshCurrentRoute,
                        onItemClick = { item ->
                            if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
                        },
                        onTrackClick = viewModel::playTrack,
                    )

                    else -> CatalogTabScreen(
                        fallbackTitle = state.currentTab.label,
                        page = state.activePage,
                        loading = state.isCurrentRouteLoading,
                        error = state.currentRouteError,
                        showSignInCard = route == "/home" && !state.isAuthenticated,
                        onRetry = viewModel::refreshCurrentRoute,
                        onSignInClick = { viewModel.notifyMessage("Apple Music sign-in not wired on Android yet") },
                        onItemClick = { item ->
                            if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
                        },
                        onTrackClick = viewModel::playTrack,
                    )
                }
            }

            TopMobileHeader(
                canGoBack = state.canGoBack,
                onBackClick = viewModel::goBack,
                onMoreClick = viewModel::requestLibrarySync,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val nowPlaying = state.nowPlaying
                if (nowPlaying != null) {
                    FloatingMiniPlayer(
                        nowPlaying = nowPlaying,
                        onExpand = { viewModel.setPlayerExpanded(true) },
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::nextTrack,
                        onPrevious = viewModel::previousTrack,
                    )
                }
                FloatingNavBar(
                    currentTab = state.currentTab,
                    onTabSelected = viewModel::selectTab,
                )
            }

            val nowPlaying = state.nowPlaying
            AnimatedVisibility(
                visible = nowPlaying?.isExpanded == true,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                if (nowPlaying != null) {
                    NowPlayingSheet(
                        nowPlaying = nowPlaying,
                        queue = state.queue,
                        onCollapse = { viewModel.setPlayerExpanded(false) },
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::nextTrack,
                        onPrevious = viewModel::previousTrack,
                        onSeek = viewModel::seekToFraction,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeat,
                        onSelectMode = viewModel::setPlayerSheetMode,
                        onPlayTrack = { track -> viewModel.playTrack(track, state.queue) },
                    )
                }
            }
        }
    }
}
