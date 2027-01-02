package com.amuseic.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ModalNavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.rememberDrawerState
import coil.compose.AsyncImage
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.isMusicVideoKind
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private data class TvShellSlice(
    val currentRoute: String,
    val currentTab: NavTab,
    val canGoBack: Boolean,
    val canExitSearch: Boolean,
    val isAuthenticated: Boolean,
    val userAvatarUrl: String,
    val userDisplayName: String,
    val nowPlaying: NowPlayingUi?,
    val reducedMotion: Boolean,
    val isCurrentRouteLoading: Boolean,
    val hasActivePage: Boolean,
    val hasCurrentRouteError: Boolean,
)

private fun AmuseicUiState.toTvShellSlice(): TvShellSlice {
    val cleanRoute = currentRoute.substringBefore("?").trimEnd('/')
    return TvShellSlice(
        currentRoute = currentRoute,
        currentTab = currentTab,
        canGoBack = canGoBack,
        canExitSearch = currentTab == NavTab.Search &&
            cleanRoute == "/search" &&
            (isSearchActive || activeSearchRoute != null || searchQuery.isNotBlank()),
        isAuthenticated = isAuthenticated,
        userAvatarUrl = userAvatarUrl,
        userDisplayName = userDisplayName,
        nowPlaying = nowPlaying,
        reducedMotion = settings.reducedMotion,
        isCurrentRouteLoading = isCurrentRouteLoading,
        hasActivePage = activePage != null,
        hasCurrentRouteError = currentRouteError != null,
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvNavigationShell(
    viewModel: AmuseicViewModel,
    content: @Composable () -> Unit,
    overlays: @Composable () -> Unit,
) {
    val shellState by remember(viewModel) {
        viewModel.uiState.map { it.toTvShellSlice() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.uiState.value.toTvShellSlice())
    val palette = LocalTvPalette.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val contentHoldRequester = remember { FocusRequester() }
    val contentBodyRequester = remember { FocusRequester() }
    var contentFocusEpoch by remember { mutableIntStateOf(0) }
    var selectedLockupMenu by remember { mutableStateOf<LockupUi?>(null) }

    val cleanRoute = shellState.currentRoute.substringBefore("?").trimEnd('/')
    val isSettingsRoute = cleanRoute == "/settings" || cleanRoute.startsWith("/settings/")
    val isPageRoute = !isSettingsRoute && cleanRoute != "/search" && cleanRoute != "/library"
    val isContentLoading = shellState.isCurrentRouteLoading ||
        (isPageRoute && !shellState.hasActivePage && !shellState.hasCurrentRouteError)
    var holdContentFocus by remember { mutableStateOf(isContentLoading) }
    if (isContentLoading && !holdContentFocus) {
        holdContentFocus = true
    }

    fun closeDrawerAndFocusContent() {
        holdContentFocus = true
        drawerState.setValue(DrawerValue.Closed)
        contentFocusEpoch++
    }

    val nowPlaying = shellState.nowPlaying
    val isVideoActive = nowPlaying != null &&
        (nowPlaying.videoUrl.isNotBlank() || (nowPlaying.isVideo && nowPlaying.isLoading))
    val isNowPlayingOpen = nowPlaying?.isExpanded == true && !isVideoActive
    val isDrawerOpen = drawerState.currentValue == DrawerValue.Open
    val canExitSearch = shellState.canExitSearch

    LaunchedEffect(shellState.isAuthenticated) {
        if (shellState.isAuthenticated) {
            viewModel.loadPins()
        }
    }

    LaunchedEffect(shellState.currentTab) {
        if (shellState.currentTab == NavTab.Search) {
            viewModel.prefetchRoute("/search")
        }
    }

    LaunchedEffect(shellState.currentRoute, shellState.currentTab, contentFocusEpoch, isVideoActive, isNowPlayingOpen) {
        if (isVideoActive || isNowPlayingOpen) return@LaunchedEffect
        drawerState.setValue(DrawerValue.Closed)
        if (isContentLoading) {
            holdContentFocus = true
            withFrameNanos { }
            runCatching { contentHoldRequester.requestFocus() }
        } else {
            withFrameNanos { }
            withFrameNanos { }
            runCatching { contentBodyRequester.requestFocus() }
            holdContentFocus = false
        }
    }

    LaunchedEffect(isContentLoading, isVideoActive, isNowPlayingOpen) {
        if (isVideoActive || isNowPlayingOpen) return@LaunchedEffect
        if (isContentLoading) {
            if (!isDrawerOpen) {
                withFrameNanos { }
                runCatching { contentHoldRequester.requestFocus() }
            }
        } else if (holdContentFocus) {
            // Keep contentHoldRequester focused across the LazyColumn SubcomposeLayout gap
            // so Compose never falls back to ModalNavigationDrawer when loading UI detaches.
            withFrameNanos { }
            withFrameNanos { }
            if (!isDrawerOpen) {
                runCatching { contentBodyRequester.requestFocus() }
            }
            holdContentFocus = false
        }
    }

    BackHandler(
        enabled = isNowPlayingOpen || isDrawerOpen || shellState.canGoBack || canExitSearch || shellState.currentTab != NavTab.Home,
    ) {
        when {
            isNowPlayingOpen -> viewModel.setPlayerExpanded(false)
            isDrawerOpen -> closeDrawerAndFocusContent()
            shellState.canGoBack -> viewModel.goBack()
            canExitSearch -> viewModel.exitSearch()
            shellState.currentTab != NavTab.Home -> viewModel.selectTab(NavTab.Home)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding(),
    ) {
        if (!isVideoActive && !isNowPlayingOpen) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimBrush = Brush.horizontalGradient(
                    0f to palette.scrimStrong,
                    0.36f to palette.scrimSoft,
                    0.72f to palette.scrimSoft.copy(alpha = 0.25f),
                    1f to Color.Transparent,
                ),
                drawerContent = { drawerValue ->
                    val drawerBg by animateColorAsState(
                        targetValue = if (drawerValue == DrawerValue.Open) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(200),
                        label = "tvDrawerBg",
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(drawerBg)
                            .padding(horizontal = 12.dp, vertical = 20.dp)
                            .selectableGroup()
                            .focusRestorer()
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NavigationDrawerItem(
                            selected = false,
                            onClick = {
                                drawerState.setValue(DrawerValue.Closed)
                                viewModel.setMoreSheetVisible(true)
                            },
                            leadingContent = {
                                if (shellState.userAvatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = resizedArtworkUrl(shellState.userAvatarUrl, 192),
                                        contentDescription = "Account",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    Icon(AmuseicIcons.Account, contentDescription = "Account", modifier = Modifier.size(21.dp))
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = if (shellState.isAuthenticated) "Account & Profile" else "Sign in",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        ) {
                            Text(
                                text = if (shellState.isAuthenticated) {
                                    shellState.userDisplayName.ifBlank { "Account" }
                                } else {
                                    "Sign In"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        val navItems = remember {
                            listOf(
                                Triple(NavTab.Search, AmuseicIcons.SearchFilled, AmuseicIcons.SearchOutlined),
                                Triple(NavTab.Home, AmuseicIcons.HomeFilled, AmuseicIcons.HomeOutlined),
                                Triple(NavTab.New, AmuseicIcons.NewFilled, AmuseicIcons.NewOutlined),
                                Triple(NavTab.Radio, AmuseicIcons.RadioFilled, AmuseicIcons.RadioOutlined),
                                Triple(NavTab.Library, AmuseicIcons.LibraryFilled, AmuseicIcons.LibraryOutlined),
                            )
                        }
                        navItems.forEach { (tab, filledIcon, outlinedIcon) ->
                            val selected = !isSettingsRoute && shellState.currentTab == tab
                            NavigationDrawerItem(
                                selected = selected,
                                onClick = {
                                    viewModel.selectTab(tab)
                                    closeDrawerAndFocusContent()
                                },
                                leadingContent = {
                                    Icon(
                                        imageVector = if (selected) filledIcon else outlinedIcon,
                                        contentDescription = tab.label,
                                        modifier = Modifier.size(21.dp),
                                    )
                                },
                            ) {
                                Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        if (nowPlaying != null) {
                            val nowPlayingSubtitle = when {
                                nowPlaying.isLoading -> "Loading…"
                                nowPlaying.track.artist.isNotBlank() -> nowPlaying.track.artist
                                nowPlaying.isPlaying -> "Now Playing"
                                else -> "Paused"
                            }
                            NavigationDrawerItem(
                                selected = false,
                                onClick = {
                                    drawerState.setValue(DrawerValue.Closed)
                                    viewModel.setPlayerExpanded(true)
                                },
                                leadingContent = {
                                    if (nowPlaying.track.artworkUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = resizedArtworkUrl(nowPlaying.track.artworkUrl, 192),
                                            contentDescription = nowPlaying.track.title.ifBlank { "Now Playing" },
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .border(1.8.dp, palette.primary.copy(alpha = 0.92f), CircleShape),
                                        )
                                    } else {
                                        TvPlayingEqualizerBars(
                                            color = palette.primary,
                                            animated = nowPlaying.isPlaying,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                                supportingContent = {
                                    Text(
                                        text = nowPlayingSubtitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingContent = {
                                    when {
                                        nowPlaying.isLoading -> ExpressiveLoadingIndicator(
                                            color = palette.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        nowPlaying.isPlaying -> TvPlayingEqualizerBars(
                                            color = palette.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        else -> Icon(
                                            imageVector = AmuseicIcons.Play,
                                            contentDescription = "Paused",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                },
                            ) {
                                Text(
                                    text = nowPlaying.track.title.ifBlank { "Now Playing" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        NavigationDrawerItem(
                            selected = isSettingsRoute,
                            onClick = {
                                viewModel.navigateTo("/settings")
                                closeDrawerAndFocusContent()
                            },
                            leadingContent = {
                                Icon(AmuseicIcons.Settings, contentDescription = "Settings", modifier = Modifier.size(21.dp))
                            },
                        ) {
                            Text("Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = TvMetrics.RailCollapsedWidth),
                ) {
                    Box(
                        modifier = Modifier
                            .size(1.dp)
                            .focusRequester(contentHoldRequester)
                            .focusProperties { canFocus = holdContentFocus || isContentLoading }
                            .focusable(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(contentBodyRequester)
                            .focusRestorer()
                            .focusGroup(),
                    ) {
                        val reducedMotion = shellState.reducedMotion
                        AnimatedContent(
                            targetState = shellState.currentRoute,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(tween(220)) + slideInVertically(tween(240)) { 18 }) togetherWith
                                        fadeOut(tween(150))
                                }
                            },
                            label = "tvRouteTransition",
                        ) { _ ->
                            CompositionLocalProvider(
                                LocalTvLockupMenuAction provides { item ->
                                    if (item.id.isNotBlank() || item.catalogId.isNotBlank() || item.routePath.isNotBlank()) {
                                        selectedLockupMenu = item
                                    }
                                },
                            ) {
                                content()
                            }
                        }
                    }
                }
            }
        }

        overlays()

        selectedLockupMenu?.let { item ->
            TvSelectedLockupDialogHost(
                item = item,
                viewModel = viewModel,
                onDismiss = { selectedLockupMenu = null },
            )
        }

        TvStatusToastHost(
            viewModel = viewModel,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = TvMetrics.ScreenHorizontalPadding),
        )
    }
}

@Composable
private fun TvSelectedLockupDialogHost(
    item: LockupUi,
    viewModel: AmuseicViewModel,
    onDismiss: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val targetId = item.id.ifBlank { item.catalogId }
    val kind = item.kind.lowercase()
    val isSong = kind == "songs" || kind == "library-songs"
    val isVideo = isMusicVideoKind(kind)
    val isStation = kind == "stations" || item.routePath.startsWith("/station/")
    val isAlbumOrPlaylist = kind == "albums" ||
        kind == "library-albums" ||
        kind == "playlists" ||
        kind == "library-playlists"
    val isArtist = kind == "artists" || kind == "library-artists"
    val cachedTracks = item.routePath
        .takeIf { it.isNotBlank() }
        ?.let { state.pages[it]?.tracks }
        .orEmpty()
    val trackObj = if ((isSong || isVideo) && targetId.isNotBlank()) {
        TrackUi(
            id = targetId,
            kind = item.kind.ifBlank { "songs" },
            title = item.title,
            artist = item.subtitle,
            album = "",
            artworkUrl = item.artworkUrl,
            durationMs = 0L,
            bgColor = item.bgColor,
            isExplicit = item.isExplicit,
            catalogId = item.catalogId,
            inLibrary = item.inLibrary,
            isFavorited = item.isFavorited,
        )
    } else {
        null
    }
    val isPinned = targetId.isNotBlank() && state.pins.any { it.id == targetId }
    TvLockupOptionsDialog(
        item = item,
        isPinned = isPinned,
        onDismiss = onDismiss,
        onOpen = item.routePath.takeIf { it.isNotBlank() }?.let { route ->
            { viewModel.navigateTo(route) }
        },
        onPlayNow = when {
            isVideo -> ({ viewModel.playMusicVideo(item) })
            trackObj != null -> ({ viewModel.playTrack(trackObj) })
            isStation && targetId.isNotBlank() -> ({ viewModel.playStation(targetId, item.title) })
            isAlbumOrPlaylist && targetId.isNotBlank() -> ({
                viewModel.playContainer(item.kind, targetId, shuffled = false)
            })
            else -> null
        },
        onShuffle = if (isAlbumOrPlaylist && targetId.isNotBlank()) {
            { viewModel.playContainer(item.kind, targetId, shuffled = true) }
        } else {
            null
        },
        onPlayNext = when {
            trackObj != null -> ({ viewModel.playNext(trackObj) })
            isAlbumOrPlaylist && cachedTracks.isNotEmpty() -> ({ viewModel.playNextBatch(cachedTracks) })
            else -> null
        },
        onPlayLater = when {
            trackObj != null -> ({ viewModel.playLater(trackObj) })
            isAlbumOrPlaylist && cachedTracks.isNotEmpty() -> ({ viewModel.playLaterBatch(cachedTracks) })
            else -> null
        },
        onAddToPlaylist = trackObj?.let { t -> { viewModel.openPlaylistPicker(t) } },
        onToggleFavorite = if (targetId.isNotBlank() && (isSong || isVideo || isAlbumOrPlaylist || isArtist)) {
            { viewModel.toggleFavorite(item.kind, targetId, item.isFavorited) }
        } else {
            null
        },
        onToggleLibrary = if (targetId.isNotBlank() && (isSong || isVideo || isAlbumOrPlaylist)) {
            {
                if (item.inLibrary) {
                    viewModel.removeFromLibrary(item.kind, targetId)
                } else {
                    viewModel.addToLibrary(item.kind, targetId)
                }
            }
        } else {
            null
        },
        onTogglePin = if (state.isAuthenticated && targetId.isNotBlank() && (isAlbumOrPlaylist || isArtist)) {
            { viewModel.togglePin(targetId) }
        } else {
            null
        },
        onDownload = when {
            trackObj != null -> ({ viewModel.downloadTracks(listOf(trackObj)) })
            isAlbumOrPlaylist && targetId.isNotBlank() -> ({ viewModel.downloadContainer(item.kind, targetId) })
            else -> null
        },
        onCreateStation = if (targetId.isNotBlank() && (isSong || isAlbumOrPlaylist || isArtist)) {
            { viewModel.createStation(targetId, item.kind) }
        } else {
            null
        },
        onSuggestLess = if (targetId.isNotBlank() && (isSong || isAlbumOrPlaylist || isArtist)) {
            { viewModel.suggestLess(item.kind, targetId) }
        } else {
            null
        },
    )
}

@Composable
private fun TvStatusToastHost(
    viewModel: AmuseicViewModel,
    modifier: Modifier = Modifier,
) {
    val toastState by remember(viewModel) {
        viewModel.uiState
            .map { it.statusMessage to it.settings.reducedMotion }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = viewModel.uiState.value.let { it.statusMessage to it.settings.reducedMotion },
    )
    val (status, reducedMotion) = toastState
    val palette = LocalTvPalette.current

    LaunchedEffect(status) {
        if (status != null) {
            delay(3200L)
            viewModel.dismissStatusMessage()
        }
    }

    AnimatedVisibility(
        visible = !status.isNullOrBlank(),
        enter = if (reducedMotion) fadeIn() else fadeIn(tween(200)) + slideInVertically(tween(220)) { -it },
        exit = if (reducedMotion) fadeOut() else fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clip(TvShapes.Pill)
                .background(palette.surfaceHigh.copy(alpha = 0.96f))
                .border(1.dp, palette.primary.copy(alpha = 0.45f), TvShapes.Pill)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = AmuseicIcons.Info,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = status.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = palette.onSurface,
            )
        }
    }
}
