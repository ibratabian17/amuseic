package com.amuseic.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.ConcertLocationUi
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
import com.amuseic.app.ui.theme.LocalReducedMotion

internal data class DetailSheetActionItem(
    val icon: ImageVector,
    val title: String,
    val tintOverride: Color? = null,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailActionSheet(
    page: RoutePageUi,
    isPlaylistRoute: Boolean,
    isAlbumRoute: Boolean,
    isLibraryItemRoute: Boolean,
    isEditablePlaylist: Boolean,
    isProfileRoute: Boolean = false,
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
    onAddSongs: () -> Unit = {},
    onMoveToFolder: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    onAcceptAllFollowRequests: () -> Unit = {},
    onRemoveFollower: () -> Unit = {},
    onRemoveRecommendedFriend: () -> Unit = {},
    onOpenCollaboration: () -> Unit = {},
    reorderMode: Boolean = false,
    onToggleReorderMode: () -> Unit = {},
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
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.CheckCircle,
                    title = "Accept All Follow Requests",
                    onClick = { onDismiss(); onAcceptAllFollowRequests() },
                ),
            )
        } else if (isProfileRoute && page.resourceId.isNotBlank()) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Delete,
                    title = "Remove Follower",
                    tintOverride = colors.destructiveColor,
                    onClick = { onDismiss(); onRemoveFollower() },
                ),
            )
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Close,
                    title = "Hide Recommendation",
                    onClick = { onDismiss(); onRemoveRecommendedFriend() },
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
                    icon = AmuseicIcons.Add,
                    title = "Add Songs",
                    onClick = { onDismiss(); onAddSongs() },
                ),
            )
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Edit,
                    title = "Edit Playlist",
                    onClick = { onDismiss(); onEditPlaylist() },
                ),
            )
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Playlists,
                    title = "Move to Folder",
                    onClick = { onDismiss(); onMoveToFolder() },
                ),
            )
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Collaborate,
                    title = "Collaborate",
                    onClick = { onDismiss(); onOpenCollaboration() },
                ),
            )
            if (page.tracks.size >= 2) {
                add(
                    DetailSheetActionItem(
                        icon = AmuseicIcons.Sort,
                        title = if (reorderMode) "Done Reordering" else "Reorder Tracks",
                        onClick = { onDismiss(); onToggleReorderMode() },
                    ),
                )
            }
        } else if (isPlaylistRoute && page.resourceId.isNotBlank()) {
            add(
                DetailSheetActionItem(
                    icon = AmuseicIcons.Collaborate,
                    title = "Collaborate",
                    onClick = { onDismiss(); onOpenCollaboration() },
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

