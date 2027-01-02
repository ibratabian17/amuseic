package com.amuseic.app.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.CastStateUi
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.PlayerSheetMode
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.bridge.RepeatMode
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.ExpressiveWavySeekBar
import com.amuseic.app.ui.player.lyrics.LyricsView
import com.amuseic.app.ui.screens.formatDurationMs
import com.amuseic.app.ui.motion.AmuseicMotion
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NowPlayingSheet(
    nowPlaying: NowPlayingUi,
    queue: List<TrackUi>,
    history: List<TrackUi>,
    cast: CastStateUi = CastStateUi(),
    sing: SingUi = SingUi(),
    lyricsFontSize: Int = 34,
    lyricsBlurInactive: Boolean = true,
    lyricsOfflineRomanization: Boolean = false,
    reducedMotion: Boolean = false,
    animatedArt: Boolean = true,
    positionMsFlow: StateFlow<Long> = remember(nowPlaying.positionMs) { MutableStateFlow(nowPlaying.positionMs) },
    onCollapse: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleTransliteration: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onOpenCast: () -> Unit = {},
    onToggleSing: () -> Unit = {},
    onSetSingVocalLevel: (Float) -> Unit = {},
    onSelectMode: (PlayerSheetMode) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit = {},
    onMoveQueueItem: (fromIndex: Int, toSlot: Int) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit = {},
    onPlayHistoryTrack: (TrackUi) -> Unit,
    onClearHistory: () -> Unit = {},
    onOpenLyricsSnippet: () -> Unit = {},
    lyricsRelaxScroll: Boolean = false,
    lyricsLargerTextMode: String = "lyrics",
    lyricsCompactPronunciation: Boolean = true,
    lyricsPronounceLatinWords: Boolean = true,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    onAlbumClick: (() -> Unit)? = null,
    onOpenAudioSettings: (() -> Unit)? = null,
    isVisible: Boolean = true,
    hideHeroArtworkForMorph: Boolean = false,
    onHeroArtworkBoundsChanged: (Rect) -> Unit = {},
    onCollapseDragStart: (() -> Unit)? = null,
    onCollapseDrag: ((Float) -> Unit)? = null,
    onCollapseDragEnd: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 140.dp.toPx() }
    val queueGradientHeightPx = with(density) { 16.dp.toPx() }
    val defaultOverlayControlsPx = with(density) { 216.dp.toPx() }

    val fallbackBgColor = remember(nowPlaying.track.bgColor, nowPlaying.track.artworkColors) {
        val primaryHex = nowPlaying.track.bgColor.ifBlank {
            nowPlaying.track.artworkColors.firstOrNull().orEmpty()
        }
        parseHexColor(primaryHex, Color(0xFF14141C))
    }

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
    var lastNonZeroVolume by remember { mutableFloatStateOf(volumeFraction.coerceAtLeast(0.35f)) }
    var isVolDragging by remember { mutableStateOf(false) }

    DisposableEffect(context, audioManager, maxStreamVol) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!isVolDragging && audioManager != null) {
                    val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val frac = (cur.toFloat() / maxStreamVol.toFloat()).coerceIn(0f, 1f)
                    volumeFraction = frac
                    if (frac > 0.01f) lastNonZeroVolume = frac
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    fun applyMediaVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        volumeFraction = clamped
        if (clamped > 0.01f) lastNonZeroVolume = clamped
        audioManager?.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            (clamped * maxStreamVol).roundToInt().coerceIn(0, maxStreamVol),
            0,
        )
    }

    // Lyrics auto-hides controls after 3000ms while playing; Queue only hides on scroll/overscroll.
    var overlayControlsVisible by remember { mutableStateOf(true) }
    var controlsAnimDurationMs by remember { mutableIntStateOf(APPLE_CONTROLS_FADE_MS) }
    var controlsTimerTick by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isListDragging by remember { mutableStateOf(false) }
    var scrollAccumPx by remember { mutableFloatStateOf(0f) }
    var overlayControlsHeightPx by remember { mutableFloatStateOf(defaultOverlayControlsPx) }
    val overlayControlsHeightDp = with(density) { overlayControlsHeightPx.toDp() }

    fun showOverlayControls(fast: Boolean = false) {
        controlsAnimDurationMs = if (fast) APPLE_CONTROLS_SCROLL_FADE_MS else APPLE_CONTROLS_FADE_MS
        overlayControlsVisible = true
        scrollAccumPx = 0f
        controlsTimerTick++
    }

    fun hideOverlayControls(fast: Boolean = false) {
        controlsAnimDurationMs = if (fast) APPLE_CONTROLS_SCROLL_FADE_MS else APPLE_CONTROLS_FADE_MS
        overlayControlsVisible = false
        scrollAccumPx = 0f
    }

    fun resetAutoHideTimer() {
        if (overlayControlsVisible) {
            controlsTimerTick++
        }
    }

    // dy > 0 = scrolling down, dy < 0 = scrolling up
    fun handleOverlayScrollDelta(dyPx: Float) {
        if ((scrollAccumPx > 0f && dyPx < 0f) || (scrollAccumPx < 0f && dyPx > 0f)) {
            scrollAccumPx = 0f
        }
        if (dyPx > 0f && overlayControlsVisible) {
            scrollAccumPx += dyPx
            if (scrollAccumPx > APPLE_SCROLL_HIDE_THRESHOLD_PX) {
                hideOverlayControls(fast = true)
            }
        } else if (dyPx < 0f && !overlayControlsVisible) {
            scrollAccumPx += dyPx
            if (abs(scrollAccumPx) > APPLE_SCROLL_SHOW_THRESHOLD_PX) {
                showOverlayControls(fast = true)
            }
        }
    }

    LaunchedEffect(nowPlaying.sheetMode) {
        isListDragging = false
        showOverlayControls(fast = false)
    }

    LaunchedEffect(
        isVisible,
        nowPlaying.sheetMode,
        overlayControlsVisible,
        controlsTimerTick,
        nowPlaying.isPlaying,
        isScrubbing,
        isListDragging,
    ) {
        if (isVisible &&
            (nowPlaying.sheetMode == PlayerSheetMode.Lyrics || nowPlaying.sheetMode == PlayerSheetMode.Queue) &&
            overlayControlsVisible &&
            nowPlaying.isPlaying &&
            !isScrubbing &&
            !isListDragging
        ) {
            delay(APPLE_LYRICS_AUTO_HIDE_MS)
            hideOverlayControls(fast = false)
        }
    }

    val controlsAlphaState = animateFloatAsState(
        targetValue = if (overlayControlsVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else controlsAnimDurationMs,
            easing = if (overlayControlsVisible) AppleAccelerateEasing else AppleDecelerateEasing,
        ),
        label = "appleControlsAlpha",
    )
    val controlsAlphaProvider: () -> Float = remember(controlsAlphaState) { { controlsAlphaState.value } }
    val showOverlayControlsUi by remember {
        derivedStateOf { overlayControlsVisible || controlsAlphaState.value > 0.01f }
    }

    val motionScheme = MaterialTheme.motionScheme
    val artworkScaleState = animateFloatAsState(
        targetValue = if (nowPlaying.isPlaying) 1.0f else 0.93f,
        animationSpec = if (reducedMotion) snap() else AmuseicMotion.ArtworkScaleSpringSpec,
        label = "artworkScale",
    )

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDraggingY by remember { mutableStateOf(false) }
    val animatedDragYState = animateFloatAsState(
        targetValue = if (isDraggingY) dragOffsetY else 0f,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultSpatialSpec(),
        label = "sheetDragY",
    )
    val sheetCorner by animateDpAsState(
        targetValue = if (isDraggingY && dragOffsetY > 4f) {
            (dragOffsetY * 0.35f + 12f).coerceAtMost(34f).dp
        } else {
            0.dp
        },
        animationSpec = if (reducedMotion) snap() else motionScheme.fastSpatialSpec(),
        label = "sheetCorner",
    )
    val grabberWidth by animateDpAsState(
        targetValue = if (isDraggingY) 44.dp else 38.dp,
        animationSpec = if (reducedMotion) snap() else motionScheme.fastSpatialSpec(),
        label = "grabberWidth",
    )

    var artSwipeX by remember { mutableFloatStateOf(0f) }
    var isSwipingArt by remember { mutableStateOf(false) }
    val animatedArtSwipeXState = animateFloatAsState(
        targetValue = if (isSwipingArt) artSwipeX else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "artSwipeX",
    )

    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioQualitySheet by remember { mutableStateOf(false) }

    val badgeLabel = remember(nowPlaying.audioBadge, nowPlaying.isPreview) {
        nowPlaying.audioBadge.ifBlank { if (nowPlaying.isPreview) "PREVIEW" else "" }
    }

    val currentOnCollapseDragStart by rememberUpdatedState(onCollapseDragStart)
    val currentOnCollapseDrag by rememberUpdatedState(onCollapseDrag)
    val currentOnCollapseDragEnd by rememberUpdatedState(onCollapseDragEnd)
    val verticalDragModifier = Modifier.pointerInput(Unit) {
        var lastVelocityY = 0f
        var lastEventTimeMs = 0L
        detectVerticalDragGestures(
            onDragStart = {
                isDraggingY = true
                lastVelocityY = 0f
                lastEventTimeMs = 0L
                currentOnCollapseDragStart?.invoke()
            },
            onVerticalDrag = { change, dragAmount ->
                val dragCb = currentOnCollapseDrag
                if (dragCb != null) {
                    val now = change.uptimeMillis
                    if (lastEventTimeMs > 0L && now > lastEventTimeMs) {
                        val dtSec = (now - lastEventTimeMs) / 1000f
                        val instantV = dragAmount / dtSec
                        lastVelocityY = lastVelocityY * 0.4f + instantV * 0.6f
                    }
                    lastEventTimeMs = now
                    dragCb(dragAmount)
                } else {
                    dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                }
            },
            onDragEnd = {
                val endCb = currentOnCollapseDragEnd
                if (endCb != null) {
                    endCb(lastVelocityY)
                } else if (dragOffsetY >= dismissThresholdPx) {
                    onCollapse()
                }
                dragOffsetY = 0f
                isDraggingY = false
                lastVelocityY = 0f
                lastEventTimeMs = 0L
            },
            onDragCancel = {
                currentOnCollapseDragEnd?.invoke(0f)
                dragOffsetY = 0f
                isDraggingY = false
                lastVelocityY = 0f
                lastEventTimeMs = 0L
            },
        )
    }

    val sheetTopInRootPxRef = remember { floatArrayOf(0f) }
    var tallTextTopPx by remember { mutableFloatStateOf(0f) }
    var tallSeekTopPx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                sheetTopInRootPxRef[0] = coords.boundsInRoot().top
            }
            .offset { IntOffset(0, animatedDragYState.value.roundToInt()) }
            .clip(RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner))
            .background(Color(0xFF0C0C12)),
    ) {
        var tallVideoReady by remember(nowPlaying.tallVideoUrl) { mutableStateOf(false) }
        var tallVideoFailed by remember(nowPlaying.tallVideoUrl) { mutableStateOf(false) }
        val hasTallAnimated = animatedArt &&
            !reducedMotion &&
            nowPlaying.tallVideoUrl.isNotBlank() &&
            !tallVideoFailed
        val isTallArtworkShowing = nowPlaying.sheetMode == PlayerSheetMode.Artwork && hasTallAnimated
        val tallLayerAlphaState = animateFloatAsState(
            targetValue = if (isTallArtworkShowing) 1f else 0f,
            animationSpec = if (reducedMotion) {
                snap()
            } else {
                tween(
                    durationMillis = 320,
                    easing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f),
                )
            },
            label = "tallLayerAlpha",
        )
        val tallLayerScaleState = animateFloatAsState(
            targetValue = if (isTallArtworkShowing) 1.0f else 1.04f,
            animationSpec = if (reducedMotion) {
                snap()
            } else {
                tween(
                    durationMillis = 360,
                    easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f),
                )
            },
            label = "tallLayerScale",
        )
        val keepShaderActive by remember(isVisible, isTallArtworkShowing) {
            derivedStateOf { isVisible && (!isTallArtworkShowing || tallLayerAlphaState.value < 0.99f) }
        }
        val showTallLayer by remember(hasTallAnimated, isTallArtworkShowing) {
            derivedStateOf { hasTallAnimated && (isTallArtworkShowing || tallLayerAlphaState.value > 0.01f) }
        }

        YouLyShaderBackground(
            artworkUrl = nowPlaying.track.artworkUrl,
            fallbackColor = fallbackBgColor,
            isPlaying = nowPlaying.isPlaying && keepShaderActive,
            pinchEnabled = nowPlaying.sheetMode == PlayerSheetMode.Lyrics,
            reducedMotion = reducedMotion,
            active = keepShaderActive,
            modifier = Modifier.fillMaxSize(),
        )

        if (showTallLayer) {
            val tallFallbackCover = nowPlaying.heroArtworkUrl.ifBlank { nowPlaying.track.artworkUrl }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = tallLayerAlphaState.value
                        val s = tallLayerScaleState.value
                        scaleX = s
                        scaleY = s
                    },
            ) {
                val heroHeight = (maxWidth * 4f / 3f).coerceAtMost(maxHeight * 0.78f)
                val viewport = with(density) {
                    IntSize(maxWidth.roundToPx().coerceAtLeast(1), maxHeight.roundToPx().coerceAtLeast(1))
                }
                val heroHeightPx = with(density) { heroHeight.roundToPx().coerceAtLeast(1) }
                val effectiveTextTopPx = tallTextTopPx.takeIf { it > 0f }
                val baseHeroFrac = (heroHeightPx.toFloat() / viewport.height.toFloat()).coerceIn(0.45f, 0.78f)
                val textTopFrac = effectiveTextTopPx?.div(viewport.height.toFloat()) ?: baseHeroFrac
                val seekTopFrac = tallSeekTopPx.takeIf { it > 0f }?.div(viewport.height.toFloat())
                    ?: (textTopFrac + 0.09f)
                // Keep hero video reaching past the title text so the mirror seam is always blurred,
                // and pull the heavy deep-blur zone up into the title/artist area while keeping the upper artwork crisp.
                val heroFrac = maxOf(baseHeroFrac, (textTopFrac + 0.04f).coerceAtMost(0.78f))
                val blurStartFrac = (textTopFrac - 0.18f).coerceIn(0.25f, 0.62f)
                val blurEndFrac = (textTopFrac + 0.04f).coerceIn(blurStartFrac + 0.16f, 0.78f)
                val ultraBlurStartFrac = (seekTopFrac - 0.015f).coerceIn(blurEndFrac.coerceAtMost(0.68f), 0.80f)
                val scrimStartFrac = blurStartFrac

                PortraitLiveVideoBleed(
                    videoUrl = nowPlaying.tallVideoUrl,
                    fallbackArtworkUrl = tallFallbackCover,
                    isPlaying = nowPlaying.isPlaying && isVisible,
                    heroFraction = heroFrac,
                    blurStartFraction = blurStartFrac,
                    blurEndFraction = blurEndFrac,
                    ultraBlurStartFraction = ultraBlurStartFrac,
                    curveAmount = 0.055f,
                    scrimStartFraction = scrimStartFrac,
                    scrimMaxAlpha = 0.56f,
                    onReadyChanged = { tallVideoReady = it },
                    onError = { tallVideoFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        @OptIn(ExperimentalSharedTransitionApi::class)
        SharedTransitionLayout(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val sharedScope = this
            AnimatedContent(
                targetState = nowPlaying.sheetMode,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                            fadeOut(motionScheme.fastEffectsSpec())
                    }
                },
                label = "fsModeRoot",
                modifier = Modifier.fillMaxSize(),
            ) { mode ->
                val visScope = this@AnimatedContent
                when (mode) {
                    PlayerSheetMode.Artwork -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            FsGrabberBar(
                                grabberWidth = grabberWidth,
                                isDragging = isDraggingY,
                                dragModifier = verticalDragModifier,
                                onCollapse = onCollapse,
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 12.dp)
                                    .then(verticalDragModifier)
                                    .pointerInput(nowPlaying.track.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { isSwipingArt = true },
                                            onHorizontalDrag = { _, dragAmount ->
                                                artSwipeX = (artSwipeX + dragAmount * 0.75f).coerceIn(-180f, 180f)
                                            },
                                            onDragEnd = {
                                                when {
                                                    artSwipeX <= -90f -> onNext()
                                                    artSwipeX >= 90f -> onPrevious()
                                                }
                                                artSwipeX = 0f
                                                isSwipingArt = false
                                            },
                                            onDragCancel = {
                                                artSwipeX = 0f
                                                isSwipingArt = false
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                val artShape = MaterialTheme.shapes.extraLarge
                                if (!hasTallAnimated) {
                                    with(sharedScope) {
                                        Box(
                                            modifier = Modifier
                                                .sharedBounds(
                                                    sharedContentState = rememberSharedContentState("fsArtwork"),
                                                    animatedVisibilityScope = visScope,
                                                )
                                                .widthIn(max = 360.dp)
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .onGloballyPositioned { coords ->
                                                    onHeroArtworkBoundsChanged(coords.boundsInRoot())
                                                }
                                                .graphicsLayer {
                                                    alpha = if (hideHeroArtworkForMorph) 0f else 1f
                                                    val s = artworkScaleState.value
                                                    scaleX = s
                                                    scaleY = s
                                                }
                                            .offset { IntOffset(animatedArtSwipeXState.value.roundToInt(), 0) }
                                            .shadow(
                                                elevation = 24.dp,
                                                shape = artShape,
                                                ambientColor = Color(0x78000000),
                                                spotColor = Color(0x78000000),
                                            )
                                            .clip(artShape)
                                            .background(Color(0xFF262629))
                                            .let { m ->
                                                if (onAlbumClick != null) m.clickable(onClick = onAlbumClick) else m
                                            },
                                    ) {
                                        AnimatedContent(
                                            targetState = nowPlaying.track.artworkUrl,
                                            transitionSpec = {
                                                if (reducedMotion) {
                                                    EnterTransition.None togetherWith ExitTransition.None
                                                } else {
                                                    fadeIn(AmuseicMotion.ArtworkCrossfadeSpec) togetherWith
                                                        fadeOut(AmuseicMotion.ArtworkCrossfadeSpec)
                                                }
                                            },
                                            label = "artworkCrossfade",
                                            modifier = Modifier.fillMaxSize(),
                                        ) { artUrl ->
                                            AsyncImage(
                                                model = artUrl,
                                                contentDescription = nowPlaying.track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        if (animatedArt && !reducedMotion && nowPlaying.squareVideoUrl.isNotBlank()) {
                                            AnimatedArtworkVideo(
                                                videoUrl = nowPlaying.squareVideoUrl,
                                                isPlaying = nowPlaying.isPlaying && isVisible,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coords ->
                                        val relTop = coords.boundsInRoot().top - sheetTopInRootPxRef[0]
                                        if (relTop > 0f && abs(relTop - tallTextTopPx) > 2f) {
                                            tallTextTopPx = relTop
                                        }
                                    }
                                    .padding(horizontal = 24.dp)
                                    .padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Text(
                                                text = nowPlaying.track.title,
                                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                                color = FsFgControl,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .weight(1f, fill = false)
                                                    .basicMarquee(),
                                            )
                                            if (nowPlaying.track.isExplicit && nowPlaying.track.title.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(16.dp)
                                                        .clip(RoundedCornerShape(3.5.dp))
                                                        .background(Color(0x73FFFFFF)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = "E",
                                                        fontSize = 10.sp,
                                                        lineHeight = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xD9000000),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = nowPlaying.track.artist,
                                            fontSize = 15.sp,
                                            lineHeight = 19.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = FsFgMuted,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .basicMarquee()
                                                .let { m -> if (onArtistClick != null) m.clickable(onClick = onArtistClick) else m },
                                        )
                                    }
                                    FsFavoriteCircleButton(
                                        isFavorited = nowPlaying.track.isFavorited,
                                        onClick = onToggleFavorite,
                                    )
                                    FsMoreCircleButton(onClick = onMoreClick)
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onGloballyPositioned { coords ->
                                            val relTop = coords.boundsInRoot().top - sheetTopInRootPxRef[0]
                                            if (relTop > 0f && abs(relTop - tallSeekTopPx) > 2f) {
                                                tallSeekTopPx = relTop
                                            }
                                        },
                                ) {
                                    FsSeekSection(
                                        positionMsFlow = positionMsFlow,
                                        durationMs = nowPlaying.track.durationMs,
                                        isPlaying = nowPlaying.isPlaying && isVisible,
                                        isLoading = nowPlaying.isLoading,
                                        badgeLabel = badgeLabel,
                                        showAudioQualitySheet = showAudioQualitySheet,
                                        onBadgeClick = { showAudioQualitySheet = true },
                                        onScrubbingChange = { isScrubbing = it },
                                        onSeek = onSeek,
                                    )
                                }

                                FsThreeButtonTransportRow(
                                    isPlaying = nowPlaying.isPlaying,
                                    isLoading = nowPlaying.isLoading,
                                    onPrevious = onPrevious,
                                    onTogglePlay = onTogglePlay,
                                    onNext = onNext,
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = if (volumeFraction <= 0.001f) {
                                            AmuseicIcons.VolumeMute
                                        } else {
                                            AmuseicIcons.VolumeLow
                                        },
                                        contentDescription = "Mute",
                                        tint = Color(0xB3FFFFFF),
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                if (volumeFraction > 0.001f) {
                                                    applyMediaVolume(0f)
                                                } else {
                                                    applyMediaVolume(lastNonZeroVolume)
                                                }
                                            },
                                    )
                                    FsVolumeSlider(
                                        volume = volumeFraction,
                                        onDraggingChange = { isVolDragging = it },
                                        onVolumeChange = { applyMediaVolume(it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = AmuseicIcons.VolumeHigh,
                                        contentDescription = "Max volume",
                                        tint = Color(0xB3FFFFFF),
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                applyMediaVolume(1f)
                                            },
                                    )
                                }

                                FsBottomModeRow(
                                    sheetMode = nowPlaying.sheetMode,
                                    hasLyrics = nowPlaying.lyricsLines.isNotEmpty(),
                                    sleepTimerActive = nowPlaying.sleepTimerMinutes != null,
                                    castActive = cast.active,
                                    onSelectMode = onSelectMode,
                                    onOpenCast = onOpenCast,
                                    onOpenSleepTimer = { showSleepTimerSheet = true },
                                )
                            }
                        }
                    }

                    PlayerSheetMode.Lyrics, PlayerSheetMode.Queue -> {
                        // Lyrics/Queue span full height under overlay controls so hiding controls never resizes the list.
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                FsGrabberBar(
                                    grabberWidth = grabberWidth,
                                    isDragging = isDraggingY,
                                    dragModifier = verticalDragModifier,
                                    onCollapse = onCollapse,
                                )

                                FsCompactHeader(
                                    nowPlaying = nowPlaying,
                                    onArtworkClick = { onSelectMode(PlayerSheetMode.Artwork) },
                                    onArtistClick = onArtistClick,
                                    onToggleFavorite = onToggleFavorite,
                                    onMoreClick = onMoreClick,
                                    hideArtworkForMorph = hideHeroArtworkForMorph,
                                    onArtworkBoundsChanged = onHeroArtworkBoundsChanged,
                                    artworkModifier = with(sharedScope) {
                                        Modifier.sharedBounds(
                                            sharedContentState = rememberSharedContentState("fsArtwork"),
                                            animatedVisibilityScope = visScope,
                                        )
                                    },
                                    modifier = verticalDragModifier,
                                )

                                if (mode == PlayerSheetMode.Lyrics) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .lyricsEdgeFadeMask(
                                                    controlsAlphaProvider = controlsAlphaProvider,
                                                    controlsHeightPx = overlayControlsHeightPx,
                                                ),
                                        ) {
                                            LyricsView(
                                                songKey = nowPlaying.track.id,
                                                lines = nowPlaying.lyricsLines,
                                                positionMsFlow = positionMsFlow,
                                                isPlaying = nowPlaying.isPlaying && isVisible,
                                                isLoading = nowPlaying.lyricsLoading,
                                                lyricsSynced = nowPlaying.lyricsSynced,
                                                showTranslation = nowPlaying.showTranslation,
                                                showTransliteration = nowPlaying.showTransliteration,
                                                songwriters = nowPlaying.lyricsSongwriters,
                                                lyricsSource = nowPlaying.lyricsSource,
                                                lyricsSourceUrl = nowPlaying.lyricsSourceUrl,
                                                lyricsCurator = nowPlaying.lyricsCurator,
                                                lyricsCuratorUrl = nowPlaying.lyricsCuratorUrl,
                                                lyricsProvider = nowPlaying.lyricsProvider,
                                                lyricsFontSize = lyricsFontSize,
                                                lyricsBlurInactive = lyricsBlurInactive,
                                                reducedMotion = reducedMotion,
                                                lyricsRelaxScroll = lyricsRelaxScroll,
                                                lyricsLargerTextMode = lyricsLargerTextMode,
                                                lyricsCompactPronunciation = lyricsCompactPronunciation,
                                                lyricsPronounceLatinWords = lyricsPronounceLatinWords,
                                                onSeekMs = { ms ->
                                                    resetAutoHideTimer()
                                                    onSeekMs(ms)
                                                },
                                                onUserInteract = {
                                                    resetAutoHideTimer()
                                                },
                                                onScrollDelta = { dyPx ->
                                                    handleOverlayScrollDelta(dyPx)
                                                },
                                                onDragStateChanged = { dragging ->
                                                    isListDragging = dragging
                                                    if (!dragging && overlayControlsVisible) {
                                                        resetAutoHideTimer()
                                                    }
                                                },
                                                bottomOverlayHeightDp = overlayControlsHeightDp,
                                                youlyPayloadJson = nowPlaying.youlyPayloadJson,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }

                                        // When controls are hidden, a clean tap in the bottom 42.5% reveals them (500ms fade)
                                        // while drags/scrolls pass straight through to the lyrics list.
                                        if (!overlayControlsVisible) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .fillMaxHeight(APPLE_LYRICS_TAP_TARGET_FRACTION)
                                                    .pointerInput(Unit) {
                                                        awaitEachGesture {
                                                            awaitFirstDown(requireUnconsumed = false)
                                                            val up = waitForUpOrCancellation()
                                                            if (up != null) {
                                                                showOverlayControls(fast = false)
                                                            }
                                                        }
                                                    },
                                            )
                                        }
                                    }
                                } else {
                                    FsQueuePanel(
                                        currentTrackId = nowPlaying.track.id,
                                        currentTrackAlbum = nowPlaying.track.album,
                                        queueContextTitle = nowPlaying.queueContextTitle,
                                        shuffleEnabled = nowPlaying.shuffleEnabled,
                                        repeatMode = nowPlaying.repeatMode,
                                        autoplayEnabled = nowPlaying.autoplayEnabled,
                                        queue = queue,
                                        history = history,
                                        controlsAlphaProvider = controlsAlphaProvider,
                                        overlayControlsHeightPx = overlayControlsHeightPx,
                                        overlayControlsHeightDp = overlayControlsHeightDp,
                                        queueGradientHeightPx = queueGradientHeightPx,
                                        overlayControlsVisible = overlayControlsVisible,
                                        destructiveColor = colors.destructiveColor,
                                        onToggleShuffle = onToggleShuffle,
                                        onCycleRepeat = onCycleRepeat,
                                        onToggleAutoplay = onToggleAutoplay,
                                        onPlayQueueIndex = onPlayQueueIndex,
                                        onMoveQueueItem = onMoveQueueItem,
                                        onRemoveQueueItem = onRemoveQueueItem,
                                        onClearQueue = onClearQueue,
                                        onPlayHistoryTrack = onPlayHistoryTrack,
                                        onClearHistory = onClearHistory,
                                        onListDraggingChange = { isListDragging = it },
                                        onOverlayScrollDelta = ::handleOverlayScrollDelta,
                                        onHideOverlayControls = { hideOverlayControls(fast = false) },
                                        onShowOverlayControls = { showOverlayControls(fast = false) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                    )
                                }
                            }

                            val hasLyricsLines = nowPlaying.lyricsLines.isNotEmpty()
                            val canShowTranslation = nowPlaying.hasTranslations || (lyricsOfflineRomanization && hasLyricsLines)
                            val canShowTransliteration = nowPlaying.hasTransliterations || (lyricsOfflineRomanization && hasLyricsLines)
                            if (mode == PlayerSheetMode.Lyrics &&
                                (canShowTranslation || canShowTransliteration) &&
                                showOverlayControlsUi
                            ) {
                                var langMenuExpanded by remember { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 24.dp, bottom = overlayControlsHeightDp + 8.dp)
                                        .graphicsLayer { alpha = controlsAlphaState.value },
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (canShowTranslation || canShowTransliteration) {
                                            Box {
                                                FloatingLyricsActionButton(
                                                    active = langMenuExpanded || nowPlaying.showTranslation || nowPlaying.showTransliteration,
                                                    icon = AmuseicIcons.Translation,
                                                    contentDescription = amuseicString(
                                                        if (nowPlaying.showTranslation) {
                                                            R.string.amuseic_lyrics_hidetranslation
                                                        } else {
                                                            R.string.amuseic_lyrics_showtranslation
                                                        },
                                                    ),
                                                    onClick = {
                                                        resetAutoHideTimer()
                                                        langMenuExpanded = !langMenuExpanded
                                                    },
                                                )
                                                DropdownMenu(
                                                    expanded = langMenuExpanded,
                                                    onDismissRequest = { langMenuExpanded = false },
                                                ) {
                                                    if (canShowTranslation) {
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    amuseicString(
                                                                        if (nowPlaying.showTranslation) {
                                                                            R.string.amuseic_lyrics_hidetranslation
                                                                        } else {
                                                                            R.string.amuseic_lyrics_showtranslation
                                                                        },
                                                                    ),
                                                                )
                                                            },
                                                            leadingIcon = {
                                                                Icon(
                                                                    imageVector = AmuseicIcons.Translation,
                                                                    contentDescription = null,
                                                                )
                                                            },
                                                            trailingIcon = if (nowPlaying.showTranslation) {
                                                                {
                                                                    Icon(
                                                                        imageVector = AmuseicIcons.Check,
                                                                        contentDescription = null,
                                                                    )
                                                                }
                                                            } else {
                                                                null
                                                            },
                                                            onClick = {
                                                                langMenuExpanded = false
                                                                resetAutoHideTimer()
                                                                onToggleTranslation()
                                                            },
                                                        )
                                                    }
                                                    if (canShowTransliteration) {
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    amuseicString(
                                                                        if (nowPlaying.showTransliteration) {
                                                                            R.string.amuseic_lyrics_hidepronunciation
                                                                        } else {
                                                                            R.string.amuseic_lyrics_showpronunciation
                                                                        },
                                                                    ),
                                                                )
                                                            },
                                                            leadingIcon = {
                                                                Icon(
                                                                    imageVector = AmuseicIcons.Pronunciation,
                                                                    contentDescription = null,
                                                                )
                                                            },
                                                            trailingIcon = if (nowPlaying.showTransliteration) {
                                                                {
                                                                    Icon(
                                                                        imageVector = AmuseicIcons.Check,
                                                                        contentDescription = null,
                                                                    )
                                                                }
                                                            } else {
                                                                null
                                                            },
                                                            onClick = {
                                                                langMenuExpanded = false
                                                                resetAutoHideTimer()
                                                                onToggleTransliteration()
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (mode == PlayerSheetMode.Lyrics &&
                                showOverlayControlsUi
                            ) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 24.dp, bottom = overlayControlsHeightDp + 8.dp)
                                        .graphicsLayer { alpha = controlsAlphaState.value },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val singSizeSpec = AmuseicMotion.PanelExpandSpec
                                    val singFadeSpec = AmuseicMotion.PanelFadeSpec
                                    AnimatedVisibility(
                                        visible = sing.enabled,
                                        enter = if (reducedMotion) {
                                            EnterTransition.None
                                        } else {
                                            expandHorizontally(
                                                animationSpec = singSizeSpec,
                                                expandFrom = Alignment.End,
                                            ) + fadeIn(singFadeSpec)
                                        },
                                        exit = if (reducedMotion) {
                                            ExitTransition.None
                                        } else {
                                            shrinkHorizontally(
                                                animationSpec = singSizeSpec,
                                                shrinkTowards = Alignment.End,
                                            ) + fadeOut(singFadeSpec)
                                        },
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(24.dp),
                                            color = FsCircleBg,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "${(sing.vocalLevel * 100f).roundToInt()}%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = FsFgPrimary,
                                                )
                                                val clampedSingLevel = sing.vocalLevel.coerceIn(0f, 1f)
                                                val singSliderState = rememberSliderState(
                                                    value = clampedSingLevel,
                                                )
                                                LaunchedEffect(clampedSingLevel) {
                                                    if (!singSliderState.isDragging && abs(singSliderState.value - clampedSingLevel) > 0.005f) {
                                                        singSliderState.value = clampedSingLevel
                                                    }
                                                }
                                                Slider(
                                                    state = singSliderState,
                                                    onValueChange = { level ->
                                                        singSliderState.value = level
                                                        resetAutoHideTimer()
                                                        onSetSingVocalLevel(level)
                                                    },
                                                    modifier = Modifier.width(108.dp),
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = FsFgPrimary,
                                                        activeTrackColor = FsFgPrimary,
                                                        inactiveTrackColor = FsFgPrimary.copy(alpha = 0.28f),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                    if (sing.downloading) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(FsCircleBg),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularWavyProgressIndicator(
                                                progress = { sing.downloadProgress },
                                                modifier = Modifier.size(24.dp),
                                                color = FsFgPrimary,
                                                trackColor = FsTrackInactive,
                                            )
                                        }
                                    } else {
                                        FloatingLyricsActionButton(
                                            active = sing.enabled,
                                            icon = AmuseicIcons.Sing,
                                            contentDescription = if (sing.enabled) "Disable Sing" else "Apple Music Sing",
                                            onClick = {
                                                resetAutoHideTimer()
                                                onToggleSing()
                                            },
                                        )
                                    }
                                }
                            }

                            if (showOverlayControlsUi) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .onSizeChanged { size ->
                                            if (size.height > 0) {
                                                overlayControlsHeightPx = size.height.toFloat()
                                            }
                                        }
                                        .graphicsLayer { alpha = controlsAlphaState.value }
                                        .clickable(
                                            enabled = overlayControlsVisible,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            resetAutoHideTimer()
                                        }
                                        .padding(horizontal = 24.dp)
                                        .padding(top = 12.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    FsSeekSection(
                                        positionMsFlow = positionMsFlow,
                                        durationMs = nowPlaying.track.durationMs,
                                        isPlaying = nowPlaying.isPlaying && isVisible,
                                        isLoading = nowPlaying.isLoading,
                                        badgeLabel = badgeLabel,
                                        showAudioQualitySheet = showAudioQualitySheet,
                                        onBadgeClick = {
                                            resetAutoHideTimer()
                                            showAudioQualitySheet = true
                                        },
                                        onScrubbingChange = {
                                            isScrubbing = it
                                            if (it) resetAutoHideTimer()
                                        },
                                        onSeek = {
                                            resetAutoHideTimer()
                                            onSeek(it)
                                        },
                                    )

                                    FsThreeButtonTransportRow(
                                        isPlaying = nowPlaying.isPlaying,
                                        isLoading = nowPlaying.isLoading,
                                        onPrevious = {
                                            resetAutoHideTimer()
                                            onPrevious()
                                        },
                                        onTogglePlay = {
                                            resetAutoHideTimer()
                                            onTogglePlay()
                                        },
                                        onNext = {
                                            resetAutoHideTimer()
                                            onNext()
                                        },
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (volumeFraction <= 0.001f) {
                                                AmuseicIcons.VolumeMute
                                            } else {
                                                AmuseicIcons.VolumeLow
                                            },
                                            contentDescription = "Mute",
                                            tint = Color(0xB3FFFFFF),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    resetAutoHideTimer()
                                                    if (volumeFraction > 0.001f) {
                                                        applyMediaVolume(0f)
                                                    } else {
                                                        applyMediaVolume(lastNonZeroVolume)
                                                    }
                                                },
                                        )
                                        FsVolumeSlider(
                                            volume = volumeFraction,
                                            onDraggingChange = {
                                                isVolDragging = it
                                                if (it) resetAutoHideTimer()
                                            },
                                            onVolumeChange = {
                                                resetAutoHideTimer()
                                                applyMediaVolume(it)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = AmuseicIcons.VolumeHigh,
                                            contentDescription = "Max volume",
                                            tint = Color(0xB3FFFFFF),
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    resetAutoHideTimer()
                                                    applyMediaVolume(1f)
                                                },
                                        )
                                    }

                                    FsBottomModeRow(
                                        sheetMode = nowPlaying.sheetMode,
                                        hasLyrics = nowPlaying.lyricsLines.isNotEmpty(),
                                        sleepTimerActive = nowPlaying.sleepTimerMinutes != null,
                                        castActive = cast.active,
                                        onSelectMode = onSelectMode,
                                        onOpenCast = {
                                            resetAutoHideTimer()
                                            onOpenCast()
                                        },
                                        onOpenSleepTimer = {
                                            resetAutoHideTimer()
                                            showSleepTimerSheet = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAudioQualitySheet) {
        val qSheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showAudioQualitySheet = false },
            sheetState = qSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = badgeLabel.ifBlank { "Audio quality" },
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (nowPlaying.audioDetail.isNotBlank()) {
                    Text(
                        text = nowPlaying.audioDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onOpenAudioSettings != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    ExpressiveActionPill(
                        label = amuseicString(R.string.amuseic_settings_audio_sectiontitle),
                        onClick = {
                            showAudioQualitySheet = false
                            onCollapse()
                            onOpenAudioSettings()
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showSleepTimerSheet) {
        val sheetState = rememberBottomSheetState(
            SheetValue.Hidden,
            setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        val sleepOptions = remember {
            listOf(null to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "60 minutes")
        }
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Sleep timer",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    sleepOptions.forEachIndexed { index, (mins, label) ->
                        val active = nowPlaying.sleepTimerMinutes == mins
                        ExpressiveSegmentedCard(
                            index = index,
                            count = sleepOptions.size,
                            onClick = {
                                showSleepTimerSheet = false
                                onSetSleepTimer(mins)
                            },
                            containerColor = if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                if (active) {
                                    Icon(
                                        imageVector = AmuseicIcons.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

