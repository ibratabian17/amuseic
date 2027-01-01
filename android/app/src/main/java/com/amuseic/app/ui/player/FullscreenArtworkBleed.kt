package com.amuseic.app.ui.player

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas

// Ported from Metrolist FullscreenArtworkBleed.kt.

private val BLUR_RADII = floatArrayOf(
    0f, 1f, 2f, 3.5f, 5.5f, 8f, 11f, 15f, 20f, 27f, 36f, 48f, 63f, 82f, 105f, 135f, 170f, 210f, 250f,
)
private const val REFERENCE_WIDTH = 1080f
private const val BLUR_START = 0.84f
private const val BLUR_END = 1.45f
private const val BLUR_CURVE = 1.8f
private const val BLUR_PASSES = 3

// Concave mask lift at the left/right edges relative to viewport width (~5.5% of width, ~20dp on phones)
private const val CONCAVE_CURVE_RATIO = 0.055f

private const val TONE_START = 0.90f
private const val TONE_SPAN = 0.95f
private const val TONE_STRENGTH = 0.90f
private const val SHADOW_LOW = 0.10f
private const val SHADOW_HIGH = 0.45f

private const val DETAIL_HEIGHT = 0.44f
private const val SOFT_DIVISOR = 4
private const val HALF_RES_SIGMA = 4f
private const val QUARTER_RES_SIGMA = 8f

private const val GRAIN_TILE = 64
private const val GRAIN_ALPHA = 3
private const val BLEED_CACHE_SIZE = 4

private const val SCRIM_FADE = 0.20f
private const val SCRIM_TEXT_ALPHA = 0.58f
private const val SCRIM_BOTTOM_ALPHA = 0.78f
private const val SCRIM_TOP_ALPHA = 0.45f
private const val SCRIM_DARKEN = 0.5f
private const val SCRIM_STOPS = 12

private const val BLEED_SOURCE = 0.18f
private const val CROSSFADE_ROWS = 52
private const val BLEED_CROSSFADE_MS = 280

private data class BleedKey(
    val url: String,
    val container: IntSize,
    val artHeight: Int,
    val detailTop: Int,
)

private class FullscreenBleed(
    val tone: Color,
    val preview: ImageBitmap?,
    val detail: ImageBitmap?,
    val soft: ImageBitmap?,
    val sourceWidth: Int,
)

private val bleedCache = LinkedHashMap<BleedKey, FullscreenBleed>()
private val bleedRenderMutex = Mutex()

private val grainBrush: ShaderBrush by lazy {
    val random = Random(0)
    val pixels = IntArray(GRAIN_TILE * GRAIN_TILE) {
        (GRAIN_ALPHA shl 24) or if (random.nextBoolean()) 0xFFFFFF else 0
    }
    ShaderBrush(
        ImageShader(
            pixelsToImageBitmap(pixels, GRAIN_TILE, GRAIN_TILE),
            TileMode.Repeated,
            TileMode.Repeated,
        ),
    )
}

private fun pixelsToImageBitmap(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    return bmp.asImageBitmap()
}

@Composable
internal fun rememberFullscreenArtworkBitmap(
    artworkUrl: String,
    targetSize: IntSize,
): ImageBitmap? {
    val context = LocalContext.current
    var artwork by remember(artworkUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(artworkUrl, targetSize) {
        if (artworkUrl.isBlank() || targetSize.width <= 0 || targetSize.height <= 0) {
            artwork = null
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(targetSize.width.coerceAtMost(1080), targetSize.height.coerceAtMost(1440))
                    .scale(Scale.FILL)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val drawable = result.drawable
                val rawBmp = (drawable as? BitmapDrawable)?.bitmap
                val softBmp = if (rawBmp != null && !rawBmp.isRecycled && rawBmp.config != Bitmap.Config.HARDWARE) {
                    if (rawBmp.config == Bitmap.Config.ARGB_8888) {
                        rawBmp
                    } else {
                        rawBmp.copy(Bitmap.Config.ARGB_8888, false)
                    }
                } else {
                    val w = drawable.intrinsicWidth.coerceIn(1, 1080)
                    val h = drawable.intrinsicHeight.coerceIn(1, 1440)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                        val canvas = android.graphics.Canvas(bmp)
                        drawable.setBounds(0, 0, w, h)
                        drawable.draw(canvas)
                    }
                }
                softBmp.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            artwork = loaded
        }
    }
    return artwork
}

private class TallBleedLayout(
    viewport: IntSize,
    heroHeightPx: Int,
    artWidth: Int,
    artHeight: Int,
) {
    val displayWidth = viewport.width.coerceAtLeast(1)
    val displayArtHeight = heroHeightPx.coerceIn(1, viewport.height.coerceAtLeast(1))

    val cropOffset: IntOffset
    val cropSize: IntSize

    init {
        val srcAspect = artWidth.toFloat() / artHeight.coerceAtLeast(1).toFloat()
        val dstAspect = displayWidth.toFloat() / displayArtHeight.toFloat()
        if (srcAspect > dstAspect) {
            val cw = (artHeight * dstAspect).roundToInt().coerceIn(1, artWidth)
            cropOffset = IntOffset((artWidth - cw) / 2, 0)
            cropSize = IntSize(cw, artHeight)
        } else {
            val ch = (artWidth / dstAspect).roundToInt().coerceIn(1, artHeight)
            cropOffset = IntOffset(0, (artHeight - ch) / 2)
            cropSize = IntSize(artWidth, ch)
        }
    }

    val renderScale = min(1f, REFERENCE_WIDTH / maxOf(displayWidth, viewport.height, displayArtHeight))
    val container = IntSize(
        (displayWidth * renderScale).roundToInt().coerceAtLeast(1),
        (viewport.height * renderScale).roundToInt().coerceAtLeast(1),
    )
    val artRows = (displayArtHeight * renderScale).roundToInt().coerceIn(1, container.height)
    val displayScale = displayWidth / container.width.toFloat()
}

@Composable
internal fun FullscreenTallArtworkBleed(
    url: String,
    artwork: ImageBitmap?,
    viewport: IntSize,
    heroHeightPx: Int,
    topScrimHeightPx: Float,
    textTopPx: Float? = null,
    reducedMotion: Boolean = false,
    coverAlpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
) {
    if (artwork == null || viewport.width <= 0 || viewport.height <= 0 || heroHeightPx <= 0) return

    val layout = remember(viewport, heroHeightPx, artwork.width, artwork.height) {
        TallBleedLayout(viewport, heroHeightPx, artwork.width, artwork.height)
    }
    val container = layout.container
    val artHeight = layout.artRows
    val displayScale = layout.displayScale

    val effectiveTextTopPx = (textTopPx?.takeIf { it > 0f } ?: (heroHeightPx * 0.92f))
        .coerceIn(viewport.height * 0.42f, viewport.height * 0.84f)
    val anchorRow = (effectiveTextTopPx * layout.renderScale).roundToInt().coerceIn(1, container.height)

    // Quantize detailTop to multiples of SOFT_DIVISOR * 2 so 1-2px layout jitter never thrashes the cache
    val detailTop = remember(anchorRow, artHeight, container.width) {
        val edgeLiftRows = (container.width * CONCAVE_CURVE_RATIO).roundToInt()
        val leadInRows = (container.width * 0.14f).roundToInt()
        val desiredStart = (anchorRow - leadInRows - edgeLiftRows)
            .coerceAtMost(artHeight - CROSSFADE_ROWS)
            .coerceAtLeast(0)
        (desiredStart / (SOFT_DIVISOR * 2)) * (SOFT_DIVISOR * 2)
    }
    val softTop = remember(container.width, detailTop) {
        detailTop + ceil(DETAIL_HEIGHT * container.width / SOFT_DIVISOR).toInt() * SOFT_DIVISOR
    }
    val blurOriginRatio = remember(anchorRow, container.width) {
        val centerStartRow = (anchorRow - container.width * 0.12f).coerceAtLeast(0f)
        centerStartRow / container.width.toFloat()
    }

    val key = remember(url, container, artHeight, detailTop) {
        BleedKey(url, container, artHeight, detailTop)
    }

    var bleed by remember(key) { mutableStateOf(bleedCache[key]) }
    LaunchedEffect(key, artwork) {
        val current = bleed
        if (container.height <= detailTop || (current?.detail != null && current.sourceWidth >= artwork.width)) {
            return@LaunchedEffect
        }
        val coarse = current ?: withContext(Dispatchers.Default) {
            bleedRenderMutex.withLock {
                renderCoarseBleed(artwork, layout, container, artHeight, detailTop, blurOriginRatio)
            }
        }
        bleed = coarse
        bleed = withContext(Dispatchers.Default) {
            bleedRenderMutex.withLock {
                val art = artwork.downscaled(layout, container.width, artHeight)
                renderBleedBitmaps(
                    art = art,
                    container = container,
                    artHeight = artHeight,
                    detailTop = detailTop,
                    softTop = softTop,
                    coarse = coarse,
                    sourceWidth = artwork.width,
                    blurOriginRatio = blurOriginRatio,
                )
            }
        }.also {
            bleedCache[key] = it
            if (bleedCache.size > BLEED_CACHE_SIZE) {
                bleedCache.remove(bleedCache.keys.first())
            }
        }
    }

    val previewAlphaState = animateFloatAsState(
        targetValue = if (bleed?.preview != null) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else BLEED_CROSSFADE_MS),
        label = "bleedPreviewAlpha",
    )
    val bleedAlphaState = animateFloatAsState(
        targetValue = if (bleed?.detail != null) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else BLEED_CROSSFADE_MS),
        label = "bleedDetailAlpha",
    )

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val tone = bleed?.tone
                val needsBleed = container.height > detailTop
                val showScrim = tone != null || !needsBleed
                val textTop = effectiveTextTopPx.coerceIn(size.height * 0.42f, size.height * 0.84f)
                val fadeTop = (textTop - size.height * SCRIM_FADE).coerceAtLeast(0f)
                val scrimBase = lerp(tone ?: Color(0xFF0C0C12), Color.Black, SCRIM_DARKEN)
                val fadeBrush = if (showScrim) {
                    easedScrim(scrimBase, fadeTop, textTop, 0f, SCRIM_TEXT_ALPHA)
                } else {
                    null
                }
                val bottomBrush = if (showScrim) {
                    easedScrim(scrimBase, textTop, size.height, SCRIM_TEXT_ALPHA, SCRIM_BOTTOM_ALPHA)
                } else {
                    null
                }
                val topBrush = if (showScrim && topScrimHeightPx > 1f) {
                    easedScrim(Color.Black, 0f, topScrimHeightPx, SCRIM_TOP_ALPHA, 0f)
                } else {
                    null
                }

                onDrawBehind {
                    val previewAlpha = previewAlphaState.value
                    val bleedAlpha = bleedAlphaState.value
                    tone?.let { drawRect(it) }

                    val staticCoverAlpha = coverAlpha()
                    if (staticCoverAlpha > 0.005f) {
                        drawImage(
                            image = artwork,
                            srcOffset = layout.cropOffset,
                            srcSize = layout.cropSize,
                            dstSize = IntSize(layout.displayWidth, layout.displayArtHeight),
                            alpha = staticCoverAlpha,
                            filterQuality = FilterQuality.High,
                        )
                    }

                    scale(displayScale, displayScale, pivot = Offset.Zero) {
                        drawBleed(container.width, detailTop, softTop, bleed, previewAlpha, bleedAlpha)
                    }

                    if (showScrim && fadeBrush != null && bottomBrush != null) {
                        val scrimAlpha = if (needsBleed) previewAlpha else 1f
                        drawRect(
                            brush = fadeBrush,
                            topLeft = Offset(0f, fadeTop),
                            size = Size(size.width, (textTop - fadeTop).coerceAtLeast(1f)),
                            alpha = scrimAlpha,
                        )
                        drawRect(
                            brush = bottomBrush,
                            topLeft = Offset(0f, textTop),
                            size = Size(size.width, (size.height - textTop).coerceAtLeast(1f)),
                            alpha = scrimAlpha,
                        )
                        if (topBrush != null) {
                            drawRect(
                                brush = topBrush,
                                topLeft = Offset.Zero,
                                size = Size(size.width, topScrimHeightPx),
                                alpha = scrimAlpha,
                            )
                        }
                    }
                }
            },
    )
}

private fun easedScrim(
    color: Color,
    startY: Float,
    endY: Float,
    fromAlpha: Float,
    toAlpha: Float,
): Brush = Brush.verticalGradient(
    colorStops = Array(SCRIM_STOPS + 1) { i ->
        val t = i / SCRIM_STOPS.toFloat()
        t to color.copy(alpha = fromAlpha + (toAlpha - fromAlpha) * smootherstep(t))
    },
    startY = startY,
    endY = endY,
)

private fun DrawScope.drawBleed(
    width: Int,
    detailTop: Int,
    softTop: Int,
    bleed: FullscreenBleed?,
    previewAlpha: Float,
    bleedAlpha: Float,
) {
    bleed?.preview?.let {
        drawImage(
            image = it,
            dstOffset = IntOffset(0, detailTop),
            dstSize = IntSize(it.width * SOFT_DIVISOR, it.height * SOFT_DIVISOR),
            alpha = previewAlpha,
            filterQuality = FilterQuality.Low,
        )
    }
    bleed?.detail?.let { detail ->
        drawImage(image = detail, dstOffset = IntOffset(0, detailTop), alpha = bleedAlpha)
        bleed.soft?.let {
            drawImage(
                image = it,
                dstOffset = IntOffset(0, softTop),
                dstSize = IntSize(it.width * SOFT_DIVISOR, it.height * SOFT_DIVISOR),
                alpha = bleedAlpha,
                filterQuality = FilterQuality.Low,
            )
        }
        drawRect(
            brush = grainBrush,
            topLeft = Offset(0f, detailTop.toFloat()),
            size = Size(width.toFloat(), (size.height - detailTop).coerceAtLeast(0f)),
            alpha = bleedAlpha,
        )
    }
}

private suspend fun renderBleedBitmaps(
    art: IntArray,
    container: IntSize,
    artHeight: Int,
    detailTop: Int,
    softTop: Int,
    coarse: FullscreenBleed,
    sourceWidth: Int,
    blurOriginRatio: Float,
): FullscreenBleed {
    val tone = coarse.tone.toArgb()
    val width = container.width
    val canvas = bleedCanvas(art, width, artHeight, container.height)
    val detailBottom = min(softTop, container.height)
    val position: (Int) -> Float = { row ->
        BLUR_START + ((row / width.toFloat()) - blurOriginRatio)
    }
    val detailRows = renderBleedRows(
        canvas = canvas,
        width = width,
        height = container.height,
        unit = width.toFloat(),
        firstRow = detailTop,
        lastRow = detailBottom - 1,
        tone = tone,
        position = position,
    )
    fadeInTopRowsConcave(detailRows, width, CROSSFADE_ROWS, width * CONCAVE_CURVE_RATIO)
    val detail = pixelsToImageBitmap(detailRows, width, detailBottom - detailTop)
    if (container.height <= softTop) {
        return FullscreenBleed(coarse.tone, coarse.preview, detail, null, sourceWidth)
    }

    val softWidth = (width + SOFT_DIVISOR - 1) / SOFT_DIVISOR
    val softHeight = (container.height + SOFT_DIVISOR - 1) / SOFT_DIVISOR
    val softCanvas = canvas.downsampled(width, container.height, 0, container.height - 1, SOFT_DIVISOR)
    val soft = softBitmap(
        canvas = softCanvas,
        width = softWidth,
        height = softHeight,
        containerWidth = width,
        firstRow = softTop / SOFT_DIVISOR,
        tone = tone,
        fadeRows = 0,
        blurOriginRatio = blurOriginRatio,
    )
    return FullscreenBleed(coarse.tone, coarse.preview, detail, soft, sourceWidth)
}

private suspend fun renderCoarseBleed(
    artwork: ImageBitmap,
    layout: TallBleedLayout,
    container: IntSize,
    artHeight: Int,
    detailTop: Int,
    blurOriginRatio: Float,
): FullscreenBleed {
    val width = (container.width + SOFT_DIVISOR - 1) / SOFT_DIVISOR
    val artRows = (artHeight + SOFT_DIVISOR - 1) / SOFT_DIVISOR
    val height = (container.height + SOFT_DIVISOR - 1) / SOFT_DIVISOR
    val small = artwork.downscaled(layout, width, artRows)
    val tone = bleedTone(small)
    val canvas = bleedCanvas(small, width, artRows, height)
    val preview = softBitmap(
        canvas = canvas,
        width = width,
        height = height,
        containerWidth = container.width,
        firstRow = detailTop / SOFT_DIVISOR,
        tone = tone,
        fadeRows = CROSSFADE_ROWS / SOFT_DIVISOR,
        blurOriginRatio = blurOriginRatio,
    )
    return FullscreenBleed(Color(tone), preview, null, null, 0)
}

private suspend fun softBitmap(
    canvas: IntArray,
    width: Int,
    height: Int,
    containerWidth: Int,
    firstRow: Int,
    tone: Int,
    fadeRows: Int,
    blurOriginRatio: Float,
): ImageBitmap {
    val unit = containerWidth.toFloat() / SOFT_DIVISOR
    val rows = renderBleedRows(
        canvas = canvas,
        width = width,
        height = height,
        unit = unit,
        firstRow = firstRow,
        lastRow = height - 1,
        tone = tone,
        position = { row ->
            BLUR_START + ((row / unit) - blurOriginRatio)
        },
    )
    if (fadeRows > 0) {
        fadeInTopRowsConcave(rows, width, fadeRows, unit * CONCAVE_CURVE_RATIO)
    }
    return pixelsToImageBitmap(rows, width, height - firstRow)
}

// Concave fade-in along the top of the bleed band: edges start fading in slightly higher while
// the center dips lower by [concaveLiftRows], avoiding any straight horizontal seam.
private fun fadeInTopRowsConcave(
    pixels: IntArray,
    width: Int,
    fadeRows: Int,
    concaveLiftRows: Float,
) {
    if (fadeRows <= 0 || width <= 0) return
    val totalRows = pixels.size / width
    val maxRow = min((fadeRows + ceil(concaveLiftRows).toInt()), totalRows)
    val denom = (width - 1).coerceAtLeast(1).toFloat()
    val colOffset = FloatArray(width) { x ->
        val nx = (x / denom) * 2f - 1f
        // 0 at left/right edges, +concaveLiftRows at the center (concave cradle)
        concaveLiftRows * (1f - nx * nx)
    }
    for (row in 0 until maxRow) {
        val rowStart = row * width
        for (x in 0 until width) {
            val localRow = (row + 0.5f) - colOffset[x]
            val alpha = (smootherstep(localRow / fadeRows) * 255f).roundToInt().coerceIn(0, 255)
            pixels[rowStart + x] = (alpha shl 24) or (pixels[rowStart + x] and 0xFFFFFF)
        }
    }
}

private fun ImageBitmap.downscaled(
    layout: TallBleedLayout,
    width: Int,
    height: Int,
): IntArray {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val target = ImageBitmap(w, h)
    CanvasDrawScope().draw(
        Density(1f),
        LayoutDirection.Ltr,
        GraphicsCanvas(target),
        Size(w.toFloat(), h.toFloat()),
    ) {
        drawImage(
            image = this@downscaled,
            srcOffset = layout.cropOffset,
            srcSize = layout.cropSize,
            dstSize = IntSize(w, h),
            filterQuality = FilterQuality.High,
        )
    }
    return IntArray(w * h).also { target.readPixels(it) }
}

private fun smootherstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

private fun luminance(argb: Int): Int =
    299 * ((argb shr 16) and 0xFF) + 587 * ((argb shr 8) and 0xFF) + 114 * (argb and 0xFF)

private fun bleedTone(art: IntArray): Int {
    if (art.isEmpty()) return 0xFF14141C.toInt()
    val byLuminance = art.sortedBy(::luminance)
    val from = (art.size * SHADOW_LOW).toInt()
    val to = max((art.size * SHADOW_HIGH).toInt(), from + 1).coerceAtMost(art.size)
    var red = 0L
    var green = 0L
    var blue = 0L
    for (i in from until to) {
        val pixel = byLuminance[i]
        red += (pixel shr 16) and 0xFF
        green += (pixel shr 8) and 0xFF
        blue += pixel and 0xFF
    }
    val count = (to - from).coerceAtLeast(1) * 255f
    val r = red / count
    val g = green / count
    val b = blue / count
    val high = maxOf(r, g, b)
    val low = minOf(r, g, b)
    val delta = high - low
    val lightness = (high + low) / 2f
    val saturation = if (delta == 0f) 0f else delta / (1f - abs(2f * lightness - 1f))
    val hue = when {
        delta == 0f -> 0f
        high == r -> 60f * (((g - b) / delta + 6f) % 6f)
        high == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }
    return Color.hsl(hue, min(saturation, 0.5f), (lightness * 1.15f).coerceIn(0.07f, 0.30f)).toArgb()
}

/**
 * Mirrors and stretches the bottom 18% rows of the cover downward to [height] using Catmull-Rom
 * interpolation so the seam below the cover is completely continuous.
 */
private fun bleedCanvas(
    art: IntArray,
    width: Int,
    artHeight: Int,
    height: Int,
): IntArray {
    val canvas = IntArray(width * height)
    art.copyInto(canvas, 0, 0, width * min(artHeight, height))
    if (height <= artHeight || artHeight <= 0) return canvas

    val stripRows = (artHeight * BLEED_SOURCE).roundToInt().coerceIn(minOf(2, artHeight), artHeight)
    val below = (height - artHeight).coerceAtLeast(1)
    for (y in artHeight until height) {
        val at = (y - artHeight) * (stripRows - 1f) / below
        val base = at.toInt()
        val t = at - base
        val weights = floatArrayOf(
            ((-0.5f * t + 1f) * t - 0.5f) * t,
            (1.5f * t - 2.5f) * t * t + 1f,
            ((-1.5f * t + 2f) * t + 0.5f) * t,
            (0.5f * t - 0.5f) * t * t,
        )
        for (x in 0 until width) {
            var red = 0f
            var green = 0f
            var blue = 0f
            for (tap in 0..3) {
                val row = artHeight - 1 - (base - 1 + tap).coerceIn(0, stripRows - 1)
                val p = art[row * width + x]
                red += weights[tap] * ((p shr 16) and 0xFF)
                green += weights[tap] * ((p shr 8) and 0xFF)
                blue += weights[tap] * (p and 0xFF)
            }
            canvas[y * width + x] = (0xFF shl 24) or
                (red.roundToInt().coerceIn(0, 255) shl 16) or
                (green.roundToInt().coerceIn(0, 255) shl 8) or
                blue.roundToInt().coerceIn(0, 255)
        }
    }
    return canvas
}

private fun IntArray.downsampled(
    width: Int,
    height: Int,
    top: Int,
    bottom: Int,
    factor: Int,
): IntArray {
    val outWidth = (width + factor - 1) / factor
    val outHeight = (bottom - top + factor) / factor
    val out = IntArray(outWidth * outHeight)
    for (y in 0 until outHeight) {
        for (x in 0 until outWidth) {
            var red = 0
            var green = 0
            var blue = 0
            var count = 0
            for (sy in top + y * factor until min(top + (y + 1) * factor, min(bottom + 1, height))) {
                for (sx in x * factor until min((x + 1) * factor, width)) {
                    val p = this[sy * width + sx]
                    red += (p shr 16) and 0xFF
                    green += (p shr 8) and 0xFF
                    blue += p and 0xFF
                    count++
                }
            }
            val c = count.coerceAtLeast(1)
            out[y * outWidth + x] = (0xFF shl 24) or ((red / c) shl 16) or ((green / c) shl 8) or (blue / c)
        }
    }
    return out
}

private fun blurRadiusAt(row: Float): Float {
    if (row <= BLUR_START) return 0f
    return BLUR_RADII.last() * ((row - BLUR_START) / (BLUR_END - BLUR_START)).coerceAtMost(1f).pow(BLUR_CURVE)
}

private suspend fun renderBleedRows(
    canvas: IntArray,
    width: Int,
    height: Int,
    unit: Float,
    firstRow: Int,
    lastRow: Int,
    tone: Int,
    position: (Int) -> Float = { it / unit },
): IntArray {
    val rows = (lastRow - firstRow + 1).coerceAtLeast(1)
    val denom = (width - 1).coerceAtLeast(1).toFloat()
    val curveBoost = FloatArray(width) { x ->
        val nx = (x / denom) * 2f - 1f
        CONCAVE_CURVE_RATIO * nx * nx
    }

    // Track min/max blur levels needed per row across the concave curve
    val minUpper = IntArray(rows)
    val maxUpper = IntArray(rows)
    for (row in 0 until rows) {
        val basePos = position(firstRow + row)
        val rCenter = blurRadiusAt(basePos)
        val rEdge = blurRadiusAt(basePos + CONCAVE_CURVE_RATIO)
        val uMin = BLUR_RADII.indexOfFirst { it >= rCenter }.let { if (it >= 0) it else BLUR_RADII.lastIndex }
        val uMax = BLUR_RADII.indexOfFirst { it >= rEdge }.let { if (it >= 0) it else BLUR_RADII.lastIndex }
        minUpper[row] = uMin
        maxUpper[row] = uMax
    }

    val maxLevelUsed = maxUpper.max()
    val usedFirst = IntArray(maxLevelUsed + 1) { Int.MAX_VALUE }
    val usedLast = IntArray(maxLevelUsed + 1) { -1 }
    for (row in 0 until rows) {
        val lowLevel = max(minUpper[row] - 1, 0)
        val highLevel = maxUpper[row]
        for (level in lowLevel..highLevel) {
            usedFirst[level] = min(usedFirst[level], firstRow + row)
            usedLast[level] = max(usedLast[level], firstRow + row)
        }
    }

    val levels = coroutineScope {
        usedFirst.indices.map { level ->
            async(Dispatchers.Default) {
                val top = usedFirst[level]
                if (usedLast[level] < 0) {
                    IntArray(0)
                } else if (level == 0) {
                    canvas.copyOfRange(top * width, (usedLast[level] + 1) * width)
                } else {
                    blurredRows(
                        canvas = canvas,
                        width = width,
                        height = height,
                        firstRow = top,
                        lastRow = usedLast[level],
                        sigma = BLUR_RADII[level] * unit / REFERENCE_WIDTH / 2f,
                    )
                }
            }
        }.awaitAll()
    }

    val toneRed = (tone shr 16) and 0xFF
    val toneGreen = (tone shr 8) and 0xFF
    val toneBlue = tone and 0xFF
    val out = IntArray(rows * width)
    for (row in 0 until rows) {
        val absRow = firstRow + row
        val basePos = position(absRow)
        val rowOutStart = row * width
        for (x in 0 until width) {
            val pos = basePos + curveBoost[x]
            val radius = blurRadiusAt(pos)
            var high = minUpper[row]
            while (high < maxUpper[row] && BLUR_RADII[high] < radius) {
                high++
            }
            val low = max(high - 1, 0)
            val mix = if (high == low) 0f else (radius - BLUR_RADII[low]) / (BLUR_RADII[high] - BLUR_RADII[low])
            val a = levels[low][(absRow - usedFirst[low]) * width + x]
            val b = levels[high][(absRow - usedFirst[high]) * width + x]
            val toneMix = TONE_STRENGTH * smootherstep((pos - TONE_START) / TONE_SPAN)
            out[rowOutStart + x] = (0xFF shl 24) or
                (towards(blend(a shr 16, b shr 16, mix), toneRed, toneMix) shl 16) or
                (towards(blend(a shr 8, b shr 8, mix), toneGreen, toneMix) shl 8) or
                towards(blend(a, b, mix), toneBlue, toneMix)
        }
    }
    return out
}

private fun blend(from: Int, to: Int, amount: Float): Float =
    (from and 0xFF) + ((to and 0xFF) - (from and 0xFF)) * amount

private fun towards(value: Float, target: Int, amount: Float): Int =
    (value + (target - value) * amount).roundToInt().coerceIn(0, 255)

private fun blurredRows(
    canvas: IntArray,
    width: Int,
    height: Int,
    firstRow: Int,
    lastRow: Int,
    sigma: Float,
): IntArray {
    val factor = when {
        sigma >= QUARTER_RES_SIGMA -> 4
        sigma >= HALF_RES_SIGMA -> 2
        else -> 1
    }
    val scaled = sigma / factor
    val half = (sqrt(1f + 4f * scaled * scaled) - 1f) / 2f
    val margin = (ceil(BLUR_PASSES * half).toInt() + 1) * factor
    val sliceTop = max(firstRow - margin, 0) / factor * factor
    val sliceBottom = min(lastRow + margin, height - 1)
    val sliceWidth = (width + factor - 1) / factor
    val sliceHeight = (sliceBottom - sliceTop + factor) / factor
    var slice = canvas.downsampled(width, height, sliceTop, sliceBottom, factor)
    repeat(BLUR_PASSES) {
        val horizontal = IntArray(slice.size)
        blurPass(slice, horizontal, lines = sliceHeight, length = sliceWidth, stride = 1, lineStride = sliceWidth, half = half)
        val vertical = IntArray(slice.size)
        blurPass(horizontal, vertical, lines = sliceWidth, length = sliceHeight, stride = sliceWidth, lineStride = 1, half = half)
        slice = vertical
    }
    return upsampledRows(slice, sliceWidth, sliceHeight, width, firstRow - sliceTop, lastRow - sliceTop, factor)
}

private fun upsampledRows(
    small: IntArray,
    smallWidth: Int,
    smallHeight: Int,
    width: Int,
    first: Int,
    last: Int,
    factor: Int,
): IntArray {
    val left = IntArray(width)
    val right = IntArray(width)
    val rightWeight = FloatArray(width)
    samplePositions(0, factor, smallWidth, left, right, rightWeight)
    val rows = last - first + 1
    val top = IntArray(rows)
    val bottom = IntArray(rows)
    val bottomWeight = FloatArray(rows)
    samplePositions(first, factor, smallHeight, top, bottom, bottomWeight)
    val out = IntArray(rows * width)
    for (row in 0 until rows) {
        val topStart = top[row] * smallWidth
        val bottomStart = bottom[row] * smallWidth
        val wy = bottomWeight[row]
        for (x in 0 until width) {
            val a = small[topStart + left[x]]
            val b = small[topStart + right[x]]
            val c = small[bottomStart + left[x]]
            val d = small[bottomStart + right[x]]
            val wx = rightWeight[x]
            out[row * width + x] = (0xFF shl 24) or
                (bilinear(a shr 16, b shr 16, c shr 16, d shr 16, wx, wy) shl 16) or
                (bilinear(a shr 8, b shr 8, c shr 8, d shr 8, wx, wy) shl 8) or
                bilinear(a, b, c, d, wx, wy)
        }
    }
    return out
}

private fun samplePositions(
    start: Int,
    factor: Int,
    size: Int,
    lower: IntArray,
    upper: IntArray,
    upperWeight: FloatArray,
) {
    val span = 2 * factor
    for (i in lower.indices) {
        val offset = 2 * (start + i) + 1 - factor
        val below = if (offset > 0) offset / span else 0
        if (offset <= 0 || below >= size - 1) {
            val edge = if (offset <= 0) 0 else size - 1
            lower[i] = edge
            upper[i] = edge
            upperWeight[i] = 0f
        } else {
            lower[i] = below
            upper[i] = below + 1
            upperWeight[i] = (offset - below * span) / span.toFloat()
        }
    }
}

private fun bilinear(a: Int, b: Int, c: Int, d: Int, x: Float, y: Float): Int {
    val top = blend(a, b, x)
    val bottom = blend(c, d, x)
    return (top + (bottom - top) * y).roundToInt().coerceIn(0, 255)
}

private fun blurPass(
    src: IntArray,
    dst: IntArray,
    lines: Int,
    length: Int,
    stride: Int,
    lineStride: Int,
    half: Float,
) {
    val whole = half.toInt()
    val edge = half - whole
    val norm = 1f / (2 * whole + 1 + 2f * edge)
    for (line in 0 until lines) {
        val start = line * lineStride
        var red = 0
        var green = 0
        var blue = 0
        for (i in -whole..whole) {
            val p = src[start + i.coerceIn(0, length - 1) * stride]
            red += (p shr 16) and 0xFF
            green += (p shr 8) and 0xFF
            blue += p and 0xFF
        }
        for (i in 0 until length) {
            val before = src[start + max(i - whole - 1, 0) * stride]
            val after = src[start + min(i + whole + 1, length - 1) * stride]
            val r = ((red + edge * (((before shr 16) and 0xFF) + ((after shr 16) and 0xFF))) * norm).roundToInt()
            val g = ((green + edge * (((before shr 8) and 0xFF) + ((after shr 8) and 0xFF))) * norm).roundToInt()
            val b = ((blue + edge * ((before and 0xFF) + (after and 0xFF))) * norm).roundToInt()
            dst[start + i * stride] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            val leaving = src[start + max(i - whole, 0) * stride]
            red += ((after shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            green += ((after shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            blue += (after and 0xFF) - (leaving and 0xFF)
        }
    }
}
