package com.amuseic.app.tv

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.StandardCardContainer
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.ui.theme.LocalReducedMotion
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.ShelfUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.isMusicVideoKind
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.screens.formatDurationMs
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.sin

internal val LocalTvLockupMenuAction = compositionLocalOf<((LockupUi) -> Unit)?> { null }

@Composable
private fun rememberLongClickGuardedActions(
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

private fun Modifier.tvMenuKeyAction(onMenu: (() -> Unit)?): Modifier =
    if (onMenu == null) {
        this
    } else {
        onPreviewKeyEvent { keyEvent ->
            if (keyEvent.type == KeyEventType.KeyDown &&
                keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_MENU
            ) {
                onMenu()
                true
            } else {
                false
            }
        }
    }

@Composable
internal fun TvPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val palette = LocalTvPalette.current
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = ButtonDefaults.shape(shape = TvShapes.Pill, focusedShape = TvShapes.ButtonFocused),
        colors = ButtonDefaults.colors(
            containerColor = palette.primary,
            contentColor = palette.onPrimary,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
            pressedContainerColor = palette.primaryContainer,
            pressedContentColor = palette.onPrimaryContainer,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ButtonDefaults.glow(
            focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 12.dp),
        ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalTvPalette.current
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = ButtonDefaults.shape(shape = TvShapes.Pill, focusedShape = TvShapes.ButtonFocused),
        colors = ButtonDefaults.colors(
            containerColor = if (active) palette.primaryContainer else palette.surfaceHigh,
            contentColor = if (active) palette.onPrimaryContainer else palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
        border = ButtonDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (active) palette.primary.copy(alpha = 0.55f) else palette.outline),
                shape = TvShapes.Pill,
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, palette.focusBorder),
                shape = TvShapes.ButtonFocused,
            ),
        ),
        glow = ButtonDefaults.glow(
            focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 8.dp),
        ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvOutlinedActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val palette = LocalTvPalette.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = OutlinedButtonDefaults.shape(shape = TvShapes.Pill, focusedShape = TvShapes.ButtonFocused),
        colors = OutlinedButtonDefaults.colors(
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = OutlinedButtonDefaults.scale(focusedScale = 1.05f),
        border = OutlinedButtonDefaults.border(
            border = Border(border = BorderStroke(1.dp, palette.outline), shape = TvShapes.Pill),
            focusedBorder = Border(border = BorderStroke(2.dp, palette.focusBorder), shape = TvShapes.ButtonFocused),
        ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvExpressiveIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onDarkBackdrop: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
) {
    val palette = LocalTvPalette.current
    val containerColor = when {
        onDarkBackdrop && active -> palette.primary
        onDarkBackdrop -> Color.White.copy(alpha = 0.16f)
        active -> palette.primaryContainer
        else -> palette.surfaceHigh
    }
    val contentColor = when {
        onDarkBackdrop && active -> palette.onPrimary
        onDarkBackdrop -> Color.White
        active -> palette.onPrimaryContainer
        else -> palette.onSurface
    }
    val focusedBg = if (onDarkBackdrop) Color.White else palette.focusContainer
    val focusedFg = if (onDarkBackdrop) Color(0xFF101117) else palette.onFocusContainer

    IconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = IconButtonDefaults.shape(
            shape = CircleShape,
            focusedShape = TvShapes.ButtonFocused,
        ),
        colors = IconButtonDefaults.colors(
            containerColor = containerColor,
            contentColor = contentColor,
            focusedContainerColor = focusedBg,
            focusedContentColor = focusedFg,
        ),
        scale = IconButtonDefaults.scale(focusedScale = 1.08f),
        glow = IconButtonDefaults.glow(
            focusedGlow = Glow(
                elevationColor = if (onDarkBackdrop) Color.White.copy(alpha = 0.35f) else palette.focusGlow,
                elevation = 10.dp,
            ),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun TvSectionHeader(
    title: String,
    eyebrow: String = "",
    seeAllRoute: String = "",
    onSeeAll: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (eyebrow.isNotBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = palette.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (seeAllRoute.isNotBlank() && onSeeAll != null) {
            Surface(
                onClick = { onSeeAll(seeAllRoute) },
                shape = ClickableSurfaceDefaults.shape(TvShapes.Pill),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = palette.surfaceHigh,
                    contentColor = palette.onSurfaceVariant,
                    focusedContainerColor = palette.focusContainer,
                    focusedContentColor = palette.onFocusContainer,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("See All", style = MaterialTheme.typography.labelMedium)
                    Icon(AmuseicIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

private fun isTvCircularKind(kind: String): Boolean =
    kind == "artists" || kind == "library-artists" || kind == "social-profiles"

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvMediaShelf(
    shelf: ShelfUi,
    currentTrackId: String?,
    downloadedTrackIds: Set<String> = emptySet(),
    animatedArtEnabled: Boolean = true,
    startPadding: Dp = TvMetrics.ScreenHorizontalPadding,
    endPadding: Dp = TvMetrics.ScreenHorizontalPadding,
    onItemFocused: ((LockupUi) -> Unit)? = null,
    onOpenLockup: (LockupUi) -> Unit,
    onSeeAll: ((String) -> Unit)? = null,
    onPlayTrack: (TrackUi, List<TrackUi>) -> Unit,
    onOpenTrackMenu: ((TrackUi) -> Unit)? = null,
) {
    val k = shelf.kind.lowercase()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (shelf.title.isNotBlank() || shelf.headerEyebrow.isNotBlank()) {
            TvSectionHeader(
                title = shelf.title,
                eyebrow = shelf.headerEyebrow,
                seeAllRoute = if (!shelf.hideChevron) shelf.seeAllRoute else "",
                onSeeAll = onSeeAll,
                modifier = Modifier.padding(start = startPadding, end = endPadding),
            )
        }

        when {
            k == "latest_release" && shelf.items.isNotEmpty() -> {
                TvLatestReleaseCard(
                    item = shelf.items.first(),
                    onClick = { onOpenLockup(shelf.items.first()) },
                    modifier = Modifier.padding(start = startPadding, end = endPadding),
                )
            }
            k == "hero" && shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_hero_${it.id}_$idx" }, contentType = { _, _ -> "hero" }) { _, item ->
                        TvHeroShelfCard(
                            item = item,
                            animatedArtEnabled = animatedArtEnabled,
                            onFocused = { onItemFocused?.invoke(item) },
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
            k == "powerswoosh" && shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_swoosh_${it.id}_$idx" }, contentType = { _, _ -> "swoosh" }) { _, item ->
                        TvPowerSwooshCard(
                            item = item,
                            animatedArtEnabled = animatedArtEnabled,
                            onFocused = { onItemFocused?.invoke(item) },
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
            k == "concert_poster" && shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_poster_${it.id}_$idx" }, contentType = { _, _ -> "poster" }) { _, item ->
                        TvConcertPosterCard(
                            item = item,
                            onFocused = { onItemFocused?.invoke(item) },
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
            k == "top_search_lockup" && shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_top_${it.id}_$idx" }, contentType = { _, _ -> "top" }) { _, item ->
                        TvTopSearchCard(
                            item = item,
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
            k == "category_grid" && shelf.items.isNotEmpty() -> {
                Column(
                    modifier = Modifier.padding(start = startPadding, end = endPadding),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val rows = remember(shelf.items) { shelf.items.chunked(4) }
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            for (item in rowItems) {
                                TvCategoryCard(
                                    item = item,
                                    onClick = { onOpenLockup(item) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            k == "brick" && shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_brick_${it.id}_$idx" }, contentType = { _, _ -> "brick" }) { _, item ->
                        TvExpressiveCard(
                            item = item,
                            forceWide = true,
                            onFocused = { onItemFocused?.invoke(item) },
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
            k == "two_row_lockup" && shelf.items.isNotEmpty() -> {
                val columns = remember(shelf.items) { shelf.items.chunked(2) }
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(
                        items = columns,
                        key = { idx, pair -> "${shelf.id}_col_${pair.firstOrNull()?.id.orEmpty()}_$idx" },
                        contentType = { _, _ -> "two_row_col" },
                    ) { _, pair ->
                        val colWidth = if (pair.any { it.aspectRatio == "wide" }) TvMetrics.WideCardWidth else TvMetrics.SquareCardWidth
                        Column(
                            modifier = Modifier.width(colWidth),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            for (item in pair) {
                                TvExpressiveCard(
                                    item = item,
                                    fixedWidth = false,
                                    onFocused = { onItemFocused?.invoke(item) },
                                    onClick = { onOpenLockup(item) },
                                )
                            }
                        }
                    }
                }
            }
            (k == "link_list" || k == "credit_category" || k == "concert_list") && shelf.items.isNotEmpty() -> {
                Column(
                    modifier = Modifier.padding(start = startPadding, end = endPadding),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    shelf.items.forEach { item ->
                        ListItem(
                            selected = false,
                            onClick = { onOpenLockup(item) },
                            headlineContent = {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = item.subtitle.takeIf { it.isNotBlank() }?.let { sub ->
                                {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
                            trailingContent = {
                                Icon(AmuseicIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            shape = ListItemDefaults.shape(TvShapes.ListItem),
                            colors = tvListItemColors(),
                        )
                    }
                }
            }
            shelf.items.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(
                        start = startPadding,
                        end = endPadding,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(TvMetrics.CardHorizontalSpacing),
                ) {
                    itemsIndexed(shelf.items, key = { idx, it -> "${shelf.id}_${it.id}_${it.title}_$idx" }, contentType = { _, _ -> "card" }) { _, item ->
                        TvExpressiveCard(
                            item = item,
                            forceCircle = k == "circle_lockup",
                            onFocused = { onItemFocused?.invoke(item) },
                            onClick = { onOpenLockup(item) },
                        )
                    }
                }
            }
        }

        if (shelf.tracks.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = startPadding, end = endPadding),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                shelf.tracks.take(10).forEachIndexed { idx, track ->
                    TvTrackRow(
                        track = track,
                        index = idx + 1,
                        isPlaying = track.id.isNotBlank() && track.id == currentTrackId,
                        isDownloaded = track.id in downloadedTrackIds || track.catalogId in downloadedTrackIds,
                        onClick = { onPlayTrack(track, shelf.tracks) },
                        onMoreClick = onOpenTrackMenu?.let { cb -> { cb(track) } },
                    )
                }
            }
        }
    }
}

@Composable
internal fun TvExpressiveCard(
    item: LockupUi,
    modifier: Modifier = Modifier,
    fixedWidth: Boolean = true,
    forceWide: Boolean = false,
    forceCircle: Boolean = false,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val isArtist = forceCircle || isTvCircularKind(item.kind)
    val isWide = !isArtist && (forceWide ||
        isMusicVideoKind(item.kind) ||
        item.aspectRatio.equals("16:9", ignoreCase = true) ||
        item.aspectRatio.contains("wide", ignoreCase = true))
    val cardWidth = when {
        isArtist -> 136.dp
        isWide -> TvMetrics.WideCardWidth
        else -> TvMetrics.SquareCardWidth
    }
    val cardShape: Shape = if (isArtist) CircleShape else TvShapes.Card
    val focusedCardShape: Shape = if (isArtist) CircleShape else TvShapes.CardFocused
    val artBg = parseHexColor(item.bgColor, palette.surfaceHigh)

    StandardCardContainer(
        modifier = if (fixedWidth) modifier.width(cardWidth) else modifier,
        imageCard = { interactionSource ->
            Card(
                onClick = guardedClick,
                onLongClick = resolvedLongClick,
                interactionSource = interactionSource,
                modifier = Modifier
                    .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
                    .tvMenuKeyAction(resolvedLongClick),
                shape = CardDefaults.shape(shape = cardShape, focusedShape = focusedCardShape),
                scale = CardDefaults.scale(focusedScale = 1.04f),
                border = CardDefaults.border(
                    border = Border.None,
                    focusedBorder = Border(
                        border = BorderStroke(2.5.dp, palette.focusBorder),
                        shape = focusedCardShape,
                    ),
                ),
                glow = CardDefaults.glow(
                    focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 10.dp),
                ),
                colors = CardDefaults.colors(containerColor = artBg),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (isWide) 16f / 9f else 1f)
                        .background(artBg),
                ) {
                    val imageUrl = if (isWide) {
                        item.heroArtworkUrl.ifBlank { item.artworkUrl }
                    } else {
                        item.artworkUrl.ifBlank { item.heroArtworkUrl }
                    }
                    if (imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isArtist) AmuseicIcons.Artists else AmuseicIcons.Songs,
                                contentDescription = null,
                                tint = palette.onSurfaceVariant,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                }
            }
        },
        title = {
            if (!item.hideTitle) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 2.dp, end = 2.dp),
                    horizontalArrangement = if (isArtist) Arrangement.Center else Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.onSurface,
                        textAlign = if (isArtist) TextAlign.Center else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit && !isArtist) {
                        Spacer(Modifier.width(4.dp))
                        TvExplicitBadge()
                    }
                }
            }
        },
        subtitle = {
            if (!isArtist && item.subtitle.isNotBlank() && !item.hideTitle) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 2.dp),
                )
            }
        },
    )
}

@Composable
private fun TvHeroShelfCard(
    item: LockupUi,
    animatedArtEnabled: Boolean,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val reducedMotion = LocalReducedMotion.current
    val aspect = if (item.aspectRatio == "super_hero_wide") 22f / 9f else 68f / 39f
    val imageUrl = item.heroArtworkUrl.ifBlank { item.artworkUrl }
    val hasOverlayGradient = item.showLegibilityGradient || item.description.isNotBlank()
    val showThumb = item.artworkUrl.isNotBlank() && item.heroArtworkUrl.isNotBlank()
    val heroShape = TvShapes.Hero
    val artBg = parseHexColor(item.bgColor, palette.surfaceHigh)

    Column(
        modifier = Modifier.width(340.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (item.eyebrow.isNotBlank()) {
            Text(
                text = item.eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = palette.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Card(
            onClick = guardedClick,
            onLongClick = resolvedLongClick,
            modifier = Modifier
                .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
                .tvMenuKeyAction(resolvedLongClick),
            shape = CardDefaults.shape(shape = heroShape, focusedShape = TvShapes.HeroFocused),
            scale = CardDefaults.scale(focusedScale = 1.04f),
            border = CardDefaults.border(
                border = Border.None,
                focusedBorder = Border(BorderStroke(2.5.dp, palette.focusBorder), shape = TvShapes.HeroFocused),
            ),
            glow = CardDefaults.glow(
                focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 14.dp),
            ),
            colors = CardDefaults.colors(containerColor = artBg),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .background(artBg),
            ) {
                if (imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                val heroVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                if (animatedArtEnabled && !reducedMotion && heroVideoUrl.isNotBlank()) {
                    AnimatedArtworkVideo(
                        videoUrl = heroVideoUrl,
                        isPlaying = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (hasOverlayGradient) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC8000000)))),
                    )
                }
                if (item.description.isNotBlank() || showThumb) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (item.description.isNotBlank()) {
                            Text(
                                text = item.description,
                                color = Color.White.copy(alpha = 0.94f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (showThumb) {
                            AsyncImage(
                                model = resizedArtworkUrl(item.artworkUrl, 192),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(artBg),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tvPowerSwooshChinColor(bgHex: String): Color {
    if (bgHex.isBlank()) return Color(0xFF2C2C2E)
    val c = parseHexColor(bgHex, Color(0xFF2C2C2E))
    val lum = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    val factor = when {
        lum > 0.42f -> 1f / 2.2f
        lum > 0.25f -> 1f / 1.55f
        else -> 1f / 1.15f
    }
    return Color(
        red = (c.red * factor).coerceIn(0f, 1f),
        green = (c.green * factor).coerceIn(0f, 1f),
        blue = (c.blue * factor).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

@Composable
private fun TvPowerSwooshCard(
    item: LockupUi,
    animatedArtEnabled: Boolean,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val reducedMotion = LocalReducedMotion.current
    val isTall = item.aspectRatio == "tall" && (item.heroArtworkUrl.isNotBlank() || item.videoUrl.isNotBlank())
    val chinBg = tvPowerSwooshChinColor(item.bgColor)
    val swooshShape = TvShapes.Hero

    Card(
        onClick = guardedClick,
        onLongClick = resolvedLongClick,
        modifier = Modifier
            .width(216.dp)
            .height(292.dp)
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .tvMenuKeyAction(resolvedLongClick),
        shape = CardDefaults.shape(shape = swooshShape, focusedShape = TvShapes.HeroFocused),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(2.5.dp, palette.focusBorder), shape = TvShapes.HeroFocused),
        ),
        glow = CardDefaults.glow(
            focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 14.dp),
        ),
        colors = CardDefaults.colors(containerColor = chinBg),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(chinBg)) {
            if (isTall) {
                val fgColor = parseHexColor(item.textColor, Color.White)
                AsyncImage(
                    model = item.heroArtworkUrl.ifBlank { item.artworkUrl },
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val tallVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                if (animatedArtEnabled && !reducedMotion && tallVideoUrl.isNotBlank()) {
                    AnimatedArtworkVideo(
                        videoUrl = tallVideoUrl,
                        isPlaying = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (item.eyebrow.isNotBlank()) {
                        Text(
                            text = item.eyebrow.uppercase(),
                            color = fgColor.copy(alpha = 0.80f),
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.hideTitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = item.title,
                                color = fgColor,
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (item.isExplicit) TvExplicitBadge(onDarkBackdrop = true)
                        }
                    }
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            color = fgColor.copy(alpha = 0.86f),
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .background(parseHexColor(item.bgColor, palette.surfaceHigh)),
                    ) {
                        AsyncImage(
                            model = item.artworkUrl.ifBlank { item.heroArtworkUrl },
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        val squareVideoUrl = item.videoUrl.ifBlank { item.videoUrlMobile }
                        if (animatedArtEnabled && !reducedMotion && squareVideoUrl.isNotBlank()) {
                            AnimatedArtworkVideo(
                                videoUrl = squareVideoUrl,
                                isPlaying = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(chinBg)
                            .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color(0x38000000))))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (item.eyebrow.isNotBlank()) {
                                Text(
                                    text = item.eyebrow.uppercase(),
                                    color = Color(0xD9FFFFFF),
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!item.hideTitle) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = item.title,
                                        color = Color.White,
                                        fontSize = 14.5.sp,
                                        lineHeight = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (item.isExplicit) TvExplicitBadge(onDarkBackdrop = true)
                                }
                            }
                            if (item.subtitle.isNotBlank()) {
                                Text(
                                    text = item.subtitle,
                                    color = Color(0xD8FFFFFF),
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLatestReleaseCard(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val shape = TvShapes.Card
    Surface(
        onClick = guardedClick,
        onLongClick = resolvedLongClick,
        modifier = modifier
            .fillMaxWidth()
            .tvMenuKeyAction(resolvedLongClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surface,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, palette.focusBorder), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AsyncImage(
                model = resizedArtworkUrl(item.artworkUrl, 300),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(parseHexColor(item.bgColor, palette.surfaceHigh)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.eyebrow.isNotBlank()) {
                    Text(
                        text = item.eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) TvExplicitBadge()
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = AmuseicIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TvConcertPosterCard(
    item: LockupUi,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val bg = parseHexColor(item.bgColor, Color(0xFF1C1C1E))
    val imageUrl = item.heroArtworkUrl.ifBlank { item.artworkUrl }
    val posterShape = RoundedCornerShape(24.dp)

    Card(
        onClick = guardedClick,
        onLongClick = resolvedLongClick,
        modifier = Modifier
            .width(204.dp)
            .height(274.dp)
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .tvMenuKeyAction(resolvedLongClick),
        shape = CardDefaults.shape(shape = posterShape, focusedShape = posterShape),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(2.5.dp, palette.focusBorder), shape = posterShape),
        ),
        glow = CardDefaults.glow(
            focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 12.dp),
        ),
        colors = CardDefaults.colors(containerColor = bg),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(bg)) {
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.56f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.45f to bg.copy(alpha = 0.85f),
                            1.0f to bg.copy(alpha = 0.96f),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvTopSearchCard(
    item: LockupUi,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    val localMenu = LocalTvLockupMenuAction.current
    val (guardedClick, resolvedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onLongClick ?: localMenu?.let { cb -> { cb(item) } },
    )
    val isArtist = isTvCircularKind(item.kind)
    val kindLabel = when (item.kind) {
        "songs", "library-songs" -> "Song"
        "albums", "library-albums" -> "Album"
        "artists", "library-artists" -> "Artist"
        "playlists", "library-playlists" -> "Playlist"
        "music-videos" -> "Music Video"
        "stations" -> "Station"
        else -> ""
    }
    val meta = listOf(kindLabel, item.subtitle).filter { it.isNotBlank() }.joinToString(" · ")
    val shape = TvShapes.Card

    Surface(
        onClick = guardedClick,
        onLongClick = resolvedLongClick,
        modifier = Modifier
            .width(276.dp)
            .tvMenuKeyAction(resolvedLongClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surfaceHigh,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, palette.focusBorder), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = resizedArtworkUrl(item.artworkUrl, 192),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(if (isArtist) CircleShape else RoundedCornerShape(12.dp))
                    .background(parseHexColor(item.bgColor, palette.surface)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) TvExplicitBadge()
                }
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TvCategoryCard(
    item: LockupUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalTvPalette.current
    val bg = parseHexColor(item.bgColor, palette.surfaceHigh)
    val cardShape = TvShapes.Card
    val focusedCardShape = TvShapes.CardFocused
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape = cardShape, focusedShape = focusedCardShape),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(2.5.dp, palette.focusBorder), shape = focusedCardShape),
        ),
        glow = CardDefaults.glow(
            focusedGlow = Glow(elevationColor = palette.focusGlow, elevation = 12.dp),
        ),
        colors = CardDefaults.colors(containerColor = bg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 0.62f)
                .background(bg),
        ) {
            if (item.artworkUrl.isNotBlank()) {
                AsyncImage(
                    model = item.artworkUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.42f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.66f),
                        ),
                    ),
            )
            Text(
                text = item.title,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall.copy(lineHeight = 17.sp),
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
internal fun TvTrackRow(
    track: TrackUi,
    index: Int,
    isPlaying: Boolean,
    isDownloaded: Boolean = false,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    var isFocused by remember { mutableStateOf(false) }
    val (guardedClick, guardedLongClick) = rememberLongClickGuardedActions(
        onClick = onClick,
        onLongClick = onMoreClick,
    )
    val shape = TvShapes.ListItem
    val focusedShape = TvShapes.ListItemFocused

    Surface(
        onClick = guardedClick,
        onLongClick = guardedLongClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvMenuKeyAction(onMoreClick),
        shape = ClickableSurfaceDefaults.shape(shape = shape, focusedShape = focusedShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPlaying) palette.primaryContainer.copy(alpha = if (palette.isDark) 0.42f else 0.55f) else Color.Transparent,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.surfaceHigh,
            focusedContentColor = palette.onSurface,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(1.5.dp, palette.focusBorder.copy(alpha = 0.72f)), shape = focusedShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val thumbShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .then(
                        if (isFocused) {
                            Modifier.border(2.dp, palette.focusBorder, thumbShape)
                        } else {
                            Modifier
                        },
                    )
                    .padding(if (isFocused) 2.dp else 0.dp)
                    .clip(RoundedCornerShape(if (isFocused) 8.dp else 10.dp))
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
                    Text(
                        text = index.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.onSurfaceVariant,
                    )
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        TvPlayingEqualizerBars(
                            color = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isFocused || isPlaying) FontWeight.Bold else FontWeight.Medium,
                        color = if (isPlaying) palette.primary else palette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.isExplicit) TvExplicitBadge()
                    if (isDownloaded) {
                        Icon(
                            imageVector = AmuseicIcons.Downloaded,
                            contentDescription = "Downloaded",
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (track.durationMs > 0L) {
                Text(
                    text = formatDurationMs(track.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun tvListItemColors(selectedHighlight: Boolean = false) = ListItemDefaults.colors(
    containerColor = LocalTvPalette.current.surface,
    contentColor = LocalTvPalette.current.onSurface,
    focusedContainerColor = LocalTvPalette.current.focusContainer,
    focusedContentColor = LocalTvPalette.current.onFocusContainer,
    selectedContainerColor = if (selectedHighlight) {
        LocalTvPalette.current.primaryContainer
    } else {
        LocalTvPalette.current.surfaceHigh
    },
    selectedContentColor = if (selectedHighlight) {
        LocalTvPalette.current.onPrimaryContainer
    } else {
        LocalTvPalette.current.onSurface
    },
    focusedSelectedContainerColor = LocalTvPalette.current.focusContainer,
    focusedSelectedContentColor = LocalTvPalette.current.onFocusContainer,
)

@Composable
internal fun TvExpressiveWavySeekBar(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.28f),
    badgeLabel: String = "",
    onBadgeClick: (() -> Unit)? = null,
) {
    TvExpressiveWavySeekBarImpl(
        positionMs = positionMsFlow.value,
        positionMsFlow = positionMsFlow,
        durationMs = durationMs,
        isPlaying = isPlaying,
        onSeekMs = onSeekMs,
        modifier = modifier,
        isLoading = isLoading,
        activeColor = activeColor,
        inactiveColor = inactiveColor,
        badgeLabel = badgeLabel,
        onBadgeClick = onBadgeClick,
    )
}

@Composable
internal fun TvExpressiveWavySeekBar(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.28f),
    badgeLabel: String = "",
    onBadgeClick: (() -> Unit)? = null,
) {
    TvExpressiveWavySeekBarImpl(
        positionMs = positionMs,
        positionMsFlow = null,
        durationMs = durationMs,
        isPlaying = isPlaying,
        onSeekMs = onSeekMs,
        modifier = modifier,
        isLoading = isLoading,
        activeColor = activeColor,
        inactiveColor = inactiveColor,
        badgeLabel = badgeLabel,
        onBadgeClick = onBadgeClick,
    )
}

@Composable
private fun TvExpressiveWavySeekBarImpl(
    positionMs: Long,
    positionMsFlow: StateFlow<Long>?,
    durationMs: Long,
    isPlaying: Boolean,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.28f),
    badgeLabel: String = "",
    onBadgeClick: (() -> Unit)? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val activelyPlaying = isPlaying && !isLoading
    var focused by remember { mutableStateOf(false) }
    var pendingSeekMs by remember(durationMs) { mutableLongStateOf(-1L) }
    var lastSeekStepAtMs by remember(durationMs) { mutableLongStateOf(0L) }
    val interpolatedPosMsState = remember(durationMs) { mutableLongStateOf(positionMs) }
    LaunchedEffect(lastSeekStepAtMs) {
        if (lastSeekStepAtMs > 0L) {
            delay(500L)
            pendingSeekMs = -1L
        }
    }
    if (positionMsFlow != null) {
        LaunchedEffect(positionMsFlow, durationMs, activelyPlaying, pendingSeekMs) {
            positionMsFlow.collectLatest { rawPos ->
                val basePos = rawPos.coerceAtLeast(0L)
                interpolatedPosMsState.longValue = basePos
                if (activelyPlaying && pendingSeekMs < 0L) {
                    val anchorWall = android.os.SystemClock.elapsedRealtime()
                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                    while (true) {
                        delay(120L)
                        val elapsed = (android.os.SystemClock.elapsedRealtime() - anchorWall).coerceAtLeast(0L)
                        interpolatedPosMsState.longValue = (basePos + elapsed).coerceIn(0L, maxPos)
                    }
                }
            }
        }
    } else {
        LaunchedEffect(positionMs, durationMs, activelyPlaying, pendingSeekMs) {
            val basePos = positionMs.coerceAtLeast(0L)
            interpolatedPosMsState.longValue = basePos
            if (activelyPlaying && pendingSeekMs < 0L) {
                val anchorWall = android.os.SystemClock.elapsedRealtime()
                val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                while (true) {
                    delay(120L)
                    val elapsed = (android.os.SystemClock.elapsedRealtime() - anchorWall).coerceAtLeast(0L)
                    interpolatedPosMsState.longValue = (basePos + elapsed).coerceIn(0L, maxPos)
                }
            }
        }
    }
    fun currentEffectivePosMs(): Long = if (pendingSeekMs >= 0L) pendingSeekMs else interpolatedPosMsState.longValue
    fun stepSeek(deltaMs: Long) {
        val next = (currentEffectivePosMs() + deltaMs).coerceIn(0L, durationMs)
        pendingSeekMs = next
        interpolatedPosMsState.longValue = next
        lastSeekStepAtMs = android.os.SystemClock.elapsedRealtime()
        onSeekMs(next)
    }

    val waveAmplitudeState = animateFloatAsState(
        targetValue = if (activelyPlaying && !reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tvWavyAmp",
    )
    val thumbScaleState = animateFloatAsState(
        targetValue = if (focused && !reducedMotion) 1.32f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tvThumbScale",
    )
    val phaseState = if (reducedMotion || !activelyPlaying) {
        null
    } else {
        val infinite = rememberInfiniteTransition(label = "tvWavyPhase")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "tvWavyPhaseVal",
        )
    }
    val wavePath = remember { Path() }
    val displayedSec by remember(durationMs) {
        derivedStateOf { currentEffectivePosMs() / 1000L }
    }
    val displayedMs = displayedSec * 1000L
    val displayedProgress = if (durationMs > 0L) {
        (displayedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val remainingMs = (durationMs - displayedMs).coerceAtLeast(0L)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            onClick = {},
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Playback position"
                    progressBarRangeInfo = ProgressBarRangeInfo(displayedProgress, 0f..1f)
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown || durationMs <= 0L) return@onPreviewKeyEvent false
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            stepSeek(+10_000L)
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            stepSeek(-10_000L)
                            true
                        }
                        AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            stepSeek(+15_000L)
                            true
                        }
                        AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                            stepSeek(-15_000L)
                            true
                        }
                        else -> false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(TvShapes.Pill),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.White.copy(alpha = 0.14f),
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                    shape = TvShapes.Pill,
                ),
            ),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .padding(horizontal = 10.dp),
            ) {
                val w = size.width
                val cy = size.height / 2f
                val thumbW = (4.5.dp.toPx()) * (if (focused) 1.15f else 1f)
                val thumbH = 14.dp.toPx() * thumbScaleState.value
                val trackStroke = (if (focused) 4.dp else 3.2.dp).toPx()
                val pad = thumbW
                val usableW = (w - pad * 2f).coerceAtLeast(1f)
                val progress = if (durationMs > 0L) {
                    (currentEffectivePosMs().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val thumbX = pad + usableW * progress
                val gap = 6.dp.toPx()
                val phase = phaseState?.value ?: 0f

                val inactiveStart = (thumbX + gap).coerceAtMost(w - pad)
                if (inactiveStart < w - pad) {
                    drawLine(
                        color = inactiveColor,
                        start = Offset(inactiveStart, cy),
                        end = Offset(w - pad, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }

                val activeEnd = (thumbX - gap).coerceAtLeast(pad)
                if (activeEnd > pad) {
                    val maxAmpPx = 3.0.dp.toPx() * waveAmplitudeState.value
                    val wavelengthPx = 22.dp.toPx()
                    wavePath.reset()
                    val stepPx = 2.dp.toPx()
                    var x = pad
                    var first = true
                    while (x <= activeEnd) {
                        val distFromEnd = (activeEnd - x).coerceAtLeast(0f)
                        val edgeFade = (distFromEnd / 12.dp.toPx()).coerceIn(0f, 1f)
                        val angle = ((x - pad) / wavelengthPx) * (2.0 * PI).toFloat() - phase
                        val y = cy + sin(angle) * maxAmpPx * edgeFade
                        if (first) {
                            wavePath.moveTo(x, y)
                            first = false
                        } else {
                            wavePath.lineTo(x, y)
                        }
                        x += stepPx
                    }
                    wavePath.lineTo(activeEnd, cy)
                    drawPath(
                        path = wavePath,
                        color = activeColor,
                        style = Stroke(width = trackStroke, cap = StrokeCap.Round),
                    )
                }

                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(thumbX - thumbW / 2f, cy - thumbH / 2f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDurationMs(displayedMs),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = activeColor.copy(alpha = 0.85f),
            )
            if (focused) {
                Text(
                    text = "◀ / ▶  Seek 10s",
                    style = MaterialTheme.typography.labelMedium,
                    color = activeColor,
                )
            } else if (badgeLabel.isNotBlank() && onBadgeClick != null) {
                TvQualityPill(label = badgeLabel, onClick = onBadgeClick)
            }
            Text(
                text = if (durationMs > 0L) "-${formatDurationMs(remainingMs)}" else "0:00",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = activeColor.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
internal fun TvDpadTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) palette.focusBorder else palette.outline,
        label = "tvFieldBorder",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) palette.surfaceHighest else palette.surfaceHigh,
        label = "tvFieldBg",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isFocused) 2.dp else 1.dp,
        label = "tvFieldBorderW",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvShapes.Control)
            .background(bgColor)
            .border(borderWidth, borderColor, TvShapes.Control)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_ENTER)
                ) {
                    runCatching { focusRequester.requestFocus() }
                    keyboard?.show()
                    false
                } else {
                    false
                }
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = MaterialTheme.typography.titleMedium.copy(color = palette.onSurface),
            cursorBrush = SolidColor(palette.primary),
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onSearch = { onAction?.invoke() },
                onDone = { onAction?.invoke() },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused },
            decorationBox = { inner ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = if (isFocused) palette.primary else palette.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                }
            },
        )
    }
}

@Composable
internal fun TvDialogContainer(
    onDismiss: () -> Unit,
    width: Dp = 500.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalTvPalette.current
    val openedAtMs = remember { android.os.SystemClock.uptimeMillis() }
    var sawFreshConfirmDown by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(width)
                .onPreviewKeyEvent { keyEvent ->
                    val code = keyEvent.nativeKeyEvent.keyCode
                    val isConfirmKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        code == AndroidKeyEvent.KEYCODE_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_BUTTON_A
                    if (!isConfirmKey) return@onPreviewKeyEvent false
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            if (keyEvent.nativeKeyEvent.repeatCount > 0 ||
                                android.os.SystemClock.uptimeMillis() - openedAtMs < 180L
                            ) {
                                true
                            } else {
                                sawFreshConfirmDown = true
                                false
                            }
                        }
                        KeyEventType.KeyUp -> {
                            if (sawFreshConfirmDown) {
                                sawFreshConfirmDown = false
                                false
                            } else {
                                true
                            }
                        }
                        else -> false
                    }
                }
                .clip(TvShapes.Dialog)
                .background(palette.surfaceLow)
                .border(1.dp, palette.outline, TvShapes.Dialog)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
internal fun TvExplicitBadge(onDarkBackdrop: Boolean = false) {
    val palette = LocalTvPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (onDarkBackdrop) Color.White.copy(alpha = 0.24f) else palette.surfaceHighest)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = "E",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (onDarkBackdrop) Color.White else palette.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TvQualityPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAtmos = label.contains("Atmos", ignoreCase = true) ||
        label.contains("Dolby", ignoreCase = true) ||
        label.contains("Spatial", ignoreCase = true)
    val isLossless = label.contains("Lossless", ignoreCase = true)
    val pillShape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(pillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.14f),
            contentColor = Color.White.copy(alpha = 0.88f),
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF101117),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isAtmos || isLossless) {
                Icon(
                    painter = painterResource(
                        if (isAtmos) R.drawable.ic_badges_dolby_atmos else R.drawable.ic_badges_lossless,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(width = 16.dp, height = if (isAtmos) 11.dp else 10.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun TvCenteredMessage(
    title: String,
    message: String,
    isLoading: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(TvMetrics.ScreenHorizontalPadding)
            .then(if (actionLabel == null || onAction == null) Modifier.focusable() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isLoading) {
                ExpressiveLoadingIndicator(
                    color = palette.primary,
                    modifier = Modifier.size(40.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onSurface,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                TvPrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
internal fun TvDrawerNowPlayingCard(
    nowPlaying: NowPlayingUi,
    onClick: () -> Unit,
) {
    val palette = LocalTvPalette.current
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = TvShapes.Card, focusedShape = TvShapes.CardFocused),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = palette.surfaceHigh,
            contentColor = palette.onSurface,
            focusedContainerColor = palette.focusContainer,
            focusedContentColor = palette.onFocusContainer,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, palette.primary.copy(alpha = 0.28f)), shape = TvShapes.Card),
            focusedBorder = Border(BorderStroke(2.dp, palette.focusBorder), shape = TvShapes.CardFocused),
        ),
    ) {
        Row(
            modifier = Modifier
                .width(220.dp)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = resizedArtworkUrl(nowPlaying.track.artworkUrl, 192),
                contentDescription = nowPlaying.track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            val statusLabel = when {
                nowPlaying.isLoading -> "LOADING…"
                nowPlaying.isPlaying -> "NOW PLAYING"
                else -> "PAUSED"
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primary,
                    maxLines = 1,
                )
                Text(
                    text = nowPlaying.track.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (nowPlaying.track.artist.isNotBlank()) {
                    Text(
                        text = nowPlaying.track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (nowPlaying.isLoading) {
                ExpressiveLoadingIndicator(
                    color = palette.primary,
                    modifier = Modifier.size(20.dp),
                )
            } else if (nowPlaying.isPlaying) {
                TvPlayingEqualizerBars(
                    color = palette.primary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Icon(
                    imageVector = AmuseicIcons.Play,
                    contentDescription = statusLabel,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun TvPlayingEqualizerBars(
    color: Color,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val reducedMotion = LocalReducedMotion.current
    val shouldAnimate = animated && !reducedMotion

    val transition = if (shouldAnimate) rememberInfiniteTransition(label = "tvPlayingEq") else null
    val bar1State = transition?.animateFloat(
        initialValue = 0.24f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eqBar1",
    )
    val bar2State = transition?.animateFloat(
        initialValue = 0.96f,
        targetValue = 0.26f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 410, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eqBar2",
    )
    val bar3State = transition?.animateFloat(
        initialValue = 0.34f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 610, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eqBar3",
    )

    Canvas(
        modifier = modifier.semantics { contentDescription = "Playing" },
    ) {
        val w = size.width
        val h = size.height
        val gap = w * 0.16f
        val barW = ((w - gap * 2f) / 3f).coerceAtLeast(1.5f)
        val radius = CornerRadius(barW / 2f, barW / 2f)
        val b1 = bar1State?.value ?: 0.55f
        val b2 = bar2State?.value ?: 0.95f
        val b3 = bar3State?.value ?: 0.68f
        for (idx in 0 until 3) {
            val frac = when (idx) {
                0 -> b1
                1 -> b2
                else -> b3
            }
            val barH = (h * frac.coerceIn(0.18f, 1f)).coerceAtLeast(barW)
            val left = idx * (barW + gap)
            val top = h - barH
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barW, barH),
                cornerRadius = radius,
            )
        }
    }
}
