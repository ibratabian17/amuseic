package com.amuseic.app.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.RecentSearchItemUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.SearchSuggestionUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.theme.LocalReducedMotion

private val TV_ALPHA_ROWS = listOf(
    listOf("a", "b", "c", "d", "e", "f", "g"),
    listOf("h", "i", "j", "k", "l", "m", "n"),
    listOf("o", "p", "q", "r", "s", "t", "u"),
    listOf("v", "w", "x", "y", "z", "-", "'"),
)

private val TV_SYMBOL_ROWS = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7"),
    listOf("8", "9", "0", "&", "!", "?", "."),
    listOf(",", ":", ";", "(", ")", "+", "/"),
    listOf("@", "#", "$", "%", "_", "-", "'"),
)

private const val FILTER_ALL = "__all__"
private const val FILTER_SONGS = "__songs__"

private val ConnectedLeftShape = RoundedCornerShape(
    topStartPercent = 50,
    bottomStartPercent = 50,
    topEndPercent = 20,
    bottomEndPercent = 20,
)
private val ConnectedRightShape = RoundedCornerShape(
    topStartPercent = 20,
    bottomStartPercent = 20,
    topEndPercent = 50,
    bottomEndPercent = 50,
)
private val ConnectedMidShape = RoundedCornerShape(8.dp)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSearchScreen(
    query: String,
    scope: String,
    suggestions: List<SearchSuggestionUi>,
    recentItems: List<RecentSearchItemUi>,
    landingPage: RoutePageUi?,
    resultsPage: RoutePageUi?,
    isLoading: Boolean,
    currentTrackId: String?,
    downloadedTrackIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onExitSearch: () -> Unit,
    onScopeChange: (String) -> Unit,
    onSelectSuggestion: (SearchSuggestionUi) -> Unit,
    onActivateRecent: (RecentSearchItemUi) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: (String) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
) {
    val palette = LocalTvPalette.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current

    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search songs, artists, albums")
        }
    }
    val hasVoiceSearch = remember(context) {
        voiceIntent.resolveActivity(context.packageManager) != null
    }
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                onQueryChange(spoken)
                onSubmit()
            }
        }
    }

    val showingResults = resultsPage != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        AnimatedContent(
            targetState = showingResults,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                }
            },
            label = "tvSearchMode",
        ) { inResults ->
            if (inResults && resultsPage != null) {
                TvSearchResultsView(
                    query = query,
                    scope = scope,
                    resultsPage = resultsPage,
                    isLoading = isLoading,
                    currentTrackId = currentTrackId,
                    downloadedTrackIds = downloadedTrackIds,
                    hasVoiceSearch = hasVoiceSearch,
                    onVoiceClick = { runCatching { voiceLauncher.launch(voiceIntent) } },
                    onEditQuery = { onQueryChange(query) },
                    onClearSearch = onExitSearch,
                    onScopeChange = onScopeChange,
                    onOpenLockup = onOpenLockup,
                    onSeeAll = onSeeAll,
                    onPlayTrack = onPlayTrack,
                    onOpenTrackMenu = onOpenTrackMenu,
                )
            } else {
                TvSearchDiscoverySplitView(
                    query = query,
                    scope = scope,
                    suggestions = suggestions,
                    recentItems = recentItems,
                    landingPage = landingPage,
                    isLoading = isLoading,
                    currentTrackId = currentTrackId,
                    downloadedTrackIds = downloadedTrackIds,
                    hasVoiceSearch = hasVoiceSearch,
                    onVoiceClick = { runCatching { voiceLauncher.launch(voiceIntent) } },
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmit,
                    onClearQuery = onExitSearch,
                    onScopeChange = onScopeChange,
                    onSelectSuggestion = onSelectSuggestion,
                    onActivateRecent = onActivateRecent,
                    onRemoveRecent = onRemoveRecent,
                    onClearRecent = onClearRecent,
                    onOpenLockup = onOpenLockup,
                    onSeeAll = onSeeAll,
                    onPlayTrack = onPlayTrack,
                    onOpenTrackMenu = onOpenTrackMenu,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvSearchDiscoverySplitView(
    query: String,
    scope: String,
    suggestions: List<SearchSuggestionUi>,
    recentItems: List<RecentSearchItemUi>,
    landingPage: RoutePageUi?,
    isLoading: Boolean,
    currentTrackId: String?,
    downloadedTrackIds: Set<String>,
    hasVoiceSearch: Boolean,
    onVoiceClick: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearQuery: () -> Unit,
    onScopeChange: (String) -> Unit,
    onSelectSuggestion: (SearchSuggestionUi) -> Unit,
    onActivateRecent: (RecentSearchItemUi) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: (String) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
) {
    val palette = LocalTvPalette.current
    var symbolMode by rememberSaveable { mutableStateOf(false) }
    var useSystemIme by rememberSaveable { mutableStateOf(false) }
    val firstKeyRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (!useSystemIme) {
            runCatching { firstKeyRequester.requestFocus() }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 32.dp,
                end = 32.dp,
                top = 24.dp,
            )
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || useSystemIme) return@onPreviewKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_SEARCH -> {
                        if (query.isNotBlank()) onSubmit()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DEL -> {
                        if (query.isNotEmpty()) {
                            onQueryChange(query.dropLast(1))
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier
                .width(256.dp)
                .fillMaxHeight()
                .padding(bottom = 24.dp)
                .focusRestorer()
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvExpressiveScopeGroup(
                scope = scope,
                onScopeChange = onScopeChange,
                fillWidth = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surfaceLow.copy(alpha = 0.82f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val rows = if (symbolMode) TV_SYMBOL_ROWS else TV_ALPHA_ROWS
                rows.forEachIndexed { rowIdx, keys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        keys.forEachIndexed { colIdx, key ->
                            TvExpressiveKey(
                                label = key,
                                onClick = { onQueryChange(query + key) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (rowIdx == 0 && colIdx == 0) {
                                            Modifier.focusRequester(firstKeyRequester)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(3.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    TvExpressiveKeypadAction(
                        label = if (symbolMode) "ABC" else "123",
                        shape = ConnectedLeftShape,
                        containerColor = palette.surfaceHighest,
                        contentColor = palette.onSurface,
                        onClick = { symbolMode = !symbolMode },
                        modifier = Modifier.weight(1f),
                    )
                    TvExpressiveKeypadAction(
                        label = "Space",
                        shape = ConnectedMidShape,
                        containerColor = palette.surfaceHighest,
                        contentColor = palette.onSurface,
                        onClick = {
                            if (query.isNotEmpty() && !query.endsWith(" ")) {
                                onQueryChange("$query ")
                            }
                        },
                        modifier = Modifier.weight(1.55f),
                    )
                    TvExpressiveKeypadAction(
                        label = "⌫",
                        contentDescription = "Backspace",
                        shape = ConnectedRightShape,
                        containerColor = palette.surfaceHighest,
                        contentColor = palette.onSurface,
                        onClick = {
                            if (query.isNotEmpty()) {
                                onQueryChange(query.dropLast(1))
                            }
                        },
                        modifier = Modifier.weight(0.95f),
                    )
                }

                TvExpressivePrimaryKey(
                    label = "Search",
                    icon = AmuseicIcons.SearchOutlined,
                    onClick = onSubmit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasVoiceSearch) {
                    TvExpressiveUtilityPill(
                        label = "Voice",
                        icon = AmuseicIcons.Sing,
                        tonalAccent = true,
                        onClick = onVoiceClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                TvExpressiveUtilityPill(
                    label = if (useSystemIme) "Keypad" else "Keyboard",
                    icon = AmuseicIcons.Edit,
                    tonalAccent = useSystemIme,
                    onClick = { useSystemIme = !useSystemIme },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (useSystemIme) {
                    TvDpadTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = "Artists, songs, albums, playlists…",
                        leadingIcon = AmuseicIcons.SearchOutlined,
                        imeAction = ImeAction.Search,
                        onAction = onSubmit,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TvExpressiveSearchBar(
                        query = query,
                        isLoading = isLoading,
                        onClick = {
                            if (query.isNotBlank()) onSubmit() else useSystemIme = true
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (query.isNotEmpty()) {
                    TvExpressiveIconButton(
                        icon = AmuseicIcons.Close,
                        contentDescription = "Clear search",
                        onClick = onClearQuery,
                        size = 44.dp,
                        iconSize = 18.dp,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRestorer(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (query.isNotBlank()) {
                    if (suggestions.isNotEmpty()) {
                        val termSuggestions = suggestions.filter { it.kind == "term" || it.artworkUrl.isBlank() }
                        val mediaSuggestions = suggestions.filter { it.kind != "term" && it.artworkUrl.isNotBlank() }

                        if (termSuggestions.isNotEmpty()) {
                            item(key = "sug_terms_header", contentType = "section_header") {
                                Text(
                                    text = "Suggestions",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                                )
                            }
                            item(key = "sug_terms_row", contentType = "terms_row") {
                                val displayTerms = remember(termSuggestions) { termSuggestions.take(10) }
                                LazyRow(
                                    modifier = Modifier.focusRestorer(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(end = 12.dp),
                                ) {
                                    items(
                                        items = displayTerms,
                                        key = { "term_${it.id}_${it.title}" },
                                        contentType = { "term_chip" },
                                    ) { item ->
                                        TvExpressiveTermChip(
                                            label = item.title,
                                            onClick = { onSelectSuggestion(item) },
                                        )
                                    }
                                }
                            }
                        }

                        if (mediaSuggestions.isNotEmpty()) {
                            val rowsPerCol = if (termSuggestions.isNotEmpty()) 2 else 3
                            item(key = "sug_media_header", contentType = "section_header") {
                                Text(
                                    text = "Top Matches",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.onSurfaceVariant,
                                    modifier = Modifier.padding(
                                        start = 4.dp,
                                        top = if (termSuggestions.isNotEmpty()) 8.dp else 2.dp,
                                    ),
                                )
                            }
                            item(key = "sug_media_grid", contentType = "media_grid") {
                                val mediaColumns = remember(mediaSuggestions, rowsPerCol) {
                                    mediaSuggestions.take(12).chunked(rowsPerCol)
                                }
                                LazyRow(
                                    modifier = Modifier.focusRestorer(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(end = 12.dp),
                                ) {
                                    itemsIndexed(
                                        items = mediaColumns,
                                        key = { colIdx, _ -> "media_col_$colIdx" },
                                        contentType = { _, _ -> "media_col" },
                                    ) { _, colItems ->
                                        Column(
                                            modifier = Modifier.width(256.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            colItems.forEach { item ->
                                                TvExpressiveSuggestionRow(
                                                    item = item,
                                                    onClick = { onSelectSuggestion(item) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (!isLoading) {
                        item(key = "submit_prompt") {
                            Surface(
                                onClick = onSubmit,
                                modifier = Modifier.fillMaxWidth(),
                                shape = ClickableSurfaceDefaults.shape(
                                    shape = TvShapes.Card,
                                    focusedShape = TvShapes.CardFocused,
                                ),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = palette.surfaceLow,
                                    contentColor = palette.onSurface,
                                    focusedContainerColor = palette.focusContainer,
                                    focusedContentColor = palette.onFocusContainer,
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                                border = ClickableSurfaceDefaults.border(
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, palette.focusBorder),
                                        shape = TvShapes.CardFocused,
                                    ),
                                ),
                                glow = ClickableSurfaceDefaults.glow(
                                    focusedGlow = Glow(palette.focusGlow, 10.dp),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(palette.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = AmuseicIcons.SearchOutlined,
                                            contentDescription = null,
                                            tint = palette.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Search for \"$query\"",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (scope == "library") "In your Library" else "In Apple Music",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.alpha(0.72f),
                                        )
                                    }
                                    Icon(
                                        imageVector = AmuseicIcons.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (recentItems.isNotEmpty()) {
                        item(key = "recent_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Recent",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.onSurface,
                                )
                                TvTonalButton(
                                    text = "Clear",
                                    onClick = onClearRecent,
                                )
                            }
                        }

                        item(key = "recent_horizontal_grid", contentType = "recent_grid") {
                            val recentColumns = remember(recentItems) { recentItems.take(10).chunked(2) }
                            LazyRow(
                                modifier = Modifier.focusRestorer(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(end = 12.dp),
                            ) {
                                itemsIndexed(
                                    items = recentColumns,
                                    key = { colIdx, _ -> "recent_col_$colIdx" },
                                    contentType = { _, _ -> "recent_col" },
                                ) { _, colItems ->
                                    Column(
                                        modifier = Modifier.width(268.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        colItems.forEach { recent ->
                                            TvExpressiveRecentRow(
                                                item = recent,
                                                onClick = { onActivateRecent(recent) },
                                                onRemove = { onRemoveRecent(recent.key) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "recent_spacer") {
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    val browseShelves = landingPage?.shelves.orEmpty()
                    if (browseShelves.isNotEmpty()) {
                        items(
                            items = browseShelves,
                            key = { "browse_cat_${it.id}_${it.title}" },
                        ) { shelf ->
                            TvMediaShelf(
                                shelf = shelf,
                                currentTrackId = currentTrackId,
                                downloadedTrackIds = downloadedTrackIds,
                                startPadding = 0.dp,
                                endPadding = 12.dp,
                                categoryColumns = 2,
                                onOpenLockup = onOpenLockup,
                                onSeeAll = onSeeAll,
                                onPlayTrack = onPlayTrack,
                                onOpenTrackMenu = onOpenTrackMenu,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvSearchResultsView(
    query: String,
    scope: String,
    resultsPage: RoutePageUi,
    isLoading: Boolean,
    currentTrackId: String?,
    downloadedTrackIds: Set<String>,
    hasVoiceSearch: Boolean,
    onVoiceClick: () -> Unit,
    onEditQuery: () -> Unit,
    onClearSearch: () -> Unit,
    onScopeChange: (String) -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: (String) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
) {
    val palette = LocalTvPalette.current
    var selectedFilter by rememberSaveable(resultsPage.path) { mutableStateOf(FILTER_ALL) }

    val nonEmptyShelves = remember(resultsPage.shelves) {
        resultsPage.shelves.filter { it.items.isNotEmpty() || it.tracks.isNotEmpty() }
    }
    val filterOptions = remember(resultsPage.tracks, nonEmptyShelves) {
        buildList {
            add(FILTER_ALL to "All")
            if (resultsPage.tracks.isNotEmpty()) {
                add(FILTER_SONGS to "Songs")
            }
            nonEmptyShelves.forEach { shelf ->
                val label = shelf.title.ifBlank { shelf.headerEyebrow }.trim()
                if (label.isNotBlank() && none { it.second.equals(label, ignoreCase = true) }) {
                    add("shelf_${shelf.id}_$label" to label)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(top = 24.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "results_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvMetrics.ScreenHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onEditQuery,
                        modifier = Modifier.weight(1f),
                        shape = ClickableSurfaceDefaults.shape(
                            shape = TvShapes.Pill,
                            focusedShape = TvShapes.ButtonFocused,
                        ),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = palette.surfaceHigh,
                            contentColor = palette.onSurface,
                            focusedContainerColor = palette.focusContainer,
                            focusedContentColor = palette.onFocusContainer,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(
                                border = BorderStroke(2.dp, palette.focusBorder),
                                shape = TvShapes.ButtonFocused,
                            ),
                        ),
                        glow = ClickableSurfaceDefaults.glow(
                            focusedGlow = Glow(palette.focusGlow, 10.dp),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = AmuseicIcons.SearchOutlined,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = query.ifBlank { "Search" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.alpha(0.68f),
                            )
                        }
                    }

                    if (hasVoiceSearch) {
                        TvExpressiveIconButton(
                            icon = AmuseicIcons.Sing,
                            contentDescription = "Voice search",
                            onClick = onVoiceClick,
                            size = 42.dp,
                            iconSize = 18.dp,
                        )
                    }

                    TvExpressiveScopeGroup(
                        scope = scope,
                        onScopeChange = onScopeChange,
                    )

                    TvExpressiveIconButton(
                        icon = AmuseicIcons.Close,
                        contentDescription = "Clear search",
                        onClick = onClearSearch,
                        size = 42.dp,
                        iconSize = 18.dp,
                    )
                }

                if (filterOptions.size > 1) {
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filterOptions, key = { it.first }) { (key, label) ->
                            TvExpressiveFilterChip(
                                label = label,
                                selected = selectedFilter == key,
                                onClick = { selectedFilter = key },
                            )
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item(key = "results_loading") {
                Row(
                    modifier = Modifier.padding(horizontal = TvMetrics.ScreenHorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ExpressiveLoadingIndicator(color = palette.primary, modifier = Modifier.size(24.dp))
                    Text(
                        text = "Searching…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
        }

        val hasAnyResults = resultsPage.tracks.isNotEmpty() || nonEmptyShelves.isNotEmpty()
        if (!hasAnyResults && !isLoading) {
            item(key = "results_empty") {
                TvCenteredMessage(
                    title = "No results for \"$query\"",
                    message = "Try a different spelling or switch between Apple Music and Library.",
                    actionLabel = "Edit Search",
                    onAction = onEditQuery,
                )
            }
        } else if (selectedFilter == FILTER_ALL) {
            val topShelf = nonEmptyShelves.firstOrNull {
                it.title.contains("Top", ignoreCase = true) || it.kind.equals("top_search", ignoreCase = true)
            }
            if (topShelf != null) {
                item(key = "sr_top_${topShelf.id}_${topShelf.title}") {
                    TvMediaShelf(
                        shelf = topShelf,
                        currentTrackId = currentTrackId,
                        downloadedTrackIds = downloadedTrackIds,
                        onOpenLockup = onOpenLockup,
                        onSeeAll = onSeeAll,
                        onPlayTrack = onPlayTrack,
                        onOpenTrackMenu = onOpenTrackMenu,
                    )
                }
            }

            if (resultsPage.tracks.isNotEmpty()) {
                item(key = "sr_songs_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = TvMetrics.ScreenHorizontalPadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Songs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.onSurface,
                        )
                        if (resultsPage.tracks.size > 6) {
                            TvTonalButton(
                                text = "See all (${resultsPage.tracks.size})",
                                onClick = { selectedFilter = FILTER_SONGS },
                            )
                        }
                    }
                }
                item(key = "sr_songs_horizontal_grid", contentType = "songs_grid") {
                    val songColumns = remember(resultsPage.tracks) {
                        resultsPage.tracks.take(18).chunked(3)
                    }
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(horizontal = TvMetrics.ScreenHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
                            items = songColumns,
                            key = { colIdx, _ -> "sr_all_col_$colIdx" },
                            contentType = { _, _ -> "song_col" },
                        ) { _, colTracks ->
                            Column(
                                modifier = Modifier.width(320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                colTracks.forEach { track ->
                                    TvExpressiveSongTile(
                                        track = track,
                                        isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                                        isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                                        onClick = { onPlayTrack(track, resultsPage.tracks) },
                                        onLongClick = { onOpenTrackMenu(track) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val remainingShelves = if (topShelf != null) {
                nonEmptyShelves.filterNot { it === topShelf }
            } else {
                nonEmptyShelves
            }
            items(remainingShelves, key = { "sr_shelf_${it.id}_${it.title}" }) { shelf ->
                TvMediaShelf(
                    shelf = shelf,
                    currentTrackId = currentTrackId,
                    downloadedTrackIds = downloadedTrackIds,
                    onOpenLockup = onOpenLockup,
                    onSeeAll = onSeeAll,
                    onPlayTrack = onPlayTrack,
                    onOpenTrackMenu = onOpenTrackMenu,
                )
            }
        } else if (selectedFilter == FILTER_SONGS) {
            item(key = "sr_songs_full_horizontal_grid", contentType = "songs_grid") {
                val songColumns = remember(resultsPage.tracks) {
                    resultsPage.tracks.take(30).chunked(3)
                }
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(horizontal = TvMetrics.ScreenHorizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(
                        items = songColumns,
                        key = { colIdx, _ -> "sr_song_col_$colIdx" },
                        contentType = { _, _ -> "song_col" },
                    ) { _, colTracks ->
                        Column(
                            modifier = Modifier.width(330.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            colTracks.forEach { track ->
                                TvExpressiveSongTile(
                                    track = track,
                                    isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                                    isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                                    onClick = { onPlayTrack(track, resultsPage.tracks) },
                                    onLongClick = { onOpenTrackMenu(track) },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val targetShelf = nonEmptyShelves.firstOrNull { shelf ->
                val label = shelf.title.ifBlank { shelf.headerEyebrow }.trim()
                selectedFilter == "shelf_${shelf.id}_$label"
            }
            if (targetShelf != null) {
                if (targetShelf.tracks.isNotEmpty() && targetShelf.items.isEmpty()) {
                    item(key = "sr_ft_horizontal_grid", contentType = "songs_grid") {
                        val songColumns = remember(targetShelf.tracks) {
                            targetShelf.tracks.take(30).chunked(3)
                        }
                        LazyRow(
                            modifier = Modifier.focusRestorer(),
                            contentPadding = PaddingValues(horizontal = TvMetrics.ScreenHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(
                                items = songColumns,
                                key = { colIdx, _ -> "sr_ft_col_$colIdx" },
                                contentType = { _, _ -> "song_col" },
                            ) { _, colTracks ->
                                Column(
                                    modifier = Modifier.width(330.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    colTracks.forEach { track ->
                                        TvExpressiveSongTile(
                                            track = track,
                                            isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                                            isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                                            onClick = { onPlayTrack(track, targetShelf.tracks) },
                                            onLongClick = { onOpenTrackMenu(track) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val isWideShelf = targetShelf.kind.contains("video", ignoreCase = true) ||
                        targetShelf.kind.contains("wide", ignoreCase = true)
                    item(key = "sr_shelf_horizontal_grid_${targetShelf.id}", contentType = "card_grid") {
                        val cardColumns = remember(targetShelf.items) { targetShelf.items.chunked(2) }
                        LazyRow(
                            modifier = Modifier.focusRestorer(),
                            contentPadding = PaddingValues(horizontal = TvMetrics.ScreenHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                        ) {
                            itemsIndexed(
                                items = cardColumns,
                                key = { colIdx, _ -> "sr_grid_${targetShelf.id}_$colIdx" },
                                contentType = { _, _ -> if (isWideShelf) "wide_card_col" else "card_col" },
                            ) { _, colItems ->
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    colItems.forEach { item ->
                                        TvExpressiveCard(
                                            item = item,
                                            fixedWidth = true,
                                            forceWide = isWideShelf,
                                            onClick = { onOpenLockup(item) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvExpressiveSearchBar(
    query: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    val reducedMotion = LocalReducedMotion.current
    val cursorAlphaState = if (query.isNotEmpty() && !reducedMotion) {
        val infinite = rememberInfiniteTransition(label = "tvSearchCursor")
        infinite.animateFloat(
            initialValue = 1f,
            targetValue = 0.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(550, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Reverse,
            ),
            label = "tvCursorAlpha",
        )
    } else {
        null
    }

    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.Pill,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surfaceHigh,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.surfaceHighest,
            focusedContentColor = palette.onSurface,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 10.dp),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = AmuseicIcons.SearchOutlined,
                contentDescription = null,
                tint = if (query.isNotEmpty()) palette.primary else palette.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search songs, artists, albums…",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = query,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(2.dp))
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(20.dp)
                            .graphicsLayer {
                                alpha = cursorAlphaState?.value ?: if (query.isNotEmpty()) 1f else 0f
                            }
                            .clip(CircleShape)
                            .background(palette.primary),
                    )
                }
            }
            if (isLoading) {
                ExpressiveLoadingIndicator(
                    color = palette.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun TvExpressiveScopeGroup(
    scope: String,
    onScopeChange: (String) -> Unit,
    fillWidth: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    val options = listOf("apple_music" to "Apple Music", "library" to "Library")

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { idx, (key, label) ->
            val isSelected = (scope == "library" && key == "library") || (scope != "library" && key == "apple_music")
            val restShape = if (idx == 0) ConnectedLeftShape else ConnectedRightShape
            val activeShape = if (isSelected) TvShapes.Pill else restShape
            Surface(
                onClick = { onScopeChange(key) },
                modifier = Modifier
                    .height(34.dp)
                    .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    },
                shape = ClickableSurfaceDefaults.shape(
                    shape = activeShape,
                    focusedShape = TvShapes.ButtonFocused,
                ),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) palette.primaryContainer else palette.surfaceHigh,
                    contentColor = if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant,
                    focusedContainerColor = palette.focusContainer,
                    focusedContentColor = palette.onFocusContainer,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(1.8.dp, palette.focusBorder),
                        shape = TvShapes.ButtonFocused,
                    ),
                ),
                glow = ClickableSurfaceDefaults.glow(
                    focusedGlow = Glow(palette.focusGlow, 8.dp),
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvExpressiveKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(32.dp),
        shape = ClickableSurfaceDefaults.shape(
            shape = CircleShape,
            focusedShape = RoundedCornerShape(10.dp),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surfaceHigh,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.5.dp, palette.focusBorder),
                shape = RoundedCornerShape(10.dp),
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 8.dp),
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TvExpressiveKeypadAction(
    label: String,
    shape: Shape,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = label,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(34.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = ClickableSurfaceDefaults.shape(
            shape = shape,
            focusedShape = RoundedCornerShape(11.dp),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.5.dp, palette.focusBorder),
                shape = RoundedCornerShape(11.dp),
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 8.dp),
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvExpressivePrimaryKey(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.Pill,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.primary,
            contentColor = palette.onPrimary,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 12.dp),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvExpressiveUtilityPill(
    label: String,
    icon: ImageVector,
    tonalAccent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.Pill,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (tonalAccent) palette.primaryContainer else palette.surfaceHigh,
            contentColor = if (tonalAccent) palette.onPrimaryContainer else palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.8.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 8.dp),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvExpressiveFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Tab
            this.selected = selected
        },
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.Pill,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) palette.primaryContainer else palette.surfaceHigh,
            contentColor = if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.8.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 8.dp),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = AmuseicIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TvExpressiveSuggestionRow(
    item: SearchSuggestionUi,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val isArtist = item.kind.contains("artist", ignoreCase = true)
    val isTerm = item.kind == "term" || item.artworkUrl.isBlank()

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.ListItem,
            focusedShape = TvShapes.ListItemFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.8.dp, palette.focusBorder),
                shape = TvShapes.ListItemFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 10.dp),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!isTerm) {
                AsyncImage(
                    model = resizedArtworkUrl(item.artworkUrl, 192),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(if (isArtist) CircleShape else RoundedCornerShape(10.dp))
                        .background(palette.surfaceHigh),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceHigh.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AmuseicIcons.SearchOutlined,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) {
                        TvExplicitBadge()
                    }
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(0.72f),
                    )
                }
            }

            Icon(
                imageVector = AmuseicIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .size(16.dp)
                    .alpha(0.6f),
            )
        }
    }
}

@Composable
private fun TvExpressiveRecentRow(
    item: RecentSearchItemUi,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val isArtist = item.kind.contains("artist", ignoreCase = true)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier.weight(1f),
            shape = ClickableSurfaceDefaults.shape(
                shape = TvShapes.ListItem,
                focusedShape = TvShapes.ListItemFocused,
            ),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = palette.onSurface,
                focusedContainerColor = palette.focusContainer,
                focusedContentColor = palette.onFocusContainer,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(1.8.dp, palette.focusBorder),
                    shape = TvShapes.ListItemFocused,
                ),
            ),
            glow = ClickableSurfaceDefaults.glow(
                focusedGlow = Glow(palette.focusGlow, 10.dp),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (item.artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = resizedArtworkUrl(item.artworkUrl, 192),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(if (isArtist) CircleShape else RoundedCornerShape(10.dp))
                            .background(palette.surfaceHigh),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceHigh.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.SearchOutlined,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.isExplicit) {
                            TvExplicitBadge()
                        }
                    }
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.alpha(0.72f),
                        )
                    }
                }
            }
        }

        TvExpressiveIconButton(
            icon = AmuseicIcons.Delete,
            contentDescription = "Remove recent search",
            onClick = onRemove,
            size = 38.dp,
            iconSize = 16.dp,
        )
    }
}

@Composable
private fun rememberSearchLongClickGuard(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
): Pair<() -> Unit, (() -> Unit)?> {
    val lastLongClickAtMs = remember { mutableLongStateOf(-1000L) }
    val guardedLongClick = onLongClick?.let { cb ->
        {
            lastLongClickAtMs.longValue = android.os.SystemClock.uptimeMillis()
            cb()
        }
    }
    val guardedClick = {
        if (android.os.SystemClock.uptimeMillis() - lastLongClickAtMs.longValue > 500L) {
            onClick()
        }
    }
    return guardedClick to guardedLongClick
}

@Composable
private fun TvExpressiveTermChip(
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.Pill,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surfaceHigh,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.8.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 8.dp),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = AmuseicIcons.SearchOutlined,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvExpressiveSongTile(
    track: TrackUi,
    isPlaying: Boolean,
    isDownloaded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val (guardedClick, guardedLongClick) = rememberSearchLongClickGuard(
        onClick = onClick,
        onLongClick = onLongClick,
    )

    Surface(
        onClick = guardedClick,
        onLongClick = guardedLongClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(
            shape = TvShapes.ListItem,
            focusedShape = TvShapes.ListItemFocused,
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPlaying) palette.primaryContainer.copy(alpha = 0.55f) else palette.surfaceLow.copy(alpha = 0.72f),
            contentColor = if (isPlaying) palette.onPrimaryContainer else palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.8.dp, palette.focusBorder),
                shape = TvShapes.ListItemFocused,
            ),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(palette.focusGlow, 10.dp),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (track.artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = resizedArtworkUrl(track.artworkUrl, 192),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = AmuseicIcons.Songs,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.Waveform,
                            contentDescription = "Playing",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.isExplicit) {
                        TvExplicitBadge()
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (isDownloaded) {
                        Icon(
                            imageVector = AmuseicIcons.Downloaded,
                            contentDescription = "Downloaded",
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(0.75f),
                        )
                    }
                    Text(
                        text = track.artist.ifBlank { track.album },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(0.74f),
                    )
                }
            }
        }
    }
}
