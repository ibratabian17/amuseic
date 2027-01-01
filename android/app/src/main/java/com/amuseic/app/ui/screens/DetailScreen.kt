package com.amuseic.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.RoutePageUi
import com.amuseic.app.bridge.ShelfUi
import com.amuseic.app.bridge.SocialProfileEditorUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveSwitch
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveMorphIconButton
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.ImageCropDialog
import com.amuseic.app.ui.components.PLAYLIST_COVER_SLIDES
import com.amuseic.app.ui.components.PlaylistCoverPresetArtwork
import com.amuseic.app.ui.components.ShelfSection
import com.amuseic.app.ui.components.derivePlaylistCoverPalette
import com.amuseic.app.ui.theme.AmuseicColorMath
import com.amuseic.app.ui.theme.LocalAmuseicColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    route: String,
    page: RoutePageUi?,
    loading: Boolean,
    error: String?,
    currentTrackId: String?,
    ambientPageTint: Boolean = true,
    animatedArt: Boolean = true,
    reducedMotion: Boolean = false,
    isPinned: Boolean = false,
    downloadedTrackIds: Set<String> = emptySet(),
    selectedTrackIds: Set<String> = emptySet(),
    showDetailMenu: Boolean = false,
    showEditPlaylistDialog: Boolean = false,
    showEditProfileSheet: Boolean = false,
    profileEditor: SocialProfileEditorUi? = null,
    profileEditorLoading: Boolean = false,
    profileEditorSaving: Boolean = false,
    profileEditorError: String = "",
    onRetry: () -> Unit,
    onCollapseFractionChange: (Float) -> Unit,
    onDismissDetailMenu: () -> Unit = {},
    onOpenAppMore: () -> Unit = {},
    onOpenEditPlaylist: () -> Unit = {},
    onDismissEditPlaylist: () -> Unit = {},
    onOpenEditProfile: () -> Unit = {},
    onDismissEditProfile: () -> Unit = {},
    onSaveProfile: (
        name: String,
        handle: String,
        isPrivate: Boolean,
        hideListeningTo: Boolean,
        sharedPlaylistIds: List<String>,
        avatarMode: String,
        avatarUri: Uri?,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onPlayAll: (List<TrackUi>) -> Unit,
    onPlayShuffled: (List<TrackUi>) -> Unit,
    onPlayContainer: (kind: String, id: String, shuffled: Boolean) -> Unit = { _, _, _ -> },
    onArtistClick: (String) -> Unit,
    onItemClick: (LockupUi) -> Unit,
    onSeeAllClick: (String) -> Unit,
    onTrackClick: (TrackUi, List<TrackUi>) -> Unit,
    onTrackMoreClick: (TrackUi) -> Unit,
    onToggleFavorite: (kind: String, id: String, currentlyFavorited: Boolean) -> Unit,
    onAddToLibrary: (kind: String, id: String) -> Unit,
    onRemoveFromLibrary: (kind: String, id: String) -> Unit,
    onTogglePin: (id: String) -> Unit = {},
    onToggleTrackSelection: (trackId: String) -> Unit = {},
    onClearTrackSelection: () -> Unit = {},
    onPlayNextBatch: (List<TrackUi>) -> Unit = {},
    onPlayLaterBatch: (List<TrackUi>) -> Unit = {},
    onDownloadAll: (List<TrackUi>) -> Unit,
    onRemoveDownloads: (List<String>) -> Unit = {},
    onUpdatePlaylist: (playlistId: String, name: String, description: String, isPublic: Boolean) -> Unit = { _, _, _, _ -> },
    onUploadPlaylistArtwork: (playlistId: String, playlistName: String, imageUri: Uri) -> Unit = { _, _, _ -> },
    onSetPlaylistCoverRecipe: (playlistId: String, playlistName: String, recipeId: Int, paletteJson: String) -> Unit = { _, _, _, _ -> },
    onDeletePlaylist: (playlistId: String) -> Unit = {},
    onRemoveFromPlaylist: (playlistId: String, trackIds: List<String>) -> Unit = { _, _ -> },
    onRefreshSuggestions: (playlistId: String, existingTracks: List<TrackUi>) -> Unit = { _, _ -> },
    onAddSuggestedTrack: (playlistId: String, track: TrackUi) -> Unit = { _, _ -> },
    onFollowProfile: (String) -> Unit = {},
    onUnfollowProfile: (String) -> Unit = {},
    onShare: (title: String, url: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val cleanRoute = route.substringBefore("?")
    val isArtistRoute = cleanRoute.startsWith("/artist/") || cleanRoute.startsWith("/library/artist/")
    val isAlbumRoute = cleanRoute.startsWith("/album/") ||
        cleanRoute.startsWith("/library/album/") ||
        cleanRoute.startsWith("/library/albums/") ||
        cleanRoute.startsWith("/library/downloaded/album/")
    val isPlaylistRoute = cleanRoute.startsWith("/playlist/") || cleanRoute.startsWith("/library/playlist/")
    val isStationRoute = (cleanRoute.startsWith("/radio/") && cleanRoute != "/radio") ||
        cleanRoute.startsWith("/station/") ||
        cleanRoute.startsWith("/stations/") ||
        cleanRoute.startsWith("/radio-episode/") ||
        cleanRoute.startsWith("/personal-station/") ||
        cleanRoute.startsWith("/genre-stations/")
    val isCreditsRoute = cleanRoute.startsWith("/credits/")
    val isConcertRoute = cleanRoute.startsWith("/concert/")
    val isProfileRoute = cleanRoute.startsWith("/profile/")
    val isLibraryItemRoute = cleanRoute.startsWith("/library/")

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density).toFloat()
    val topBarBottomPx = statusBarPx + with(density) { 64.dp.toPx() }
    val fadeBandPx = with(density) { 32.dp.toPx() }
    var heroTitleBottomPx by remember(route) { mutableFloatStateOf(Float.POSITIVE_INFINITY) }

    val collapseFraction by remember(listState, topBarBottomPx, fadeBandPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else if (!heroTitleBottomPx.isFinite()) {
                0f
            } else {
                // Only reveal the top bar & its title once the hero title tucks under the top bar.
                ((topBarBottomPx - heroTitleBottomPx) / fadeBandPx).coerceIn(0f, 1f)
            }
        }
    }
    LaunchedEffect(collapseFraction) {
        onCollapseFractionChange(collapseFraction)
    }

    if (loading && page == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.pageBg),
            contentAlignment = Alignment.Center,
        ) {
            ExpressiveLoadingIndicator(
                modifier = Modifier.size(48.dp),
                contained = true,
            )
        }
        return
    }

    if (error != null && page == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.pageBg)
                .statusBarsPadding()
                .padding(top = 64.dp),
        ) {
            ErrorState(message = error, onRetry = onRetry)
        }
        return
    }

    val data = page ?: return

    val adaptedBg = remember(data.bgColor, data.keyColor, colors.isDark, ambientPageTint, isCreditsRoute) {
        if (!ambientPageTint || isCreditsRoute) {
            null
        } else {
            val raw = data.bgColor.ifBlank { data.keyColor }
            AmuseicColorMath.adaptedPageBg(raw, colors.isDark)
        }
    }
    val hasAmbient = adaptedBg != null
    val effectiveDark = remember(adaptedBg, colors.isDark) {
        if (adaptedBg != null) AmuseicColorMath.adaptedIsDark(adaptedBg) else colors.isDark
    }
    val pageBackground = adaptedBg ?: colors.pageBg
    val ambientOverride: Boolean? = if (hasAmbient) effectiveDark else null

    val primaryText = when (ambientOverride) {
        true -> Color(0xFFFFFFFF)
        false -> Color(0xFF000000)
        null -> colors.systemPrimary
    }
    val secondaryText = when (ambientOverride) {
        true -> Color(0xB8EBEBF5)
        false -> Color(0xA63C3C43)
        null -> colors.systemSecondary
    }
    val controlFill = when (ambientOverride) {
        true -> lerp(pageBackground, Color.White, 0.14f)
        false -> lerp(pageBackground, Color.Black, 0.08f)
        null -> colorScheme.surfaceContainerHigh
    }
    val cardFill = when (ambientOverride) {
        true -> lerp(pageBackground, Color.White, 0.10f)
        false -> lerp(pageBackground, Color.Black, 0.06f)
        null -> colorScheme.surfaceContainer
    }

    var showBioSheet by remember(route) { mutableStateOf(false) }
    var showDeletePlaylistConfirm by remember(route) { mutableStateOf(false) }
    var selectionMode by remember(route) { mutableStateOf(false) }
    var playlistQuery by rememberSaveable(route) { mutableStateOf("") }
    var playlistSort by rememberSaveable(route) { mutableStateOf("default") }

    LaunchedEffect(selectedTrackIds.size) {
        if (selectedTrackIds.isNotEmpty()) selectionMode = true
    }

    val isEditablePlaylist = isPlaylistRoute && data.canEdit && data.resourceId.isNotBlank()
    val allTracksDownloaded = remember(data.tracks, downloadedTrackIds) {
        data.tracks.isNotEmpty() && data.tracks.all { t ->
            (t.id.isNotBlank() && t.id in downloadedTrackIds) ||
                (t.catalogId.isNotBlank() && t.catalogId in downloadedTrackIds)
        }
    }

    val displayedTracks = remember(data.tracks, playlistQuery, playlistSort, isPlaylistRoute) {
        val base = data.tracks
        val filtered = if (isPlaylistRoute && playlistQuery.isNotBlank()) {
            val q = playlistQuery.trim().lowercase()
            base.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        } else {
            base
        }
        when (playlistSort) {
            "title" -> filtered.sortedBy { it.title.lowercase() }
            "artist" -> filtered.sortedBy { it.artist.lowercase() }
            else -> filtered
        }
    }

    val metaParts = buildList {
        if (data.genre.isNotBlank()) add(data.genre)
        val year = data.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
        if (year != null) add(year)
    }
    val dolbyAtmosLabel = amuseicString(R.string.amuseic_settings_audio_dolbyatmos)
    val traitBadges = remember(data.audioTraits, dolbyAtmosLabel) {
        data.audioTraits.mapNotNull { trait ->
            when (trait.lowercase()) {
                "lossless" -> R.drawable.ic_badges_lossless to "Lossless"
                "hi-res-lossless" -> R.drawable.ic_badges_lossless to "Hi-Res Lossless"
                "atmos", "spatial" -> R.drawable.ic_badges_dolby_atmos to dolbyAtmosLabel
                else -> null
            }
        }.distinct()
    }

    val useTallHero = !isCreditsRoute && !isProfileRoute && !isConcertRoute &&
        (data.heroArtworkUrl.isNotBlank() || (animatedArt && !reducedMotion && data.videoUrlMobile.isNotBlank()))
    val effKind = data.resourceKind.ifBlank {
        when {
            isAlbumRoute -> "albums"
            isArtistRoute -> "artists"
            isStationRoute -> "stations"
            else -> "playlists"
        }
    }
    val canPlayCollection = data.tracks.isNotEmpty() ||
        ((isArtistRoute || isStationRoute) && data.resourceId.isNotBlank())
    val showPlaylistSearch = isPlaylistRoute && data.tracks.isNotEmpty()
    val suggestedShelf = remember(data.shelves) {
        data.shelves.firstOrNull { it.kind == "suggested_songs" }
    }
    val regularShelves = remember(data.shelves) {
        data.shelves.filterNot { it.kind == "suggested_songs" }
    }
    val orderedShelves = remember(regularShelves, isArtistRoute) {
        if (!isArtistRoute) {
            regularShelves
        } else {
            val latest = regularShelves.firstOrNull { it.kind == "latest_release" }
            val topSongs = regularShelves.firstOrNull { it.kind == "song_grid" }
            buildList {
                if (latest != null) add(latest)
                if (topSongs != null && topSongs.id != latest?.id) add(topSongs)
                regularShelves.forEach { shelf ->
                    if (shelf.id != latest?.id && shelf.id != topSongs?.id) add(shelf)
                }
            }
        }
    }
    val creditSections = remember(data.editorialNotes, isCreditsRoute) {
        if (!isCreditsRoute || data.editorialNotes.isBlank()) {
            emptyList()
        } else {
            data.editorialNotes
                .split(Regex("\\n\\s*\\n"))
                .mapNotNull { block ->
                    val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    when {
                        lines.isEmpty() -> null
                        lines.size == 1 -> "" to lines
                        else -> lines.first() to lines.drop(1)
                    }
                }
        }
    }

    fun cyclePlaylistSort() {
        playlistSort = when (playlistSort) {
            "default" -> "title"
            "title" -> "artist"
            else -> "default"
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(pageBackground),
        contentPadding = PaddingValues(bottom = 172.dp),
    ) {
        item(key = "hero") {
            when {
                isCreditsRoute -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 60.dp, bottom = 18.dp, start = 16.dp, end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = cardFill,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AsyncImage(
                                    model = data.artworkUrl,
                                    contentDescription = data.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.playerMissingArtworkBg),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = amuseicString(R.string.ase_web_music_contextualmenu_viewcredits).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent,
                                    )
                                    Text(
                                        text = data.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.onGloballyPositioned { coords ->
                                            heroTitleBottomPx = coords.positionInRoot().y + coords.size.height
                                        },
                                    )
                                    if (data.subtitle.isNotBlank()) {
                                        Text(
                                            text = data.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = if (data.artistId.isNotBlank()) {
                                                Modifier.clickable { onArtistClick("/artist/${data.artistId}") }
                                            } else {
                                                Modifier
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (traitBadges.isNotEmpty()) {
                            AudioTraitBadgeRow(traitBadges = traitBadges, tint = secondaryText)
                        }
                    }
                }

                useTallHero -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipToBounds(),
                    ) {
                        AsyncImage(
                            model = data.heroArtworkUrl.ifBlank { data.artworkUrl },
                            contentDescription = data.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(if (isArtistRoute) 1.0f else 0.90f)
                                .background(colors.playerMissingArtworkBg),
                        )
                        val heroVideoUrl = data.videoUrlMobile.ifBlank { data.videoUrl }
                        if (animatedArt && !reducedMotion && heroVideoUrl.isNotBlank()) {
                            AnimatedArtworkVideo(
                                videoUrl = heroVideoUrl,
                                isPlaying = true,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Black.copy(alpha = 0.28f),
                                        0.35f to Color.Transparent,
                                        0.70f to pageBackground.copy(alpha = 0.72f),
                                        1.0f to pageBackground,
                                    ),
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = data.title,
                                fontSize = 26.sp,
                                lineHeight = 31.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryText,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    heroTitleBottomPx = coords.positionInRoot().y + coords.size.height
                                },
                            )
                            if (data.subtitle.isNotBlank()) {
                                Text(
                                    text = data.subtitle,
                                    fontSize = 18.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasAmbient && effectiveDark) Color.White.copy(alpha = 0.90f) else colors.accent,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (data.artistId.isNotBlank()) {
                                        Modifier.clickable { onArtistClick("/artist/${data.artistId}") }
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                            if (metaParts.isNotEmpty() || traitBadges.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                HeroMetaRow(
                                    metaParts = metaParts,
                                    traitBadges = traitBadges,
                                    tint = secondaryText,
                                )
                            }
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 60.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (showPlaylistSearch) {
                            PlaylistSearchBar(
                                query = playlistQuery,
                                onQueryChange = { playlistQuery = it },
                                sortMode = playlistSort,
                                onCycleSort = ::cyclePlaylistSort,
                                controlFill = controlFill,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                accentColor = colors.accent,
                                modifier = Modifier.padding(bottom = 18.dp),
                            )
                        }

                        val artUrl = data.artworkUrl.ifBlank { data.heroArtworkUrl }
                        when {
                            isArtistRoute || isProfileRoute || isConcertRoute -> AsyncImage(
                                model = artUrl,
                                contentDescription = data.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (isProfileRoute) 144.dp else if (isConcertRoute) 196.dp else 212.dp)
                                    .shadow(20.dp, CircleShape)
                                    .clip(CircleShape)
                                    .background(colors.playerMissingArtworkBg),
                            )
                            else -> {
                                val artShape = RoundedCornerShape(24.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 52.dp)
                                        .aspectRatio(1f)
                                        .shadow(
                                            elevation = 22.dp,
                                            shape = artShape,
                                            ambientColor = Color.Black.copy(alpha = 0.35f),
                                            spotColor = Color.Black.copy(alpha = 0.35f),
                                        )
                                        .clip(artShape)
                                        .background(colors.playerMissingArtworkBg),
                                ) {
                                    AsyncImage(
                                        model = artUrl,
                                        contentDescription = data.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    val squareVideoUrl = data.videoUrl.ifBlank { data.videoUrlMobile }
                                    if (animatedArt && !reducedMotion && squareVideoUrl.isNotBlank()) {
                                        AnimatedArtworkVideo(
                                            videoUrl = squareVideoUrl,
                                            isPlaying = true,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.onGloballyPositioned { coords ->
                                heroTitleBottomPx = coords.positionInRoot().y + coords.size.height
                            },
                        ) {
                            Text(
                                text = data.title,
                                fontSize = 25.sp,
                                lineHeight = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryText,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isProfileRoute && data.isVerifiedProfile) {
                                Icon(
                                    imageVector = AmuseicIcons.CheckCircle,
                                    contentDescription = "Verified",
                                    tint = colors.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (data.subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = data.subtitle,
                                fontSize = 18.sp,
                                lineHeight = 23.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasAmbient && effectiveDark) Color.White.copy(alpha = 0.90f) else colors.accent,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = if (data.artistId.isNotBlank()) {
                                    Modifier.clickable { onArtistClick("/artist/${data.artistId}") }
                                } else {
                                    Modifier
                                },
                            )
                        }

                        if (metaParts.isNotEmpty() || traitBadges.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            HeroMetaRow(
                                metaParts = metaParts,
                                traitBadges = traitBadges,
                                tint = secondaryText,
                            )
                        }
                    }
                }
            }

            if (!isCreditsRoute) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val playBg = when {
                        hasAmbient && effectiveDark -> Color.White
                        hasAmbient && !effectiveDark -> Color(0xFF141416)
                        else -> colorScheme.primary
                    }
                    val playFg = when {
                        hasAmbient && effectiveDark -> Color(0xFF0E0E10)
                        hasAmbient && !effectiveDark -> Color.White
                        else -> colorScheme.onPrimary
                    }

                    if (isStationRoute && data.tracks.isEmpty() && data.resourceId.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveActionPill(
                                label = amuseicString(R.string.ase_web_music_play),
                                icon = AmuseicIcons.Play,
                                onClick = { onPlayContainer("stations", data.resourceId, false) },
                                containerColor = playBg,
                                contentColor = playFg,
                                height = 52.dp,
                                modifier = Modifier.weight(1f),
                            )
                            ExpressiveMorphIconButton(
                                icon = if (data.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                contentDescription = if (data.isFavorited) "Undo Favorite" else "Favorite",
                                onClick = { onToggleFavorite(effKind, data.resourceId, data.isFavorited) },
                                active = data.isFavorited,
                                size = 52.dp,
                                iconSize = 21.dp,
                                containerColor = controlFill,
                                activeContainerColor = colors.favoriteColor.copy(alpha = 0.22f),
                                contentColor = primaryText,
                                activeContentColor = colors.favoriteColor,
                            )
                        }
                    } else if (isArtistRoute && canPlayCollection) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (data.editorialNotes.isNotBlank()) {
                                ExpressiveMorphIconButton(
                                    icon = AmuseicIcons.Info,
                                    contentDescription = "About Artist",
                                    onClick = { showBioSheet = true },
                                    size = 52.dp,
                                    iconSize = 21.dp,
                                    containerColor = controlFill,
                                    contentColor = primaryText,
                                )
                            }
                            ExpressiveActionPill(
                                label = amuseicString(R.string.ase_web_music_play),
                                icon = AmuseicIcons.Play,
                                onClick = {
                                    if (data.tracks.isNotEmpty()) {
                                        onPlayAll(data.tracks)
                                    } else {
                                        onPlayContainer(effKind, data.resourceId, false)
                                    }
                                },
                                containerColor = playBg,
                                contentColor = playFg,
                                height = 52.dp,
                                modifier = Modifier.weight(1f),
                            )
                            if (data.resourceId.isNotBlank()) {
                                ExpressiveMorphIconButton(
                                    icon = if (data.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                    contentDescription = if (data.isFavorited) "Undo Favorite" else "Favorite",
                                    onClick = { onToggleFavorite(effKind, data.resourceId, data.isFavorited) },
                                    active = data.isFavorited,
                                    size = 52.dp,
                                    iconSize = 21.dp,
                                    containerColor = controlFill,
                                    activeContainerColor = colors.favoriteColor.copy(alpha = 0.22f),
                                    contentColor = primaryText,
                                    activeContentColor = colors.favoriteColor,
                                )
                            }
                        }
                    } else if (canPlayCollection) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveActionPill(
                                label = amuseicString(R.string.ase_web_music_play),
                                icon = AmuseicIcons.Play,
                                onClick = {
                                    if (data.tracks.isNotEmpty()) {
                                        onPlayAll(data.tracks)
                                    } else {
                                        onPlayContainer(effKind, data.resourceId, false)
                                    }
                                },
                                containerColor = playBg,
                                contentColor = playFg,
                                height = 52.dp,
                                modifier = Modifier.weight(1f),
                            )

                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            FilledTonalButton(
                                onClick = {
                                    if (data.tracks.isNotEmpty()) {
                                        onPlayShuffled(data.tracks)
                                    } else {
                                        onPlayContainer(effKind, data.resourceId, true)
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colorScheme.secondaryContainer,
                                    contentColor = colorScheme.onSecondaryContainer,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                            ) {
                                Icon(
                                    imageVector = AmuseicIcons.Shuffle,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = amuseicString(R.string.ase_web_music_shuffle),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            when {
                                !data.inLibrary && data.resourceId.isNotBlank() && !isArtistRoute && !isStationRoute -> {
                                    ExpressiveMorphIconButton(
                                        icon = AmuseicIcons.Add,
                                        contentDescription = "Add to Library",
                                        onClick = { onAddToLibrary(effKind, data.resourceId) },
                                        size = 52.dp,
                                        iconSize = 21.dp,
                                        containerColor = controlFill,
                                        contentColor = primaryText,
                                    )
                                }
                                allTracksDownloaded -> {
                                    ExpressiveMorphIconButton(
                                        icon = AmuseicIcons.Downloaded,
                                        contentDescription = "Downloaded",
                                        onClick = { onRemoveDownloads(data.tracks.map { it.id }) },
                                        active = true,
                                        size = 52.dp,
                                        iconSize = 21.dp,
                                        containerColor = controlFill,
                                        activeContainerColor = colorScheme.primaryContainer,
                                        activeContentColor = colorScheme.onPrimaryContainer,
                                    )
                                }
                                data.tracks.isNotEmpty() -> {
                                    ExpressiveMorphIconButton(
                                        icon = AmuseicIcons.Download,
                                        contentDescription = "Download",
                                        onClick = { onDownloadAll(data.tracks) },
                                        size = 52.dp,
                                        iconSize = 21.dp,
                                        containerColor = controlFill,
                                        contentColor = primaryText,
                                    )
                                }
                                data.resourceId.isNotBlank() -> {
                                    ExpressiveMorphIconButton(
                                        icon = if (data.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                                        contentDescription = if (data.isFavorited) "Undo Favorite" else "Favorite",
                                        onClick = { onToggleFavorite(effKind, data.resourceId, data.isFavorited) },
                                        active = data.isFavorited,
                                        size = 52.dp,
                                        iconSize = 21.dp,
                                        containerColor = controlFill,
                                        activeContainerColor = colors.favoriteColor.copy(alpha = 0.22f),
                                        contentColor = primaryText,
                                        activeContentColor = colors.favoriteColor,
                                    )
                                }
                            }
                        }
                    }

                    if (isProfileRoute && data.isOwnProfile) {
                        ExpressiveActionPill(
                            label = "Edit Profile",
                            onClick = onOpenEditProfile,
                            containerColor = controlFill,
                            contentColor = primaryText,
                            height = 46.dp,
                            modifier = Modifier.width(168.dp),
                        )
                    } else if (isProfileRoute && !data.isOwnProfile && data.resourceId.isNotBlank()) {
                        val isFollowing = data.followState.equals("following", ignoreCase = true)
                        ExpressiveActionPill(
                            label = if (isFollowing) "Following" else "Follow",
                            onClick = {
                                if (isFollowing) {
                                    onUnfollowProfile(data.resourceId)
                                } else {
                                    onFollowProfile(data.resourceId)
                                }
                            },
                            containerColor = if (isFollowing) controlFill else colorScheme.primary,
                            contentColor = if (isFollowing) primaryText else colorScheme.onPrimary,
                            height = 46.dp,
                            modifier = Modifier.width(168.dp),
                        )
                    }

                    if (isConcertRoute || data.concertVenueName.isNotBlank()) {
                        if (data.concertTicketUrl.isNotBlank()) {
                            ExpressiveActionPill(
                                label = "Get Tickets",
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(data.concertTicketUrl)),
                                        )
                                    }
                                },
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary,
                                height = 48.dp,
                                modifier = Modifier.width(190.dp),
                            )
                        }
                        if (data.concertStartIso.isNotBlank() || data.concertVenueName.isNotBlank() || data.concertVenueAddress.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = cardFill,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (data.concertStartIso.isNotBlank()) {
                                        Text(
                                            text = data.concertStartIso.replace("T", " · ").take(19),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.accent,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (data.concertVenueName.isNotBlank()) {
                                        Text(
                                            text = data.concertVenueName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryText,
                                        )
                                    }
                                    if (data.concertVenueAddress.isNotBlank()) {
                                        Text(
                                            text = data.concertVenueAddress,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = secondaryText,
                                        )
                                    }
                                }
                            }
                        }
                        if (data.concertTicketProvider.isNotBlank()) {
                            Text(
                                text = "Tickets via ${data.concertTicketProvider}",
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryText,
                            )
                        }
                    }

                    if (data.editorialNotes.isNotBlank()) {
                        Surface(
                            onClick = { showBioSheet = true },
                            shape = RoundedCornerShape(18.dp),
                            color = cardFill,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = data.editorialNotes,
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                color = secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }

        if (isCreditsRoute && creditSections.isNotEmpty()) {
            item(key = "credits_sections") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalGutter, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    creditSections.forEachIndexed { idx, (sectionLabel, values) ->
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = creditSections.size,
                            containerColor = cardFill,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (sectionLabel.isNotBlank()) {
                                    Text(
                                        text = sectionLabel.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent,
                                    )
                                }
                                values.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = primaryText,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showPlaylistSearch && useTallHero) {
            item(key = "playlist_search_hero") {
                PlaylistSearchBar(
                    query = playlistQuery,
                    onQueryChange = { playlistQuery = it },
                    sortMode = playlistSort,
                    onCycleSort = ::cyclePlaylistSort,
                    controlFill = controlFill,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    accentColor = colors.accent,
                    modifier = Modifier
                        .padding(horizontal = HorizontalGutter)
                        .padding(top = 6.dp, bottom = 10.dp),
                )
            }
        }

        if (displayedTracks.isNotEmpty()) {
            val multiDisc = isAlbumRoute && displayedTracks.map { it.discNumber }.filter { it > 0 }.distinct().size > 1
            item(key = "tracks") {
                if (selectionMode) {
                    val selectedTracks = displayedTracks.filter { selectedTrackIds.contains(it.id) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HorizontalGutter, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                        HorizontalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                        ) {
                            Text(
                                text = "${selectedTracks.size} selected",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            TextButton(
                                enabled = selectedTracks.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                onClick = {
                                    onPlayNextBatch(selectedTracks)
                                    selectionMode = false
                                    onClearTrackSelection()
                                },
                            ) { Text("Next") }
                            TextButton(
                                enabled = selectedTracks.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                onClick = {
                                    onPlayLaterBatch(selectedTracks)
                                    selectionMode = false
                                    onClearTrackSelection()
                                },
                            ) { Text("Later") }
                            if (isEditablePlaylist) {
                                TextButton(
                                    enabled = selectedTracks.isNotEmpty(),
                                    shapes = ButtonDefaults.shapes(),
                                    onClick = {
                                        onRemoveFromPlaylist(data.resourceId, selectedTracks.map { it.id })
                                        selectionMode = false
                                        onClearTrackSelection()
                                    },
                                ) {
                                    Text("Remove", color = colors.destructiveColor)
                                }
                            } else {
                                TextButton(
                                    enabled = selectedTracks.isNotEmpty(),
                                    shapes = ButtonDefaults.shapes(),
                                    onClick = {
                                        onDownloadAll(selectedTracks)
                                        selectionMode = false
                                        onClearTrackSelection()
                                    },
                                ) { Text("Save") }
                            }
                            TextButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = {
                                    selectionMode = false
                                    onClearTrackSelection()
                                },
                            ) { Text("Done") }
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(horizontal = HorizontalGutter),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    displayedTracks.forEachIndexed { idx, track ->
                        val prevDisc = if (idx > 0) displayedTracks[idx - 1].discNumber else -1
                        if (multiDisc && track.discNumber > 0 && track.discNumber != prevDisc) {
                            Text(
                                text = "Disc ${track.discNumber}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.accent,
                                modifier = Modifier.padding(top = if (idx == 0) 8.dp else 18.dp, bottom = 6.dp),
                            )
                        }
                        val isSelected = selectedTrackIds.contains(track.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectionMode) {
                                Icon(
                                    imageVector = if (isSelected) AmuseicIcons.CheckCircle else AmuseicIcons.Add,
                                    contentDescription = null,
                                    tint = if (isSelected) colors.accent else secondaryText,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(22.dp)
                                        .clickable { onToggleTrackSelection(track.id) },
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                TrackRow(
                                    track = track,
                                    isCurrent = track.id == currentTrackId,
                                    showTrackNumber = isAlbumRoute,
                                    showDuration = false,
                                    ambientIsDark = ambientOverride,
                                    onClick = {
                                        if (selectionMode) {
                                            onToggleTrackSelection(track.id)
                                        } else {
                                            onTrackClick(track, displayedTracks)
                                        }
                                    },
                                    onMoreClick = { onTrackMoreClick(track) },
                                )
                            }
                        }
                    }

                    if (isLibraryItemRoute && data.catalogId.isNotBlank() && (isAlbumRoute || isPlaylistRoute)) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val catalogRoute = if (isAlbumRoute) {
                            "/album/${data.catalogId}"
                        } else {
                            "/playlist/${data.catalogId}"
                        }
                        Surface(
                            onClick = { onSeeAllClick(catalogRoute) },
                            shape = RoundedCornerShape(20.dp),
                            color = cardFill,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (isAlbumRoute) "Show Complete Album" else "Show in Apple Music",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasAmbient && effectiveDark) Color.White else colors.accent,
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = controlFill,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AmuseicIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = primaryText,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val totalMin = (data.tracks.sumOf { it.durationMs } / 60_000L).coerceAtLeast(0L)
                    if (data.tracks.isNotEmpty() || data.copyright.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            if (isAlbumRoute && data.releaseDate.isNotBlank()) {
                                Text(
                                    text = data.releaseDate,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryText,
                                )
                            }
                            if (data.tracks.isNotEmpty()) {
                                val summaryText = buildString {
                                    append(if (data.tracks.size == 1) "1 song" else "${data.tracks.size} songs")
                                    if (totalMin > 0L) {
                                        append(", ")
                                        if (totalMin >= 60L) {
                                            val hrs = totalMin / 60L
                                            val rem = totalMin % 60L
                                            append("${hrs} hr ${rem} min")
                                        } else {
                                            append("$totalMin minutes")
                                        }
                                    }
                                }
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryText,
                                )
                            }
                            if (data.copyright.isNotBlank()) {
                                Text(
                                    text = data.copyright,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryText.copy(alpha = 0.78f),
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        if (suggestedShelf != null && suggestedShelf.tracks.isNotEmpty() && isEditablePlaylist) {
            item(key = "suggested_songs") {
                SuggestedSongsCard(
                    shelf = suggestedShelf,
                    cardFill = cardFill,
                    controlFill = controlFill,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    accentColor = colors.accent,
                    onRefresh = { onRefreshSuggestions(data.resourceId, data.tracks) },
                    onAddTrack = { track -> onAddSuggestedTrack(data.resourceId, track) },
                    onPlayTrack = { track -> onTrackClick(track, suggestedShelf.tracks) },
                    modifier = Modifier
                        .padding(horizontal = HorizontalGutter)
                        .padding(bottom = 26.dp),
                )
            }
        }

        items(orderedShelves, key = { it.id }) { shelf ->
            Box(modifier = Modifier.padding(bottom = 26.dp)) {
                ShelfSection(
                    shelf = shelf,
                    currentTrackId = currentTrackId,
                    onItemClick = onItemClick,
                    onSeeAllClick = onSeeAllClick,
                    onTrackClick = onTrackClick,
                    onTrackMoreClick = onTrackMoreClick,
                    ambientIsDark = ambientOverride,
                    onPlayStation = { item ->
                        if (item.id.isNotBlank()) onPlayContainer("stations", item.id, false)
                    },
                    animatedArt = animatedArt,
                    reducedMotion = reducedMotion,
                )
            }
        }

        if (isLibraryItemRoute && isArtistRoute && data.catalogId.isNotBlank()) {
            item(key = "show_complete_artist") {
                Surface(
                    onClick = { onSeeAllClick("/artist/${data.catalogId}") },
                    shape = RoundedCornerShape(20.dp),
                    color = cardFill,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HorizontalGutter, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Show Complete Artist",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (hasAmbient && effectiveDark) Color.White else colors.accent,
                        )
                        Surface(
                            shape = CircleShape,
                            color = controlFill,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AmuseicIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (displayedTracks.isEmpty() && data.copyright.isNotBlank()) {
            item(key = "copyright") {
                Text(
                    text = data.copyright,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryText.copy(alpha = 0.78f),
                    modifier = Modifier.padding(horizontal = HorizontalGutter, vertical = 8.dp),
                )
            }
        }
    }

    if (showDetailMenu) {
        DetailActionSheet(
            page = data,
            isPlaylistRoute = isPlaylistRoute,
            isAlbumRoute = isAlbumRoute,
            isLibraryItemRoute = isLibraryItemRoute,
            isEditablePlaylist = isEditablePlaylist,
            isOwnProfile = isProfileRoute && data.isOwnProfile,
            isPinned = isPinned,
            allTracksDownloaded = allTracksDownloaded,
            selectionMode = selectionMode,
            playlistSort = playlistSort,
            onDismiss = onDismissDetailMenu,
            onToggleFavorite = { onToggleFavorite(effKind, data.resourceId, data.isFavorited) },
            onAddToLibrary = { onAddToLibrary(effKind, data.resourceId) },
            onRemoveFromLibrary = { onRemoveFromLibrary(effKind, data.resourceId) },
            onTogglePin = { onTogglePin(data.resourceId) },
            onDownloadAll = { onDownloadAll(data.tracks) },
            onRemoveDownloads = { onRemoveDownloads(data.tracks.map { it.id }) },
            onEditPlaylist = onOpenEditPlaylist,
            onEditProfile = onOpenEditProfile,
            onRequestDeletePlaylist = { showDeletePlaylistConfirm = true },
            onToggleSelectionMode = {
                if (selectionMode) {
                    selectionMode = false
                    onClearTrackSelection()
                } else {
                    selectionMode = true
                }
            },
            onCyclePlaylistSort = ::cyclePlaylistSort,
            onShare = data.shareUrl.takeIf { it.isNotBlank() }?.let { url ->
                { onShare(data.title, url) }
            },
            onShowInCatalog = if (isLibraryItemRoute && data.catalogId.isNotBlank() && (isAlbumRoute || isPlaylistRoute)) {
                {
                    val catalogRoute = if (isAlbumRoute) "/album/${data.catalogId}" else "/playlist/${data.catalogId}"
                    onSeeAllClick(catalogRoute)
                }
            } else {
                null
            },
            onOpenAppMore = onOpenAppMore,
        )
    }

    if (showEditPlaylistDialog && isEditablePlaylist) {
        EditPlaylistDialog(
            initialName = data.title,
            initialDescription = data.editorialNotes,
            initialIsPublic = data.isPublic,
            initialArtworkUrl = data.artworkUrl,
            initialBgColor = data.bgColor,
            initialKeyColor = data.keyColor,
            onDismiss = onDismissEditPlaylist,
            onSave = { name, desc, isPublic, pickedArtworkUri, selectedPresetId, selectedPaletteJson ->
                onUpdatePlaylist(data.resourceId, name, desc, isPublic)
                if (selectedPresetId != null && selectedPresetId > 0 && selectedPaletteJson != null) {
                    onSetPlaylistCoverRecipe(data.resourceId, name.trim(), selectedPresetId, selectedPaletteJson)
                } else if (pickedArtworkUri != null) {
                    onUploadPlaylistArtwork(data.resourceId, name.trim(), pickedArtworkUri)
                }
            },
        )
    }

    if (showEditProfileSheet && isProfileRoute && data.isOwnProfile) {
        EditProfileSheet(
            editor = profileEditor,
            loading = profileEditorLoading,
            saving = profileEditorSaving,
            errorMessage = profileEditorError,
            fallbackName = data.title,
            fallbackHandle = data.subtitle.trimStart('@'),
            fallbackAvatarUrl = data.artworkUrl,
            onDismiss = onDismissEditProfile,
            onSave = onSaveProfile,
        )
    }

    if (showDeletePlaylistConfirm && isEditablePlaylist) {
        AlertDialog(
            onDismissRequest = { showDeletePlaylistConfirm = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = colorScheme.surfaceContainerHigh,
            title = {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                Text(
                    text = "Delete Playlist?",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Text(
                    text = "\"${data.title}\" will be removed from your Apple Music library.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                Button(
                    onClick = {
                        showDeletePlaylistConfirm = false
                        onDeletePlaylist(data.resourceId)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.destructiveColor,
                        contentColor = Color.White,
                    ),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Delete", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            },
            dismissButton = {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                TextButton(
                    onClick = { showDeletePlaylistConfirm = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(amuseicString(R.string.ase_web_music_cancel))
                }
            },
        )
    }

    if (showBioSheet && data.editorialNotes.isNotBlank()) {
        val bioSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
        )
        ModalBottomSheet(
            onDismissRequest = { showBioSheet = false },
            sheetState = bioSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = colorScheme.surfaceContainerLow,
            contentColor = colors.systemPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = data.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.systemPrimary,
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent,
                    )
                }
                Text(
                    text = data.editorialNotes,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.systemPrimary,
                )
                if (data.copyright.isNotBlank()) {
                    Text(
                        text = data.copyright,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.systemSecondary,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PlaylistSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    sortMode: String,
    onCycleSort: () -> Unit,
    controlFill: Color,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val sortLabel = when (sortMode) {
        "title" -> "Title"
        "artist" -> "Artist"
        else -> "Sort"
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = controlFill,
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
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
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Find in playlist",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryText.copy(alpha = 0.78f),
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = primaryText,
                            fontSize = 15.sp,
                        ),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = AmuseicIcons.Close,
                        contentDescription = "Clear",
                        tint = secondaryText,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onQueryChange("") },
                    )
                }
            }
        }

        Surface(
            onClick = onCycleSort,
            shape = CircleShape,
            color = if (sortMode != "default") accentColor.copy(alpha = 0.22f) else controlFill,
            contentColor = if (sortMode != "default") accentColor else primaryText,
            modifier = Modifier.height(46.dp),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = sortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SuggestedSongsCard(
    shelf: ShelfUi,
    cardFill: Color,
    controlFill: Color,
    primaryText: Color,
    secondaryText: Color,
    accentColor: Color,
    onRefresh: () -> Unit,
    onAddTrack: (TrackUi) -> Unit,
    onPlayTrack: (TrackUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardFill,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shelf.title.ifBlank { "Suggested Songs" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText,
                    )
                    Text(
                        text = "Based on tracks in this playlist",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryText,
                    )
                }
                ExpressiveMorphIconButton(
                    icon = AmuseicIcons.Refresh,
                    contentDescription = "Refresh suggestions",
                    onClick = onRefresh,
                    size = 38.dp,
                    iconSize = 17.dp,
                    containerColor = controlFill,
                    contentColor = primaryText,
                )
            }

            shelf.tracks.take(6).forEach { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayTrack(track) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.playerMissingArtworkBg),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.artist.isNotBlank()) {
                            Text(
                                text = track.artist,
                                fontSize = 13.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    ExpressiveMorphIconButton(
                        icon = AmuseicIcons.Add,
                        contentDescription = "Add to playlist",
                        onClick = { onAddTrack(track) },
                        size = 36.dp,
                        iconSize = 17.dp,
                        containerColor = accentColor.copy(alpha = 0.20f),
                        contentColor = accentColor,
                    )
                }
            }
        }
    }
}

private data class DetailSheetActionItem(
    val icon: ImageVector,
    val title: String,
    val tintOverride: Color? = null,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailActionSheet(
    page: RoutePageUi,
    isPlaylistRoute: Boolean,
    isAlbumRoute: Boolean,
    isLibraryItemRoute: Boolean,
    isEditablePlaylist: Boolean,
    isOwnProfile: Boolean = false,
    isPinned: Boolean,
    allTracksDownloaded: Boolean,
    selectionMode: Boolean,
    playlistSort: String,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToLibrary: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onTogglePin: () -> Unit,
    onDownloadAll: () -> Unit,
    onRemoveDownloads: () -> Unit,
    onEditPlaylist: () -> Unit,
    onEditProfile: () -> Unit = {},
    onRequestDeletePlaylist: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onCyclePlaylistSort: () -> Unit,
    onShare: (() -> Unit)?,
    onShowInCatalog: (() -> Unit)?,
    onOpenAppMore: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val actions = buildList {
        if (isOwnProfile) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Edit,
                    title = "Edit Profile",
                    onClick = { onDismiss(); onEditProfile() },
                ),
            )
        }
        if (page.resourceId.isNotBlank()) {
            add(
                DetailSheetActionItem(
                    icon = if (page.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                    title = if (page.isFavorited) "Undo Favorite" else "Favorite",
                    tintOverride = if (page.isFavorited) colors.favoriteColor else null,
                    onClick = { onDismiss(); onToggleFavorite() },
                ),
            )
            if (!isEditablePlaylist) {
                add(
                    DetailSheetActionItem(
                        icon = if (page.inLibrary) AmuseicIcons.Delete else AmuseicIcons.AddToLibrary,
                        title = if (page.inLibrary) "Remove from Library" else "Add to Library",
                        tintOverride = if (page.inLibrary) colors.destructiveColor else null,
                        onClick = { onDismiss(); if (page.inLibrary) onRemoveFromLibrary() else onAddToLibrary() },
                    ),
                )
            }
            add(
                DetailSheetActionItem(
                    icon = if (isPinned) AmuseicIcons.PinOutlined else AmuseicIcons.PinFilled,
                    title = if (isPinned) "Unpin" else "Pin to Library",
                    onClick = { onDismiss(); onTogglePin() },
                ),
            )
        }
        if (page.tracks.isNotEmpty()) {
            if (allTracksDownloaded) {
                add(
                    DetailSheetActionItem(
                        icon = AmuseicIcons.Delete,
                        title = "Remove Downloads",
                        tintOverride = colors.destructiveColor,
                        onClick = { onDismiss(); onRemoveDownloads() },
                    ),
                )
            } else {
                add(
                    DetailSheetActionItem(
                        icon = AmuseicIcons.Download,
                        title = "Download",
                        onClick = { onDismiss(); onDownloadAll() },
                    ),
                )
            }
        }
        if (isEditablePlaylist) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Edit,
                    title = "Edit Playlist",
                    onClick = { onDismiss(); onEditPlaylist() },
                ),
            )
        }
        if (page.tracks.isNotEmpty()) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.SelectAll,
                    title = if (selectionMode) "Done Selecting" else "Select Tracks",
                    onClick = { onDismiss(); onToggleSelectionMode() },
                ),
            )
        }
        if (isPlaylistRoute && page.tracks.size >= 2) {
            val sortSuffix = when (playlistSort) {
                "title" -> "Title"
                "artist" -> "Artist"
                else -> "Default"
            }
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Sort,
                    title = "Sort Order: $sortSuffix",
                    onClick = { onCyclePlaylistSort() },
                ),
            )
        }
        if (onShowInCatalog != null) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Albums,
                    title = if (isAlbumRoute) "Show Complete Album" else "Show in Apple Music",
                    onClick = { onDismiss(); onShowInCatalog() },
                ),
            )
        }
        if (onShare != null) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Share,
                    title = "Share",
                    onClick = { onDismiss(); onShare() },
                ),
            )
        }
        if (isEditablePlaylist) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Delete,
                    title = "Delete Playlist",
                    tintOverride = colors.destructiveColor,
                    onClick = { onDismiss(); onRequestDeletePlaylist() },
                ),
            )
        }
        add(
            DetailSheetActionItem(
                icon = AmuseicIcons.Settings,
                title = "Settings & Account",
                onClick = { onDismiss(); onOpenAppMore() },
            ),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colorScheme.surfaceContainerLow,
        contentColor = colors.systemPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AsyncImage(
                        model = page.artworkUrl.ifBlank { page.heroArtworkUrl },
                        contentDescription = page.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.playerMissingArtworkBg),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = page.title,
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.systemPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (page.subtitle.isNotBlank()) {
                            Text(
                                text = page.subtitle,
                                fontSize = 14.sp,
                                color = colors.systemSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                actions.forEachIndexed { idx, action ->
                    val badgeBg = if (action.tintOverride != null) {
                        action.tintOverride.copy(alpha = 0.16f)
                    } else {
                        colorScheme.secondaryContainer
                    }
                    val badgeFg = action.tintOverride ?: colorScheme.onSecondaryContainer
                    ExpressiveSegmentedCard(
                        index = idx,
                        count = actions.size,
                        onClick = action.onClick,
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
                                color = badgeBg,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Text(
                                text = action.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = action.tintOverride ?: colors.systemPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditPlaylistDialog(
    initialName: String,
    initialDescription: String,
    initialIsPublic: Boolean,
    initialArtworkUrl: String,
    initialBgColor: String,
    initialKeyColor: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        description: String,
        isPublic: Boolean,
        pickedArtworkUri: Uri?,
        selectedPresetId: Int?,
        selectedPaletteJson: String?,
    ) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember(initialName) { mutableStateOf(initialName) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var isPublic by remember(initialIsPublic) { mutableStateOf(initialIsPublic) }
    var selectedSlideIdx by remember(initialArtworkUrl) { mutableStateOf(0) }
    var rawPickedArtworkUri by remember(initialArtworkUrl) { mutableStateOf<Uri?>(null) }
    var croppedArtworkUri by remember(initialArtworkUrl) { mutableStateOf<Uri?>(null) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }

    val palette = remember(initialBgColor, initialKeyColor) {
        derivePlaylistCoverPalette(initialBgColor, initialKeyColor)
    }
    val currentSlide = PLAYLIST_COVER_SLIDES.getOrElse(selectedSlideIdx) { PLAYLIST_COVER_SLIDES.first() }

    val artworkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            rawPickedArtworkUri = uri
            pendingCropUri = uri
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Edit Playlist",
                fontWeight = FontWeight.ExtraBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colorScheme.surfaceContainer)
                        .clickable {
                            if (currentSlide.isPhoto) {
                                artworkPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (currentSlide.isPhoto) {
                        val previewModel: Any? = croppedArtworkUri ?: initialArtworkUrl.takeIf { it.isNotBlank() }
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Playlist artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = AmuseicIcons.Playlists,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    } else {
                        PlaylistCoverPresetArtwork(
                            slide = currentSlide,
                            palette = palette,
                            title = name.ifBlank { "Playlist" },
                            showTitle = true,
                            titleFontSize = 18.sp,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (currentSlide.isPhoto) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                artworkPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            shape = CircleShape,
                        ) {
                            Text(
                                text = if (croppedArtworkUri != null) "Change Photo" else "Choose Photo",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (rawPickedArtworkUri != null) {
                            OutlinedButton(
                                onClick = { pendingCropUri = rawPickedArtworkUri },
                                shape = CircleShape,
                            ) {
                                Text("Crop", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Cover Style: ${currentSlide.label}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                    )
                }

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    itemsIndexed(PLAYLIST_COVER_SLIDES) { idx, slide ->
                        val selected = idx == selectedSlideIdx
                        Surface(
                            onClick = { selectedSlideIdx = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = colorScheme.surfaceContainer,
                            border = if (selected) BorderStroke(2.5.dp, colorScheme.primary) else null,
                            modifier = Modifier.size(56.dp),
                        ) {
                            if (slide.isPhoto) {
                                val thumbModel: Any? = croppedArtworkUri ?: initialArtworkUrl.takeIf { it.isNotBlank() }
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    if (thumbModel != null) {
                                        AsyncImage(
                                            model = thumbModel,
                                            contentDescription = "Custom photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AmuseicIcons.Photo,
                                            contentDescription = "Photo",
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            } else {
                                PlaylistCoverPresetArtwork(
                                    slide = slide,
                                    palette = palette,
                                    title = "",
                                    showTitle = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Public Playlist",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ExpressiveSwitch(
                            checked = isPublic,
                            onCheckedChange = { isPublic = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val presetId = if (!currentSlide.isPhoto) currentSlide.id else null
                    val paletteJson = if (!currentSlide.isPhoto) palette.toPaletteJson(currentSlide.textColorHex) else null
                    onSave(name, description, isPublic, croppedArtworkUri, presetId, paletteJson)
                },
                enabled = name.isNotBlank(),
                shape = CircleShape,
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(amuseicString(R.string.ase_web_music_cancel))
            }
        },
    )

    val cropTarget = pendingCropUri
    if (cropTarget != null) {
        ImageCropDialog(
            sourceUri = cropTarget,
            title = "Crop Playlist Artwork",
            isCircular = false,
            onDismiss = { pendingCropUri = null },
            onCropped = { cropped ->
                croppedArtworkUri = cropped
                selectedSlideIdx = 0
                pendingCropUri = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditProfileSheet(
    editor: SocialProfileEditorUi?,
    loading: Boolean,
    saving: Boolean,
    errorMessage: String,
    fallbackName: String,
    fallbackHandle: String,
    fallbackAvatarUrl: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        handle: String,
        isPrivate: Boolean,
        hideListeningTo: Boolean,
        sharedPlaylistIds: List<String>,
        avatarMode: String,
        avatarUri: Uri?,
    ) -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var name by remember(editor) { mutableStateOf(editor?.name?.ifBlank { fallbackName } ?: fallbackName) }
    var handle by remember(editor) { mutableStateOf(editor?.handle?.ifBlank { fallbackHandle } ?: fallbackHandle) }
    var isPrivate by remember(editor) { mutableStateOf(editor?.isPrivate ?: false) }
    var hideListeningTo by remember(editor) { mutableStateOf(editor?.hideListeningTo ?: false) }
    var sharedPlaylistIds by remember(editor) {
        mutableStateOf(
            editor?.shareablePlaylists?.filter { it.isPublic }?.map { it.id }?.toSet().orEmpty(),
        )
    }
    var avatarMode by remember(editor) { mutableStateOf("keep") }
    var rawAvatarUri by remember(editor) { mutableStateOf<Uri?>(null) }
    var pickedAvatarUri by remember(editor) { mutableStateOf<Uri?>(null) }
    var pendingAvatarCropUri by remember { mutableStateOf<Uri?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            rawAvatarUri = uri
            pendingAvatarCropUri = uri
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Edit Profile",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.systemPrimary,
                )
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                ) {
                    Text(amuseicString(R.string.ase_web_music_cancel))
                }
            }

            if (loading && editor == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(
                        modifier = Modifier.size(44.dp),
                        contained = true,
                    )
                }
            } else {
                val previewModel: Any? = when (avatarMode) {
                    "upload" -> pickedAvatarUri
                    "remove" -> null
                    else -> (editor?.artworkUrl?.ifBlank { fallbackAvatarUrl } ?: fallbackAvatarUrl)
                        .takeIf { it.isNotBlank() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainerHigh)
                            .clickable(enabled = !saving) {
                                avatarPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = AmuseicIcons.Account,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    avatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !saving,
                                shape = CircleShape,
                            ) {
                                Text("Change Photo", fontWeight = FontWeight.SemiBold)
                            }
                            if (rawAvatarUri != null && avatarMode == "upload") {
                                OutlinedButton(
                                    onClick = { pendingAvatarCropUri = rawAvatarUri },
                                    enabled = !saving,
                                    shape = CircleShape,
                                ) {
                                    Text("Crop", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (previewModel != null) {
                                TextButton(
                                    onClick = {
                                        rawAvatarUri = null
                                        pickedAvatarUri = null
                                        avatarMode = "remove"
                                    },
                                    enabled = !saving,
                                ) {
                                    Text("Remove", color = colorScheme.error)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.trimStart('@') },
                    label = { Text("Username") },
                    prefix = { Text("@") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                val suggested = editor?.suggestedHandles.orEmpty()
                if (suggested.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Suggested handles",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.systemSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            suggested.take(5).forEach { suggestion ->
                                val clean = suggestion.trimStart('@')
                                Surface(
                                    onClick = { if (!saving) handle = clean },
                                    shape = CircleShape,
                                    color = colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = "@$clean",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.systemPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Private Profile",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                )
                                Text(
                                    text = "Approve who can follow you",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.systemSecondary,
                                )
                            }
                            ExpressiveSwitch(
                                checked = isPrivate,
                                onCheckedChange = { isPrivate = it },
                                enabled = !saving,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Hide Listening To",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                )
                                Text(
                                    text = "Don't share recently played music on your profile",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.systemSecondary,
                                )
                            }
                            ExpressiveSwitch(
                                checked = hideListeningTo,
                                onCheckedChange = { hideListeningTo = it },
                                enabled = !saving,
                            )
                        }
                    }
                }

                val shareable = editor?.shareablePlaylists.orEmpty()
                if (shareable.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Playlists on Profile",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.systemPrimary,
                        )
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                shareable.forEach { pl ->
                                    val checked = pl.id in sharedPlaylistIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !saving) {
                                                sharedPlaylistIds = if (checked) {
                                                    sharedPlaylistIds - pl.id
                                                } else {
                                                    sharedPlaylistIds + pl.id
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (pl.artworkUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = pl.artworkUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(colorScheme.surfaceContainerHigh),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = AmuseicIcons.Playlists,
                                                    contentDescription = null,
                                                    tint = colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.systemPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (pl.trackCount > 0) {
                                                Text(
                                                    text = "${pl.trackCount} songs",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.systemSecondary,
                                                )
                                            }
                                        }
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = {
                                                sharedPlaylistIds = if (it) {
                                                    sharedPlaylistIds + pl.id
                                                } else {
                                                    sharedPlaylistIds - pl.id
                                                }
                                            },
                                            enabled = !saving,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (errorMessage.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                Button(
                    onClick = {
                        onSave(
                            name,
                            handle,
                            isPrivate,
                            hideListeningTo,
                            sharedPlaylistIds.toList(),
                            avatarMode,
                            pickedAvatarUri,
                        )
                    },
                    enabled = !saving && name.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    if (saving) {
                        ExpressiveLoadingIndicator(
                            color = colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    val avatarCropTarget = pendingAvatarCropUri
    if (avatarCropTarget != null) {
        ImageCropDialog(
            sourceUri = avatarCropTarget,
            title = "Crop Profile Photo",
            isCircular = true,
            onDismiss = { pendingAvatarCropUri = null },
            onCropped = { cropped ->
                pickedAvatarUri = cropped
                avatarMode = "upload"
                pendingAvatarCropUri = null
            },
        )
    }
}

@Composable
private fun HeroMetaRow(
    metaParts: List<String>,
    traitBadges: List<Pair<Int, String>>,
    tint: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (metaParts.isNotEmpty()) {
            Text(
                text = metaParts.joinToString(" • ").uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
            )
        }
        if (traitBadges.isNotEmpty()) {
            AudioTraitBadgeRow(traitBadges = traitBadges, tint = tint)
        }
    }
}

@Composable
private fun AudioTraitBadgeRow(
    traitBadges: List<Pair<Int, String>>,
    tint: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        traitBadges.forEach { (iconRes, label) ->
            Surface(
                shape = CircleShape,
                color = tint.copy(alpha = 0.14f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.height(10.dp),
                    )
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                    )
                }
            }
        }
    }
}
