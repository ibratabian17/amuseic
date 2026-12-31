package com.amuseic.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Neutral surface tokens adapted directly from `Theme.qml`.
private val AmuseicDarkColors = darkColorScheme(
    primary = Color(0xFFFA2D48),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A1A20),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFAAAAB4),
    onSecondary = Color(0xFF17171A),
    secondaryContainer = Color(0xFF262629),
    onSecondaryContainer = Color(0xFFF2F2F5),
    background = Color(0xFF17171A),
    onBackground = Color(0xFFF2F2F5),
    surface = Color(0xFF17171A),
    onSurface = Color(0xFFF2F2F5),
    surfaceVariant = Color(0xFF262629),
    onSurfaceVariant = Color(0xFF9C9CA6),
    surfaceContainerLowest = Color(0xFF111114),
    surfaceContainerLow = Color(0xFF1C1C20),
    surfaceContainer = Color(0xFF222226),
    surfaceContainerHigh = Color(0xFF262629),
    surfaceContainerHighest = Color(0xFF2F2F34),
    outlineVariant = Color(0x2EFFFFFF),
)

private val AmuseicLightColors = lightColorScheme(
    primary = Color(0xFFFA2D48),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5E9),
    onPrimaryContainer = Color(0xFF40000D),
    secondary = Color(0xFF62626C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2F2F5),
    onSecondaryContainer = Color(0xFF141417),
    background = Color(0xFFF9F9FB),
    onBackground = Color(0xFF141417),
    surface = Color(0xFFF9F9FB),
    onSurface = Color(0xFF141417),
    surfaceVariant = Color(0xFFF2F2F5),
    onSurfaceVariant = Color(0xFF6E6E78),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F5F7),
    surfaceContainer = Color(0xFFF2F2F5),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE9E9EE),
    outlineVariant = Color(0x1F000000),
)

private val AmuseicShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AmuseicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = if (darkTheme) AmuseicDarkColors else AmuseicLightColors
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // Keep AMuseic's neutral Qt surfaces while adopting the system wallpaper accent.
        base.copy(
            primary = dyn.primary,
            onPrimary = dyn.onPrimary,
            primaryContainer = dyn.primaryContainer,
            onPrimaryContainer = dyn.onPrimaryContainer,
        )
    } else {
        base
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = AmuseicShapes,
        content = content,
    )
}
