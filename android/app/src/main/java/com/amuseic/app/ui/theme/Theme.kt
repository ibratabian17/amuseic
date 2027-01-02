package com.amuseic.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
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
    dynamicScheme: ColorScheme? = null,
): AmuseicColors {
    if (dynamicScheme != null) {
        val accent = dynamicScheme.primary
        val accentPressed = if (isDark) {
            lerp(accent, Color.White, 0.16f)
        } else {
            lerp(accent, Color.Black, 0.14f)
        }
        val border = if (increasedContrast) dynamicScheme.outline else dynamicScheme.outlineVariant
        return AmuseicColors(
            isDark = isDark,
            increasedContrast = increasedContrast,
            accentPreset = accentPreset,
            pageBg = dynamicScheme.background,
            shelfBg = dynamicScheme.surfaceContainer,
            sidebarSurface = dynamicScheme.surfaceContainerLow,
            tertiarySurface = dynamicScheme.surfaceContainerHigh,
            surfaceLow = dynamicScheme.surfaceContainerLow,
            surfaceMid = dynamicScheme.surfaceContainer,
            surfaceHigh = dynamicScheme.surfaceContainerHigh,
            surfaceHighest = dynamicScheme.surfaceContainerHighest,
            accentContainer = dynamicScheme.primaryContainer,
            onAccentContainer = dynamicScheme.onPrimaryContainer,
            secondaryContainer = dynamicScheme.secondaryContainer,
            onSecondaryContainer = dynamicScheme.onSecondaryContainer,
            navigationBorderColor = border,
            playerBackground = dynamicScheme.surfaceContainerHigh,
            glassMaterialBackground = dynamicScheme.surfaceContainerHigh,
            glassMaterialInnerStroke = border,
            systemPrimary = dynamicScheme.onSurface,
            systemSecondary = dynamicScheme.onSurfaceVariant,
            systemTertiary = dynamicScheme.onSurfaceVariant.copy(alpha = 0.65f),
            systemQuaternary = dynamicScheme.outlineVariant.copy(alpha = 0.45f),
            systemQuinary = dynamicScheme.outlineVariant.copy(alpha = 0.28f),
            tertiaryFill = dynamicScheme.surfaceContainerHigh,
            quaternaryFill = dynamicScheme.surfaceContainer,
            navActiveIndicator = dynamicScheme.secondaryContainer,
            accent = accent,
            accentPressed = accentPressed,
            favoriteColor = if (isDark) {
                if (increasedContrast) Color(0xFFFFE033) else Color(0xFFFFCC00)
            } else {
                if (increasedContrast) Color(0xFFCA8A04) else Color(0xFFE5A800)
            },
            destructiveColor = dynamicScheme.error,
            playerMissingArtworkBg = dynamicScheme.surfaceContainerHigh,
            playerMissingArtworkIcon = dynamicScheme.onSurfaceVariant,
            mobileHeaderBtnBg = dynamicScheme.surfaceContainerHigh,
            mobileHeaderBtnBorder = Color.Transparent,
            mobileTabBarBg = if (isDark) dynamicScheme.surfaceContainerHigh else dynamicScheme.surfaceContainerLow,
            mobileMiniPlayerBg = if (isDark) dynamicScheme.surfaceContainerHighest else dynamicScheme.surfaceContainer,
        )
    }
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

val LocalReducedMotion = staticCompositionLocalOf { false }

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val AmuseicTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp,
    ),
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    displayLargeEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.4).sp,
    ),
    displayMediumEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.3).sp,
    ),
    displaySmallEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineLargeEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineMediumEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.15).sp,
    ),
    headlineSmallEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleLargeEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMediumEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmallEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLargeEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.25.sp,
    ),
    bodyMediumEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmallEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelLargeEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMediumEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmallEmphasized = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

private val AmuseicShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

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

    internal fun srgbToOklch(color: Color): DoubleArray {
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

    internal fun oklchToSrgb(okL: Double, okC: Double, okH: Double): Color {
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

    fun ambientColorScheme(
        pageBg: Color,
        keyColorHex: String,
        isDark: Boolean,
        baseScheme: ColorScheme,
    ): ColorScheme {
        val rawAccent = parseHexColor(keyColorHex, Color.Transparent)
            .takeIf { it != Color.Transparent }
        val accentLch = srgbToOklch(rawAccent ?: pageBg)
        val bgLch = srgbToOklch(pageBg)

        // Use the page/artwork palette as a Material 3 tonal seed (hue + controlled chroma)
        // rather than pasting raw background/accent colors directly onto M3 roles.
        val seedHue = if (accentLch[1] >= 0.03) accentLch[2] else bgLch[2]
        val neutralHue = if (bgLch[1] >= 0.015) bgLch[2] else seedHue
        val accentChroma = accentLch[1].coerceIn(0.06, 0.16)
        val secondaryHue = seedHue
        val tertiaryHue = seedHue + 0.7853981633974483 // +45 deg analogous M3 tertiary

        fun tone(l: Double, c: Double, h: Double): Color = oklchToSrgb(l, c, h)

        return if (isDark) {
            val bg = tone(0.14, 0.014, neutralHue)
            baseScheme.copy(
                primary = tone(0.79, accentChroma, seedHue),
                onPrimary = tone(0.22, (accentChroma * 0.7).coerceAtLeast(0.04), seedHue),
                primaryContainer = tone(0.33, (accentChroma * 0.85).coerceAtLeast(0.05), seedHue),
                onPrimaryContainer = tone(0.92, (accentChroma * 0.45).coerceAtLeast(0.03), seedHue),
                secondary = tone(0.78, 0.055, secondaryHue),
                onSecondary = tone(0.23, 0.04, secondaryHue),
                secondaryContainer = tone(0.29, 0.045, secondaryHue),
                onSecondaryContainer = tone(0.91, 0.03, secondaryHue),
                tertiary = tone(0.80, (accentChroma * 0.85).coerceIn(0.06, 0.13), tertiaryHue),
                onTertiary = tone(0.23, 0.05, tertiaryHue),
                tertiaryContainer = tone(0.33, 0.08, tertiaryHue),
                onTertiaryContainer = tone(0.92, 0.04, tertiaryHue),
                background = bg,
                onBackground = tone(0.93, 0.010, neutralHue),
                surface = bg,
                onSurface = tone(0.93, 0.010, neutralHue),
                surfaceVariant = tone(0.25, 0.020, neutralHue),
                onSurfaceVariant = tone(0.78, 0.022, neutralHue),
                surfaceContainerLowest = tone(0.10, 0.012, neutralHue),
                surfaceContainerLow = tone(0.17, 0.015, neutralHue),
                surfaceContainer = tone(0.20, 0.017, neutralHue),
                surfaceContainerHigh = tone(0.24, 0.019, neutralHue),
                surfaceContainerHighest = tone(0.28, 0.021, neutralHue),
                outline = tone(0.56, 0.022, neutralHue),
                outlineVariant = tone(0.32, 0.018, neutralHue),
                inverseSurface = tone(0.92, 0.010, neutralHue),
                inverseOnSurface = tone(0.18, 0.012, neutralHue),
                inversePrimary = tone(0.45, accentChroma, seedHue),
            )
        } else {
            val bg = tone(0.98, 0.008, neutralHue)
            baseScheme.copy(
                primary = tone(0.44, accentChroma.coerceAtLeast(0.10), seedHue),
                onPrimary = Color.White,
                primaryContainer = tone(0.90, (accentChroma * 0.55).coerceAtLeast(0.04), seedHue),
                onPrimaryContainer = tone(0.22, (accentChroma * 0.85).coerceAtLeast(0.06), seedHue),
                secondary = tone(0.45, 0.055, secondaryHue),
                onSecondary = Color.White,
                secondaryContainer = tone(0.90, 0.038, secondaryHue),
                onSecondaryContainer = tone(0.22, 0.045, secondaryHue),
                tertiary = tone(0.46, (accentChroma * 0.85).coerceIn(0.07, 0.13), tertiaryHue),
                onTertiary = Color.White,
                tertiaryContainer = tone(0.90, 0.055, tertiaryHue),
                onTertiaryContainer = tone(0.23, 0.065, tertiaryHue),
                background = bg,
                onBackground = tone(0.16, 0.014, neutralHue),
                surface = bg,
                onSurface = tone(0.16, 0.014, neutralHue),
                surfaceVariant = tone(0.90, 0.018, neutralHue),
                onSurfaceVariant = tone(0.38, 0.022, neutralHue),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = tone(0.96, 0.010, neutralHue),
                surfaceContainer = tone(0.94, 0.012, neutralHue),
                surfaceContainerHigh = tone(0.91, 0.015, neutralHue),
                surfaceContainerHighest = tone(0.88, 0.017, neutralHue),
                outline = tone(0.52, 0.020, neutralHue),
                outlineVariant = tone(0.80, 0.015, neutralHue),
                inverseSurface = tone(0.20, 0.014, neutralHue),
                inverseOnSurface = tone(0.94, 0.010, neutralHue),
                inversePrimary = tone(0.80, accentChroma, seedHue),
            )
        }
    }

    fun seedColorScheme(
        seedColor: Color,
        isDark: Boolean,
        increasedContrast: Boolean = false,
        baseScheme: ColorScheme,
    ): ColorScheme {
        val lch = srgbToOklch(seedColor)
        val isMonochrome = lch[1] < 0.03
        val seedHue = lch[2]
        val accentChroma = if (isMonochrome) {
            0.015
        } else {
            lch[1].coerceIn(0.08, if (increasedContrast) 0.18 else 0.16)
        }
        val secondaryChroma = if (isMonochrome) 0.012 else (accentChroma * 0.42).coerceIn(0.035, 0.065)
        val tertiaryHue = seedHue + 0.7853981633974483 // +45 deg analogous M3 tertiary
        val tertiaryChroma = if (isMonochrome) 0.015 else (accentChroma * 0.85).coerceIn(0.06, 0.14)
        val neutralChromaScale = if (isMonochrome) 0.25 else 1.0

        fun tone(l: Double, c: Double, h: Double): Color = oklchToSrgb(l, c, h)
        fun neutral(l: Double, c: Double): Color = oklchToSrgb(l, c * neutralChromaScale, seedHue)

        return if (isDark) {
            val bg = neutral(if (increasedContrast) 0.11 else 0.14, 0.014)
            baseScheme.copy(
                primary = tone(if (increasedContrast) 0.85 else 0.80, accentChroma, seedHue),
                onPrimary = tone(if (increasedContrast) 0.16 else 0.21, (accentChroma * 0.7).coerceAtLeast(0.02), seedHue),
                primaryContainer = tone(if (increasedContrast) 0.36 else 0.32, (accentChroma * 0.85).coerceAtLeast(0.02), seedHue),
                onPrimaryContainer = tone(if (increasedContrast) 0.96 else 0.92, (accentChroma * 0.40).coerceAtLeast(0.015), seedHue),
                secondary = tone(if (increasedContrast) 0.84 else 0.78, secondaryChroma, seedHue),
                onSecondary = tone(0.22, secondaryChroma * 0.7, seedHue),
                secondaryContainer = tone(0.29, secondaryChroma * 0.85, seedHue),
                onSecondaryContainer = tone(0.92, secondaryChroma * 0.5, seedHue),
                tertiary = tone(if (increasedContrast) 0.85 else 0.80, tertiaryChroma, tertiaryHue),
                onTertiary = tone(0.22, tertiaryChroma * 0.6, tertiaryHue),
                tertiaryContainer = tone(0.33, tertiaryChroma * 0.75, tertiaryHue),
                onTertiaryContainer = tone(0.92, tertiaryChroma * 0.4, tertiaryHue),
                background = bg,
                onBackground = neutral(if (increasedContrast) 0.97 else 0.93, 0.010),
                surface = bg,
                onSurface = neutral(if (increasedContrast) 0.97 else 0.93, 0.010),
                surfaceVariant = neutral(0.25, 0.020),
                onSurfaceVariant = neutral(if (increasedContrast) 0.85 else 0.78, 0.022),
                surfaceContainerLowest = neutral(0.10, 0.012),
                surfaceContainerLow = neutral(0.17, 0.015),
                surfaceContainer = neutral(0.20, 0.017),
                surfaceContainerHigh = neutral(0.24, 0.019),
                surfaceContainerHighest = neutral(0.28, 0.021),
                outline = neutral(if (increasedContrast) 0.68 else 0.56, 0.022),
                outlineVariant = neutral(if (increasedContrast) 0.44 else 0.32, 0.018),
                inverseSurface = neutral(0.93, 0.010),
                inverseOnSurface = neutral(0.17, 0.012),
                inversePrimary = tone(0.45, accentChroma, seedHue),
            )
        } else {
            val bg = neutral(if (increasedContrast) 0.99 else 0.98, 0.008)
            baseScheme.copy(
                primary = tone(if (increasedContrast) 0.36 else 0.44, accentChroma.coerceAtLeast(if (isMonochrome) 0.015 else 0.10), seedHue),
                onPrimary = Color.White,
                primaryContainer = tone(0.90, (accentChroma * 0.55).coerceAtLeast(0.015), seedHue),
                onPrimaryContainer = tone(if (increasedContrast) 0.16 else 0.22, (accentChroma * 0.85).coerceAtLeast(0.02), seedHue),
                secondary = tone(if (increasedContrast) 0.38 else 0.45, secondaryChroma, seedHue),
                onSecondary = Color.White,
                secondaryContainer = tone(0.90, secondaryChroma * 0.7, seedHue),
                onSecondaryContainer = tone(0.22, secondaryChroma * 0.8, seedHue),
                tertiary = tone(if (increasedContrast) 0.38 else 0.46, tertiaryChroma, tertiaryHue),
                onTertiary = Color.White,
                tertiaryContainer = tone(0.90, tertiaryChroma * 0.5, tertiaryHue),
                onTertiaryContainer = tone(0.22, tertiaryChroma * 0.7, tertiaryHue),
                background = bg,
                onBackground = neutral(if (increasedContrast) 0.12 else 0.16, 0.014),
                surface = bg,
                onSurface = neutral(if (increasedContrast) 0.12 else 0.16, 0.014),
                surfaceVariant = neutral(0.90, 0.018),
                onSurfaceVariant = neutral(if (increasedContrast) 0.30 else 0.38, 0.022),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = neutral(0.96, 0.010),
                surfaceContainer = neutral(0.94, 0.012),
                surfaceContainerHigh = neutral(0.91, 0.015),
                surfaceContainerHighest = neutral(0.88, 0.017),
                outline = neutral(if (increasedContrast) 0.40 else 0.52, 0.020),
                outlineVariant = neutral(if (increasedContrast) 0.68 else 0.80, 0.015),
                inverseSurface = neutral(0.20, 0.014),
                inverseOnSurface = neutral(0.94, 0.010),
                inversePrimary = tone(0.80, accentChroma, seedHue),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmuseicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentPreset: String = "blue",
    increasedContrast: Boolean = false,
    dynamicColor: Boolean = false,
    reducedMotion: Boolean = false,
    artworkSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val preset = remember(accentPreset) { AmuseicAccentPreset.fromKey(accentPreset) }

    val dynamicScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }

    val artworkScheme = remember(artworkSeedColor, darkTheme, increasedContrast) {
        artworkSeedColor?.let { seed ->
            material3SeedColorScheme(
                seedColor = seed,
                isDark = darkTheme,
                increasedContrast = increasedContrast,
                baseScheme = if (darkTheme) darkColorScheme() else lightColorScheme(),
            )
        }
    }
    val effectiveDynamicScheme = artworkScheme ?: dynamicScheme

    val amuseicColors = remember(darkTheme, preset, increasedContrast, effectiveDynamicScheme) {
        buildAmuseicColors(
            isDark = darkTheme,
            accentPreset = preset,
            increasedContrast = increasedContrast,
            accentOverride = effectiveDynamicScheme?.primary,
            dynamicScheme = effectiveDynamicScheme,
        )
    }

    val colorScheme = remember(amuseicColors, effectiveDynamicScheme) {
        if (effectiveDynamicScheme != null) {
            effectiveDynamicScheme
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
                scrim = Color(0x99000000),
                inverseSurface = Color(0xFFE6E6EE),
                inverseOnSurface = Color(0xFF1A1A22),
                inversePrimary = amuseicColors.accent,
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
                scrim = Color(0x73000000),
                inverseSurface = Color(0xFF1C1C24),
                inverseOnSurface = Color(0xFFF4F4F8),
                inversePrimary = lerp(amuseicColors.accent, Color.White, 0.35f),
                error = amuseicColors.destructiveColor,
                onError = Color.White,
            )
        }
    }

    CompositionLocalProvider(
        LocalAmuseicColors provides amuseicColors,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = AmuseicTypography,
            motionScheme = if (reducedMotion) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = AmuseicShapes,
            content = content,
        )
    }
}
