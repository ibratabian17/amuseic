package com.amuseic.app.ui.player.lyrics

import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amuseic.app.R
import com.amuseic.app.bridge.LyricLineUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalIsTv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val YouLyEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)
private val YOULY_KEEP_ALIVE_ZONE_BASE_DP = 350.dp

/**
 * Expands the RenderNode surface behind Modifier.blur so RenderEffect doesn't clip overflowing glyphs or halos.
 */
private fun Modifier.unclippedBlur(
    blurPx: Float,
    bleedHorizontalPx: Int,
    bleedTopPx: Int,
    bleedBottomPx: Int,
    density: Density,
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || blurPx <= 0.25f) return this
    val bleedH = bleedHorizontalPx.coerceAtLeast(0)
    val bleedTop = bleedTopPx.coerceAtLeast(0)
    val bleedBottom = bleedBottomPx.coerceAtLeast(0)
    val padW = bleedH * 2
    val padH = bleedTop + bleedBottom
    return this
        .layout { measurable, constraints ->
            val expandedConstraints = Constraints(
                minWidth = (constraints.minWidth.toLong() + padW).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                maxWidth = if (constraints.hasBoundedWidth) {
                    (constraints.maxWidth.toLong() + padW).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } else {
                    Constraints.Infinity
                },
                minHeight = (constraints.minHeight.toLong() + padH).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                maxHeight = if (constraints.hasBoundedHeight) {
                    (constraints.maxHeight.toLong() + padH).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } else {
                    Constraints.Infinity
                },
            )
            val placeable = measurable.measure(expandedConstraints)
            layout(
                (placeable.width - padW).coerceAtLeast(0),
                (placeable.height - padH).coerceAtLeast(0),
            ) {
                placeable.place(-bleedH, -bleedTop)
            }
        }
        .blur(with(density) { blurPx.toDp() }, edgeTreatment = BlurredEdgeTreatment.Unbounded)
        .layout { measurable, constraints ->
            val childConstraints = Constraints(
                minWidth = (constraints.minWidth - padW).coerceAtLeast(0),
                maxWidth = if (constraints.hasBoundedWidth) {
                    (constraints.maxWidth - padW).coerceAtLeast(0)
                } else {
                    Constraints.Infinity
                },
                minHeight = (constraints.minHeight - padH).coerceAtLeast(0),
                maxHeight = if (constraints.hasBoundedHeight) {
                    (constraints.maxHeight - padH).coerceAtLeast(0)
                } else {
                    Constraints.Infinity
                },
            )
            val placeable = measurable.measure(childConstraints)
            layout(placeable.width + padW, placeable.height + padH) {
                placeable.place(bleedH, bleedTop)
            }
        }
}

private data class YouLyScrollSnapshot(
    val target: YouLyScrollTarget,
    val viewportHeight: Int,
    val viewportWidth: Int,
    val visibleItemsCount: Int,
    val anchorTopPx: Int,
    val keepAlivePx: Int,
)

private data class YouLyReflowSnapshot(
    val target: YouLyScrollTarget,
    val contentSize: Int,
    val viewportHeight: Int,
    val reflowSignal: Long,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsView(
    songKey: String,
    lines: List<LyricLineUi>,
    positionMs: Long = 0L,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    lyricsSynced: Boolean,
    showTranslation: Boolean,
    showTransliteration: Boolean,
    songwriters: List<String>,
    lyricsFontSize: Int,
    lyricsBlurInactive: Boolean,
    reducedMotion: Boolean,
    onSeekMs: (Long) -> Unit,
    onUserInteract: () -> Unit,
    modifier: Modifier = Modifier,
    youlyPayloadJson: String = "",
    lyricsSource: String = "",
    lyricsSourceUrl: String = "",
    lyricsCurator: String = "",
    lyricsCuratorUrl: String = "",
    lyricsProvider: String = "",
    onScrollDelta: (Float) -> Unit = {},
    onDragStateChanged: (Boolean) -> Unit = {},
    bottomOverlayHeightDp: Dp = 0.dp,
    lyricsRelaxScroll: Boolean = false,
    lyricsLargerTextMode: String = "lyrics",
    lyricsCompactPronunciation: Boolean = true,
    lyricsPronounceLatinWords: Boolean = true,
    anchorTopRatio: Float = YOULY_ANCHOR_TOP_RATIO,
    lineSpacingDp: Dp = YOULY_BETWEEN_LINE_SPACING_DP,
    bgSpacingDp: Dp = YOULY_BG_MARGIN_TOP_DP,
    interactive: Boolean = true,
    positionMsFlow: StateFlow<Long>? = null,
) {
    val engine = remember { YouLyEngine() }
    val textMeasurer = rememberTextMeasurer(cacheSize = 384)
    val density = LocalDensity.current
    val baseFontFamily = LocalTextStyle.current.fontFamily
    val leadProvider = rememberDisplayPresentationLeadProvider(active = isPlaying && lyricsSynced)

    var assembled by remember(songKey) { mutableStateOf<YouLyAssembledLyrics?>(null) }
    // activeVersion only increments when active line / gap / BG / deact lifecycle membership changes.
    var activeVersion by remember(songKey) { mutableIntStateOf(0) }
    // frameTickState is read ONLY by active word tracks, animating BG blocks, and active gap dots.
    val frameTickState = remember(songKey) { mutableIntStateOf(0) }
    val scrollTargetState = remember(songKey) { mutableStateOf(YouLyScrollTarget()) }

    val lazyListState = key(songKey, lyricsSynced) { rememberLazyListState() }
    val scrollShifter = remember(songKey) { YouLyScrollShifter() }
    scrollShifter.reducedMotion = reducedMotion
    LaunchedEffect(scrollShifter) { scrollShifter.runClock() }

    val activeProgrammaticScrolls = remember(songKey) { mutableIntStateOf(0) }
    val scrollInCode = remember(activeProgrammaticScrolls) { derivedStateOf { activeProgrammaticScrolls.intValue > 0 } }
    val isDragged = key(songKey, lyricsSynced) { lazyListState.interactionSource.collectIsDraggedAsState() }
    val isManualScrolling = remember(lazyListState, scrollInCode, isDragged) {
        derivedStateOf { isDragged.value || (lazyListState.isScrollInProgress && !scrollInCode.value) }
    }

    var userScrolling by remember(songKey) { mutableStateOf(false) }
    var isFirstPass by remember(songKey, lyricsSynced) { mutableStateOf(true) }

    var anchorPosMs by remember(songKey) { mutableStateOf((positionMsFlow?.value ?: positionMs).toDouble()) }
    var anchorWallMs by remember(songKey) { mutableStateOf(0.0) }
    var forceNextScroll by remember(songKey) { mutableStateOf(true) }
    var forceNextScrollOnly by remember(songKey) { mutableStateOf(false) }
    var pauseSettleUntilWallMs by remember(songKey) { mutableStateOf(0.0) }

    val latestPositionMs by rememberUpdatedState(positionMs)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestUserInteract by rememberUpdatedState(onUserInteract)
    val latestScrollDelta by rememberUpdatedState(onScrollDelta)
    val latestDragStateChanged by rememberUpdatedState(onDragStateChanged)

    fun effectivePositionMs(nowWallMs: Double, frameTimeNanos: Long = 0L): Double {
        if (!latestIsPlaying || anchorWallMs <= 0.0) return anchorPosMs
        val lead = if (frameTimeNanos > 0L) leadProvider.leadMs(frameTimeNanos).toDouble() else 0.0
        return anchorPosMs + max(0.0, nowWallMs - anchorWallMs) + lead
    }

    fun applyPositionUpdate(incomingMs: Long, playing: Boolean) {
        val now = engine.monotonicMs()
        val predicted = effectivePositionMs(now)
        val incoming = incomingMs.toDouble()
        val drift = abs(incoming - predicted)
        if (!playing || anchorWallMs <= 0.0 || drift > 80.0) {
            anchorPosMs = incoming
            anchorWallMs = now
        } else if (drift > 8.0) {
            anchorPosMs = predicted + (incoming - predicted) * 0.35
            anchorWallMs = now
        }
        if (drift > 1000.0) {
            forceNextScroll = true
        }
        if (!playing && assembled != null) {
            pauseSettleUntilWallMs = now + 700.0
        }
    }

    LaunchedEffect(songKey, youlyPayloadJson) {
        val now = engine.monotonicMs()
        anchorPosMs = (positionMsFlow?.value ?: latestPositionMs).toDouble()
        anchorWallMs = now
        forceNextScroll = true
        forceNextScrollOnly = false
        userScrolling = false
        isFirstPass = true
        engine.setUserScrolled(false)
        scrollShifter.suppress(0L)

        val parsed = if (youlyPayloadJson.isNotBlank()) {
            runCatching { YouLyJson.decodeFromString<YouLyAssembledLyrics>(youlyPayloadJson) }.getOrNull()
        } else {
            null
        }
        assembled = parsed
        if (parsed != null) {
            engine.loadLyrics(parsed)
        }
        scrollTargetState.value = engine.scrollTarget
        activeVersion = engine.activeVersion
        frameTickState.intValue++
    }

    if (positionMsFlow != null) {
        LaunchedEffect(positionMsFlow, isPlaying) {
            positionMsFlow.collect { incoming ->
                applyPositionUpdate(incoming, isPlaying)
            }
        }
    } else {
        LaunchedEffect(positionMs, isPlaying) {
            applyPositionUpdate(positionMs, isPlaying)
        }
    }

    // Mark userScrolling immediately on drag start and notify controls host.
    LaunchedEffect(isDragged.value) {
        latestDragStateChanged(isDragged.value)
        if (isDragged.value) {
            userScrolling = true
            engine.setUserScrolled(true)
            latestUserInteract()
        }
    }

    // 5-second idle timer after user finishes dragging/flinging.
    LaunchedEffect(userScrolling, isDragged.value, lazyListState.isScrollInProgress) {
        engine.setUserScrolled(userScrolling)
        if (userScrolling && !isDragged.value && !lazyListState.isScrollInProgress) {
            delay(5000L)
            userScrolling = false
            engine.setUserScrolled(false)
            forceNextScrollOnly = true
            pauseSettleUntilWallMs = engine.monotonicMs() + 700.0
        }
    }

    val nestedScrollConnection = remember(songKey) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !scrollInCode.value && abs(available.y) > 0.5f) {
                    userScrolling = true
                    engine.setUserScrolled(true)
                    latestUserInteract()
                    // Positive = scrolling down, negative = scrolling up.
                    latestScrollDelta(-available.y)
                }
                return Offset.Zero
            }
        }
    }

    val currentAssembled = assembled
    if (currentAssembled == null) {
        if (isLoading) {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ContainedLoadingIndicator()
            }
        } else if (lines.isEmpty() && youlyPayloadJson.isBlank()) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No lyrics available",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Box(modifier = modifier.fillMaxSize())
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val viewportWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val effectiveFontSizeSp = if ((lyricsLargerTextMode == "romanization" || lyricsLargerTextMode == "pronunciation") && showTransliteration) {
            (lyricsFontSize * 0.88f).coerceAtLeast(16f)
        } else {
            lyricsFontSize.toFloat()
        }
        val fontSizePx = with(density) { effectiveFontSizeSp.sp.toPx() }

        val songLayout = remember(
            currentAssembled,
            density,
            baseFontFamily,
            viewportWidthPx,
            viewportHeightPx,
            fontSizePx,
            showTranslation,
            showTransliteration,
            lyricsSynced,
            reducedMotion,
            anchorTopRatio,
            lineSpacingDp,
            bgSpacingDp,
        ) {
            measureYouLySongLayout(
                assembled = currentAssembled,
                textMeasurer = textMeasurer,
                density = density,
                fontFamily = baseFontFamily,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                fontSizePx = fontSizePx,
                showTranslation = showTranslation,
                showTransliteration = showTransliteration,
                isSynced = lyricsSynced,
                lightweight = reducedMotion,
                anchorTopRatio = anchorTopRatio,
                lineSpacingDp = lineSpacingDp,
                bgSpacingDp = bgSpacingDp,
            )
        }

        val displayLines = remember(songLayout) {
            songLayout.lines.filter { !it.line.isMetadata }
        }
        val lineIndexToListIndex = remember(songLayout, displayLines) {
            IntArray(songLayout.lines.size) { -1 }.also { map ->
                displayLines.forEachIndexed { listIdx, measured ->
                    val srcIdx = measured.line.index
                    if (srcIdx in map.indices) map[srcIdx] = listIdx
                }
            }
        }
        val effectiveSource = lyricsSource.ifBlank { lyricsProvider }
        val hasFooter = songwriters.isNotEmpty() || effectiveSource.isNotEmpty()
        val linesBefore = remember(displayLines, hasFooter) { buildYouLyLinesBefore(displayLines, hasFooter = hasFooter) }
        val latestLinesBefore by rememberUpdatedState(linesBefore)
        val latestLineToList by rememberUpdatedState(lineIndexToListIndex)

        val isTv = LocalIsTv.current
        val maskPadPx = remember(fontSizePx) { round(fontSizePx * 0.5f).coerceAtLeast(14f) }
        val glowBlurPx = remember(fontSizePx) { (fontSizePx * 0.147f).coerceAtLeast(2f) }
        val maskCache = remember(songLayout, maskPadPx, isTv) {
            YouLyMaskCache(
                padPx = maskPadPx,
                maxCacheBytes = if (isTv) 4L * 1024L * 1024L else 16L * 1024L * 1024L,
            )
        }
        DisposableEffect(maskCache) {
            onDispose { maskCache.clear() }
        }

        // Keep-alive zone keeps off-screen items composed for FLIP; capped on TV to limit RenderEffect blur surfaces.
        val keepAliveZoneDp = if (isTv) {
            200.dp.coerceAtMost(maxHeight * 0.45f)
        } else {
            (YOULY_KEEP_ALIVE_ZONE_BASE_DP * (lyricsFontSize / 36f).coerceAtLeast(1f))
                .coerceAtMost(maxHeight)
        }
        val keepAliveZonePx = with(density) { keepAliveZoneDp.roundToPx() }
        val innerPadTopPx = with(density) { YOULY_INNER_PAD_TOP_DP.roundToPx() }
        val anchorTopPx = ((viewportHeightPx * anchorTopRatio).roundToInt() - innerPadTopPx).coerceAtLeast(0)
        val topPaddingDp = if (songLayout.isPlainTextMode) {
            YOULY_STATIC_TOP_MARGIN_DP + keepAliveZoneDp
        } else {
            with(density) { anchorTopPx.toDp() } + keepAliveZoneDp
        }
        val bottomTailDp = bottomOverlayHeightDp + with(density) { (viewportHeightPx * 0.2775f).toDp() }
        val bottomPaddingDp = if (songLayout.isPlainTextMode) {
            bottomTailDp + keepAliveZoneDp
        } else {
            with(density) { (viewportHeightPx * (1f - anchorTopRatio)).toDp() }
                .coerceAtLeast(bottomTailDp) + keepAliveZoneDp
        }

        val latestAnchorTopPx by rememberUpdatedState(anchorTopPx)
        val latestKeepAliveZonePx by rememberUpdatedState(keepAliveZonePx)
        val latestViewportHeightPx by rememberUpdatedState(viewportHeightPx)

        // Sliced 3ms-budget prewarming of Alpha8 glyph & glow masks for active + neighbor lines.
        LaunchedEffect(songLayout, activeVersion, reducedMotion, isTv) {
            if (reducedMotion || !currentAssembled.isWordByWord || !lyricsSynced) return@LaunchedEffect
            val primary = engine.primaryActiveIndex.coerceAtLeast(0)
            val offsets = if (isTv) intArrayOf(0, 1, -1) else intArrayOf(0, 1, -1, 2, -2)
            for (offset in offsets) {
                val targetIdx = primary + offset
                val line = songLayout.lines.getOrNull(targetIdx) ?: continue
                if (!line.line.isGap && !line.line.isMetadata) {
                    maskCache.prewarmLine(line, density, glowBlurPx)
                }
            }
        }

        LaunchedEffect(songLayout) {
            engine.setMeasuredLayout(songLayout, viewportHeightPx.toDouble())
            val now = engine.monotonicMs()
            forceNextScroll = false
            forceNextScrollOnly = false
            engine.tick(
                positionMs = effectivePositionMs(now),
                wallTimeMs = now,
                forceScroll = isFirstPass,
                scrollOnlyForce = !isFirstPass,
                relaxScroll = false,
                lightweight = reducedMotion,
            )
            scrollTargetState.value = engine.scrollTarget
            if (activeVersion != engine.activeVersion) activeVersion = engine.activeVersion
            frameTickState.intValue++
        }

        // Dual-clock ticker: 60/120fps with vsync lead for WBW/animations, deadline sleep for idle LBL.
        LaunchedEffect(songLayout, isPlaying, reducedMotion) {
            withContext(FixedMotionDurationScale(if (reducedMotion) 0f else 1f)) {
                while (true) {
                    val nowLoop = engine.monotonicMs()
                    val settleActive = nowLoop < pauseSettleUntilWallMs
                    val needsFrame = isPlaying || engine.hasActiveAnimations || settleActive || forceNextScroll || forceNextScrollOnly
                    if (!needsFrame) {
                        delay(32L)
                        continue
                    }
                    if (isPlaying && !currentAssembled.isWordByWord && !engine.hasActiveAnimations && !settleActive && !forceNextScroll && !forceNextScrollOnly) {
                        val untilDeadline = engine.nextDeadlineMs(effectivePositionMs(nowLoop))
                        if (untilDeadline > 48L) {
                            delay((untilDeadline - 48L).coerceAtMost(250L))
                            continue
                        }
                    }
                    withFrameNanos { frameTimeNanos ->
                        val now = engine.monotonicMs()
                        val pos = effectivePositionMs(now, frameTimeNanos)
                        val force = forceNextScroll
                        val forceOnly = forceNextScrollOnly
                        forceNextScroll = false
                        forceNextScrollOnly = false
                        engine.tick(
                            positionMs = pos,
                            wallTimeMs = now,
                            forceScroll = force,
                            scrollOnlyForce = forceOnly,
                            relaxScroll = false,
                            lightweight = reducedMotion,
                            onLayoutShift = { lineIdx, deltaPx ->
                                val listIdx = latestLineToList.getOrElse(lineIdx) { -1 }
                                if (listIdx >= 0) {
                                    scrollShifter.recordLayoutShift(listIdx, deltaPx)
                                }
                            },
                        )
                        val nextTarget = engine.scrollTarget
                        if (scrollTargetState.value != nextTarget) {
                            scrollTargetState.value = nextTarget
                        }
                        if (activeVersion != engine.activeVersion) {
                            activeVersion = engine.activeVersion
                        }
                        frameTickState.intValue++
                    }
                }
            }
        }

        LaunchedEffect(songLayout, lyricsSynced, reducedMotion) {
            if (!lyricsSynced || displayLines.isEmpty()) return@LaunchedEffect
            var lastTargetListIndex = -1
            var lastSettledTarget: YouLyScrollTarget? = null
            var lastViewportH = -1
            var lastViewportW = -1
            var lastAnchorPx = -1
            var lastKeepAlivePx = -1

            fun toListIndex(srcLineIndex: Int): Int =
                if (srcLineIndex in latestLineToList.indices) latestLineToList[srcLineIndex] else -1

            // Align primary active line to viewportStart + keepAlive + 25% viewportHeight.
            fun targetScrollOffset(items: List<LazyListItemInfo>, targetListIndex: Int): Int? {
                val item = items.firstOrNull { it.index == targetListIndex } ?: return null
                return item.offset - (lazyListState.layoutInfo.viewportStartOffset + latestKeepAliveZonePx + latestAnchorTopPx)
            }

            // Reflow watcher: smoothly re-align when a gap closes or BG vocal collapses while staying on the same line.
            launch {
                snapshotFlow {
                    if (userScrolling || isManualScrolling.value) return@snapshotFlow null
                    val info = lazyListState.layoutInfo
                    YouLyReflowSnapshot(
                        target = scrollTargetState.value,
                        contentSize = info.visibleItemsInfo.sumOf { it.size },
                        viewportHeight = info.viewportSize.height,
                        reflowSignal = scrollShifter.reflowSignal,
                    )
                }.collectLatest { snap ->
                    if (snap == null) return@collectLatest
                    if (scrollInCode.value) snapshotFlow { scrollInCode.value }.first { !it }
                    val layoutInfo = lazyListState.layoutInfo
                    val viewportResizing =
                        layoutInfo.viewportSize.height != lastViewportH ||
                            layoutInfo.viewportSize.width != lastViewportW ||
                            latestAnchorTopPx != lastAnchorPx ||
                            latestKeepAliveZonePx != lastKeepAlivePx
                    val target = scrollTargetState.value
                    val targetListIdx = toListIndex(target.primaryLineIndex)
                    if (viewportResizing ||
                        targetListIdx < 0 ||
                        targetListIdx != lastTargetListIndex ||
                        target.activeLineIndices != lastSettledTarget?.activeLineIndices ||
                        scrollShifter.isStaging ||
                        userScrolling ||
                        isDragged.value ||
                        isManualScrolling.value
                    ) {
                        return@collectLatest
                    }
                    val offset = targetScrollOffset(layoutInfo.visibleItemsInfo, targetListIdx) ?: return@collectLatest
                    if (abs(offset) <= 1) return@collectLatest
                    activeProgrammaticScrolls.intValue++
                    scrollShifter.isReflowing = true
                    try {
                        if (!scrollShifter.isRunning && !scrollShifter.isSuppressed) {
                            val groupEndListIdx = toListIndex(target.lastActiveGroupEndIndex).coerceAtLeast(targetListIdx)
                            scrollShifter.arm(
                                YouLyScrollStagger(
                                    scrollingDown = offset >= 0,
                                    referenceIndex = targetListIdx,
                                    staggerAfterIndex = maxOf(targetListIdx, groupEndListIdx),
                                    durationMs = if (lyricsRelaxScroll) (target.scrollDurationMs * 1.4).roundToLong() else target.scrollDurationMs,
                                    linesBefore = latestLinesBefore,
                                    zeta = if (lyricsRelaxScroll) (target.scrollZeta * 1.15f) else target.scrollZeta,
                                    zeroDelay = true,
                                ),
                            )
                        }
                        lazyListState.scrollBy(offset.toFloat())
                        scrollShifter.commitStaged()
                    } finally {
                        scrollShifter.isReflowing = false
                        activeProgrammaticScrolls.intValue = (activeProgrammaticScrolls.intValue - 1).coerceAtLeast(0)
                    }
                }
            }

            snapshotFlow {
                if (userScrolling || isManualScrolling.value) return@snapshotFlow null
                val info = lazyListState.layoutInfo
                YouLyScrollSnapshot(
                    target = scrollTargetState.value,
                    viewportHeight = info.viewportSize.height,
                    viewportWidth = info.viewportSize.width,
                    visibleItemsCount = info.visibleItemsInfo.size,
                    anchorTopPx = latestAnchorTopPx,
                    keepAlivePx = latestKeepAliveZonePx,
                )
            }.collect { snapshot ->
                if (snapshot == null || userScrolling || isManualScrolling.value) return@collect
                var target = snapshot.target
                var targetListIdx = toListIndex(target.primaryLineIndex)
                if (targetListIdx < 0) return@collect

                val viewportChanged =
                    snapshot.viewportHeight != lastViewportH ||
                        snapshot.viewportWidth != lastViewportW ||
                        snapshot.anchorTopPx != lastAnchorPx ||
                        snapshot.keepAlivePx != lastKeepAlivePx
                val targetPositionChanged =
                    targetListIdx != lastTargetListIndex ||
                        target.seq != lastSettledTarget?.seq ||
                        target.activeLineIndices != lastSettledTarget?.activeLineIndices

                if (!targetPositionChanged && !viewportChanged && !isFirstPass) {
                    return@collect
                }
                val targetChanged = target != lastSettledTarget
                val resizeOnly = viewportChanged && !targetPositionChanged && !targetChanged && !isFirstPass

                if (!scrollInCode.value) {
                    try {
                        activeProgrammaticScrolls.intValue++
                        val initialItems = lazyListState.layoutInfo.visibleItemsInfo
                        val initiallyMeasured = initialItems.any { it.index == targetListIdx }

                        // Stage 1 frame so any concurrent gap/BG height change merges into one seamless FLIP.
                        if ((targetPositionChanged || targetChanged) && !isFirstPass && initiallyMeasured && !reducedMotion) {
                            scrollShifter.clearSuppression()
                            scrollShifter.beginStaging()
                            withFrameNanos { }
                            target = scrollTargetState.value
                            targetListIdx = toListIndex(target.primaryLineIndex)
                            lastSettledTarget = target
                            if (userScrolling || isManualScrolling.value || targetListIdx < 0) {
                                scrollShifter.cancelStaging()
                                return@collect
                            }
                        } else if (targetChanged) {
                            lastSettledTarget = target
                        }

                        lastViewportH = lazyListState.layoutInfo.viewportSize.height
                        lastViewportW = lazyListState.layoutInfo.viewportSize.width
                        lastAnchorPx = latestAnchorTopPx
                        lastKeepAlivePx = latestKeepAliveZonePx

                        var items = lazyListState.layoutInfo.visibleItemsInfo
                        val wasUnmeasured = items.none { it.index == targetListIdx }

                        if (wasUnmeasured) {
                            scrollShifter.cancelStaging()
                            scrollShifter.suppress(0L)
                            lazyListState.scrollToItem(targetListIdx, 0)
                            withFrameNanos { }
                            items = lazyListState.layoutInfo.visibleItemsInfo
                            val alignOffset = targetScrollOffset(items, targetListIdx) ?: 0
                            if (isFirstPass || reducedMotion || items.isEmpty()) {
                                if (abs(alignOffset) > 0) {
                                    lazyListState.scrollBy(alignOffset.toFloat())
                                }
                            } else if (!userScrolling && !isDragged.value) {
                                val leadPx =
                                    (if (targetListIdx >= lazyListState.firstVisibleItemIndex) 1f else -1f) *
                                        (latestViewportHeightPx * 0.35f)
                                lazyListState.scrollBy(alignOffset.toFloat() - leadPx)
                                scrollShifter.suppress(YOULY_FORCED_SCROLL_MS.toLong())
                                withContext(FixedMotionDurationScale(1f)) {
                                    lazyListState.animateScrollBy(
                                        leadPx,
                                        tween(YOULY_FORCED_SCROLL_MS, easing = YouLyScrollEasing),
                                    )
                                }
                            }
                            items = lazyListState.layoutInfo.visibleItemsInfo
                        } else {
                            val scrollOffset = targetScrollOffset(items, targetListIdx)
                            if (!userScrolling && !isDragged.value && scrollOffset != null) {
                                val offsetPx = scrollOffset.toFloat()
                                val isFarJump = abs(offsetPx) > latestViewportHeightPx * 2f
                                val useNativeSmooth = !isFirstPass && !resizeOnly && !target.isClickSeek && (target.isSeek || isFarJump || reducedMotion)

                                when {
                                    isFirstPass -> {
                                        scrollShifter.cancelStaging()
                                        scrollShifter.suppress(0L)
                                        if (abs(scrollOffset) > 1) {
                                            lazyListState.scrollBy(offsetPx)
                                        }
                                    }

                                    useNativeSmooth -> {
                                        scrollShifter.cancelStaging()
                                        if (abs(scrollOffset) > 1) {
                                            if (reducedMotion) {
                                                scrollShifter.suppress(0L)
                                                lazyListState.scrollBy(offsetPx)
                                            } else {
                                                scrollShifter.suppress(YOULY_FORCED_SCROLL_MS.toLong())
                                                withContext(FixedMotionDurationScale(1f)) {
                                                    lazyListState.animateScrollBy(
                                                        offsetPx,
                                                        tween(YOULY_FORCED_SCROLL_MS, easing = YouLyScrollEasing),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    resizeOnly -> {
                                        scrollShifter.clearSuppression()
                                        val groupEndListIdx = toListIndex(target.lastActiveGroupEndIndex).coerceAtLeast(targetListIdx)
                                        scrollShifter.arm(
                                            YouLyScrollStagger(
                                                scrollingDown = offsetPx >= 0f,
                                                referenceIndex = targetListIdx,
                                                staggerAfterIndex = maxOf(targetListIdx, groupEndListIdx),
                                                durationMs = target.scrollDurationMs,
                                                linesBefore = latestLinesBefore,
                                                zeta = YOULY_ZETA_DEFAULT,
                                                zeroDelay = true,
                                            ),
                                        )
                                        if (abs(scrollOffset) > 1) {
                                            lazyListState.scrollBy(offsetPx)
                                        }
                                        scrollShifter.commitStaged()
                                    }

                                    abs(scrollOffset) > 1 || scrollShifter.hasStagedOffsets -> {
                                        scrollShifter.clearSuppression()
                                        val durationMs = if (target.isClickSeek) YOULY_CLICK_SEEK_FLIP_MS else target.scrollDurationMs
                                        val zeta = if (target.isClickSeek) YOULY_ZETA_DEFAULT else target.scrollZeta
                                        val prevIdx = if (lastTargetListIndex >= 0) lastTargetListIndex else targetListIdx
                                        val scrollingDown = when {
                                            targetListIdx > prevIdx -> true
                                            targetListIdx < prevIdx -> false
                                            else -> offsetPx >= 0f
                                        }
                                        val groupEndListIdx = toListIndex(target.lastActiveGroupEndIndex).coerceAtLeast(targetListIdx)
                                        scrollShifter.arm(
                                            YouLyScrollStagger(
                                                scrollingDown = scrollingDown,
                                                referenceIndex = targetListIdx,
                                                staggerAfterIndex = maxOf(targetListIdx, groupEndListIdx),
                                                durationMs = durationMs,
                                                linesBefore = latestLinesBefore,
                                                zeta = zeta,
                                                isClickSeek = target.isClickSeek,
                                                maxSteps = if (target.isClickSeek) 6 else 12,
                                            ),
                                        )
                                        if (abs(scrollOffset) > 0) {
                                            lazyListState.scrollBy(offsetPx)
                                        }
                                        scrollShifter.commitStaged()
                                    }

                                    else -> {
                                        scrollShifter.cancelStaging()
                                    }
                                }
                            } else {
                                scrollShifter.cancelStaging()
                            }
                        }

                        if (items.isNotEmpty() && lazyListState.layoutInfo.viewportSize.height > 0) {
                            if (isFirstPass && items.any { it.index == targetListIdx }) {
                                withFrameNanos { }
                                val postOffset = targetScrollOffset(lazyListState.layoutInfo.visibleItemsInfo, targetListIdx)
                                if (postOffset != null && abs(postOffset) > 1) {
                                    scrollShifter.suppress(0L)
                                    lazyListState.scrollBy(postOffset.toFloat())
                                }
                            }
                            isFirstPass = false
                            lastTargetListIndex = targetListIdx
                        }
                    } catch (e: CancellationException) {
                        scrollShifter.cancelStaging()
                        throw e
                    } catch (_: Exception) {
                        scrollShifter.cancelStaging()
                    } finally {
                        activeProgrammaticScrolls.intValue = (activeProgrammaticScrolls.intValue - 1).coerceAtLeast(0)
                    }
                }
            }
        }

        val ver = activeVersion
        val baseColor = Color.White
        val blurActiveNow = lyricsBlurInactive && !userScrolling && !isManualScrolling.value

        LazyColumn(
            state = lazyListState,
            userScrollEnabled = interactive,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(nestedScrollConnection)
                .layout { measurable, constraints ->
                    val requestedHeight =
                        (constraints.maxHeight.toLong() + keepAliveZonePx.toLong() * 2L)
                            .coerceAtMost(Int.MAX_VALUE.toLong())
                            .toInt()
                    val placeable = measurable.measure(
                        Constraints.fitPrioritizingWidth(
                            constraints.minWidth,
                            constraints.maxWidth,
                            constraints.minHeight,
                            requestedHeight,
                        ),
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(
                            0,
                            -minOf(keepAliveZonePx, (placeable.height - constraints.maxHeight) / 2),
                        )
                    }
                },
            contentPadding = PaddingValues(top = topPaddingDp, bottom = bottomPaddingDp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            itemsIndexed(
                items = displayLines,
                key = { _, lineLayout -> lineLayout.line.index },
                contentType = { _, lineLayout -> if (lineLayout.line.isGap) "gap" else "lyric-line" },
            ) { listIdx, lineLayout ->
                val lineIdx = lineLayout.line.index
                val flip = remember(lineIdx) { YouLyItemFlip() }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPlaced { coordinates ->
                            val itemTop = coordinates.positionInParent().y - latestKeepAliveZonePx
                            if (userScrolling || isManualScrolling.value) {
                                scrollShifter.onPlacedWhileScrolling(
                                    flip = flip,
                                    index = listIdx,
                                    top = itemTop,
                                )
                            } else {
                                scrollShifter.onPlaced(
                                    flip = flip,
                                    index = listIdx,
                                    top = itemTop,
                                    enabled = lyricsSynced && !userScrolling && !isManualScrolling.value,
                                )
                            }
                        }
                        .graphicsLayer {
                            translationY = scrollShifter.translationFor(flip)
                        },
                ) {
                    if (lineLayout.line.isGap) {
                        YouLyGapDotsLine(
                            lineLayout = lineLayout,
                            engine = engine,
                            activeVersion = ver,
                            frameTickState = frameTickState,
                            fontSizePx = fontSizePx,
                            baseColor = baseColor,
                        )
                    } else {
                        val onSeekThisLine = remember(lineIdx, lyricsSynced, reducedMotion) {
                            {
                                if (lyricsSynced) {
                                    val now = engine.monotonicMs()
                                    val targetMs = max(0.0, lineLayout.line.startTimeMs + engine.userOffsetMs - 50.0)
                                    anchorPosMs = targetMs
                                    anchorWallMs = now
                                    userScrolling = false
                                    engine.setUserScrolled(false)
                                    engine.notifyClick(targetMs, now)
                                    engine.tick(
                                        positionMs = targetMs,
                                        wallTimeMs = now,
                                        forceScroll = true,
                                        scrollOnlyForce = false,
                                        relaxScroll = false,
                                        lightweight = reducedMotion,
                                    )
                                    scrollTargetState.value = engine.scrollTarget
                                    pauseSettleUntilWallMs = now + 700.0
                                    if (activeVersion != engine.activeVersion) activeVersion = engine.activeVersion
                                    frameTickState.intValue++
                                    onSeekMs(targetMs.roundToLong())
                                }
                            }
                        }
                        YouLyLyricLineItem(
                            lineLayout = lineLayout,
                            engine = engine,
                            maskCache = maskCache,
                            glowBlurPx = glowBlurPx,
                            activeVersion = ver,
                            frameTickState = frameTickState,
                            fontSizePx = fontSizePx,
                            fontFamily = baseFontFamily,
                            baseColor = baseColor,
                            isWordByWord = currentAssembled.isWordByWord && !songLayout.isPlainTextMode,
                            isPlainTextMode = songLayout.isPlainTextMode,
                            showTranslation = showTranslation,
                            showTransliteration = showTransliteration,
                            blurInactive = blurActiveNow,
                            relaxScroll = lyricsRelaxScroll,
                            reducedMotion = reducedMotion,
                            largerTextMode = lyricsLargerTextMode,
                            compactPronunciation = lyricsCompactPronunciation,
                            pronounceLatinWords = lyricsPronounceLatinWords,
                            interactive = interactive,
                            onSeekLine = onSeekThisLine,
                        )
                    }
                }
            }

            if (hasFooter) {
                item(key = "songwriters_footer", contentType = "footer") {
                    val footerFlip = remember { YouLyItemFlip() }
                    val footerListIdx = displayLines.size
                    val footerContainerMarginH = with(density) { songLayout.containerMarginHorizPx.toDp() }
                    val footerInnerPadH = with(density) { songLayout.innerPadHorizPx.toDp() }
                    val footerTopPad = YOULY_INNER_PAD_TOP_DP
                    val footerBottomPad = YOULY_INNER_PAD_BOTTOM_DP

                    val lastRealListIdx = remember(displayLines) {
                        displayLines.indexOfLast { !it.line.isGap && !it.line.isMetadata }
                    }
                    val footerRankFromActive = remember(ver, lastRealListIdx) {
                        val primarySrc = engine.primaryActiveIndex
                        val primaryList = if (primarySrc in lineIndexToListIndex.indices) lineIndexToListIndex[primarySrc] else -1
                        if (primaryList < 0 || lastRealListIdx < 0) 0 else (lastRealListIdx - primaryList + 1).coerceAtLeast(0)
                    }
                    val targetFooterBlurPx = if (!blurActiveNow || songLayout.isPlainTextMode || footerRankFromActive == 0) {
                        0f
                    } else {
                        when (footerRankFromActive) {
                            1 -> 0.035f * fontSizePx
                            2 -> 0.058f * fontSizePx
                            3 -> 0.08f * fontSizePx
                            else -> 0.10f * fontSizePx
                        }
                    }
                    val animFooterBlurPx by animateFloatAsState(
                        targetValue = targetFooterBlurPx,
                        animationSpec = tween(durationMillis = 300, easing = YouLyEase),
                        label = "footerBlur",
                    )
                    val footerBleedH = max(round(fontSizePx * 0.65f).toInt(), ceil(animFooterBlurPx * 3f).toInt()).coerceAtLeast(24)
                    val footerBleedV = max(round(fontSizePx * 0.8f).toInt(), ceil(animFooterBlurPx * 3f).toInt()).coerceAtLeast(32)

                    val writtenByLabel = amuseicString(R.string.amuseic_lyrics_writtenby)
                    val providedByLabel = amuseicString(R.string.amuseic_lyrics_providedby)
                    val syncedByLabel = amuseicString(R.string.amuseic_lyrics_syncedby)
                    val creditsText = remember(writtenByLabel, songwriters) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append(writtenByLabel)
                            }
                            append(" ")
                            append(songwriters.joinToString(", "))
                        }
                    }
                    val sourceColor = baseColor.copy(alpha = if (songLayout.isPlainTextMode) 0.65f else 0.45f)
                    val linkStyles = remember(sourceColor) {
                        TextLinkStyles(
                            style = SpanStyle(
                                color = sourceColor,
                                textDecoration = TextDecoration.Underline,
                            ),
                        )
                    }
                    val sourceText = remember(providedByLabel, syncedByLabel, effectiveSource, lyricsSourceUrl, lyricsCurator, lyricsCuratorUrl, linkStyles, interactive) {
                        buildAnnotatedString {
                            append(providedByLabel)
                            append(" ")
                            if (interactive && lyricsSourceUrl.isNotBlank()) {
                                withLink(LinkAnnotation.Url(url = lyricsSourceUrl, styles = linkStyles)) {
                                    append(effectiveSource)
                                }
                            } else {
                                append(effectiveSource)
                            }
                            if (lyricsCurator.isNotBlank()) {
                                append(" (")
                                append(syncedByLabel.trimEnd())
                                append(" ")
                                if (interactive && lyricsCuratorUrl.isNotBlank()) {
                                    withLink(LinkAnnotation.Url(url = lyricsCuratorUrl, styles = linkStyles)) {
                                        append(lyricsCurator)
                                    }
                                } else {
                                    append(lyricsCurator)
                                }
                                append(")")
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPlaced { coordinates ->
                                val itemTop = coordinates.positionInParent().y - latestKeepAliveZonePx
                                if (userScrolling || isManualScrolling.value) {
                                    scrollShifter.onPlacedWhileScrolling(
                                        flip = footerFlip,
                                        index = footerListIdx,
                                        top = itemTop,
                                    )
                                } else {
                                    scrollShifter.onPlaced(
                                        flip = footerFlip,
                                        index = footerListIdx,
                                        top = itemTop,
                                        enabled = lyricsSynced && !userScrolling && !isManualScrolling.value,
                                    )
                                }
                            }
                            .graphicsLayer {
                                translationY = scrollShifter.translationFor(footerFlip)
                            }
                            .padding(horizontal = footerContainerMarginH),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .unclippedBlur(
                                    blurPx = animFooterBlurPx,
                                    bleedHorizontalPx = footerBleedH,
                                    bleedTopPx = footerBleedV,
                                    bleedBottomPx = footerBleedV,
                                    density = density,
                                )
                                .padding(
                                    top = footerTopPad,
                                    bottom = footerBottomPad,
                                    start = footerInnerPadH,
                                    end = footerInnerPadH,
                                ),
                            verticalArrangement = Arrangement.spacedBy(with(density) { round(fontSizePx * 0.15f).toDp() }),
                        ) {
                            if (songwriters.isNotEmpty()) {
                                val creditsFontPx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO)
                                Text(
                                    text = creditsText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = baseFontFamily,
                                        fontSize = with(density) { creditsFontPx.toSp() },
                                        lineHeight = with(density) { round(creditsFontPx * 1.3f).toSp() },
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = baseColor.copy(alpha = if (songLayout.isPlainTextMode) 0.75f else 0.45f),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (effectiveSource.isNotEmpty()) {
                                Text(
                                    text = sourceText,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = baseFontFamily,
                                        fontSize = with(density) { (fontSizePx * 0.5f).toSp() },
                                        lineHeight = with(density) { round(fontSizePx * 0.5f * 1.3f).toSp() },
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    color = sourceColor,
                                    modifier = Modifier.fillMaxWidth(),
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
private fun YouLyGapDotsLine(
    lineLayout: MeasuredLineLayout,
    engine: YouLyEngine,
    activeVersion: Int,
    frameTickState: State<Int>,
    fontSizePx: Float,
    baseColor: Color,
) {
    val density = LocalDensity.current
    val lineIdx = lineLayout.line.index
    val lineEval = remember(activeVersion, lineIdx) { engine.lineState(lineIdx) }
    val gapOpen = lineEval?.isGapOpen == true

    if (!gapOpen) {
        Box(modifier = Modifier.fillMaxWidth().height(0.dp))
        return
    }

    val gapH = round(fontSizePx * 1.8f)
    val dotSizePx = round(fontSizePx * 0.4f)
    val dotSpacingPx = round(fontSizePx * 0.2f)
    val topInsetPx = round(fontSizePx * 0.4f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { gapH.toDp() })
            .graphicsLayer {
                frameTickState.value
                alpha = (engine.lineState(lineIdx)?.gapOpacity ?: 0.0).toFloat().coerceIn(0f, 1f)
            },
        contentAlignment = if (lineLayout.originIsRight) Alignment.TopEnd else Alignment.TopStart,
    ) {
        Row(
            modifier = Modifier
                .padding(
                    top = with(density) { topInsetPx.toDp() },
                    start = with(density) { if (!lineLayout.originIsRight) lineLayout.padLeftPx.toDp() else 0.dp },
                    end = with(density) { if (lineLayout.originIsRight) lineLayout.padRightPx.toDp() else 0.dp },
                )
                .graphicsLayer {
                    frameTickState.value
                    val eval = engine.lineState(lineIdx)
                    val s = if (eval?.isActive == true) eval.gapLoopScale.toFloat() else (eval?.gapEndedScale ?: 0.0).toFloat()
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                },
            horizontalArrangement = Arrangement.spacedBy(with(density) { dotSpacingPx.toDp() }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until 3) {
                Canvas(
                    modifier = Modifier.size(with(density) { dotSizePx.toDp() }),
                ) {
                    frameTickState.value
                    val dotAlphaRaw = engine.lineState(lineIdx)?.gapDotAlphas?.getOrNull(i)?.toFloat() ?: 0.35f
                    val fillAlpha = ((dotAlphaRaw - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    drawCircle(color = baseColor.copy(alpha = 0x55 / 255f))
                    if (fillAlpha > 0.005f) {
                        drawCircle(color = baseColor.copy(alpha = fillAlpha))
                    }
                }
            }
        }
    }
}

@Composable
private fun YouLyLyricLineItem(
    lineLayout: MeasuredLineLayout,
    engine: YouLyEngine,
    maskCache: YouLyMaskCache,
    glowBlurPx: Float,
    activeVersion: Int,
    frameTickState: State<Int>,
    fontSizePx: Float,
    fontFamily: FontFamily?,
    baseColor: Color,
    isWordByWord: Boolean,
    isPlainTextMode: Boolean,
    showTranslation: Boolean,
    showTransliteration: Boolean,
    blurInactive: Boolean,
    relaxScroll: Boolean,
    reducedMotion: Boolean,
    largerTextMode: String = "lyrics",
    compactPronunciation: Boolean = true,
    pronounceLatinWords: Boolean = true,
    interactive: Boolean = true,
    onSeekLine: () -> Unit,
) {
    val density = LocalDensity.current
    val lineIdx = lineLayout.line.index
    val lineEval = remember(activeVersion, lineIdx) { engine.lineState(lineIdx) }
    val isActive = lineEval?.isActive == true
    val isCatchingUp = lineEval?.isCatchingUp == true
    val isNoFade = lineEval?.isNoFade == true
    val hasActiveBgAnim = lineEval?.hasActiveBgAnim == true
    val posClass = lineEval?.positionClass ?: ""

    val targetLineOpacity = if (isPlainTextMode || isActive) 1.0f else 0.8f
    val animLineOpacity by animateFloatAsState(
        targetValue = targetLineOpacity,
        animationSpec = tween(durationMillis = if (isNoFade) 0 else 300, easing = YouLyEase),
        label = "lineOpacity",
    )

    val targetScale = when {
        reducedMotion || relaxScroll || isPlainTextMode -> 1.0f
        isActive -> 1.001f
        else -> 0.93f
    }
    val animScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(
            durationMillis = when {
                isNoFade -> 0
                reducedMotion || relaxScroll || isPlainTextMode -> 300
                isActive -> 500
                else -> 700
            },
            easing = YouLyEase,
        ),
        label = "lineScale",
    )

    val targetBlurPx = if (!blurInactive || isPlainTextMode || isActive) {
        0f
    } else {
        when (posClass) {
            "post-active-line", "next-active-line", "lyrics-activest" -> 0.035f * fontSizePx
            "prev-2", "next-2" -> 0.058f * fontSizePx
            "prev-3", "next-3" -> 0.08f * fontSizePx
            else -> 0.10f * fontSizePx
        }
    }
    val animBlurPx by animateFloatAsState(
        targetValue = targetBlurPx,
        animationSpec = tween(durationMillis = if (isNoFade) 0 else 300, easing = YouLyEase),
        label = "lineBlur",
    )

    val bgExpanded = remember(activeVersion, lineIdx) { engine.isBgExpanded(lineIdx) }
    val bgVisible = lineLayout.line.hasBackgroundVocals &&
        lineLayout.bgHeightPx > 0f &&
        (isActive ||
            isCatchingUp ||
            bgExpanded ||
            hasActiveBgAnim ||
            (lineEval?.bgProgress ?: 0.0) > 0.001 ||
            (lineEval?.bgOpacity ?: 0.0) > 0.001)

    val blurBleedH = max(round(fontSizePx * 0.65f).toInt(), ceil(animBlurPx * 3f).toInt()).coerceAtLeast(24)
    val blurBaseBleedV = max(round(fontSizePx * 0.8f).toInt(), ceil(animBlurPx * 3f).toInt()).coerceAtLeast(32)
    val bgExtraBleed = if (bgVisible && lineLayout.bgHeightPx > 0f) {
        ceil(lineLayout.bgHeightPx + fontSizePx * 0.65f).toInt()
    } else {
        0
    }
    val blurBleedTop = blurBaseBleedV + if (lineLayout.line.bgOnTop) bgExtraBleed else 0
    val blurBleedBottom = blurBaseBleedV + bgExtraBleed

    val lineCardMinHeightDp = with(density) {
        (lineLayout.offsetHeightPx - lineLayout.lineBetweenSpacingPx).coerceAtLeast(0f).toDp()
    }
    val containerMarginHDp = with(density) { lineLayout.containerMarginHorizPx.toDp() }
    val lineGapBottomDp = with(density) { lineLayout.lineBetweenSpacingPx.toDp() }
    val innerPadLeftDp = with(density) { lineLayout.innerPadLeftPx.toDp() }
    val innerPadRightDp = with(density) { lineLayout.innerPadRightPx.toDp() }
    val innerPadTopDp = with(density) { lineLayout.innerPadTopPx.toDp() }
    val innerPadBottomDp = with(density) { lineLayout.innerPadBottomPx.toDp() }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = containerMarginHDp,
                end = containerMarginHDp,
                bottom = lineGapBottomDp,
            )
            .heightIn(min = lineCardMinHeightDp)
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onSeekLine,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        // Clip ripple to 16dp rounded corners without clipping text/glow overflow.
        if (interactive) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(YOULY_RIPPLE_CORNER_RADIUS_DP))
                    .indication(
                        interactionSource = interactionSource,
                        indication = ripple(color = Color.White.copy(alpha = 0.16f)),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .unclippedBlur(
                    blurPx = animBlurPx,
                    bleedHorizontalPx = blurBleedH,
                    bleedTopPx = blurBleedTop,
                    bleedBottomPx = blurBleedBottom,
                    density = density,
                )
                .padding(
                    start = innerPadLeftDp,
                    end = innerPadRightDp,
                    top = innerPadTopDp,
                    bottom = innerPadBottomDp,
                )
                .graphicsLayer {
                    alpha = animLineOpacity
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    scaleX = animScale
                    scaleY = animScale
                    transformOrigin = TransformOrigin(if (lineLayout.originIsRight) 1f else 0f, 0.5f)
                },
        ) {
            if (bgVisible && lineLayout.line.bgOnTop) {
                YouLyBackgroundBlock(
                    lineLayout = lineLayout,
                    engine = engine,
                    maskCache = maskCache,
                    glowBlurPx = glowBlurPx,
                    bgExpanded = bgExpanded,
                    hasActiveBgAnim = hasActiveBgAnim,
                    frameTickState = frameTickState,
                    fontSizePx = fontSizePx,
                    fontFamily = fontFamily,
                    baseColor = baseColor,
                    isActive = isActive,
                    isCatchingUp = isCatchingUp,
                    isWordByWord = isWordByWord,
                    showTranslation = showTranslation,
                    showTransliteration = showTransliteration,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (lineLayout.line.bgOnTop && hasActiveBgAnim) {
                            frameTickState.value
                            translationY = (engine.lineState(lineIdx)?.bgSiblingTranslateY ?: 0.0).toFloat()
                        } else {
                            translationY = 0f
                        }
                    },
            ) {
                val subTopPadDp = with(density) { round(fontSizePx * 0.2f).toDp() }
                val hasInlineRuby = showTransliteration && lineLayout.rubyTrack.boxes.isNotEmpty()
                if (isWordByWord && lineLayout.mainTrack.boxes.isNotEmpty()) {
                    if (showTransliteration && lineLayout.isInterleavedRtlSubrows && lineLayout.translitTrack.boxes.isNotEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            YouLyWordFlowTrack(
                                lineIndex = lineIdx,
                                trackLayout = lineLayout.mainTrack,
                                engine = engine,
                                maskCache = maskCache,
                                glowBlurPx = glowBlurPx,
                                isJoiningScript = lineLayout.mainTrack.isJoiningScript,
                                frameTickState = frameTickState,
                                fontSizePx = fontSizePx,
                                isBackground = false,
                                isRtl = lineLayout.mainTrack.isRtl,
                                isActive = isActive,
                                isCatchingUp = isCatchingUp,
                                isWordByWord = true,
                                lightweight = reducedMotion,
                                baseColor = baseColor,
                            )
                            YouLyWordFlowTrack(
                                lineIndex = lineIdx,
                                trackLayout = lineLayout.translitTrack,
                                engine = engine,
                                maskCache = maskCache,
                                glowBlurPx = glowBlurPx,
                                isJoiningScript = lineLayout.translitTrack.isJoiningScript,
                                frameTickState = frameTickState,
                                fontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO),
                                isBackground = false,
                                isRtl = lineLayout.translitTrack.isRtl,
                                isActive = isActive,
                                isCatchingUp = isCatchingUp,
                                isWordByWord = true,
                                lightweight = reducedMotion,
                                baseColor = baseColor.copy(alpha = 0.8f),
                            )
                        }
                    } else if (hasInlineRuby) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            YouLyWordFlowTrack(
                                lineIndex = lineIdx,
                                trackLayout = lineLayout.mainTrack,
                                engine = engine,
                                maskCache = maskCache,
                                glowBlurPx = glowBlurPx,
                                isJoiningScript = lineLayout.mainTrack.isJoiningScript,
                                frameTickState = frameTickState,
                                fontSizePx = fontSizePx,
                                isBackground = false,
                                isRtl = lineLayout.mainTrack.isRtl,
                                isActive = isActive,
                                isCatchingUp = isCatchingUp,
                                isWordByWord = true,
                                lightweight = reducedMotion,
                                baseColor = baseColor,
                            )
                            YouLyWordFlowTrack(
                                lineIndex = lineIdx,
                                trackLayout = lineLayout.rubyTrack,
                                engine = engine,
                                maskCache = maskCache,
                                glowBlurPx = glowBlurPx,
                                isJoiningScript = lineLayout.rubyTrack.isJoiningScript,
                                frameTickState = frameTickState,
                                fontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO),
                                isBackground = false,
                                isRtl = lineLayout.rubyTrack.isRtl,
                                isActive = isActive,
                                isCatchingUp = isCatchingUp,
                                isWordByWord = true,
                                lightweight = reducedMotion,
                                baseColor = baseColor.copy(alpha = 0.8f),
                            )
                        }
                    } else {
                        YouLyWordFlowTrack(
                            lineIndex = lineIdx,
                            trackLayout = lineLayout.mainTrack,
                            engine = engine,
                            maskCache = maskCache,
                            glowBlurPx = glowBlurPx,
                            isJoiningScript = lineLayout.mainTrack.isJoiningScript,
                            frameTickState = frameTickState,
                            fontSizePx = fontSizePx,
                            isBackground = false,
                            isRtl = lineLayout.mainTrack.isRtl,
                            isActive = isActive,
                            isCatchingUp = isCatchingUp,
                            isWordByWord = true,
                            lightweight = reducedMotion,
                            baseColor = baseColor,
                        )
                    }
                } else if (lineLayout.line.text.isNotBlank()) {
                    val plainAlpha by animateFloatAsState(
                        targetValue = if (isPlainTextMode || isActive) 1.0f else 0.35f,
                        animationSpec = tween(
                            durationMillis = if (isNoFade) 0 else if (isActive) 180 else 700,
                            easing = YouLyEase,
                        ),
                        label = "plainAlpha",
                    )
                    Text(
                        text = lineLayout.line.text,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = with(density) { fontSizePx.toSp() },
                            lineHeight = with(density) { round(fontSizePx * 1.22f).toSp() },
                            fontWeight = FontWeight.Bold,
                            textAlign = if (lineLayout.targetRight) TextAlign.End else TextAlign.Start,
                        ),
                        color = baseColor.copy(alpha = plainAlpha),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showTransliteration && !lineLayout.isInterleavedRtlSubrows && !hasInlineRuby) {
                    if (lineLayout.translitTrack.boxes.isNotEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().padding(top = subTopPadDp)) {
                            YouLyWordFlowTrack(
                                lineIndex = lineIdx,
                                trackLayout = lineLayout.translitTrack,
                                engine = engine,
                                maskCache = maskCache,
                                glowBlurPx = glowBlurPx,
                                isJoiningScript = lineLayout.translitTrack.isJoiningScript,
                                frameTickState = frameTickState,
                                fontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO),
                                isBackground = false,
                                isRtl = lineLayout.translitTrack.isRtl,
                                isActive = isActive,
                                isCatchingUp = isCatchingUp,
                                isWordByWord = isWordByWord,
                                lightweight = reducedMotion,
                                baseColor = baseColor.copy(alpha = 0.8f),
                            )
                        }
                    } else if (!lineLayout.line.romanizedText.isNullOrBlank() &&
                        (pronounceLatinWords || lineLayout.line.text.any { ch -> ch.code > 0x024F })
                    ) {
                        val romAlpha = if (!isWordByWord) (if (isActive) 0.8f else 0.48f) else 0.8f
                        val romRatio = if ((largerTextMode == "romanization" || largerTextMode == "pronunciation")) 0.92f else YOULY_SECONDARY_TEXT_RATIO
                        val subFontPx = round(fontSizePx * romRatio)
                        val lineHeightMult = if (compactPronunciation) 1.18f else 1.35f
                        Text(
                            text = lineLayout.line.romanizedText,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = with(density) { subFontPx.toSp() },
                                lineHeight = with(density) { round(subFontPx * lineHeightMult).toSp() },
                                fontWeight = FontWeight.SemiBold,
                                textAlign = if (lineLayout.romanizedRightAligned) TextAlign.End else TextAlign.Start,
                            ),
                            color = baseColor.copy(alpha = romAlpha),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = subTopPadDp),
                        )
                    }
                }

                if (showTranslation && !lineLayout.line.translatedText.isNullOrBlank()) {
                    val subFontPx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO)
                    Text(
                        text = lineLayout.line.translatedText,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = with(density) { subFontPx.toSp() },
                            lineHeight = with(density) { round(subFontPx * 1.3f).toSp() },
                            fontWeight = FontWeight.SemiBold,
                            textAlign = if (lineLayout.translatedRightAligned) TextAlign.End else TextAlign.Start,
                        ),
                        color = baseColor.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = subTopPadDp),
                    )
                }
            }

            if (bgVisible && !lineLayout.line.bgOnTop) {
                YouLyBackgroundBlock(
                    lineLayout = lineLayout,
                    engine = engine,
                    maskCache = maskCache,
                    glowBlurPx = glowBlurPx,
                    bgExpanded = bgExpanded,
                    hasActiveBgAnim = hasActiveBgAnim,
                    frameTickState = frameTickState,
                    fontSizePx = fontSizePx,
                    fontFamily = fontFamily,
                    baseColor = baseColor,
                    isActive = isActive,
                    isCatchingUp = isCatchingUp,
                    isWordByWord = isWordByWord,
                    showTranslation = showTranslation,
                    showTransliteration = showTransliteration,
                )
            }
        }
    }
}

@Composable
private fun YouLyBackgroundBlock(
    lineLayout: MeasuredLineLayout,
    engine: YouLyEngine,
    maskCache: YouLyMaskCache,
    glowBlurPx: Float,
    bgExpanded: Boolean,
    hasActiveBgAnim: Boolean,
    frameTickState: State<Int>,
    fontSizePx: Float,
    fontFamily: FontFamily?,
    baseColor: Color,
    isActive: Boolean,
    isCatchingUp: Boolean,
    isWordByWord: Boolean,
    showTranslation: Boolean,
    showTransliteration: Boolean,
) {
    val density = LocalDensity.current
    val lineIdx = lineLayout.line.index
    val bgFontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO)
    val bgSubFontSizePx = max(10f, round(fontSizePx * 0.6f * 0.6f))
    val bgWrapPadDp = if (lineLayout.bgWrapPadPx > 0f) {
        with(density) { lineLayout.bgWrapPadPx.toDp() }
    } else {
        YOULY_BG_MARGIN_TOP_DP
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val layoutH = if (bgExpanded) placeable.height else 0
                layout(placeable.width, layoutH) {
                    placeable.placeRelative(0, 0)
                }
            }
            .graphicsLayer {
                if (hasActiveBgAnim) {
                    frameTickState.value
                }
                val eval = engine.lineState(lineIdx)
                val bgProg = (eval?.bgProgress ?: if (bgExpanded) 1.0 else 0.0).toFloat()
                val bgOp = (eval?.bgOpacity ?: if (bgExpanded) 0.6 else 0.0).toFloat().coerceIn(0f, 1f)
                alpha = bgOp
                compositingStrategy = CompositingStrategy.ModulateAlpha
                translationY = (1.0f - bgProg) * ((if (lineLayout.line.bgOnTop) 1f else -1f) * fontSizePx * 0.5f)
                val sc = 0.95f + 0.05f * bgProg
                scaleX = sc
                scaleY = sc
                transformOrigin = TransformOrigin(if (lineLayout.originIsRight) 1f else 0f, 0.5f)
            }
            .padding(
                top = if (lineLayout.line.bgOnTop) 0.dp else bgWrapPadDp,
                bottom = if (lineLayout.line.bgOnTop) bgWrapPadDp else 0.dp,
            ),
    ) {
        val bgHasInlineRuby = showTransliteration && lineLayout.bgRubyTrack.boxes.isNotEmpty()
        if (lineLayout.bgTrack.boxes.isNotEmpty()) {
            if (bgHasInlineRuby) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    YouLyWordFlowTrack(
                        lineIndex = lineIdx,
                        trackLayout = lineLayout.bgTrack,
                        engine = engine,
                        maskCache = maskCache,
                        glowBlurPx = glowBlurPx,
                        isJoiningScript = lineLayout.bgTrack.isJoiningScript,
                        frameTickState = frameTickState,
                        fontSizePx = bgFontSizePx,
                        isBackground = true,
                        isRtl = lineLayout.bgTrack.isRtl,
                        isActive = isActive,
                        isCatchingUp = isCatchingUp,
                        isWordByWord = isWordByWord,
                        lightweight = false,
                        baseColor = baseColor,
                    )
                    YouLyWordFlowTrack(
                        lineIndex = lineIdx,
                        trackLayout = lineLayout.bgRubyTrack,
                        engine = engine,
                        maskCache = maskCache,
                        glowBlurPx = glowBlurPx,
                        isJoiningScript = lineLayout.bgRubyTrack.isJoiningScript,
                        frameTickState = frameTickState,
                        fontSizePx = bgSubFontSizePx,
                        isBackground = true,
                        isRtl = lineLayout.bgRubyTrack.isRtl,
                        isActive = isActive,
                        isCatchingUp = isCatchingUp,
                        isWordByWord = isWordByWord,
                        lightweight = false,
                        baseColor = baseColor.copy(alpha = 0.8f),
                    )
                }
            } else {
                YouLyWordFlowTrack(
                    lineIndex = lineIdx,
                    trackLayout = lineLayout.bgTrack,
                    engine = engine,
                    maskCache = maskCache,
                    glowBlurPx = glowBlurPx,
                    isJoiningScript = lineLayout.bgTrack.isJoiningScript,
                    frameTickState = frameTickState,
                    fontSizePx = bgFontSizePx,
                    isBackground = true,
                    isRtl = lineLayout.bgTrack.isRtl,
                    isActive = isActive,
                    isCatchingUp = isCatchingUp,
                    isWordByWord = isWordByWord,
                    lightweight = false,
                    baseColor = baseColor,
                )
            }
        }
        if (showTransliteration && !bgHasInlineRuby) {
            if (lineLayout.bgTranslitTrack.boxes.isNotEmpty()) {
                YouLyWordFlowTrack(
                    lineIndex = lineIdx,
                    trackLayout = lineLayout.bgTranslitTrack,
                    engine = engine,
                    maskCache = maskCache,
                    glowBlurPx = glowBlurPx,
                    isJoiningScript = lineLayout.bgTranslitTrack.isJoiningScript,
                    frameTickState = frameTickState,
                    fontSizePx = bgSubFontSizePx,
                    isBackground = true,
                    isRtl = lineLayout.bgTranslitTrack.isRtl,
                    isActive = isActive,
                    isCatchingUp = isCatchingUp,
                    isWordByWord = isWordByWord,
                    lightweight = false,
                    baseColor = baseColor.copy(alpha = 0.8f),
                )
            } else if (!lineLayout.line.bgRomanizedText.isNullOrBlank()) {
                Text(
                    text = lineLayout.line.bgRomanizedText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = with(density) { bgSubFontSizePx.toSp() },
                        lineHeight = with(density) { round(bgSubFontSizePx * 1.3f).toSp() },
                        fontWeight = FontWeight.SemiBold,
                        textAlign = if (lineLayout.bgRomanizedRightAligned) TextAlign.End else TextAlign.Start,
                    ),
                    color = baseColor.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (showTranslation && !lineLayout.line.bgTranslatedText.isNullOrBlank()) {
            Text(
                text = lineLayout.line.bgTranslatedText,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = with(density) { round(fontSizePx * 0.52f).toSp() },
                    lineHeight = with(density) { round(fontSizePx * 0.52f * 1.3f).toSp() },
                    fontWeight = FontWeight.SemiBold,
                    textAlign = if (lineLayout.bgTranslatedRightAligned) TextAlign.End else TextAlign.Start,
                ),
                color = baseColor.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun YouLyWordFlowTrack(
    lineIndex: Int,
    trackLayout: MeasuredTrackLayout,
    engine: YouLyEngine,
    maskCache: YouLyMaskCache,
    glowBlurPx: Float,
    isJoiningScript: Boolean,
    frameTickState: State<Int>,
    fontSizePx: Float,
    isBackground: Boolean,
    isRtl: Boolean,
    isActive: Boolean,
    isCatchingUp: Boolean,
    isWordByWord: Boolean,
    lightweight: Boolean,
    baseColor: Color,
) {
    val density = LocalDensity.current
    val solidCache = remember { SolidColorCache() }
    val alphaCache = remember { ColorAlphaCache() }

    val activeOrCatching = isActive || isCatchingUp
    // Offscreen prevents joining-script double-compositing and lets BlendMode.Lighten glow composite cleanly.
    val useOffscreen = isJoiningScript ||
        (trackLayout.hasGrowable && activeOrCatching && !lightweight && !isBackground)
    // Expand offscreen surface so word lift, scale, glow halos, and diacritics don't clip.
    val bleedPx = if (useOffscreen) round(fontSizePx * 0.65f).toInt().coerceAtLeast(24) else 0
    val bleedF = bleedPx.toFloat()

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { trackLayout.totalHeightPx.toDp() })
            .layout { measurable, constraints ->
                if (bleedPx <= 0 || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                } else {
                    val layoutW = constraints.maxWidth
                    val layoutH = constraints.maxHeight
                    val pad = bleedPx * 2
                    val expandedConstraints = Constraints.fixed(
                        width = (layoutW + pad).coerceAtLeast(0),
                        height = (layoutH + pad).coerceAtLeast(0),
                    )
                    val placeable = measurable.measure(expandedConstraints)
                    layout(layoutW, layoutH) {
                        placeable.place(-bleedPx, -bleedPx)
                    }
                }
            }
            .graphicsLayer {
                compositingStrategy = if (useOffscreen) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            },
    ) {
        if (activeOrCatching) {
            frameTickState.value
        }

        withTransform({
            if (bleedPx > 0) translate(left = bleedF, top = bleedF)
        }) {
            // Keep per-frame draw helpers small to avoid Android 12 ARM32 ART JIT VFP register spills.
            if (trackLayout.hasGrowable && activeOrCatching && isWordByWord && !lightweight && !isBackground) {
                drawYouLyGrowGlowPass(
                    lineIndex = lineIndex,
                    trackLayout = trackLayout,
                    engine = engine,
                    maskCache = maskCache,
                    fontSizePx = fontSizePx,
                )
            }

            for (box in trackLayout.boxes) {
                if (box.displayText.isEmpty()) continue
                val isGrow = !lightweight && !isBackground && box.syllable.isGrowable && box.graphemes.isNotEmpty()
                val eval = if (activeOrCatching && isWordByWord) {
                    engine.wordState(lineIndex, box.arrayIndex, box.track)
                } else {
                    null
                }
                if (isGrow) {
                    drawYouLyGrowWord(
                        box = box,
                        eval = eval,
                        maskCache = maskCache,
                        solidCache = solidCache,
                        alphaCache = alphaCache,
                        fontSizePx = fontSizePx,
                        isRtl = isRtl,
                        activeOrCatching = activeOrCatching,
                        isWordByWord = isWordByWord,
                        baseColor = baseColor,
                    )
                } else {
                    drawYouLyStaticWord(
                        box = box,
                        eval = eval,
                        maskCache = maskCache,
                        solidCache = solidCache,
                        alphaCache = alphaCache,
                        fontSizePx = fontSizePx,
                        isRtl = isRtl,
                        activeOrCatching = activeOrCatching,
                        isWordByWord = isWordByWord,
                        lightweight = lightweight,
                        baseColor = baseColor,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawYouLyGrowGlowPass(
    lineIndex: Int,
    trackLayout: MeasuredTrackLayout,
    engine: YouLyEngine,
    maskCache: YouLyMaskCache,
    fontSizePx: Float,
) {
    // BlendMode.Lighten glow pre-pass so halos don't paint over adjacent glyphs or double-stack.
    for (box in trackLayout.boxes) {
        if (box.displayText.isEmpty() || !box.syllable.isGrowable || box.graphemes.isEmpty()) continue
        val eval = engine.wordState(lineIndex, box.arrayIndex, box.track) ?: continue
        val emphList = eval.charEmphasis
        if (emphList.isEmpty()) continue
        for (g in box.graphemes) {
            if (g.nonSpaceIdx < 0) continue
            val ch = emphList.getOrNull(g.nonSpaceIdx) ?: continue
            val glowAlpha = (ch.glowOpacity / 0.5).toFloat().coerceIn(0f, 1f)
            if (glowAlpha <= 0.01f) continue
            val tx = (ch.txEm * fontSizePx).toFloat()
            val ty = (ch.tyEm * fontSizePx).toFloat()
            val sc = ch.scale.toFloat()
            // Peek only during Canvas draw; prewarming populates masks off the draw pass.
            val glowEntry = maskCache.peekGlow(g.textLayout) ?: continue
            withTransform({
                translate(left = box.rowX + box.mainOffsetX + g.localX + tx, top = box.rowY + ty)
                if (sc != 1f) {
                    scale(scaleX = sc, scaleY = sc, pivot = Offset(g.pivotX, g.pivotY))
                }
            }) {
                drawMaskTinted(
                    entry = glowEntry,
                    padPx = maskCache.padPx,
                    filter = maskCache.glowFilter,
                    alpha = glowAlpha * 0.5f,
                    blendMode = BlendMode.Lighten,
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawYouLyGrowWord(
    box: MeasuredSyllableBox,
    eval: YouLyWordEval?,
    maskCache: YouLyMaskCache,
    solidCache: SolidColorCache,
    alphaCache: ColorAlphaCache,
    fontSizePx: Float,
    isRtl: Boolean,
    activeOrCatching: Boolean,
    isWordByWord: Boolean,
    baseColor: Color,
) {
    val wordState = eval?.state ?: 0
    val wordDimAlpha = (eval?.dimAlpha ?: 0.35).toFloat().coerceIn(0f, 1f)
    val useSweep = activeOrCatching && isWordByWord && wordState == 1
    val maskX = eval?.maskPosX?.toFloat() ?: 0f
    val fadeW = (eval?.fadeWidth?.takeIf { it > 0.0 } ?: (0.88 * fontSizePx)).toFloat().coerceAtLeast(1f)
    val rtlSweep = eval?.rtl ?: isRtl
    val mainDrawX = box.rowX + box.mainOffsetX
    val wordAlpha = when {
        !activeOrCatching -> if (isWordByWord) 0.35f else 1f
        !isWordByWord || wordState == 2 -> 1f
        else -> wordDimAlpha
    }

    val emphList = eval?.charEmphasis
    val hasActiveCharTransform = activeOrCatching && emphList != null && emphList.any {
        it.scale != 1.0 || it.tyEm != 0.0 || it.txEm != 0.0
    }
    val wholeLayout = box.textLayout
    if (!hasActiveCharTransform && !useSweep && wholeLayout != null) {
        withTransform({
            translate(left = mainDrawX, top = box.rowY)
        }) {
            drawText(
                textLayoutResult = wholeLayout,
                brush = solidCache.get(alphaCache.get(baseColor, wordAlpha)),
                topLeft = Offset.Zero,
                shadow = LyricsClearShadow,
            )
        }
        return
    }

    for (g in box.graphemes) {
        val ch = if (activeOrCatching && g.nonSpaceIdx >= 0) emphList?.getOrNull(g.nonSpaceIdx) else null
        val tx = ((ch?.txEm ?: 0.0) * fontSizePx).toFloat()
        val ty = ((ch?.tyEm ?: 0.0) * fontSizePx).toFloat()
        val sc = (ch?.scale ?: 1.0).toFloat()
        val isAnimatingGlyph = activeOrCatching && (sc != 1f || ty != 0f || tx != 0f || useSweep)
        val cachedMask = if (isAnimatingGlyph) maskCache.peekGlyph(g.textLayout) else null
        val gx = mainDrawX + g.localX

        withTransform({
            translate(left = gx + tx, top = box.rowY + ty)
            if (sc != 1f) {
                scale(scaleX = sc, scaleY = sc, pivot = Offset(g.pivotX, g.pivotY))
            }
        }) {
            if (cachedMask != null) {
                if (useSweep) {
                    val dimColor = alphaCache.get(baseColor, wordDimAlpha)
                    val relOffset = g.localX
                    if (!rtlSweep) {
                        val rightX = maskX - relOffset
                        drawMaskGradient(cachedMask, maskCache.padPx, rightX - fadeW, rightX, baseColor, dimColor)
                    } else {
                        val leftX = box.widthPx - maskX - relOffset
                        drawMaskGradient(cachedMask, maskCache.padPx, leftX, leftX + fadeW, dimColor, baseColor)
                    }
                } else {
                    drawMaskTinted(cachedMask, maskCache.padPx, maskCache.tintCache.get(baseColor), alpha = wordAlpha)
                }
            } else {
                val brush = if (useSweep) {
                    val dimColor = alphaCache.get(baseColor, wordDimAlpha)
                    val relOffset = g.localX
                    if (!rtlSweep) {
                        val rightX = maskX - relOffset
                        SweepGradientBrush(rightX - fadeW, rightX, baseColor, dimColor)
                    } else {
                        val leftX = box.widthPx - maskX - relOffset
                        SweepGradientBrush(leftX, leftX + fadeW, dimColor, baseColor)
                    }
                } else {
                    solidCache.get(alphaCache.get(baseColor, wordAlpha))
                }
                drawText(
                    textLayoutResult = g.textLayout,
                    brush = brush,
                    topLeft = Offset.Zero,
                    shadow = LyricsClearShadow,
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawYouLyStaticWord(
    box: MeasuredSyllableBox,
    eval: YouLyWordEval?,
    maskCache: YouLyMaskCache,
    solidCache: SolidColorCache,
    alphaCache: ColorAlphaCache,
    fontSizePx: Float,
    isRtl: Boolean,
    activeOrCatching: Boolean,
    isWordByWord: Boolean,
    lightweight: Boolean,
    baseColor: Color,
) {
    val layout = box.textLayout ?: return
    val liftPx = if (!lightweight && eval != null) (eval.liftEm * fontSizePx).toFloat() else 0f
    val wordState = eval?.state ?: 0
    val wordDimAlpha = (eval?.dimAlpha ?: 0.35).toFloat().coerceIn(0f, 1f)
    val useSweep = activeOrCatching && isWordByWord && wordState == 1
    val maskX = eval?.maskPosX?.toFloat() ?: 0f
    val fadeW = (eval?.fadeWidth?.takeIf { it > 0.0 } ?: (0.88 * fontSizePx)).toFloat().coerceAtLeast(1f)
    val rtlSweep = eval?.rtl ?: isRtl
    val mainDrawX = box.rowX + box.mainOffsetX
    val wordAlpha = when {
        !activeOrCatching -> if (isWordByWord) 0.35f else 1f
        !isWordByWord || wordState == 2 -> 1f
        else -> wordDimAlpha
    }
    val isElevating = activeOrCatching && liftPx != 0f
    val cachedMask = if (activeOrCatching && (isElevating || useSweep)) maskCache.peekGlyph(layout) else null

    withTransform({
        translate(left = mainDrawX, top = box.rowY + liftPx)
    }) {
        if (cachedMask != null) {
            if (useSweep) {
                val dimColor = alphaCache.get(baseColor, wordDimAlpha)
                if (!rtlSweep) {
                    drawMaskGradient(cachedMask, maskCache.padPx, maskX - fadeW, maskX, baseColor, dimColor)
                } else {
                    val leftX = box.widthPx - maskX
                    drawMaskGradient(cachedMask, maskCache.padPx, leftX, leftX + fadeW, dimColor, baseColor)
                }
            } else {
                drawMaskTinted(cachedMask, maskCache.padPx, maskCache.tintCache.get(baseColor), alpha = wordAlpha)
            }
        } else {
            val wordBrush: Brush = if (useSweep) {
                val dimColor = alphaCache.get(baseColor, wordDimAlpha)
                if (!rtlSweep) {
                    SweepGradientBrush(maskX - fadeW, maskX, baseColor, dimColor)
                } else {
                    val leftX = box.widthPx - maskX
                    SweepGradientBrush(leftX, leftX + fadeW, dimColor, baseColor)
                }
            } else {
                solidCache.get(alphaCache.get(baseColor, wordAlpha))
            }
            drawText(
                textLayoutResult = layout,
                brush = wordBrush,
                topLeft = Offset.Zero,
                shadow = LyricsClearShadow,
            )
        }
    }
}
