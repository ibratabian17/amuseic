package com.amuseic.app.ui.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.bridge.PlayerSheetMode
import com.amuseic.app.bridge.RepeatMode
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AnimatedArtworkVideo
import com.amuseic.app.ui.components.ExpressiveActionPill
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.player.lyrics.LyricsView
import com.amuseic.app.ui.screens.formatDurationMs
import com.amuseic.app.ui.theme.LocalAmuseicColors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// Apple Music Android player visual tokens & interpolators
// Matches `fragment_player_lyrics_sheet.xml`, `new_fragment_player_queue_view.xml`,
// `constraint_player_media_controls.xml`, `layout_player_buttons.xml`, `AlphaGradientFrameLayout.java`,
// and `AbstractC3902e.java` / `C3894a.java`.
private val FsFgPrimary = Color(0xF2FFFFFF)
private val FsFgControl = Color(0xEBFFFFFF)
private val FsFgSecondary = Color(0xA8FFFFFF)
private val FsFgMuted = Color(0x99FFFFFF)
private val FsTrackInactive = Color(0x38FFFFFF)
private val FsCircleBg = Color(0x24FFFFFF)
private val FsActivePillBg = Color(0xE6FFFFFF)
private val FsActivePillFg = Color(0xFF1C1C1E)
private val FsSubtleBg = Color(0x1FFFFFFF)

private val AppleAccelerateEasing = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)
private val AppleDecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)

private const val APPLE_CONTROLS_FADE_MS = 500
private const val APPLE_CONTROLS_SCROLL_FADE_MS = 100
private const val APPLE_LYRICS_AUTO_HIDE_MS = 3000L
private const val APPLE_SCROLL_HIDE_THRESHOLD_PX = 250f
private const val APPLE_SCROLL_SHOW_THRESHOLD_PX = 150f
private const val APPLE_LYRICS_TAP_TARGET_FRACTION = 0.425f

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * 1:1 port of Apple Music Android `AlphaGradientFrameLayout` + `PlayerLyricsViewFragment.W1()`
 * and `PlayerLyricsViewFragment.k.onAnimationUpdate()`.
 *
 * - Top fade: `round(0.07f * height)`, transparent -> opaque black.
 * - Bottom fade: height = `controlsHeight + round(0.2775f * height)`.
 *   - Controls visible (`controlsAlpha == 1f`):
 *     alphas = `[1.0, 0.05, 0.0, 0.0]`, stops = `[0.0, 0.24 / f13, 0.2775 / f13, 1.0]`.
 *   - Controls hidden (`controlsAlpha == 0f`):
 *     alphas = `[1.0, 0.60, 0.30, 0.0]`, stops = `[0.0, 0.3, 0.6, 1.0]`.
 */
private fun Modifier.appleMusicLyricsMask(
    controlsAlpha: Float,
    controlsHeightPx: Float,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        val w = size.width
        if (h <= 0f || w <= 0f) return@drawWithContent

        val topFadeH = (0.07f * h).roundToInt().toFloat()
        if (topFadeH > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black,
                    startY = 0f,
                    endY = topFadeH,
                ),
                topLeft = Offset.Zero,
                size = Size(w, topFadeH),
                blendMode = BlendMode.DstIn,
            )
        }

        val bottomFadeH = (controlsHeightPx + (0.2775f * h).roundToInt()).coerceIn(0f, h)
        if (bottomFadeH > 0f) {
            val t = controlsAlpha.coerceIn(0f, 1f)
            val f12 = controlsHeightPx / h
            val f13 = (f12 + 0.2775f).coerceAtLeast(0.001f)
            val visStop1 = (0.24f / f13).coerceIn(0f, 1f)
            val visStop2 = (0.2775f / f13).coerceIn(visStop1, 1f)

            val s1 = lerpFloat(0.3f, visStop1, t)
            val s2 = lerpFloat(0.6f, visStop2, t).coerceAtLeast(s1)
            val a1 = lerpFloat(0.60f, 0.05f, t)
            val a2 = lerpFloat(0.30f, 0.0f, t)

            val startY = h - bottomFadeH
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    s1 to Color.Black.copy(alpha = a1),
                    s2 to Color.Black.copy(alpha = a2),
                    1f to Color.Transparent,
                    startY = startY,
                    endY = h,
                ),
                topLeft = Offset(0f, startY),
                size = Size(w, bottomFadeH),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * 1:1 port of Apple Music Android `AlphaGradientFrameLayout` + `NewPlayerQueueViewFragment.W1()`
 * and `NewPlayerQueueViewFragment.a.onAnimationUpdate()`.
 *
 * - Top fade: `0` (none).
 * - Bottom fade: height = `controlsHeight + 16dp` (`queue_bottom_gradient_height`).
 *   - Controls visible (`controlsAlpha == 1f`):
 *     alphas = `[1.0, 0.0, 0.0]`, stops = `[0.0, 16dp / totalBottom, 1.0]`.
 *   - Controls hidden (`controlsAlpha == 0f`):
 *     alphas = `[1.0, 1.0, 1.0]`, stops = `[0.0, 0.5, 1.0]` (fully opaque to bottom edge).
 */
private fun Modifier.appleMusicQueueMask(
    controlsAlpha: Float,
    controlsHeightPx: Float,
    queueGradientHeightPx: Float,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        val w = size.width
        val t = controlsAlpha.coerceIn(0f, 1f)
        if (h <= 0f || w <= 0f || t <= 0.001f) return@drawWithContent

        val bottomFadeH = (controlsHeightPx + queueGradientHeightPx).coerceIn(0f, h)
        if (bottomFadeH > 0f) {
            val visStop1 = (queueGradientHeightPx / bottomFadeH).coerceIn(0f, 1f)
            val s1 = lerpFloat(0.5f, visStop1, t)
            val a1 = lerpFloat(1f, 0f, t)
            val a2 = lerpFloat(1f, 0f, t)
            val startY = h - bottomFadeH
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    s1 to Color.Black.copy(alpha = a1),
                    1f to Color.Black.copy(alpha = a2),
                    startY = startY,
                    endY = h,
                ),
                topLeft = Offset(0f, startY),
                size = Size(w, bottomFadeH),
                blendMode = BlendMode.DstIn,
            )
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    nowPlaying: NowPlayingUi,
    queue: List<TrackUi>,
    history: List<TrackUi>,
    lyricsFontSize: Int = 34,
    lyricsBlurInactive: Boolean = true,
    reducedMotion: Boolean = false,
    animatedArt: Boolean = true,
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
    onSelectMode: (PlayerSheetMode) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit = {},
    onMoveQueueItem: (fromIndex: Int, toSlot: Int) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit = {},
    onPlayHistoryTrack: (TrackUi) -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    onAlbumClick: (() -> Unit)? = null,
    onOpenAudioSettings: (() -> Unit)? = null,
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

    // Controls auto-hide & scroll-hide/show state machine (Apple Music Android parity):
    // Lyrics auto-hides after 3000ms while playing; Queue never auto-hides and only hides on scroll/overscroll.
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

    // Exact `C3894a.c()` scroll delta accumulator (dy > 0 = scrolling down, dy < 0 = scrolling up)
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

    // Switching mode always shows controls cleanly (matching `AbstractC3902e.onHiddenChanged` / `z1`)
    LaunchedEffect(nowPlaying.sheetMode) {
        isListDragging = false
        showOverlayControls(fast = false)
    }

    // Lyrics 3000ms auto-hide timer (only when playing & idle; Queue intentionally does NOT auto-hide)
    LaunchedEffect(
        nowPlaying.sheetMode,
        overlayControlsVisible,
        controlsTimerTick,
        nowPlaying.isPlaying,
        isScrubbing,
        isListDragging,
    ) {
        if (nowPlaying.sheetMode == PlayerSheetMode.Lyrics &&
            overlayControlsVisible &&
            nowPlaying.isPlaying &&
            !isScrubbing &&
            !isListDragging
        ) {
            delay(APPLE_LYRICS_AUTO_HIDE_MS)
            hideOverlayControls(fast = false)
        }
    }

    val controlsAlpha by animateFloatAsState(
        targetValue = if (overlayControlsVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else controlsAnimDurationMs,
            easing = if (overlayControlsVisible) AppleAccelerateEasing else AppleDecelerateEasing,
        ),
        label = "appleControlsAlpha",
    )

    val artworkScale by animateFloatAsState(
        targetValue = if (nowPlaying.isPlaying) 1.0f else 0.93f,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else 220,
            easing = FastOutSlowInEasing,
        ),
        label = "artworkScale",
    )

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDraggingY by remember { mutableStateOf(false) }
    val animatedDragY by animateFloatAsState(
        targetValue = if (isDraggingY) dragOffsetY else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sheetDragY",
    )
    val sheetCorner by animateDpAsState(
        targetValue = if (isDraggingY && dragOffsetY > 4f) {
            (dragOffsetY * 0.35f + 12f).coerceAtMost(34f).dp
        } else {
            0.dp
        },
        label = "sheetCorner",
    )
    val grabberWidth by animateDpAsState(
        targetValue = if (isDraggingY) 44.dp else 38.dp,
        animationSpec = tween(120),
        label = "grabberWidth",
    )

    var artSwipeX by remember { mutableFloatStateOf(0f) }
    var isSwipingArt by remember { mutableStateOf(false) }
    val animatedArtSwipeX by animateFloatAsState(
        targetValue = if (isSwipingArt) artSwipeX else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "artSwipeX",
    )

    var showHistory by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioQualitySheet by remember { mutableStateOf(false) }

    val badgeLabel = remember(nowPlaying.audioBadge, nowPlaying.isPreview) {
        nowPlaying.audioBadge.ifBlank { if (nowPlaying.isPreview) "PREVIEW" else "" }
    }
    val remainingMs = (nowPlaying.track.durationMs - nowPlaying.positionMs).coerceAtLeast(0L)

    val verticalDragModifier = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragStart = { isDraggingY = true },
            onVerticalDrag = { _, dragAmount ->
                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
            },
            onDragEnd = {
                if (dragOffsetY >= dismissThresholdPx) {
                    onCollapse()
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedDragY.roundToInt()) }
            .clip(RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner))
            .background(Color(0xFF0C0C12)),
    ) {
        YouLyShaderBackground(
            artworkUrl = nowPlaying.track.artworkUrl,
            fallbackColor = fallbackBgColor,
            isPlaying = nowPlaying.isPlaying,
            pinchEnabled = nowPlaying.sheetMode == PlayerSheetMode.Lyrics,
            reducedMotion = reducedMotion,
            modifier = Modifier.fillMaxSize(),
        )

        val hasTallAnimated = animatedArt && !reducedMotion && nowPlaying.tallVideoUrl.isNotBlank()
        if (nowPlaying.sheetMode == PlayerSheetMode.Artwork && hasTallAnimated) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (nowPlaying.heroArtworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = nowPlaying.heroArtworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.72f)
                            .align(Alignment.TopCenter),
                    )
                }
                AnimatedArtworkVideo(
                    videoUrl = nowPlaying.tallVideoUrl,
                    isPlaying = nowPlaying.isPlaying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.72f)
                        .align(Alignment.TopCenter),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x33000000),
                                0.35f to Color(0x00000000),
                                0.56f to Color(0x880C0C12),
                                0.72f to Color(0xE60C0C12),
                                1.0f to Color(0xF20C0C12),
                            ),
                        ),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            AnimatedContent(
                targetState = nowPlaying.sheetMode,
                transitionSpec = {
                    fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(180, easing = FastOutSlowInEasing))
                },
                label = "fsModeRoot",
                modifier = Modifier.fillMaxSize(),
            ) { mode ->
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
                                val artShape = RoundedCornerShape(14.dp)
                                if (!hasTallAnimated) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = 360.dp)
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .scale(artworkScale)
                                            .offset { IntOffset(animatedArtSwipeX.roundToInt(), 0) }
                                            .shadow(
                                                elevation = 28.dp,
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
                                                fadeIn(tween(300)) togetherWith fadeOut(tween(200))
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
                                                isPlaying = nowPlaying.isPlaying,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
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
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Text(
                                                text = nowPlaying.track.title,
                                                fontSize = 19.sp,
                                                lineHeight = 23.sp,
                                                fontWeight = FontWeight.Bold,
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

                                FsSeekSection(
                                    progress = nowPlaying.progress,
                                    positionMs = nowPlaying.positionMs,
                                    remainingMs = remainingMs,
                                    isLoading = nowPlaying.isLoading,
                                    badgeLabel = badgeLabel,
                                    showAudioQualitySheet = showAudioQualitySheet,
                                    onBadgeClick = { showAudioQualitySheet = true },
                                    onScrubbingChange = { isScrubbing = it },
                                    onSeek = onSeek,
                                )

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
                                        painter = painterResource(
                                            if (volumeFraction <= 0.001f) {
                                                R.drawable.ic_player_volume_mute
                                            } else {
                                                R.drawable.ic_player_volume_low
                                            },
                                        ),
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
                                        painter = painterResource(R.drawable.ic_player_volume),
                                        contentDescription = "Max Volume",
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
                                    onSelectMode = onSelectMode,
                                    onOpenSleepTimer = { showSleepTimerSheet = true },
                                )
                            }
                        }
                    }

                    PlayerSheetMode.Lyrics, PlayerSheetMode.Queue -> {
                        // Apple Music Android Overlay Architecture:
                        // Lyrics / Queue list spans FULL height underneath the overlay `controls`
                        // (`AlphaGradientFrameLayout` handles smooth bottom/top fade masks without
                        // ever resizing or jumping the list when controls hide/show).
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
                                )

                                if (mode == PlayerSheetMode.Lyrics) {
                                    // Full-height Lyrics container with exact Apple Music Android DST_IN alpha mask
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .appleMusicLyricsMask(
                                                    controlsAlpha = controlsAlpha,
                                                    controlsHeightPx = overlayControlsHeightPx,
                                                ),
                                        ) {
                                            LyricsView(
                                                songKey = nowPlaying.track.id,
                                                lines = nowPlaying.lyricsLines,
                                                positionMs = nowPlaying.positionMs,
                                                isPlaying = nowPlaying.isPlaying,
                                                isLoading = nowPlaying.lyricsLoading,
                                                lyricsSynced = nowPlaying.lyricsSynced,
                                                showTranslation = nowPlaying.showTranslation,
                                                showTransliteration = nowPlaying.showTransliteration,
                                                songwriters = nowPlaying.lyricsSongwriters,
                                                lyricsFontSize = lyricsFontSize,
                                                lyricsBlurInactive = lyricsBlurInactive,
                                                reducedMotion = reducedMotion,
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

                                        // Apple Music Android `controls_tap_target` (bottom 42.5%):
                                        // When controls are hidden, a clean tap reveals them (500ms fade)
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
                                    val queueListState = rememberLazyListState()
                                    val queueDragged by queueListState.interactionSource.collectIsDraggedAsState()
                                    LaunchedEffect(queueDragged) {
                                        isListDragging = queueDragged
                                    }

                                    val queueNestedScroll = remember {
                                        object : NestedScrollConnection {
                                            override fun onPreScroll(
                                                available: Offset,
                                                source: NestedScrollSource,
                                            ): Offset {
                                                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                                                    handleOverlayScrollDelta(-available.y)
                                                }
                                                return Offset.Zero
                                            }

                                            override fun onPostScroll(
                                                consumed: Offset,
                                                available: Offset,
                                                source: NestedScrollSource,
                                            ): Offset {
                                                // Match `NewPlayerQueueViewFragment.onCreateView.3`:
                                                // overscrolling at the bottom hides controls so the last item is unobstructed.
                                                if (source == NestedScrollSource.UserInput &&
                                                    available.y < -12f &&
                                                    overlayControlsVisible
                                                ) {
                                                    hideOverlayControls(fast = false)
                                                }
                                                return Offset.Zero
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp)
                                            .padding(top = 2.dp, bottom = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AppleQueueActionPill(
                                            iconRes = R.drawable.ic_player_shuffle,
                                            contentDescription = amuseicString(R.string.ase_web_music_shuffle),
                                            active = nowPlaying.shuffleEnabled,
                                            onClick = onToggleShuffle,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AppleQueueActionPill(
                                            iconRes = if (nowPlaying.repeatMode == RepeatMode.One) {
                                                R.drawable.ic_player_repeat_one
                                            } else {
                                                R.drawable.ic_player_repeat
                                            },
                                            contentDescription = "Repeat",
                                            active = nowPlaying.repeatMode != RepeatMode.Off,
                                            onClick = onCycleRepeat,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AppleQueueActionPill(
                                            iconRes = if (nowPlaying.autoplayEnabled) {
                                                R.drawable.ic_player_autoplay_on
                                            } else {
                                                R.drawable.ic_player_autoplay
                                            },
                                            contentDescription = "Autoplay",
                                            active = nowPlaying.autoplayEnabled,
                                            onClick = onToggleAutoplay,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp)
                                            .padding(bottom = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Playing Next",
                                                fontSize = if (!showHistory) 17.sp else 15.sp,
                                                fontWeight = if (!showHistory) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (!showHistory) FsFgPrimary else FsFgMuted,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { showHistory = false },
                                                ),
                                            )
                                            Text(
                                                text = "History",
                                                fontSize = if (showHistory) 17.sp else 15.sp,
                                                fontWeight = if (showHistory) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (showHistory) FsFgPrimary else FsFgMuted,
                                                modifier = Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { showHistory = true },
                                                ),
                                            )
                                        }
                                        if (!showHistory && queue.size > 1) {
                                            Text(
                                                text = "Clear",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = FsFgPrimary,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable(onClick = onClearQueue)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }

                                    val displayedList = if (showHistory) history else queue
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .appleMusicQueueMask(
                                                controlsAlpha = controlsAlpha,
                                                controlsHeightPx = overlayControlsHeightPx,
                                                queueGradientHeightPx = queueGradientHeightPx,
                                            ),
                                    ) {
                                        LazyColumn(
                                            state = queueListState,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .nestedScroll(queueNestedScroll),
                                            contentPadding = PaddingValues(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 2.dp,
                                                bottom = overlayControlsHeightDp + 16.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            itemsIndexed(displayedList) { index, item ->
                                                val current = !showHistory && item.id == nowPlaying.track.id
                                                Surface(
                                                    onClick = {
                                                        if (showHistory) {
                                                            onPlayHistoryTrack(item)
                                                        } else {
                                                            onPlayQueueIndex(index)
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (current) FsSubtleBg else Color.Transparent,
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    ) {
                                                        AsyncImage(
                                                            model = item.artworkUrl,
                                                            contentDescription = item.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier
                                                                .size(46.dp)
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(Color(0xFF2B2B30)),
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = item.title,
                                                                fontSize = 15.sp,
                                                                color = Color.White,
                                                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            Text(
                                                                text = item.artist,
                                                                color = FsFgMuted,
                                                                fontSize = 13.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        if (item.durationMs > 0L) {
                                                            Text(
                                                                text = formatDurationMs(item.durationMs),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = FsFgMuted,
                                                            )
                                                        }
                                                        if (!showHistory && !current) {
                                                            if (index > 0) {
                                                                IconButton(
                                                                    onClick = { onMoveQueueItem(index, index - 1) },
                                                                    modifier = Modifier.size(26.dp),
                                                                ) {
                                                                    Icon(
                                                                        painter = painterResource(R.drawable.ic_am_chevron_right),
                                                                        contentDescription = "Move Up",
                                                                        tint = FsFgMuted,
                                                                        modifier = Modifier
                                                                            .size(12.dp)
                                                                            .rotate(-90f),
                                                                    )
                                                                }
                                                            }
                                                            if (index < displayedList.lastIndex) {
                                                                IconButton(
                                                                    onClick = { onMoveQueueItem(index, index + 2) },
                                                                    modifier = Modifier.size(26.dp),
                                                                ) {
                                                                    Icon(
                                                                        painter = painterResource(R.drawable.ic_am_chevron_right),
                                                                        contentDescription = "Move Down",
                                                                        tint = FsFgMuted,
                                                                        modifier = Modifier
                                                                            .size(12.dp)
                                                                            .rotate(90f),
                                                                    )
                                                                }
                                                            }
                                                            IconButton(
                                                                onClick = { onRemoveQueueItem(index) },
                                                                modifier = Modifier.size(26.dp),
                                                            ) {
                                                                Icon(
                                                                    painter = painterResource(R.drawable.ic_ui_close),
                                                                    contentDescription = "Remove",
                                                                    tint = FsFgMuted,
                                                                    modifier = Modifier.size(13.dp),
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

                            // Floating Translate / Pronunciation buttons anchored bottom-start directly above `controls`
                            // (Matches `fragment_player_lyrics_sheet.xml` `@id/translations_button`)
                            if (mode == PlayerSheetMode.Lyrics &&
                                (nowPlaying.hasTranslations || nowPlaying.hasTransliterations) &&
                                (overlayControlsVisible || controlsAlpha > 0.01f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 24.dp, bottom = overlayControlsHeightDp + 8.dp)
                                        .graphicsLayer { alpha = controlsAlpha },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (nowPlaying.hasTranslations) {
                                        FloatingLyricsActionButton(
                                            active = nowPlaying.showTranslation,
                                            iconRes = R.drawable.ic_status_translation,
                                            contentDescription = "Translate",
                                            onClick = {
                                                resetAutoHideTimer()
                                                onToggleTranslation()
                                            },
                                        )
                                    }
                                    if (nowPlaying.hasTransliterations) {
                                        FloatingLyricsActionButton(
                                            active = nowPlaying.showTransliteration,
                                            iconRes = R.drawable.ic_status_pronunciation,
                                            contentDescription = amuseicString(R.string.amuseic_settings_lyrics_romanization),
                                            onClick = {
                                                resetAutoHideTimer()
                                                onToggleTransliteration()
                                            },
                                        )
                                    }
                                }
                            }

                            // Bottom Overlay Media Controls (`constraint_player_media_controls.xml`)
                            // Drawn ON TOP of the masked Lyrics/Queue list so hiding/showing never resizes the list.
                            if (overlayControlsVisible || controlsAlpha > 0.01f) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .onSizeChanged { size ->
                                            if (size.height > 0) {
                                                overlayControlsHeightPx = size.height.toFloat()
                                            }
                                        }
                                        .graphicsLayer { alpha = controlsAlpha }
                                        .padding(horizontal = 24.dp)
                                        .padding(top = 12.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    FsSeekSection(
                                        progress = nowPlaying.progress,
                                        positionMs = nowPlaying.positionMs,
                                        remainingMs = remainingMs,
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

                                    FsBottomModeRow(
                                        sheetMode = nowPlaying.sheetMode,
                                        hasLyrics = nowPlaying.lyricsLines.isNotEmpty(),
                                        sleepTimerActive = nowPlaying.sleepTimerMinutes != null,
                                        onSelectMode = onSelectMode,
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
                    text = badgeLabel.ifBlank { "Audio Quality" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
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
                    text = "Sleep Timer",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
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
                                        painter = painterResource(R.drawable.ic_status_checkmark_circle),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp),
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

@Composable
private fun FsGrabberBar(
    grabberWidth: androidx.compose.ui.unit.Dp,
    isDragging: Boolean,
    dragModifier: Modifier,
    onCollapse: () -> Unit,
) {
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
                .background(if (isDragging) Color(0x99FFFFFF) else Color(0x58FFFFFF)),
        )
    }
}

@Composable
private fun FsCompactHeader(
    nowPlaying: NowPlayingUi,
    onArtworkClick: () -> Unit,
    onArtistClick: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val artShape = RoundedCornerShape(8.dp)
        AsyncImage(
            model = nowPlaying.track.artworkUrl,
            contentDescription = nowPlaying.track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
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
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = FsFgPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = nowPlaying.track.artist,
                fontSize = 14.sp,
                lineHeight = 18.sp,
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
private fun FsSeekSection(
    progress: Float,
    positionMs: Long,
    remainingMs: Long,
    isLoading: Boolean,
    badgeLabel: String,
    showAudioQualitySheet: Boolean,
    onBadgeClick: () -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onSeek: (Float) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FsProgressSlider(
            progress = progress,
            isLoading = isLoading,
            onScrubbingChange = onScrubbingChange,
            onSeek = onSeek,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
        ) {
            Text(
                text = formatDurationMs(positionMs),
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
                    shape = RoundedCornerShape(4.dp),
                    color = if (showAudioQualitySheet) Color(0x26FFFFFF) else Color.Transparent,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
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

@Composable
private fun FsThreeButtonTransportRow(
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
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FsTransportButton(
            iconRes = R.drawable.ic_player_previous,
            contentDescription = "Previous",
            iconSizeDp = 32,
            buttonSizeDp = 48,
            iconTintOverride = FsFgPrimary,
            onClick = onPrevious,
        )

        FsPlayHeroButton(
            isPlaying = isPlaying,
            isLoading = isLoading,
            onClick = onTogglePlay,
        )

        FsTransportButton(
            iconRes = R.drawable.ic_player_next,
            contentDescription = "Next",
            iconSizeDp = 32,
            buttonSizeDp = 48,
            iconTintOverride = FsFgPrimary,
            onClick = onNext,
        )
    }
}

@Composable
private fun FsBottomModeRow(
    sheetMode: PlayerSheetMode,
    hasLyrics: Boolean,
    sleepTimerActive: Boolean,
    onSelectMode: (PlayerSheetMode) -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FsTransportButton(
            iconRes = if (sheetMode == PlayerSheetMode.Lyrics) {
                R.drawable.ic_player_lyrics_filled
            } else {
                R.drawable.ic_player_lyrics
            },
            contentDescription = amuseicString(R.string.ase_web_music_mediacomponents_lyrics_header),
            iconSizeDp = 21,
            buttonSizeDp = 38,
            active = sheetMode == PlayerSheetMode.Lyrics,
            modifier = Modifier.alpha(
                if (hasLyrics || sheetMode == PlayerSheetMode.Lyrics) 1f else 0.45f,
            ),
            onClick = {
                onSelectMode(
                    if (sheetMode == PlayerSheetMode.Lyrics) {
                        PlayerSheetMode.Artwork
                    } else {
                        PlayerSheetMode.Lyrics
                    },
                )
            },
        )

        FsTransportButton(
            iconRes = R.drawable.ic_player_sleep_timer,
            contentDescription = "Sleep Timer",
            iconSizeDp = 20,
            buttonSizeDp = 38,
            active = sleepTimerActive,
            onClick = onOpenSleepTimer,
        )

        FsTransportButton(
            iconRes = if (sheetMode == PlayerSheetMode.Queue) {
                R.drawable.ic_player_queue_filled
            } else {
                R.drawable.ic_player_queue
            },
            contentDescription = amuseicString(R.string.amuseic_settings_general_shortcutqueue),
            iconSizeDp = 21,
            buttonSizeDp = 38,
            active = sheetMode == PlayerSheetMode.Queue,
            onClick = {
                onSelectMode(
                    if (sheetMode == PlayerSheetMode.Queue) {
                        PlayerSheetMode.Artwork
                    } else {
                        PlayerSheetMode.Queue
                    },
                )
            },
        )
    }
}

@Composable
private fun AppleQueueActionPill(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "queuePillScale",
    )
    val corner by animateDpAsState(
        targetValue = if (active) 20.dp else 13.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "queuePillCorner",
    )
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(corner),
        color = if (active) FsActivePillBg else FsSubtleBg,
        contentColor = if (active) FsActivePillFg else FsFgPrimary,
        modifier = modifier
            .height(40.dp)
            .scale(scale),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun FloatingLyricsActionButton(
    active: Boolean,
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) FsActivePillBg else FsCircleBg,
        contentColor = if (active) FsActivePillFg else FsFgPrimary,
        modifier = Modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun FsFavoriteCircleButton(
    isFavorited: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (isFavorited) Color.Transparent else FsCircleBg,
        modifier = Modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(
                    if (isFavorited) R.drawable.ic_player_favorite_on else R.drawable.ic_actions_favorite,
                ),
                contentDescription = if (isFavorited) "Undo Favorite" else "Favorite",
                tint = Color(0xE6FFFFFF),
                modifier = Modifier.size(if (isFavorited) 28.dp else 14.dp),
            )
        }
    }
}

@Composable
private fun FsMoreCircleButton(
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = FsCircleBg,
        modifier = Modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_actions_more),
                contentDescription = "More",
                tint = Color(0xE6FFFFFF),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun FsTransportButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    iconSizeDp: Int,
    buttonSizeDp: Int,
    active: Boolean = false,
    iconTintOverride: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fsBtnScale",
    )
    val bgColor = when {
        active && pressed -> Color.White
        active -> FsActivePillBg
        pressed -> Color(0x33FFFFFF)
        else -> Color.Transparent
    }
    val tint = iconTintOverride ?: if (active) FsActivePillFg else FsFgControl

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = bgColor,
        modifier = modifier
            .size(buttonSizeDp.dp)
            .scale(scale),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSizeDp.dp),
            )
        }
    }
}

@Composable
private fun FsPlayHeroButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fsPlayScale",
    )
    val corner by animateDpAsState(
        targetValue = if (isPlaying) 20.dp else 32.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fsPlayCorner",
    )
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(corner),
        color = if (pressed) Color(0x38FFFFFF) else Color(0x1FFFFFFF),
        modifier = Modifier
            .size(64.dp)
            .scale(scale),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 3.dp,
                    color = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            } else {
                Icon(
                    painter = painterResource(
                        if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                    ),
                    contentDescription = if (isPlaying) "Pause" else amuseicString(R.string.ase_web_music_play),
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}

@Composable
private fun FsProgressSlider(
    progress: Float,
    isLoading: Boolean,
    onScrubbingChange: (Boolean) -> Unit,
    onSeek: (Float) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val shownFraction = if (dragging) dragFraction else progress.coerceIn(0f, 1f)
    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 7.dp else 5.dp,
        animationSpec = tween(100),
        label = "scrubberHeight",
    )

    val shimmerProgress = if (isLoading) {
        val transition = rememberInfiniteTransition(label = "scrubberShimmer")
        transition.animateFloat(
            initialValue = -0.4f,
            targetValue = 1.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart,
            ),
            label = "shimmerX",
        ).value
    } else {
        -1f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeek(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        onScrubbingChange(true)
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        onSeek(dragFraction)
                        dragging = false
                        onScrubbingChange(false)
                    },
                    onDragCancel = {
                        dragging = false
                        onScrubbingChange(false)
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(FsTrackInactive),
        ) {
            if (isLoading) {
                val centerPx = widthPx * shimmerProgress
                val spanPx = widthPx * 0.36f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xE6FFFFFF),
                                    Color.Transparent,
                                ),
                                start = Offset(centerPx - spanPx, 0f),
                                end = Offset(centerPx + spanPx, 0f),
                            ),
                        ),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(shownFraction)
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(FsFgControl),
            )
        }
    }
}

@Composable
private fun FsVolumeSlider(
    volume: Float,
    onDraggingChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val thumbSizeDp = 13.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 8.dp else 6.dp,
        animationSpec = tween(100),
        label = "volTrackHeight",
    )
    val clamped = volume.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(22.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onVolumeChange((offset.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        onDraggingChange(true)
                        onVolumeChange((offset.x / widthPx).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        onVolumeChange((change.position.x / widthPx).coerceIn(0f, 1f))
                    },
                    onDragEnd = {
                        dragging = false
                        onDraggingChange(false)
                    },
                    onDragCancel = {
                        dragging = false
                        onDraggingChange(false)
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(FsTrackInactive),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(FsFgControl),
            )
        }
        val thumbX = (widthPx * clamped - thumbSizePx * 0.5f).coerceIn(0f, (widthPx - thumbSizePx).coerceAtLeast(0f))
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbX.roundToInt(), 0) }
                .size(thumbSizeDp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (dragging) 1.0f else 0.85f)),
        )
    }
}
