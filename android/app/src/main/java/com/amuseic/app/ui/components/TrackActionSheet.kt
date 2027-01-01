package com.amuseic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalAmuseicColors

private data class SheetActionItem(
    val icon: ImageVector,
    val title: String,
    val tintOverride: Color? = null,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackActionSheet(
    track: TrackUi,
    isDownloaded: Boolean = false,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayLater: () -> Unit,
    onCreateStation: (() -> Unit)? = null,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onToggleFavorite: () -> Unit,
    onSuggestLess: (() -> Unit)? = null,
    onAddToLibrary: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
    onViewCredits: (() -> Unit)?,
    onEditSongInfo: (() -> Unit)? = null,
    onShare: (() -> Unit)?,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val addToPlaylistLabel = amuseicString(R.string.ase_web_music_contextualmenu_addtoplaylist)
    val viewCreditsLabel = amuseicString(R.string.ase_web_music_contextualmenu_viewcredits)

    val queueAndLibraryActions = buildList {
        add(
            SheetActionItem(AmuseicIcons.PlayLater, "Play Later") {
                onDismiss()
                onPlayLater()
            },
        )
        if (onCreateStation != null) {
            add(
                SheetActionItem(AmuseicIcons.RadioFilled, "Create Station") {
                    onDismiss()
                    onCreateStation()
                },
            )
        }
        add(
            SheetActionItem(AmuseicIcons.AddToPlaylist, addToPlaylistLabel) {
                onDismiss()
                onAddToPlaylist()
            },
        )
        if (onSuggestLess != null) {
            add(
                SheetActionItem(AmuseicIcons.SuggestLess, "Suggest Less") {
                    onDismiss()
                    onSuggestLess()
                },
            )
        }
        if (onRemoveFromPlaylist != null) {
            add(
                SheetActionItem(
                    AmuseicIcons.Delete,
                    "Remove from Playlist",
                    colors.destructiveColor,
                ) {
                    onDismiss()
                    onRemoveFromPlaylist()
                },
            )
        }
        add(
            SheetActionItem(
                icon = if (track.inLibrary) AmuseicIcons.Delete else AmuseicIcons.AddToLibrary,
                title = if (track.inLibrary) "Remove from Library" else "Add to Library",
                tintOverride = if (track.inLibrary) colors.destructiveColor else null,
            ) {
                onDismiss()
                if (track.inLibrary) onRemoveFromLibrary() else onAddToLibrary()
            },
        )
    }

    val navActions = buildList {
        if (onGoToAlbum != null) {
            add(
                SheetActionItem(AmuseicIcons.Albums, "Go to Album") {
                    onDismiss()
                    onGoToAlbum()
                },
            )
        }
        if (onGoToArtist != null) {
            add(
                SheetActionItem(AmuseicIcons.Artists, "Go to Artist") {
                    onDismiss()
                    onGoToArtist()
                },
            )
        }
        if (onViewCredits != null) {
            add(
                SheetActionItem(AmuseicIcons.Info, viewCreditsLabel) {
                    onDismiss()
                    onViewCredits()
                },
            )
        }
        if (onEditSongInfo != null) {
            add(
                SheetActionItem(AmuseicIcons.Edit, "Edit Song Info") {
                    onDismiss()
                    onEditSongInfo()
                },
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { mod ->
                            if (onGoToAlbum != null) {
                                mod.clickable {
                                    onDismiss()
                                    onGoToAlbum()
                                }
                            } else {
                                mod
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(colors.playerMissingArtworkBg),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.artist.isNotBlank()) {
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodyMediumEmphasized,
                                color = scheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (track.album.isNotBlank()) {
                            Text(
                                text = track.album,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (onGoToAlbum != null) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AmuseicIcons.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                QuickActionTile(
                    icon = AmuseicIcons.PlayNext,
                    label = "Play Next",
                    onClick = {
                        onDismiss()
                        onPlayNext()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionToggleTile(
                    icon = if (track.isFavorited) {
                        AmuseicIcons.FavoriteFilled
                    } else {
                        AmuseicIcons.FavoriteOutlined
                    },
                    label = if (track.isFavorited) "Favorited" else "Favorite",
                    checked = track.isFavorited,
                    activeTint = colors.favoriteColor,
                    onCheckedChange = {
                        onDismiss()
                        onToggleFavorite()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionToggleTile(
                    icon = if (isDownloaded && onRemoveDownload != null) {
                        AmuseicIcons.Downloaded
                    } else {
                        AmuseicIcons.Download
                    },
                    label = if (isDownloaded) "Saved" else "Download",
                    checked = isDownloaded,
                    activeTint = scheme.primary,
                    onCheckedChange = {
                        onDismiss()
                        if (isDownloaded && onRemoveDownload != null) {
                            onRemoveDownload()
                        } else {
                            onDownload()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                if (onShare != null) {
                    QuickActionTile(
                        icon = AmuseicIcons.Share,
                        label = "Share",
                        onClick = {
                            onDismiss()
                            onShare()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                queueAndLibraryActions.forEachIndexed { idx, item ->
                    val contentColor = item.tintOverride ?: scheme.onSurface
                    val badgeBg = if (item.tintOverride != null) {
                        item.tintOverride.copy(alpha = 0.16f)
                    } else {
                        scheme.secondaryContainer
                    }
                    val badgeFg = item.tintOverride ?: scheme.onSecondaryContainer
                    SegmentedListItem(
                        onClick = item.onClick,
                        shapes = ListItemDefaults.segmentedShapes(
                            index = idx,
                            count = queueAndLibraryActions.size,
                        ),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = scheme.surfaceContainer,
                            contentColor = contentColor,
                        ),
                        leadingContent = {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = badgeFg,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLargeEmphasized,
                        )
                    }
                }
            }

            if (navActions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    navActions.forEachIndexed { idx, item ->
                        val contentColor = item.tintOverride ?: scheme.onSurface
                        val badgeBg = if (item.tintOverride != null) {
                            item.tintOverride.copy(alpha = 0.16f)
                        } else {
                            scheme.secondaryContainer
                        }
                        val badgeFg = item.tintOverride ?: scheme.onSecondaryContainer
                        SegmentedListItem(
                            onClick = item.onClick,
                            shapes = ListItemDefaults.segmentedShapes(
                                index = idx,
                                count = navActions.size,
                            ),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = scheme.surfaceContainer,
                                contentColor = contentColor,
                            ),
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(badgeBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            },
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLargeEmphasized,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickActionToggleTile(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    activeTint: Color,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilledTonalIconToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                containerColor = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurface,
                checkedContainerColor = activeTint.copy(alpha = 0.20f),
                checkedContentColor = activeTint,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = if (checked) activeTint else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
