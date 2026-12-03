package io.github.yangwa85.watertick

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

internal data class ThemePalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
)

enum class AppTheme(
    val id: String,
    val displayName: String,
    val description: String,
    val roundedNumerals: Boolean,
    val previewColors: List<Color>,
    internal val lightPalette: ThemePalette,
    internal val darkPalette: ThemePalette,
) {
    BREEZE_MINT(
        id = "breeze_mint",
        displayName = "海风薄荷",
        description = "天蓝清风",
        roundedNumerals = true,
        previewColors = listOf(Color(0xFF0B7FA8), Color(0xFF1EA791), Color(0xFFF8FDFF)),
        lightPalette = ThemePalette(
            primary = Color(0xFF0B7FA8),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDDF4FB),
            onPrimaryContainer = Color(0xFF063A4A),
            secondary = Color(0xFF1C9C88),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFD6F4EC),
            onSecondaryContainer = Color(0xFF0A3D34),
            tertiary = Color(0xFFB97532),
            onTertiary = Color.White,
            background = Color(0xFFF8FDFF),
            onBackground = Color(0xFF12313B),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF12313B),
            surfaceVariant = Color(0xFFE6F3F6),
            onSurfaceVariant = Color(0xFF5B7882),
            outline = Color(0xFFC7E0E5),
            outlineVariant = Color(0xFFE0EFF2),
        ),
        darkPalette = ThemePalette(
            primary = Color(0xFF7BD7F4),
            onPrimary = Color(0xFF003545),
            primaryContainer = Color(0xFF0D4F62),
            onPrimaryContainer = Color(0xFFC1ECFA),
            secondary = Color(0xFF67DFC7),
            onSecondary = Color(0xFF00382F),
            secondaryContainer = Color(0xFF17584B),
            onSecondaryContainer = Color(0xFFC2F4E8),
            tertiary = Color(0xFFF0C482),
            onTertiary = Color(0xFF4B2D05),
            background = Color(0xFF06171E),
            onBackground = Color(0xFFDDEEF2),
            surface = Color(0xFF0D232B),
            onSurface = Color(0xFFDDEEF2),
            surfaceVariant = Color(0xFF223A42),
            onSurfaceVariant = Color(0xFFA5C0C7),
            outline = Color(0xFF4E6A72),
            outlineVariant = Color(0xFF294249),
        ),
    ),
    SEA_SALT(
        id = "sea_salt",
        displayName = "海盐青",
        description = "清亮、轻盈",
        roundedNumerals = true,
        previewColors = listOf(Color(0xFF147C89), Color(0xFFD5F1F4), Color(0xFFF3FAFB)),
        lightPalette = ThemePalette(
            primary = Color(0xFF147C89),
            onPrimary = Color(0xFFF8FFFE),
            primaryContainer = Color(0xFFD5F1F4),
            onPrimaryContainer = Color(0xFF0A3A40),
            secondary = Color(0xFF557F83),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDFF0F1),
            onSecondaryContainer = Color(0xFF173B3D),
            tertiary = Color(0xFFB97549),
            onTertiary = Color.White,
            background = Color(0xFFF3FAFB),
            onBackground = Color(0xFF123237),
            surface = Color(0xFFFCFEFE),
            onSurface = Color(0xFF123237),
            surfaceVariant = Color(0xFFE4F1F2),
            onSurfaceVariant = Color(0xFF5D777B),
            outline = Color(0xFFBFD5D8),
            outlineVariant = Color(0xFFDCEBEC),
        ),
        darkPalette = ThemePalette(
            primary = Color(0xFF70D5DF),
            onPrimary = Color(0xFF00363B),
            primaryContainer = Color(0xFF16545C),
            onPrimaryContainer = Color(0xFFB8EDF1),
            secondary = Color(0xFFA6CBCD),
            onSecondary = Color(0xFF143638),
            secondaryContainer = Color(0xFF2B4B4D),
            onSecondaryContainer = Color(0xFFD8EEEF),
            tertiary = Color(0xFFE9B18D),
            onTertiary = Color(0xFF4D2B17),
            background = Color(0xFF061719),
            onBackground = Color(0xFFDFEEEE),
            surface = Color(0xFF0E2325),
            onSurface = Color(0xFFDFEEEE),
            surfaceVariant = Color(0xFF223A3C),
            onSurfaceVariant = Color(0xFF9FB9BB),
            outline = Color(0xFF516B6E),
            outlineVariant = Color(0xFF283F41),
        ),
    ),
    MINT_DEW(
        id = "mint_dew",
        displayName = "薄荷露",
        description = "温和、自然",
        roundedNumerals = true,
        previewColors = listOf(Color(0xFF287A5A), Color(0xFFD3F0E2), Color(0xFFF4FAF6)),
        lightPalette = ThemePalette(
            primary = Color(0xFF287A5A),
            onPrimary = Color(0xFFF7FFF9),
            primaryContainer = Color(0xFFD3F0E2),
            onPrimaryContainer = Color(0xFF0B3A2A),
            secondary = Color(0xFF5F806D),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE1EFE7),
            onSecondaryContainer = Color(0xFF153727),
            tertiary = Color(0xFFB7753F),
            onTertiary = Color.White,
            background = Color(0xFFF4FAF6),
            onBackground = Color(0xFF183128),
            surface = Color(0xFFFCFFFD),
            onSurface = Color(0xFF183128),
            surfaceVariant = Color(0xFFE5F0EA),
            onSurfaceVariant = Color(0xFF647A70),
            outline = Color(0xFFC4D7CD),
            outlineVariant = Color(0xFFDFEBE4),
        ),
        darkPalette = ThemePalette(
            primary = Color(0xFF88D6AE),
            onPrimary = Color(0xFF043522),
            primaryContainer = Color(0xFF1F5640),
            onPrimaryContainer = Color(0xFFC2EED9),
            secondary = Color(0xFFB4CCBE),
            onSecondary = Color(0xFF20382D),
            secondaryContainer = Color(0xFF354D40),
            onSecondaryContainer = Color(0xFFD0E9DB),
            tertiary = Color(0xFFE2B282),
            onTertiary = Color(0xFF472A10),
            background = Color(0xFF08170F),
            onBackground = Color(0xFFDEEDE3),
            surface = Color(0xFF10241A),
            onSurface = Color(0xFFDEEDE3),
            surfaceVariant = Color(0xFF263C30),
            onSurfaceVariant = Color(0xFFA6BFAF),
            outline = Color(0xFF506A59),
            outlineVariant = Color(0xFF2C4436),
        ),
    ),
    MORNING_MIST(
        id = "morning_mist",
        displayName = "晨雾蓝",
        description = "安静、清爽",
        roundedNumerals = true,
        previewColors = listOf(Color(0xFF326C9A), Color(0xFFD8E7F5), Color(0xFFF4F8FC)),
        lightPalette = ThemePalette(
            primary = Color(0xFF326C9A),
            onPrimary = Color(0xFFF7FBFF),
            primaryContainer = Color(0xFFD8E7F5),
            onPrimaryContainer = Color(0xFF12324B),
            secondary = Color(0xFF637F96),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE1ECF4),
            onSecondaryContainer = Color(0xFF1B3548),
            tertiary = Color(0xFFB47A5C),
            onTertiary = Color.White,
            background = Color(0xFFF4F8FC),
            onBackground = Color(0xFF182D3D),
            surface = Color(0xFFFCFDFF),
            onSurface = Color(0xFF182D3D),
            surfaceVariant = Color(0xFFE7EFF6),
            onSurfaceVariant = Color(0xFF637888),
            outline = Color(0xFFC6D5E2),
            outlineVariant = Color(0xFFDFE9F1),
        ),
        darkPalette = ThemePalette(
            primary = Color(0xFF9AC7EC),
            onPrimary = Color(0xFF0A3654),
            primaryContainer = Color(0xFF244E71),
            onPrimaryContainer = Color(0xFFD4E8F9),
            secondary = Color(0xFFB3C8D9),
            onSecondary = Color(0xFF213746),
            secondaryContainer = Color(0xFF364C5C),
            onSecondaryContainer = Color(0xFFD3E5F2),
            tertiary = Color(0xFFE1B393),
            onTertiary = Color(0xFF48290F),
            background = Color(0xFF09141E),
            onBackground = Color(0xFFDFEAF2),
            surface = Color(0xFF111F2B),
            onSurface = Color(0xFFDFEAF2),
            surfaceVariant = Color(0xFF263947),
            onSurfaceVariant = Color(0xFFABC0D0),
            outline = Color(0xFF4D6678),
            outlineVariant = Color(0xFF2A3E4E),
        ),
    ),
    DEEP_WATER(
        id = "deep_water",
        displayName = "深水青",
        description = "沉静、克制",
        roundedNumerals = false,
        previewColors = listOf(Color(0xFF0B5861), Color(0xFFD7E9E3), Color(0xFFF1F6F3)),
        lightPalette = ThemePalette(
            primary = Color(0xFF0B5861),
            onPrimary = Color(0xFFF7FCFA),
            primaryContainer = Color(0xFFD7E9E3),
            onPrimaryContainer = Color(0xFF113B3F),
            secondary = Color(0xFF567B73),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE1EDE8),
            onSecondaryContainer = Color(0xFF183C36),
            tertiary = Color(0xFF9A6240),
            onTertiary = Color.White,
            background = Color(0xFFF1F6F3),
            onBackground = Color(0xFF102B2C),
            surface = Color(0xFFFBFDFB),
            onSurface = Color(0xFF102B2C),
            surfaceVariant = Color(0xFFE4EEEA),
            onSurfaceVariant = Color(0xFF5E726D),
            outline = Color(0xFFB8CDC7),
            outlineVariant = Color(0xFFD6E3DF),
        ),
        darkPalette = ThemePalette(
            primary = Color(0xFF8ECEC4),
            onPrimary = Color(0xFF053735),
            primaryContainer = Color(0xFF1B5554),
            onPrimaryContainer = Color(0xFFC5F2EA),
            secondary = Color(0xFFA8C8C0),
            onSecondary = Color(0xFF163832),
            secondaryContainer = Color(0xFF2C4E48),
            onSecondaryContainer = Color(0xFFD9EEE8),
            tertiary = Color(0xFFE4BA95),
            onTertiary = Color(0xFF502D16),
            background = Color(0xFF0A1718),
            onBackground = Color(0xFFE2EEEA),
            surface = Color(0xFF112122),
            onSurface = Color(0xFFE2EEEA),
            surfaceVariant = Color(0xFF263A38),
            onSurfaceVariant = Color(0xFFA7BCB6),
            outline = Color(0xFF526A64),
            outlineVariant = Color(0xFF2C4340),
        ),
    );

    companion object {
        fun fromId(id: String?): AppTheme =
            entries.firstOrNull { it.id == id } ?: BREEZE_MINT
    }
}

private fun contrastRatio(first: Color, second: Color): Float {
    val lighter = max(first.luminance(), second.luminance())
    val darker = min(first.luminance(), second.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}

private fun darkenUntilContrast(seed: Color, background: Color, threshold: Float = 4.5f): Color {
    var candidate = seed
    repeat(16) {
        if (contrastRatio(candidate, background) >= threshold) return candidate
        candidate = lerp(candidate, Color.Black, 0.1f)
    }
    return candidate
}

private fun lightenUntilContrast(seed: Color, background: Color, threshold: Float = 4.5f): Color {
    var candidate = seed
    repeat(16) {
        if (contrastRatio(candidate, background) >= threshold) return candidate
        candidate = lerp(candidate, Color.White, 0.1f)
    }
    return candidate
}

private fun ThemePalette.lightScheme(accent: Color? = null): ColorScheme {
    val resolvedPrimary = accent?.let { darkenUntilContrast(it, Color.White) } ?: primary
    val resolvedOnPrimary = if (accent != null) Color.White else onPrimary
    val resolvedContainer = accent?.let { lerp(Color.White, it, 0.16f) } ?: primaryContainer
    val resolvedOnContainer = accent?.let { darkenUntilContrast(it, resolvedContainer) } ?: onPrimaryContainer
    val resolvedSecondary = accent?.let { lerp(resolvedPrimary, Color.Black, 0.08f) } ?: secondary
    val resolvedOnSecondary = if (accent != null) Color.White else onSecondary
    val resolvedSecondaryContainer = accent?.let { lerp(Color.White, it, 0.12f) } ?: secondaryContainer
    val resolvedOnSecondaryContainer = if (accent != null) resolvedOnContainer else onSecondaryContainer

    return lightColorScheme(
        primary = resolvedPrimary,
        onPrimary = resolvedOnPrimary,
        primaryContainer = resolvedContainer,
        onPrimaryContainer = resolvedOnContainer,
        secondary = resolvedSecondary,
        onSecondary = resolvedOnSecondary,
        secondaryContainer = resolvedSecondaryContainer,
        onSecondaryContainer = resolvedOnSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = resolvedPrimary,
        outline = outline,
        outlineVariant = outlineVariant,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        inversePrimary = resolvedContainer,
        surfaceBright = surface,
        surfaceDim = lerp(surface, background, 0.45f),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = lerp(surface, background, 0.12f),
        surfaceContainer = lerp(surface, background, 0.25f),
        surfaceContainerHigh = lerp(surface, surfaceVariant, 0.55f),
        surfaceContainerHighest = surfaceVariant,
    )
}

private fun ThemePalette.darkScheme(accent: Color? = null): ColorScheme {
    val resolvedPrimary = accent?.let { lightenUntilContrast(it, background) } ?: primary
    val resolvedOnPrimary = if (accent != null) background else onPrimary
    val resolvedContainer = accent?.let { lerp(background, it, 0.3f) } ?: primaryContainer
    val resolvedOnContainer = accent?.let { lerp(Color.White, it, 0.55f) } ?: onPrimaryContainer
    val resolvedSecondary = accent?.let { lerp(resolvedPrimary, Color.White, 0.12f) } ?: secondary
    val resolvedOnSecondary = if (accent != null) background else onSecondary
    val resolvedSecondaryContainer = accent?.let { lerp(background, it, 0.22f) } ?: secondaryContainer
    val resolvedOnSecondaryContainer = if (accent != null) resolvedOnContainer else onSecondaryContainer

    return darkColorScheme(
        primary = resolvedPrimary,
        onPrimary = resolvedOnPrimary,
        primaryContainer = resolvedContainer,
        onPrimaryContainer = resolvedOnContainer,
        secondary = resolvedSecondary,
        onSecondary = resolvedOnSecondary,
        secondaryContainer = resolvedSecondaryContainer,
        onSecondaryContainer = resolvedOnSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = resolvedPrimary,
        outline = outline,
        outlineVariant = outlineVariant,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        inversePrimary = resolvedPrimary,
        surfaceBright = lerp(surface, surfaceVariant, 0.45f),
        surfaceDim = background,
        surfaceContainerLowest = lerp(background, surface, 0.32f),
        surfaceContainerLow = lerp(background, surface, 0.52f),
        surfaceContainer = lerp(background, surface, 0.76f),
        surfaceContainerHigh = lerp(surface, surfaceVariant, 0.55f),
        surfaceContainerHighest = surfaceVariant,
    )
}

@Composable
fun HeShuiTheme(
    theme: AppTheme = AppTheme.BREEZE_MINT,
    accentColor: Color? = null,
    darkMode: AppDarkMode = AppDarkMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) {
        AppDarkMode.SYSTEM -> isSystemInDarkTheme()
        AppDarkMode.LIGHT -> false
        AppDarkMode.DARK -> true
    }
    val numericFamily = if (theme.roundedNumerals) FontFamily.SansSerif else FontFamily.Serif
    val colorScheme = if (dark) {
        theme.darkPalette.darkScheme(accentColor)
    } else {
        theme.lightPalette.lightScheme(accentColor)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(
            displayMedium = TextStyle(
                fontFamily = numericFamily,
                fontWeight = if (theme.roundedNumerals) FontWeight.ExtraBold else FontWeight.SemiBold,
                fontSize = 52.sp,
                lineHeight = 56.sp,
                letterSpacing = if (theme.roundedNumerals) (-2.4).sp else (-1.8).sp,
            ),
            headlineMedium = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.4).sp,
            ),
            headlineSmall = TextStyle(
                fontFamily = numericFamily,
                fontWeight = if (theme.roundedNumerals) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                letterSpacing = if (theme.roundedNumerals) (-0.8).sp else (-0.5).sp,
            ),
            titleLarge = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 27.sp,
                letterSpacing = (-0.2).sp,
            ),
            titleMedium = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            ),
            bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
            bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 0.1.sp,
            ),
            labelMedium = TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.2.sp,
            ),
        ),
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(26.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
    ) {
        // 未显式指定颜色的文字跟随主题；否则在深色模式下会退回纯黑
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onBackground,
        ) {
            content()
        }
    }
}

/**
 * 非 Compose 场景（桌面小部件、通知等）使用的配色：
 * 按当前选中的主题、强调色和深浅模式解析，保证小部件和 App 内部颜色一致。
 */
fun resolveAppColorScheme(
    themeId: String?,
    accentHex: String?,
    dark: Boolean,
): ColorScheme {
    val theme = AppTheme.fromId(themeId)
    val accent = accentHex?.let(::parseHexColor)
    return if (dark) {
        theme.darkPalette.darkScheme(accent)
    } else {
        theme.lightPalette.lightScheme(accent)
    }
}
