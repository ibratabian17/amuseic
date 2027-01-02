package com.amuseic.app.ui.player.lyrics

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader.TileMode as AndroidTileMode
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositeShader
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

internal val LyricsClearShadow = Shadow(Color.Transparent, Offset.Zero, 0f)
private val PREWARM_FRAME_BUDGET = 3.milliseconds
private val maskLayerPaint = Paint()

internal class TintFilterCache {
    private var color = Color.Unspecified
    private var filter: ColorFilter? = null

    fun get(target: Color): ColorFilter {
        val cached = filter
        if (cached != null && target == color) return cached
        return ColorFilter.tint(target).also {
            filter = it
            color = target
        }
    }
}

internal class ColorAlphaCache {
    private var baseColor = Color.Unspecified
    private var alpha = -1f
    private var cachedColor = Color.Unspecified

    fun get(base: Color, a: Float): Color {
        if (base == baseColor && a == alpha) return cachedColor
        val c = base.copy(alpha = (base.alpha * a).coerceIn(0f, 1f))
        baseColor = base
        alpha = a
        cachedColor = c
        return c
    }
}

internal class SolidColorCache {
    private var color = Color.Unspecified
    private var brush: SolidColor? = null

    fun get(target: Color): SolidColor {
        val cached = brush
        if (cached != null && target == color) return cached
        return SolidColor(target).also {
            brush = it
            color = target
        }
    }
}

/**
 * Reusable single-slot sweep gradient brush cache keyed by (x0, x1, c0, c1) with 0.25px quantization
 * to avoid allocating new ShaderBrush objects on static or slow-moving syllables.
 */
internal class SweepGradientBrush(
    private val x0: Float,
    private val x1: Float,
    private val c0: Color,
    private val c1: Color,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val safeX1 = if (abs(x1 - x0) < 0.01f) x0 + 1f else x1
        return LinearGradientShader(
            from = Offset(x0, 0f),
            to = Offset(safeX1, 0f),
            colors = listOf(c0, c1),
            colorStops = null,
            tileMode = TileMode.Clamp,
        )
    }
}

/**
 * Alpha8 glyph and glow mask cache: eliminates Android Skia font-snapping under animated
 * scale/translation, caches BitmapShader per mask, and prewarms in 3ms frame-sliced batches.
 */
internal class YouLyMaskCache(
    val padPx: Float,
    private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
) {
    class MaskEntry(
        val bitmap: ImageBitmap,
        val scale: Float,
        val cachedShader: Shader?,
        val byteSize: Long,
    )

    private val glyphMap = LinkedHashMap<TextLayoutResult, MaskEntry>(64, 0.75f, true)
    private val glowMap = LinkedHashMap<TextLayoutResult, MaskEntry>(64, 0.75f, true)
    private var cachedBytes: Long = 0L
    private val rasterScope = CanvasDrawScope()
    private val white = SolidColor(Color.White)
    private val glowFill = SolidColor(Color.White.copy(alpha = 0.01f))
    val glowFilter: ColorFilter = ColorFilter.tint(Color.White)
    val tintCache = TintFilterCache()

    fun peekGlyph(layout: TextLayoutResult): MaskEntry? = glyphMap[layout]

    fun peekGlow(layout: TextLayoutResult): MaskEntry? = glowMap[layout]

    fun clear() {
        glyphMap.clear()
        glowMap.clear()
        cachedBytes = 0L
    }

    fun obtainGlyph(layout: TextLayoutResult, density: Density): MaskEntry? {
        glyphMap[layout]?.let { return it }

        val lw = max(1f, layout.size.width + padPx * 2f)
        val lh = max(1f, layout.size.height + padPx * 2f)
        val s = min(MASK_RASTER_SCALE, MAX_MASK_SIDE / max(lw, lh))
        val w = ceil(lw * s).toInt().coerceIn(1, MAX_MASK_SIDE.toInt())
        val h = ceil(lh * s).toInt().coerceIn(1, MAX_MASK_SIDE.toInt())

        val bmp = try {
            ImageBitmap(w, h, ImageBitmapConfig.Alpha8)
        } catch (_: OutOfMemoryError) {
            clear()
            return null
        } catch (_: RuntimeException) {
            return null
        }
        try {
            rasterScope.draw(density, LayoutDirection.Ltr, Canvas(bmp), Size(w.toFloat(), h.toFloat())) {
                drawRect(color = Color.Transparent, blendMode = BlendMode.Clear)
                withTransform({ scale(s, s, Offset.Zero) }) {
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(padPx, padPx),
                        brush = white,
                        shadow = LyricsClearShadow,
                    )
                }
            }
        } catch (_: OutOfMemoryError) {
            clear()
            return null
        } catch (_: RuntimeException) {
            return null
        }
        val finalBmp = finalizeMask(bmp)
        val entry = MaskEntry(
            bitmap = finalBmp,
            scale = s,
            cachedShader = finalBmp.filteredImageShader(),
            byteSize = finalBmp.asAndroidBitmap().allocationByteCount.toLong().coerceAtLeast(1L),
        )
        putEntry(glyphMap, layout, entry)
        return entry
    }

    fun obtainGlow(layout: TextLayoutResult, blurRadius: Float, density: Density): MaskEntry? {
        glowMap[layout]?.let { return it }

        val lw = max(1f, layout.size.width + padPx * 2f)
        val lh = max(1f, layout.size.height + padPx * 2f)
        val s = min(GLOW_RASTER_SCALE, MAX_MASK_SIDE / max(lw, lh))
        val w = ceil(lw * s).toInt().coerceIn(1, MAX_MASK_SIDE.toInt())
        val h = ceil(lh * s).toInt().coerceIn(1, MAX_MASK_SIDE.toInt())

        val fullW = ceil(lw).toInt().coerceIn(1, MAX_GLOW_FULL_SIDE)
        val fullH = ceil(lh).toInt().coerceIn(1, MAX_GLOW_FULL_SIDE)
        val full = try {
            ImageBitmap(fullW, fullH, ImageBitmapConfig.Alpha8)
        } catch (_: OutOfMemoryError) {
            clear()
            return null
        } catch (_: RuntimeException) {
            return null
        }
        val bmp = try {
            rasterScope.draw(density, LayoutDirection.Ltr, Canvas(full), Size(fullW.toFloat(), fullH.toFloat())) {
                drawRect(color = Color.Transparent, blendMode = BlendMode.Clear)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(padPx, padPx),
                    brush = glowFill,
                    shadow = Shadow(color = Color.White, offset = Offset.Zero, blurRadius = blurRadius),
                )
            }

            val downsampled = ImageBitmap(w, h, ImageBitmapConfig.Alpha8)
            rasterScope.draw(density, LayoutDirection.Ltr, Canvas(downsampled), Size(w.toFloat(), h.toFloat())) {
                drawRect(color = Color.Transparent, blendMode = BlendMode.Clear)
                withTransform({ scale(s, s, Offset.Zero) }) {
                    drawImage(
                        image = full,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(fullW, fullH),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(fullW, fullH),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
            downsampled
        } catch (_: OutOfMemoryError) {
            clear()
            return null
        } catch (_: RuntimeException) {
            return null
        }
        val finalBmp = finalizeMask(bmp)
        val entry = MaskEntry(
            bitmap = finalBmp,
            scale = s,
            cachedShader = null,
            byteSize = finalBmp.asAndroidBitmap().allocationByteCount.toLong().coerceAtLeast(1L),
        )
        putEntry(glowMap, layout, entry)
        return entry
    }

    suspend fun prewarmLine(
        lineLayout: MeasuredLineLayout,
        density: Density,
        glowBlurPx: Float,
    ) {
        var mark = TimeSource.Monotonic.markNow()
        suspend fun yieldIfOverBudget() {
            if (mark.elapsedNow() >= PREWARM_FRAME_BUDGET) {
                withFrameNanos { }
                mark = TimeSource.Monotonic.markNow()
            }
        }
        suspend fun prewarmTrack(track: MeasuredTrackLayout, withGlow: Boolean): Boolean {
            for (box in track.boxes) {
                if (box.syllable.isGrowable && box.graphemes.isNotEmpty()) {
                    for (g in box.graphemes) {
                        if (!glyphMap.containsKey(g.textLayout)) {
                            if (obtainGlyph(g.textLayout, density) == null) return false
                            yieldIfOverBudget()
                        }
                        if (withGlow && !g.isSpace && !glowMap.containsKey(g.textLayout)) {
                            if (obtainGlow(g.textLayout, glowBlurPx, density) == null) return false
                            yieldIfOverBudget()
                        }
                    }
                } else if (box.textLayout != null && !glyphMap.containsKey(box.textLayout)) {
                    if (obtainGlyph(box.textLayout, density) == null) return false
                    yieldIfOverBudget()
                }
            }
            return true
        }
        if (!prewarmTrack(lineLayout.mainTrack, withGlow = true)) return
        if (!prewarmTrack(lineLayout.bgTrack, withGlow = false)) return
        if (!prewarmTrack(lineLayout.rubyTrack, withGlow = false)) return
        prewarmTrack(lineLayout.translitTrack, withGlow = false)
    }

    private fun putEntry(
        map: LinkedHashMap<TextLayoutResult, MaskEntry>,
        key: TextLayoutResult,
        entry: MaskEntry,
    ) {
        map.put(key, entry)?.let { previous ->
            cachedBytes = (cachedBytes - previous.byteSize).coerceAtLeast(0L)
        }
        cachedBytes += entry.byteSize
        evictIfNeeded()
    }

    private fun evictIfNeeded() {
        while (cachedBytes > maxCacheBytes) {
            val removed = removeOldest(glowMap) ?: removeOldest(glyphMap) ?: break
            cachedBytes = (cachedBytes - removed.byteSize).coerceAtLeast(0L)
        }
    }

    private fun removeOldest(map: LinkedHashMap<TextLayoutResult, MaskEntry>): MaskEntry? {
        val iterator = map.entries.iterator()
        if (!iterator.hasNext()) return null
        val entry = iterator.next().value
        iterator.remove()
        return entry
    }

    private fun finalizeMask(bmp: ImageBitmap): ImageBitmap {
        val src = bmp.asAndroidBitmap()
        if (!src.isMutable || src.isRecycled) return bmp
        val cfg = src.config ?: return bmp
        val copy = try {
            src.copy(cfg, false)
        } catch (_: OutOfMemoryError) {
            return bmp
        } ?: return bmp
        // Let Android release the mutable source and avoid ALPHA_8 prepareToDraw() on TV GPUs.
        return copy.asImageBitmap()
    }

    private companion object {
        const val MASK_RASTER_SCALE = 1.25f
        const val GLOW_RASTER_SCALE = 0.5f
        const val MAX_MASK_SIDE = 2048f
        const val MAX_GLOW_FULL_SIDE = 2048
        const val DEFAULT_MAX_CACHE_BYTES = 16L * 1024L * 1024L
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object Api33BitmapShader {
    fun createLinear(bitmap: Bitmap): Shader =
        BitmapShader(bitmap, AndroidTileMode.CLAMP, AndroidTileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
}

private fun ImageBitmap.filteredImageShader(): Shader? =
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Api33BitmapShader.createLinear(asAndroidBitmap())
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> null
        else -> BitmapShader(asAndroidBitmap(), AndroidTileMode.CLAMP, AndroidTileMode.CLAMP)
    }

internal fun DrawScope.drawMaskTinted(
    entry: YouLyMaskCache.MaskEntry,
    padPx: Float,
    filter: ColorFilter,
    alpha: Float = 1f,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val inv = 1f / entry.scale
    val padM = padPx * entry.scale
    withTransform({
        scale(inv, inv, Offset.Zero)
        translate(-padM, -padM)
    }) {
        drawImage(
            image = entry.bitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(entry.bitmap.width, entry.bitmap.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(entry.bitmap.width, entry.bitmap.height),
            alpha = alpha,
            colorFilter = filter,
            filterQuality = FilterQuality.Low,
            blendMode = blendMode,
        )
    }
}

internal fun DrawScope.drawMaskGradient(
    entry: YouLyMaskCache.MaskEntry,
    padPx: Float,
    leftX: Float,
    rightX: Float,
    c0: Color,
    c1: Color,
) {
    val inv = 1f / entry.scale
    val padM = padPx * entry.scale
    val safeRight = if (abs(rightX - leftX) < 0.01f) leftX + 1f else rightX
    val gradient = LinearGradientShader(
        from = Offset(leftX * entry.scale + padM, 0f),
        to = Offset(safeRight * entry.scale + padM, 0f),
        colors = listOf(c0, c1),
        colorStops = null,
        tileMode = TileMode.Clamp,
    )
    val maskShader = entry.cachedShader
    val size = Size(entry.bitmap.width.toFloat(), entry.bitmap.height.toFloat())
    withTransform({
        scale(inv, inv, Offset.Zero)
        translate(-padM, -padM)
    }) {
        if (maskShader != null) {
            val shader = CompositeShader(dst = maskShader, src = gradient, blendMode = BlendMode.SrcIn)
            drawRect(brush = ShaderBrush(shader), size = size)
        } else {
            val canvas = drawContext.canvas
            maskLayerPaint.alpha = 1f
            canvas.saveLayer(Rect(Offset.Zero, size), maskLayerPaint)
            try {
                drawImage(
                    image = entry.bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(entry.bitmap.width, entry.bitmap.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(entry.bitmap.width, entry.bitmap.height),
                    filterQuality = FilterQuality.Low,
                )
                drawRect(brush = ShaderBrush(gradient), size = size, blendMode = BlendMode.SrcIn)
            } finally {
                canvas.restore()
            }
        }
    }
}
