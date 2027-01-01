package com.amuseic.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.bridge.isDetailRoute
import com.amuseic.app.ui.components.AdaptiveNavigationRail
import com.amuseic.app.ui.components.FloatingMiniPlayer
import com.amuseic.app.ui.components.FloatingNavBar
import com.amuseic.app.ui.components.MoreSheet
import com.amuseic.app.ui.components.NewPlaylistDialog
import com.amuseic.app.ui.components.PlaylistPickerSheet
import com.amuseic.app.ui.components.SignInSheet
import com.amuseic.app.ui.components.TopMobileHeader
import com.amuseic.app.ui.components.TrackActionSheet
import com.amuseic.app.ui.player.NowPlayingSheet
import com.amuseic.app.ui.screens.CatalogTabScreen
import com.amuseic.app.ui.screens.DetailScreen
import com.amuseic.app.ui.screens.EqPatch
import com.amuseic.app.ui.screens.EqualizerScreen
import com.amuseic.app.ui.screens.LibraryScreen
import com.amuseic.app.ui.screens.SearchScreen
import com.amuseic.app.ui.screens.SettingsScreen
import com.amuseic.app.ui.theme.AmuseicColorMath
import com.amuseic.app.ui.theme.LocalAmuseicColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

@Composable
fun AmuseicApp(viewModel: AmuseicViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalAmuseicColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val saveableStateHolder = rememberSaveableStateHolder()
    val routeCollapseFractions = remember { mutableStateMapOf<String, Float>() }

    var routeBackProgress by remember { mutableFloatStateOf(0f) }
    var routeBackSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var playerBackProgress by remember { mutableFloatStateOf(0f) }

    val canExitSearch = state.currentTab == NavTab.Search &&
        state.currentRoute == "/search" &&
        (state.isSearchActive || state.activeSearchRoute != null || state.searchQuery.isNotBlank())

    // ModalBottomSheets and AlertDialogs handle predictive back natively via Material3 Dialog windows.
    PredictiveBackHandler(
        enabled = (state.canGoBack || canExitSearch) && state.nowPlaying?.isExpanded != true,
    ) { progress: Flow<BackEventCompat> ->
        try {
            progress.collect { backEvent ->
                routeBackProgress = backEvent.progress
                routeBackSwipeEdge = backEvent.swipeEdge
            }
            routeBackProgress = 0f
            if (state.canGoBack) {
                viewModel.goBack()
            } else if (canExitSearch) {
                viewModel.exitSearch()
            }
        } catch (_: CancellationException) {
            routeBackProgress = 0f
        }
    }

    PredictiveBackHandler(
        enabled = state.nowPlaying?.isExpanded == true,
    ) { progress: Flow<BackEventCompat> ->
        try {
            progress.collect { backEvent ->
                playerBackProgress = backEvent.progress
            }
            playerBackProgress = 0f
            viewModel.setPlayerExpanded(false)
        } catch (_: CancellationException) {
            playerBackProgress = 0f
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissStatusMessage()
    }

    val onDetail = isDetailRoute(state.currentRoute)
    val isCredits = state.currentRoute.substringBefore("?").startsWith("/credits/")
    val activeDetailBg = remember(
        onDetail,
        isCredits,
        state.activePage?.bgColor,
        state.activePage?.keyColor,
        state.settings.ambientPageTint,
        colors.isDark,
    ) {
        if (!onDetail || isCredits || !state.settings.ambientPageTint) {
            null
        } else {
            val raw = state.activePage?.bgColor.orEmpty().ifBlank { state.activePage?.keyColor.orEmpty() }
            AmuseicColorMath.adaptedPageBg(raw, colors.isDark)
        }
    }
    val hasAmbientBg = activeDetailBg != null
    val isDarkAmbient = remember(activeDetailBg, colors.isDark) {
        if (activeDetailBg != null) AmuseicColorMath.adaptedIsDark(activeDetailBg) else colors.isDark
    }
    val baseColorScheme = MaterialTheme.colorScheme
    val activeColorScheme = remember(activeDetailBg, state.activePage?.keyColor, isDarkAmbient, baseColorScheme) {
        if (activeDetailBg != null) {
            AmuseicColorMath.ambientColorScheme(
                pageBg = activeDetailBg,
                keyColorHex = state.activePage?.keyColor.orEmpty(),
                isDark = isDarkAmbient,
                baseScheme = baseColorScheme,
            )
        } else {
            baseColorScheme
        }
    }
    val headerCollapseFraction = routeCollapseFractions[state.currentRoute] ?: 0f
    val collapsedTitle = when (state.currentRoute.substringBefore("?").trimEnd('/')) {
        "/settings" -> "Settings"
        "/settings/equalizer" -> "Equalizer"
        "/settings/playback" -> "Audio & Playback"
        "/settings/lyrics" -> "Lyrics"
        "/settings/general" -> "General"
        "/settings/appearance" -> "Appearance"
        "/settings/integrations" -> "Integrations"
        "/settings/storage" -> "Downloads & Storage"
        "/library" -> "Library"
        "/search" -> "Search"
        else -> state.activePage?.title?.ifBlank { state.currentTab.label } ?: state.currentTab.label
    }

    MaterialTheme(colorScheme = activeColorScheme) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 136.dp),
            )
        },
    ) { _ ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavRail) {
                    AdaptiveNavigationRail(
                        currentTab = state.currentTab,
                        onTabSelected = viewModel::selectTab,
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            LaunchedEffect(state.isAuthenticated) {
                if (state.isAuthenticated) {
                    viewModel.loadPins()
                }
            }

            // SaveableStateHolder preserves scroll/screen state across transitions and lets predictive back peek previousRoute.
            val prevRoute = state.previousRoute
            val isPeekingPrevious = routeBackProgress > 0.001f && prevRoute != null && prevRoute != state.currentRoute

            if (isPeekingPrevious) {
                val peekRoute = prevRoute
                val parallaxPx = with(density) { 24.dp.toPx() }
                val edgeSign = if (routeBackSwipeEdge == BackEventCompat.EDGE_LEFT) -1f else 1f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = routeBackProgress.coerceIn(0f, 1f)
                            val s = 0.96f + 0.04f * p
                            scaleX = s
                            scaleY = s
                            translationX = edgeSign * parallaxPx * (1f - p)
                            alpha = 0.82f + 0.18f * p
                        },
                ) {
                    key(peekRoute) {
                        saveableStateHolder.SaveableStateProvider(key = peekRoute) {
                            RouteScreenContent(
                                route = peekRoute,
                                state = state,
                                viewModel = viewModel,
                                context = context,
                                onCollapseFractionChange = {},
                            )
                        }
                    }
                }
            }

            val topSlidePx = with(density) { 32.dp.toPx() }
            val topEdgeSign = if (routeBackSwipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = routeBackProgress.coerceIn(0f, 1f)
                        if (p > 0.001f) {
                            val s = 1f - 0.10f * p
                            scaleX = s
                            scaleY = s
                            translationX = topEdgeSign * topSlidePx * p
                            shape = RoundedCornerShape((28f * p).dp)
                            clip = true
                            shadowElevation = (16f * p).dp.toPx()
                        }
                    },
            ) {
                val activeRoute = state.currentRoute
                key(activeRoute) {
                    saveableStateHolder.SaveableStateProvider(key = activeRoute) {
                        RouteScreenContent(
                            route = activeRoute,
                            state = state,
                            viewModel = viewModel,
                            context = context,
                            onCollapseFractionChange = { frac ->
                                routeCollapseFractions[activeRoute] = frac
                            },
                        )
                    }
                }
            }

            val cleanActiveRoute = state.currentRoute.substringBefore("?").trimEnd('/')
            if (!canExitSearch && cleanActiveRoute != "/search") {
                TopMobileHeader(
                    canGoBack = state.canGoBack,
                    onBackClick = viewModel::goBack,
                    onMoreClick = {
                        if (onDetail) {
                            viewModel.setDetailMenuSheetVisible(true)
                        } else {
                            viewModel.setMoreSheetVisible(true)
                        }
                    },
                    onNewPlaylistClick = if (!state.canGoBack && cleanActiveRoute == "/library") {
                        {
                            if (state.isAuthenticated) {
                                viewModel.setNewPlaylistDialogVisible(true)
                            } else {
                                viewModel.setSignInSheetVisible(true)
                            }
                        }
                    } else {
                        null
                    },
                    isDetailRoute = onDetail,
                    userAvatarUrl = state.userAvatarUrl,
                    collapsedTitle = collapsedTitle,
                    collapseFraction = headerCollapseFraction,
                    hasAmbientBg = hasAmbientBg,
                    isDarkAmbient = isDarkAmbient,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(if (useNavRail) Modifier.navigationBarsPadding().padding(bottom = 12.dp) else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val nowPlaying = state.nowPlaying
                if (nowPlaying != null) {
                    FloatingMiniPlayer(
                        nowPlaying = nowPlaying,
                        positionMsFlow = viewModel.positionMs,
                        onExpand = { viewModel.setPlayerExpanded(true) },
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::nextTrack,
                        onPrevious = viewModel::previousTrack,
                        hasAmbientBg = hasAmbientBg,
                        isDarkAmbient = isDarkAmbient,
                    )
                }
                if (!useNavRail) {
                    FloatingNavBar(
                        currentTab = state.currentTab,
                        onTabSelected = viewModel::selectTab,
                        hasAmbientBg = hasAmbientBg,
                        isDarkAmbient = isDarkAmbient,
                    )
                }
            }
                }
            }

            val nowPlaying = state.nowPlaying
            AnimatedVisibility(
                visible = nowPlaying?.isExpanded == true,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                if (nowPlaying != null) {
                    val playerDropPx = with(density) { 84.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = playerBackProgress.coerceIn(0f, 1f)
                                if (p > 0.001f) {
                                    val s = 1f - 0.08f * p
                                    scaleX = s
                                    scaleY = s
                                    translationY = playerDropPx * p
                                    shape = RoundedCornerShape((28f * p).dp)
                                    clip = true
                                }
                            },
                    ) {
                        NowPlayingSheet(
                            nowPlaying = nowPlaying,
                            positionMsFlow = viewModel.positionMs,
                            queue = state.queue,
                            history = state.playbackHistory,
                            lyricsFontSize = state.settings.lyricsFontSize,
                            lyricsBlurInactive = state.settings.lyricsBlurInactive,
                            lyricsOfflineRomanization = state.settings.lyricsOfflineRomanization,
                            reducedMotion = state.settings.reducedMotion,
                            animatedArt = state.settings.animatedArt,
                            onCollapse = { viewModel.setPlayerExpanded(false) },
                            onTogglePlay = viewModel::togglePlay,
                            onNext = viewModel::nextTrack,
                            onPrevious = viewModel::previousTrack,
                            onSeek = viewModel::seekToFraction,
                            onSeekMs = viewModel::seekMs,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeat,
                            onToggleAutoplay = viewModel::toggleAutoplay,
                            onToggleTranslation = viewModel::toggleLyricsTranslation,
                            onToggleTransliteration = viewModel::toggleLyricsTransliteration,
                            onSetSleepTimer = viewModel::setSleepTimer,
                            onSelectMode = viewModel::setPlayerSheetMode,
                            onPlayQueueIndex = viewModel::playQueueIndex,
                            onRemoveQueueItem = viewModel::removeQueueItem,
                            onMoveQueueItem = viewModel::moveQueueItem,
                            onClearQueue = viewModel::clearQueue,
                            onPlayHistoryTrack = { track -> viewModel.playTrack(track, state.playbackHistory) },
                            onToggleFavorite = {
                                viewModel.toggleFavorite(
                                    nowPlaying.track.kind,
                                    nowPlaying.track.id,
                                    nowPlaying.track.isFavorited,
                                )
                            },
                            onMoreClick = { viewModel.openTrackMenu(nowPlaying.track) },
                            onArtistClick = nowPlaying.track.artistId.takeIf { it.isNotBlank() }?.let { artistId ->
                                {
                                    viewModel.setPlayerExpanded(false)
                                    viewModel.navigateTo("/artist/$artistId")
                                }
                            },
                            onAlbumClick = nowPlaying.track.albumId.takeIf { it.isNotBlank() }?.let { albumId ->
                                {
                                    viewModel.setPlayerExpanded(false)
                                    viewModel.navigateTo("/album/$albumId")
                                }
                            },
                            onOpenAudioSettings = {
                                viewModel.setPlayerExpanded(false)
                                viewModel.navigateTo("/settings/playback")
                            },
                        )
                    }
                }
            }

            if (state.showMoreSheet) {
                MoreSheet(
                    isAuthenticated = state.isAuthenticated,
                    userDisplayName = state.userDisplayName,
                    userHandle = state.userHandle,
                    userAvatarUrl = state.userAvatarUrl,
                    syncStage = state.syncStage,
                    onDismiss = { viewModel.setMoreSheetVisible(false) },
                    onOpenProfileClick = { viewModel.navigateTo("/profile/me") },
                    onSignInClick = { viewModel.setSignInSheetVisible(true) },
                    onSignOutClick = viewModel::signOut,
                    onOpenSettingsClick = { viewModel.navigateTo("/settings") },
                    onRefreshClick = viewModel::refreshCurrentRoute,
                    onSyncLibraryClick = viewModel::requestLibrarySync,
                )
            }

            if (state.showSignInSheet) {
                SignInSheet(
                    busy = state.authBusy,
                    needs2fa = state.authNeeds2fa,
                    error = state.authError,
                    onDismiss = { viewModel.setSignInSheetVisible(false) },
                    onSignInAppleAccount = viewModel::signInAppleAccount,
                    onSubmit2fa = viewModel::submitAppleAccount2fa,
                    onCancel2fa = viewModel::cancelAppleAccount2fa,
                    onImportUserToken = viewModel::importUserToken,
                )
            }

            val menuTrack = state.selectedTrackMenu
            if (menuTrack != null) {
                val menuPlaylistId = state.selectedTrackMenuPlaylistId
                TrackActionSheet(
                    track = menuTrack,
                    isDownloaded = viewModel.isTrackDownloaded(menuTrack),
                    onDismiss = viewModel::dismissTrackMenu,
                    onPlayNext = { viewModel.playNext(menuTrack) },
                    onPlayLater = { viewModel.playLater(menuTrack) },
                    onCreateStation = { viewModel.createStation(menuTrack.id, menuTrack.kind) },
                    onAddToPlaylist = {
                        if (state.isAuthenticated) {
                            viewModel.openPlaylistPicker(menuTrack)
                        } else {
                            viewModel.setSignInSheetVisible(true)
                        }
                    },
                    onDownload = { viewModel.downloadTracks(listOf(menuTrack)) },
                    onRemoveDownload = {
                        val ids = listOfNotNull(
                            menuTrack.id.takeIf { it.isNotBlank() },
                            menuTrack.catalogId.takeIf { it.isNotBlank() },
                        ).distinct()
                        viewModel.removeOfflineDownloads(ids)
                    },
                    onRemoveFromPlaylist = menuPlaylistId?.let { pid ->
                        { viewModel.removeFromPlaylist(pid, listOf(menuTrack.id)) }
                    },
                    onToggleFavorite = {
                        viewModel.toggleFavorite(menuTrack.kind, menuTrack.id, menuTrack.isFavorited)
                    },
                    onAddToLibrary = { viewModel.addToLibrary(menuTrack.kind, menuTrack.id) },
                    onRemoveFromLibrary = { viewModel.removeFromLibrary(menuTrack.kind, menuTrack.id) },
                    onGoToAlbum = menuTrack.albumId.takeIf { it.isNotBlank() }?.let { albumId ->
                        {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateTo("/album/$albumId")
                        }
                    },
                    onGoToArtist = menuTrack.artistId.takeIf { it.isNotBlank() }?.let { artistId ->
                        {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateTo("/artist/$artistId")
                        }
                    },
                    onViewCredits = menuTrack.id.takeIf { it.isNotBlank() }?.let { trackId ->
                        {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateTo("/credits/$trackId")
                        }
                    },
                    onShare = menuTrack.shareUrl.takeIf { it.isNotBlank() }?.let { url ->
                        { shareUrl(context, menuTrack.title, url) }
                    },
                )
            }

            val pickerTrack = state.playlistPickerTrack
            if (pickerTrack != null) {
                val playlistsPage = state.pages["/library/all-playlists"]
                val playlists = playlistsPage?.shelves?.flatMap { it.items }.orEmpty()
                PlaylistPickerSheet(
                    playlists = playlists,
                    loading = state.loadingRoutes.contains("/library/all-playlists"),
                    onDismiss = viewModel::dismissPlaylistPicker,
                    onNewPlaylistClick = { viewModel.setNewPlaylistDialogVisible(true) },
                    onSelectPlaylist = { playlistId ->
                        viewModel.addToPlaylist(playlistId, pickerTrack)
                    },
                )
            }

            if (state.showNewPlaylistDialog) {
                NewPlaylistDialog(
                    onDismiss = { viewModel.setNewPlaylistDialogVisible(false) },
                    onCreate = viewModel::createPlaylist,
                )
            }
        }
    }
    }
}

@Composable
private fun RouteScreenContent(
    route: String,
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    context: Context,
    onCollapseFractionChange: (Float) -> Unit,
) {
    val cleanRoute = route.substringBefore("?").trimEnd('/')
    when {
        isDetailRoute(route) -> {
            val detailPage = state.pages[route]
            val pinned = detailPage?.resourceId?.isNotBlank() == true &&
                state.pins.any { it.id == detailPage.resourceId }
            val editablePlaylistId = detailPage?.takeIf {
                it.canEdit && it.resourceId.isNotBlank() &&
                    (cleanRoute.startsWith("/playlist/") || cleanRoute.startsWith("/library/playlist/"))
            }?.resourceId
            DetailScreen(
                route = route,
                page = detailPage,
                loading = state.loadingRoutes.contains(route),
                error = state.routeErrors[route],
                currentTrackId = state.nowPlaying?.track?.id,
                ambientPageTint = state.settings.ambientPageTint,
                animatedArt = state.settings.animatedArt,
                reducedMotion = state.settings.reducedMotion,
                isPinned = pinned,
                downloadedTrackIds = state.downloadedTrackIds,
                selectedTrackIds = state.selectedTrackIds,
                showDetailMenu = state.showDetailMenuSheet && state.currentRoute == route,
                showEditPlaylistDialog = state.showEditPlaylistDialog && state.currentRoute == route,
                showEditProfileSheet = state.showEditProfileSheet && state.currentRoute == route,
                profileEditor = state.profileEditor,
                profileEditorLoading = state.profileEditorLoading,
                profileEditorSaving = state.profileEditorSaving,
                profileEditorError = state.profileEditorError,
                onRetry = viewModel::refreshCurrentRoute,
                onCollapseFractionChange = onCollapseFractionChange,
                onDismissDetailMenu = { viewModel.setDetailMenuSheetVisible(false) },
                onOpenAppMore = { viewModel.setMoreSheetVisible(true) },
                onOpenEditPlaylist = { viewModel.setEditPlaylistDialogVisible(true) },
                onDismissEditPlaylist = { viewModel.setEditPlaylistDialogVisible(false) },
                onOpenEditProfile = viewModel::openProfileEditor,
                onDismissEditProfile = viewModel::dismissProfileEditor,
                onSaveProfile = viewModel::saveSocialProfile,
                onPlayAll = viewModel::playAll,
                onPlayShuffled = viewModel::playShuffled,
                onPlayContainer = viewModel::playContainer,
                onArtistClick = viewModel::navigateTo,
                onItemClick = { item ->
                    if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
                },
                onSeeAllClick = viewModel::navigateTo,
                onTrackClick = viewModel::playTrack,
                onTrackMoreClick = { track -> viewModel.openTrackMenu(track, editablePlaylistId) },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToLibrary = viewModel::addToLibrary,
                onRemoveFromLibrary = viewModel::removeFromLibrary,
                onTogglePin = viewModel::togglePin,
                onToggleTrackSelection = viewModel::toggleTrackSelection,
                onClearTrackSelection = viewModel::clearTrackSelection,
                onPlayNextBatch = viewModel::playNextBatch,
                onPlayLaterBatch = viewModel::playLaterBatch,
                onDownloadAll = viewModel::downloadTracks,
                onRemoveDownloads = viewModel::removeOfflineDownloads,
                onUpdatePlaylist = viewModel::updatePlaylist,
                onUploadPlaylistArtwork = viewModel::uploadPlaylistArtwork,
                onSetPlaylistCoverRecipe = viewModel::setPlaylistCoverRecipe,
                onDeletePlaylist = viewModel::deletePlaylist,
                onRemoveFromPlaylist = viewModel::removeFromPlaylist,
                onRefreshSuggestions = viewModel::refreshPlaylistSuggestions,
                onAddSuggestedTrack = viewModel::addToPlaylist,
                onFollowProfile = viewModel::followProfile,
                onUnfollowProfile = viewModel::unfollowProfile,
                onShare = { title, url -> shareUrl(context, title, url) },
            )
        }

        cleanRoute == "/settings/equalizer" -> EqualizerScreen(
            settings = state.settings,
            onUpdateEq = { patch: EqPatch ->
                viewModel.updateSettings(
                    eqEnabled = patch.enabled,
                    eqPreset = patch.preset,
                    eqBands = patch.bands,
                    eqPreampDb = patch.preampDb,
                    eqAutoPreamp = patch.autoPreamp,
                    eqLimiterEnabled = patch.limiterEnabled,
                    eqLimiterCeilingDb = patch.limiterCeilingDb,
                    eqBandQ = patch.bandQ,
                    eqBalance = patch.balance,
                    eqSubsonicHpfHz = patch.subsonicHpfHz,
                    eqCrossfeed = patch.crossfeed,
                    eqBassBoost = patch.bassBoost,
                    eqBassFreqHz = patch.bassFreqHz,
                    eqClarity = patch.clarity,
                    eqClarityFreqHz = patch.clarityFreqHz,
                    eqSpatializer = patch.spatializer,
                    eqMonoDownmix = patch.monoDownmix,
                )
            },
        )

        cleanRoute == "/settings" || cleanRoute.startsWith("/settings/") -> {
            val settingsCategory = cleanRoute.removePrefix("/settings").removePrefix("/").takeIf { it.isNotBlank() }
            SettingsScreen(
                settings = state.settings,
                syncStage = state.syncStage,
                category = settingsCategory,
                onOpenCategory = { cat -> viewModel.navigateTo("/settings/$cat") },
                integrationLastfmStatus = state.integrationLastfmStatus,
                integrationListenbrainzStatus = state.integrationListenbrainzStatus,
                lastfmPendingToken = state.lastfmPendingToken,
                lastfmAuthUrl = state.lastfmAuthUrl,
                onUpdateSettings = { audioQuality, soundCheck, gaplessPlayback, crossfadeMode, crossfadeDurationSec, lyricsExternalEnabled, lyricsOfflineRomanization ->
                    viewModel.updateSettings(
                        audioQuality = audioQuality,
                        soundCheck = soundCheck,
                        gaplessPlayback = gaplessPlayback,
                        crossfadeMode = crossfadeMode,
                        crossfadeDurationSec = crossfadeDurationSec,
                        lyricsExternalEnabled = lyricsExternalEnabled,
                        lyricsOfflineRomanization = lyricsOfflineRomanization,
                    )
                },
                onLyricsPreferExternalChange = { v -> viewModel.updateSettings(lyricsPreferExternal = v) },
                onLyricsPreferredProviderChange = { p -> viewModel.updateSettings(lyricsPreferredProvider = p) },
                onLyricsCacheStrategyChange = { s -> viewModel.updateSettings(lyricsCacheStrategy = s) },
                onRestrictMusicVideosChange = { v -> viewModel.updateSettings(restrictMusicVideos = v) },
                onSyncLibraryClick = viewModel::requestLibrarySync,
                onClearLyricsCacheClick = viewModel::clearLyricsCache,
                onClearArtworkCacheClick = viewModel::clearAnimatedArtworkCache,
                onClearSongCacheClick = viewModel::clearSongCache,
                onClearAllDownloadsClick = viewModel::clearAllOfflineDownloads,
                onColorModeChange = { mode -> viewModel.updateSettings(colorMode = mode) },
                onAccentPresetChange = { preset -> viewModel.updateSettings(accentPreset = preset) },
                onIncreasedContrastChange = { hc -> viewModel.updateSettings(increasedContrast = hc) },
                onAmbientPageTintChange = viewModel::setAmbientPageTint,
                onReducedMotionChange = { rm -> viewModel.updateSettings(reducedMotion = rm) },
                onDynamicColorChange = viewModel::setDynamicColor,
                onAnimatedArtChange = { v -> viewModel.updateSettings(animatedArt = v) },
                onUseListeningHistoryChange = { v -> viewModel.updateSettings(useListeningHistory = v) },
                onLyricsBlurInactiveChange = { v -> viewModel.updateSettings(lyricsBlurInactive = v) },
                onLyricsFontSizeChange = { sz -> viewModel.updateSettings(lyricsFontSize = sz) },
                onListenBrainzEnabledChange = { v -> viewModel.updateSettings(listenbrainzEnabled = v) },
                onValidateListenBrainzToken = viewModel::validateListenbrainzToken,
                onDisconnectListenBrainz = viewModel::disconnectListenbrainz,
                onListenBrainzScrobblePercentChange = { p -> viewModel.updateSettings(listenbrainzScrobblePercent = p) },
                onLastfmEnabledChange = { v -> viewModel.updateSettings(lastfmEnabled = v) },
                onStartLastfmAuth = viewModel::startLastfmAuth,
                onCompleteLastfmAuth = viewModel::completeLastfmAuth,
                onDisconnectLastfm = viewModel::disconnectLastfm,
                onLastfmScrobblePercentChange = { p -> viewModel.updateSettings(lastfmScrobblePercent = p) },
                onSongCacheEnabledChange = { v -> viewModel.updateSettings(songCacheEnabled = v) },
                onOpenEqualizerClick = { viewModel.navigateTo("/settings/equalizer") },
                onDownloadQualityChange = { q -> viewModel.updateSettings(downloadAudioQuality = q) },
                onDownloadDolbyAtmosChange = { v -> viewModel.updateSettings(downloadDolbyAtmos = v) },
                onStorefrontChange = { sf -> viewModel.updateSettings(storefront = sf) },
            )
        }

        cleanRoute == "/library" -> LibraryScreen(
            page = state.pages["/library"],
            isAuthenticated = state.isAuthenticated,
            loading = state.loadingRoutes.contains("/library"),
            syncStage = state.syncStage,
            pins = state.pins,
            onCollapseFractionChange = onCollapseFractionChange,
            onRefresh = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onCategoryClick = viewModel::navigateTo,
            onNewPlaylistClick = {
                if (state.isAuthenticated) {
                    viewModel.setNewPlaylistDialogVisible(true)
                } else {
                    viewModel.setSignInSheetVisible(true)
                }
            },
            onItemClick = { item ->
                if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
            },
            onPinClick = { pin ->
                if (pin.routePath.isNotBlank()) viewModel.navigateTo(pin.routePath)
            },
        )

        cleanRoute == "/search" -> SearchScreen(
            query = state.searchQuery,
            scope = state.searchScope,
            isSearchActive = state.isSearchActive,
            hasActiveResults = state.activeSearchRoute != null,
            suggestions = state.searchSuggestions,
            recentSearchItems = state.recentSearchItems,
            landingPage = state.pages["/search"],
            resultsPage = state.activeSearchRoute?.let { state.pages[it] },
            loading = state.loadingRoutes.contains(state.activeSearchRoute ?: "/search"),
            error = state.routeErrors[state.activeSearchRoute ?: "/search"],
            isAuthenticated = state.isAuthenticated,
            userAvatarUrl = state.userAvatarUrl,
            onAccountClick = { viewModel.setMoreSheetVisible(true) },
            currentTrackId = state.nowPlaying?.track?.id,
            onCollapseFractionChange = onCollapseFractionChange,
            onSearchActiveChange = viewModel::setSearchActive,
            onExitSearch = viewModel::exitSearch,
            onQueryChange = viewModel::updateSearchQuery,
            onSubmit = { viewModel.submitSearch() },
            onSuggestionClick = viewModel::selectSearchSuggestion,
            onRecentItemClick = viewModel::activateRecentSearchItem,
            onRemoveRecentItem = viewModel::removeRecentSearchItem,
            onClearRecentSearches = viewModel::clearRecentSearches,
            onScopeChange = viewModel::setSearchScope,
            onRetry = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onItemClick = { item ->
                viewModel.recordRecentSearchLockup(item)
                if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
            },
            onSeeAllClick = viewModel::navigateTo,
            onTrackClick = { track, queue ->
                viewModel.recordRecentSearchTrack(track)
                viewModel.playTrack(track, queue)
            },
            onTrackMoreClick = viewModel::openTrackMenu,
            onPlayStation = { item ->
                viewModel.recordRecentSearchLockup(item)
                viewModel.playStation(item.id, item.title)
            },
            animatedArt = state.settings.animatedArt,
            reducedMotion = state.settings.reducedMotion,
        )

        else -> CatalogTabScreen(
            route = route,
            fallbackTitle = state.currentTab.label,
            page = state.pages[route],
            loading = state.loadingRoutes.contains(route),
            error = state.routeErrors[route],
            showSignInCard = cleanRoute == "/home" && !state.isAuthenticated,
            currentTrackId = state.nowPlaying?.track?.id,
            syncStage = state.syncStage,
            librarySongsHasMore = state.librarySongsHasMore,
            librarySongsLoadingMore = state.librarySongsLoadingMore,
            librarySongsSortKey = state.librarySongsSortKey,
            librarySongsSortAsc = state.librarySongsSortAsc,
            onCollapseFractionChange = onCollapseFractionChange,
            onRetry = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onBrowseNewClick = { viewModel.selectTab(NavTab.New) },
            onChartFilterChange = viewModel::applyChartFilter,
            onItemClick = { item ->
                if (item.routePath.isNotBlank()) viewModel.navigateTo(item.routePath)
            },
            onSeeAllClick = viewModel::navigateTo,
            onTrackClick = viewModel::playTrack,
            onTrackMoreClick = viewModel::openTrackMenu,
            onPlayAll = viewModel::playAll,
            onPlayShuffled = viewModel::playShuffled,
            onLibrarySongsSortChange = { key, asc ->
                viewModel.loadLibrarySongsWindow(0, key, asc)
            },
            onLoadMoreLibrarySongs = {
                viewModel.loadLibrarySongsWindow(
                    offset = state.pages[route]?.tracks?.size ?: 0,
                    sortKey = state.librarySongsSortKey,
                    ascending = state.librarySongsSortAsc,
                )
            },
            onNewPlaylistClick = {
                if (state.isAuthenticated) {
                    viewModel.setNewPlaylistDialogVisible(true)
                } else {
                    viewModel.setSignInSheetVisible(true)
                }
            },
            onPlayStation = { item ->
                viewModel.playStation(item.id, item.title)
            },
            animatedArt = state.settings.animatedArt,
            reducedMotion = state.settings.reducedMotion,
        )
    }
}

private fun shareUrl(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    context.startActivity(Intent.createChooser(send, title))
}
