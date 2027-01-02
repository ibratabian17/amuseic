package com.amuseic.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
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
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.isDetailRoute
import com.amuseic.app.ui.components.AdaptiveNavigationRail
import com.amuseic.app.ui.components.FloatingMiniPlayer
import com.amuseic.app.ui.components.FloatingNavBar
import com.amuseic.app.ui.components.TopMobileHeader
import com.amuseic.app.tv.TvNavigationShell
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.theme.AmuseicColorMath
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Stable
internal class PlayerMorphBounds {
    var miniPlayerRect by mutableStateOf(Rect.Zero)
    var miniArtworkRect by mutableStateOf(Rect.Zero)
    var fullArtworkRect by mutableStateOf(Rect.Zero)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmuseicApp(viewModel: AmuseicViewModel) {
    if (LocalIsTv.current) {
        TvAppRoot(viewModel = viewModel)
        return
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalAmuseicColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val saveableStateHolder = rememberSaveableStateHolder()
    val routeCollapseFractions = remember { mutableStateMapOf<String, Float>() }

    var routeBackProgress by remember { mutableFloatStateOf(0f) }
    var routeBackSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var skipNextRouteTransition by remember { mutableStateOf(false) }
    var playerBackProgress by remember { mutableFloatStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()
    val playerExpandProgress = remember {
        Animatable(if (state.nowPlaying?.isExpanded == true) 1f else 0f)
    }
    val expandProgressProvider: () -> Float = remember(playerExpandProgress) {
        { playerExpandProgress.value.coerceIn(0f, 1f) }
    }
    var isDraggingPlayer by remember { mutableStateOf(false) }
    val morphBounds = remember { PlayerMorphBounds() }
    var lastNowPlaying by remember { mutableStateOf<NowPlayingUi?>(null) }
    if (state.nowPlaying != null) {
        lastNowPlaying = state.nowPlaying
    }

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
            skipNextRouteTransition = true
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
            isDraggingPlayer = true
            progress.collect { backEvent ->
                playerBackProgress = backEvent.progress
                playerExpandProgress.snapTo((1f - backEvent.progress * 0.45f).coerceIn(0f, 1f))
            }
            playerBackProgress = 0f
            isDraggingPlayer = false
            viewModel.setPlayerExpanded(false)
        } catch (_: CancellationException) {
            playerBackProgress = 0f
            isDraggingPlayer = false
            coroutineScope.launch {
                playerExpandProgress.animateTo(1f)
            }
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
    val currentRouteKey = state.currentRoute
    val headerCollapseProvider: () -> Float = remember(routeCollapseFractions, currentRouteKey) {
        { routeCollapseFractions[currentRouteKey] ?: 0f }
    }
    val collapsedTitle = when (currentRouteKey.substringBefore("?").trimEnd('/')) {
        "/settings" -> "Settings"
        "/settings/general" -> "General"
        "/settings/general/library-sections" -> "Library Sections"
        "/settings/general/restrictions" -> "Content Restrictions"
        "/settings/general/casting" -> "Casting & TV"
        "/settings/audio", "/settings/playback" -> "Audio"
        "/settings/audio/sing" -> "Apple Music Sing"
        "/settings/equalizer" -> "Equalizer"
        "/settings/lyrics" -> "Lyrics"
        "/settings/lyrics/sources" -> "Lyrics Sources"
        "/settings/lyrics/translation" -> "Translation"
        "/settings/appearance" -> "Appearance"
        "/settings/integrations" -> "Integrations"
        "/settings/advanced", "/settings/storage" -> "Advanced"
        "/library" -> "Library"
        "/search" -> "Search"
        else -> state.activePage?.title?.ifBlank { state.currentTab.label } ?: state.currentTab.label
    }

    MaterialTheme(colorScheme = activeColorScheme) {
    val isPlayerExpanded = state.nowPlaying?.isExpanded == true
    val hasNowPlaying = state.nowPlaying != null
    val reducedMotion = state.settings.reducedMotion
    val expandSpringSpec = AmuseicMotion.PlayerExpandSpringSpec
    LaunchedEffect(isPlayerExpanded, hasNowPlaying) {
        if (!hasNowPlaying) {
            isDraggingPlayer = false
            playerExpandProgress.snapTo(0f)
        } else if (!isDraggingPlayer) {
            val target = if (isPlayerExpanded) 1f else 0f
            if (reducedMotion) {
                playerExpandProgress.snapTo(target)
            } else {
                playerExpandProgress.animateTo(target, animationSpec = expandSpringSpec)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding().padding(bottom = 160.dp),
            )
        },
    ) { _ ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val rootMaxWidth = maxWidth
            val useNavRail = rootMaxWidth >= 600.dp
            val rootWidthPx = with(density) { rootMaxWidth.toPx() }
            val rootHeightPx = with(density) { maxHeight.toPx() }
            val dragRangePx = (rootHeightPx * 0.78f).coerceAtLeast(1f)

            fun handlePlayerDragStart() {
                isDraggingPlayer = true
            }

            fun handlePlayerDrag(deltaY: Float) {
                coroutineScope.launch {
                    val next = (playerExpandProgress.value - deltaY / dragRangePx).coerceIn(0f, 1f)
                    playerExpandProgress.snapTo(next)
                }
            }

            fun handlePlayerDragEnd(velocityY: Float, startedExpanded: Boolean) {
                val cur = playerExpandProgress.value
                val shouldExpand = when {
                    velocityY < -450f -> true
                    velocityY > 450f -> false
                    startedExpanded -> cur > 0.72f
                    else -> cur > 0.24f
                }
                isDraggingPlayer = false
                if (shouldExpand != isPlayerExpanded) {
                    viewModel.setPlayerExpanded(shouldExpand)
                }
                coroutineScope.launch {
                    val target = if (shouldExpand) 1f else 0f
                    if (reducedMotion) {
                        playerExpandProgress.snapTo(target)
                    } else {
                        playerExpandProgress.animateTo(target, animationSpec = expandSpringSpec)
                    }
                }
            }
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
            val isPeekingPrevious by remember(prevRoute, state.currentRoute) {
                derivedStateOf { routeBackProgress > 0.001f && prevRoute != null && prevRoute != state.currentRoute }
            }

            if (isPeekingPrevious && prevRoute != null) {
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
                val routeSpatialSpec = AmuseicMotion.RouteScaleSpec
                val routeEffectsSpec = AmuseicMotion.RouteFadeSpec

                AnimatedContent(
                    targetState = activeRoute,
                    transitionSpec = {
                        if (reducedMotion || skipNextRouteTransition) {
                            skipNextRouteTransition = false
                            (EnterTransition.None togetherWith ExitTransition.None) using null
                        } else {
                            (scaleIn(animationSpec = routeSpatialSpec, initialScale = 0.97f) +
                                fadeIn(animationSpec = routeEffectsSpec)) togetherWith
                                (scaleOut(animationSpec = routeSpatialSpec, targetScale = 0.97f) +
                                    fadeOut(animationSpec = routeEffectsSpec)) using null
                        }
                    },
                    label = "routeTransition",
                ) { targetRoute ->
                    saveableStateHolder.SaveableStateProvider(key = targetRoute) {
                        RouteScreenContent(
                            route = targetRoute,
                            state = state,
                            viewModel = viewModel,
                            context = context,
                            onCollapseFractionChange = { frac ->
                                routeCollapseFractions[targetRoute] = frac
                            },
                        )
                    }
                }
            }

            val cleanActiveRoute = state.currentRoute.substringBefore("?").trimEnd('/')
            val showTopHeader = !canExitSearch && cleanActiveRoute != "/search"
            val headerEffectsSpec = AmuseicMotion.HeaderFadeSpec
            val songPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments(),
                viewModel::uploadSongs,
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = showTopHeader,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = headerEffectsSpec),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = headerEffectsSpec),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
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
                    onUploadSongsClick = if (cleanActiveRoute == "/library/songs") {
                        { if (viewModel.canUploadSongs()) songPicker.launch(arrayOf("audio/*")) }
                    } else {
                        null
                    },
                    uploadSongsEnabled = state.songUploadTotal == 0,
                    isDetailRoute = onDetail,
                    userAvatarUrl = state.userAvatarUrl,
                    collapsedTitle = collapsedTitle,
                    collapseFractionProvider = headerCollapseProvider,
                    hasAmbientBg = hasAmbientBg,
                    isDarkAmbient = isDarkAmbient,
                    ambientBgColor = activeDetailBg,
                )
            }

            val bottomScrimBg = activeDetailBg ?: MaterialTheme.colorScheme.background
            val hasBottomChrome = !useNavRail || state.nowPlaying != null
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        if (hasBottomChrome) {
                            Modifier
                                .drawWithCache {
                                    val scrimBrush = Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.24f to bottomScrimBg.copy(alpha = 0.72f),
                                        0.55f to bottomScrimBg.copy(alpha = 0.94f),
                                        1.0f to bottomScrimBg,
                                    )
                                    onDrawBehind {
                                        val scrimAlpha = (1f - expandProgressProvider() * 1.8f).coerceIn(0f, 1f)
                                        if (scrimAlpha > 0.001f) {
                                            drawRect(brush = scrimBrush, alpha = scrimAlpha)
                                        }
                                    }
                                }
                                .padding(top = 18.dp)
                        } else {
                            Modifier
                        },
                    )
                    .then(if (useNavRail) Modifier.navigationBarsPadding().padding(bottom = 12.dp) else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val miniSizeSpec = AmuseicMotion.MiniPlayerSizeSpec
                val miniEffectsSpec = AmuseicMotion.MiniPlayerFadeSpec
                AnimatedVisibility(
                    visible = state.nowPlaying != null,
                    enter = if (reducedMotion) EnterTransition.None else {
                        expandVertically(animationSpec = miniSizeSpec, expandFrom = Alignment.Bottom) +
                            fadeIn(animationSpec = miniEffectsSpec)
                    },
                    exit = if (reducedMotion) ExitTransition.None else {
                        shrinkVertically(animationSpec = miniSizeSpec, shrinkTowards = Alignment.Bottom) +
                            fadeOut(animationSpec = miniEffectsSpec)
                    },
                ) {
                    val displayNowPlaying = state.nowPlaying ?: lastNowPlaying
                    if (displayNowPlaying != null) {
                        FloatingMiniPlayer(
                            nowPlaying = displayNowPlaying,
                            positionMsFlow = viewModel.positionMs,
                            onExpand = { viewModel.setPlayerExpanded(true) },
                            onTogglePlay = viewModel::togglePlay,
                            onNext = viewModel::nextTrack,
                            onPrevious = viewModel::previousTrack,
                            hasAmbientBg = hasAmbientBg,
                            isDarkAmbient = isDarkAmbient,
                            expandProgressProvider = expandProgressProvider,
                            onBoundsChanged = { morphBounds.miniPlayerRect = it },
                            onArtworkBoundsChanged = { morphBounds.miniArtworkRect = it },
                            onExpandDragStart = ::handlePlayerDragStart,
                            onExpandDrag = ::handlePlayerDrag,
                            onExpandDragEnd = { vy -> handlePlayerDragEnd(vy, startedExpanded = false) },
                        )
                    }
                }
                if (!useNavRail) {
                    val navShiftPx = with(density) { 96.dp.toPx() }
                    FloatingNavBar(
                        currentTab = state.currentTab,
                        onTabSelected = viewModel::selectTab,
                        hasAmbientBg = hasAmbientBg,
                        isDarkAmbient = isDarkAmbient,
                        modifier = Modifier.graphicsLayer {
                            val p = expandProgressProvider()
                            translationY = p * navShiftPx
                            alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                        },
                    )
                }
            }
                }
            }

            val playerOverlayState = remember(
                state.nowPlaying,
                state.queue,
                state.playbackHistory,
                state.cast,
                state.sing,
                state.settings,
            ) {
                PlayerOverlayState(
                    nowPlaying = state.nowPlaying,
                    queue = state.queue,
                    playbackHistory = state.playbackHistory,
                    cast = state.cast,
                    sing = state.sing,
                    settings = state.settings,
                )
            }
            PlayerOverlayHost(
                state = playerOverlayState,
                viewModel = viewModel,
                isPlayerExpanded = isPlayerExpanded,
                isDraggingPlayer = isDraggingPlayer,
                expandProgressProvider = expandProgressProvider,
                rootMaxWidth = rootMaxWidth,
                rootWidthPx = rootWidthPx,
                rootHeightPx = rootHeightPx,
                morphBounds = morphBounds,
                onFullArtworkBoundsChanged = { morphBounds.fullArtworkRect = it },
                onCollapseDragStart = ::handlePlayerDragStart,
                onCollapseDrag = ::handlePlayerDrag,
                onCollapseDragEnd = { vy -> handlePlayerDragEnd(vy, startedExpanded = true) },
            )

            if (hasAnyActiveModal(state)) {
                AppModalsHost(
                    state = state,
                    viewModel = viewModel,
                    context = context,
                )
            }
        }
    }
    }
}

@Composable
private fun TvAppRoot(viewModel: AmuseicViewModel) {
    val context = LocalContext.current
    TvNavigationShell(
        viewModel = viewModel,
        content = {
            TvRouteContentHost(
                viewModel = viewModel,
                context = context,
            )
        },
        overlays = {
            TvPlayerOverlayHost(viewModel = viewModel)
            TvModalsOverlayHost(
                viewModel = viewModel,
                context = context,
            )
        },
    )
}

@Composable
private fun TvRouteContentHost(
    viewModel: AmuseicViewModel,
    context: android.content.Context,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RouteScreenContent(
        route = state.currentRoute,
        state = state,
        viewModel = viewModel,
        context = context,
        onCollapseFractionChange = {},
    )
}

@Composable
private fun TvPlayerOverlayHost(viewModel: AmuseicViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isExpanded = state.nowPlaying?.isExpanded == true
    val playerOverlayState = remember(
        state.nowPlaying,
        state.queue,
        state.playbackHistory,
        state.cast,
        state.sing,
        state.settings,
    ) {
        PlayerOverlayState(
            nowPlaying = state.nowPlaying,
            queue = state.queue,
            playbackHistory = state.playbackHistory,
            cast = state.cast,
            sing = state.sing,
            settings = state.settings,
        )
    }
    PlayerOverlayHost(
        state = playerOverlayState,
        viewModel = viewModel,
        isPlayerExpanded = isExpanded,
        isDraggingPlayer = false,
        expandProgressProvider = { if (isExpanded) 1f else 0f },
        rootMaxWidth = 0.dp,
        rootWidthPx = 0f,
        rootHeightPx = 0f,
        morphBounds = null,
        onFullArtworkBoundsChanged = {},
        onCollapseDragStart = {},
        onCollapseDrag = {},
        onCollapseDragEnd = {},
    )
}

@Composable
private fun TvModalsOverlayHost(
    viewModel: AmuseicViewModel,
    context: android.content.Context,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (hasAnyActiveModal(state)) {
        AppModalsHost(
            state = state,
            viewModel = viewModel,
            context = context,
        )
    }
}

private fun hasAnyActiveModal(state: AmuseicUiState): Boolean {
    val np = state.nowPlaying
    return state.showMoreSheet ||
        state.showSignInSheet ||
        state.selectedTrackMenu != null ||
        state.showCastSheet ||
        state.showEditSongDialog ||
        (state.showLyricsSnippetDialog && np != null) ||
        (state.showPlaylistAddSearchSheet && state.playlistAddSearchPlaylistId.isNotBlank()) ||
        (state.showMoveToFolderDialog && state.moveToFolderPlaylistId.isNotBlank()) ||
        (np != null && (np.videoUrl.isNotBlank() || (np.isVideo && np.isLoading))) ||
        state.playlistPickerTrack != null ||
        state.showNewPlaylistDialog ||
        state.showNewFolderDialog ||
        state.showFindFriendsSheet ||
        state.collabSheetPlaylistId != null ||
        state.showMaxPinsDialog ||
        state.artistBioModalTitle.isNotBlank() ||
        state.artistBioModalBody.isNotBlank()
}

