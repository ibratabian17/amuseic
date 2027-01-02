package com.amuseic.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.PlayerSheetMode
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveWavySeekBar
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.screens.formatDurationMs
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsGrabberBar(
    grabberWidth: androidx.compose.ui.unit.Dp,
    isDragging: Boolean,
    dragModifier: Modifier,
    onCollapse: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val grabberColor by animateColorAsState(
        targetValue = if (isDragging) Color(0x99FFFFFF) else Color(0x58FFFFFF),
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "grabberColor",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(28.dp)
            .then(dragModifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCollapse,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(grabberWidth)
                .height(5.dp)
                .clip(CircleShape)
                .background(grabberColor),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsCompactHeader(
    nowPlaying: NowPlayingUi,
    onArtworkClick: () -> Unit,
    onArtistClick: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    artworkModifier: Modifier = Modifier,
    hideArtworkForMorph: Boolean = false,
    onArtworkBoundsChanged: (Rect) -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val artShape = MaterialTheme.shapes.small
        AsyncImage(
            model = nowPlaying.track.artworkUrl,
            contentDescription = nowPlaying.track.title,
            contentScale = ContentScale.Crop,
            modifier = artworkModifier
                .size(52.dp)
                .onGloballyPositioned { coords ->
                    onArtworkBoundsChanged(coords.boundsInRoot())
                }
                .graphicsLayer {
                    alpha = if (hideArtworkForMorph) 0f else 1f
                }
                .shadow(8.dp, artShape, ambientColor = Color(0x66000000), spotColor = Color(0x66000000))
                .clip(artShape)
                .background(Color(0xFF262629))
                .clickable(onClick = onArtworkClick),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = nowPlaying.track.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = FsFgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = nowPlaying.track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = FsFgSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onArtistClick != null) {
                    Modifier.clickable(onClick = onArtistClick)
                } else {
                    Modifier
                },
            )
        }
        FsFavoriteCircleButton(
            isFavorited = nowPlaying.track.isFavorited,
            onClick = onToggleFavorite,
        )
        FsMoreCircleButton(onClick = onMoreClick)
    }
}

@Composable
internal fun FsSeekSection(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    badgeLabel: String,
    showAudioQualitySheet: Boolean,
    onBadgeClick: () -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onSeek: (Float) -> Unit,
) {
    val livePosMsState = remember(durationMs) { mutableLongStateOf(positionMsFlow.value) }
    LaunchedEffect(positionMsFlow) {
        positionMsFlow.collect { livePosMsState.longValue = it }
    }
    var isScrubbing by remember { mutableStateOf(false) }
    var pendingSeek by remember { mutableFloatStateOf(0f) }
    val displayedSec by remember(durationMs) {
        derivedStateOf {
            val ms = if (isScrubbing && durationMs > 0L) {
                (pendingSeek * durationMs).toLong().coerceIn(0L, durationMs)
            } else {
                livePosMsState.longValue.coerceAtLeast(0L)
            }
            ms / 1000L
        }
    }
    val displayedMs = displayedSec * 1000L
    val remainingMs = (durationMs - displayedMs).coerceAtLeast(0L)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ExpressiveWavySeekBar(
            progressProvider = {
                if (isScrubbing) {
                    pendingSeek
                } else if (durationMs > 0L) {
                    (livePosMsState.longValue.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            },
            isPlaying = isPlaying && !isLoading,
            onValueChange = { frac ->
                isScrubbing = true
                onScrubbingChange(true)
                pendingSeek = frac
            },
            onValueChangeFinished = {
                isScrubbing = false
                onSeek(pendingSeek)
                onScrubbingChange(false)
            },
            activeColor = FsFgPrimary,
            inactiveColor = FsTrackInactive,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
        ) {
            Text(
                text = formatDurationMs(displayedMs),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = FsFgMuted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.align(Alignment.CenterStart),
            )

            if (badgeLabel.isNotBlank()) {
                val isAtmos = badgeLabel.contains("Atmos", ignoreCase = true) ||
                    badgeLabel.contains("Dolby", ignoreCase = true) ||
                    badgeLabel.contains("Spatial", ignoreCase = true)
                val isLossless = badgeLabel.contains("Lossless", ignoreCase = true)
                Surface(
                    onClick = onBadgeClick,
                    shape = RoundedCornerShape(6.dp),
                    color = if (showAudioQualitySheet) Color(0x33FFFFFF) else Color(0x18FFFFFF),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isAtmos || isLossless) {
                            Icon(
                                painter = painterResource(
                                    if (isAtmos) R.drawable.ic_badges_dolby_atmos else R.drawable.ic_badges_lossless,
                                ),
                                contentDescription = null,
                                tint = Color(0xCCFFFFFF),
                                modifier = Modifier.size(width = 14.dp, height = if (isAtmos) 10.dp else 9.dp),
                            )
                        }
                        Text(
                            text = badgeLabel,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xCCFFFFFF),
                        )
                    }
                }
            }

            Text(
                text = "-${formatDurationMs(remainingMs)}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = FsFgMuted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsThreeButtonTransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = onPrevious,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = FsSubtleBg,
                contentColor = FsFgPrimary,
            ),
            modifier = Modifier.size(width = 64.dp, height = 56.dp),
        ) {
            Icon(
                imageVector = AmuseicIcons.Previous,
                contentDescription = "Previous",
                modifier = Modifier.size(28.dp),
            )
        }

        FsPlayHeroButton(
            isPlaying = isPlaying,
            isLoading = isLoading,
            onClick = onTogglePlay,
        )

        FilledTonalIconButton(
            onClick = onNext,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = FsSubtleBg,
                contentColor = FsFgPrimary,
            ),
            modifier = Modifier.size(width = 64.dp, height = 56.dp),
        ) {
            Icon(
                imageVector = AmuseicIcons.Next,
                contentDescription = "Next",
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsBottomModeRow(
    sheetMode: PlayerSheetMode,
    hasLyrics: Boolean,
    sleepTimerActive: Boolean,
    castActive: Boolean = false,
    onSelectMode: (PlayerSheetMode) -> Unit,
    onOpenCast: () -> Unit = {},
    onOpenSleepTimer: () -> Unit,
) {
    val lyricsSelected = sheetMode == PlayerSheetMode.Lyrics
    val queueSelected = sheetMode == PlayerSheetMode.Queue
    val lyricsLabel = amuseicString(R.string.ase_web_music_mediacomponents_lyrics_header)
    val queueLabel = amuseicString(R.string.amuseic_settings_general_shortcutqueue)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FsBottomModeSegment(
            checked = lyricsSelected,
            onCheckedChange = {
                onSelectMode(if (lyricsSelected) PlayerSheetMode.Artwork else PlayerSheetMode.Lyrics)
            },
            icon = if (lyricsSelected) AmuseicIcons.LyricsFilled else AmuseicIcons.LyricsOutlined,
            label = lyricsLabel,
            contentDescription = lyricsLabel,
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
            contentAlpha = if (hasLyrics || lyricsSelected) 1f else 0.45f,
        )

        FsBottomModeSegment(
            checked = castActive,
            onCheckedChange = { onOpenCast() },
            icon = if (castActive) AmuseicIcons.CastConnected else AmuseicIcons.Cast,
            label = "Cast",
            contentDescription = "Cast & AirPlay",
            shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
        )

        FsBottomModeSegment(
            checked = sleepTimerActive,
            onCheckedChange = { onOpenSleepTimer() },
            icon = AmuseicIcons.SleepTimer,
            label = "Timer",
            contentDescription = "Sleep timer",
            shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
        )

        FsBottomModeSegment(
            checked = queueSelected,
            onCheckedChange = {
                onSelectMode(if (queueSelected) PlayerSheetMode.Artwork else PlayerSheetMode.Queue)
            },
            icon = if (queueSelected) AmuseicIcons.QueueFilled else AmuseicIcons.QueueOutlined,
            label = queueLabel,
            contentDescription = queueLabel,
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.FsBottomModeSegment(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    label: String,
    contentDescription: String,
    shapes: ToggleButtonShapes,
    contentAlpha: Float = 1f,
) {
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val animatedWeight by animateFloatAsState(
        targetValue = if (checked) 1.55f else 1f,
        animationSpec = if (reducedMotion) snap() else motionScheme.fastSpatialSpec(),
        label = "modeSegWeight",
    )
    ToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = shapes,
        colors = ToggleButtonDefaults.colors(
            containerColor = FsCircleBg,
            contentColor = FsFgPrimary,
            checkedContainerColor = FsActivePillBg,
            checkedContentColor = FsActivePillFg,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier
            .weight(animatedWeight)
            .height(48.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.alpha(contentAlpha),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (checked) null else contentDescription,
                modifier = Modifier.size(21.dp),
            )
            AnimatedVisibility(
                visible = checked,
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(motionScheme.fastEffectsSpec()) +
                        expandHorizontally(
                            animationSpec = motionScheme.fastSpatialSpec(),
                            expandFrom = Alignment.Start,
                        )
                },
                exit = if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(motionScheme.fastEffectsSpec()) +
                        shrinkHorizontally(
                            animationSpec = motionScheme.fastSpatialSpec(),
                            shrinkTowards = Alignment.Start,
                        )
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingLyricsActionButton(
    active: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val bg by animateColorAsState(
        targetValue = if (active) FsActivePillBg else FsCircleBg,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "lyricsActionBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) FsActivePillFg else FsFgPrimary,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "lyricsActionFg",
    )
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = bg,
            contentColor = fg,
        ),
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsFavoriteCircleButton(
    isFavorited: Boolean,
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = FsCircleBg,
            contentColor = FsFgPrimary,
        ),
        modifier = Modifier.size(38.dp),
    ) {
        Icon(
            imageVector = if (isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
            contentDescription = if (isFavorited) "Remove favorite" else "Favorite",
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsMoreCircleButton(
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = FsCircleBg,
            contentColor = Color(0xE6FFFFFF),
        ),
        modifier = Modifier.size(38.dp),
    ) {
        Icon(
            imageVector = AmuseicIcons.MoreHoriz,
            contentDescription = "More",
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsTransportButton(
    icon: ImageVector,
    contentDescription: String,
    iconSizeDp: Int,
    buttonSizeDp: Int,
    active: Boolean = false,
    iconTintOverride: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (active) FsActivePillBg else Color.Transparent
    val tint = iconTintOverride ?: if (active) FsActivePillFg else FsFgControl

    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = bgColor,
            contentColor = tint,
        ),
        modifier = modifier.size(buttonSizeDp.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSizeDp.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsPlayHeroButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val buttonWidth by animateDpAsState(
        targetValue = if (isPlaying) 92.dp else 72.dp,
        animationSpec = if (reducedMotion) snap() else AmuseicMotion.ControlMorphDpSpec,
        label = "fsPlayWidth",
    )
    val corner by animateDpAsState(
        targetValue = if (isPlaying) 22.dp else 36.dp,
        animationSpec = if (reducedMotion) snap() else AmuseicMotion.ControlMorphDpSpec,
        label = "fsPlayCorner",
    )
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(
            shape = RoundedCornerShape(corner),
            pressedShape = RoundedCornerShape(16.dp),
        ),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = FsActivePillBg,
            contentColor = FsActivePillFg,
        ),
        modifier = Modifier
            .width(buttonWidth)
            .height(72.dp),
    ) {
        when {
            isLoading -> ExpressiveLoadingIndicator(
                color = FsActivePillFg,
                modifier = Modifier.size(32.dp),
            )
            isPlaying -> Icon(
                imageVector = AmuseicIcons.Pause,
                contentDescription = "Pause",
                modifier = Modifier.size(36.dp),
            )
            else -> Icon(
                imageVector = AmuseicIcons.Play,
                contentDescription = amuseicString(R.string.ase_web_music_play),
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsVolumeSlider(
    volume: Float,
    onDraggingChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = volume.coerceIn(0f, 1f)
    val sliderState = rememberSliderState(value = clamped)
    LaunchedEffect(clamped) {
        if (!sliderState.isDragging && abs(sliderState.value - clamped) > 0.005f) {
            sliderState.value = clamped
        }
    }
    LaunchedEffect(sliderState.isDragging) {
        onDraggingChange(sliderState.isDragging)
    }
    val thumbWidth by animateDpAsState(
        targetValue = if (sliderState.isDragging) 5.dp else 4.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "volThumbW",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (sliderState.isDragging) 22.dp else 18.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "volThumbH",
    )
    Slider(
        state = sliderState,
        onValueChange = { next ->
            onVolumeChange(next.coerceIn(0f, 1f))
        },
        thumb = {
            Box(
                modifier = Modifier
                    .size(width = thumbWidth, height = thumbHeight)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        },
        track = { state ->
            val frac = state.value.coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            ) {
                val trackStroke = 6.dp.toPx()
                val cy = size.height / 2f
                val gap = 6.dp.toPx()
                val thumbX = (size.width * frac).coerceIn(0f, size.width)
                val activeEnd = (thumbX - gap).coerceAtLeast(0f)
                val inactiveStart = (thumbX + gap).coerceAtMost(size.width)
                if (inactiveStart < size.width) {
                    drawLine(
                        color = FsTrackInactive,
                        start = Offset(inactiveStart, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
                if (activeEnd > 0f) {
                    drawLine(
                        color = FsFgControl,
                        start = Offset(0f, cy),
                        end = Offset(activeEnd, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        },
        modifier = modifier.height(28.dp),
    )
}

