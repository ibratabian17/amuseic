package com.amuseic.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.bridge.NowPlayingUi
import kotlin.math.roundToInt

// Mirrors `MobileMiniPlayer.qml`: 54dp pill, 38dp cover (8dp radius), no bottom progress bar.
@Composable
fun FloatingMiniPlayer(
    nowPlaying: NowPlayingUi,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val pillFill = if (isDark) Color(0xD81C1C20) else Color(0xE6FFFFFF)
    val pillBorder = if (isDark) Color(0x2EFFFFFF) else Color(0x22000000)
    val fgPrimary = if (isDark) Color(0xF2FFFFFF) else Color(0xE8141417)
    val fgSecondary = if (isDark) Color(0xA8FFFFFF) else Color(0x8F141417)
    val artPlaceholder = if (isDark) Color(0xFF2B2B30) else Color(0xFFE5E5EA)

    var rawDragOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val animatedOffset by animateFloatAsState(
        targetValue = if (isDragging) rawDragOffset else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "miniSwipe",
    )

    Surface(
        shape = CircleShape,
        color = pillFill,
        border = BorderStroke(1.dp, pillBorder),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(54.dp)
            .clip(CircleShape)
            .clickable(onClick = onExpand)
            .pointerInput(nowPlaying.track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onHorizontalDrag = { _, dragAmount ->
                        rawDragOffset = (rawDragOffset + dragAmount * 0.65f).coerceIn(-120f, 120f)
                    },
                    onDragEnd = {
                        when {
                            rawDragOffset <= -72f -> onNext()
                            rawDragOffset >= 72f -> onPrevious()
                        }
                        rawDragOffset = 0f
                        isDragging = false
                    },
                    onDragCancel = {
                        rawDragOffset = 0f
                        isDragging = false
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .offset { IntOffset(animatedOffset.roundToInt(), 0) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AsyncImage(
                    model = nowPlaying.track.artworkUrl,
                    contentDescription = nowPlaying.track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(artPlaceholder),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nowPlaying.track.title,
                        color = fgPrimary,
                        fontSize = 14.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (nowPlaying.track.artist.isNotEmpty()) {
                        Text(
                            text = nowPlaying.track.artist,
                            color = fgSecondary,
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (nowPlaying.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (nowPlaying.isPlaying) "Pause" else "Play",
                    tint = fgPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = fgPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
