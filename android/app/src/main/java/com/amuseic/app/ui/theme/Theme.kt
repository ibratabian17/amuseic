package com.amuseic.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amuseic.app.R
import com.amuseic.app.bridge.parseHexColor
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class AmuseicAccentPreset(
    val key: String,
    val label: String,
    val dark: Color,
    val darkHighContrast: Color,
    val light: Color,
    val lightHighContrast: Color,
) {
    Blue("blue", "Blue", Color(0xFF0A84FF), Color(0xFF409CFF), Color(0xFF007AFF), Color(0xFF0040DD)),
    Pink("pink", "Pink", Color(0xFFFA2D48), Color(0xFFFF5C72), Color(0xFFFA233B), Color(0xFFD60024)),
    Purple("purple", "Purple", Color(0xFFBF5AF2), Color(0xFFDA8FFF), Color(0xFFAF52DE), Color(0xFF8944AB)),
    Orange("orange", "Orange", Color(0xFFFF9F0A), Color(0xFFFFB340), Color(0xFFFF9500), Color(0xFFC93400)),
    Green("green", "Green", Color(0xFF30D158), Color(0xFF30DB5B), Color(0xFF28B84C), Color(0xFF1F7A35)),
    Teal("teal", "Teal", Color(0xFF40C8E0), Color(0xFF70D7FF), Color(0xFF22A3BA), Color(0xFF0071A4));

    fun resolve(isDark: Boolean, increasedContrast: Boolean): Color = when {
        isDark && increasedContrast -> darkHighContrast
        isDark -> dark
        increasedContrast -> lightHighContrast
        else -> light
    }

    companion object {
        fun fromKey(key: String): AmuseicAccentPreset =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: Blue
    }
}

@Immutable
data class AmuseicColors(
    val isDark: Boolean,
    val increasedContrast: Boolean,
    val accentPreset: AmuseicAccentPreset,
    val pageBg: Color,
    val shelfBg: Color,
    val sidebarSurface: Color,
    val tertiarySurface: Color,
    val surfaceLow: Color,
    val surfaceMid: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val navigationBorderColor: Color,
    val playerBackground: Color,
    val glassMaterialBackground: Color,
    val glassMaterialInnerStroke: Color,
    val systemPrimary: Color,
    val systemSecondary: Color,
    val systemTertiary: Color,
    val systemQuaternary: Color,
    val systemQuinary: Color,
    val tertiaryFill: Color,
    val quaternaryFill: Color,
    val navActiveIndicator: Color,
    val accent: Color,
    val accentPressed: Color,
    val favoriteColor: Color,
    val destructiveColor: Color,
    val playerMissingArtworkBg: Color,
    val playerMissingArtworkIcon: Color,
    val mobileHeaderBtnBg: Color,
    val mobileHeaderBtnBorder: Color,
    val mobileTabBarBg: Color,
    val mobileMiniPlayerBg: Color,
)

fun buildAmuseicColors(
    isDark: Boolean,
    accentPreset: AmuseicAccentPreset,
    increasedContrast: Boolean,
    accentOverride: Color? = null,
): AmuseicColors {
    val accent = accentOverride ?: accentPreset.resolve(isDark, increasedContrast)
    val accentPressed = if (isDark) {
        lerp(accent, Color.White, 0.16f)
    } else {
        lerp(accent, Color.Black, 0.14f)
    }

    return if (isDark) {
        val pageBg = lerp(Color(0xFF0D0D10), accent, 0.035f)
        val surfaceLow = lerp(Color(0xFF151519), accent, 0.055f)
        val surfaceMid = lerp(Color(0xFF1C1C22), accent, 0.075f)
        val surfaceHigh = lerp(Color(0xFF25252D), accent, 0.095f)
        val surfaceHighest = lerp(Color(0xFF2F2F39), accent, 0.115f)
        val accentContainer = lerp(Color(0xFF1E1E24), accent, 0.30f)
        val onAccentContainer = lerp(accent, Color.White, 0.78f)
        val secondaryContainer = lerp(Color(0xFF24242C), accent, 0.16f)
        val onSecondaryContainer = lerp(Color(0xFFE6E6EE), accent, 0.14f)

        AmuseicColors(
            isDark = true,
            increasedContrast = increasedContrast,
            accentPreset = accentPreset,
            pageBg = pageBg,
            shelfBg = surfaceMid,
            sidebarSurface = surfaceLow,
            tertiarySurface = surfaceHigh,
            surfaceLow = surfaceLow,
            surfaceMid = surfaceMid,
            surfaceHigh = surfaceHigh,
            surfaceHighest = surfaceHighest,
            accentContainer = accentContainer,
            onAccentContainer = onAccentContainer,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            navigationBorderColor = if (increasedContrast) Color(0x4DFFFFFF) else Color(0x1FFFFFFF),
            playerBackground = surfaceHigh,
            glassMaterialBackground = surfaceHigh,
            glassMaterialInnerStroke = if (increasedContrast) Color(0x4DFFFFFF) else Color(0x1AFFFFFF),
            systemPrimary = Color(0xFFF6F6FA),
            systemSecondary = if (increasedContrast) Color(0xD9FFFFFF) else Color(0xB3E2E2EC),
            systemTertiary = if (increasedContrast) Color(0x99FFFFFF) else Color(0x66D6D6E4),
            systemQuaternary = Color(0x2E7E7E8F),
            systemQuinary = Color(0x1F7E7E8F),
            tertiaryFill = surfaceHigh,
            quaternaryFill = surfaceMid,
            navActiveIndicator = accentContainer,
            accent = accent,
            accentPressed = accentPressed,
            favoriteColor = if (increasedContrast) Color(0xFFFFE033) else Color(0xFFFFCC00),
            destructiveColor = if (increasedContrast) Color(0xFFFF6961) else Color(0xFFFF453A),
            playerMissingArtworkBg = surfaceHigh,
            playerMissingArtworkIcon = Color(0xFF7B7B88),
            mobileHeaderBtnBg = surfaceHigh,
            mobileHeaderBtnBorder = Color.Transparent,
            mobileTabBarBg = surfaceHigh,
            mobileMiniPlayerBg = surfaceHighest,
        )
    } else {
        val pageBg = lerp(Color(0xFFFBFBFD), accent, 0.025f)
        val surfaceLow = lerp(Color(0xFFF4F4F8), accent, 0.045f)
        val surfaceMid = lerp(Color(0xFFECECF2), accent, 0.065f)
        val surfaceHigh = lerp(Color(0xFFE3E3EC), accent, 0.085f)
        val surfaceHighest = lerp(Color(0xFFD9D9E5), accent, 0.105f)
        val accentContainer = lerp(Color.White, accent, 0.17f)
        val onAccentContainer = lerp(accent, Color.Black, 0.42f)
        val secondaryContainer = lerp(Color(0xFFE8E8F0), accent, 0.12f)
        val onSecondaryContainer = lerp(Color(0xFF1A1A22), accent, 0.18f)

        AmuseicColors(
            isDark = false,
            increasedContrast = increasedContrast,
            accentPreset = accentPreset,
            pageBg = pageBg,
            shelfBg = surfaceMid,
            sidebarSurface = surfaceLow,
            tertiarySurface = surfaceHigh,
            surfaceLow = surfaceLow,
            surfaceMid = surfaceMid,
            surfaceHigh = surfaceHigh,
            surfaceHighest = surfaceHighest,
            accentContainer = accentContainer,
            onAccentContainer = onAccentContainer,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            navigationBorderColor = if (increasedContrast) Color(0x3D000000) else Color(0x17000000),
            playerBackground = surfaceLow,
            glassMaterialBackground = surfaceLow,
            glassMaterialInnerStroke = if (increasedContrast) Color(0x33000000) else Color(0x12000000),
            systemPrimary = Color(0xFF121218),
            systemSecondary = if (increasedContrast) Color(0xCC121218) else Color(0xA63C3C48),
            systemTertiary = if (increasedContrast) Color(0x99121218) else Color(0x664A4A58),
            systemQuaternary = Color(0x17747488),
            systemQuinary = Color(0x0F747488),
            tertiaryFill = surfaceHigh,
            quaternaryFill = surfaceMid,
            navActiveIndicator = accentContainer,
            accent = accent,
            accentPressed = accentPressed,
            favoriteColor = if (increasedContrast) Color(0xFFCA8A04) else Color(0xFFE5A800),
            destructiveColor = if (increasedContrast) Color(0xFFD70015) else Color(0xFFFF3B30),
            playerMissingArtworkBg = surfaceHigh,
            playerMissingArtworkIcon = Color(0xFF8E8E9B),
            mobileHeaderBtnBg = surfaceHigh,
            mobileHeaderBtnBorder = Color.Transparent,
            mobileTabBarBg = surfaceLow,
            mobileMiniPlayerBg = surfaceMid,
        )
    }
}

val LocalAmuseicColors = staticCompositionLocalOf {
    buildAmuseicColors(
        isDark = true,
        accentPreset = AmuseicAccentPreset.Blue,
        increasedContrast = false,
    )
}

@OptIn(ExperimentalTextApi::class)
val InterFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.ExtraBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
    Font(
        resId = R.font.inter_italic_variable,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
)

val AmuseicTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.9).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 33.sp,
        lineHeight = 39.sp,
        letterSpacing = (-0.8).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.35).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.05.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp,
    ),
)

private val AmuseicShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

// Exact OKLCH ambient page background adaptation ported from `Theme.qml`.
object AmuseicColorMath {
    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val v = c.coerceIn(0.0, 1.0)
        return if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1.0 / 2.4) - 0.055
    }

    private fun linearLuminance(color: Color): Double =
        0.2126 * srgbToLinear(color.red.toDouble()) +
            0.7152 * srgbToLinear(color.green.toDouble()) +
            0.0722 * srgbToLinear(color.blue.toDouble())

    private fun srgbToOklch(color: Color): DoubleArray {
        val r = srgbToLinear(color.red.toDouble())
        val g = srgbToLinear(color.green.toDouble())
        val b = srgbToLinear(color.blue.toDouble())

        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)

        val okL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s

        val okC = sqrt(okA * okA + okB * okB)
        val okH = atan2(okB, okA)
        return doubleArrayOf(okL, okC, okH)
    }

    private fun oklchToSrgb(okL: Double, okC: Double, okH: Double): Color {
        val a = okC * cos(okH)
        val b = okC * sin(okH)

        val l = okL + 0.3963377774 * a + 0.2158037573 * b
        val m = okL - 0.1055613458 * a - 0.0638541728 * b
        val s = okL - 0.0894841775 * a - 1.2914855480 * b

        val l3 = l * l * l
        val m3 = m * m * m
        val s3 = s * s * s

        val r = 4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3
        val g = -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3
        val bl = -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3

        return Color(
            red = linearToSrgb(r).toFloat(),
            green = linearToSrgb(g).toFloat(),
            blue = linearToSrgb(bl).toFloat(),
            alpha = 1f,
        )
    }

    fun adaptedPageBg(rawHex: String, isDark: Boolean): Color? {
        if (rawHex.isBlank()) return null
        val raw = parseHexColor(rawHex, Color.Transparent)
        if (raw == Color.Transparent) return null
        val lch = srgbToOklch(raw)
        var okL = lch[0]
        var okC = lch[1]
        val okH = lch[2]

        if (isDark) {
            okL = okL.coerceIn(0.16, 0.28)
            okC = min(okC, 0.12)
            return oklchToSrgb(okL, okC, okH)
        } else {
            val rawLum = linearLuminance(raw)
            val rawDark = rawLum < 0.43
            if (okC > 0.13) {
                okC = 0.13 + (okC - 0.13) * 0.25
            }
            var adjusted = oklchToSrgb(okL, okC, okH)
            if (rawDark && linearLuminance(adjusted) > 0.15) {
                okL = max(0.14, okL - 0.08)
                adjusted = oklchToSrgb(okL, okC, okH)
            }
            return adjusted
        }
    }

    fun adaptedIsDark(color: Color): Boolean = linearLuminance(color) < 0.43
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmuseicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentPreset: String = "blue",
    increasedContrast: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val preset = remember(accentPreset) { AmuseicAccentPreset.fromKey(accentPreset) }

    val dynamicScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }

    val amuseicColors = remember(darkTheme, preset, increasedContrast, dynamicScheme) {
        buildAmuseicColors(
            isDark = darkTheme,
            accentPreset = preset,
            increasedContrast = increasedContrast,
            accentOverride = dynamicScheme?.primary,
        )
    }

    val colorScheme = remember(amuseicColors, dynamicScheme) {
        if (dynamicScheme != null) {
            dynamicScheme
        } else if (amuseicColors.isDark) {
            darkColorScheme(
                primary = amuseicColors.accent,
                onPrimary = Color.White,
                primaryContainer = amuseicColors.accentContainer,
                onPrimaryContainer = amuseicColors.onAccentContainer,
                secondary = amuseicColors.systemSecondary,
                onSecondary = amuseicColors.pageBg,
                secondaryContainer = amuseicColors.secondaryContainer,
                onSecondaryContainer = amuseicColors.onSecondaryContainer,
                tertiary = lerp(amuseicColors.accent, Color(0xFFFF9F0A), 0.35f),
                onTertiary = Color.White,
                tertiaryContainer = lerp(amuseicColors.surfaceHigh, Color(0xFFFF9F0A), 0.22f),
                onTertiaryContainer = Color(0xFFFFE4B8),
                background = amuseicColors.pageBg,
                onBackground = amuseicColors.systemPrimary,
                surface = amuseicColors.pageBg,
                onSurface = amuseicColors.systemPrimary,
                surfaceVariant = amuseicColors.surfaceMid,
                onSurfaceVariant = amuseicColors.systemSecondary,
                surfaceContainerLowest = amuseicColors.pageBg,
                surfaceContainerLow = amuseicColors.surfaceLow,
                surfaceContainer = amuseicColors.surfaceMid,
                surfaceContainerHigh = amuseicColors.surfaceHigh,
                surfaceContainerHighest = amuseicColors.surfaceHighest,
                outline = amuseicColors.glassMaterialInnerStroke,
                outlineVariant = amuseicColors.navigationBorderColor,
                error = amuseicColors.destructiveColor,
                onError = Color.White,
            )
        } else {
            lightColorScheme(
                primary = amuseicColors.accent,
                onPrimary = Color.White,
                primaryContainer = amuseicColors.accentContainer,
                onPrimaryContainer = amuseicColors.onAccentContainer,
                secondary = amuseicColors.systemSecondary,
                onSecondary = Color.White,
                secondaryContainer = amuseicColors.secondaryContainer,
                onSecondaryContainer = amuseicColors.onSecondaryContainer,
                tertiary = lerp(amuseicColors.accent, Color(0xFFFF9500), 0.35f),
                onTertiary = Color.White,
                tertiaryContainer = lerp(Color.White, Color(0xFFFF9500), 0.16f),
                onTertiaryContainer = Color(0xFF4A2500),
                background = amuseicColors.pageBg,
                onBackground = amuseicColors.systemPrimary,
                surface = amuseicColors.pageBg,
                onSurface = amuseicColors.systemPrimary,
                surfaceVariant = amuseicColors.surfaceMid,
                onSurfaceVariant = amuseicColors.systemSecondary,
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = amuseicColors.surfaceLow,
                surfaceContainer = amuseicColors.surfaceMid,
                surfaceContainerHigh = amuseicColors.surfaceHigh,
                surfaceContainerHighest = amuseicColors.surfaceHighest,
                outline = amuseicColors.glassMaterialInnerStroke,
                outlineVariant = amuseicColors.navigationBorderColor,
                error = amuseicColors.destructiveColor,
                onError = Color.White,
            )
        }
    }

    CompositionLocalProvider(LocalAmuseicColors provides amuseicColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = AmuseicTypography,
            motionScheme = MotionScheme.expressive(),
            shapes = AmuseicShapes,
            content = content,
        )
    }
}
