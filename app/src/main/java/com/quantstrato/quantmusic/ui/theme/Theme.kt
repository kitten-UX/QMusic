package com.quantstrato.quantmusic.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = MorandiBlue,
    onPrimary = Color.White,
    primaryContainer = MorandiBlueContainer,
    onPrimaryContainer = MorandiBlueOnContainer,
    inversePrimary = MorandiBlueSoft,
    secondary = Color(0xFF5D7179),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6EA),
    onSecondaryContainer = Color(0xFF17242A),
    tertiary = Color(0xFF6E675E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEAE1D5),
    onTertiaryContainer = Color(0xFF211B12),
    background = BackgroundLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceTint = MorandiBlue,
    inverseSurface = Color(0xFF2E3133),
    inverseOnSurface = Color(0xFFEFF1F2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = OutlineLight,
    outlineVariant = Color(0xFFC1C8CB),
    scrim = Color.Black,
    surfaceBright = Color(0xFFFBFCFC),
    surfaceDim = Color(0xFFDADCDD),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF3F5F6),
    surfaceContainer = Color(0xFFEEF1F2),
    surfaceContainerHigh = Color(0xFFE8EBEC),
    surfaceContainerHighest = Color(0xFFE2E5E6)
)

private val DarkColors = darkColorScheme(
    primary = MorandiBlueDark,
    onPrimary = Color(0xFF0E2A36),
    primaryContainer = MorandiBlueContainerDark,
    onPrimaryContainer = Color(0xFFC6E3F2),
    inversePrimary = MorandiBlue,
    secondary = Color(0xFFB7C8CF),
    onSecondary = Color(0xFF22313A),
    secondaryContainer = Color(0xFF3A4A52),
    onSecondaryContainer = Color(0xFFD3E4EB),
    tertiary = Color(0xFFD8C8B8),
    onTertiary = Color(0xFF3A2F22),
    tertiaryContainer = Color(0xFF514536),
    onTertiaryContainer = Color(0xFFF3E2D0),
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = Color(0xFF41484B),
    onSurfaceVariant = Color(0xFFC1C8CB),
    surfaceTint = MorandiBlueDark,
    inverseSurface = OnSurfaceDark,
    inverseOnSurface = Color(0xFF2E3133),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF8B9295),
    outlineVariant = Color(0xFF41484B),
    scrim = Color.Black,
    surfaceBright = Color(0xFF35393B),
    surfaceDim = Color(0xFF0F1315),
    surfaceContainerLowest = Color(0xFF0A0D0F),
    surfaceContainerLow = Color(0xFF171B1D),
    surfaceContainer = Color(0xFF1B1F21),
    surfaceContainerHigh = Color(0xFF262A2C),
    surfaceContainerHighest = Color(0xFF313537)
)

private val QuantShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * 解析当前应有的配色：动态取色 > 自定义种子色 > 内置莫兰迪配色。
 * 抽成独立函数，设置页可以拿它做「实时预览」。
 */
@Composable
fun resolveColorScheme(settings: ThemeSettings): ColorScheme {
    val systemDark = isSystemInDarkTheme()
    val dark = settings.isDarkBackground(systemDark)
    val context = LocalContext.current

    return remember(settings, dark) {
        when {
            settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            settings.seedArgb == DEFAULT_SEED && settings.backgroundArgb == null ->
                if (dark) DarkColors else LightColors

            else -> buildColorScheme(
                seed = settings.seed,
                dark = dark,
                backgroundOverride = settings.background
            )
        }
    }
}

@Composable
fun QuantMusicTheme(
    settings: ThemeSettings = ThemeSettings(),
    content: @Composable () -> Unit
) {
    val colorScheme = resolveColorScheme(settings)
    MaterialTheme(
        colorScheme = colorScheme,
        typography = QMusicTypography,
        shapes = QuantShapes,
        content = content
    )
}
