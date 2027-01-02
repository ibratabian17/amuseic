package com.amuseic.app.tv

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.PinUi
import com.amuseic.app.bridge.RecentSearchItemUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.SearchSuggestionUi
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.isMusicVideoKind
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.theme.AmuseicColorMath

@OptIn(UnstableApi::class)
@Composable
fun TvCatalogScreen(
    title: String,
    page: RoutePageUi?,
    isLoading: Boolean,
    error: String?,
    showSignInCard: Boolean,
    currentTrackId: String?,
    downloadedTrackIds: Set<String>,
    animatedArtEnabled: Boolean,
    onRetry: () -> Unit,
    onSignInClick: () -> Unit,
    onBrowseNewClick: () -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: (String) -> Unit,
    onPlayAll: (List<TrackUi>) -> Unit,
    onPlayShuffled: (List<TrackUi>) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
) {
    val palette = LocalTvPalette.current

    if (isLoading && page == null) {
        TvCenteredMessage(title = title, message = "Loading…", isLoading = true)
        return
    }
    if (error != null && page == null) {
        TvCenteredMessage(title = title, message = error, actionLabel = "Retry", onAction = onRetry)
        return
    }

    val shelves = page?.shelves.orEmpty()
    val tracks = page?.tracks.orEmpty()
    val previewTracks = remember(tracks) { tracks.take(60) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
        contentPadding = PaddingValues(top = TvMetrics.ScreenVerticalPadding, bottom = 64.dp),
        verticalArrangement = Arrangement.spacedBy(TvMetrics.ShelfVerticalSpacing),
    ) {
        if (showSignInCard) {
            item(key = "home_sign_in_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvMetrics.ScreenHorizontalPadding)
                        .clip(TvShapes.Hero)
                        .background(palette.surfaceLow)
                        .border(1.dp, palette.outline, TvShapes.Hero)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Sign in to Apple Music",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.onSurface,
                        )
                        Text(
                            text = "Access your library, personalized mixes, synced lyrics, and full lossless playback.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPrimaryButton(text = "Sign In", icon = AmuseicIcons.Account, onClick = onSignInClick)
                        TvTonalButton(text = "Browse New", onClick = onBrowseNewClick)
                    }
                }
            }
        }

        item(key = "catalog_plain_title") {
            Text(
                text = page?.title?.ifBlank { title } ?: title,
                style = MaterialTheme.typography.displaySmall,
                color = palette.onSurface,
                modifier = Modifier.padding(horizontal = TvMetrics.ScreenHorizontalPadding),
            )
        }

        if (tracks.isNotEmpty()) {
            item(key = "top_tracks_heading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvMetrics.ScreenHorizontalPadding),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Tracks",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPrimaryButton(text = "Play All", icon = AmuseicIcons.Play, onClick = { onPlayAll(tracks) })
                        TvTonalButton(text = "Shuffle", icon = AmuseicIcons.Shuffle, onClick = { onPlayShuffled(tracks) })
                    }
                }
            }
            itemsIndexed(
                items = previewTracks,
                key = { idx, t -> "cat_${t.id}_$idx" },
                contentType = { _, _ -> "track_row" },
            ) { idx, track ->
                Box(modifier = Modifier.padding(horizontal = TvMetrics.ScreenHorizontalPadding)) {
                    TvTrackRow(
                        track = track,
                        index = idx + 1,
                        isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                        isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                        onClick = { onPlayTrack(track, tracks) },
                        onMoreClick = { onOpenTrackMenu(track) },
                    )
                }
            }
        }

        items(
            items = shelves,
            key = { "${it.id}_${it.title}" },
            contentType = { "media_shelf" },
        ) { shelf ->
            TvMediaShelf(
                shelf = shelf,
                currentTrackId = currentTrackId,
                downloadedTrackIds = downloadedTrackIds,
                animatedArtEnabled = animatedArtEnabled,
                onOpenLockup = onOpenLockup,
                onSeeAll = onSeeAll,
                onPlayTrack = onPlayTrack,
                onOpenTrackMenu = onOpenTrackMenu,
            )
        }

        if (shelves.isEmpty() && tracks.isEmpty() && !showSignInCard) {
            item(key = "empty") {
                Text(
                    text = "Nothing to show right now.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = TvMetrics.ScreenHorizontalPadding)
                        .focusable(),
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun TvDetailScreen(
    page: RoutePageUi?,
    isLoading: Boolean,
    error: String?,
    currentTrackId: String?,
    downloadedTrackIds: Set<String>,
    isPinned: Boolean,
    ambientPageTint: Boolean,
    animatedArtEnabled: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onArtistClick: (String) -> Unit,
    onPlayAll: (List<TrackUi>) -> Unit,
    onPlayShuffled: (List<TrackUi>) -> Unit,
    onPlayContainer: (String, String, Boolean) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
    onToggleFavorite: (String, String, Boolean) -> Unit,
    onToggleLibrary: (String, String, Boolean) -> Unit,
    onTogglePin: (String) -> Unit,
    onDownloadContainer: (String, String) -> Unit,
    onRemoveContainerDownloads: (List<String>) -> Unit,
    onFollowProfile: (String) -> Unit,
    onUnfollowProfile: (String) -> Unit,
    onCancelFollowRequest: (String) -> Unit,
    onAcceptFollowRequest: (String) -> Unit,
    onRejectFollowRequest: (String) -> Unit,
    onOpenBio: (String, String) -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: (String) -> Unit,
) {
    val palette = LocalTvPalette.current

    if (isLoading && page == null) {
        TvCenteredMessage(title = "Loading", message = "Fetching details…", isLoading = true)
        return
    }
    if (error != null && page == null) {
        TvCenteredMessage(title = "Error", message = error, actionLabel = "Retry", onAction = onRetry)
        return
    }
    if (page == null) {
        TvCenteredMessage(title = "Loading", message = "Fetching details…", isLoading = true)
        return
    }

    val playFocus = remember { FocusRequester() }
    var showMoreActionsDialog by rememberSaveable(page.path) { mutableStateOf(false) }
    LaunchedEffect(page.path) { runCatching { playFocus.requestFocus() } }

    val isArtist = page.resourceKind.contains("artist", ignoreCase = true)
    val isProfile = page.path.startsWith("/profile/")
    val useLeanbackSplit = page.tracks.isNotEmpty() && !isArtist && !isProfile
    val adaptedTint = remember(page.bgColor, ambientPageTint, palette.isDark) {
        if (ambientPageTint) AmuseicColorMath.adaptedPageBg(page.bgColor, isDark = palette.isDark) else null
    }

    val allTracksDownloaded = page.tracks.isNotEmpty() && page.tracks.all {
        it.id in downloadedTrackIds || it.catalogId in downloadedTrackIds
    }
    val artistRoute = remember(page.artistId) {
        val id = page.artistId.trim()
        when {
            id.isEmpty() -> null
            id.startsWith("r.") || id.startsWith("l.") -> "/library/artist/$id"
            else -> "/artist/$id"
        }
    }
    val hasAtmos = remember(page.audioTraits) {
        page.audioTraits.any {
            it.contains("atmos", ignoreCase = true) ||
                it.contains("dolby", ignoreCase = true) ||
                it.contains("spatial", ignoreCase = true)
        }
    }
    val hasLossless = remember(page.audioTraits) {
        page.audioTraits.any { it.contains("lossless", ignoreCase = true) }
    }
    val metaLine = remember(page.subtitle, page.tracks.size, page.releaseDate) {
        buildList {
            if (page.subtitle.isNotBlank()) add(page.subtitle)
            if (page.tracks.isNotEmpty()) {
                add("${page.tracks.size} ${if (page.tracks.size == 1) "song" else "songs"}")
            }
            if (page.releaseDate.isNotBlank()) add(page.releaseDate.take(4))
        }.joinToString(" • ")
    }
    val coverUrl = page.artworkUrl.ifBlank { page.heroArtworkUrl }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .let { mod ->
                if (adaptedTint != null) {
                    mod.background(
                        Brush.verticalGradient(
                            0f to adaptedTint.copy(alpha = if (palette.isDark) 0.16f else 0.12f),
                            0.45f to Color.Transparent,
                        ),
                    )
                } else {
                    mod
                }
            },
    ) {
        if (useLeanbackSplit) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.37f)
                        .fillMaxHeight()
                        .padding(
                            start = TvMetrics.ScreenHorizontalPadding,
                            top = 40.dp,
                            bottom = 32.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(TvMetrics.DetailCoverSize)
                            .clip(TvShapes.Card)
                            .background(palette.surfaceHigh),
                    ) {
                        if (coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = page.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (animatedArtEnabled && page.videoUrl.isNotBlank()) {
                            AnimatedArtworkVideo(
                                videoUrl = page.videoUrl,
                                isPlaying = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = page.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (metaLine.isNotBlank() || hasAtmos || hasLossless) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (metaLine.isNotBlank()) {
                                    Text(
                                        text = metaLine,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                if (hasAtmos) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_badges_dolby_atmos),
                                        contentDescription = "Dolby Atmos",
                                        tint = palette.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else if (hasLossless) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_badges_lossless),
                                        contentDescription = "Lossless",
                                        tint = palette.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvPrimaryButton(
                            text = "Play",
                            icon = AmuseicIcons.Play,
                            onClick = { onPlayAll(page.tracks) },
                            modifier = Modifier.focusRequester(playFocus),
                        )
                        TvExpressiveIconButton(
                            icon = AmuseicIcons.Shuffle,
                            contentDescription = "Shuffle",
                            onClick = { onPlayShuffled(page.tracks) },
                        )
                        if (page.resourceId.isNotBlank()) {
                            TvExpressiveIconButton(
                                icon = if (page.inLibrary) AmuseicIcons.Check else AmuseicIcons.AddToLibrary,
                                contentDescription = if (page.inLibrary) "In Library" else "Add to Library",
                                active = page.inLibrary,
                                onClick = { onToggleLibrary(page.resourceKind, page.resourceId, page.inLibrary) },
                            )
                        }
                        TvExpressiveIconButton(
                            icon = AmuseicIcons.MoreHoriz,
                            contentDescription = "More options",
                            onClick = { showMoreActionsDialog = true },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(
                        top = 36.dp,
                        bottom = 72.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = page.tracks,
                        key = { idx, t -> "det_${t.id}_$idx" },
                        contentType = { _, _ -> "track_row" },
                    ) { idx, track ->
                        Box(
                            modifier = Modifier.padding(
                                start = 8.dp,
                                end = TvMetrics.ScreenHorizontalPadding,
                            ),
                        ) {
                            TvTrackRow(
                                track = track,
                                index = if (track.trackNumber > 0) track.trackNumber else idx + 1,
                                isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                                isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                                onClick = { onPlayTrack(track, page.tracks) },
                                onMoreClick = { onOpenTrackMenu(track) },
                            )
                        }
                    }

                    if (page.shelves.isNotEmpty()) {
                        item(key = "det_shelves_spacer", contentType = "spacer") { Spacer(Modifier.height(24.dp)) }
                        items(
                            items = page.shelves,
                            key = { "det_shelf_${it.id}_${it.title}" },
                            contentType = { "media_shelf" },
                        ) { shelf ->
                            Box(modifier = Modifier.padding(bottom = 12.dp)) {
                                TvMediaShelf(
                                    shelf = shelf,
                                    currentTrackId = currentTrackId,
                                    downloadedTrackIds = downloadedTrackIds,
                                    animatedArtEnabled = animatedArtEnabled,
                                    startPadding = 18.dp,
                                    endPadding = TvMetrics.ScreenHorizontalPadding,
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 36.dp, bottom = 72.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                item(key = "detail_hero") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = TvMetrics.ScreenHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val coverShape = if (isArtist || isProfile) CircleShape else RoundedCornerShape(18.dp)
                        Box(
                            modifier = Modifier
                                .size(188.dp)
                                .clip(coverShape)
                                .background(palette.surfaceHigh),
                        ) {
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = page.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (animatedArtEnabled && page.videoUrl.isNotBlank()) {
                                AnimatedArtworkVideo(
                                    videoUrl = page.videoUrl,
                                    isPlaying = true,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = page.title,
                                style = MaterialTheme.typography.displaySmall,
                                color = palette.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (page.subtitle.isNotBlank()) {
                                Text(
                                    text = page.subtitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val canPlay = page.tracks.isNotEmpty() || (page.resourceId.isNotBlank() && !isProfile)
                                if (canPlay) {
                                    TvPrimaryButton(
                                        text = "Play",
                                        icon = AmuseicIcons.Play,
                                        onClick = {
                                            if (page.tracks.isNotEmpty()) onPlayAll(page.tracks)
                                            else onPlayContainer(page.resourceKind, page.resourceId, false)
                                        },
                                        modifier = Modifier.focusRequester(playFocus),
                                    )
                                    TvTonalButton(
                                        text = "Shuffle",
                                        icon = AmuseicIcons.Shuffle,
                                        onClick = {
                                            if (page.tracks.isNotEmpty()) onPlayShuffled(page.tracks)
                                            else onPlayContainer(page.resourceKind, page.resourceId, true)
                                        },
                                    )
                                }
                                if (isProfile && page.resourceId.isNotBlank() && !page.isOwnProfile) {
                                    when (page.followState.lowercase()) {
                                        "following" -> TvTonalButton(
                                            text = "Following",
                                            active = true,
                                            onClick = { onUnfollowProfile(page.resourceId) },
                                        )
                                        "requested" -> TvOutlinedActionButton(
                                            text = "Requested",
                                            onClick = { onCancelFollowRequest(page.resourceId) },
                                        )
                                        "incoming_request" -> {
                                            TvPrimaryButton(text = "Accept", onClick = { onAcceptFollowRequest(page.resourceId) })
                                            TvOutlinedActionButton(text = "Decline", onClick = { onRejectFollowRequest(page.resourceId) })
                                        }
                                        else -> TvPrimaryButton(
                                            text = "Follow",
                                            onClick = { onFollowProfile(page.resourceId) },
                                        )
                                    }
                                }
                                if (page.resourceId.isNotBlank() && !isProfile) {
                                    TvExpressiveIconButton(
                                        icon = if (page.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                        contentDescription = if (page.isFavorited) "Favorited" else "Favorite",
                                        active = page.isFavorited,
                                        onClick = { onToggleFavorite(page.resourceKind, page.resourceId, page.isFavorited) },
                                    )
                                }
                                if (page.editorialNotes.isNotBlank() || page.resourceId.isNotBlank()) {
                                    TvExpressiveIconButton(
                                        icon = AmuseicIcons.Info,
                                        contentDescription = "More options",
                                        onClick = { showMoreActionsDialog = true },
                                    )
                                }
                            }
                        }
                    }
                }

                items(
                    items = page.shelves,
                    key = { "det_shelf_${it.id}_${it.title}" },
                    contentType = { "media_shelf" },
                ) { shelf ->
                    TvMediaShelf(
                        shelf = shelf,
                        currentTrackId = currentTrackId,
                        downloadedTrackIds = downloadedTrackIds,
                        animatedArtEnabled = animatedArtEnabled,
                        onOpenLockup = onOpenLockup,
                        onSeeAll = onSeeAll,
                        onPlayTrack = onPlayTrack,
                        onOpenTrackMenu = onOpenTrackMenu,
                    )
                }
            }
        }

        if (showMoreActionsDialog) {
            TvDialogContainer(onDismiss = { showMoreActionsDialog = false }, width = 440.dp) {
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (page.editorialNotes.isNotBlank()) {
                    Text(
                        text = page.editorialNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (artistRoute != null && !isArtist && !isProfile) {
                        TvTonalButton(
                            text = "Go to ${page.subtitle.ifBlank { "Artist" }}",
                            icon = AmuseicIcons.Account,
                            onClick = {
                                showMoreActionsDialog = false
                                onArtistClick(artistRoute)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (page.resourceId.isNotBlank() && !isProfile) {
                        if (useLeanbackSplit) {
                            TvTonalButton(
                                text = if (page.isFavorited) "Remove from Favorites" else "Favorite",
                                icon = if (page.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                active = page.isFavorited,
                                onClick = { onToggleFavorite(page.resourceKind, page.resourceId, page.isFavorited) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        TvTonalButton(
                            text = if (isPinned) "Unpin from Library" else "Pin to Library",
                            icon = if (isPinned) AmuseicIcons.PinFilled else AmuseicIcons.PinOutlined,
                            active = isPinned,
                            onClick = { onTogglePin(page.resourceId) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (page.tracks.isNotEmpty()) {
                            TvTonalButton(
                                text = if (allTracksDownloaded) "Remove Downloads" else "Download All",
                                icon = if (allTracksDownloaded) AmuseicIcons.Downloaded else AmuseicIcons.Download,
                                active = allTracksDownloaded,
                                onClick = {
                                    if (allTracksDownloaded) {
                                        val allIds = page.tracks.flatMap { t ->
                                            listOfNotNull(
                                                t.id.takeIf { it.isNotBlank() },
                                                t.catalogId.takeIf { it.isNotBlank() },
                                            )
                                        }.distinct()
                                        onRemoveContainerDownloads(allIds)
                                    } else {
                                        onDownloadContainer(page.resourceKind, page.resourceId)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (page.editorialNotes.length > 90) {
                        TvTonalButton(
                            text = "Read Full Notes",
                            icon = AmuseicIcons.Info,
                            onClick = {
                                showMoreActionsDialog = false
                                onOpenBio(page.title, page.editorialNotes)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

private data class TvLibraryCategory(
    val key: String,
    val label: String,
    val route: String,
    val icon: ImageVector,
)

private val ALL_TV_LIBRARY_CATEGORIES = mapOf(
    "recently_added" to TvLibraryCategory("recently_added", "Recently Added", "/library", AmuseicIcons.LibraryFilled),
    "playlists" to TvLibraryCategory("playlists", "Playlists", "/library/all-playlists", AmuseicIcons.Playlists),
    "artists" to TvLibraryCategory("artists", "Artists", "/library/artist/all", AmuseicIcons.Artists),
    "albums" to TvLibraryCategory("albums", "Albums", "/library/albums", AmuseicIcons.Albums),
    "songs" to TvLibraryCategory("songs", "Songs", "/library/songs", AmuseicIcons.Songs),
    "made_for_you" to TvLibraryCategory("made_for_you", "Made for You", "/library/made-for-you", AmuseicIcons.MadeForYou),
    "downloaded" to TvLibraryCategory("downloaded", "Downloaded", "/library/downloaded", AmuseicIcons.Downloaded),
    "music_videos" to TvLibraryCategory("music_videos", "Music Videos", "/library/music-videos", AmuseicIcons.MusicVideos),
    "composers" to TvLibraryCategory("composers", "Composers", "/library/composers", AmuseicIcons.Composers),
    "genres" to TvLibraryCategory("genres", "Genres", "/library/genres", AmuseicIcons.Genres),
    "compilations" to TvLibraryCategory("compilations", "Compilations", "/library/compilations", AmuseicIcons.Compilations),
    "tv_and_movies" to TvLibraryCategory("tv_and_movies", "TV & Movies", "/library/tv-and-movies", AmuseicIcons.TvMovies),
)

private val TV_LIBRARY_ROUTE_TO_KEY = mapOf(
    "/library" to "recently_added",
    "/library/recently-added" to "recently_added",
    "/library/all-playlists" to "playlists",
    "/library/artist/all" to "artists",
    "/library/albums" to "albums",
    "/library/songs" to "songs",
    "/library/made-for-you" to "made_for_you",
    "/library/downloaded" to "downloaded",
    "/library/music-videos" to "music_videos",
    "/library/composers" to "composers",
    "/library/genres" to "genres",
    "/library/compilations" to "compilations",
    "/library/tv-and-movies" to "tv_and_movies",
)

private val DEFAULT_TV_LIBRARY_KEYS = listOf(
    "artists", "albums", "songs", "made_for_you", "downloaded", "music_videos",
)

@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvLibraryScreen(
    isAuthenticated: Boolean,
    authResolved: Boolean = true,
    pages: Map<String, RoutePageUi>,
    loadingRoutes: Set<String>,
    pins: List<PinUi>,
    playbackHistory: List<TrackUi>,
    downloadedTrackIds: Set<String>,
    settings: SettingsUi,
    syncStage: String,
    currentTrackId: String?,
    librarySongsHasMore: Boolean,
    librarySongsLoadingMore: Boolean,
    librarySongsSortKey: String,
    librarySongsSortAsc: Boolean,
    onSignInClick: () -> Unit,
    onPrefetchRoute: (String) -> Unit,
    onSync: () -> Unit,
    onPlayLibrarySongsShuffled: () -> Unit,
    onCycleSongsSort: () -> Unit,
    onCycleAlbumsSort: () -> Unit,
    onLoadMoreSongs: () -> Unit,
    onPlayAll: (List<TrackUi>) -> Unit,
    onPlayShuffled: (List<TrackUi>) -> Unit,
    onPinClick: (PinUi) -> Unit,
    onNavigate: (String) -> Unit,
    onOpenLockup: (LockupUi) -> Unit,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: (TrackUi) -> Unit,
) {
    val palette = LocalTvPalette.current
    if (!authResolved) {
        TvCenteredMessage(
            title = "Library",
            message = "Loading account…",
            isLoading = true,
        )
        return
    }
    if (!isAuthenticated) {
        TvCenteredMessage(
            title = "Library",
            message = "Sign in to Apple Music to access your library, playlists, and downloads.",
            actionLabel = "Sign In",
            onAction = onSignInClick,
        )
        return
    }

    val categories = remember(settings.libraryVisibleSections, settings.librarySectionOrder) {
        fun normalizeKey(raw: String): String = TV_LIBRARY_ROUTE_TO_KEY[raw.trim()] ?: raw.trim()
        val normalizedVisible = settings.libraryVisibleSections
            .map(::normalizeKey)
            .filter { it in ALL_TV_LIBRARY_CATEGORIES }
            .toSet()
        val visible = normalizedVisible.ifEmpty { DEFAULT_TV_LIBRARY_KEYS.toSet() }
        val normalizedOrder = settings.librarySectionOrder
            .map(::normalizeKey)
            .filter { it in ALL_TV_LIBRARY_CATEGORIES }
        val fullOrder = (normalizedOrder + ALL_TV_LIBRARY_CATEGORIES.keys).distinct()
        val built = mutableListOf<TvLibraryCategory>()
        ALL_TV_LIBRARY_CATEGORIES["recently_added"]?.let(built::add)
        ALL_TV_LIBRARY_CATEGORIES["playlists"]?.let(built::add)
        val extra = fullOrder.mapNotNull { key ->
            if (key != "recently_added" && key != "playlists" && key in visible) {
                ALL_TV_LIBRARY_CATEGORIES[key]
            } else {
                null
            }
        }
        if (extra.isNotEmpty()) {
            built.addAll(extra)
        } else {
            DEFAULT_TV_LIBRARY_KEYS.mapNotNull { ALL_TV_LIBRARY_CATEGORIES[it] }.forEach(built::add)
        }
        built.add(TvLibraryCategory("history", "Listening History", "__history__", AmuseicIcons.QueueOutlined))
        built.distinctBy { it.key }
    }

    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    val selectedCategory = categories[selectedIdx.coerceIn(0, categories.lastIndex)]
    val isHistory = selectedCategory.key == "history"
    val activePage = if (isHistory) null else pages[selectedCategory.route]
    val isLoading = !isHistory && loadingRoutes.contains(selectedCategory.route)

    LaunchedEffect(selectedCategory.route) {
        if (!isHistory) onPrefetchRoute(selectedCategory.route)
    }

    val rawItems = remember(activePage, pins, selectedCategory.key, settings.albumsSortKey, settings.albumsSortAsc) {
        val shelfItems = activePage?.shelves.orEmpty().flatMap { it.items }
        val sortedShelfItems = if (selectedCategory.key == "albums") {
            val sorted = when (settings.albumsSortKey) {
                "artist" -> shelfItems.sortedBy { it.subtitle.lowercase() }
                "date_added" -> shelfItems.sortedBy { it.dateAddedUnix }
                else -> shelfItems.sortedBy { it.title.lowercase() }
            }
            if (settings.albumsSortAsc) sorted else sorted.reversed()
        } else {
            shelfItems
        }
        if (selectedCategory.key == "recently_added" && pins.isNotEmpty()) {
            val pinLockups = pins.map { pin ->
                LockupUi(
                    id = pin.id,
                    kind = pin.kind,
                    title = pin.title,
                    subtitle = pin.subtitle,
                    artworkUrl = pin.artworkUrl,
                    routePath = pin.routePath,
                )
            }
            (pinLockups + sortedShelfItems).distinctBy { it.id.ifBlank { it.title } }
        } else {
            sortedShelfItems
        }
    }
    val tracks = if (isHistory) playbackHistory else activePage?.tracks.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(
                start = TvMetrics.ScreenHorizontalPadding,
                end = TvMetrics.ScreenHorizontalPadding,
                top = TvMetrics.ScreenVerticalPadding,
            ),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        Column(
            modifier = Modifier
                .width(TvMetrics.LeftPaneWidth)
                .fillMaxHeight()
                .focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.onSurface,
                )
                TvExpressiveIconButton(
                    icon = AmuseicIcons.Sync,
                    contentDescription = if (syncStage != "idle") "Syncing Library" else "Sync Library",
                    active = syncStage != "idle",
                    onClick = onSync,
                    size = 36.dp,
                    iconSize = 18.dp,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                itemsIndexed(
                    items = categories,
                    key = { _, cat -> cat.key },
                    contentType = { _, _ -> "category_row" },
                ) { idx, cat ->
                    val isSelected = selectedIdx == idx
                    Surface(
                        onClick = { selectedIdx = idx },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ClickableSurfaceDefaults.shape(
                            shape = if (isSelected) TvShapes.Pill else TvShapes.ListItem,
                            focusedShape = TvShapes.ButtonFocused,
                        ),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) palette.primaryContainer else Color.Transparent,
                            contentColor = if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant,
                            focusedContainerColor = palette.focusContainer,
                            focusedContentColor = palette.onFocusContainer,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = cat.icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedCategory.label,
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (selectedCategory.key == "songs") {
                        TvPrimaryButton(text = "Shuffle All", icon = AmuseicIcons.Shuffle, onClick = onPlayLibrarySongsShuffled)
                        val arrow = if (librarySongsSortAsc) "↑" else "↓"
                        TvTonalButton(
                            text = "Sort: ${librarySongsSortKey.replaceFirstChar { it.uppercase() }} $arrow",
                            icon = AmuseicIcons.Sort,
                            onClick = onCycleSongsSort,
                        )
                    } else if (selectedCategory.key == "albums") {
                        val arrow = if (settings.albumsSortAsc) "↑" else "↓"
                        TvTonalButton(
                            text = "Sort: ${settings.albumsSortKey.replaceFirstChar { it.uppercase() }} $arrow",
                            icon = AmuseicIcons.Sort,
                            onClick = onCycleAlbumsSort,
                        )
                    } else if (tracks.isNotEmpty() && rawItems.isEmpty()) {
                        TvPrimaryButton(text = "Play All", icon = AmuseicIcons.Play, onClick = { onPlayAll(tracks) })
                        TvTonalButton(text = "Shuffle", icon = AmuseicIcons.Shuffle, onClick = { onPlayShuffled(tracks) })
                    }
                }
            }

            AnimatedContent(
                targetState = selectedCategory.key,
                transitionSpec = {
                    if (settings.reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { 24 }) togetherWith
                            fadeOut(tween(140))
                    }
                },
                label = "tvLibraryCategoryTransition",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { _ ->
                when {
                    isLoading && activePage == null -> {
                        Box(Modifier.fillMaxSize().focusable(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveLoadingIndicator(
                                    color = palette.primary,
                                    modifier = Modifier.size(38.dp),
                                )
                                Text(
                                    text = "Loading ${selectedCategory.label}…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    tracks.isNotEmpty() && rawItems.isEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(
                                items = tracks,
                                key = { idx, t -> "lib_t_${selectedCategory.key}_${t.id}_$idx" },
                                contentType = { _, _ -> "track_row" },
                            ) { idx, track ->
                                TvTrackRow(
                                    track = track,
                                    index = idx + 1,
                                    isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                                    isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                                    onClick = { onPlayTrack(track, tracks) },
                                    onMoreClick = { onOpenTrackMenu(track) },
                                )
                            }
                            if (selectedCategory.key == "songs" && librarySongsHasMore) {
                                item(key = "load_more_songs", contentType = "load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TvTonalButton(
                                            text = if (librarySongsLoadingMore) "Loading more…" else "Load More Songs",
                                            onClick = onLoadMoreSongs,
                                            enabled = !librarySongsLoadingMore,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    rawItems.isNotEmpty() -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 140.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp, start = 4.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            items(
                                items = rawItems,
                                key = { "grid_${selectedCategory.route}_${it.id}_${it.title}" },
                                contentType = { "library_card" },
                            ) { item ->
                                val matchingPin = pins.firstOrNull { it.id == item.id }
                                TvExpressiveCard(
                                    item = item,
                                    fixedWidth = false,
                                    onClick = {
                                        when {
                                            matchingPin != null && matchingPin.routePath.isNotBlank() -> onPinClick(matchingPin)
                                            item.routePath.isNotBlank() || isMusicVideoKind(item.kind) -> onOpenLockup(item)
                                            else -> onNavigate(selectedCategory.route)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    else -> {
                        Box(Modifier.fillMaxSize().focusable(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No items in ${selectedCategory.label}.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
