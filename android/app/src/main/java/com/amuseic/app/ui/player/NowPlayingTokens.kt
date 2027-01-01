package com.amuseic.app.ui.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import kotlin.math.roundToInt

// Apple Music Android player visual tokens & interpolators.
internal val FsFgPrimary = Color(0xF2FFFFFF)
internal val FsFgControl = Color(0xEBFFFFFF)
internal val FsFgSecondary = Color(0xA8FFFFFF)
internal val FsFgMuted = Color(0x99FFFFFF)
internal val FsTrackInactive = Color(0x38FFFFFF)
internal val FsCircleBg = Color(0x24FFFFFF)
internal val FsActivePillBg = Color(0xE6FFFFFF)
internal val FsActivePillFg = Color(0xFF1C1C1E)
internal val FsSubtleBg = Color(0x1FFFFFFF)

internal val AppleAccelerateEasing = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)
internal val AppleDecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)

internal const val APPLE_CONTROLS_FADE_MS = 500
internal const val APPLE_CONTROLS_SCROLL_FADE_MS = 100
internal const val APPLE_LYRICS_AUTO_HIDE_MS = 3000L
internal const val APPLE_SCROLL_HIDE_THRESHOLD_PX = 250f
internal const val APPLE_SCROLL_SHOW_THRESHOLD_PX = 150f
internal const val APPLE_LYRICS_TAP_TARGET_FRACTION = 0.425f

internal fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun Modifier.lyricsEdgeFadeMask(
    controlsAlpha: Float,
    controlsHeightPx: Float,
): Modifier = this.drawWithCache {
    val lyricsLayer = obtainGraphicsLayer()
    onDrawWithContent {
        lyricsLayer.compositingStrategy = LayerCompositingStrategy.Offscreen
        lyricsLayer.blendMode = BlendMode.Plus
        lyricsLayer.record {
            this@onDrawWithContent.drawContent()
            val h = size.height
            val w = size.width
            if (h > 0f && w > 0f) {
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
        }
        drawLayer(lyricsLayer)
    }
}

internal fun Modifier.appleMusicQueueMask(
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

