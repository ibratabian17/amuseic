package com.amuseic.app.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.CastStateUi
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.PlayerSheetMode
import com.amuseic.app.bridge.RepeatMode
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.player.YouLyShaderBackground
import com.amuseic.app.ui.player.appleMusicQueueMask
import com.amuseic.app.ui.player.lyrics.LyricsView
import com.amuseic.app.ui.screens.formatDurationMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TV_CONTROLS_AUTO_HIDE_MS = 4500L
private const val TV_LYRICS_ANCHOR_TOP_RATIO = 0.36f
private val TV_ARTWORK_CORNER_RADIUS = 12.dp
private val TV_BOTTOM_CONTROLS_MASK_HEIGHT = 164.dp

// Reads controlsAlpha in draw phase and caches the gradient brush so drawWithCache reuses one GraphicsLayer.
private fun Modifier.tvLyricsEdgeFadeMask(
    controlsAlphaProvider: () -> Float,
    controlsHeightPx: Float,
): Modifier = drawWithCache {
    val layer = obtainGraphicsLayer()
    layer.compositingStrategy = LayerCompositingStrategy.Offscreen
    layer.blendMode = BlendMode.Plus
    var cachedH = -1f
    var cachedBottomClearPx = -1f
    var cachedBrush: Brush? = null
    onDrawWithContent {
        val h = size.height
        if (h <= 0f || size.width <= 0f) {
            drawContent()
            return@onDrawWithContent
        }
        val bottomClearPx = controlsHeightPx * controlsAlphaProvider().coerceIn(0f, 1f)
        val maskBrush = if (cachedBrush != null && cachedH == h && cachedBottomClearPx == bottomClearPx) {
            cachedBrush!!
        } else {
            val topEnd = 0.26f
            val bottomEnd = ((h - bottomClearPx) / h).coerceIn(topEnd + 0.05f, 1f)
            val bottomStart = (bottomEnd - 0.30f).coerceIn(topEnd + 0.02f, bottomEnd - 0.02f)
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    topEnd to Color.Black,
                    bottomStart to Color.Black,
                    bottomEnd to Color.Transparent,
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = h,
            ).also {
                cachedH = h
                cachedBottomClearPx = bottomClearPx
                cachedBrush = it
            }
        }

        layer.record {
            this@onDrawWithContent.drawContent()
            drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
        }
        drawLayer(layer)
    }
}

@OptIn(UnstableApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TvNowPlayingScreen(
    nowPlaying: NowPlayingUi,
    positionMsFlow: StateFlow<Long>,
    queue: List<TrackUi>,
    history: List<TrackUi>,
    settings: SettingsUi,
    sing: SingUi,
    cast: CastStateUi,
    onSelectMode: (PlayerSheetMode) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleTransliteration: () -> Unit,
    onToggleSing: () -> Unit,
    onSetSingVocalLevel: (Float) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onPlayHistoryTrack: (TrackUi) -> Unit,
    onClearHistory: () -> Unit,
    onOpenTrackMenu: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    onAlbumClick: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxStreamVol = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var volumeFraction by remember {
        val cur = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxStreamVol * 0.7f).roundToInt()
        mutableFloatStateOf((cur.toFloat() / maxStreamVol.toFloat()).coerceIn(0f, 1f))
    }

    DisposableEffect(context, audioManager, maxStreamVol) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val cur = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                volumeFraction = (cur.toFloat() / maxStreamVol.toFloat()).coerceIn(0f, 1f)
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    fun adjustVolume(delta: Float) {
        val next = (volumeFraction + delta).coerceIn(0f, 1f)
        volumeFraction = next
        audioManager?.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            (next * maxStreamVol).roundToInt().coerceIn(0, maxStreamVol),
            0,
        )
    }

    val fallbackBg = remember(nowPlaying.track.bgColor, nowPlaying.track.artworkColors) {
        val primaryHex = nowPlaying.track.bgColor.ifBlank {
            nowPlaying.track.artworkColors.firstOrNull().orEmpty()
        }
        parseHexColor(primaryHex, Color(0xFF0F0F0F))
    }
    val mode = nowPlaying.sheetMode
    val animatedArtEnabled = settings.animatedArt && !settings.reducedMotion

    var controlsVisible by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showLyricsSidebar by rememberSaveable { mutableStateOf(false) }
    var showQueueOverlay by rememberSaveable { mutableStateOf(false) }
    var showPlaybackControlsOverlay by rememberSaveable { mutableStateOf(false) }
    var showAudioQualityDialog by rememberSaveable { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    val playButtonFocus = remember { FocusRequester() }

    // Keep Queue as a floating overlay rather than replacing the Artwork/Lyrics stage.
    LaunchedEffect(mode) {
        if (mode == PlayerSheetMode.Queue) {
            showQueueOverlay = true
            onSelectMode(PlayerSheetMode.Artwork)
        }
    }
    val stageMode = if (mode == PlayerSheetMode.Queue) PlayerSheetMode.Artwork else mode
    val anyOverlayOpen = showLyricsSidebar || showQueueOverlay || showPlaybackControlsOverlay || showAudioQualityDialog
    val effectiveControlsVisible = controlsVisible && !anyOverlayOpen

    val controlsAlphaState = animateFloatAsState(
        targetValue = if (effectiveControlsVisible) 1f else 0f,
        animationSpec = if (settings.reducedMotion) snap() else tween(220),
        label = "tvControlsAlpha",
    )

    fun wakeControls() {
        controlsVisible = true
        interactionTick++
    }

    LaunchedEffect(
        controlsVisible,
        interactionTick,
        nowPlaying.isPlaying,
        nowPlaying.isLoading,
        anyOverlayOpen,
    ) {
        if (controlsVisible &&
            nowPlaying.isPlaying &&
            !nowPlaying.isLoading &&
            !anyOverlayOpen
        ) {
            delay(TV_CONTROLS_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    // Focus handoff between idle root (captures D-pad wake) and floating bottom controls.
    LaunchedEffect(controlsVisible, anyOverlayOpen) {
        if (!anyOverlayOpen) {
            if (controlsVisible) {
                delay(48L)
                runCatching { playButtonFocus.requestFocus() }
            } else {
                delay(32L)
                runCatching { rootFocus.requestFocus() }
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            showAudioQualityDialog -> showAudioQualityDialog = false
            showLyricsSidebar -> showLyricsSidebar = false
            showQueueOverlay -> showQueueOverlay = false
            showPlaybackControlsOverlay -> showPlaybackControlsOverlay = false
            controlsVisible -> controlsVisible = false
            else -> onClose()
        }
    }

    val badgeLabel = remember(nowPlaying.audioBadge, nowPlaying.isPreview) {
        nowPlaying.audioBadge.ifBlank { if (nowPlaying.isPreview) "PREVIEW" else "" }
    }
    val headerSubtitle = remember(nowPlaying.track.artist, nowPlaying.track.album) {
        listOf(nowPlaying.track.artist, nowPlaying.track.album)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F))
            .focusRequester(rootFocus)
            .focusable(enabled = !controlsVisible && !anyOverlayOpen)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (anyOverlayOpen) return@onPreviewKeyEvent false

                when (keyEvent.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY,
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE,
                    -> {
                        onTogglePlay()
                        wakeControls()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> {
                        onNext()
                        wakeControls()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        onPrevious()
                        wakeControls()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                    AndroidKeyEvent.KEYCODE_MENU,
                    -> {
                        if (!controlsVisible) {
                            wakeControls()
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    else -> false
                }
            },
    ) {
        YouLyShaderBackground(
            artworkUrl = nowPlaying.track.artworkUrl.ifBlank { null },
            fallbackColor = fallbackBg,
            isPlaying = nowPlaying.isPlaying,
            pinchEnabled = mode == PlayerSheetMode.Lyrics,
            reducedMotion = settings.reducedMotion,
            active = true,
            modifier = Modifier.fillMaxSize(),
        )

        TvNowPlayingStage(
            nowPlaying = nowPlaying,
            positionMsFlow = positionMsFlow,
            settings = settings,
            showLyrics = stageMode == PlayerSheetMode.Lyrics,
            controlsVisible = effectiveControlsVisible,
            controlsAlphaProvider = { controlsAlphaState.value },
            animatedArtEnabled = animatedArtEnabled,
            badgeLabel = badgeLabel,
            onSeekMs = onSeekMs,
        )

        AnimatedVisibility(
            visible = effectiveControlsVisible,
            enter = if (settings.reducedMotion) {
                fadeIn()
            } else {
                fadeIn(tween(220)) + slideInVertically(tween(240)) { -it / 3 }
            },
            exit = if (settings.reducedMotion) {
                fadeOut()
            } else {
                fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 3 }
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.36f),
                            0.55f to Color.Black.copy(alpha = 0.12f),
                            1.0f to Color.Transparent,
                        ),
                    )
                    .padding(start = 56.dp, end = 56.dp, top = 28.dp, bottom = 26.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = nowPlaying.track.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(if (!settings.reducedMotion) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
                        )
                        if (nowPlaying.track.isExplicit) {
                            TvExplicitBadge(onDarkBackdrop = true)
                        }
                    }
                    if (headerSubtitle.isNotBlank()) {
                        Text(
                            text = headerSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (!settings.reducedMotion) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = effectiveControlsVisible,
            enter = if (settings.reducedMotion) {
                fadeIn()
            } else {
                fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 3 }
            },
            exit = if (settings.reducedMotion) {
                fadeOut()
            } else {
                fadeOut(tween(200)) + slideOutVertically(tween(220)) { it / 3 }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.38f to Color.Black.copy(alpha = 0.28f),
                            0.76f to Color.Black.copy(alpha = 0.54f),
                            1.0f to Color.Black.copy(alpha = 0.70f),
                        ),
                    )
                    .padding(start = 56.dp, end = 56.dp, top = 46.dp, bottom = 34.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TvCleanLinearSeekBar(
                        positionMsFlow = positionMsFlow,
                        durationMs = nowPlaying.track.durationMs,
                        isPlaying = nowPlaying.isPlaying,
                        isLoading = nowPlaying.isLoading,
                        reducedMotion = settings.reducedMotion,
                        onSeekMs = { ms ->
                            interactionTick++
                            onSeekMs(ms)
                        },
                        onHideControls = { controlsVisible = false },
                        badgeLabel = badgeLabel,
                        onBadgeClick = {
                            interactionTick++
                            showAudioQualityDialog = true
                        },
                    )

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.align(Alignment.CenterStart),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TvGhostIconButton(
                                icon = AmuseicIcons.Shuffle,
                                contentDescription = "Shuffle",
                                active = nowPlaying.shuffleEnabled,
                                onClick = {
                                    interactionTick++
                                    onToggleShuffle()
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            val repeatIcon = if (nowPlaying.repeatMode == RepeatMode.One) {
                                AmuseicIcons.RepeatOne
                            } else {
                                AmuseicIcons.Repeat
                            }
                            TvGhostIconButton(
                                icon = repeatIcon,
                                contentDescription = "Repeat",
                                active = nowPlaying.repeatMode != RepeatMode.Off,
                                onClick = {
                                    interactionTick++
                                    onCycleRepeat()
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            TvGhostIconButton(
                                icon = if (nowPlaying.track.isFavorited) {
                                    AmuseicIcons.FavoriteFilled
                                } else {
                                    AmuseicIcons.FavoriteOutlined
                                },
                                contentDescription = "Favorite",
                                active = nowPlaying.track.isFavorited,
                                onClick = {
                                    interactionTick++
                                    onToggleFavorite()
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                        }

                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            TvGhostIconButton(
                                icon = AmuseicIcons.Previous,
                                contentDescription = "Previous",
                                onClick = {
                                    interactionTick++
                                    onPrevious()
                                },
                                size = 44.dp,
                                iconSize = 24.dp,
                            )
                            TvCleanPlayPauseButton(
                                isPlaying = nowPlaying.isPlaying,
                                isLoading = nowPlaying.isLoading,
                                onClick = {
                                    interactionTick++
                                    onTogglePlay()
                                },
                                size = 52.dp,
                                modifier = Modifier.focusRequester(playButtonFocus),
                            )
                            TvGhostIconButton(
                                icon = AmuseicIcons.Next,
                                contentDescription = "Next",
                                onClick = {
                                    interactionTick++
                                    onNext()
                                },
                                size = 44.dp,
                                iconSize = 24.dp,
                            )
                        }

                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TvGhostIconButton(
                                icon = AmuseicIcons.LyricsOutlined,
                                contentDescription = if (stageMode == PlayerSheetMode.Lyrics) "Lyrics options" else "Lyrics",
                                active = stageMode == PlayerSheetMode.Lyrics,
                                onClick = {
                                    interactionTick++
                                    showQueueOverlay = false
                                    if (stageMode == PlayerSheetMode.Lyrics) {
                                        showLyricsSidebar = true
                                    } else {
                                        onSelectMode(PlayerSheetMode.Lyrics)
                                    }
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            TvGhostIconButton(
                                icon = AmuseicIcons.QueueOutlined,
                                contentDescription = "Up Next",
                                active = showQueueOverlay,
                                onClick = {
                                    interactionTick++
                                    showLyricsSidebar = false
                                    showQueueOverlay = !showQueueOverlay
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                            TvGhostIconButton(
                                icon = AmuseicIcons.MoreHoriz,
                                contentDescription = "More options",
                                active = cast.active || nowPlaying.sleepTimerMinutes != null,
                                onClick = {
                                    interactionTick++
                                    showLyricsSidebar = false
                                    showQueueOverlay = false
                                    showPlaybackControlsOverlay = true
                                },
                                size = 42.dp,
                                iconSize = 20.dp,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showQueueOverlay,
            enter = if (settings.reducedMotion) fadeIn() else fadeIn(tween(180)) + slideInHorizontally(tween(240)) { it / 2 },
            exit = if (settings.reducedMotion) fadeOut() else fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 2 },
            modifier = Modifier.fillMaxSize(),
        ) {
            TvFloatingQueuePanel(
                nowPlaying = nowPlaying,
                queue = queue,
                history = history,
                onPlayQueueIndex = {
                    interactionTick++
                    onPlayQueueIndex(it)
                },
                onRemoveQueueItem = {
                    interactionTick++
                    onRemoveQueueItem(it)
                },
                onMoveQueueItem = { from, toSlot ->
                    interactionTick++
                    onMoveQueueItem(from, toSlot)
                },
                onClearQueue = {
                    interactionTick++
                    onClearQueue()
                },
                onPlayHistoryTrack = {
                    interactionTick++
                    onPlayHistoryTrack(it)
                },
                onClearHistory = {
                    interactionTick++
                    onClearHistory()
                },
                onDismiss = { showQueueOverlay = false },
            )
        }

        AnimatedVisibility(
            visible = showLyricsSidebar,
            enter = if (settings.reducedMotion) fadeIn() else fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 2 },
            exit = if (settings.reducedMotion) fadeOut() else fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 2 },
            modifier = Modifier.fillMaxSize(),
        ) {
            TvLyricsOptionsSidebar(
                showTranslation = nowPlaying.showTranslation,
                showTransliteration = nowPlaying.showTransliteration,
                sing = sing,
                onToggleTranslation = {
                    interactionTick++
                    onToggleTranslation()
                },
                onToggleTransliteration = {
                    interactionTick++
                    onToggleTransliteration()
                },
                onToggleSing = {
                    interactionTick++
                    onToggleSing()
                },
                onSetSingVocalLevel = {
                    interactionTick++
                    onSetSingVocalLevel(it)
                },
                onHideLyrics = {
                    showLyricsSidebar = false
                    onSelectMode(PlayerSheetMode.Artwork)
                },
                onDismiss = { showLyricsSidebar = false },
            )
        }

        AnimatedVisibility(
            visible = showPlaybackControlsOverlay,
            enter = if (settings.reducedMotion) fadeIn() else fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 2 },
            exit = if (settings.reducedMotion) fadeOut() else fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 2 },
            modifier = Modifier.fillMaxSize(),
        ) {
            TvNowPlayingControlsOverlay(
                nowPlaying = nowPlaying,
                volumeFraction = volumeFraction,
                onAdjustVolume = ::adjustVolume,
                onOpenTrackMenu = {
                    showPlaybackControlsOverlay = false
                    onOpenTrackMenu()
                },
                onArtistClick = onArtistClick?.let { cb ->
                    {
                        showPlaybackControlsOverlay = false
                        cb()
                    }
                },
                onAlbumClick = onAlbumClick?.let { cb ->
                    {
                        showPlaybackControlsOverlay = false
                        cb()
                    }
                },
                onToggleAutoplay = onToggleAutoplay,
                onOpenSleepTimer = {
                    showPlaybackControlsOverlay = false
                    onOpenSleepTimer()
                },
                onOpenCast = {
                    showPlaybackControlsOverlay = false
                    onOpenCast()
                },
                onOpenAudioSettings = {
                    showPlaybackControlsOverlay = false
                    onOpenAudioSettings()
                },
                onDismiss = { showPlaybackControlsOverlay = false },
            )
        }

        if (showAudioQualityDialog) {
            TvAudioQualityDialog(
                badge = badgeLabel.ifBlank { "Audio Quality" },
                detail = nowPlaying.audioDetail,
                onOpenAudioSettings = {
                    showAudioQualityDialog = false
                    onOpenAudioSettings()
                },
                onDismiss = { showAudioQualityDialog = false },
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvNowPlayingStage(
    nowPlaying: NowPlayingUi,
    positionMsFlow: StateFlow<Long>,
    settings: SettingsUi,
    showLyrics: Boolean,
    controlsVisible: Boolean,
    controlsAlphaProvider: () -> Float,
    animatedArtEnabled: Boolean,
    badgeLabel: String,
    onSeekMs: (Long) -> Unit,
) {
    val density = LocalDensity.current
    val reducedMotion = settings.reducedMotion
    val controlsHeightPx = with(density) { TV_BOTTOM_CONTROLS_MASK_HEIGHT.toPx() }
    val subtitle = remember(nowPlaying.track.artist, nowPlaying.track.album) {
        listOf(nowPlaying.track.artist, nowPlaying.track.album)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
    }

    val playingScaleState = animateFloatAsState(
        targetValue = if (nowPlaying.isPlaying) 1.0f else 0.93f,
        animationSpec = if (reducedMotion) snap() else AmuseicMotion.ArtworkScaleSpringSpec,
        label = "tvArtPlayScale",
    )
    val controlsArtScaleState = animateFloatAsState(
        targetValue = if (controlsVisible) 0.86f else 1.0f,
        animationSpec = if (reducedMotion) snap() else tween(240),
        label = "tvArtControlsScale",
    )
    val verticalShiftState = animateDpAsState(
        targetValue = if (controlsVisible) (-24).dp else 0.dp,
        animationSpec = if (reducedMotion) snap() else tween(240),
        label = "tvArtVerticalShift",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val uiScale = (maxWidth.value / 1280f).coerceIn(0.65f, 1.25f)
        val tvLyricsFontSize = (42f * uiScale).roundToInt().coerceIn(24, 48)
        val tvLyricsLineSpacing = (20f * uiScale + tvLyricsFontSize * 0.4f).dp
        val tvBgSpacing = (tvLyricsFontSize * 0.36f).dp
        val hMargin = (maxWidth * 0.055f).coerceAtLeast(28.dp)
        val topMargin = (36f * uiScale).dp
        val bottomMargin = (24f * uiScale).dp
        val mainW = (maxWidth - hMargin * 2).coerceAtLeast(320.dp)
        val mainH = (maxHeight - topMargin - bottomMargin).coerceAtLeast(240.dp)

        val targetColW = if (showLyrics) {
            minOf((420f * uiScale).dp, mainW * 0.37f)
        } else {
            minOf((440f * uiScale).dp, mainW - 32.dp)
        }
        val colW by animateDpAsState(
            targetValue = targetColW,
            animationSpec = if (reducedMotion) snap() else tween(280),
            label = "tvColW",
        )
        val targetArtSide = minOf(
            targetColW,
            (mainH - (150f * uiScale).dp).coerceAtLeast((200f * uiScale).dp),
        )
        val artSide by animateDpAsState(
            targetValue = targetArtSide,
            animationSpec = if (reducedMotion) snap() else tween(280),
            label = "tvArtSide",
        )
        val targetLeftX = if (showLyrics) {
            ((mainW * 0.43f - targetColW) * 0.5f).coerceAtLeast(0.dp)
        } else {
            ((mainW - targetColW) * 0.5f).coerceAtLeast(0.dp)
        }
        val leftXState = animateDpAsState(
            targetValue = targetLeftX,
            animationSpec = if (reducedMotion) snap() else tween(320),
            label = "tvLeftX",
        )

        val lyricsLeft = hMargin + mainW * 0.43f
        val lyricsRight = (maxWidth * 0.065f).coerceAtLeast(28.dp)
        val lyricsAvailW = (maxWidth - lyricsLeft - lyricsRight).coerceAtLeast(280.dp)
        val lyricsWidth = minOf(lyricsAvailW, minOf(700.dp, mainW * 0.50f))

        AnimatedVisibility(
            visible = showLyrics,
            enter = if (reducedMotion) {
                fadeIn(snap())
            } else {
                fadeIn(tween(240)) + slideInHorizontally(tween(300)) { it / 8 }
            },
            exit = if (reducedMotion) {
                fadeOut(snap())
            } else {
                fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 8 }
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = lyricsRight)
                .width(lyricsWidth)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .tvLyricsEdgeFadeMask(
                        controlsAlphaProvider = controlsAlphaProvider,
                        controlsHeightPx = controlsHeightPx,
                    ),
            ) {
                LyricsView(
                    songKey = nowPlaying.track.id.ifBlank { nowPlaying.lyricsSongId },
                    lines = nowPlaying.lyricsLines,
                    positionMsFlow = positionMsFlow,
                    isPlaying = nowPlaying.isPlaying,
                    isLoading = nowPlaying.lyricsLoading,
                    lyricsSynced = nowPlaying.lyricsSynced,
                    showTranslation = nowPlaying.showTranslation,
                    showTransliteration = nowPlaying.showTransliteration,
                    songwriters = nowPlaying.lyricsSongwriters,
                    lyricsFontSize = tvLyricsFontSize,
                    lyricsBlurInactive = settings.lyricsBlurInactive,
                    reducedMotion = reducedMotion,
                    onSeekMs = onSeekMs,
                    onUserInteract = {},
                    modifier = Modifier.fillMaxSize(),
                    youlyPayloadJson = nowPlaying.youlyPayloadJson,
                    lyricsSource = nowPlaying.lyricsSource,
                    lyricsSourceUrl = nowPlaying.lyricsSourceUrl,
                    lyricsCurator = nowPlaying.lyricsCurator,
                    lyricsCuratorUrl = nowPlaying.lyricsCuratorUrl,
                    lyricsProvider = nowPlaying.lyricsProvider,
                    bottomOverlayHeightDp = TV_BOTTOM_CONTROLS_MASK_HEIGHT,
                    lyricsRelaxScroll = settings.lyricsRelaxScroll,
                    lyricsLargerTextMode = settings.lyricsLargerTextMode,
                    lyricsCompactPronunciation = settings.lyricsCompactPronunciation,
                    lyricsPronounceLatinWords = settings.lyricsPronounceLatinWords,
                    anchorTopRatio = TV_LYRICS_ANCHOR_TOP_RATIO,
                    lineSpacingDp = tvLyricsLineSpacing,
                    bgSpacingDp = tvBgSpacing,
                    interactive = false,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = hMargin, end = hMargin, top = topMargin, bottom = bottomMargin),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = leftXState.value.roundToPx(),
                            y = verticalShiftState.value.roundToPx(),
                        )
                    }
                    .width(colW),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvArtworkBox(
                    artworkUrl = nowPlaying.track.artworkUrl,
                    animatedVideoUrl = nowPlaying.squareVideoUrl,
                    animatedArtEnabled = animatedArtEnabled,
                    isPlaying = nowPlaying.isPlaying,
                    title = nowPlaying.track.title,
                    size = artSide,
                    cornerRadius = TV_ARTWORK_CORNER_RADIUS,
                    modifier = Modifier.graphicsLayer {
                        val s = playingScaleState.value * controlsArtScaleState.value
                        scaleX = s
                        scaleY = s
                    },
                )

                AnimatedVisibility(
                    visible = !controlsVisible,
                    enter = if (reducedMotion) {
                        fadeIn(snap())
                    } else {
                        fadeIn(tween(220)) + expandVertically(
                            animationSpec = tween(240),
                            expandFrom = Alignment.Top,
                        )
                    },
                    exit = if (reducedMotion) {
                        fadeOut(snap())
                    } else {
                        fadeOut(tween(160)) + shrinkVertically(
                            animationSpec = tween(220),
                            shrinkTowards = Alignment.Top,
                        )
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .width(artSide)
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = nowPlaying.track.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .then(if (!reducedMotion) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
                                )
                                if (nowPlaying.track.isExplicit) {
                                    TvExplicitBadge(onDarkBackdrop = true)
                                }
                            }

                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (!reducedMotion) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier),
                                )
                            }
                        }

                        TvProgressSection(
                            positionMsFlow = positionMsFlow,
                            durationMs = nowPlaying.track.durationMs,
                            isPlaying = nowPlaying.isPlaying,
                            isLoading = nowPlaying.isLoading,
                            badgeLabel = badgeLabel,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFloatingQueuePanel(
    nowPlaying: NowPlayingUi,
    queue: List<TrackUi>,
    history: List<TrackUi>,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onPlayHistoryTrack: (TrackUi) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val queueGradientHeightPx = with(density) { 40.dp.toPx() }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(32L)
        runCatching { firstFocus.requestFocus() }
    }

    var showHistoryTab by rememberSaveable { mutableStateOf(false) }
    var reorderingQueueIndex by remember { mutableIntStateOf(-1) }
    var lastReorderStartedAtMs by remember { mutableLongStateOf(-1000L) }
    var lastReorderFinishedAtMs by remember { mutableLongStateOf(-1000L) }
    var sawFreshReorderFinishDown by remember { mutableStateOf(false) }
    val rowFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    fun focusRequesterFor(idx: Int): FocusRequester = rowFocusRequesters.getOrPut(idx) { FocusRequester() }

    fun startReorder(idx: Int) {
        lastReorderStartedAtMs = android.os.SystemClock.uptimeMillis()
        sawFreshReorderFinishDown = false
        reorderingQueueIndex = idx
    }

    fun finishReorder() {
        lastReorderFinishedAtMs = android.os.SystemClock.uptimeMillis()
        sawFreshReorderFinishDown = false
        reorderingQueueIndex = -1
    }

    fun playQueueIndexGuarded(idx: Int) {
        if (reorderingQueueIndex >= 0 ||
            android.os.SystemClock.uptimeMillis() - lastReorderFinishedAtMs <= 450L
        ) {
            return
        }
        onPlayQueueIndex(idx)
    }

    val currentIndex = remember(queue, nowPlaying.track.id) {
        if (nowPlaying.track.id.isBlank()) -1
        else queue.indexOfFirst { it.id == nowPlaying.track.id }
    }
    val minReorderIndex = if (currentIndex >= 0) currentIndex + 1 else 0
    val maxReorderIndex = queue.lastIndex

    LaunchedEffect(showHistoryTab, minReorderIndex, maxReorderIndex) {
        if (showHistoryTab || (reorderingQueueIndex >= 0 && reorderingQueueIndex !in minReorderIndex..maxReorderIndex)) {
            finishReorder()
        }
    }

    LaunchedEffect(reorderingQueueIndex, queue) {
        if (reorderingQueueIndex in minReorderIndex..maxReorderIndex) {
            delay(24L)
            runCatching { focusRequesterFor(reorderingQueueIndex).requestFocus() }
        }
    }

    BackHandler(enabled = reorderingQueueIndex >= 0) {
        finishReorder()
    }

    fun moveReorderingItem(delta: Int) {
        val from = reorderingQueueIndex
        if (from !in minReorderIndex..maxReorderIndex) return
        val to = (from + delta).coerceIn(minReorderIndex, maxReorderIndex)
        if (to == from) return
        val slot = if (to > from) to + 1 else to
        onMoveQueueItem(from, slot)
        reorderingQueueIndex = to
    }

    val indexedQueue = remember(queue) { queue.mapIndexed { idx, track -> idx to track } }
    val currentEntry = if (currentIndex in indexedQueue.indices) indexedQueue[currentIndex] else null
    val upcomingEntries = remember(indexedQueue, currentIndex) {
        if (currentIndex >= 0) indexedQueue.drop(currentIndex + 1) else indexedQueue
    }
    val upNextManual = remember(upcomingEntries) { upcomingEntries.filter { !it.second.isAutoplay } }
    val upNextAutoplay = remember(upcomingEntries) { upcomingEntries.filter { it.second.isAutoplay } }
    val canReorderAny = upcomingEntries.size > 1
    val panelShape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(end = 28.dp, top = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .fillMaxHeight()
                .onPreviewKeyEvent { keyEvent ->
                    if (reorderingQueueIndex < 0) return@onPreviewKeyEvent false
                    val code = keyEvent.nativeKeyEvent.keyCode
                    val isConfirmKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        code == AndroidKeyEvent.KEYCODE_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_BUTTON_A
                    if (isConfirmKey) {
                        return@onPreviewKeyEvent when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (keyEvent.nativeKeyEvent.repeatCount == 0 &&
                                    android.os.SystemClock.uptimeMillis() - lastReorderStartedAtMs > 220L
                                ) {
                                    sawFreshReorderFinishDown = true
                                }
                                true
                            }
                            KeyEventType.KeyUp -> {
                                if (sawFreshReorderFinishDown) {
                                    finishReorder()
                                }
                                true
                            }
                            else -> true
                        }
                    }
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            moveReorderingItem(-1)
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            moveReorderingItem(+1)
                            true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                        -> true
                        AndroidKeyEvent.KEYCODE_BACK -> {
                            finishReorder()
                            true
                        }
                        else -> false
                    }
                }
                .shadow(24.dp, shape = panelShape, clip = false)
                .clip(panelShape)
                .background(Color(0xF2141416))
                .border(1.dp, Color.White.copy(alpha = 0.12f), panelShape)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvYtmTextTab(
                        label = "Up Next",
                        selected = !showHistoryTab,
                        onClick = { showHistoryTab = false },
                        modifier = Modifier.focusRequester(firstFocus),
                    )
                    TvYtmTextTab(
                        label = "History",
                        selected = showHistoryTab,
                        onClick = {
                            reorderingQueueIndex = -1
                            showHistoryTab = true
                        },
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!showHistoryTab && queue.size > 1) {
                        TvYtmTextTab(
                            label = "Clear",
                            selected = false,
                            onClick = {
                                reorderingQueueIndex = -1
                                onClearQueue()
                            },
                        )
                    } else if (showHistoryTab && history.isNotEmpty()) {
                        TvYtmTextTab(
                            label = "Clear",
                            selected = false,
                            onClick = onClearHistory,
                        )
                    }
                    TvGhostIconButton(
                        icon = AmuseicIcons.Close,
                        contentDescription = "Close queue",
                        onClick = {
                            reorderingQueueIndex = -1
                            onDismiss()
                        },
                        size = 36.dp,
                        iconSize = 18.dp,
                    )
                }
            }

            if (!showHistoryTab) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .appleMusicQueueMask(
                            controlsAlphaProvider = { 0f },
                            controlsHeightPx = 0f,
                            queueGradientHeightPx = queueGradientHeightPx,
                        ),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (currentEntry != null) {
                        val (curIdx, curTrack) = currentEntry
                        item(key = "q_current_${curTrack.id}_$curIdx") {
                            TvYtmQueueTrackRow(
                                track = curTrack,
                                isPlaying = true,
                                onClick = { playQueueIndexGuarded(curIdx) },
                                onRemove = null,
                            )
                        }
                    }

                    if (upNextManual.isNotEmpty()) {
                        item(key = "q_header_continue") {
                            Text(
                                text = "UP NEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.56f),
                                modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                            )
                        }
                        items(upNextManual, key = { (idx, t) -> "q_up_${t.id}_$idx" }) { (idx, track) ->
                            val rowReordering = reorderingQueueIndex == idx
                            TvYtmQueueTrackRow(
                                track = track,
                                isPlaying = false,
                                isReordering = rowReordering,
                                canMoveUp = idx > minReorderIndex,
                                canMoveDown = idx < maxReorderIndex,
                                surfaceModifier = Modifier.focusRequester(focusRequesterFor(idx)),
                                onClick = {
                                    if (rowReordering || reorderingQueueIndex >= 0) {
                                        finishReorder()
                                    } else {
                                        playQueueIndexGuarded(idx)
                                    }
                                },
                                onLongClick = if (canReorderAny) {
                                    {
                                        if (rowReordering) finishReorder() else startReorder(idx)
                                    }
                                } else {
                                    null
                                },
                                onFinishReorder = ::finishReorder,
                                onRemove = if (reorderingQueueIndex >= 0) null else ({ onRemoveQueueItem(idx) }),
                            )
                        }
                    }

                    if (upNextAutoplay.isNotEmpty()) {
                        item(key = "q_header_autoplay") {
                            Text(
                                text = "AUTOPLAY",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.56f),
                                modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp),
                            )
                        }
                        items(upNextAutoplay, key = { (idx, t) -> "q_auto_${t.id}_$idx" }) { (idx, track) ->
                            val rowReordering = reorderingQueueIndex == idx
                            TvYtmQueueTrackRow(
                                track = track,
                                isPlaying = false,
                                isReordering = rowReordering,
                                canMoveUp = idx > minReorderIndex,
                                canMoveDown = idx < maxReorderIndex,
                                surfaceModifier = Modifier.focusRequester(focusRequesterFor(idx)),
                                onClick = {
                                    if (rowReordering || reorderingQueueIndex >= 0) {
                                        finishReorder()
                                    } else {
                                        playQueueIndexGuarded(idx)
                                    }
                                },
                                onLongClick = if (canReorderAny) {
                                    {
                                        if (rowReordering) finishReorder() else startReorder(idx)
                                    }
                                } else {
                                    null
                                },
                                onFinishReorder = ::finishReorder,
                                onRemove = if (reorderingQueueIndex >= 0) null else ({ onRemoveQueueItem(idx) }),
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .appleMusicQueueMask(
                            controlsAlphaProvider = { 0f },
                            controlsHeightPx = 0f,
                            queueGradientHeightPx = queueGradientHeightPx,
                        ),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (history.isEmpty()) {
                        item {
                            Text(
                                text = "No recently played tracks yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    } else {
                        itemsIndexed(history, key = { idx, t -> "hist_${t.id}_$idx" }) { _, track ->
                            TvYtmQueueTrackRow(
                                track = track,
                                isPlaying = false,
                                onClick = { onPlayHistoryTrack(track) },
                                onRemove = null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvProgressSection(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    badgeLabel: String,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val activelyPlaying = isPlaying && !isLoading
    val interpolatedPosMsState = remember(durationMs) { mutableLongStateOf(positionMsFlow.value.coerceAtLeast(0L)) }

    LaunchedEffect(positionMsFlow, durationMs, activelyPlaying) {
        positionMsFlow.collectLatest { livePosMs ->
            val basePos = livePosMs.coerceAtLeast(0L)
            interpolatedPosMsState.longValue = basePos
            if (activelyPlaying) {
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

    val waveAmplitudeState = animateFloatAsState(
        targetValue = if (activelyPlaying && !reducedMotion) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tvWaveAmp",
    )
    val phaseState = if (activelyPlaying && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "tvWavePhase")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart,
            ),
            label = "tvWaveAngle",
        )
    } else {
        null
    }
    val wavePath = remember { Path() }
    val density = LocalDensity.current
    val waveStroke = remember(density) {
        Stroke(
            width = with(density) { 3.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val isAtmos = badgeLabel.contains("Atmos", ignoreCase = true) ||
        badgeLabel.contains("Dolby", ignoreCase = true) ||
        badgeLabel.contains("Spatial", ignoreCase = true)
    val isLossless = badgeLabel.contains("Lossless", ignoreCase = true)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
        ) {
            val w = size.width
            val cy = size.height / 2f
            val trackStroke = 3.dp.toPx()
            val thumbW = 4.dp.toPx()
            val thumbH = 12.dp.toPx()
            val gap = 5.dp.toPx()
            val pad = thumbW / 2f + 1.dp.toPx()
            val usableW = (w - pad * 2f).coerceAtLeast(1f)
            val progress = if (durationMs > 0L) {
                (interpolatedPosMsState.longValue.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val thumbX = pad + usableW * progress
            val activeEnd = (thumbX - gap).coerceAtLeast(pad)
            val inactiveStart = (thumbX + gap).coerceAtMost(w - pad)
            val maxAmpPx = 2.6.dp.toPx() * waveAmplitudeState.value
            val wavelengthPx = 20.dp.toPx()
            val phase = phaseState?.value ?: 0f

            if (inactiveStart < w - pad - 1f) {
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(inactiveStart, cy),
                    end = Offset(w - pad, cy),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round,
                )
            }

            if (activeEnd > pad + 1f) {
                if (maxAmpPx > 0.1f) {
                    wavePath.reset()
                    val step = 2.5f
                    var x = pad
                    var first = true
                    while (x <= activeEnd) {
                        val edgeFade = (minOf(x - pad, activeEnd - x) / 10f).coerceIn(0f, 1f)
                        val angle = ((x - pad) / wavelengthPx) * (2f * PI.toFloat()) - phase
                        val y = cy + sin(angle) * maxAmpPx * edgeFade
                        if (first) {
                            wavePath.moveTo(x, y)
                            first = false
                        } else {
                            wavePath.lineTo(x, y)
                        }
                        x += step
                    }
                    wavePath.lineTo(activeEnd, cy)
                    drawPath(
                        path = wavePath,
                        color = Color.White.copy(alpha = 0.94f),
                        style = waveStroke,
                    )
                } else {
                    drawLine(
                        color = Color.White.copy(alpha = 0.94f),
                        start = Offset(pad, cy),
                        end = Offset(activeEnd, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbX - thumbW / 2f, cy - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
            )
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
        ) {
            val displayedSec by remember(durationMs) {
                derivedStateOf { interpolatedPosMsState.longValue / 1000L }
            }
            val displayedMs = displayedSec * 1000L
            val remainingMs = (durationMs - displayedMs).coerceAtLeast(0L)
            Text(
                text = formatDurationMs(displayedMs),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.60f),
                modifier = Modifier.align(Alignment.CenterStart),
            )
            if (badgeLabel.isNotBlank()) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isAtmos || isLossless) {
                        Icon(
                            painter = painterResource(
                                if (isAtmos) R.drawable.ic_badges_dolby_atmos else R.drawable.ic_badges_lossless,
                            ),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(width = 14.dp, height = if (isAtmos) 10.dp else 9.dp),
                        )
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = if (durationMs > 0L) "-${formatDurationMs(remainingMs)}" else "0:00",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.60f),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun TvYtmTextTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(TvShapes.Pill),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = if (selected) Color.White else Color.White.copy(alpha = 0.66f),
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0F0F0F),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun TvYtmQueueTrackRow(
    track: TrackUi,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    isReordering: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    surfaceModifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFinishReorder: (() -> Unit)? = null,
) {
    val palette = LocalTvPalette.current
    var isFocused by remember { mutableStateOf(false) }
    var lastLongClickAtMs by remember { mutableLongStateOf(-1000L) }
    val rowShape = RoundedCornerShape(10.dp)
    val thumbShape = RoundedCornerShape(8.dp)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = {
                if (android.os.SystemClock.uptimeMillis() - lastLongClickAtMs > 500L) {
                    if (isReordering) {
                        onFinishReorder?.invoke()
                    } else {
                        onClick()
                    }
                }
            },
            onLongClick = onLongClick?.let { cb ->
                {
                    lastLongClickAtMs = android.os.SystemClock.uptimeMillis()
                    cb()
                }
            },
            modifier = surfaceModifier
                .weight(1f)
                .onFocusChanged { isFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = rowShape, focusedShape = rowShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = when {
                    isReordering -> palette.primaryContainer.copy(alpha = 0.88f)
                    isPlaying -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                },
                contentColor = if (isReordering) palette.onPrimaryContainer else Color.White,
                focusedContainerColor = if (isReordering) {
                    palette.primaryContainer.copy(alpha = 0.94f)
                } else {
                    Color.White.copy(alpha = 0.16f)
                },
                focusedContentColor = if (isReordering) palette.onPrimaryContainer else Color.White,
            ),
            border = ClickableSurfaceDefaults.border(
                border = if (isReordering) {
                    Border(BorderStroke(2.dp, palette.primary), shape = rowShape)
                } else {
                    Border.None
                },
                focusedBorder = if (isReordering) {
                    Border(BorderStroke(2.dp, palette.primary), shape = rowShape)
                } else {
                    Border.None
                },
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (isReordering) 1.025f else 1.01f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .then(
                            if (isFocused || isReordering) {
                                Modifier.border(2.dp, if (isReordering) palette.primary else Color.White, thumbShape)
                            } else {
                                Modifier
                            },
                        )
                        .padding(if (isFocused || isReordering) 2.dp else 0.dp)
                        .clip(RoundedCornerShape(if (isFocused || isReordering) 6.dp else 8.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = resizedArtworkUrl(track.artworkUrl, 192),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.48f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            TvPlayingEqualizerBars(
                                color = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isPlaying || isFocused || isReordering) FontWeight.Bold else FontWeight.Medium,
                        color = if (isReordering) palette.onPrimaryContainer else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (track.artist.isNotBlank()) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isReordering) {
                                palette.onPrimaryContainer.copy(alpha = 0.78f)
                            } else {
                                Color.White.copy(alpha = 0.68f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (isReordering) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy((-4).dp),
                        modifier = Modifier.padding(end = 2.dp),
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.ChevronUp,
                            contentDescription = "Move up",
                            tint = palette.onPrimaryContainer.copy(alpha = if (canMoveUp) 1f else 0.28f),
                            modifier = Modifier.size(18.dp),
                        )
                        Icon(
                            imageVector = AmuseicIcons.ChevronDown,
                            contentDescription = "Move down",
                            tint = palette.onPrimaryContainer.copy(alpha = if (canMoveDown) 1f else 0.28f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else if (track.durationMs > 0L) {
                    Text(
                        text = formatDurationMs(track.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.56f),
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
            }
        }

        if (onRemove != null && !isReordering) {
            TvGhostIconButton(
                icon = AmuseicIcons.Close,
                contentDescription = "Remove from queue",
                onClick = onRemove,
                size = 34.dp,
                iconSize = 16.dp,
            )
        }
    }
}

@Composable
private fun TvCleanLinearSeekBar(
    positionMsFlow: StateFlow<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    reducedMotion: Boolean = false,
    onSeekMs: (Long) -> Unit,
    onHideControls: () -> Unit,
    badgeLabel: String,
    onBadgeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activelyPlaying = isPlaying && !isLoading
    var focused by remember { mutableStateOf(false) }
    var pendingSeekMs by remember(durationMs) { mutableLongStateOf(-1L) }
    var lastSeekStepAtMs by remember(durationMs) { mutableLongStateOf(0L) }
    val interpolatedPosMsState = remember(durationMs) { mutableLongStateOf(positionMsFlow.value.coerceAtLeast(0L)) }
    val waveAmplitudeState = animateFloatAsState(
        targetValue = if (activelyPlaying && !reducedMotion) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tvSeekWaveAmp",
    )
    val thumbScaleState = animateFloatAsState(
        targetValue = if (focused) 1.32f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvSeekThumbScale",
    )
    val phaseState = if (activelyPlaying && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "tvSeekWavePhase")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart,
            ),
            label = "tvSeekWaveAngle",
        )
    } else {
        null
    }
    val wavePath = remember { Path() }

    LaunchedEffect(lastSeekStepAtMs) {
        if (lastSeekStepAtMs > 0L) {
            delay(500L)
            pendingSeekMs = -1L
        }
    }

    LaunchedEffect(positionMsFlow, durationMs, activelyPlaying, pendingSeekMs) {
        positionMsFlow.collectLatest { livePosMs ->
            val basePos = livePosMs.coerceAtLeast(0L)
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
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP) {
                        onHideControls()
                        return@onPreviewKeyEvent true
                    }
                    if (durationMs <= 0L) return@onPreviewKeyEvent false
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
                focusedContainerColor = Color.White.copy(alpha = 0.10f),
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.78f)),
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
                val trackStroke = (if (focused) 4.dp else 3.2.dp).toPx()
                val thumbW = 4.5.dp.toPx() * (if (focused) 1.15f else 1f)
                val thumbH = 14.dp.toPx() * thumbScaleState.value
                val gap = 6.dp.toPx()
                val pad = thumbW / 2f + 2.dp.toPx()
                val usableW = (w - pad * 2f).coerceAtLeast(1f)
                val progress = if (durationMs > 0L) {
                    (currentEffectivePosMs().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val thumbX = pad + usableW * progress
                val activeEnd = (thumbX - gap).coerceAtLeast(pad)
                val inactiveStart = (thumbX + gap).coerceAtMost(w - pad)
                val maxAmpPx = 3.0.dp.toPx() * waveAmplitudeState.value
                val wavelengthPx = 22.dp.toPx()
                val phase = phaseState?.value ?: 0f

                if (inactiveStart < w - pad - 1f) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.24f),
                        start = Offset(inactiveStart, cy),
                        end = Offset(w - pad, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }

                if (activeEnd > pad + 1f) {
                    if (maxAmpPx > 0.1f) {
                        wavePath.reset()
                        val step = 2.5f
                        var x = pad
                        var first = true
                        while (x <= activeEnd) {
                            val edgeFade = (minOf(x - pad, activeEnd - x) / 10f).coerceIn(0f, 1f)
                            val angle = ((x - pad) / wavelengthPx) * (2f * PI.toFloat()) - phase
                            val y = cy + sin(angle) * maxAmpPx * edgeFade
                            if (first) {
                                wavePath.moveTo(x, y)
                                first = false
                            } else {
                                wavePath.lineTo(x, y)
                            }
                            x += step
                        }
                        wavePath.lineTo(activeEnd, cy)
                        drawPath(
                            path = wavePath,
                            color = Color.White,
                            style = Stroke(
                                width = trackStroke,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    } else {
                        drawLine(
                            color = Color.White,
                            start = Offset(pad, cy),
                            end = Offset(activeEnd, cy),
                            strokeWidth = trackStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                drawRoundRect(
                    color = Color.White,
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
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.76f),
            )
            if (focused) {
                Text(
                    text = "◀ / ▶  Seek 10s",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            } else if (badgeLabel.isNotBlank()) {
                TvQualityPill(label = badgeLabel, onClick = onBadgeClick)
            }
            Text(
                text = if (durationMs > 0L) "-${formatDurationMs(remainingMs)}" else "0:00",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.76f),
            )
        }
    }
}

@Composable
private fun TvGhostIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = IconButtonDefaults.shape(shape = CircleShape, focusedShape = TvShapes.ButtonFocused),
        colors = IconButtonDefaults.colors(
            containerColor = if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent,
            contentColor = if (active) Color.White else Color.White.copy(alpha = 0.78f),
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0F0F0F),
        ),
        scale = IconButtonDefaults.scale(focusedScale = 1.08f),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun TvCleanPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = IconButtonDefaults.shape(shape = CircleShape, focusedShape = TvShapes.ButtonFocused),
        colors = IconButtonDefaults.colors(
            containerColor = Color.White,
            contentColor = Color(0xFF0F0F0F),
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0F0F0F),
        ),
        scale = IconButtonDefaults.scale(focusedScale = 1.10f),
        glow = IconButtonDefaults.glow(
            focusedGlow = Glow(elevationColor = Color.White.copy(alpha = 0.40f), elevation = 12.dp),
        ),
    ) {
        when {
            isLoading -> ExpressiveLoadingIndicator(
                color = Color(0xFF0F0F0F),
                modifier = Modifier.size(26.dp),
            )
            isPlaying -> Icon(
                imageVector = AmuseicIcons.Pause,
                contentDescription = "Pause",
                modifier = Modifier.size(26.dp),
            )
            else -> Icon(
                imageVector = AmuseicIcons.Play,
                contentDescription = "Play",
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun TvNowPlayingControlsOverlay(
    nowPlaying: NowPlayingUi,
    volumeFraction: Float,
    onAdjustVolume: (Float) -> Unit,
    onOpenTrackMenu: () -> Unit,
    onArtistClick: (() -> Unit)?,
    onAlbumClick: (() -> Unit)?,
    onToggleAutoplay: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(32L)
        runCatching { firstFocus.requestFocus() }
    }

    val sleepLabel = nowPlaying.sleepTimerMinutes?.let { "Sleep Timer: ${it}m" } ?: "Sleep Timer: Off"
    val panelShape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(end = 28.dp, top = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight()
                .shadow(24.dp, shape = panelShape, clip = false)
                .clip(panelShape)
                .background(Color(0xF2141416))
                .border(1.dp, Color.White.copy(alpha = 0.12f), panelShape)
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "More",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = nowPlaying.track.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.66f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TvGhostIconButton(
                    icon = AmuseicIcons.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    size = 36.dp,
                    iconSize = 18.dp,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TvShapes.ListItem)
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvGhostIconButton(
                    icon = AmuseicIcons.VolumeLow,
                    contentDescription = "Volume down",
                    onClick = { onAdjustVolume(-0.1f) },
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Text(
                    text = "Volume ${(volumeFraction * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
                TvGhostIconButton(
                    icon = AmuseicIcons.VolumeHigh,
                    contentDescription = "Volume up",
                    onClick = { onAdjustVolume(0.1f) },
                    size = 34.dp,
                    iconSize = 18.dp,
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item { TvOverlayPillButton("Track Options (Credits, Station…)", onOpenTrackMenu, Modifier.focusRequester(firstFocus)) }
                if (onArtistClick != null) item { TvOverlayPillButton("Go to Artist", onArtistClick) }
                if (onAlbumClick != null) item { TvOverlayPillButton("Go to Album", onAlbumClick) }
                item {
                    TvSidebarToggleRow(
                        icon = AmuseicIcons.QueueOutlined,
                        label = "Autoplay",
                        checked = nowPlaying.autoplayEnabled,
                        onClick = onToggleAutoplay,
                    )
                }
                item { TvOverlayPillButton(sleepLabel, onOpenSleepTimer) }
                item { TvOverlayPillButton("Cast & Speakers", onOpenCast) }
                item { TvOverlayPillButton("Audio & Quality Settings", onOpenAudioSettings) }
            }
        }
    }
}

@Composable
private fun TvOverlayPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = TvShapes.ListItem, focusedShape = TvShapes.ListItemFocused),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0F0F0F),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TvLyricsOptionsSidebar(
    showTranslation: Boolean,
    showTransliteration: Boolean,
    sing: SingUi,
    onToggleTranslation: () -> Unit,
    onToggleTransliteration: () -> Unit,
    onToggleSing: () -> Unit,
    onSetSingVocalLevel: (Float) -> Unit,
    onHideLyrics: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(32L)
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(end = 28.dp, top = 28.dp, bottom = 28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(340.dp)
                .fillMaxHeight()
                .shadow(24.dp, shape = panelShape, clip = false)
                .clip(panelShape)
                .background(Color(0xF2141416))
                .border(1.dp, Color.White.copy(alpha = 0.12f), panelShape)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Lyrics",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                TvGhostIconButton(
                    icon = AmuseicIcons.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    size = 36.dp,
                    iconSize = 18.dp,
                )
            }

            Spacer(Modifier.height(4.dp))

            TvSidebarToggleRow(
                icon = AmuseicIcons.Translation,
                label = "Translation",
                checked = showTranslation,
                onClick = onToggleTranslation,
                modifier = Modifier.focusRequester(firstFocus),
            )

            TvSidebarToggleRow(
                icon = AmuseicIcons.Pronunciation,
                label = "Transliteration",
                checked = showTransliteration,
                onClick = onToggleTransliteration,
            )

            if (sing.downloading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TvShapes.ListItem)
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = AmuseicIcons.Sing,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Apple Music Sing",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                    }
                    CircularWavyProgressIndicator(
                        progress = { sing.downloadProgress },
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.28f),
                    )
                }
            } else if (sing.available) {
                TvSidebarToggleRow(
                    icon = AmuseicIcons.Sing,
                    label = "Apple Music Sing",
                    checked = sing.enabled,
                    onClick = onToggleSing,
                )
                if (sing.enabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TvShapes.ListItem)
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvGhostIconButton(
                            icon = AmuseicIcons.VolumeLow,
                            contentDescription = "Lower vocals",
                            onClick = { onSetSingVocalLevel((sing.vocalLevel - 0.1f).coerceIn(0f, 1f)) },
                            size = 34.dp,
                            iconSize = 18.dp,
                        )
                        Text(
                            text = "Vocals ${(sing.vocalLevel * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                        TvGhostIconButton(
                            icon = AmuseicIcons.VolumeHigh,
                            contentDescription = "Raise vocals",
                            onClick = { onSetSingVocalLevel((sing.vocalLevel + 0.1f).coerceIn(0f, 1f)) },
                            size = 34.dp,
                            iconSize = 18.dp,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )

            Surface(
                onClick = onHideLyrics,
                modifier = Modifier.fillMaxWidth(),
                shape = ClickableSurfaceDefaults.shape(TvShapes.ListItem),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.White.copy(alpha = 0.08f),
                    contentColor = Color.White.copy(alpha = 0.88f),
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color(0xFF0F0F0F),
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = AmuseicIcons.LyricsOutlined,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Hide Lyrics",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSidebarToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = TvShapes.ListItem, focusedShape = TvShapes.ListItemFocused),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (checked) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color(0xFF0F0F0F),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (checked) "On" else "Off",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvArtworkBox(
    artworkUrl: String,
    animatedVideoUrl: String,
    animatedArtEnabled: Boolean,
    isPlaying: Boolean,
    title: String,
    size: Dp,
    cornerRadius: Dp,
    borderColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .shadow(24.dp, shape = shape, clip = false)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(1.dp, borderColor, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        Crossfade(
            targetState = artworkUrl,
            animationSpec = tween(320),
            label = "tvArtworkCrossfade",
            modifier = Modifier.fillMaxSize(),
        ) { url ->
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (animatedArtEnabled && animatedVideoUrl.isNotBlank()) {
            AnimatedArtworkVideo(
                videoUrl = animatedVideoUrl,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun TvAudioQualityDialog(
    badge: String,
    detail: String,
    onOpenAudioSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    val isAtmos = badge.contains("Atmos", ignoreCase = true) ||
        badge.contains("Dolby", ignoreCase = true) ||
        badge.contains("Spatial", ignoreCase = true)
    val isLossless = badge.contains("Lossless", ignoreCase = true)
    TvDialogContainer(onDismiss = onDismiss, width = 460.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                isAtmos -> Icon(
                    painter = painterResource(R.drawable.ic_badges_dolby_atmos),
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(24.dp),
                )
                isLossless -> Icon(
                    painter = painterResource(R.drawable.ic_badges_lossless),
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(24.dp),
                )
                else -> Icon(
                    imageVector = AmuseicIcons.Waveform,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = badge,
                style = MaterialTheme.typography.headlineSmall,
                color = palette.onSurface,
            )
        }
        Text(
            text = detail.ifBlank { "Streaming at your configured Apple Music audio quality tier." },
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
            TvOutlinedActionButton(text = "Close", onClick = onDismiss)
            TvPrimaryButton(text = "Audio Settings", onClick = onOpenAudioSettings)
        }
    }
}
