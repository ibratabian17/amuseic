package com.amuseic.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberBottomSheetState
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
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.PinUi
import com.amuseic.app.bridge.RecentSearchItemUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.SearchSuggestionUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveMorphIconButton
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.FloatingBarElementShadow
import com.amuseic.app.ui.components.FloatingBarElementSize
import com.amuseic.app.ui.components.FloatingTopBarAccountButton
import com.amuseic.app.ui.components.ShelfSection
import com.amuseic.app.ui.components.SquareArtworkTile
import com.amuseic.app.ui.theme.LocalAmuseicColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Floating M3E TopMobileHeader is 8dp + 48dp + 8dp = 64dp; give 72dp top padding so content rests cleanly beneath the floating pill.
internal val RootTabPadding = PaddingValues(top = 72.dp, bottom = 172.dp)
internal val SubPagePadding = PaddingValues(top = 72.dp, bottom = 172.dp)
internal val HorizontalGutter = 16.dp

private val ChartKinds = listOf(
    "" to "All Charts",
    "top-songs" to "Top Songs",
    "top-albums" to "Top Albums",
    "top-playlists" to "Top Playlists",
    "top-music-videos" to "Music Videos",
    "city-charts" to "City Charts",
    "daily-top-100" to "Daily Top 100",
)

private val ChartGenres = listOf(
    "" to "All Genres",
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

private fun parseQueryParam(route: String, key: String): String {
    val q = route.substringAfter("?", "")
    if (q.isEmpty()) return ""
    return q.split("&")
        .firstOrNull { it.startsWith("$key=") }
        ?.substringAfter("=")
        .orEmpty()
}

private fun dateBucketForUnix(unixSec: Long, nowSec: Long): String {
    if (unixSec <= 0L) return "Earlier"
    val diffDays = ((nowSec - unixSec).coerceAtLeast(0L)) / 86_400L
    return when {
        diffDays < 1L -> "Today"
        diffDays < 2L -> "Yesterday"
        diffDays < 7L -> "This Week"
        diffDays < 30L -> "This Month"
        else -> "Earlier"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onLibrarySongsSortChange: (key: String, ascending: Boolean) -> Unit = { _, _ -> },
    onLoadMoreLibrarySongs: () -> Unit = {},
    onNewPlaylistClick: (() -> Unit)? = null,
    onPlayStation: ((LockupUi) -> Unit)? = null,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val cleanRoute = route.substringBefore("?").trimEnd('/')
    val isRootTab = cleanRoute == "/home" || cleanRoute == "/new" || cleanRoute == "/radio"
    val isCharts = cleanRoute == "/charts"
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
    var favoritesOnly by rememberSaveable(cleanRoute) { mutableStateOf(false) }
    var playlistScope by rememberSaveable(cleanRoute) { mutableStateOf("all") }
    var showChartKindPicker by remember { mutableStateOf(false) }
    var showChartGenrePicker by remember { mutableStateOf(false) }
    var showSongSortPicker by remember { mutableStateOf(false) }

    val displayedTracks = remember(
        page?.tracks,
        libraryFilter,
        favoritesOnly,
        isLibraryList,
    ) {
        val base = page?.tracks.orEmpty()
        val afterFav = if (isLibraryList && favoritesOnly) base.filter { it.isFavorited } else base
        if (isLibraryList && libraryFilter.isNotBlank()) {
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

    val filteredShelves = remember(page?.shelves, libraryFilter, favoritesOnly, playlistScope, isLibraryList, isLibraryPlaylists) {
        val baseShelves = page?.shelves.orEmpty()
        if (!isLibraryList) return@remember baseShelves
        val q = libraryFilter.trim().lowercase()
        baseShelves.mapNotNull { shelf ->
            val items = shelf.items.filter { item ->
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
        val order = listOf("Today", "Yesterday", "This Week", "This Month", "Earlier")
        val grouped = allItems.groupBy { dateBucketForUnix(it.dateAddedUnix, nowSec) }
        order.mapNotNull { bucket ->
            grouped[bucket]?.takeIf { it.isNotEmpty() }?.let { bucket to it }
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    PullToRefreshBox(
        isRefreshing = loading && page != null,
        onRefresh = onRetry,
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBg),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = 172.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (!isRootTab) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = page?.title?.ifBlank { fallbackTitle } ?: fallbackTitle,
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.ExtraBold,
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
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                    )
                }
            }

            if (isCharts) {
                val activeKind = parseQueryParam(route, "kind")
                val activeGenre = parseQueryParam(route, "genreId")
                val activeKindLabel = ChartKinds.firstOrNull { it.first == activeKind }?.second ?: "All Charts"
                val activeGenreLabel = ChartGenres.firstOrNull { it.first == activeGenre }?.second ?: "All Genres"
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

            val replayJson = page?.replaySummaryJson
            if (isReplay && !replayJson.isNullOrBlank()) {
                val summaryObj = runCatching {
                    Json.parseToJsonElement(replayJson).jsonObject
                }.getOrNull()
                val totalMin = summaryObj?.get("totalMinutes")?.jsonPrimitive?.intOrNull ?: 0
                val songsCnt = summaryObj?.get("songsCount")?.jsonPrimitive?.intOrNull ?: 0
                val artistsCnt = summaryObj?.get("artistsCount")?.jsonPrimitive?.intOrNull ?: 0
                val albumsCnt = summaryObj?.get("albumsCount")?.jsonPrimitive?.intOrNull ?: 0
                if (totalMin > 0 || songsCnt > 0 || artistsCnt > 0 || albumsCnt > 0) {
                    item {
                        ReplaySummaryCard(
                            minutes = totalMin,
                            songs = songsCnt,
                            artists = artistsCnt,
                            albums = albumsCnt,
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                        )
                    }
                }
            }

            if (isLibraryList && page != null && (page.tracks.isNotEmpty() || page.shelves.isNotEmpty())) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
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
                                        painter = painterResource(R.drawable.ic_nav_search),
                                        contentDescription = null,
                                        tint = colors.systemSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (libraryFilter.isEmpty()) {
                                            Text(
                                                text = "Find in Library",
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
                                    if (libraryFilter.isNotEmpty()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ui_close),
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
                                iconRes = if (favoritesOnly) R.drawable.ic_actions_favorite_filled else R.drawable.ic_actions_favorite,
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

                        if (isLibrarySongs) {
                            val activeSortLabel = LibrarySongSortOptions
                                .firstOrNull { it.first == librarySongsSortKey }?.second ?: "Title"
                            FilterPickerTrigger(
                                label = "Sort: $activeSortLabel ${if (librarySongsSortAsc) "↑" else "↓"}",
                                onClick = { showSongSortPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (displayedTracks.isNotEmpty() && onPlayAll != null && onPlayShuffled != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ExpressiveActionPill(
                                        label = amuseicString(R.string.ase_web_music_play),
                                        iconRes = R.drawable.ic_player_play,
                                        onClick = { onPlayAll(displayedTracks) },
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary,
                                        height = 48.dp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ExpressiveActionPill(
                                        label = amuseicString(R.string.ase_web_music_shuffle),
                                        iconRes = R.drawable.ic_player_shuffle,
                                        onClick = { onPlayShuffled(displayedTracks) },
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
                        items(groupItems.chunked(2), key = { "${bucket}_${it.first().id}" }) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = HorizontalGutter),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                for (item in pair) {
                                    SquareArtworkTile(
                                        item = item,
                                        onClick = { onItemClick(item) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else if (isLibraryPlaylists || isLibraryPlaylistFolder) {
                    val playlistItems = filteredShelves.flatMap { it.items }
                    val showNewRow = isLibraryPlaylists && onNewPlaylistClick != null && libraryFilter.isBlank()
                    val totalCount = playlistItems.size + if (showNewRow) 1 else 0
                    item(key = "library_playlists_list") {
                        Column(
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            if (showNewRow && onNewPlaylistClick != null) {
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
                                                    painter = painterResource(R.drawable.ic_actions_add),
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
                            playlistItems.forEachIndexed { idx, item ->
                                val segIdx = idx + if (showNewRow) 1 else 0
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
                                            painter = painterResource(R.drawable.ic_am_chevron_right),
                                            contentDescription = null,
                                            tint = colors.systemTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (isLibraryArtists) {
                    val artistItems = filteredShelves.flatMap { it.items }
                    item(key = "library_artists_list") {
                        Column(
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            artistItems.forEachIndexed { idx, item ->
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
                                            painter = painterResource(R.drawable.ic_am_chevron_right),
                                            contentDescription = null,
                                            tint = colors.systemTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (isLibrarySimpleList) {
                    val rows = filteredShelves.flatMap { it.items }
                    item(key = "library_simple_list") {
                        Column(
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            rows.forEachIndexed { idx, item ->
                                ExpressiveSegmentedCard(
                                    index = idx,
                                    count = rows.size,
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
                                            painter = painterResource(R.drawable.ic_am_chevron_right),
                                            contentDescription = null,
                                            tint = colors.systemTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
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
                                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                                )
                            }
                        }
                        if (shelf.items.isNotEmpty()) {
                            items(shelf.items.chunked(2), key = { "${shelf.id}_${it.first().id}_${it.first().title}" }) { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = HorizontalGutter),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    for (item in pair) {
                                        SquareArtworkTile(
                                            item = item,
                                            onClick = { onItemClick(item) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        } else if (shelf.tracks.isNotEmpty()) {
                            item(key = "tracks_${shelf.id}") {
                                Column(
                                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    shelf.tracks.forEach { track ->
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
                    }
                } else {
                    items(filteredShelves, key = { it.id }) { shelf ->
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
                        )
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
                                modifier = Modifier.padding(horizontal = HorizontalGutter),
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            displayedTracks.forEach { track ->
                                TrackRow(
                                    track = track,
                                    isCurrent = track.id == currentTrackId,
                                    showDuration = isLibrarySongs,
                                    onClick = { onTrackClick(track, displayedTracks) },
                                    onMoreClick = { onTrackMoreClick(track) },
                                )
                            }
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
                                    FilledTonalButton(
                                        onClick = onLoadMoreLibrarySongs,
                                        shape = CircleShape,
                                    ) {
                                        Text("Load More Songs", fontWeight = FontWeight.SemiBold)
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
                                    FilledTonalButton(
                                        onClick = onRetry,
                                        shape = CircleShape,
                                    ) {
                                        Text("Refresh")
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

    if (isLibrarySongs && showSongSortPicker) {
        SelectionPickerSheet(
            title = "Sort Songs",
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
    "dateAdded" to "Recently Added",
    "time" to "Time",
)

private data class LibraryCategory(
    val route: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
)

private val LibraryCategories = listOf(
    LibraryCategory("/library/all-playlists", R.string.ase_web_music_library_playlists, R.drawable.ic_library_playlists),
    LibraryCategory("/library/artist/all", R.string.ase_web_music_sidebar_artists, R.drawable.ic_library_artists),
    LibraryCategory("/library/albums", R.string.ase_web_music_sidebar_album, R.drawable.ic_library_albums),
    LibraryCategory("/library/songs", R.string.ase_web_music_sidebar_songs, R.drawable.ic_library_songs),
    LibraryCategory("/library/made-for-you", R.string.ase_web_music_madeforyou, R.drawable.ic_library_made_for_you),
    LibraryCategory("/library/downloaded", R.string.amuseic_offline_downloaded, R.drawable.ic_library_downloads),
    LibraryCategory("/library/music-videos", R.string.ase_web_music_sidebar_musicvideos, R.drawable.ic_library_music_videos),
    LibraryCategory("/library/composers", R.string.amuseic_library_composers, R.drawable.ic_library_composers),
    LibraryCategory("/library/genres", R.string.amuseic_library_genres, R.drawable.ic_library_genres),
    LibraryCategory("/library/compilations", R.string.amuseic_library_compilations, R.drawable.ic_library_compilations),
    LibraryCategory("/library/tv-and-movies", R.string.amuseic_library_tvandmovies, R.drawable.ic_library_tv_movies),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    page: RoutePageUi?,
    isAuthenticated: Boolean = true,
    loading: Boolean = false,
    syncStage: String = "idle",
    pins: List<PinUi> = emptyList(),
    onCollapseFractionChange: (Float) -> Unit = {},
    onRefresh: () -> Unit = {},
    onSignInClick: () -> Unit = {},
    onCategoryClick: (String) -> Unit,
    onNewPlaylistClick: () -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onPinClick: (PinUi) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val recentItems = page?.shelves?.firstOrNull()?.items.orEmpty()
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
    PullToRefreshBox(
        isRefreshing = loading && recentItems.isNotEmpty(),
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBg),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = 172.dp),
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
                    Text(
                        text = "Pinned",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.systemPrimary,
                        modifier = Modifier.padding(horizontal = HorizontalGutter, vertical = 8.dp),
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        pins.take(9).chunked(3).forEach { rowPins ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                for (pin in rowPins) {
                                    val isArtistPin = pin.kind == "artists" || pin.kind == "library-artists"
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onPinClick(pin) },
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
                    LibraryCategories.forEachIndexed { idx, cat ->
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = LibraryCategories.size,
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
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(cat.iconRes),
                                            contentDescription = null,
                                            tint = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(19.dp),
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
                                    painter = painterResource(R.drawable.ic_am_chevron_right),
                                    contentDescription = null,
                                    tint = colors.systemTertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (!isAuthenticated && recentItems.isEmpty()) {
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
            } else if (loading && recentItems.isEmpty() && isAuthenticated) {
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
                                    painter = painterResource(R.drawable.ic_am_chevron_right),
                                    contentDescription = "See all",
                                    tint = colors.systemPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                items(recentItems.chunked(2)) { pair ->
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

private fun isActivelySyncing(syncStage: String): Boolean =
    syncStage.isNotBlank() && syncStage.lowercase() !in setOf("idle", "ready", "done", "complete", "error")

@Composable
private fun LibrarySyncPill(syncStage: String) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    query: String,
    scope: String,
    isSearchActive: Boolean,
    hasActiveResults: Boolean,
    suggestions: List<SearchSuggestionUi> = emptyList(),
    recentSearchItems: List<RecentSearchItemUi>,
    landingPage: RoutePageUi?,
    resultsPage: RoutePageUi?,
    loading: Boolean,
    error: String?,
    isAuthenticated: Boolean = true,
    userAvatarUrl: String = "",
    onAccountClick: () -> Unit = {},
    currentTrackId: String?,
    onCollapseFractionChange: (Float) -> Unit = {},
    onSearchActiveChange: (Boolean) -> Unit = {},
    onExitSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSuggestionClick: (SearchSuggestionUi) -> Unit = {},
    onRecentItemClick: (RecentSearchItemUi) -> Unit,
    onRemoveRecentItem: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onScopeChange: (String) -> Unit,
    onRetry: () -> Unit,
    onSignInClick: () -> Unit = {},
    onItemClick: (LockupUi) -> Unit,
    onSeeAllClick: (String) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    onPlayStation: ((LockupUi) -> Unit)? = null,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    val inSearchMode = isSearchActive || hasActiveResults || query.isNotBlank()
    val categoryShelf = landingPage?.shelves?.firstOrNull { it.kind == "category_grid" }
    val resultShelves = remember(resultsPage?.shelves) {
        resultsPage?.shelves?.filter { it.kind != "category_grid" }.orEmpty()
    }
    var selectedCategoryId by rememberSaveable(resultsPage?.path, scope) { mutableStateOf("all") }

    val categoryTabs = remember(resultShelves) {
        if (resultShelves.isEmpty()) {
            emptyList()
        } else {
            listOf("all" to "Top Results") + resultShelves.map { shelf ->
                shelf.id to shelf.title.ifBlank { shelf.id }
            }
        }
    }
    val activeCategoryShelf = remember(resultShelves, selectedCategoryId) {
        if (selectedCategoryId == "all") null else resultShelves.firstOrNull { it.id == selectedCategoryId }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val collapseRangePx = with(density) { 56.dp.toPx() }
    val collapseFraction by remember(listState, collapseRangePx, inSearchMode) {
        derivedStateOf {
            if (inSearchMode) 0f
            else if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(collapseFraction) {
        onCollapseFractionChange(collapseFraction)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBg),
    ) {
    PullToRefreshBox(
        isRefreshing = loading && (if (hasActiveResults) resultsPage != null else landingPage != null),
        onRefresh = onRetry,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = 172.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {

            if (isAuthenticated && inSearchMode) {
                item(key = "search_scope_bar") {
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            "apple_music" to amuseicString(R.string.ase_web_music_applemusic),
                            "library" to amuseicString(R.string.ase_web_music_your_library),
                        ),
                        selected = scope,
                        onSelect = onScopeChange,
                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                    )
                }
            }

            if (hasActiveResults) {
                if (loading && resultsPage == null) {
                    item(key = "search_results_loading") {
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
                } else if (error != null && resultsPage == null) {
                    item(key = "search_results_error") {
                        ErrorState(message = error, onRetry = onRetry)
                    }
                } else if (resultsPage != null) {
                    val hasAnyResults = resultShelves.isNotEmpty() || resultsPage.tracks.isNotEmpty()

                    if (!hasAnyResults) {
                        item(key = "search_no_results") {
                            SearchNoResultsState(
                                query = query,
                                subtitle = resultsPage.subtitle,
                                showSignIn = scope == "library" && !isAuthenticated,
                                onSignInClick = onSignInClick,
                            )
                        }
                    } else {
                        if (resultsPage.subtitle.isNotBlank()) {
                            item(key = "search_query_context") {
                                Text(
                                    text = resultsPage.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.systemSecondary,
                                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                                )
                            }
                        }

                        if (categoryTabs.size > 2) {
                            item(key = "search_category_tabs") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = HorizontalGutter),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(categoryTabs, key = { it.first }) { (tabId, label) ->
                                        val selected = selectedCategoryId == tabId
                                        val bg by animateColorAsState(
                                            targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                            label = "catTabBg",
                                        )
                                        val fg by animateColorAsState(
                                            targetValue = if (selected) colorScheme.onPrimaryContainer else colors.systemSecondary,
                                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                            label = "catTabFg",
                                        )
                                        Surface(
                                            onClick = { selectedCategoryId = tabId },
                                            shape = CircleShape,
                                            color = bg,
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 14.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                color = fg,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activeCategoryShelf != null) {
                            if (activeCategoryShelf.tracks.isNotEmpty()) {
                                item(key = "cat_tracks_${activeCategoryShelf.id}") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        activeCategoryShelf.tracks.forEach { track ->
                                            TrackRow(
                                                track = track,
                                                isCurrent = track.id == currentTrackId,
                                                onClick = { onTrackClick(track, activeCategoryShelf.tracks) },
                                                onMoreClick = { onTrackMoreClick(track) },
                                            )
                                        }
                                    }
                                }
                            } else {
                                item(key = "cat_items_${activeCategoryShelf.id}") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        activeCategoryShelf.items.forEachIndexed { idx, item ->
                                            ExpressiveSegmentedCard(
                                                index = idx,
                                                count = activeCategoryShelf.items.size,
                                                onClick = {
                                                    if ((item.kind == "stations" || item.kind == "radio-stations") && onPlayStation != null) {
                                                        onPlayStation(item)
                                                    } else {
                                                        onItemClick(item)
                                                    }
                                                },
                                                containerColor = colorScheme.surfaceContainer,
                                            ) {
                                                SearchResultEntityRowContent(item = item)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(resultShelves, key = { it.id }) { shelf ->
                                ShelfSection(
                                    shelf = shelf,
                                    currentTrackId = currentTrackId,
                                    onItemClick = onItemClick,
                                    onSeeAllClick = { routePath ->
                                        if (categoryTabs.any { it.first == shelf.id }) {
                                            selectedCategoryId = shelf.id
                                        } else {
                                            onSeeAllClick(routePath)
                                        }
                                    },
                                    onTrackClick = onTrackClick,
                                    onTrackMoreClick = onTrackMoreClick,
                                    onPlayStation = onPlayStation,
                                    animatedArt = animatedArt,
                                    reducedMotion = reducedMotion,
                                )
                            }

                            if (resultsPage.tracks.isNotEmpty()) {
                                item(key = "search_direct_tracks") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = HorizontalGutter),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        resultsPage.tracks.forEach { track ->
                                            TrackRow(
                                                track = track,
                                                isCurrent = track.id == currentTrackId,
                                                onClick = { onTrackClick(track, resultsPage.tracks) },
                                                onMoreClick = { onTrackMoreClick(track) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (inSearchMode) {
                if (query.isBlank()) {
                    if (recentSearchItems.isNotEmpty()) {
                        item(key = "active_recents") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = HorizontalGutter),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Recently Searched",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = colors.systemPrimary,
                                    )
                                    TextButton(onClick = onClearRecentSearches) {
                                        Text("Clear", color = colors.accent, fontWeight = FontWeight.Bold)
                                    }
                                }
                                recentSearchItems.forEachIndexed { idx, recent ->
                                    ExpressiveSegmentedCard(
                                        index = idx,
                                        count = recentSearchItems.size,
                                        onClick = {
                                            keyboardController?.hide()
                                            onRecentItemClick(recent)
                                        },
                                        containerColor = colorScheme.surfaceContainer,
                                    ) {
                                        RecentSearchRowContent(
                                            item = recent,
                                            onRemove = { onRemoveRecentItem(recent.key) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item(key = "typeahead_list") {
                        val totalRows = suggestions.size + 1
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            suggestions.forEachIndexed { idx, item ->
                                ExpressiveSegmentedCard(
                                    index = idx,
                                    count = totalRows,
                                    onClick = {
                                        keyboardController?.hide()
                                        onSuggestionClick(item)
                                    },
                                    containerColor = colorScheme.surfaceContainer,
                                ) {
                                    if (item.kind == "term" || item.route.isBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_nav_search),
                                                contentDescription = null,
                                                tint = colors.systemSecondary,
                                                modifier = Modifier.size(17.dp),
                                            )
                                            Text(
                                                text = item.title,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.systemPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    } else {
                                        val isArtist = item.kind == "artists" || item.kind == "library-artists"
                                        val artShape = if (isArtist) CircleShape else RoundedCornerShape(12.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 64.dp)
                                                .padding(horizontal = 14.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            AsyncImage(
                                                model = item.artworkUrl,
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(artShape)
                                                    .background(colors.playerMissingArtworkBg),
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = item.title,
                                                        fontSize = 16.sp,
                                                        lineHeight = 20.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.systemPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    if (item.isExplicit) ExplicitBadge()
                                                }
                                                if (item.subtitle.isNotBlank()) {
                                                    Text(
                                                        text = item.subtitle,
                                                        fontSize = 13.sp,
                                                        lineHeight = 17.sp,
                                                        color = colors.systemSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Icon(
                                                painter = painterResource(R.drawable.ic_am_chevron_right),
                                                contentDescription = null,
                                                tint = colors.systemTertiary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            ExpressiveSegmentedCard(
                                index = totalRows - 1,
                                count = totalRows,
                                onClick = {
                                    keyboardController?.hide()
                                    onSubmit()
                                },
                                containerColor = colorScheme.primaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_nav_search),
                                        contentDescription = null,
                                        tint = colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = "Search for \"${query.trim()}\"",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (loading && landingPage == null) {
                    item(key = "search_landing_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ExpressiveLoadingIndicator(
                                modifier = Modifier.size(48.dp),
                                contained = true,
                            )
                        }
                    }
                } else if (error != null && landingPage == null) {
                    item(key = "search_landing_error") {
                        ErrorState(message = error, onRetry = onRetry)
                    }
                }

                if (recentSearchItems.isNotEmpty()) {
                    val landingRecents = recentSearchItems.take(8)
                    item(key = "landing_recents") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HorizontalGutter),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Recently Searched",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colors.systemPrimary,
                                )
                                TextButton(onClick = onClearRecentSearches) {
                                    Text("Clear", color = colors.accent, fontWeight = FontWeight.Bold)
                                }
                            }
                            landingRecents.forEachIndexed { idx, recent ->
                                ExpressiveSegmentedCard(
                                    index = idx,
                                    count = landingRecents.size,
                                    onClick = { onRecentItemClick(recent) },
                                    containerColor = colorScheme.surfaceContainer,
                                ) {
                                    RecentSearchRowContent(
                                        item = recent,
                                        onRemove = { onRemoveRecentItem(recent.key) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (categoryShelf != null) {
                    if (categoryShelf.title.isNotBlank()) {
                        item(key = "landing_categories_header") {
                            Text(
                                text = categoryShelf.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.systemPrimary,
                                modifier = Modifier.padding(horizontal = HorizontalGutter, vertical = 4.dp),
                            )
                        }
                    }
                    items(categoryShelf.items.chunked(2), key = { "cat_${it.first().id}_${it.first().title}" }) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HorizontalGutter),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (cat in pair) {
                                CategoryCard(
                                    item = cat,
                                    onClick = { onItemClick(cat) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(top = statusBarTop + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = colorScheme.surfaceContainerHigh,
            shadowElevation = FloatingBarElementShadow,
            modifier = Modifier
                .weight(1f)
                .height(FloatingBarElementSize),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (inSearchMode) {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onExitSearch()
                        },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_am_chevron_left),
                            contentDescription = "Back",
                            tint = colors.systemPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_search),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Artists, Songs, Lyrics, and More",
                            fontSize = 15.5.sp,
                            color = colors.systemSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = colors.systemPrimary,
                            fontSize = 15.5.sp,
                        ),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                onSubmit()
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused && !isSearchActive) {
                                    onSearchActiveChange(true)
                                }
                            },
                    )
                }

                if (query.isNotEmpty()) {
                    Surface(
                        onClick = { onQueryChange("") },
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_close),
                                contentDescription = "Clear",
                                tint = colors.systemPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        if (!inSearchMode) {
            FloatingTopBarAccountButton(
                avatarUrl = userAvatarUrl,
                containerColor = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.onSurfaceVariant,
                onClick = onAccountClick,
            )
        }
    }
    }
}

@Composable
private fun SearchResultEntityRowContent(
    item: LockupUi,
) {
    val colors = LocalAmuseicColors.current
    val isArtist = item.kind == "artists" || item.kind == "library-artists" || item.kind == "social-profiles"
    val artShape = if (isArtist) CircleShape else RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = item.artworkUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(artShape)
                .background(parseHexColor(item.bgColor, colors.playerMissingArtworkBg)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.systemPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isExplicit) ExplicitBadge()
            }
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = colors.systemSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.lyricsSnippet.isNotBlank()) {
                Text(
                    text = "\"${item.lyricsSnippet}\"",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontStyle = FontStyle.Italic,
                    color = colors.systemSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_am_chevron_right),
            contentDescription = null,
            tint = colors.systemTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SearchNoResultsState(
    query: String,
    subtitle: String,
    showSignIn: Boolean,
    onSignInClick: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nav_search),
            contentDescription = null,
            tint = colors.systemTertiary,
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = "No Results",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = colors.systemPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle.ifBlank {
                if (query.isNotBlank()) "There were no results for \"$query\". Try a new search."
                else "Try a new search."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.systemSecondary,
            textAlign = TextAlign.Center,
        )
        if (showSignIn) {
            Spacer(modifier = Modifier.height(6.dp))
            ExpressiveActionPill(
                label = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                onClick = onSignInClick,
                height = 46.dp,
            )
        }
    }
}

@Composable
private fun FilterPickerTrigger(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = colorScheme.surfaceContainerHigh,
        modifier = modifier.height(44.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colors.systemPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_am_chevron_right),
                contentDescription = null,
                tint = colors.systemSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionPickerSheet(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val pickerSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = pickerSheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colorScheme.surfaceContainerLow,
        contentColor = colors.systemPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = colors.systemPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(options.size, key = { options[it].first }) { idx ->
                    val (key, label) = options[idx]
                    val selected = selectedKey == key
                    ExpressiveSegmentedCard(
                        index = idx,
                        count = options.size,
                        onClick = { onSelect(key) },
                        containerColor = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onPrimaryContainer else colors.systemPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_status_checkmark_circle),
                                    contentDescription = "Selected",
                                    tint = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun RecentSearchRowContent(
    item: RecentSearchItemUi,
    onRemove: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val isTermOnly = item.kind == "term" && item.artworkUrl.isBlank()
    if (isTermOnly) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_nav_search),
                contentDescription = null,
                tint = colors.systemSecondary,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = item.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.systemPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_close),
                    contentDescription = "Remove",
                    tint = colors.systemTertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    } else {
        val isArtist = item.kind == "artists" || item.kind == "library-artists" || item.kind == "social-profiles"
        val artShape = if (isArtist) CircleShape else RoundedCornerShape(12.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (item.artworkUrl.isNotBlank()) {
                AsyncImage(
                    model = item.artworkUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(artShape)
                        .background(colors.playerMissingArtworkBg),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(artShape)
                        .background(colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_search),
                        contentDescription = null,
                        tint = colors.systemSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.systemPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) ExplicitBadge()
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = colors.systemSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.fromLibrary) {
                    Text(
                        text = "From Your Library",
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_close),
                    contentDescription = "Remove",
                    tint = colors.systemTertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun ReplaySummaryCard(
    minutes: Int,
    songs: Int,
    artists: Int,
    albums: Int,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ReplayMetric(value = minutes.toString(), label = "Minutes")
            ReplayMetric(value = songs.toString(), label = "Songs")
            ReplayMetric(value = artists.toString(), label = "Artists")
            ReplayMetric(value = albums.toString(), label = "Albums")
        }
    }
}

@Composable
private fun ReplayMetric(value: String, label: String) {
    val colors = LocalAmuseicColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = colors.accent,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.systemSecondary,
        )
    }
}

@Composable
private fun CategoryCard(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val bg = parseHexColor(item.bgColor, colors.playerMissingArtworkBg)
    Box(
        modifier = modifier
            .aspectRatio(1f / 0.62f)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(onClick = onClick),
    ) {
        if (item.artworkUrl.isNotBlank()) {
            AsyncImage(
                model = item.artworkUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            text = item.title,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
        )
    }
}

@Composable
internal fun TrackRow(
    track: TrackUi,
    onClick: () -> Unit,
    isCurrent: Boolean = false,
    showTrackNumber: Boolean = false,
    showDuration: Boolean = false,
    ambientIsDark: Boolean? = null,
    onMoreClick: (() -> Unit)? = null,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val primaryText = when {
        isCurrent && ambientIsDark == null -> colorScheme.onPrimaryContainer
        ambientIsDark == true -> Color(0xFFFFFFFF)
        ambientIsDark == false -> Color(0xFF000000)
        else -> colors.systemPrimary
    }
    val secondaryText = when {
        isCurrent && ambientIsDark == null -> colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
        ambientIsDark == true -> Color(0xB8EBEBF5)
        ambientIsDark == false -> Color(0xA63C3C43)
        else -> colors.systemSecondary
    }
    val activeBg = when {
        !isCurrent -> Color.Transparent
        ambientIsDark == true -> Color.White.copy(alpha = 0.14f)
        ambientIsDark == false -> Color.Black.copy(alpha = 0.08f)
        else -> colorScheme.primaryContainer
    }
    val rowAlpha = if (track.isUnavailable) 0.4f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(activeBg)
            .heightIn(min = if (showTrackNumber) 54.dp else 62.dp)
            .alpha(rowAlpha)
            .clickable(enabled = !track.isUnavailable, onClick = onClick)
            .padding(
                horizontal = 8.dp,
                vertical = if (track.lyricsSnippet.isNotBlank()) 7.dp else 5.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showTrackNumber) {
            Row(
                modifier = Modifier.width(28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (track.isFavorited) {
                    Icon(
                        painter = painterResource(R.drawable.ic_actions_favorite_filled),
                        contentDescription = null,
                        tint = colors.favoriteColor,
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                } else if (track.isPopular) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(secondaryText),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = if (track.trackNumber > 0) track.trackNumber.toString() else "·",
                    fontSize = 15.sp,
                    color = if (isCurrent) (if (ambientIsDark == null) colorScheme.onPrimaryContainer else colors.accent) else secondaryText,
                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                )
            }
        } else {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(parseHexColor(track.bgColor, colors.playerMissingArtworkBg)),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = track.title,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent && ambientIsDark != null) colors.accent else primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (track.isExplicit) {
                    ExplicitBadge(onDark = ambientIsDark == true)
                }
            }
            if (track.artist.isNotBlank() && !showTrackNumber) {
                Text(
                    text = track.artist,
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (track.lyricsSnippet.isNotBlank()) {
                Text(
                    text = "\"${track.lyricsSnippet}\"",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontStyle = FontStyle.Italic,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (showDuration && track.durationMs > 0L) {
            Text(
                text = formatDurationMs(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = secondaryText,
            )
        }

        if (onMoreClick != null) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_actions_more),
                    contentDescription = "More",
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun ExplicitBadge(onDark: Boolean = false) {
    val colors = LocalAmuseicColors.current
    val bg = if (onDark) Color.White.copy(alpha = 0.28f) else colors.systemSecondary.copy(alpha = 0.20f)
    val fg = if (onDark) Color.White else colors.systemSecondary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "E",
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = fg,
        )
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
}

@Composable
internal fun ErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HorizontalGutter, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.systemSecondary,
            textAlign = TextAlign.Center,
        )
        ExpressiveActionPill(
            label = amuseicString(R.string.ase_web_music_error_tryagain),
            onClick = onRetry,
            height = 46.dp,
        )
    }
}
