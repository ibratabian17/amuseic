package com.amuseic.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalAmuseicColors

private data class SheetActionItem(
    @DrawableRes val iconRes: Int,
    val title: String,
    val tintOverride: Color? = null,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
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
    onAddToLibrary: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
    onViewCredits: (() -> Unit)?,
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
            SheetActionItem(R.drawable.ic_actions_play_later, "Play Later") {
                onDismiss()
                onPlayLater()
            },
        )
        if (onCreateStation != null) {
            add(
                SheetActionItem(R.drawable.ic_nav_radio, "Create Station") {
                    onDismiss()
                    onCreateStation()
                },
            )
        }
        add(
            SheetActionItem(R.drawable.ic_actions_add_to_playlist, addToPlaylistLabel) {
                onDismiss()
                onAddToPlaylist()
            },
        )
        if (onRemoveFromPlaylist != null) {
            add(
                SheetActionItem(
                    R.drawable.ic_actions_trash,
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
                iconRes = if (track.inLibrary) R.drawable.ic_actions_trash else R.drawable.ic_actions_add_music,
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
                SheetActionItem(R.drawable.ic_library_albums, "Go to Album") {
                    onDismiss()
                    onGoToAlbum()
                },
            )
        }
        if (onGoToArtist != null) {
            add(
                SheetActionItem(R.drawable.ic_actions_show_artist, "Go to Artist") {
                    onDismiss()
                    onGoToArtist()
                },
            )
        }
        if (onViewCredits != null) {
            add(
                SheetActionItem(R.drawable.ic_actions_info, viewCreditsLabel) {
                    onDismiss()
                    onViewCredits()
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
                shape = RoundedCornerShape(24.dp),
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
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.playerMissingArtworkBg),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.title,
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.artist.isNotBlank()) {
                            Text(
                                text = track.artist,
                                fontSize = 14.5.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (track.album.isNotBlank()) {
                            Text(
                                text = track.album,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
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
                                painter = painterResource(R.drawable.ic_am_chevron_right),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickActionTile(
                    iconRes = R.drawable.ic_actions_play_next,
                    label = "Play Next",
                    onClick = {
                        onDismiss()
                        onPlayNext()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    iconRes = if (track.isFavorited) {
                        R.drawable.ic_actions_favorite_filled
                    } else {
                        R.drawable.ic_actions_favorite
                    },
                    label = if (track.isFavorited) "Favorited" else "Favorite",
                    active = track.isFavorited,
                    activeTint = colors.favoriteColor,
                    onClick = {
                        onDismiss()
                        onToggleFavorite()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    iconRes = if (isDownloaded && onRemoveDownload != null) {
                        R.drawable.ic_status_checkmark_circle
                    } else {
                        R.drawable.ic_actions_download
                    },
                    label = if (isDownloaded) "Saved" else "Download",
                    active = isDownloaded,
                    activeTint = scheme.primary,
                    onClick = {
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
                        iconRes = R.drawable.ic_actions_share,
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
                    ExpressiveSegmentedCard(
                        index = idx,
                        count = queueAndLibraryActions.size,
                        onClick = item.onClick,
                        containerColor = scheme.surfaceContainer,
                    ) {
                        ExpressiveSheetRowContent(
                            iconRes = item.iconRes,
                            title = item.title,
                            tintOverride = item.tintOverride,
                        )
                    }
                }
            }

            if (navActions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    navActions.forEachIndexed { idx, item ->
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = navActions.size,
                            onClick = item.onClick,
                            containerColor = scheme.surfaceContainer,
                        ) {
                            ExpressiveSheetRowContent(
                                iconRes = item.iconRes,
                                title = item.title,
                                tintOverride = item.tintOverride,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean = false,
    activeTint: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "quickActionScale",
    )
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> 13.dp
            active -> 24.dp
            else -> 20.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "quickActionCorner",
    )
    val resolvedTint = when {
        active && activeTint != null -> activeTint
        active -> scheme.onPrimaryContainer
        else -> scheme.onSurface
    }
    val tileBg = when {
        active && activeTint != null -> activeTint.copy(alpha = 0.20f)
        active -> scheme.primaryContainer
        else -> scheme.surfaceContainerHigh
    }

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner),
        color = tileBg,
        modifier = modifier
            .height(74.dp)
            .scale(scale),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = resolvedTint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = resolvedTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExpressiveSheetRowContent(
    @DrawableRes iconRes: Int,
    title: String,
    tintOverride: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = tintOverride ?: scheme.onSurface
    val badgeBg = if (tintOverride != null) {
        tintOverride.copy(alpha = 0.16f)
    } else {
        scheme.primaryContainer
    }
    val badgeFg = tintOverride ?: scheme.onPrimaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = badgeFg,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = title,
            fontSize = 15.5.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
    }
}
