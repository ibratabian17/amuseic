package com.amuseic.app.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.amuseic.app.bridge.parseHexColor
import com.amuseic.app.bridge.resizedArtworkUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt

private val artworkSeedCache = LruCache<String, Int>(64)

private class QuantBucket(
    var count: Int = 0,
    var sumR: Long = 0L,
    var sumG: Long = 0L,
    var sumB: Long = 0L,
)

private data class ColorCluster(
    val r: Float,
    val g: Float,
    val b: Float,
    val count: Int,
)

/**
 * Extracts a Material 3 seed color from an album artwork [Bitmap] using:
 * 1. Stride-sampled 5-bit RGB histogram quantization
 * 2. Weighted k-means centroid refinement (up to 16 clusters)
 * 3. Material 3 hue-proportion + OKLCH chroma scoring (30-degree excited hue window)
 */
internal fun extractMaterial3SeedColor(bitmap: Bitmap): Color? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null

    val step = max(1, max(width, height) / 64)
    val buckets = HashMap<Int, QuantBucket>(256)
    val rowPixels = IntArray(width)

    var y = 0
    while (y < height) {
        bitmap.getPixels(rowPixels, 0, width, 0, y, width, 1)
        var x = 0
        while (x < width) {
            val pixel = rowPixels[x]
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha >= 200) {
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                val bucket = buckets.getOrPut(key) { QuantBucket() }
                bucket.count++
                bucket.sumR += r
                bucket.sumG += g
                bucket.sumB += b
            }
            x += step
        }
        y += step
    }

    if (buckets.isEmpty()) return null

    val bucketList = buckets.values.toList()
    val k = minOf(16, bucketList.size)
    val initialBuckets = bucketList.sortedByDescending { it.count }.take(k)

    val centR = FloatArray(k) { i -> initialBuckets[i].sumR.toFloat() / initialBuckets[i].count }
    val centG = FloatArray(k) { i -> initialBuckets[i].sumG.toFloat() / initialBuckets[i].count }
    val centB = FloatArray(k) { i -> initialBuckets[i].sumB.toFloat() / initialBuckets[i].count }

    val bucketMeanR = FloatArray(bucketList.size) { i -> bucketList[i].sumR.toFloat() / bucketList[i].count }
    val bucketMeanG = FloatArray(bucketList.size) { i -> bucketList[i].sumG.toFloat() / bucketList[i].count }
    val bucketMeanB = FloatArray(bucketList.size) { i -> bucketList[i].sumB.toFloat() / bucketList[i].count }
    val bucketCount = IntArray(bucketList.size) { i -> bucketList[i].count }

    val sumR = DoubleArray(k)
    val sumG = DoubleArray(k)
    val sumB = DoubleArray(k)
    val counts = IntArray(k)

    repeat(8) {
        sumR.fill(0.0)
        sumG.fill(0.0)
        sumB.fill(0.0)
        counts.fill(0)

        for (i in bucketList.indices) {
            val br = bucketMeanR[i]
            val bg = bucketMeanG[i]
            val bb = bucketMeanB[i]
            var bestIdx = 0
            var bestDist = Float.MAX_VALUE
            for (c in 0 until k) {
                val dr = br - centR[c]
                val dg = bg - centG[c]
                val db = bb - centB[c]
                val dist = dr * dr + dg * dg + db * db
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = c
                }
            }
            val w = bucketCount[i]
            sumR[bestIdx] += br * w
            sumG[bestIdx] += bg * w
            sumB[bestIdx] += bb * w
            counts[bestIdx] += w
        }

        for (c in 0 until k) {
            if (counts[c] > 0) {
                centR[c] = (sumR[c] / counts[c]).toFloat()
                centG[c] = (sumG[c] / counts[c]).toFloat()
                centB[c] = (sumB[c] / counts[c]).toFloat()
            }
        }
    }

    val clusters = ArrayList<ColorCluster>(k)
    for (c in 0 until k) {
        if (counts[c] > 0) {
            clusters.add(
                ColorCluster(
                    r = centR[c].coerceIn(0f, 255f),
                    g = centG[c].coerceIn(0f, 255f),
                    b = centB[c].coerceIn(0f, 255f),
                    count = counts[c],
                ),
            )
        }
    }
    if (clusters.isEmpty()) return null

    // Convert clusters to OKLCH and build 360-bin excited hue population histogram
    val colors = Array(clusters.size) { i ->
        Color(
            red = clusters[i].r / 255f,
            green = clusters[i].g / 255f,
            blue = clusters[i].b / 255f,
            alpha = 1f,
        )
    }
    val oklchList = Array(clusters.size) { i -> AmuseicColorMath.srgbToOklch(colors[i]) }
    val hueDegs = IntArray(clusters.size) { i ->
        val deg = ((oklchList[i][2] * 180.0 / PI) % 360.0 + 360.0) % 360.0
        deg.roundToInt() % 360
    }

    val huePopulation = DoubleArray(360)
    var totalChromatic = 0.0
    for (i in clusters.indices) {
        val l = oklchList[i][0]
        val c = oklchList[i][1]
        if (c >= 0.045 && l in 0.12..0.92) {
            huePopulation[hueDegs[i]] += clusters[i].count.toDouble()
            totalChromatic += clusters[i].count.toDouble()
        }
    }

    // Monochrome / grayscale cover fallback: pick the largest cluster
    if (totalChromatic <= 0.0) {
        val largestIdx = clusters.indices.maxByOrNull { clusters[it].count } ?: 0
        return colors[largestIdx]
    }

    // Material 3 Score: 30-degree hue window proportion (70%) + OKLCH chroma preference
    var bestScore = Double.NEGATIVE_INFINITY
    var bestIdx = 0
    val targetChroma = 0.15

    for (i in clusters.indices) {
        val l = oklchList[i][0]
        val c = oklchList[i][1]
        val hue = hueDegs[i]

        var excitedPop = 0.0
        for (d in -15..15) {
            excitedPop += huePopulation[(hue + d + 360) % 360]
        }
        val proportionScore = (excitedPop / totalChromatic) * 100.0 * 0.70

        val chromaWeight = if (c < targetChroma) 0.1 else 0.3
        val chromaScore = (c - targetChroma) * 300.0 * chromaWeight

        var penalty = 0.0
        if (c < 0.045) penalty += 50.0
        if (l < 0.15 || l > 0.90) penalty += 20.0

        val score = proportionScore + chromaScore - penalty
        if (score > bestScore) {
            bestScore = score
            bestIdx = i
        }
    }

    return colors[bestIdx]
}

@Composable
fun rememberArtworkSeedColor(
    artworkUrl: String?,
    fallbackBgHex: String?,
    enabled: Boolean,
): Color? {
    val context = LocalContext.current
    val normalizedUrl = artworkUrl?.trim().orEmpty()
    val normalizedFallback = fallbackBgHex?.trim().orEmpty()
    val cacheKey = remember(normalizedUrl, normalizedFallback) {
        when {
            normalizedUrl.isNotEmpty() -> normalizedUrl
            normalizedFallback.isNotEmpty() -> "hex:$normalizedFallback"
            else -> ""
        }
    }

    var seedColor by remember(cacheKey, enabled) {
        mutableStateOf(
            if (enabled && cacheKey.isNotEmpty()) {
                artworkSeedCache.get(cacheKey)?.let { Color(it) }
            } else {
                null
            },
        )
    }

    LaunchedEffect(cacheKey, enabled) {
        if (!enabled || cacheKey.isEmpty()) {
            seedColor = null
            return@LaunchedEffect
        }

        artworkSeedCache.get(cacheKey)?.let { cached ->
            seedColor = Color(cached)
            return@LaunchedEffect
        }

        var extracted: Color? = null
        if (normalizedUrl.isNotEmpty()) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(resizedArtworkUrl(normalizedUrl, 128))
                    .size(96)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val bitmap = (result as? SuccessResult)?.drawable
                    ?.let { it as? BitmapDrawable }
                    ?.bitmap
                if (bitmap != null) {
                    extracted = withContext(Dispatchers.Default) {
                        extractMaterial3SeedColor(bitmap)
                    }
                }
            } catch (_: Throwable) {
                extracted = null
            }
        }

        val resolved = extracted
            ?: normalizedFallback.takeIf { it.isNotEmpty() }?.let { hex ->
                parseHexColor(hex, Color.Transparent).takeIf { it != Color.Transparent }
            }

        if (resolved != null) {
            artworkSeedCache.put(cacheKey, resolved.toArgb())
        }
        seedColor = resolved
    }

    return if (enabled) seedColor else null
}
