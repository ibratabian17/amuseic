package com.amuseic.app.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.RepeatMode
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.screens.formatDurationMs
import com.amuseic.app.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsQueuePanel(
    currentTrackId: String,
    currentTrackAlbum: String,
    queueContextTitle: String,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    autoplayEnabled: Boolean,
    queue: List<TrackUi>,
    history: List<TrackUi>,
    controlsAlphaProvider: () -> Float,
    overlayControlsHeightPx: Float,
    overlayControlsHeightDp: androidx.compose.ui.unit.Dp,
    queueGradientHeightPx: Float,
    overlayControlsVisible: Boolean,
    destructiveColor: Color,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onPlayHistoryTrack: (TrackUi) -> Unit,
    onClearHistory: () -> Unit = {},
    onListDraggingChange: (Boolean) -> Unit,
    onOverlayScrollDelta: (Float) -> Unit,
    onHideOverlayControls: () -> Unit,
    onShowOverlayControls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val queueListState = rememberLazyListState()
    val queueDragged by queueListState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(queueDragged) {
        onListDraggingChange(queueDragged)
    }

    val queueNestedScroll = remember(overlayControlsVisible) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                    onOverlayScrollDelta(-available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    available.y < -12f &&
                    overlayControlsVisible
                ) {
                    onHideOverlayControls()
                }
                return Offset.Zero
            }
        }
    }

    val continueEntries = remember(queue) {
        queue.mapIndexedNotNull { idx, item -> if (!item.isAutoplay) idx to item else null }
    }
    val autoplayEntries = remember(queue) {
        queue.mapIndexedNotNull { idx, item -> if (item.isAutoplay) idx to item else null }
    }
    val showAutoplaySection = autoplayEnabled || autoplayEntries.isNotEmpty()
    val showContinueSection = continueEntries.isNotEmpty() || !showAutoplaySection

    val historyCount = if (history.isNotEmpty()) 1 + history.size else 0
    val continueHeaderIndex = historyCount

    LaunchedEffect(history.size) {
        if (history.isNotEmpty()) {
            queueListState.scrollToItem(continueHeaderIndex)
        }
    }

    var draggedQueueIndex by remember { mutableIntStateOf(-1) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    var dropTargetQueueIndex by remember { mutableIntStateOf(-1) }
    var swipedQueueIndex by remember { mutableIntStateOf(-1) }
    var swipeOffsetX by remember { mutableFloatStateOf(0f) }
    val queueRowHeightPx = with(density) { 60.dp.toPx() }
    val swipeDismissPx = with(density) { 96.dp.toPx() }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val queueToggleColors = ToggleButtonDefaults.colors(
                containerColor = FsSubtleBg,
                contentColor = FsFgPrimary,
                checkedContainerColor = FsActivePillBg,
                checkedContentColor = FsActivePillFg,
            )
            ToggleButton(
                checked = shuffleEnabled,
                onCheckedChange = { onToggleShuffle() },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                colors = queueToggleColors,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
            ) {
                Icon(
                    imageVector = AmuseicIcons.Shuffle,
                    contentDescription = amuseicString(R.string.ase_web_music_shuffle),
                    modifier = Modifier.size(20.dp),
                )
            }
            ToggleButton(
                checked = repeatMode != RepeatMode.Off,
                onCheckedChange = { onCycleRepeat() },
                shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                colors = queueToggleColors,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
            ) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.One) {
                        AmuseicIcons.RepeatOne
                    } else {
                        AmuseicIcons.Repeat
                    },
                    contentDescription = "Repeat",
                    modifier = Modifier.size(20.dp),
                )
            }
            ToggleButton(
                checked = autoplayEnabled,
                onCheckedChange = { onToggleAutoplay() },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                colors = queueToggleColors,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
            ) {
                Icon(
                    imageVector = AmuseicIcons.Autoplay,
                    contentDescription = "Autoplay",
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .appleMusicQueueMask(
                    controlsAlphaProvider = controlsAlphaProvider,
                    controlsHeightPx = overlayControlsHeightPx,
                    queueGradientHeightPx = queueGradientHeightPx,
                ),
        ) {
            LazyColumn(
                state = queueListState,
                userScrollEnabled = draggedQueueIndex < 0,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(queueNestedScroll),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = overlayControlsHeightDp + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (history.isNotEmpty()) {
                    item(key = "queue_history_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                        Text(
                            text = amuseicString(R.string.amuseic_upnext_history),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = FsFgPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                        TextButton(onClick = onClearHistory, shapes = ButtonDefaults.shapes()) {
                            Text("Clear", color = Color.White.copy(alpha = 0.78f))
                        }
                        }
                    }
                    itemsIndexed(
                        items = history,
                        key = { idx, item -> "hist_${idx}_${item.id}" },
                        contentType = { _, _ -> "history_track" },
                    ) { _, item ->
                        FsQueueTrackRow(
                            item = item,
                            isCurrent = false,
                            titleColor = FsFgPrimary.copy(alpha = 0.85f),
                            onClick = { onPlayHistoryTrack(item) },
                        )
                    }
                }

                if (showContinueSection) {
                    item(key = "queue_continue_header") {
                        val ctxTitle = queueContextTitle.trim()
                        val curAlbum = currentTrackAlbum.trim()
                        val continueSub = when {
                            ctxTitle.isNotEmpty() ->
                                amuseicString(R.string.amuseic_upnext_fromalbum)
                                    .replace("@@name@@", ctxTitle)
                            curAlbum.isNotEmpty() &&
                                (continueEntries.isEmpty() || continueEntries.all { it.second.album.trim() == curAlbum }) ->
                                amuseicString(R.string.amuseic_upnext_fromalbum)
                                    .replace("@@name@@", curAlbum)
                            else -> ""
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 4.dp,
                                    end = 4.dp,
                                    top = if (history.isNotEmpty()) 14.dp else 4.dp,
                                    bottom = 6.dp,
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = amuseicString(R.string.amuseic_upnext_continueplaying),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = FsFgPrimary,
                                )
                                if (continueSub.isNotEmpty()) {
                                    Text(
                                        text = continueSub,
                                        fontSize = 13.sp,
                                        color = FsFgMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (continueEntries.size > 1) {
                                Text(
                                    text = amuseicString(R.string.ase_web_music_upnext_clear),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FsFgPrimary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onClearQueue)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    if (continueEntries.isEmpty()) {
                        item(key = "queue_empty_msg") {
                            Text(
                                text = amuseicString(R.string.ase_web_music_upnext_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = FsFgMuted,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = continueEntries,
                    key = { _, (qIdx, item) -> "q_${qIdx}_${item.id}" },
                    contentType = { _, _ -> "queue_track" },
                ) { _, (index, item) ->
                    val current = item.id == currentTrackId
                    val isDragged = draggedQueueIndex == index
                    val isSwiping = swipedQueueIndex == index && swipeOffsetX < -1f
                    val isDropTarget = draggedQueueIndex >= 0 &&
                        dropTargetQueueIndex == index &&
                        draggedQueueIndex != index

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragged) 2f else 0f),
                    ) {
                        if (isDropTarget && dropTargetQueueIndex < draggedQueueIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .padding(horizontal = 4.dp)
                                    .background(FsFgPrimary, CircleShape),
                            )
                        }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (isSwiping) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(destructiveColor.copy(alpha = 0.85f))
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Icon(
                                        imageVector = AmuseicIcons.Delete,
                                        contentDescription = "Remove",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            FsQueueTrackRow(
                                item = item,
                                isCurrent = current,
                                isDragged = isDragged,
                                titleColor = Color.White,
                                onClick = { onPlayQueueIndex(index) },
                                modifier = Modifier
                                    .graphicsLayer {
                                        if (isDragged) {
                                            translationY = dragDeltaY
                                            scaleX = 1.02f
                                            scaleY = 1.02f
                                        } else if (isSwiping) {
                                            translationX = swipeOffsetX
                                        }
                                    }
                                    .then(
                                        if (!current) {
                                            Modifier
                                                .pointerInput(index, queue.size) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = {
                                                            draggedQueueIndex = index
                                                            dragDeltaY = 0f
                                                            dropTargetQueueIndex = index
                                                        },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragDeltaY += dragAmount.y
                                                            val offsetRows = (dragDeltaY / queueRowHeightPx).roundToInt()
                                                            dropTargetQueueIndex = (index + offsetRows).coerceIn(0, queue.lastIndex)
                                                        },
                                                        onDragEnd = {
                                                            val from = draggedQueueIndex
                                                            val to = dropTargetQueueIndex
                                                            draggedQueueIndex = -1
                                                            dragDeltaY = 0f
                                                            dropTargetQueueIndex = -1
                                                            if (from in queue.indices && to in queue.indices && from != to) {
                                                                val slot = if (to > from) to + 1 else to
                                                                onMoveQueueItem(from, slot)
                                                            }
                                                        },
                                                        onDragCancel = {
                                                            draggedQueueIndex = -1
                                                            dragDeltaY = 0f
                                                            dropTargetQueueIndex = -1
                                                        },
                                                    )
                                                }
                                                .pointerInput(index) {
                                                    detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        swipedQueueIndex = index
                                                        swipeOffsetX = 0f
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        if (dragAmount < 0f || swipeOffsetX < 0f) {
                                                            change.consume()
                                                            swipeOffsetX = (swipeOffsetX + dragAmount).coerceAtMost(0f)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        if (swipeOffsetX <= -swipeDismissPx) {
                                                            onRemoveQueueItem(index)
                                                        }
                                                        swipedQueueIndex = -1
                                                        swipeOffsetX = 0f
                                                    },
                                                    onDragCancel = {
                                                        swipedQueueIndex = -1
                                                        swipeOffsetX = 0f
                                                    },
                                                )
                                                }
                                        } else {
                                            Modifier
                                        },
                                    ),
                                trailingHandle = if (!current) {
                                    {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .pointerInput(index, queue.size) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        draggedQueueIndex = index
                                                        dragDeltaY = 0f
                                                        dropTargetQueueIndex = index
                                                        drag(down.id) { change ->
                                                            change.consume()
                                                            dragDeltaY += change.position.y - change.previousPosition.y
                                                            val offsetRows = (dragDeltaY / queueRowHeightPx).roundToInt()
                                                            dropTargetQueueIndex = (index + offsetRows).coerceIn(0, queue.lastIndex)
                                                        }
                                                        val from = draggedQueueIndex
                                                        val to = dropTargetQueueIndex
                                                        draggedQueueIndex = -1
                                                        dragDeltaY = 0f
                                                        dropTargetQueueIndex = -1
                                                        if (from in queue.indices && to in queue.indices && from != to) {
                                                            val slot = if (to > from) to + 1 else to
                                                            onMoveQueueItem(from, slot)
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = AmuseicIcons.DragHandle,
                                                contentDescription = "Reorder",
                                                tint = FsFgMuted,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        if (isDropTarget && dropTargetQueueIndex > draggedQueueIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .padding(horizontal = 4.dp)
                                    .background(FsFgPrimary, CircleShape),
                            )
                        }
                    }
                }

                if (showAutoplaySection) {
                    item(key = "queue_autoplay_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = amuseicString(R.string.ase_web_music_upnext_autoplay_heading),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = FsFgPrimary,
                            )
                            Text(
                                text = amuseicString(R.string.ase_web_music_upnext_autoplay_description),
                                fontSize = 13.sp,
                                color = FsFgMuted,
                            )
                        }
                    }
                    itemsIndexed(
                        items = autoplayEntries,
                        key = { _, (qIdx, item) -> "auto_${qIdx}_${item.id}" },
                        contentType = { _, _ -> "autoplay_track" },
                    ) { _, (index, item) ->
                        FsQueueTrackRow(
                            item = item,
                            isCurrent = false,
                            titleColor = Color.White,
                            onClick = { onPlayQueueIndex(index) },
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    item(key = "queue_tail_spacer") {
                        Spacer(modifier = Modifier.height(220.dp))
                    }
                }
            }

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
                                    onShowOverlayControls()
                                }
                            }
                        },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FsQueueTrackRow(
    item: TrackUi,
    isCurrent: Boolean,
    titleColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDragged: Boolean = false,
    trailingHandle: (@Composable () -> Unit)? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val targetRowBg = when {
        isDragged -> Color(0x40FFFFFF)
        isCurrent -> FsSubtleBg
        else -> Color.Transparent
    }
    var hasEverBeenHighlighted by remember(item.id) { mutableStateOf(isCurrent || isDragged) }
    if ((isCurrent || isDragged) && !hasEverBeenHighlighted) hasEverBeenHighlighted = true
    val rowBg = if (hasEverBeenHighlighted && !reducedMotion) {
        animateColorAsState(
            targetValue = targetRowBg,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "queueRowBg",
        ).value
    } else {
        targetRowBg
    }
    val subtitleText = when {
        item.artist.isNotBlank() && item.album.isNotBlank() -> "${item.artist} — ${item.album}"
        item.artist.isNotBlank() -> item.artist
        else -> item.album
    }
    val thumbUrl = remember(item.artworkUrl) { resizedArtworkUrl(item.artworkUrl, 192) }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = rowBg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = 4.dp, end = if (trailingHandle != null) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2B2B30)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 15.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitleText.isNotBlank()) {
                    Text(
                        text = subtitleText,
                        color = FsFgMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.durationMs > 0L) {
                Text(
                    text = formatDurationMs(item.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = FsFgMuted,
                )
            }
            if (trailingHandle != null) {
                trailingHandle()
            }
        }
    }
}
