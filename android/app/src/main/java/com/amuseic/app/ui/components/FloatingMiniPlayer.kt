package com.amuseic.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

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
    expandProgress: Float = 0f,
    expandProgressProvider: (() -> Float)? = null,
    onBoundsChanged: (Rect) -> Unit = {},
    onArtworkBoundsChanged: (Rect) -> Unit = {},
    onExpandDragStart: () -> Unit = {},
    onExpandDrag: (Float) -> Unit = {},
    onExpandDragEnd: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val currentOnExpandDragStart by rememberUpdatedState(onExpandDragStart)
    val currentOnExpandDrag by rememberUpdatedState(onExpandDrag)
    val currentOnExpandDragEnd by rememberUpdatedState(onExpandDragEnd)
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
    val animatedOffsetXState = animateFloatAsState(
        targetValue = if (isDragging) dragOffsetX else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            AmuseicMotion.MiniPlayerSwipeSnapSpec
        },
        label = "miniSwipeX",
    )

    val playCorner by animateDpAsState(
        targetValue = if (nowPlaying.isPlaying) 12.dp else 20.dp,
        animationSpec = if (reducedMotion) snap() else AmuseicMotion.ControlMorphDpSpec,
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
            .height(64.dp)
            .onGloballyPositioned { coords ->
                onBoundsChanged(coords.boundsInRoot())
            }
            .graphicsLayer {
                val p = expandProgressProvider?.invoke() ?: expandProgress
                alpha = if (p > 0.001f) 0f else 1f
            }
            .pointerInput(nowPlaying.track.id) {
                var lastVelocityY = 0f
                var lastEventTimeMs = 0L
                detectVerticalDragGestures(
                    onDragStart = {
                        lastVelocityY = 0f
                        lastEventTimeMs = 0L
                        currentOnExpandDragStart()
                    },
                    onVerticalDrag = { change, dragAmount ->
                        val now = change.uptimeMillis
                        if (lastEventTimeMs > 0L && now > lastEventTimeMs) {
                            val dtSec = (now - lastEventTimeMs) / 1000f
                            val instantV = dragAmount / dtSec
                            lastVelocityY = lastVelocityY * 0.4f + instantV * 0.6f
                        }
                        lastEventTimeMs = now
                        currentOnExpandDrag(dragAmount)
                    },
                    onDragEnd = {
                        currentOnExpandDragEnd(lastVelocityY)
                        lastVelocityY = 0f
                        lastEventTimeMs = 0L
                    },
                    onDragCancel = {
                        currentOnExpandDragEnd(0f)
                        lastVelocityY = 0f
                        lastEventTimeMs = 0L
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
                    .padding(start = 10.dp, end = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val track = nowPlaying.track
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .offset { IntOffset(animatedOffsetXState.value.roundToInt(), 0) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .onGloballyPositioned { coords ->
                                onArtworkBoundsChanged(coords.boundsInRoot())
                            }
                            .clip(MaterialTheme.shapes.medium)
                            .background(colors.playerMissingArtworkBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (track.artworkUrl.isNotBlank()) {
                            val thumbUrl = remember(track.artworkUrl) { resizedArtworkUrl(track.artworkUrl, 192) }
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = track.title,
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
                            text = track.title,
                            color = primaryText,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.artist.isNotBlank()) {
                            Text(
                                text = track.artist,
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
                    modifier = Modifier.size(40.dp),
                ) {
                    when {
                        nowPlaying.isLoading -> ExpressiveLoadingIndicator(
                            color = playFg,
                            modifier = Modifier.size(20.dp),
                        )
                        nowPlaying.isPlaying -> Icon(
                            imageVector = AmuseicIcons.Pause,
                            contentDescription = "Pause",
                            modifier = Modifier.size(20.dp),
                        )
                        else -> Icon(
                            imageVector = AmuseicIcons.Play,
                            contentDescription = "Play",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onNext,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = AmuseicIcons.Next,
                        contentDescription = "Next",
                        tint = primaryText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            MiniPlayerProgressBar(
                positionMsFlow = positionMsFlow,
                durationMs = nowPlaying.track.durationMs,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 26.dp, end = 26.dp, bottom = 1.dp)
                    .height(2.5.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayerProgressBar(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val trackColor = scheme.onSurface.copy(alpha = 0.14f)
    val activeColor = scheme.primary
    val animSpec = if (reducedMotion) snap<Float>() else MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val animProgress = remember(durationMs) {
        val init = if (durationMs > 0L) (positionMsFlow.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        Animatable(init)
    }
    LaunchedEffect(positionMsFlow, durationMs, reducedMotion) {
        positionMsFlow.collectLatest { posMs ->
            val target = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            if (reducedMotion) {
                animProgress.snapTo(target)
            } else {
                animProgress.animateTo(target, animationSpec = animSpec)
            }
        }
    }
    Canvas(modifier = modifier) {
        val p = animProgress.value.coerceIn(0f, 1f)
        if (p <= 0.001f || size.width <= 0f || size.height <= 0f) return@Canvas
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            size = size,
            cornerRadius = radius,
        )
        drawRoundRect(
            color = activeColor,
            size = Size(size.width * p, size.height),
            cornerRadius = radius,
        )
    }
}
