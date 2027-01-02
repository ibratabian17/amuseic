package com.amuseic.app.tv

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.darkColorScheme as m3DarkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme as m3LightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import com.amuseic.app.ui.theme.AmuseicAccentPreset
import com.amuseic.app.ui.theme.AmuseicTheme
import com.amuseic.app.ui.theme.material3SeedColorScheme
import com.amuseic.app.ui.theme.InterFontFamily
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.theme.buildAmuseicColors

internal object TvMetrics {
    val RailCollapsedWidth = 80.dp
    val ScreenHorizontalPadding = 48.dp
    val ScreenVerticalPadding = 28.dp
    val ShelfVerticalSpacing = 28.dp
    val CardHorizontalSpacing = 20.dp
    val SquareCardWidth = 152.dp
    val WideCardWidth = 252.dp
    val DetailCoverSize = 256.dp
    val LeftPaneWidth = 224.dp
}

internal object TvShapes {
    val Card = RoundedCornerShape(16.dp)
    val CardFocused = RoundedCornerShape(22.dp)
    val WideCard = RoundedCornerShape(16.dp)
    val Hero = RoundedCornerShape(24.dp)
    val HeroFocused = RoundedCornerShape(28.dp)
    val ListItem = RoundedCornerShape(14.dp)
    val ListItemFocused = RoundedCornerShape(18.dp)
    val Control = RoundedCornerShape(16.dp)
    val ButtonFocused = RoundedCornerShape(14.dp)
    val Dialog = RoundedCornerShape(28.dp)
    val Pill = CircleShape
}

@Immutable
internal data class TvPalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceLowest: Color,
    val surfaceLow: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val focusContainer: Color,
    val onFocusContainer: Color,
    val focusBorder: Color,
    val focusGlow: Color,
    val outline: Color,
    val error: Color,
    val onError: Color,
    val scrimStrong: Color,
    val scrimSoft: Color,
)

internal val LocalTvPalette = staticCompositionLocalOf {
    TvPalette(
        isDark = true,
        background = Color(0xFF0F0F0F),
        surfaceLowest = Color(0xFF0A0A0A),
        surfaceLow = Color(0xFF161616),
        surface = Color(0xFF1E1E1E),
        surfaceHigh = Color(0xFF272727),
        surfaceHighest = Color(0xFF333333),
        onSurface = Color(0xFFF5F5F5),
        onSurfaceVariant = Color(0xB3FFFFFF),
        primary = Color(0xFFFFFFFF),
        onPrimary = Color(0xFF0F0F0F),
        primaryContainer = Color(0x26FFFFFF),
        onPrimaryContainer = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF272727),
        onSecondaryContainer = Color(0xFFEAEAEA),
        focusContainer = Color(0xFFFFFFFF),
        onFocusContainer = Color(0xFF0F0F0F),
        focusBorder = Color(0xFFFFFFFF),
        focusGlow = Color(0x33FFFFFF),
        outline = Color(0x26FFFFFF),
        error = Color(0xFFFF453A),
        onError = Color.White,
        scrimStrong = Color(0xEB080808),
        scrimSoft = Color(0x8A080808),
    )
}

private val TvExpressiveTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.6).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.15).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.05.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.05.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.35.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    ),
)

/**
 * Leanback-style focus pivot: keeps the focused item comfortably centered (~36% from leading/top
 * edge, or dead-center for large items) instead of hugging the viewport edge/corner.
 */
@OptIn(ExperimentalFoundationApi::class)
internal object TvPivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        if (containerSize <= 0f) return 0f
        val targetPosition = if (size >= containerSize * 0.65f) {
            (containerSize - size) * 0.5f
        } else {
            containerSize * 0.36f
        }
        val trailingBound = containerSize - size
        val clampedTarget = targetPosition.coerceIn(0f, trailingBound.coerceAtLeast(0f))
        return offset - clampedTarget
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun TvAmuseicTheme(
    colorMode: String = "dark",
    accentPreset: String = "blue",
    dynamicColor: Boolean = false,
    increasedContrast: Boolean = false,
    reducedMotion: Boolean = false,
    artworkSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (colorMode.lowercase()) {
        "light" -> false
        "auto" -> systemDark
        else -> true
    }

    val dynamicScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }

    val artworkScheme = remember(artworkSeedColor, isDark, increasedContrast) {
        artworkSeedColor?.let { seed ->
            material3SeedColorScheme(
                seedColor = seed,
                isDark = isDark,
                increasedContrast = increasedContrast,
                baseScheme = if (isDark) m3DarkColorScheme() else m3LightColorScheme(),
            )
        }
    }
    val effectiveDynamicScheme = artworkScheme ?: dynamicScheme

    val preset = remember(accentPreset) { AmuseicAccentPreset.fromKey(accentPreset) }
    val tokens = remember(preset, isDark, increasedContrast, effectiveDynamicScheme) {
        buildAmuseicColors(
            isDark = isDark,
            accentPreset = preset,
            increasedContrast = increasedContrast,
            accentOverride = effectiveDynamicScheme?.primary,
            dynamicScheme = effectiveDynamicScheme,
        )
    }

    val palette = remember(tokens, effectiveDynamicScheme, isDark, increasedContrast) {
        if (effectiveDynamicScheme != null) {
            TvPalette(
                isDark = isDark,
                background = effectiveDynamicScheme.background,
                surfaceLowest = effectiveDynamicScheme.surfaceContainerLowest,
                surfaceLow = effectiveDynamicScheme.surfaceContainerLow,
                surface = effectiveDynamicScheme.surfaceContainer,
                surfaceHigh = effectiveDynamicScheme.surfaceContainerHigh,
                surfaceHighest = effectiveDynamicScheme.surfaceContainerHighest,
                onSurface = effectiveDynamicScheme.onSurface,
                onSurfaceVariant = effectiveDynamicScheme.onSurfaceVariant,
                primary = effectiveDynamicScheme.primary,
                onPrimary = effectiveDynamicScheme.onPrimary,
                primaryContainer = effectiveDynamicScheme.primaryContainer,
                onPrimaryContainer = effectiveDynamicScheme.onPrimaryContainer,
                secondaryContainer = effectiveDynamicScheme.secondaryContainer,
                onSecondaryContainer = effectiveDynamicScheme.onSecondaryContainer,
                focusContainer = effectiveDynamicScheme.inverseSurface,
                onFocusContainer = effectiveDynamicScheme.inverseOnSurface,
                focusBorder = if (isDark) effectiveDynamicScheme.inverseSurface else effectiveDynamicScheme.primary,
                focusGlow = effectiveDynamicScheme.primary.copy(alpha = if (isDark) 0.34f else 0.24f),
                outline = if (increasedContrast) effectiveDynamicScheme.outline else effectiveDynamicScheme.outlineVariant,
                error = effectiveDynamicScheme.error,
                onError = effectiveDynamicScheme.onError,
                scrimStrong = if (isDark) Color(0xEB07070B) else Color(0xD90E0E14),
                scrimSoft = if (isDark) Color(0x8A07070B) else Color(0x660E0E14),
            )
        } else if (isDark) {
            val tint = tokens.accent
            TvPalette(
                isDark = true,
                background = lerp(Color(0xFF0E0F13), tint, 0.03f),
                surfaceLowest = lerp(Color(0xFF090A0D), tint, 0.02f),
                surfaceLow = lerp(Color(0xFF15161C), tint, 0.045f),
                surface = lerp(Color(0xFF1D1F27), tint, 0.06f),
                surfaceHigh = lerp(Color(0xFF262933), tint, 0.075f),
                surfaceHighest = lerp(Color(0xFF323542), tint, 0.09f),
                onSurface = Color(0xFFF6F6FA),
                onSurfaceVariant = Color(0xBDFFFFFF),
                primary = tokens.accent,
                onPrimary = Color.White,
                primaryContainer = tokens.accentContainer,
                onPrimaryContainer = tokens.onAccentContainer,
                secondaryContainer = lerp(Color(0xFF252832), tint, 0.12f),
                onSecondaryContainer = Color(0xFFEFEFF5),
                focusContainer = Color(0xFFF7F7FC),
                onFocusContainer = Color(0xFF0E0F13),
                focusBorder = Color(0xFFF7F7FC),
                focusGlow = tokens.accent.copy(alpha = if (increasedContrast) 0.44f else 0.34f),
                outline = if (increasedContrast) Color(0x4DFFFFFF) else Color(0x28FFFFFF),
                error = tokens.destructiveColor,
                onError = Color.White,
                scrimStrong = Color(0xEB07080B),
                scrimSoft = Color(0x8A07080B),
            )
        } else {
            TvPalette(
                isDark = false,
                background = tokens.pageBg,
                surfaceLowest = Color.White,
                surfaceLow = tokens.surfaceLow,
                surface = tokens.surfaceMid,
                surfaceHigh = tokens.surfaceHigh,
                surfaceHighest = tokens.surfaceHighest,
                onSurface = tokens.systemPrimary,
                onSurfaceVariant = tokens.systemSecondary,
                primary = tokens.accent,
                onPrimary = Color.White,
                primaryContainer = tokens.accentContainer,
                onPrimaryContainer = tokens.onAccentContainer,
                secondaryContainer = tokens.secondaryContainer,
                onSecondaryContainer = tokens.onSecondaryContainer,
                focusContainer = Color(0xFF181922),
                onFocusContainer = Color(0xFFF8F8FC),
                focusBorder = tokens.accent,
                focusGlow = tokens.accent.copy(alpha = 0.26f),
                outline = tokens.navigationBorderColor,
                error = tokens.destructiveColor,
                onError = Color.White,
                scrimStrong = Color(0xD90E0E14),
                scrimSoft = Color(0x6B0E0E14),
            )
        }
    }

    val tvColorScheme = remember(palette) {
        if (palette.isDark) {
            darkColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.onPrimaryContainer,
                secondary = palette.onSurfaceVariant,
                onSecondary = palette.background,
                secondaryContainer = palette.secondaryContainer,
                onSecondaryContainer = palette.onSecondaryContainer,
                background = palette.background,
                onBackground = palette.onSurface,
                surface = palette.surfaceLow,
                onSurface = palette.onSurface,
                surfaceVariant = palette.surface,
                onSurfaceVariant = palette.onSurfaceVariant,
                border = palette.outline,
                inverseSurface = palette.focusContainer,
                inverseOnSurface = palette.onFocusContainer,
                error = palette.error,
                onError = palette.onError,
            )
        } else {
            lightColorScheme(
                primary = palette.primary,
                onPrimary = palette.onPrimary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.onPrimaryContainer,
                secondary = palette.onSurfaceVariant,
                onSecondary = Color.White,
                secondaryContainer = palette.secondaryContainer,
                onSecondaryContainer = palette.onSecondaryContainer,
                background = palette.background,
                onBackground = palette.onSurface,
                surface = palette.surfaceLow,
                onSurface = palette.onSurface,
                surfaceVariant = palette.surface,
                onSurfaceVariant = palette.onSurfaceVariant,
                border = palette.outline,
                inverseSurface = palette.focusContainer,
                inverseOnSurface = palette.onFocusContainer,
                error = palette.error,
                onError = palette.onError,
            )
        }
    }

    // Wrap mobile AmuseicTheme outside TV MaterialTheme so reused native player components
    // (LyricsView, YouLyShaderBackground, ExpressiveLoadingIndicator) resolve M3E tokens cleanly.
    AmuseicTheme(
        darkTheme = isDark,
        accentPreset = accentPreset,
        increasedContrast = increasedContrast,
        dynamicColor = dynamicColor,
        reducedMotion = reducedMotion,
        artworkSeedColor = artworkSeedColor,
    ) {
        CompositionLocalProvider(
            LocalTvPalette provides palette,
            LocalIsTv provides true,
            LocalBringIntoViewSpec provides TvPivotBringIntoViewSpec,
        ) {
            MaterialTheme(
                colorScheme = tvColorScheme,
                typography = TvExpressiveTypography,
                content = content,
            )
        }
    }
}
