package com.amuseic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import com.amuseic.app.ui.theme.LocalReducedMotion
import com.amuseic.app.ui.theme.tvFocusHighlight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

fun expressiveSegmentedShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 20.dp,
    innerRadius: Dp = 4.dp,
): RoundedCornerShape {
    if (count <= 1) return RoundedCornerShape(outerRadius)
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = outerRadius,
            topEnd = outerRadius,
            bottomStart = innerRadius,
            bottomEnd = innerRadius,
        )
        count - 1 -> RoundedCornerShape(
            topStart = innerRadius,
            topEnd = innerRadius,
            bottomStart = outerRadius,
            bottomEnd = outerRadius,
        )
        else -> RoundedCornerShape(innerRadius)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegmentedCard(
    index: Int,
    count: Int,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    outerRadius: Dp = 20.dp,
    innerRadius: Dp = 4.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val animatedBg by animateColorAsState(
        targetValue = containerColor,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "segCardBg",
    )
    val baseTopCorner = if (count <= 1 || index == 0) outerRadius else innerRadius
    val baseBottomCorner = if (count <= 1 || index == count - 1) outerRadius else innerRadius
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val topCorner by animateDpAsState(
            targetValue = if (pressed && !reducedMotion) outerRadius else baseTopCorner,
            animationSpec = if (reducedMotion) snap() else motionScheme.fastSpatialSpec(),
            label = "segCardTopCorner",
        )
        val bottomCorner by animateDpAsState(
            targetValue = if (pressed && !reducedMotion) outerRadius else baseBottomCorner,
            animationSpec = if (reducedMotion) snap() else motionScheme.fastSpatialSpec(),
            label = "segCardBottomCorner",
        )
        val cardShape = RoundedCornerShape(
            topStart = topCorner,
            topEnd = topCorner,
            bottomStart = bottomCorner,
            bottomEnd = bottomCorner,
        )
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = cardShape,
            color = animatedBg,
            modifier = modifier
                .fillMaxWidth()
                .tvFocusHighlight(cardShape, focusedScale = 1.015f),
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(
                topStart = baseTopCorner,
                topEnd = baseTopCorner,
                bottomStart = baseBottomCorner,
                bottomEnd = baseBottomCorner,
            ),
            color = animatedBg,
            modifier = modifier.fillMaxWidth(),
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ExpressiveConnectedButtonGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    unselectedColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    selectedColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    height: Dp = 40.dp,
) {
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val checkSizeSpec = if (reducedMotion) {
        snap<IntSize>()
    } else {
        spring(dampingRatio = 0.9f, stiffness = 700f)
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            val shapes = when {
                options.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = isSelected,
                onCheckedChange = { onSelect(value) },
                shapes = shapes,
                colors = ToggleButtonDefaults.colors(
                    containerColor = unselectedColor,
                    contentColor = unselectedContentColor,
                    checkedContainerColor = selectedColor,
                    checkedContentColor = selectedContentColor,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .semantics { role = Role.RadioButton },
            ) {
                AnimatedVisibility(
                    visible = isSelected,
                    enter = if (reducedMotion) {
                        EnterTransition.None
                    } else {
                        fadeIn(motionScheme.fastEffectsSpec()) +
                            expandHorizontally(
                                animationSpec = checkSizeSpec,
                                expandFrom = Alignment.Start,
                            )
                    },
                    exit = if (reducedMotion) {
                        ExitTransition.None
                    } else {
                        fadeOut(motionScheme.fastEffectsSpec()) +
                            shrinkHorizontally(
                                animationSpec = checkSizeSpec,
                                shrinkTowards = Alignment.Start,
                            )
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = AmuseicIcons.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(ToggleButtonDefaults.IconSpacing))
                    }
                }
                Text(
                    text = label,
                    style = if (isSelected) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveMorphIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    activeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    activeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val bg by animateColorAsState(
        targetValue = if (active) activeContainerColor else containerColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "morphIconVecBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) activeContentColor else contentColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "morphIconVecFg",
    )

    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = bg,
            contentColor = fg,
        ),
        modifier = modifier.size(size),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveActionPill(
    label: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    height: Dp = 52.dp,
    enabled: Boolean = true,
) {
    val reducedMotion = LocalReducedMotion.current
    val motionScheme = MaterialTheme.motionScheme
    val animatedBg by animateColorAsState(
        targetValue = containerColor,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "actionPillBg",
    )
    val animatedFg by animateColorAsState(
        targetValue = contentColor,
        animationSpec = if (reducedMotion) snap() else motionScheme.defaultEffectsSpec(),
        label = "actionPillFg",
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.buttonColors(
            containerColor = animatedBg,
            contentColor = animatedFg,
            disabledContainerColor = animatedBg.copy(alpha = 0.45f),
            disabledContentColor = animatedFg.copy(alpha = 0.65f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
        modifier = modifier.height(height),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = AmuseicIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    contained: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    if (contained) {
        ContainedLoadingIndicator(
            modifier = modifier,
            containerColor = containerColor,
            indicatorColor = color,
        )
    } else {
        LoadingIndicator(
            modifier = modifier,
            color = color,
        )
    }
}

@Composable
fun ExpressiveWavySeekBar(
    progress: Float,
    isPlaying: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.24f),
    modifier: Modifier = Modifier,
) {
    ExpressiveWavySeekBar(
        progressProvider = { progress },
        isPlaying = isPlaying,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        activeColor = activeColor,
        inactiveColor = inactiveColor,
        modifier = modifier,
    )
}

@Composable
fun ExpressiveWavySeekBar(
    progressProvider: () -> Float,
    isPlaying: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.24f),
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progressProvider().coerceIn(0f, 1f)) }
    val reducedMotion = LocalReducedMotion.current
    val wavePath = remember { Path() }

    val waveAmplitudeState = animateFloatAsState(
        targetValue = if (isPlaying && !isDragging && !reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessLow,
            )
        },
        label = "wavyAmp",
    )
    val thumbHeightScaleState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.28f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            )
        },
        label = "wavyThumbScale",
    )

    val phaseState = if (reducedMotion || !isPlaying || isDragging) {
        null
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "wavyPhase")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavyPhaseVal",
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Playback position"
                val currentFraction = if (isDragging) dragFraction else progressProvider().coerceIn(0f, 1f)
                progressBarRangeInfo = ProgressBarRangeInfo(currentFraction, 0f..1f)
                setProgress { targetValue ->
                    val clamped = targetValue.coerceIn(0f, 1f)
                    onValueChange(clamped)
                    onValueChangeFinished()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onValueChange(frac)
                    onValueChangeFinished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onValueChange(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onValueChange(dragFraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished()
                    },
                    onDragCancel = {
                        isDragging = false
                        onValueChangeFinished()
                    },
                )
            },
    ) {
        val displayFraction = if (isDragging) dragFraction else progressProvider().coerceIn(0f, 1f)
        val waveAmplitude = waveAmplitudeState.value
        val thumbHeightScale = thumbHeightScaleState.value
        val phase = phaseState?.value ?: 0f

        val w = size.width
        val cy = size.height / 2f
        val thumbW = 4.5.dp.toPx()
        val thumbH = 18.dp.toPx() * thumbHeightScale
        val trackStroke = 3.5.dp.toPx()
        val pad = thumbW
        val usableW = (w - pad * 2f).coerceAtLeast(1f)
        val thumbX = pad + usableW * displayFraction
        val gap = 6.dp.toPx()

        val inactiveStart = (thumbX + gap).coerceAtMost(w - pad)
        if (inactiveStart < w - pad) {
            drawLine(
                color = inactiveColor,
                start = Offset(inactiveStart, cy),
                end = Offset(w - pad, cy),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round,
            )
        }

        val activeEnd = (thumbX - gap).coerceAtLeast(pad)
        if (activeEnd > pad) {
            val maxAmpPx = 3.2.dp.toPx() * waveAmplitude
            val wavelengthPx = 22.dp.toPx()
            wavePath.reset()
            val stepPx = 2.dp.toPx()
            var x = pad
            var first = true
            while (x <= activeEnd) {
                val distFromEnd = (activeEnd - x).coerceAtLeast(0f)
                val edgeFade = (distFromEnd / 12.dp.toPx()).coerceIn(0f, 1f)
                val angle = ((x - pad) / wavelengthPx) * (2.0 * PI).toFloat() - phase
                val y = cy + sin(angle) * maxAmpPx * edgeFade
                if (first) {
                    wavePath.moveTo(x, y)
                    first = false
                } else {
                    wavePath.lineTo(x, y)
                }
                x += stepPx
            }
            wavePath.lineTo(activeEnd, cy)
            drawPath(
                path = wavePath,
                color = activeColor,
                style = Stroke(width = trackStroke, cap = StrokeCap.Round),
            )
        }

        drawRoundRect(
            color = activeColor,
            topLeft = Offset(thumbX - thumbW / 2f, cy - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
        )
    }
}
