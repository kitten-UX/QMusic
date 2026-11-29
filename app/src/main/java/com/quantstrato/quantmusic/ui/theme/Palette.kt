package com.quantstrato.quantmusic.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 主题配置：一个种子色 + 一个可选底色，就能推出整套 MD3 色调板。
 *
 * - [seedArgb]：强调色（primary / secondary / tertiary 都由它派生）
 * - [backgroundArgb]：底色覆盖，null 表示跟随种子色自动生成
 * - [dynamicColor]：Android 12+ 的动态取色（Monet），优先级最高
 */
data class ThemeSettings(
    val seedArgb: Long = DEFAULT_SEED,
    val backgroundArgb: Long? = null,
    val dynamicColor: Boolean = false
) {
    val seed: Color get() = Color(seedArgb)
    val background: Color? get() = backgroundArgb?.let { Color(it) }
}

const val DEFAULT_SEED = 0xFF4A6B7C

/** 预设主题色，兼顾莫兰迪低饱和的观感。 */
data class ColorPreset(val name: String, val argb: Long)

val ThemePresets = listOf(
    ColorPreset("莫兰迪蓝", 0xFF4A6B7C),
    ColorPreset("雾松绿", 0xFF4E6B5C),
    ColorPreset("暖砂", 0xFF8A7158),
    ColorPreset("藕荷", 0xFF7A6A85),
    ColorPreset("珊瑚", 0xFF9A5F58),
    ColorPreset("石墨", 0xFF4E555A),
    ColorPreset("琥珀", 0xFF8A6A30),
    ColorPreset("黛青", 0xFF3F6068)
)

/** 预设底色；null 为「跟随主题色」。 */
data class BackgroundPreset(val name: String, val argb: Long?)

val BackgroundPresets = listOf(
    BackgroundPreset("自动", null),
    BackgroundPreset("纸白", 0xFFFBFBFA),
    BackgroundPreset("米白", 0xFFF7F3EC),
    BackgroundPreset("雾蓝", 0xFFF0F4F8),
    BackgroundPreset("浅灰", 0xFFF4F4F5),
    BackgroundPreset("夜墨", 0xFF141619),
    BackgroundPreset("深蓝", 0xFF111A1F)
)

// ------------------------------------------------------------------ 色彩运算

private fun Color.hsl(): Triple<Float, Float, Float> {
    val r = red
    val g = green
    val b = blue
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) / 2f
    val d = maxC - minC
    val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
    val h = when {
        d == 0f -> 0f
        maxC == r -> ((g - b) / d) % 6f
        maxC == g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return Triple(if (h < 0f) h + 360f else h, s.coerceIn(0f, 1f), l)
}

private fun hsl(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * light - 1f)) * sat
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = light - c / 2f
    val rgb = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(rgb.first + m, rgb.second + m, rgb.third + m, 1f)
}

/** 在明暗之间平移：amount > 0 提亮，< 0 压暗。 */
private fun shade(color: Color, amount: Float): Color =
    if (amount >= 0f) lerp(color, Color.White, amount.coerceIn(0f, 1f))
    else lerp(color, Color.Black, (-amount).coerceIn(0f, 1f))

/**
 * 由种子色生成 MD3 色调板。tone 0..100 对应明度，[chroma] 控制饱和度缩放，
 * 低饱和 + 灰调是整套配色的基调（莫兰迪取向）。
 */
private fun tonal(hue: Float, sat: Float, tone: Float, chroma: Float = 1f): Color =
    hsl(hue, sat * chroma, tone / 100f)

fun buildColorScheme(
    seed: Color,
    dark: Boolean,
    backgroundOverride: Color? = null
): ColorScheme {
    val (hue, sat, _) = seed.hsl()
    // 种子色如果本身很淡（接近灰），给一点最低饱和度，避免整套配色「没颜色」
    val baseSat = max(sat, 0.16f)

    fun t(tone: Float, chroma: Float = 1f, hueShift: Float = 0f): Color =
        tonal(hue + hueShift, baseSat, tone, chroma)

    val bg = backgroundOverride
    val lightBg = if (bg != null) bg.luminance() > 0.4f else !dark

    // offset > 0 表示「往容器高处走」：浅色主题更暗、深色主题更亮
    fun surfaceTone(offset: Float, fallbackTone: Float): Color {
        val base = bg ?: return t(fallbackTone, 0.10f)
        return if (lightBg) shade(base, -offset) else shade(base, offset)
    }

    val surface = bg ?: t(if (dark) 7f else 99f, 0.08f)
    val onSurface = if (lightBg) t(11f, 0.85f) else t(94f, 0.45f)
    val onSurfaceVariant = if (lightBg) t(34f, 0.55f) else t(78f, 0.5f)

    val primary = if (dark) t(78f, 0.85f) else t(38f, 0.95f)
    val onPrimary = if (dark) t(14f, 0.7f) else t(99f, 0.12f)
    val primaryContainer = if (dark) t(30f, 0.85f) else t(89f, 0.9f)
    val onPrimaryContainer = if (dark) t(92f, 0.5f) else t(13f, 0.9f)

    val secondary = if (dark) t(76f, 0.45f) else t(42f, 0.5f)
    val onSecondary = if (dark) t(16f, 0.4f) else t(99f, 0.1f)
    val secondaryContainer = if (dark) t(28f, 0.4f) else t(91f, 0.5f)
    val onSecondaryContainer = if (dark) t(90f, 0.35f) else t(15f, 0.6f)

    val tertiary = if (dark) t(76f, 0.45f, 52f) else t(44f, 0.5f, 52f)
    val onTertiary = if (dark) t(16f, 0.4f, 52f) else t(99f, 0.1f, 52f)
    val tertiaryContainer = if (dark) t(28f, 0.4f, 52f) else t(92f, 0.5f, 52f)
    val onTertiaryContainer = if (dark) t(90f, 0.35f, 52f) else t(15f, 0.6f, 52f)

    val scheme = if (lightBg) {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = t(66f, 0.7f),
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceTone(0.06f, 90f),
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = t(20f, 0.6f),
            inverseOnSurface = t(95f, 0.3f),
            error = Color(0xFFB3261E),
            onError = Color.White,
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
            outline = surfaceTone(0.42f, 52f),
            outlineVariant = surfaceTone(0.16f, 82f),
            scrim = Color.Black,
            surfaceBright = surfaceTone(-0.05f, 100f),
            surfaceDim = surfaceTone(0.10f, 88f),
            surfaceContainerLowest = surfaceTone(-0.55f, 100f),
            surfaceContainerLow = surfaceTone(0.022f, 96f),
            surfaceContainer = surfaceTone(0.042f, 94f),
            surfaceContainerHigh = surfaceTone(0.068f, 92f),
            surfaceContainerHighest = surfaceTone(0.098f, 90f)
        )
    } else {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = t(38f, 0.95f),
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = surface,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceTone(0.08f, 30f),
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = t(92f, 0.3f),
            inverseOnSurface = t(20f, 0.5f),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            outline = surfaceTone(0.38f, 62f),
            outlineVariant = surfaceTone(0.12f, 30f),
            scrim = Color.Black,
            surfaceBright = surfaceTone(0.10f, 24f),
            surfaceDim = surfaceTone(-0.02f, 6f),
            surfaceContainerLowest = surfaceTone(-0.55f, 4f),
            surfaceContainerLow = surfaceTone(0.030f, 10f),
            surfaceContainer = surfaceTone(0.050f, 12f),
            surfaceContainerHigh = surfaceTone(0.082f, 17f),
            surfaceContainerHighest = surfaceTone(0.120f, 22f)
        )
    }
    return scheme
}

/** 判定底色是深还是浅，供状态栏图标与主题分支使用。 */
fun ThemeSettings.isDarkBackground(systemDark: Boolean): Boolean {
    val bg = backgroundArgb
    if (bg != null) return Color(bg).luminance() <= 0.4f
    return systemDark
}
