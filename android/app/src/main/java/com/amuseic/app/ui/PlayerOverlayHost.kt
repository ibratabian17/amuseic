package com.amuseic.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.CastStateUi
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.PlayerSheetMode
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.tv.TvNowPlayingScreen
import com.amuseic.app.tv.TvSleepTimerDialog
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.player.NowPlayingSheet
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv
import kotlin.math.roundToInt

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private class MorphRectShape(
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float,
    private val cornerRadiusPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val l = left.coerceIn(0f, size.width)
        val t = top.coerceIn(0f, size.height)
        val r = right.coerceIn(l, size.width)
        val b = bottom.coerceIn(t, size.height)
        return Outline.Rounded(
            RoundRect(
                left = l,
                top = t,
                right = r,
                bottom = b,
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
            ),
        )
    }
}

@Immutable
internal data class PlayerOverlayState(
    val nowPlaying: NowPlayingUi?,
    val queue: List<TrackUi>,
    val playbackHistory: List<TrackUi>,
    val cast: CastStateUi,
    val sing: SingUi,
    val settings: SettingsUi,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerOverlayHost(
    state: PlayerOverlayState,
    viewModel: AmuseicViewModel,
    isPlayerExpanded: Boolean,
    isDraggingPlayer: Boolean,
    expandProgressProvider: () -> Float,
    rootMaxWidth: Dp,
    rootWidthPx: Float,
    rootHeightPx: Float,
    morphBounds: PlayerMorphBounds?,
    onFullArtworkBoundsChanged: (Rect) -> Unit,
    onCollapseDragStart: () -> Unit,
    onCollapseDrag: (Float) -> Unit,
    onCollapseDragEnd: (Float) -> Unit,
) {
    val nowPlaying = state.nowPlaying
    if (LocalIsTv.current) {
        var showSleepTimer by rememberSaveable { mutableStateOf(false) }
        val isVideoActive = nowPlaying != null &&
            (nowPlaying.videoUrl.isNotBlank() || (nowPlaying.isVideo && nowPlaying.isLoading))
        var lastNowPlaying by remember { mutableStateOf(nowPlaying) }
        if (nowPlaying != null) lastNowPlaying = nowPlaying
        val showTvNowPlaying = isPlayerExpanded && nowPlaying != null && !isVideoActive
        val reducedMotion = state.settings.reducedMotion
        AnimatedVisibility(
            visible = showTvNowPlaying,
            enter = if (reducedMotion) {
                fadeIn()
            } else {
                fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260))
            },
            exit = if (reducedMotion) {
                fadeOut()
            } else {
                fadeOut(tween(200)) + scaleOut(targetScale = 0.97f, animationSpec = tween(200))
            },
        ) {
            val activeNp = nowPlaying ?: lastNowPlaying
            if (activeNp != null) {
                TvNowPlayingScreen(
                    nowPlaying = activeNp,
                    positionMsFlow = viewModel.positionMs,
                    queue = state.queue,
                    history = state.playbackHistory,
                    settings = state.settings,
                    sing = state.sing,
                    cast = state.cast,
                    onSelectMode = viewModel::setPlayerSheetMode,
                    onTogglePlay = viewModel::togglePlay,
                    onNext = viewModel::nextTrack,
                    onPrevious = viewModel::previousTrack,
                    onSeekMs = viewModel::seekMs,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeat,
                    onToggleAutoplay = viewModel::toggleAutoplay,
                    onToggleFavorite = {
                        val t = activeNp.track
                        viewModel.toggleFavorite(t.kind, t.id, t.isFavorited)
                    },
                    onToggleTranslation = viewModel::toggleLyricsTranslation,
                    onToggleTransliteration = viewModel::toggleLyricsTransliteration,
                    onToggleSing = viewModel::toggleSingMode,
                    onSetSingVocalLevel = viewModel::setSingVocalLevel,
                    onPlayQueueIndex = viewModel::playQueueIndex,
                    onRemoveQueueItem = viewModel::removeQueueItem,
                    onMoveQueueItem = viewModel::moveQueueItem,
                    onClearQueue = viewModel::clearQueue,
                    onPlayHistoryTrack = { track -> viewModel.playTrack(track, state.playbackHistory) },
                    onClearHistory = viewModel::clearHistory,
                    onOpenTrackMenu = { viewModel.openTrackMenu(activeNp.track) },
                    onOpenSleepTimer = { showSleepTimer = true },
                    onOpenCast = { viewModel.setCastSheetVisible(true) },
                    onOpenAudioSettings = {
                        viewModel.setPlayerExpanded(false)
                        viewModel.navigateTo("/settings/audio")
                    },
                    onArtistClick = if (viewModel.canNavigateToArtist(activeNp.track)) {
                        {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateToArtist(activeNp.track)
                        }
                    } else {
                        null
                    },
                    onAlbumClick = if (viewModel.canNavigateToAlbum(activeNp.track)) {
                        {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateToAlbum(activeNp.track)
                        }
                    } else {
                        null
                    },
                    onClose = { viewModel.setPlayerExpanded(false) },
                )
            }
        }
        if (showSleepTimer) {
            TvSleepTimerDialog(
                currentMinutes = nowPlaying?.sleepTimerMinutes,
                onSelect = viewModel::setSleepTimer,
                onDismiss = { showSleepTimer = false },
            )
        }
        return
    }
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    if (nowPlaying != null) {
        val expandP = expandProgressProvider().coerceIn(0f, 1f)
        val miniPlayerRect = morphBounds?.miniPlayerRect ?: Rect.Zero
        val miniArtworkRect = morphBounds?.miniArtworkRect ?: Rect.Zero
        val fullArtworkRect = morphBounds?.fullArtworkRect ?: Rect.Zero
        val isSheetVisible = isPlayerExpanded || expandP > 0.001f
        val defaultStartRect = Rect(
            left = with(density) { 16.dp.toPx() },
            top = (rootHeightPx - with(density) { 152.dp.toPx() }).coerceAtLeast(0f),
            right = (rootWidthPx - with(density) { 16.dp.toPx() }).coerceAtLeast(1f),
            bottom = (rootHeightPx - with(density) { 88.dp.toPx() }).coerceAtLeast(1f),
        )
        val startRect = if (!miniPlayerRect.isEmpty) miniPlayerRect else defaultStartRect
        val curLeft = lerpFloat(startRect.left, 0f, expandP)
        val curTop = lerpFloat(startRect.top, 0f, expandP)
        val curRight = lerpFloat(startRect.right, rootWidthPx, expandP)
        val curBottom = lerpFloat(startRect.bottom, rootHeightPx, expandP)
        val curCornerPx = lerpFloat(with(density) { 28.dp.toPx() }, 0f, expandP)
        val isMorphing = isSheetVisible && (expandP < 0.999f || isDraggingPlayer)
        val hasTallAnimatedArt = state.settings.animatedArt &&
            !state.settings.reducedMotion &&
            nowPlaying.tallVideoUrl.isNotBlank()
        val isCompactArtMode = nowPlaying.sheetMode == PlayerSheetMode.Lyrics ||
            nowPlaying.sheetMode == PlayerSheetMode.Queue
        val isTallHeroMode = nowPlaying.sheetMode == PlayerSheetMode.Artwork && hasTallAnimatedArt
        val shouldMorphArtwork = isMorphing &&
            expandP > 0.001f && expandP < 0.995f &&
            nowPlaying.track.artworkUrl.isNotBlank()

        val containerBackdrop = lerp(
            scheme.surfaceContainerHigh,
            Color(0xFF0C0C12),
            expandP,
        )
        val sheetAlpha = ((expandP - 0.15f) / 0.85f).coerceIn(0f, 1f)
        val sheetTranslationY = if (isMorphing) curTop * 0.45f else 0f
        val miniGhostAlpha = (1f - expandP * 2.6f).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!isSheetVisible) {
                        Modifier.layout { measurable, constraints ->
                            measurable.measure(constraints)
                            layout(0, 0) {}
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (isMorphing) {
                            shape = MorphRectShape(
                                left = curLeft,
                                top = curTop,
                                right = curRight,
                                bottom = curBottom,
                                cornerRadiusPx = curCornerPx,
                            )
                            clip = true
                            shadowElevation = with(density) { (4.dp + 12.dp * expandP).toPx() }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(containerBackdrop),
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (isMorphing) sheetAlpha else 1f
                            translationY = sheetTranslationY
                        },
                ) {
                    NowPlayingSheet(
                        nowPlaying = nowPlaying,
                        positionMsFlow = viewModel.positionMs,
                        queue = state.queue,
                        history = state.playbackHistory,
                        cast = state.cast,
                        sing = state.sing,
                        lyricsFontSize = state.settings.lyricsFontSize,
                        lyricsBlurInactive = state.settings.lyricsBlurInactive,
                        lyricsOfflineRomanization = state.settings.lyricsOfflineRomanization,
                        lyricsRelaxScroll = state.settings.lyricsRelaxScroll,
                        lyricsLargerTextMode = state.settings.lyricsLargerTextMode,
                        lyricsCompactPronunciation = state.settings.lyricsCompactPronunciation,
                        lyricsPronounceLatinWords = state.settings.lyricsPronounceLatinWords,
                        reducedMotion = state.settings.reducedMotion,
                        animatedArt = state.settings.animatedArt,
                        onCollapse = { viewModel.setPlayerExpanded(false) },
                        onTogglePlay = viewModel::togglePlay,
                        onNext = viewModel::nextTrack,
                        onPrevious = viewModel::previousTrack,
                        onSeek = viewModel::seekToFraction,
                        onSeekMs = viewModel::seekMs,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeat,
                        onToggleAutoplay = viewModel::toggleAutoplay,
                        onToggleTranslation = viewModel::toggleLyricsTranslation,
                        onToggleTransliteration = viewModel::toggleLyricsTransliteration,
                        onSetSleepTimer = viewModel::setSleepTimer,
                        onOpenCast = { viewModel.setCastSheetVisible(true) },
                        onToggleSing = viewModel::toggleSingMode,
                        onSetSingVocalLevel = viewModel::setSingVocalLevel,
                        onSelectMode = viewModel::setPlayerSheetMode,
                        onPlayQueueIndex = viewModel::playQueueIndex,
                        onRemoveQueueItem = viewModel::removeQueueItem,
                        onMoveQueueItem = viewModel::moveQueueItem,
                        onClearQueue = viewModel::clearQueue,
                        onClearHistory = viewModel::clearHistory,
                        onOpenLyricsSnippet = viewModel::openLyricsSnippet,
                        onPlayHistoryTrack = { track -> viewModel.playTrack(track, state.playbackHistory) },
                        onToggleFavorite = {
                            viewModel.toggleFavorite(
                                nowPlaying.track.kind,
                                nowPlaying.track.id,
                                nowPlaying.track.isFavorited,
                            )
                        },
                        onMoreClick = { viewModel.openTrackMenu(nowPlaying.track) },
                        onArtistClick = if (viewModel.canNavigateToArtist(nowPlaying.track)) {
                            { viewModel.navigateToArtist(nowPlaying.track) }
                        } else {
                            null
                        },
                        onAlbumClick = if (viewModel.canNavigateToAlbum(nowPlaying.track)) {
                            { viewModel.navigateToAlbum(nowPlaying.track) }
                        } else {
                            null
                        },
                        onOpenAudioSettings = {
                            viewModel.setPlayerExpanded(false)
                            viewModel.navigateTo("/settings/audio")
                        },
                        isVisible = isSheetVisible,
                        hideHeroArtworkForMorph = shouldMorphArtwork && !isTallHeroMode,
                        onHeroArtworkBoundsChanged = { rect ->
                            if (!rect.isEmpty) {
                                onFullArtworkBoundsChanged(rect.translate(0f, -sheetTranslationY))
                            }
                        },
                        onCollapseDragStart = onCollapseDragStart,
                        onCollapseDrag = onCollapseDrag,
                        onCollapseDragEnd = onCollapseDragEnd,
                    )
                }

                if (isMorphing && miniGhostAlpha > 0.01f) {
                    val ghostWidthDp = with(density) { (curRight - curLeft).coerceAtLeast(1f).toDp() }
                    val playBg = if (nowPlaying.isPlaying) scheme.primary else scheme.secondaryContainer
                    val playFg = if (nowPlaying.isPlaying) scheme.onPrimary else scheme.onSecondaryContainer
                    val playCorner = if (nowPlaying.isPlaying) 12.dp else 20.dp

                    Row(
                        modifier = Modifier
                            .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                            .width(ghostWidthDp)
                            .height(64.dp)
                            .padding(start = 10.dp, end = 8.dp, bottom = 2.dp)
                            .graphicsLayer { alpha = miniGhostAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (shouldMorphArtwork) {
                                Spacer(modifier = Modifier.size(44.dp))
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(colors.playerMissingArtworkBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = AmuseicIcons.Songs,
                                        contentDescription = null,
                                        tint = colors.playerMissingArtworkIcon,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = nowPlaying.track.title,
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (nowPlaying.track.artist.isNotBlank()) {
                                    Text(
                                        text = nowPlaying.track.artist,
                                        color = scheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(playCorner))
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                nowPlaying.isLoading -> ExpressiveLoadingIndicator(
                                    color = playFg,
                                    modifier = Modifier.size(20.dp),
                                )
                                nowPlaying.isPlaying -> Icon(
                                    imageVector = AmuseicIcons.Pause,
                                    contentDescription = null,
                                    tint = playFg,
                                    modifier = Modifier.size(20.dp),
                                )
                                else -> Icon(
                                    imageVector = AmuseicIcons.Play,
                                    contentDescription = null,
                                    tint = playFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AmuseicIcons.Next,
                                contentDescription = null,
                                tint = scheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                if (shouldMorphArtwork) {
                    val fallbackMiniArt = Rect(
                        left = startRect.left + with(density) { 10.dp.toPx() },
                        top = startRect.top + with(density) { 9.dp.toPx() },
                        right = startRect.left + with(density) { 54.dp.toPx() },
                        bottom = startRect.top + with(density) { 53.dp.toPx() },
                    )
                    val startArt = if (!miniArtworkRect.isEmpty) miniArtworkRect else fallbackMiniArt

                    val endArt = when {
                        isCompactArtMode -> {
                            val compactMaxPx = with(density) { 80.dp.toPx() }
                            if (!fullArtworkRect.isEmpty && fullArtworkRect.width <= compactMaxPx) {
                                fullArtworkRect
                            } else {
                                val compactLeft = with(density) { 24.dp.toPx() }
                                val compactTop = statusBarTopPx + with(density) { 34.dp.toPx() }
                                val compactSize = with(density) { 52.dp.toPx() }
                                Rect(
                                    left = compactLeft,
                                    top = compactTop,
                                    right = compactLeft + compactSize,
                                    bottom = compactTop + compactSize,
                                )
                            }
                        }
                        isTallHeroMode -> {
                            Rect(
                                left = 0f,
                                top = 0f,
                                right = rootWidthPx,
                                bottom = (rootWidthPx * 4f / 3f)
                                    .coerceAtMost(rootHeightPx * 0.78f)
                                    .coerceAtLeast(1f),
                            )
                        }
                        else -> {
                            val squareMinPx = with(density) { 120.dp.toPx() }
                            if (!fullArtworkRect.isEmpty && fullArtworkRect.width >= squareMinPx) {
                                fullArtworkRect
                            } else {
                                val defaultArtSizePx = with(density) {
                                    (rootMaxWidth - 48.dp).coerceAtMost(360.dp).toPx()
                                }
                                val topPx = (rootHeightPx * 0.14f).coerceAtLeast(with(density) { 72.dp.toPx() })
                                Rect(
                                    left = (rootWidthPx - defaultArtSizePx) / 2f,
                                    top = topPx,
                                    right = (rootWidthPx + defaultArtSizePx) / 2f,
                                    bottom = topPx + defaultArtSizePx,
                                )
                            }
                        }
                    }

                    val artLeft = lerpFloat(startArt.left, endArt.left, expandP)
                    val artTop = lerpFloat(startArt.top, endArt.top, expandP)
                    val artW = lerpFloat(startArt.width, endArt.width, expandP).coerceAtLeast(1f)
                    val artH = lerpFloat(startArt.height, endArt.height, expandP).coerceAtLeast(1f)
                    val endCornerDp = when {
                        isCompactArtMode -> 8f
                        isTallHeroMode -> 0f
                        else -> 28f
                    }
                    val endElevationDp = when {
                        isCompactArtMode -> 8f
                        isTallHeroMode -> 0f
                        else -> 24f
                    }
                    val artCorner = lerpFloat(12f, endCornerDp, expandP).dp
                    val artElevation = lerpFloat(0f, endElevationDp, expandP).dp
                    val artShape = RoundedCornerShape(artCorner)
                    val artAlpha = if (isTallHeroMode) {
                        (1f - ((expandP - 0.52f) / 0.48f).coerceIn(0f, 1f))
                    } else {
                        1f
                    }

                    if (artAlpha > 0.01f) {
                        AsyncImage(
                            model = if (isTallHeroMode && nowPlaying.heroArtworkUrl.isNotBlank()) {
                                nowPlaying.heroArtworkUrl
                            } else {
                                nowPlaying.track.artworkUrl
                            },
                            contentDescription = nowPlaying.track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset { IntOffset(artLeft.roundToInt(), artTop.roundToInt()) }
                                .size(
                                    width = with(density) { artW.toDp() },
                                    height = with(density) { artH.toDp() },
                                )
                                .graphicsLayer { alpha = artAlpha }
                                .then(
                                    if (artElevation > 0.5.dp) {
                                        Modifier.shadow(
                                            elevation = artElevation,
                                            shape = artShape,
                                            ambientColor = Color(0x78000000),
                                            spotColor = Color(0x78000000),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clip(artShape),
                        )
                    }
                }
            }
        }
    }
}
