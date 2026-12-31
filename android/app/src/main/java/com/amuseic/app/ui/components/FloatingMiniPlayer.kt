package com.amuseic.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.ui.theme.LocalAmuseicColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingMiniPlayer(
    nowPlaying: NowPlayingUi,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    hasAmbientBg: Boolean = false,
    isDarkAmbient: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val effectiveDark = if (hasAmbientBg) isDarkAmbient else colors.isDark

    val containerBg = when {
        hasAmbientBg && effectiveDark -> Color(0xFF25252F)
        hasAmbientBg && !effectiveDark -> Color(0xFFEFEFF6)
        else -> scheme.surfaceContainerHighest
    }
    val primaryText = when {
        hasAmbientBg && effectiveDark -> Color.White
        hasAmbientBg && !effectiveDark -> Color(0xFF121218)
        else -> scheme.onSurface
    }
    val secondaryText = when {
        hasAmbientBg && effectiveDark -> Color(0xB8E6E6F0)
        hasAmbientBg && !effectiveDark -> Color(0xA63C3C48)
        else -> scheme.onSurfaceVariant
    }

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val animatedOffsetX by animateFloatAsState(
        targetValue = if (isDragging) dragOffsetX else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "miniSwipeX",
    )
    val animatedProgress by animateFloatAsState(
        targetValue = nowPlaying.progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "miniProgress",
    )

    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val playCorner by animateDpAsState(
        targetValue = when {
            playPressed -> 11.dp
            nowPlaying.isPlaying -> 14.dp
            else -> 22.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "miniPlayCorner",
    )
    val playScale by animateFloatAsState(
        targetValue = if (playPressed) 0.88f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "miniPlayScale",
    )
    val playBg by animateColorAsState(
        targetValue = if (nowPlaying.isPlaying) scheme.primary else scheme.primaryContainer,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "miniPlayBg",
    )
    val playFg by animateColorAsState(
        targetValue = if (nowPlaying.isPlaying) scheme.onPrimary else scheme.onPrimaryContainer,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "miniPlayFg",
    )

    val containerShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
    ) {
        Surface(
            shape = containerShape,
            color = containerBg,
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = if (effectiveDark) 16.dp else 9.dp,
                    shape = containerShape,
                    ambientColor = Color.Black.copy(alpha = 0.26f),
                    spotColor = Color.Black.copy(alpha = 0.26f),
                )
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
                .clickable(onClick = onExpand),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 10.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .offset { IntOffset(animatedOffsetX.roundToInt(), 0) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val artShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(artShape)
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
                                    painter = painterResource(R.drawable.ic_library_songs),
                                    contentDescription = null,
                                    tint = colors.playerMissingArtworkIcon,
                                    modifier = Modifier.size(20.dp),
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
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (nowPlaying.track.artist.isNotBlank()) {
                                Text(
                                    text = nowPlaying.track.artist,
                                    color = secondaryText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onTogglePlay,
                        interactionSource = playInteraction,
                        shape = RoundedCornerShape(playCorner),
                        color = playBg,
                        modifier = Modifier
                            .size(44.dp)
                            .scale(playScale),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (nowPlaying.isLoading) {
                                ExpressiveLoadingIndicator(
                                    color = playFg,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(
                                        if (nowPlaying.isPlaying) {
                                            R.drawable.ic_player_pause
                                        } else {
                                            R.drawable.ic_player_play
                                        },
                                    ),
                                    contentDescription = if (nowPlaying.isPlaying) "Pause" else "Play",
                                    tint = playFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    ExpressiveMorphIconButton(
                        iconRes = R.drawable.ic_player_next,
                        contentDescription = "Next",
                        onClick = onNext,
                        size = 40.dp,
                        iconSize = 19.dp,
                        containerColor = if (hasAmbientBg) {
                            if (effectiveDark) Color(0xFF353544) else Color(0xFFE0E0EC)
                        } else {
                            scheme.surfaceContainerHigh
                        },
                        contentColor = primaryText,
                    )
                }

                if (animatedProgress > 0.001f) {
                    LinearWavyProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 1.dp)
                            .height(5.dp),
                        color = scheme.primary,
                        trackColor = if (effectiveDark) Color(0x24FFFFFF) else Color(0x18000000),
                    )
                }
            }
        }
    }
}
