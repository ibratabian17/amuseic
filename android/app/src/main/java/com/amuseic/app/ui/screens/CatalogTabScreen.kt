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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.amuseic.app.tv.TvCatalogScreen
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Floating M3E TopMobileHeader is 8dp + 48dp + 8dp = 64dp; give 72dp top padding so content rests cleanly beneath the floating pill.
private val ChartKinds = listOf(
    "" to "All charts",
    "top-songs" to "Top songs",
    "top-albums" to "Top albums",
    "top-playlists" to "Top playlists",
    "top-music-videos" to "Music videos",
    "city-charts" to "City charts",
    "daily-top-100" to "Daily Top 100",
)

private val ChartGenres = listOf(
    "" to "All genres",
    "14" to "Pop",
    "18" to "Hip-Hop/Rap",
    "15" to "R&B/Soul",
    "21" to "Rock",
    "7" to "Electronic",
    "20" to "Alternative",
    "51" to "K-Pop",
    "27" to "J-Pop",
    "11" to "Jazz",
    "5" to "Classical",
    "100020" to "Indie",
)

private val ConcertDatePresets = listOf(
    "" to "All dates",
    "today" to "Today",
    "tomorrow" to "Tomorrow",
    "this-weekend" to "This weekend",
    "next-weekend" to "Next weekend",
    "this-month" to "This month",
)

private fun parseQueryParam(route: String, key: String): String {
    val q = route.substringAfter("?", "")
    if (q.isEmpty()) return ""
    val raw = q.split("&")
        .firstOrNull { it.startsWith("$key=") }
        ?.substringAfter("=")
        .orEmpty()
    return if (raw.isEmpty()) "" else runCatching {
        java.net.URLDecoder.decode(raw, "UTF-8")
    }.getOrDefault(raw)
}

private fun dateBucketForUnix(unixSec: Long, nowSec: Long): String {
    if (unixSec <= 0L) return "Earlier"
    val diffDays = ((nowSec - unixSec).coerceAtLeast(0L)) / 86_400L
    return when {
        diffDays < 1L -> "Today"
        diffDays < 2L -> "Yesterday"
        diffDays < 7L -> "This week"
        diffDays < 30L -> "This month"
        else -> "Earlier"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CatalogTabScreen(
    route: String,
    fallbackTitle: String,
    page: RoutePageUi?,
    loading: Boolean,
    error: String?,
    showSignInCard: Boolean,
    currentTrackId: String?,
    syncStage: String = "idle",
    librarySongsHasMore: Boolean = false,
    librarySongsLoadingMore: Boolean = false,
    librarySongsSortKey: String = "title",
    librarySongsSortAsc: Boolean = true,
    albumsSortKey: String = "title",
    albumsSortAsc: Boolean = true,
    onCollapseFractionChange: (Float) -> Unit = {},
    onRetry: () -> Unit,
    onSignInClick: () -> Unit,
    onBrowseNewClick: () -> Unit,
    onChartFilterChange: (kind: String, genreId: String) -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onSeeAllClick: (String) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    onPlayAll: ((List<TrackUi>) -> Unit)? = null,
    onPlayShuffled: ((List<TrackUi>) -> Unit)? = null,
    onPlayLibrarySongsShuffled: (() -> Unit)? = null,
    songUploadCurrent: Int = 0,
    songUploadTotal: Int = 0,
    librarySongFilterResults: List<TrackUi> = emptyList(),
    libraryArtistFilterIds: Set<String> = emptySet(),
    onFindLibrarySongs: (String) -> Unit = {},
    onFindLibraryArtists: (String) -> Unit = {},
    onLibrarySongsSortChange: (key: String, ascending: Boolean) -> Unit = { _, _ -> },
    onAlbumsSortChange: (key: String, ascending: Boolean) -> Unit = { _, _ -> },
    onLoadMoreLibrarySongs: () -> Unit = {},
    onNewPlaylistClick: (() -> Unit)? = null,
    onNewFolderClick: (() -> Unit)? = null,
    onPlayStation: ((LockupUi) -> Unit)? = null,
    concertLocations: List<ConcertLocationUi> = emptyList(),
    concertLocationsLoading: Boolean = false,
    onSearchConcertLocations: (String) -> Unit = {},
    onClearConcertLocations: () -> Unit = {},
    onConcertFilterChange: (geoHash: String, locName: String, datePreset: String, genreId: String) -> Unit = { _, _, _, _ -> },
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
    downloadedTrackIds: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current) {
        TvCatalogScreen(
            title = fallbackTitle,
            page = page,
            isLoading = loading,
            error = error,
            showSignInCard = showSignInCard,
            currentTrackId = currentTrackId,
            downloadedTrackIds = downloadedTrackIds,
            animatedArtEnabled = animatedArt,
            onRetry = onRetry,
            onSignInClick = onSignInClick,
            onBrowseNewClick = onBrowseNewClick,
            onOpenLockup = onItemClick,
            onSeeAll = onSeeAllClick,
            onPlayAll = { tracks -> onPlayAll?.invoke(tracks) },
            onPlayShuffled = { tracks -> onPlayShuffled?.invoke(tracks) },
            onPlayTrack = onTrackClick,
            onOpenTrackMenu = onTrackMoreClick,
        )
        return
    }
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val gridCols = 2
    val cleanRoute = route.substringBefore("?").trimEnd('/')
    val isRootTab = cleanRoute == "/home" || cleanRoute == "/new" || cleanRoute == "/radio"
    val isCharts = cleanRoute == "/charts"
    val isConcerts = cleanRoute == "/concerts"
    val isReplay = cleanRoute == "/replay"
    val isLibrarySongs = cleanRoute == "/library/songs"
    val isLibraryPlaylists = cleanRoute == "/library/all-playlists"
    val isLibraryPlaylistFolder = cleanRoute.startsWith("/library/playlist-folder/")
    val isLibraryArtists = cleanRoute == "/library/artist/all"
    val isLibrarySimpleList = cleanRoute == "/library/genres" || cleanRoute == "/library/composers"
    val isRecentlyAdded = cleanRoute == "/library/recently-added"
    val isLibraryGridRoute = cleanRoute == "/library/albums" ||
        cleanRoute == "/library/recently-added" ||
        cleanRoute == "/library/downloaded" ||
        cleanRoute == "/library/made-for-you" ||
        cleanRoute == "/library/compilations" ||
        cleanRoute == "/library/music-videos" ||
        cleanRoute == "/library/tv-and-movies"
    val isLibraryList = cleanRoute.startsWith("/library/")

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

    var libraryFilter by rememberSaveable(cleanRoute) { mutableStateOf("") }
    LaunchedEffect(libraryFilter, isLibrarySongs, isLibraryArtists) {
        if (isLibrarySongs) {
            onFindLibrarySongs(libraryFilter)
        } else if (isLibraryArtists) {
            onFindLibraryArtists(libraryFilter)
        }
    }
    var favoritesOnly by rememberSaveable(cleanRoute) { mutableStateOf(false) }
    var playlistScope by rememberSaveable(cleanRoute) { mutableStateOf("all") }
    var showChartKindPicker by remember { mutableStateOf(false) }
    var showChartGenrePicker by remember { mutableStateOf(false) }
    var showConcertLocationPicker by remember { mutableStateOf(false) }
    var showConcertDatePicker by remember { mutableStateOf(false) }
    var showConcertGenrePicker by remember { mutableStateOf(false) }
    var showSongSortPicker by remember { mutableStateOf(false) }

    val displayedTracks = remember(
        page?.tracks,
        libraryFilter,
        favoritesOnly,
        isLibraryList,
        isLibrarySongs,
        librarySongFilterResults,
    ) {
        val base = if (isLibrarySongs && libraryFilter.isNotBlank() && librarySongFilterResults.isNotEmpty()) {
            librarySongFilterResults
        } else {
            page?.tracks.orEmpty()
        }
        val afterFav = if (isLibraryList && favoritesOnly) base.filter { it.isFavorited } else base
        if (isLibraryList && libraryFilter.isNotBlank() && !(isLibrarySongs && librarySongFilterResults.isNotEmpty())) {
            val q = libraryFilter.trim().lowercase()
            afterFav.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        } else {
            afterFav
        }
    }

    val isLibraryAlbums = cleanRoute == "/library/albums"
    val filteredShelves = remember(page?.shelves, libraryFilter, favoritesOnly, playlistScope, isLibraryList, isLibraryPlaylists, isLibraryAlbums, albumsSortKey, albumsSortAsc) {
        val baseShelves = page?.shelves.orEmpty()
        if (!isLibraryList) return@remember baseShelves
        val q = libraryFilter.trim().lowercase()
        baseShelves.mapNotNull { shelf ->
            val filteredItems = shelf.items.filter { item ->
                val matchesFav = !favoritesOnly || item.isFavorited
                val matchesScope = !isLibraryPlaylists || when (playlistScope) {
                    "yours" -> item.canEdit || item.isFolder
                    "apple" -> !item.canEdit && !item.isFolder
                    else -> true
                }
                val matchesQ = q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.subtitle.lowercase().contains(q)
                matchesFav && matchesScope && matchesQ
            }
            val items = if (isLibraryAlbums && filteredItems.size >= 2) {
                val comparator = when (albumsSortKey) {
                    "artist" -> compareBy<LockupUi> { it.subtitle.lowercase() }.thenBy { it.title.lowercase() }
                    "recent" -> compareBy<LockupUi> { it.id }
                    else -> compareBy<LockupUi> { it.title.lowercase() }
                }
                if (albumsSortAsc) filteredItems.sortedWith(comparator) else filteredItems.sortedWith(comparator.reversed())
            } else {
                filteredItems
            }
            val tracks = shelf.tracks.filter { t ->
                val matchesFav = !favoritesOnly || t.isFavorited
                val matchesQ = q.isEmpty() ||
                    t.title.lowercase().contains(q) ||
                    t.artist.lowercase().contains(q)
                matchesFav && matchesQ
            }
            if (items.isEmpty() && tracks.isEmpty()) null else shelf.copy(items = items, tracks = tracks)
        }
    }

    val recentlyAddedGroups = remember(filteredShelves, isRecentlyAdded) {
        if (!isRecentlyAdded) return@remember emptyList<Pair<String, List<LockupUi>>>()
        val allItems = filteredShelves.flatMap { it.items }
        val hasTimestamps = allItems.any { it.dateAddedUnix > 0L }
        if (!hasTimestamps) return@remember emptyList()
        val nowSec = System.currentTimeMillis() / 1000L
        val order = listOf("Today", "Yesterday", "This week", "This month", "Earlier")
        val grouped = allItems.groupBy { dateBucketForUnix(it.dateAddedUnix, nowSec) }
        order.mapNotNull { bucket ->
            grouped[bucket]?.takeIf { it.isNotEmpty() }?.let { bucket to it }
        }
    }

    val replaySummary = remember(isReplay, page?.replaySummaryJson) {
        val raw = page?.replaySummaryJson
        if (!isReplay || raw.isNullOrBlank()) null
        else runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }
    val playlistItems = remember(filteredShelves, isLibraryPlaylists, isLibraryPlaylistFolder) {
        if (isLibraryPlaylists || isLibraryPlaylistFolder) filteredShelves.flatMap { it.items } else emptyList()
    }
    val artistItems = remember(filteredShelves, isLibraryArtists) {
        if (isLibraryArtists) filteredShelves.flatMap { it.items } else emptyList()
    }
    val simpleListRows = remember(filteredShelves, isLibrarySimpleList) {
        if (isLibrarySimpleList) filteredShelves.flatMap { it.items } else emptyList()
    }
    val useCompactListArrangement = isLibraryPlaylists ||
        isLibraryPlaylistFolder ||
        isLibraryArtists ||
        isLibrarySimpleList ||
        displayedTracks.isNotEmpty() ||
        (isLibraryGridRoute && filteredShelves.any { it.tracks.isNotEmpty() })

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pullState = rememberPullToRefreshState()
    val isRefreshing = loading && page != null
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRetry,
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
            verticalArrangement = if (useCompactListArrangement) Arrangement.Top else Arrangement.spacedBy(28.dp),
        ) {
            val sectionGapMod = if (useCompactListArrangement) Modifier.padding(bottom = 28.dp) else Modifier
            if (!isRootTab) {
                item {
                    Column(
                        modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = page?.title?.ifBlank { fallbackTitle } ?: fallbackTitle,
                            style = MaterialTheme.typography.headlineLargeEmphasized,
                            color = colors.systemPrimary,
                        )
                        if (!showSignInCard && page?.subtitle?.isNotBlank() == true) {
                            Text(
                                text = page.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.systemSecondary,
                            )
                        }
                        if (isLibraryList && isActivelySyncing(syncStage)) {
                            LibrarySyncPill(syncStage = syncStage)
                        }
                    }
                }
            } else if (!showSignInCard && page?.subtitle?.isNotBlank() == true) {
                item {
                    Text(
                        text = page.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.systemSecondary,
                        modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                    )
                }
            }

            if (isCharts) {
                val activeKind = parseQueryParam(route, "kind")
                val activeGenre = parseQueryParam(route, "genreId")
                val activeKindLabel = ChartKinds.firstOrNull { it.first == activeKind }?.second ?: "All charts"
                val activeGenreLabel = ChartGenres.firstOrNull { it.first == activeGenre }?.second ?: "All genres"
                item(key = "charts_filter_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilterPickerTrigger(
                            label = activeKindLabel,
                            onClick = { showChartKindPicker = true },
                            modifier = Modifier.weight(1f),
                        )
                        FilterPickerTrigger(
                            label = activeGenreLabel,
                            onClick = { showChartGenrePicker = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (isConcerts) {
                val activeGeo = parseQueryParam(route, "geo")
                val activeLoc = parseQueryParam(route, "loc")
                val activeDate = parseQueryParam(route, "date")
                val activeGenre = parseQueryParam(route, "genre")
                val activeLocationLabel = when {
                    activeLoc.isNotBlank() -> activeLoc
                    activeGeo == "global" -> "All cities"
                    activeGeo.isNotBlank() -> activeGeo
                    else -> "All cities"
                }
                val activeDateLabel = ConcertDatePresets.firstOrNull { it.first == activeDate }?.second ?: "All dates"
                val activeGenreLabel = ChartGenres.firstOrNull { it.first == activeGenre }?.second ?: "All genres"
                item(key = "concerts_filter_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterPickerTrigger(
                            label = activeLocationLabel,
                            onClick = { showConcertLocationPicker = true },
                            modifier = Modifier.weight(1f),
                        )
                        FilterPickerTrigger(
                            label = activeDateLabel,
                            onClick = { showConcertDatePicker = true },
                            modifier = Modifier.weight(1f),
                        )
                        FilterPickerTrigger(
                            label = activeGenreLabel,
                            onClick = { showConcertGenrePicker = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (replaySummary != null) {
                val totalMin = replaySummary["totalMinutes"]?.jsonPrimitive?.intOrNull ?: 0
                val songsCnt = replaySummary["songsCount"]?.jsonPrimitive?.intOrNull ?: 0
                val artistsCnt = replaySummary["artistsCount"]?.jsonPrimitive?.intOrNull ?: 0
                val albumsCnt = replaySummary["albumsCount"]?.jsonPrimitive?.intOrNull ?: 0
                if (totalMin > 0 || songsCnt > 0 || artistsCnt > 0 || albumsCnt > 0) {
                    item {
                        ReplaySummaryCard(
                            minutes = totalMin,
                            songs = songsCnt,
                            artists = artistsCnt,
                            albums = albumsCnt,
                            modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                        )
                    }
                }
            }

            if (isLibraryList && page != null && (isLibrarySongs || page.tracks.isNotEmpty() || page.shelves.isNotEmpty())) {
                item {
                    Column(
                        modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = AmuseicIcons.SearchOutlined,
                                        contentDescription = null,
                                        tint = colors.systemSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (libraryFilter.isEmpty()) {
                                            Text(
                                                text = "Find in library",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.systemSecondary,
                                            )
                                        }
                                        BasicTextField(
                                            value = libraryFilter,
                                            onValueChange = { libraryFilter = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = colors.systemPrimary,
                                                fontSize = 15.sp,
                                            ),
                                            cursorBrush = SolidColor(colors.accent),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    val motionScheme = MaterialTheme.motionScheme
                                    AnimatedVisibility(
                                        visible = libraryFilter.isNotEmpty(),
                                        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                                        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                                    ) {
                                        Icon(
                                            imageVector = AmuseicIcons.Close,
                                            contentDescription = "Clear",
                                            tint = colors.systemSecondary,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { libraryFilter = "" },
                                        )
                                    }
                                }
                            }

                            ExpressiveMorphIconButton(
                                icon = if (favoritesOnly) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                contentDescription = "Favorites only",
                                onClick = { favoritesOnly = !favoritesOnly },
                                active = favoritesOnly,
                                size = 48.dp,
                                iconSize = 20.dp,
                                containerColor = colorScheme.surfaceContainerHigh,
                                activeContainerColor = colors.favoriteColor.copy(alpha = 0.22f),
                                contentColor = colors.systemSecondary,
                                activeContentColor = colors.favoriteColor,
                            )
                        }

                        if (isLibraryPlaylists) {
                            ExpressiveConnectedButtonGroup(
                                options = listOf("all" to "All", "yours" to "Yours", "apple" to "Apple Music"),
                                selected = playlistScope,
                                onSelect = { playlistScope = it },
                            )
                        }

                        if (isLibraryAlbums) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ExpressiveConnectedButtonGroup(
                                        options = listOf("title" to "Title", "artist" to "Artist", "recent" to "Recent"),
                                        selected = albumsSortKey,
                                        onSelect = { key ->
                                            val nextAsc = if (key == albumsSortKey) !albumsSortAsc else true
                                            onAlbumsSortChange(key, nextAsc)
                                        },
                                    )
                                }
                                TextButton(
                                    onClick = { onAlbumsSortChange(albumsSortKey, !albumsSortAsc) },
                                ) {
                                    Text(if (albumsSortAsc) "↑" else "↓")
                                }
                            }
                        }

                        if (isLibrarySongs) {
                            val activeSortLabel = LibrarySongSortOptions
                                .firstOrNull { it.first == librarySongsSortKey }?.second ?: "Title"
                            FilterPickerTrigger(
                                label = "Sort: $activeSortLabel ${if (librarySongsSortAsc) "↑" else "↓"}",
                                onClick = { showSongSortPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (songUploadTotal > 0) {
                                Text(
                                    text = amuseicString(
                                        R.string.amuseic_songupload_progress,
                                        "current" to songUploadCurrent,
                                        "total" to songUploadTotal,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }

                            if (displayedTracks.isNotEmpty() && onPlayAll != null && onPlayShuffled != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ExpressiveActionPill(
                                        label = amuseicString(R.string.ase_web_music_play),
                                        icon = AmuseicIcons.Play,
                                        onClick = { onPlayAll(displayedTracks) },
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary,
                                        height = 48.dp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ExpressiveActionPill(
                                        label = amuseicString(R.string.ase_web_music_shuffle),
                                        icon = AmuseicIcons.Shuffle,
                                        onClick = {
                                            if (isLibrarySongs && libraryFilter.isBlank() && !favoritesOnly && onPlayLibrarySongsShuffled != null) {
                                                onPlayLibrarySongsShuffled()
                                            } else {
                                                onPlayShuffled(displayedTracks)
                                            }
                                        },
                                        containerColor = colorScheme.secondaryContainer,
                                        contentColor = colorScheme.onSecondaryContainer,
                                        height = 48.dp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showSignInCard) {
                item {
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
                            Icon(
                                painter = painterResource(R.drawable.ic_brand_apple_music_logo),
                                contentDescription = amuseicString(R.string.ase_web_music_applemusic),
                                tint = colors.systemPrimary,
                                modifier = Modifier.height(22.dp),
                            )
                            Text(
                                text = page?.editorialNotes?.ifBlank {
                                    amuseicString(R.string.amuseic_home_fallbackheadline)
                                } ?: amuseicString(R.string.amuseic_home_fallbackheadline),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.systemPrimary,
                            )
                            Text(
                                text = page?.subtitle?.ifBlank {
                                    amuseicString(R.string.amuseic_home_fallbacksubtitle)
                                } ?: amuseicString(R.string.amuseic_home_fallbacksubtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.systemSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ExpressiveActionPill(
                                    label = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                                    onClick = onSignInClick,
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary,
                                    height = 46.dp,
                                )
                                ExpressiveActionPill(
                                    label = amuseicString(R.string.ase_web_music_new_pageheader),
                                    onClick = onBrowseNewClick,
                                    containerColor = colorScheme.secondaryContainer,
                                    contentColor = colorScheme.onSecondaryContainer,
                                    height = 46.dp,
                                )
                            }
                        }
                    }
                }
            }

            if (loading && (page == null || (page.shelves.isEmpty() && page.tracks.isEmpty()))) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(
                            modifier = Modifier.size(48.dp),
                            contained = true,
                        )
                    }
                }
            } else if (error != null && page == null) {
                item {
                    ErrorState(message = error, onRetry = onRetry)
                }
            }

            if (page != null) {
                if (recentlyAddedGroups.isNotEmpty()) {
                    recentlyAddedGroups.forEach { (bucket, groupItems) ->
                        item(key = "bucket_$bucket") {
                            Text(
                                text = bucket,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.systemPrimary,
                                modifier = Modifier.padding(horizontal = HorizontalGutter),
                            )
                        }
                        items(
                            items = groupItems.chunked(gridCols),
                            key = { "${bucket}_${it.first().id}" },
                            contentType = { "grid_row" },
                        ) { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = HorizontalGutter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                for (item in rowItems) {
                                    SquareArtworkTile(
                                        item = item,
                                        onClick = { onItemClick(item) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                } else if (isLibraryPlaylists || isLibraryPlaylistFolder) {
                    val showNewRow = isLibraryPlaylists && onNewPlaylistClick != null && libraryFilter.isBlank()
                    val showNewFolderRow = isLibraryPlaylists && onNewFolderClick != null && libraryFilter.isBlank()
                    val headerRows = (if (showNewRow) 1 else 0) + (if (showNewFolderRow) 1 else 0)
                    val totalCount = playlistItems.size + headerRows
                    if (showNewRow) {
                        item(key = "library_new_playlist_row", contentType = "playlist_action_row") {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = HorizontalGutter)
                                    .padding(bottom = if (totalCount > 1) 3.dp else 0.dp),
                            ) {
                                ExpressiveSegmentedCard(
                                    index = 0,
                                    count = totalCount,
                                    onClick = onNewPlaylistClick,
                                    containerColor = colorScheme.primaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = colorScheme.primary,
                                            modifier = Modifier.size(56.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = AmuseicIcons.Add,
                                                    contentDescription = null,
                                                    tint = colorScheme.onPrimary,
                                                    modifier = Modifier.size(26.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = amuseicString(R.string.ase_web_music_contextualmenu_newplaylist),
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showNewFolderRow) {
                        item(key = "library_new_folder_row", contentType = "playlist_action_row") {
                            val folderIdx = if (showNewRow) 1 else 0
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = HorizontalGutter)
                                    .padding(bottom = if (folderIdx < totalCount - 1) 3.dp else 0.dp),
                            ) {
                                ExpressiveSegmentedCard(
                                    index = folderIdx,
                                    count = totalCount,
                                    onClick = onNewFolderClick,
                                    containerColor = colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = colorScheme.secondary,
                                            modifier = Modifier.size(56.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = AmuseicIcons.NewFolder,
                                                    contentDescription = null,
                                                    tint = colorScheme.onSecondary,
                                                    modifier = Modifier.size(24.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = "New playlist folder",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = playlistItems,
                        key = { idx, item -> "pl_${item.id}_$idx" },
                        contentType = { _, _ -> "playlist_row" },
                    ) { idx, item ->
                        val segIdx = idx + headerRows
                        Box(
                            modifier = Modifier
                                .padding(horizontal = HorizontalGutter)
                                .padding(bottom = if (idx < playlistItems.lastIndex) 3.dp else 0.dp),
                        ) {
                            ExpressiveSegmentedCard(
                                index = segIdx,
                                count = totalCount,
                                onClick = { onItemClick(item) },
                                containerColor = colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    AsyncImage(
                                        model = item.artworkUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = item.title,
                                            fontSize = 16.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.systemPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (item.subtitle.isNotBlank()) {
                                            Text(
                                                text = item.subtitle,
                                                fontSize = 13.5.sp,
                                                color = colors.systemSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = AmuseicIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.systemTertiary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                } else if (isLibraryArtists) {
                    itemsIndexed(
                        items = artistItems,
                        key = { idx, item -> "art_${item.id}_$idx" },
                        contentType = { _, _ -> "artist_row" },
                    ) { idx, item ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = HorizontalGutter)
                                .padding(bottom = if (idx < artistItems.lastIndex) 3.dp else 0.dp),
                        ) {
                            ExpressiveSegmentedCard(
                                index = idx,
                                count = artistItems.size,
                                onClick = { onItemClick(item) },
                                containerColor = colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    AsyncImage(
                                        model = item.artworkUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
                                    )
                                    Text(
                                        text = item.title,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.systemPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = AmuseicIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.systemTertiary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                } else if (isLibrarySimpleList) {
                    itemsIndexed(
                        items = simpleListRows,
                        key = { idx, item -> "sim_${item.id}_${item.title}_$idx" },
                        contentType = { _, _ -> "simple_row" },
                    ) { idx, item ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = HorizontalGutter)
                                .padding(bottom = if (idx < simpleListRows.lastIndex) 3.dp else 0.dp),
                        ) {
                            ExpressiveSegmentedCard(
                                index = idx,
                                count = simpleListRows.size,
                                onClick = { onItemClick(item) },
                                containerColor = colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.systemPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (item.subtitle.isNotBlank()) {
                                            Text(
                                                text = item.subtitle,
                                                fontSize = 13.sp,
                                                color = colors.systemSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = AmuseicIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = colors.systemTertiary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                } else if (isLibraryGridRoute) {
                    filteredShelves.forEach { shelf ->
                        if (shelf.title.isNotBlank() && filteredShelves.size > 1) {
                            item(key = "hdr_${shelf.id}") {
                                Text(
                                    text = shelf.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colors.systemPrimary,
                                    modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                                )
                            }
                        }
                        if (shelf.items.isNotEmpty()) {
                            items(
                                items = shelf.items.chunked(gridCols),
                                key = { "${shelf.id}_${it.first().id}_${it.first().title}" },
                                contentType = { "grid_row" },
                            ) { rowItems ->
                                Row(
                                    modifier = sectionGapMod
                                        .fillMaxWidth()
                                        .padding(horizontal = HorizontalGutter),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    for (item in rowItems) {
                                        SquareArtworkTile(
                                            item = item,
                                            onClick = { onItemClick(item) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                                }
                            }
                        } else if (shelf.tracks.isNotEmpty()) {
                            itemsIndexed(
                                items = shelf.tracks,
                                key = { idx, track -> "sh_${shelf.id}_trk_${track.id}_$idx" },
                                contentType = { _, _ -> "track_row" },
                            ) { idx, track ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = HorizontalGutter)
                                        .padding(bottom = if (idx < shelf.tracks.lastIndex) 4.dp else 28.dp),
                                ) {
                                    TrackRow(
                                        track = track,
                                        isCurrent = track.id == currentTrackId,
                                        onClick = { onTrackClick(track, shelf.tracks) },
                                        onMoreClick = { onTrackMoreClick(track) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val pageHeaderTitle = page.title.ifBlank { fallbackTitle }
                    items(filteredShelves, key = { it.id }, contentType = { it.kind }) { shelf ->
                        Box(modifier = sectionGapMod) {
                            ShelfSection(
                                shelf = shelf,
                                currentTrackId = currentTrackId,
                                onItemClick = onItemClick,
                                onSeeAllClick = onSeeAllClick,
                                onTrackClick = onTrackClick,
                                onTrackMoreClick = onTrackMoreClick,
                                onPlayStation = onPlayStation,
                                animatedArt = animatedArt,
                                reducedMotion = reducedMotion,
                                hideHeader = !isRootTab && filteredShelves.size == 1 && shelf.title.equals(pageHeaderTitle, ignoreCase = true),
                            )
                        }
                    }
                }

                if (displayedTracks.isNotEmpty()) {
                    if (filteredShelves.isNotEmpty() && !isLibrarySongs) {
                        item(key = "catalog_songs_header") {
                            Text(
                                text = amuseicString(R.string.ase_web_music_sidebar_songs),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.systemPrimary,
                                modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                            )
                        }
                    }
                    itemsIndexed(
                        items = displayedTracks,
                        key = { idx, track -> "trk_${track.id}_$idx" },
                        contentType = { _, _ -> "track_row" },
                    ) { idx, track ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = HorizontalGutter)
                                .padding(bottom = if (idx < displayedTracks.lastIndex) 4.dp else 28.dp),
                        ) {
                            TrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                showDuration = isLibrarySongs,
                                onClick = { onTrackClick(track, displayedTracks) },
                                onMoreClick = { onTrackMoreClick(track) },
                            )
                        }
                    }
                    if (isLibrarySongs && (librarySongsHasMore || librarySongsLoadingMore) && libraryFilter.isBlank()) {
                        item(key = "load_more_library_songs") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (librarySongsLoadingMore) {
                                    ExpressiveLoadingIndicator(modifier = Modifier.size(34.dp))
                                } else {
                                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                                    FilledTonalButton(
                                        onClick = onLoadMoreLibrarySongs,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text("Load more songs", style = MaterialTheme.typography.labelLargeEmphasized)
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredShelves.isEmpty() && page.editorialNotes.isNotBlank()) {
                    item {
                        Text(
                            text = page.editorialNotes,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                        )
                    }
                } else if (isLibraryList && !loading && filteredShelves.isEmpty() && displayedTracks.isEmpty()) {
                    item(key = "library_empty_state") {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HorizontalGutter),
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (libraryFilter.isNotBlank()) {
                                        "No matches for \"$libraryFilter\""
                                    } else {
                                        page.subtitle.ifBlank { "Nothing here yet" }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.systemSecondary,
                                )
                                if (page.subtitle.contains("sign in", ignoreCase = true)) {
                                    ExpressiveActionPill(
                                        label = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                                        onClick = onSignInClick,
                                        height = 46.dp,
                                    )
                                } else if (libraryFilter.isBlank()) {
                                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                                    FilledTonalButton(
                                        onClick = onRetry,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text("Refresh", style = MaterialTheme.typography.labelLargeEmphasized)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (isCharts && showChartKindPicker) {
        val activeKind = parseQueryParam(route, "kind")
        val activeGenre = parseQueryParam(route, "genreId")
        SelectionPickerSheet(
            title = "Chart",
            options = ChartKinds,
            selectedKey = activeKind,
            onSelect = { key ->
                onChartFilterChange(key, activeGenre)
                showChartKindPicker = false
            },
            onDismiss = { showChartKindPicker = false },
        )
    }

    if (isCharts && showChartGenrePicker) {
        val activeKind = parseQueryParam(route, "kind")
        val activeGenre = parseQueryParam(route, "genreId")
        SelectionPickerSheet(
            title = "Genre",
            options = ChartGenres,
            selectedKey = activeGenre,
            onSelect = { gid ->
                onChartFilterChange(activeKind, gid)
                showChartGenrePicker = false
            },
            onDismiss = { showChartGenrePicker = false },
        )
    }

    if (isConcerts && showConcertLocationPicker) {
        val activeGeo = parseQueryParam(route, "geo")
        val activeDate = parseQueryParam(route, "date")
        val activeGenre = parseQueryParam(route, "genre")
        ConcertLocationPickerSheet(
            locations = concertLocations,
            loading = concertLocationsLoading,
            isGlobalSelected = activeGeo.isBlank() || activeGeo == "global",
            onSearch = onSearchConcertLocations,
            onSelectGlobal = {
                onConcertFilterChange("global", "", activeDate, activeGenre)
                onClearConcertLocations()
                showConcertLocationPicker = false
            },
            onSelectLocation = { loc ->
                onConcertFilterChange(loc.geohash, loc.name, activeDate, activeGenre)
                onClearConcertLocations()
                showConcertLocationPicker = false
            },
            onDismiss = {
                onClearConcertLocations()
                showConcertLocationPicker = false
            },
        )
    }

    if (isConcerts && showConcertDatePicker) {
        val activeGeo = parseQueryParam(route, "geo")
        val activeLoc = parseQueryParam(route, "loc")
        val activeDate = parseQueryParam(route, "date")
        val activeGenre = parseQueryParam(route, "genre")
        SelectionPickerSheet(
            title = "Dates",
            options = ConcertDatePresets,
            selectedKey = activeDate,
            onSelect = { preset ->
                onConcertFilterChange(activeGeo, activeLoc, preset, activeGenre)
                showConcertDatePicker = false
            },
            onDismiss = { showConcertDatePicker = false },
        )
    }

    if (isConcerts && showConcertGenrePicker) {
        val activeGeo = parseQueryParam(route, "geo")
        val activeLoc = parseQueryParam(route, "loc")
        val activeDate = parseQueryParam(route, "date")
        val activeGenre = parseQueryParam(route, "genre")
        SelectionPickerSheet(
            title = "Genre",
            options = ChartGenres,
            selectedKey = activeGenre,
            onSelect = { gid ->
                onConcertFilterChange(activeGeo, activeLoc, activeDate, gid)
                showConcertGenrePicker = false
            },
            onDismiss = { showConcertGenrePicker = false },
        )
    }

    if (isLibrarySongs && showSongSortPicker) {
        SelectionPickerSheet(
            title = "Sort songs",
            options = LibrarySongSortOptions.map { (k, label) ->
                k to if (librarySongsSortKey == k) {
                    "$label (${if (librarySongsSortAsc) "Ascending" else "Descending"})"
                } else {
                    label
                }
            },
            selectedKey = librarySongsSortKey,
            onSelect = { k ->
                val nextAsc = if (librarySongsSortKey == k) {
                    !librarySongsSortAsc
                } else {
                    k != "dateAdded"
                }
                onLibrarySongsSortChange(k, nextAsc)
                showSongSortPicker = false
            },
            onDismiss = { showSongSortPicker = false },
        )
    }
}

private val LibrarySongSortOptions = listOf(
    "title" to "Title",
    "artist" to "Artist",
    "album" to "Album",
    "dateAdded" to "Recently added",
    "time" to "Time",
)

