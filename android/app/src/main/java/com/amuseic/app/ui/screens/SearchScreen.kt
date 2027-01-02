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
import com.amuseic.app.bridge.resizedArtworkUrl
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
import com.amuseic.app.tv.TvSearchScreen
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Floating M3E TopMobileHeader is 8dp + 48dp + 8dp = 64dp; give 72dp top padding so content rests cleanly beneath the floating pill.
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    downloadedTrackIds: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current) {
        TvSearchScreen(
            query = query,
            scope = scope,
            suggestions = suggestions,
            recentItems = recentSearchItems,
            landingPage = landingPage,
            resultsPage = resultsPage,
            isLoading = loading,
            currentTrackId = currentTrackId,
            downloadedTrackIds = downloadedTrackIds,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
            onExitSearch = onExitSearch,
            onScopeChange = onScopeChange,
            onSelectSuggestion = onSuggestionClick,
            onActivateRecent = onRecentItemClick,
            onRemoveRecent = onRemoveRecentItem,
            onClearRecent = onClearRecentSearches,
            onOpenLockup = onItemClick,
            onSeeAll = onSeeAllClick,
            onPlayTrack = onTrackClick,
            onOpenTrackMenu = onTrackMoreClick,
        )
        return
    }
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    val inSearchMode = isSearchActive || hasActiveResults || query.isNotBlank()
    val categoryShelf = landingPage?.shelves?.firstOrNull { it.kind == "category_grid" }
    val categoryPairs = remember(categoryShelf) { categoryShelf?.items?.chunked(2).orEmpty() }
    val resultShelves = remember(resultsPage?.shelves) {
        resultsPage?.shelves?.filter { it.kind != "category_grid" }.orEmpty()
    }
    var selectedCategoryId by rememberSaveable(resultsPage?.path, scope) { mutableStateOf("all") }

    val categoryTabs = remember(resultShelves) {
        if (resultShelves.isEmpty()) {
            emptyList()
        } else {
            listOf("all" to "All") + resultShelves.map { shelf ->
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
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pullState = rememberPullToRefreshState()
    val isRefreshing = loading && (if (hasActiveResults) resultsPage != null else landingPage != null)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
    ) {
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
                    .padding(top = statusBarTop + 72.dp),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        val useCompactSearchArrangement = hasActiveResults && resultsPage != null && (
            (activeCategoryShelf != null && (activeCategoryShelf.tracks.isNotEmpty() || activeCategoryShelf.items.isNotEmpty())) ||
                (activeCategoryShelf == null && resultsPage.tracks.isNotEmpty())
            )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusBarTop + 80.dp, bottom = navBarBottom + 184.dp),
            verticalArrangement = if (useCompactSearchArrangement) Arrangement.Top else Arrangement.spacedBy(16.dp),
        ) {
            val sectionGapMod = if (useCompactSearchArrangement) Modifier.padding(bottom = 16.dp) else Modifier

            if (isAuthenticated && inSearchMode) {
                item(key = "search_scope_bar") {
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            "apple_music" to amuseicString(R.string.ase_web_music_applemusic),
                            "library" to amuseicString(R.string.ase_web_music_your_library),
                        ),
                        selected = scope,
                        onSelect = onScopeChange,
                        height = 38.dp,
                        modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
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
                                    modifier = sectionGapMod.padding(horizontal = HorizontalGutter),
                                )
                            }
                        }

                        if (categoryTabs.size > 2) {
                            item(key = "search_category_tabs") {
                                LazyRow(
                                    modifier = sectionGapMod,
                                    contentPadding = PaddingValues(horizontal = HorizontalGutter),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(categoryTabs, key = { it.first }, contentType = { "category_tab" }) { (tabId, label) ->
                                        val selected = selectedCategoryId == tabId
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedCategoryId = tabId },
                                            shape = CircleShape,
                                            border = null,
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = colorScheme.surfaceContainerHigh,
                                                labelColor = colorScheme.onSurfaceVariant,
                                                selectedContainerColor = colorScheme.secondaryContainer,
                                                selectedLabelColor = colorScheme.onSecondaryContainer,
                                                selectedLeadingIconColor = colorScheme.onSecondaryContainer,
                                            ),
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = if (selected) {
                                                        MaterialTheme.typography.labelLargeEmphasized
                                                    } else {
                                                        MaterialTheme.typography.labelLarge
                                                    },
                                                    maxLines = 1,
                                                )
                                            },
                                            leadingIcon = if (selected) {
                                                {
                                                    Icon(
                                                        imageVector = AmuseicIcons.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (activeCategoryShelf != null) {
                            if (activeCategoryShelf.tracks.isNotEmpty()) {
                                itemsIndexed(
                                    items = activeCategoryShelf.tracks,
                                    key = { idx, track -> "cat_trk_${activeCategoryShelf.id}_${track.id}_$idx" },
                                    contentType = { _, _ -> "track_row" },
                                ) { idx, track ->
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = HorizontalGutter)
                                            .padding(bottom = if (idx < activeCategoryShelf.tracks.lastIndex) 4.dp else 0.dp),
                                    ) {
                                        TrackRow(
                                            track = track,
                                            isCurrent = track.id == currentTrackId,
                                            onClick = { onTrackClick(track, activeCategoryShelf.tracks) },
                                            onMoreClick = { onTrackMoreClick(track) },
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = activeCategoryShelf.items,
                                    key = { idx, item -> "cat_itm_${activeCategoryShelf.id}_${item.id}_$idx" },
                                    contentType = { _, _ -> "entity_row" },
                                ) { idx, item ->
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = HorizontalGutter)
                                            .padding(bottom = if (idx < activeCategoryShelf.items.lastIndex) 3.dp else 0.dp),
                                    ) {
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
                        } else {
                            items(resultShelves, key = { it.id }, contentType = { it.kind }) { shelf ->
                                Box(modifier = sectionGapMod) {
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
                            }

                            if (resultsPage.tracks.isNotEmpty()) {
                                itemsIndexed(
                                    items = resultsPage.tracks,
                                    key = { idx, track -> "res_trk_${track.id}_$idx" },
                                    contentType = { _, _ -> "track_row" },
                                ) { idx, track ->
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = HorizontalGutter)
                                            .padding(bottom = if (idx < resultsPage.tracks.lastIndex) 4.dp else 0.dp),
                                    ) {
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
                                        text = "Recently searched",
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = colors.systemPrimary,
                                    )
                                    TextButton(
                                        onClick = onClearRecentSearches,
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelLargeEmphasized, color = colorScheme.primary)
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
                                                imageVector = AmuseicIcons.SearchOutlined,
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
                                                model = resizedArtworkUrl(item.artworkUrl, 192),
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
                                                imageVector = AmuseicIcons.ChevronRight,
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
                                        imageVector = AmuseicIcons.SearchOutlined,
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
                                    text = "Recently searched",
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = colors.systemPrimary,
                                )
                                TextButton(
                                    onClick = onClearRecentSearches,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Clear", style = MaterialTheme.typography.labelLargeEmphasized, color = colorScheme.primary)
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
                    items(
                        items = categoryPairs,
                        key = { "cat_${it.first().id}_${it.first().title}" },
                        contentType = { "category_pair" },
                    ) { pair ->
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

    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(colorScheme.background),
    ) {
        val textFieldState = rememberTextFieldState(initialText = query)
        val searchBarState = rememberSearchBarState()
        LaunchedEffect(query) {
            if (textFieldState.text.toString() != query) {
                textFieldState.setTextAndPlaceCursorAtEnd(query)
            }
        }
        LaunchedEffect(textFieldState.text) {
            val current = textFieldState.text.toString()
            if (current != query) {
                onQueryChange(current)
            }
        }
        LaunchedEffect(searchBarState.currentValue) {
            if (searchBarState.currentValue == androidx.compose.material3.SearchBarValue.Expanded && !isSearchActive) {
                onSearchActiveChange(true)
            }
        }
        Surface(
            shape = SearchBarDefaults.inputFieldShape,
            color = colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTop + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = searchBarState,
                onSearch = {
                    keyboardController?.hide()
                    onSubmit()
                },
                placeholder = {
                    Text(
                        text = "Artists, songs, lyrics, and more",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    if (inSearchMode) {
                        IconButton(
                            onClick = {
                                keyboardController?.hide()
                                onExitSearch()
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = AmuseicIcons.Back,
                                contentDescription = "Back",
                            )
                        }
                    } else {
                        Icon(
                            imageVector = AmuseicIcons.SearchOutlined,
                            contentDescription = null,
                        )
                    }
                },
                trailingIcon = {
                    when {
                        query.isNotEmpty() -> IconButton(
                            onClick = {
                                textFieldState.clearText()
                                onQueryChange("")
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = AmuseicIcons.Close,
                                contentDescription = "Clear",
                            )
                        }
                        !inSearchMode -> FloatingTopBarAccountButton(
                            avatarUrl = userAvatarUrl,
                            containerColor = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer,
                            onClick = onAccountClick,
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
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
            model = resizedArtworkUrl(item.artworkUrl, 192),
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
            imageVector = AmuseicIcons.ChevronRight,
            contentDescription = null,
            tint = colors.systemTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
            imageVector = AmuseicIcons.SearchOutlined,
            contentDescription = null,
            tint = colors.systemTertiary,
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = "No results",
            style = MaterialTheme.typography.titleLargeEmphasized,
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


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
                imageVector = AmuseicIcons.SearchOutlined,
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
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = AmuseicIcons.Close,
                    contentDescription = "Remove",
                    tint = colors.systemTertiary,
                    modifier = Modifier.size(18.dp),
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
                    model = resizedArtworkUrl(item.artworkUrl, 192),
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
                        imageVector = AmuseicIcons.SearchOutlined,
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
                        text = "From your library",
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
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = AmuseicIcons.Close,
                    contentDescription = "Remove",
                    tint = colors.systemTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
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

