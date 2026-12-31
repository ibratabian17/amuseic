package com.amuseic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class PlaylistCoverSlide(
    val id: Int,
    val label: String,
    val isPhoto: Boolean,
    val fgColor: Color,
    val textColorHex: String,
)

// Exact Desktop order & textColorHex contract from EditPlaylistModal.qml
val PLAYLIST_COVER_SLIDES: List<PlaylistCoverSlide> = listOf(
    PlaylistCoverSlide(0, "Photo", true, Color.White, "FFFFFF"),
    PlaylistCoverSlide(9, "Classic", false, Color.White, "FFFFFF"),
    PlaylistCoverSlide(1, "Glow", false, Color.Black, "000000"),
    PlaylistCoverSlide(2, "Orbit", false, Color.White, "FFFFFF"),
    PlaylistCoverSlide(3, "Split", false, Color.Black, "000000"),
    PlaylistCoverSlide(4, "Bars", false, Color.White, "FFFFFF"),
    PlaylistCoverSlide(5, "Sweep", false, Color.Black, "000000"),
    PlaylistCoverSlide(6, "Orb", false, Color.White, "FFFFFF"),
    PlaylistCoverSlide(7, "Prism", false, Color.Black, "000000"),
    PlaylistCoverSlide(8, "Grid", false, Color.White, "FFFFFF"),
)

data class PlaylistCoverPalette(
    val c1Hex: String,
    val c2Hex: String,
    val c3Hex: String,
    val c4Hex: String,
) {
    val c1: Color get() = parseHexColor(c1Hex, Color(0xFFF5F5F5))
    val c2: Color get() = parseHexColor(c2Hex, Color(0xFFFF33BF))
    val c3: Color get() = parseHexColor(c3Hex, Color(0xFFFA233B))
    val c4: Color get() = parseHexColor(c4Hex, Color(0xFF990006))

    fun toPaletteJson(textColorHex: String): String {
        val tc = if (textColorHex.equals("000000", ignoreCase = true)) "000000" else "FFFFFF"
        return """{"color1":"${c1Hex.removePrefix("#")}","color2":"${c2Hex.removePrefix("#")}","color3":"${c3Hex.removePrefix("#")}","color4":"${c4Hex.removePrefix("#")}","textColor":"$tc"}"""
    }
}

fun derivePlaylistCoverPalette(bgHex: String, keyHex: String): PlaylistCoverPalette {
    val seed = parseHexRgb(keyHex) ?: parseHexRgb(bgHex)
    if (seed != null) {
        val hsv = rgbToHsv(seed.first, seed.second, seed.third)
        if (hsv.second < 0.08f || hsv.third < 0.08f) {
            return PlaylistCoverPalette(
                c1Hex = hsvToHex(0f, 0f, 0.93f),
                c2Hex = hsvToHex(0f, 0f, 0.73f),
                c3Hex = hsvToHex(0f, 0f, 0.23f),
                c4Hex = hsvToHex(0f, 0f, 0.07f),
            )
        }
        val h = hsv.first.roundToInt().toFloat()
        return PlaylistCoverPalette(
            c1Hex = hsvToHex(h, 0.35f, 0.95f),
            c2Hex = hsvToHex(h, 0.75f, 1.00f),
            c3Hex = hsvToHex(h, 1.00f, 0.70f),
            c4Hex = hsvToHex(h, 1.00f, 0.25f),
        )
    }
    return PlaylistCoverPalette(
        c1Hex = "F5F5F5",
        c2Hex = "FF33BF",
        c3Hex = "FA233B",
        c4Hex = "990006",
    )
}

@Composable
fun PlaylistCoverPresetArtwork(
    slide: PlaylistCoverSlide,
    palette: PlaylistCoverPalette,
    title: String,
    showTitle: Boolean = true,
    titleFontSize: TextUnit = 18.sp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val s = min(w, h)
            val k = s / 540f
            val c1 = palette.c1
            val c2 = palette.c2
            val c3 = palette.c3
            val c4 = palette.c4

            when (slide.id) {
                9 -> {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c4, 0.52f to c4, 1f to c1),
                            center = Offset.Zero,
                            radius = hypot(w, h),
                        ),
                    )
                    val circleClip = Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, Size(w, h)))
                    }
                    clipPath(circleClip) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(0f to c1, 0.751f to c4, 1f to c4),
                                center = Offset(w, h),
                                radius = s,
                            ),
                        )
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(c3, c3.copy(alpha = 0f)),
                            center = Offset(w, h * 0.5f),
                            radius = s * 0.5f,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(c2, c2.copy(alpha = 0f)),
                            center = Offset(0f, 393f * k),
                            radius = 393f * k,
                        ),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to c4, 0.551f to c4.copy(alpha = 0f), 1f to Color.Transparent),
                        ),
                    )
                }
                1 -> {
                    drawRect(color = c1)
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(0f to c4, 0.1f to c4, 1f to c1),
                            start = Offset(w, h),
                            end = Offset(0f, 0f),
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c4, 0.1f to c4, 1f to c4.copy(alpha = 0f)),
                            center = Offset(w, h),
                            radius = s,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c2, 0.9f to c2.copy(alpha = 0f), 1f to Color.Transparent),
                            center = Offset(0f, h),
                            radius = s,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c2, 0.9f to c2.copy(alpha = 0f), 1f to Color.Transparent),
                            center = Offset(w, 0f),
                            radius = s,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(c1, c1.copy(alpha = 0f)),
                            center = Offset.Zero,
                            radius = s,
                        ),
                    )
                }
                2 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(0f to c4, 0.25f to c4, 0.75f to c1, 1f to c1),
                            start = Offset.Zero,
                            end = Offset(w, h),
                        ),
                    )
                    withTransform({
                        translate(w * 0.5f, h * 0.5f)
                        rotate(-30f, Offset.Zero)
                        scale(scaleX = 2.1f, scaleY = 1f, pivot = Offset.Zero)
                    }) {
                        val r = 189f * k
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colorStops = arrayOf(
                                    0.00f to c3,
                                    0.12f to c4,
                                    0.33f to c1,
                                    0.48f to c3,
                                    0.72f to c4.copy(alpha = 0.6f),
                                    0.95f to c4,
                                    1.00f to c3,
                                ),
                                center = Offset.Zero,
                            ),
                            radius = r,
                            center = Offset.Zero,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(c4.copy(alpha = 0.55f), Color.Transparent),
                                center = Offset.Zero,
                                radius = 94f * k,
                            ),
                            radius = 94f * k,
                            center = Offset.Zero,
                        )
                        drawCircle(color = c1, radius = 60f * k, center = Offset.Zero)
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(c4, c4.copy(alpha = 0f)),
                            center = Offset(w * 0.5f, 0f),
                            radius = s * 0.55f,
                        ),
                    )
                }
                3 -> {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to c1, 0.16f to c1, 0.31f to c2, 0.50f to c3, 0.80f to c2, 1f to c2),
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w * 0.5f, h),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to c2, 0.20f to c2, 0.50f to c3, 0.69f to c2, 0.84f to c1, 1f to c1),
                        ),
                        topLeft = Offset(w * 0.5f, 0f),
                        size = Size(w * 0.5f, h),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(c1, c1.copy(alpha = 0f)),
                            startY = 0f,
                            endY = h * 0.5f,
                        ),
                    )
                }
                4 -> {
                    drawRect(color = c4)
                    val heights = floatArrayOf(368.55f, 338.84f, 313.20f, 338.84f, 368.55f, 414.45f, 465.75f, 414.45f, 368.55f)
                    val barW = w / 9f
                    heights.forEachIndexed { idx, rawH ->
                        val bh = rawH * k
                        val bx = idx * barW
                        val by = h - bh
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(0f to c2.copy(alpha = 0f), 0.48f to c2, 1f to c1),
                                startY = by,
                                endY = h,
                            ),
                            topLeft = Offset(bx, by),
                            size = Size(barW + 0.5f, bh),
                        )
                    }
                }
                5 -> {
                    rotate(-44.44f, pivot = center) {
                        drawRect(
                            brush = Brush.sweepGradient(
                                colorStops = arrayOf(
                                    0.00f to c1,
                                    0.25f to c3,
                                    0.499f to c4,
                                    0.50f to c1,
                                    0.75f to c3,
                                    1.00f to c4,
                                ),
                                center = center,
                            ),
                            topLeft = Offset(-w * 0.5f, -h * 0.5f),
                            size = Size(w * 2f, h * 2f),
                        )
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(c1, c1.copy(alpha = 0f)),
                            startY = 0f,
                            endY = h * 0.5f,
                        ),
                    )
                }
                6 -> {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to c4, 0.70f to c1, 1f to c2),
                        ),
                    )
                    val half = 270f * k
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c4, 0.80f to c4, 1f to c4.copy(alpha = 0f)),
                            center = Offset(half, 420f * k),
                            radius = 255f * k,
                        ),
                        radius = half,
                        center = Offset(half, half),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(0f to c1, 0.45f to c1, 0.80f to Color.Transparent),
                            center = Offset(half, 420f * k),
                            radius = 240f * k,
                        ),
                        radius = half,
                        center = Offset(half, half),
                    )
                }
                7 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(0f to c1, 0.19f to c1, 0.69f to c2, 1f to c4),
                            start = Offset(w * 0.15f, 0f),
                            end = Offset(w * 0.85f, h),
                        ),
                    )
                    val wave = Path().apply {
                        moveTo(0f, h * 0.55f)
                        cubicTo(w * 0.30f, h * 0.30f, w * 0.65f, h * 0.82f, w, h * 0.42f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    clipPath(wave) {
                        drawRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(0f to c1, 0.18f to c1, 0.45f to c2, 1f to c4),
                                start = Offset(w, 0f),
                                end = Offset(0f, h),
                            ),
                        )
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(c1, c2.copy(alpha = 0f)),
                            startY = 0f,
                            endY = h * 0.5f,
                        ),
                    )
                }
                8 -> {
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(0f to c1, 0.20f to c1, 0.50f to c3, 0.75f to c4.copy(alpha = 0.65f), 1f to c4),
                            start = Offset(w, h),
                            end = Offset.Zero,
                        ),
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to c4, 0.04f to c4, 0.50f to Color.Transparent),
                        ),
                    )
                    val maskPath = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, Size(w, h)))
                        val rad = s / 6f
                        for (row in 0 until 3) {
                            for (col in 0 until 3) {
                                val cx = (col * 2 + 1) * rad
                                val cy = (row * 2 + 1) * rad
                                addOval(
                                    androidx.compose.ui.geometry.Rect(
                                        left = cx - rad,
                                        top = cy - rad,
                                        right = cx + rad,
                                        bottom = cy + rad,
                                    ),
                                )
                            }
                        }
                    }
                    drawPath(path = maskPath, color = c4)
                }
            }
        }

        if (showTitle && title.isNotBlank()) {
            Text(
                text = title,
                color = slide.fgColor,
                fontSize = titleFontSize,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = titleFontSize * 1.12f,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp),
            )
        }
    }
}

private fun parseHexRgb(raw: String): Triple<Int, Int, Int>? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6) return null
    val r = clean.substring(0, 2).toIntOrNull(16) ?: return null
    val g = clean.substring(2, 4).toIntOrNull(16) ?: return null
    val b = clean.substring(4, 6).toIntOrNull(16) ?: return null
    return Triple(r, g, b)
}

private fun parseHexColor(raw: String, fallback: Color): Color {
    val rgb = parseHexRgb(raw) ?: return fallback
    return Color(rgb.first, rgb.second, rgb.third)
}

private fun rgbToHsv(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val maxV = max(rf, max(gf, bf))
    val minV = min(rf, min(gf, bf))
    val d = maxV - minV
    val h = when {
        d == 0f -> 0f
        maxV == rf -> ((gf - bf) / d + if (gf < bf) 6f else 0f) * 60f
        maxV == gf -> ((bf - rf) / d + 2f) * 60f
        else -> ((rf - gf) / d + 4f) * 60f
    }
    val s = if (maxV == 0f) 0f else d / maxV
    return Triple(h, s, maxV)
}

private fun hsvToHex(h: Float, s: Float, v: Float): String {
    val hh = ((h % 360f) + 360f) % 360f
    val c = v * s
    val x = c * (1f - kotlin.math.abs((hh / 60f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when {
        hh < 60f -> Triple(c, x, 0f)
        hh < 120f -> Triple(x, c, 0f)
        hh < 180f -> Triple(0f, c, x)
        hh < 240f -> Triple(0f, x, c)
        hh < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
    return "%02X%02X%02X".format(r, g, b)
}
