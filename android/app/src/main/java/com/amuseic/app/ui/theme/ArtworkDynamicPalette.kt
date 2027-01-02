package com.amuseic.app.ui.theme

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.material3.ColorScheme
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
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val artworkSeedCache = LruCache<String, Int>(64)

/**
 * Extracts a Material 3 seed color from an album artwork [Bitmap] using Google's official
 * Material Color Utilities pipeline:
 * 1. Downscale to <= 128x128 ARGB pixels
 * 2. QuantizerCelebi (Wu quantizer + WsMeans in CIE Lab)
 * 3. Score.score (HCT hue-proportion + chroma scoring)
 */
internal fun extractMaterial3SeedColor(bitmap: Bitmap): Color? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null

    val scaled = if (width > 128 || height > 128) {
        val ratio = 128f / maxOf(width, height)
        Bitmap.createScaledBitmap(
            bitmap,
            (width * ratio).toInt().coerceAtLeast(1),
            (height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    } else {
        bitmap
    }

    val pixels = IntArray(scaled.width * scaled.height)
    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
    if (scaled !== bitmap) {
        scaled.recycle()
    }

    val quantized = QuantizerCelebi.quantize(pixels, 128)
    if (quantized.isEmpty()) return null

    val ranked = Score.score(quantized)
    val seedArgb = ranked.firstOrNull() ?: return null
    return Color(seedArgb)
}

/**
 * Generates an Material 3 [ColorScheme] from [seedColor] using HCT + [SchemeTonalSpot]
 * from Google's Material Color Utilities.
 */
internal fun material3SeedColorScheme(
    seedColor: Color,
    isDark: Boolean,
    increasedContrast: Boolean = false,
    baseScheme: ColorScheme,
): ColorScheme {
    val contrastLevel = if (increasedContrast) 0.5 else 0.0
    val scheme = SchemeTonalSpot(
        sourceColorHct = Hct.fromInt(seedColor.toArgb()),
        isDark = isDark,
        contrastLevel = contrastLevel,
    )
    return baseScheme.copy(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
    )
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

    var seedColor by remember(enabled) {
        mutableStateOf(
            if (enabled && cacheKey.isNotEmpty()) {
                artworkSeedCache.get(cacheKey)?.let { Color(it) }
            } else {
                null
            },
        )
    }

    LaunchedEffect(cacheKey, enabled) {
        if (!enabled) {
            seedColor = null
            return@LaunchedEffect
        }
        if (cacheKey.isEmpty()) {
            delay(150)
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
                    .size(128)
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
