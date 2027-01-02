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
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalReducedMotion
import com.amuseic.app.ui.theme.tvFocusHighlight
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Floating M3E TopMobileHeader is 8dp + 48dp + 8dp = 64dp; give 72dp top padding so content rests cleanly beneath the floating pill.
internal val RootTabPadding = PaddingValues(top = 72.dp, bottom = 172.dp)
internal val SubPagePadding = PaddingValues(top = 72.dp, bottom = 172.dp)
internal val HorizontalGutter = 16.dp


@Composable
internal fun FilterPickerTrigger(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    FilterChip(
        selected = false,
        onClick = onClick,
        shape = CircleShape,
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colorScheme.surfaceContainerHigh,
            labelColor = colorScheme.onSurface,
            iconColor = colorScheme.onSurfaceVariant,
        ),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        trailingIcon = {
            Icon(
                imageVector = AmuseicIcons.ChevronDown,
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        modifier = modifier.height(40.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionPickerSheet(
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
                                    imageVector = AmuseicIcons.CheckCircle,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConcertLocationPickerSheet(
    locations: List<ConcertLocationUi>,
    loading: Boolean,
    isGlobalSelected: Boolean,
    onSearch: (String) -> Unit,
    onSelectGlobal: () -> Unit,
    onSelectLocation: (ConcertLocationUi) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalAmuseicColors.current
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
    )
    var query by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        onSearch(query)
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
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Location",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = colors.systemPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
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
                        if (query.isEmpty()) {
                            Text(
                                text = "Search city…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.systemSecondary,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.systemPrimary,
                                fontSize = 15.sp,
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = AmuseicIcons.Close,
                            contentDescription = "Clear",
                            tint = colors.systemSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { query = "" },
                        )
                    }
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.heightIn(max = 360.dp),
            ) {
                item(key = "global_city") {
                    ExpressiveSegmentedCard(
                        index = 0,
                        count = 1,
                        onClick = onSelectGlobal,
                        containerColor = if (isGlobalSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "All cities (global)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isGlobalSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isGlobalSelected) colorScheme.onPrimaryContainer else colors.systemPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (isGlobalSelected) {
                                Icon(
                                    imageVector = AmuseicIcons.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                if (loading) {
                    item(key = "loc_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ExpressiveLoadingIndicator(modifier = Modifier.size(32.dp))
                        }
                    }
                } else if (locations.isNotEmpty()) {
                    item(key = "loc_spacer") { Spacer(modifier = Modifier.height(6.dp)) }
                    items(locations.size, key = { idx -> "loc_${idx}_${locations[idx].geohash}_${locations[idx].name}" }) { idx ->
                        val loc = locations[idx]
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = locations.size,
                            onClick = { onSelectLocation(loc) },
                            containerColor = colorScheme.surfaceContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = loc.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.systemPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (loc.displayName.isNotBlank() && loc.displayName != loc.name) {
                                    Text(
                                        text = loc.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.systemSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else if (query.trim().length >= 2) {
                    item(key = "loc_empty") {
                        Text(
                            text = "No cities found",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.systemSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(18.dp)) }
            }
        }
    }
}


@Composable
internal fun ReplaySummaryCard(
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
internal fun ReplayMetric(value: String, label: String) {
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


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val targetPrimaryText = when {
        isCurrent && ambientIsDark == null -> colorScheme.onSecondaryContainer
        ambientIsDark == true -> Color(0xFFFFFFFF)
        ambientIsDark == false -> Color(0xFF000000)
        else -> colorScheme.onSurface
    }
    val targetSecondaryText = when {
        isCurrent && ambientIsDark == null -> colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
        ambientIsDark == true -> Color(0xB8EBEBF5)
        ambientIsDark == false -> Color(0xA63C3C43)
        else -> colorScheme.onSurfaceVariant
    }
    val targetActiveBg = when {
        !isCurrent -> Color.Transparent
        ambientIsDark == true -> Color.White.copy(alpha = 0.14f)
        ambientIsDark == false -> Color.Black.copy(alpha = 0.08f)
        else -> colorScheme.secondaryContainer
    }
    var hasEverBeenCurrent by remember(track.id) { mutableStateOf(isCurrent) }
    if (isCurrent && !hasEverBeenCurrent) hasEverBeenCurrent = true
    val primaryText = if (hasEverBeenCurrent && !reducedMotion) {
        animateColorAsState(
            targetValue = targetPrimaryText,
            animationSpec = motionScheme.defaultEffectsSpec(),
            label = "trackRowPrimary",
        ).value
    } else {
        targetPrimaryText
    }
    val secondaryText = if (hasEverBeenCurrent && !reducedMotion) {
        animateColorAsState(
            targetValue = targetSecondaryText,
            animationSpec = motionScheme.defaultEffectsSpec(),
            label = "trackRowSecondary",
        ).value
    } else {
        targetSecondaryText
    }
    val activeBg = if (hasEverBeenCurrent && !reducedMotion) {
        animateColorAsState(
            targetValue = targetActiveBg,
            animationSpec = motionScheme.defaultEffectsSpec(),
            label = "trackRowBg",
        ).value
    } else {
        targetActiveBg
    }
    val rowAlpha = if (track.isUnavailable) 0.4f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(MaterialTheme.shapes.large, focusedScale = 1.015f)
            .clip(MaterialTheme.shapes.large)
            .background(activeBg)
            .heightIn(min = if (showTrackNumber) 56.dp else 64.dp)
            .alpha(rowAlpha)
            .clickable(enabled = !track.isUnavailable, onClick = onClick)
            .padding(
                horizontal = 10.dp,
                vertical = if (track.lyricsSnippet.isNotBlank()) 8.dp else 6.dp,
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
                        imageVector = AmuseicIcons.FavoriteFilled,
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
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleSmallEmphasized
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = if (isCurrent) {
                        when (ambientIsDark) {
                            true -> Color.White
                            false -> colorScheme.primary
                            null -> colorScheme.onPrimaryContainer
                        }
                    } else {
                        secondaryText
                    },
                )
            }
        } else {
            val thumbUrl = remember(track.artworkUrl) { resizedArtworkUrl(track.artworkUrl, 192) }
            AsyncImage(
                model = thumbUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(parseHexColor(track.bgColor, colorScheme.surfaceContainerHigh)),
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
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleMediumEmphasized
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    color = if (isCurrent) {
                        when (ambientIsDark) {
                            true -> Color.White
                            false -> colorScheme.primary
                            null -> primaryText
                        }
                    } else {
                        primaryText
                    },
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (track.lyricsSnippet.isNotBlank()) {
                Text(
                    text = "\"${track.lyricsSnippet}\"",
                    style = MaterialTheme.typography.bodySmall,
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
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = AmuseicIcons.MoreVert,
                    contentDescription = "More",
                    tint = secondaryText,
                    modifier = Modifier.size(22.dp),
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
            .clip(MaterialTheme.shapes.extraSmall)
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
