package com.amuseic.app.ui.motion

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize

object AmuseicMotion {
    val NavColorSpec: TweenSpec<Color> = tween(durationMillis = 280, easing = FastOutSlowInEasing)
    val NavLabelExpandSpec: TweenSpec<IntSize> = tween(durationMillis = 320, easing = FastOutSlowInEasing)
    val NavFadeSpec: TweenSpec<Float> = tween(durationMillis = 260, easing = FastOutSlowInEasing)

    val RouteScaleSpec: TweenSpec<Float> = tween(durationMillis = 300, easing = FastOutSlowInEasing)
    val RouteFadeSpec: TweenSpec<Float> = tween(durationMillis = 260, easing = FastOutSlowInEasing)

    val HeaderFadeSpec: TweenSpec<Float> = tween(durationMillis = 240, easing = FastOutSlowInEasing)

    val MiniPlayerSizeSpec: TweenSpec<IntSize> = tween(durationMillis = 300, easing = FastOutSlowInEasing)
    val MiniPlayerFadeSpec: TweenSpec<Float> = tween(durationMillis = 240, easing = FastOutSlowInEasing)
    val MiniPlayerSwipeSnapSpec: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    val PlayerExpandSpringSpec: SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 280f)
    val ArtworkScaleSpringSpec: SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 280f)
    val ArtworkCrossfadeSpec: TweenSpec<Float> = tween(durationMillis = 260, easing = FastOutSlowInEasing)

    val ControlMorphDpSpec: SpringSpec<Dp> = spring(dampingRatio = 0.95f, stiffness = 320f)
    val PanelExpandSpec: TweenSpec<IntSize> = tween(durationMillis = 280, easing = FastOutSlowInEasing)
    val PanelFadeSpec: TweenSpec<Float> = tween(durationMillis = 220, easing = FastOutSlowInEasing)
    val QuickFadeSpec: TweenSpec<Float> = tween(durationMillis = 200, easing = FastOutSlowInEasing)
}
