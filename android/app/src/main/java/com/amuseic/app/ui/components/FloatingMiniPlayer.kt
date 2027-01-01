package com.amuseic.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import com.amuseic.app.ui.theme.LocalReducedMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/**
 * Material 3 Expressive Docked Mini Player:
 * - largeIncreased (20dp) top corners on surfaceContainerHigh sitting flush above ShortNavigationBar
 * - titleSmallEmphasized track title + LinearWavyProgressIndicator
 * - Expressive shape-morphing FilledIconButton play/pause + IconButtonDefaults.shapes() next button
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingMiniPlayer(
    nowPlaying: NowPlayingUi,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    positionMsFlow: StateFlow<Long> = remember(nowPlaying.positionMs) { MutableStateFlow(nowPlaying.positionMs) },
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current

    val containerBg by animateColorAsState(
        targetValue = scheme.surfaceContainerHigh,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "miniPlayerBg",
    )
    val primaryText = scheme.onSurface
    val secondaryText = scheme.onSurfaceVariant

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDraggingY by remember { mutableStateOf(false) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = if (isDragging) dragOffsetX else 0f,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "miniSwipeX",
    )
    val animatedOffsetY by animateFloatAsState(
        targetValue = if (isDraggingY) dragOffsetY else 0f,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "miniSwipeY",
    )

    val playCorner by animateDpAsState(
        targetValue = if (nowPlaying.isPlaying) 12.dp else 20.dp,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "miniPlayCorner",
    )
    val playBg by animateColorAsState(
        targetValue = if (nowPlaying.isPlaying) scheme.primary else scheme.secondaryContainer,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "miniPlayBg",
    )
    val playFg by animateColorAsState(
        targetValue = if (nowPlaying.isPlaying) scheme.onPrimary else scheme.onSecondaryContainer,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "miniPlayFg",
    )

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = containerBg,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .offset { IntOffset(0, animatedOffsetY.roundToInt()) }
            .height(66.dp)
            .pointerInput(nowPlaying.track.id) {
                detectVerticalDragGestures(
                    onDragStart = {
                        isDraggingY = true
                        dragOffsetY = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        dragOffsetY = (dragOffsetY + dragAmount * 0.55f).coerceIn(-64f, 0f)
                    },
                    onDragEnd = {
                        if (dragOffsetY <= -28f) {
                            onExpand()
                        }
                        dragOffsetY = 0f
                        isDraggingY = false
                    },
                    onDragCancel = {
                        dragOffsetY = 0f
                        isDraggingY = false
                    },
                )
            }
            .pointerInput(nowPlaying.track.id) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        dragOffsetX = 0f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffsetX = (dragOffsetX + dragAmount * 0.65f).coerceIn(-72f, 72f)
                    },
                    onDragEnd = {
                        when {
                            dragOffsetX <= -44f -> onNext()
                            dragOffsetX >= 44f -> onPrevious()
                        }
                        dragOffsetX = 0f
                        isDragging = false
                    },
                    onDragCancel = {
                        dragOffsetX = 0f
                        isDragging = false
                    },
                )
            }
            .clickable(onClickLabel = "Expand player", onClick = onExpand),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 6.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .offset { IntOffset(animatedOffsetX.roundToInt(), 0) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(colors.playerMissingArtworkBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (nowPlaying.track.artworkUrl.isNotBlank()) {
                            AsyncImage(
                                model = nowPlaying.track.artworkUrl,
                                contentDescription = nowPlaying.track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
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
                            color = primaryText,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (nowPlaying.track.artist.isNotBlank()) {
                            Text(
                                text = nowPlaying.track.artist,
                                color = secondaryText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                FilledIconButton(
                    onClick = onTogglePlay,
                    shapes = IconButtonDefaults.shapes(
                        shape = RoundedCornerShape(playCorner),
                        pressedShape = MaterialTheme.shapes.small,
                    ),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = playBg,
                        contentColor = playFg,
                    ),
                    modifier = Modifier.size(42.dp),
                ) {
                    if (nowPlaying.isLoading) {
                        ExpressiveLoadingIndicator(
                            color = playFg,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (nowPlaying.isPlaying) {
                                AmuseicIcons.Pause
                            } else {
                                AmuseicIcons.Play
                            },
                            contentDescription = if (nowPlaying.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onNext,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = AmuseicIcons.Next,
                        contentDescription = "Next",
                        tint = primaryText,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            MiniPlayerProgressBar(
                positionMsFlow = positionMsFlow,
                durationMs = nowPlaying.track.durationMs,
                isPlaying = nowPlaying.isPlaying,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(4.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayerProgressBar(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val posMs by positionMsFlow.collectAsStateWithLifecycle()
    val rawProgress = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "miniProgress",
    )
    if (animatedProgress > 0.001f) {
        LinearWavyProgressIndicator(
            progress = { animatedProgress },
            modifier = modifier,
            color = scheme.primary,
            trackColor = scheme.surfaceContainerHighest,
            amplitude = { if (reducedMotion || !isPlaying) 0f else 1f },
        )
    }
}
