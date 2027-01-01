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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistSearchBar(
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
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val sortLabel = when (sortMode) {
        "title" -> "Title"
        "artist" -> "Artist"
        else -> "Sort"
    }
    val sortBg by animateColorAsState(
        targetValue = if (sortMode != "default") accentColor.copy(alpha = 0.22f) else controlFill,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "playlistSortBg",
    )
    val sortFg by animateColorAsState(
        targetValue = if (sortMode != "default") accentColor else primaryText,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "playlistSortFg",
    )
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
                AnimatedVisibility(
                    visible = query.isNotEmpty(),
                    enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                    exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                ) {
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
            color = sortBg,
            contentColor = sortFg,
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
internal fun SuggestedSongsCard(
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


@Composable
internal fun HeroMetaRow(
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
internal fun AudioTraitBadgeRow(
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
