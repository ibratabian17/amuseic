package com.amuseic.app.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Distinguishes Android TV (D-pad / 10-foot UI) from phone/tablet touch layouts
 * so single-function adaptive screens and hosts can share routing, state, and logic.
 */
val LocalIsTv = staticCompositionLocalOf { false }

/**
 * Adaptive TV D-pad focus highlight that preserves the exact mobile shape and item layout
 * without adding extra TV-only chrome. On mobile, returns [this] untouched.
 */
@Composable
fun Modifier.tvFocusHighlight(
    shape: Shape,
    focusedScale: Float = 1.04f,
): Modifier {
    if (!LocalIsTv.current) return this
    val colors = LocalAmuseicColors.current
    val reducedMotion = LocalReducedMotion.current
    val ringColor = if (colors.isDark) Color.White else MaterialTheme.colorScheme.primary
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvFocusScale",
    )
    return this
        .zIndex(if (isFocused) 1f else 0f)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
        .then(if (isFocused) Modifier.border(2.5.dp, ringColor, shape) else Modifier)
        .clip(shape)
}

@Composable
fun adaptiveGridColumns(mobileColumns: Int = 2, tvColumns: Int = 5): Int =
    if (LocalIsTv.current) tvColumns else mobileColumns

@Composable
fun adaptiveTopPadding(mobile: Dp, tv: Dp = 20.dp): Dp =
    if (LocalIsTv.current) tv else mobile

@Composable
fun adaptiveBottomPadding(mobile: Dp, tv: Dp = 36.dp): Dp =
    if (LocalIsTv.current) tv else mobile
