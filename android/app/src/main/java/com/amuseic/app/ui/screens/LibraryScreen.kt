package com.amuseic.app.ui.screens

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.ConcertLocationUi
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.PinUi
import com.amuseic.app.bridge.RecentSearchItemUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.SearchSuggestionUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveMorphIconButton
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.FloatingTopBarAccountButton
import com.amuseic.app.ui.components.ShelfSection
import com.amuseic.app.ui.components.SquareArtworkTile
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.tv.TvLibraryScreen
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Floating M3E TopMobileHeader is 8dp + 48dp + 8dp = 64dp; give 72dp top padding so content rests cleanly beneath the floating pill.
private data class LibraryCategory(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val LibraryCategories = listOf(
    LibraryCategory("/library/all-playlists", R.string.ase_web_music_library_playlists, AmuseicIcons.Playlists),
    LibraryCategory("/library/artist/all", R.string.ase_web_music_sidebar_artists, AmuseicIcons.Artists),
    LibraryCategory("/library/albums", R.string.ase_web_music_sidebar_album, AmuseicIcons.Albums),
    LibraryCategory("/library/songs", R.string.ase_web_music_sidebar_songs, AmuseicIcons.Songs),
    LibraryCategory("/library/made-for-you", R.string.ase_web_music_madeforyou, AmuseicIcons.MadeForYou),
    LibraryCategory("/library/downloaded", R.string.amuseic_offline_downloaded, AmuseicIcons.Downloaded),
    LibraryCategory("/library/music-videos", R.string.ase_web_music_sidebar_musicvideos, AmuseicIcons.MusicVideos),
    LibraryCategory("/library/composers", R.string.amuseic_library_composers, AmuseicIcons.Composers),
    LibraryCategory("/library/genres", R.string.amuseic_library_genres, AmuseicIcons.Genres),
    LibraryCategory("/library/compilations", R.string.amuseic_library_compilations, AmuseicIcons.Compilations),
    LibraryCategory("/library/tv-and-movies", R.string.amuseic_library_tvandmovies, AmuseicIcons.TvMovies),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    page: RoutePageUi?,
    isAuthenticated: Boolean = true,
    authResolved: Boolean = true,
    loading: Boolean = false,
    syncStage: String = "idle",
    pins: List<PinUi> = emptyList(),
    libraryVisibleSections: List<String> = emptyList(),
    librarySectionOrder: List<String> = emptyList(),
    onCollapseFractionChange: (Float) -> Unit = {},
    onRefresh: () -> Unit = {},
    onSignInClick: () -> Unit = {},
    onCategoryClick: (String) -> Unit,
    onNewPlaylistClick: () -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onPinClick: (PinUi) -> Unit = {},
    onMovePin: (id: String, toIndex: Int) -> Unit = { _, _ -> },
    onUpdatePinAction: (id: String, action: String) -> Unit = { _, _ -> },
    onUnpin: (String) -> Unit = {},
    tvState: AmuseicUiState? = null,
    tvViewModel: AmuseicViewModel? = null,
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current && tvState != null && tvViewModel != null) {
        TvLibraryScreen(
            isAuthenticated = tvState.isAuthenticated,
            authResolved = tvState.authResolved,
            pages = tvState.pages,
            loadingRoutes = tvState.loadingRoutes,
            pins = tvState.pins,
            playbackHistory = tvState.playbackHistory,
            downloadedTrackIds = tvState.downloadedTrackIds,
            settings = tvState.settings,
            syncStage = tvState.syncStage,
            currentTrackId = tvState.nowPlaying?.track?.id,
            librarySongsHasMore = tvState.librarySongsHasMore,
            librarySongsLoadingMore = tvState.librarySongsLoadingMore,
            librarySongsSortKey = tvState.librarySongsSortKey,
            librarySongsSortAsc = tvState.librarySongsSortAsc,
            onSignInClick = onSignInClick,
            onPrefetchRoute = tvViewModel::prefetchRoute,
            onSync = tvViewModel::requestLibrarySync,
            onPlayLibrarySongsShuffled = { tvViewModel.playLibrarySongsShuffled("Songs") },
            onCycleSongsSort = {
                val nextKey = when (tvState.librarySongsSortKey) {
                    "title" -> "artist"
                    "artist" -> "album"
                    "album" -> "dateAdded"
                    else -> "title"
                }
                tvViewModel.loadLibrarySongsWindow(0, nextKey, nextKey != "dateAdded")
            },
            onCycleAlbumsSort = {
                val nextKey = when (tvState.settings.albumsSortKey) {
                    "title" -> "artist"
                    "artist" -> "date_added"
                    else -> "title"
                }
                tvViewModel.updateSettings(albumsSortKey = nextKey, albumsSortAsc = nextKey != "date_added")
            },
            onLoadMoreSongs = {
                tvViewModel.loadLibrarySongsWindow(
                    offset = tvState.pages["/library/songs"]?.tracks?.size ?: 0,
                    sortKey = tvState.librarySongsSortKey,
                    ascending = tvState.librarySongsSortAsc,
                )
            },
            onPlayAll = tvViewModel::playAll,
            onPlayShuffled = tvViewModel::playShuffled,
            onPinClick = onPinClick,
            onNavigate = onCategoryClick,
            onOpenLockup = onItemClick,
            onPlayTrack = tvViewModel::playTrack,
            onOpenTrackMenu = { track -> tvViewModel.openTrackMenu(track, null) },
        )
        return
    }
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val recentItems = page?.shelves?.firstOrNull()?.items.orEmpty()
    val recentPairs = remember(recentItems) { recentItems.chunked(2) }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val collapseRangePx = with(density) { 56.dp.toPx() }
    val collapseFraction by remember(listState, collapseRangePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(collapseFraction) {
        onCollapseFractionChange(collapseFraction)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pullState = rememberPullToRefreshState()
    val isRefreshing = loading && recentItems.isNotEmpty()
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarTop + 64.dp),
            )
        },
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = navBarBottom + 184.dp),
        ) {
            if (isActivelySyncing(syncStage)) {
                item(key = "library_sync_pill") {
                    Box(modifier = Modifier.padding(start = HorizontalGutter, end = HorizontalGutter, bottom = 12.dp)) {
                        LibrarySyncPill(syncStage = syncStage)
                    }
                }
            }

            if (pins.isNotEmpty()) {
                item(key = "library_pinned_grid") {
                    var editingPins by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pinned",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.systemPrimary,
                        )
                        TextButton(onClick = { editingPins = !editingPins }) {
                            Text(if (editingPins) "Done" else "Edit")
                        }
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val shownPins = remember(pins) { pins.take(9) }
                        val pinRows = remember(shownPins) { shownPins.chunked(3) }
                        pinRows.forEachIndexed { rowIdx, rowPins ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowPins.forEachIndexed { colIdx, pin ->
                                    val pinIndex = rowIdx * 3 + colIdx
                                    val isArtistPin = pin.kind == "artists" || pin.kind == "library-artists"
                                    var pinMenuOpen by remember(pin.id) { mutableStateOf(false) }
                                    Box(modifier = Modifier.weight(1f)) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (editingPins) pinMenuOpen = true else onPinClick(pin)
                                            },
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        AsyncImage(
                                            model = pin.artworkUrl,
                                            contentDescription = pin.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(if (isArtistPin) CircleShape else RoundedCornerShape(14.dp))
                                                .background(colors.playerMissingArtworkBg),
                                        )
                                        Text(
                                            text = pin.title,
                                            fontSize = 13.sp,
                                            lineHeight = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.systemPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (pin.subtitle.isNotBlank()) {
                                            Text(
                                                text = pin.subtitle,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.sp,
                                                color = colors.systemSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = pinMenuOpen,
                                        onDismissRequest = { pinMenuOpen = false },
                                    ) {
                                        if (pinIndex > 0) {
                                            DropdownMenuItem(
                                                text = { Text("Move earlier") },
                                                onClick = {
                                                    pinMenuOpen = false
                                                    onMovePin(pin.id, pinIndex - 1)
                                                },
                                            )
                                        }
                                        if (pinIndex < shownPins.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text("Move later") },
                                                onClick = {
                                                    pinMenuOpen = false
                                                    onMovePin(pin.id, pinIndex + 1)
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Tap action: Open") },
                                            onClick = {
                                                pinMenuOpen = false
                                                onUpdatePinAction(pin.id, "open")
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Tap action: Play") },
                                            onClick = {
                                                pinMenuOpen = false
                                                onUpdatePinAction(pin.id, "play")
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Unpin") },
                                            onClick = {
                                                pinMenuOpen = false
                                                onUnpin(pin.id)
                                            },
                                        )
                                    }
                                    }
                                }
                                repeat(3 - rowPins.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }

            item(key = "library_categories_segmented") {
                Column(
                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val visibleCategories = remember(libraryVisibleSections, librarySectionOrder) {
                        val keyToRoute = mapOf(
                            "artists" to "/library/artist/all",
                            "albums" to "/library/albums",
                            "songs" to "/library/songs",
                            "made_for_you" to "/library/made-for-you",
                            "downloaded" to "/library/downloaded",
                            "music_videos" to "/library/music-videos",
                            "composers" to "/library/composers",
                            "genres" to "/library/genres",
                            "compilations" to "/library/compilations",
                            "tv_and_movies" to "/library/tv-and-movies",
                        )
                        val normalizeRoute: (String) -> String = { key ->
                            keyToRoute[key] ?: key
                        }
                        val byRoute = LibraryCategories.associateBy { it.route }
                        val normalizedOrder = librarySectionOrder.map(normalizeRoute)
                        val ordered = if (normalizedOrder.isNotEmpty()) {
                            val head = normalizedOrder.mapNotNull { byRoute[it] }
                            val headRoutes = head.map { it.route }.toSet()
                            head + LibraryCategories.filter { it.route !in headRoutes }
                        } else {
                            LibraryCategories
                        }
                        if (libraryVisibleSections.isNotEmpty()) {
                            val vis = libraryVisibleSections.map(normalizeRoute).toSet() + "/library/all-playlists"
                            ordered.filter { it.route in vis }.ifEmpty { ordered }
                        } else {
                            ordered
                        }
                    }
                    visibleCategories.forEachIndexed { idx, cat ->
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = visibleCategories.size,
                            onClick = { onCategoryClick(cat.route) },
                            containerColor = colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.secondaryContainer,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = cat.icon,
                                            contentDescription = null,
                                            tint = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = amuseicString(cat.labelRes),
                                    fontSize = 16.5.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = AmuseicIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.systemTertiary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (authResolved && !isAuthenticated && recentItems.isEmpty()) {
                item(key = "library_sign_in_card") {
                    Spacer(modifier = Modifier.height(22.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = amuseicString(R.string.ase_web_music_your_library),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.systemPrimary,
                            )
                            Text(
                                text = "Sign in to Apple Music to access your playlists, albums, songs, and pinned items across devices.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.systemSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            ExpressiveActionPill(
                                label = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                                onClick = onSignInClick,
                                height = 46.dp,
                            )
                        }
                    }
                }
            } else if ((!authResolved || loading) && recentItems.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(
                            modifier = Modifier.size(44.dp),
                            contained = true,
                        )
                    }
                }
            } else if (recentItems.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(28.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCategoryClick("/library/recently-added") }
                            .padding(horizontal = HorizontalGutter),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = amuseicString(R.string.ase_web_music_sidebar_recentlyadded),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.systemPrimary,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AmuseicIcons.ChevronRight,
                                    contentDescription = "See all",
                                    tint = colors.systemPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                items(
                    items = recentPairs,
                    key = { pair -> "recent_${pair.first().id}_${pair.first().title}_${pair.last().id}" },
                    contentType = { "recent_pair" },
                ) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        for (item in pair) {
                            SquareArtworkTile(
                                item = item,
                                onClick = { onItemClick(item) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

internal fun isActivelySyncing(syncStage: String): Boolean =
    syncStage.isNotBlank() && syncStage.lowercase() !in setOf("idle", "ready", "done", "complete", "error")

@Composable
internal fun LibrarySyncPill(syncStage: String) {
    val colorScheme = MaterialTheme.colorScheme
    val label = when (syncStage.lowercase()) {
        "songs" -> "Syncing songs…"
        "albums" -> "Syncing albums…"
        "playlists" -> "Syncing playlists…"
        "artists" -> "Syncing artists…"
        else -> "Syncing library…"
    }
    Surface(
        shape = CircleShape,
        color = colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExpressiveLoadingIndicator(
                modifier = Modifier.size(16.dp),
                color = colorScheme.onPrimaryContainer,
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onPrimaryContainer,
            )
        }
    }
}

