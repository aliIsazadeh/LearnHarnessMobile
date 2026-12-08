package com.esum.learnfarmore.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esum.learnfarmore.data.NormalAccentColor
import com.esum.learnfarmore.data.ThemeStyle

val LearnHarnessLightColors = lightColorScheme(
    primary = Color(0xFF8A5A3B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0DCC8),
    onPrimaryContainer = Color(0xFF3B2414),
    secondary = Color(0xFF7A6A5A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9DDD0),
    onSecondaryContainer = Color(0xFF3A2F27),
    tertiary = Color(0xFF5E7D5B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE3ECE1),
    onTertiaryContainer = Color(0xFF1D331B),
    background = Color(0xFFF7F1E8),
    onBackground = Color(0xFF3A2F27),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF3A2F27),
    surfaceVariant = Color(0xFFEFE4D6),
    onSurfaceVariant = Color(0xFF6B5B4D),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFBF5),
    surfaceContainer = Color(0xFFF7F1E8),
    surfaceContainerHigh = Color(0xFFEFE4D6),
    surfaceContainerHighest = Color(0xFFE9DDD0),
    outline = Color(0xFFCDBFAF),
    outlineVariant = Color(0xFFE0D4C6),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

val LearnHarnessDarkColors = darkColorScheme(
    primary = Color(0xFFD4A27F),
    onPrimary = Color(0xFF3B2414),
    primaryContainer = Color(0xFF473224),
    onPrimaryContainer = Color(0xFFF2E8DF),
    secondary = Color(0xFFB7A79B),
    onSecondary = Color(0xFF1C1714),
    secondaryContainer = Color(0xFF3A3129),
    onSecondaryContainer = Color(0xFFF2E8DF),
    tertiary = Color(0xFF8BB088),
    onTertiary = Color(0xFF152614),
    tertiaryContainer = Color(0xFF263825),
    onTertiaryContainer = Color(0xFFD2E8CF),
    background = Color(0xFF1C1714),
    onBackground = Color(0xFFF2E8DF),
    surface = Color(0xFF26201C),
    onSurface = Color(0xFFF2E8DF),
    surfaceVariant = Color(0xFF332B25),
    onSurfaceVariant = Color(0xFFB7A79B),
    surfaceContainerLowest = Color(0xFF15110E),
    surfaceContainerLow = Color(0xFF221C18),
    surfaceContainer = Color(0xFF26201C),
    surfaceContainerHigh = Color(0xFF332B25),
    surfaceContainerHighest = Color(0xFF3D342D),
    outline = Color(0xFF4A3F37),
    outlineVariant = Color(0xFF3A3129),
    error = Color(0xFFCF6679),
    onError = Color(0xFF1C1714),
    errorContainer = Color(0xFF5A1E24),
    onErrorContainer = Color(0xFFF9DEDC),
)

val LearnHarnessShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(50),
)

private val SciFiShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(50),
)

private val HighContrastShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(50),
)

private val FocusShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(50),
)

fun learnHarnessShapes(style: ThemeStyle): Shapes = when (style) {
    ThemeStyle.NORMAL, ThemeStyle.DIGITAL_ART -> LearnHarnessShapes
    ThemeStyle.SCI_FI -> SciFiShapes
    ThemeStyle.HIGH_CONTRAST -> HighContrastShapes
    ThemeStyle.FOCUS -> FocusShapes
}

private val DigitalArtDarkColors = darkColorScheme(
    primary = Color(0xFFFF3D8B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF590029),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Color(0xFF4D7CFE),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF1A2B5E),
    onSecondaryContainer = Color(0xFFDBE1FF),
    tertiary = Color(0xFFFFB020),
    onTertiary = Color(0xFF291800),
    tertiaryContainer = Color(0xFF4D3500),
    onTertiaryContainer = Color(0xFFFFDDB1),
    background = Color(0xFF141218),
    onBackground = Color(0xFFF4F2F8),
    surface = Color(0xFF1E1B24),
    onSurface = Color(0xFFF4F2F8),
    surfaceVariant = Color(0xFF272330),
    onSurfaceVariant = Color(0xFFB8B0C7),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1A1720),
    surfaceContainer = Color(0xFF1E1B24),
    surfaceContainerHigh = Color(0xFF272330),
    surfaceContainerHighest = Color(0xFF322D3D),
    outline = Color(0xFF5A4046),
    outlineVariant = Color(0xFF36343A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val DigitalArtLightColors = lightColorScheme(
    primary = Color(0xFFC41664),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E5),
    onPrimaryContainer = Color(0xFF4A0020),
    secondary = Color(0xFF2F5CE0),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDBE4FF),
    onSecondaryContainer = Color(0xFF0E2363),
    tertiary = Color(0xFFB87300),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE8C2),
    onTertiaryContainer = Color(0xFF3B2300),
    background = Color(0xFFFAF8FC),
    onBackground = Color(0xFF1C1822),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1822),
    surfaceVariant = Color(0xFFF1ECF6),
    onSurfaceVariant = Color(0xFF5C546B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2FA),
    surfaceContainer = Color(0xFFF1ECF6),
    surfaceContainerHigh = Color(0xFFE9E2F0),
    surfaceContainerHighest = Color(0xFFE0D7EA),
    outline = Color(0xFFD0C5DB),
    outlineVariant = Color(0xFFE6DFF0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val SciFiDarkColors = darkColorScheme(
    primary = Color(0xFF00F0FF),
    onPrimary = Color(0xFF002022),
    primaryContainer = Color(0xFF003A40),
    onPrimaryContainer = Color(0xFF7DF4FF),
    secondary = Color(0xFF8B5CF6),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF321A6B),
    onSecondaryContainer = Color(0xFFE9DDFF),
    tertiary = Color(0xFF00FFA3),
    onTertiary = Color(0xFF002111),
    tertiaryContainer = Color(0xFF00452A),
    onTertiaryContainer = Color(0xFF9EFFD6),
    background = Color(0xFF060A12),
    onBackground = Color(0xFFE8F1FA),
    surface = Color(0xFF0C1424),
    onSurface = Color(0xFFE8F1FA),
    surfaceVariant = Color(0xFF172133),
    onSurfaceVariant = Color(0xFF8B9BB4),
    surfaceContainerLowest = Color(0xFF04070D),
    surfaceContainerLow = Color(0xFF0A101D),
    surfaceContainer = Color(0xFF0C1424),
    surfaceContainerHigh = Color(0xFF172133),
    surfaceContainerHighest = Color(0xFF212D42),
    outline = Color(0xFF1E4E5A),
    outlineVariant = Color(0xFF18293A),
    error = Color(0xFFFF6B81),
    onError = Color(0xFF3B000D),
    errorContainer = Color(0xFF6B0018),
    onErrorContainer = Color(0xFFFFDADE),
)

private val SciFiLightColors = lightColorScheme(
    primary = Color(0xFF007A87),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC2F2F7),
    onPrimaryContainer = Color(0xFF002B30),
    secondary = Color(0xFF6D28D9),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = Color(0xFF00875A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCF5E5),
    onTertiaryContainer = Color(0xFF003320),
    background = Color(0xFFEFF5FA),
    onBackground = Color(0xFF0B1626),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B1626),
    surfaceVariant = Color(0xFFE1ECF4),
    onSurfaceVariant = Color(0xFF485B73),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6FAFD),
    surfaceContainer = Color(0xFFEBF2F7),
    surfaceContainerHigh = Color(0xFFE1ECF4),
    surfaceContainerHighest = Color(0xFFD5E4EF),
    outline = Color(0xFF9BB5C9),
    outlineVariant = Color(0xFFCFE0EC),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val HighContrastDarkColors = darkColorScheme(
    primary = Color(0xFFFFD600),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFFFFD600),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFF00E5FF),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF003B42),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFF00FF85),
    onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFF003D1F),
    onTertiaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF141414),
    onSurfaceVariant = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF000000),
    surfaceContainer = Color(0xFF0A0A0A),
    surfaceContainerHigh = Color(0xFF141414),
    surfaceContainerHighest = Color(0xFF1F1F1F),
    outline = Color(0xFFFFFFFF),
    outlineVariant = Color(0xFFCCCCCC),
    error = Color(0xFFFF4D4D),
    onError = Color(0xFF000000),
    errorContainer = Color(0xFF660000),
    onErrorContainer = Color(0xFFFFFFFF),
)

private val HighContrastLightColors = lightColorScheme(
    primary = Color(0xFF0000B3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0000B3),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF005566),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6F5FA),
    onSecondaryContainer = Color(0xFF000000),
    tertiary = Color(0xFF005A2B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6F5E3),
    onTertiaryContainer = Color(0xFF000000),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF5F5F5),
    surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceContainerHighest = Color(0xFFE0E0E0),
    outline = Color(0xFF000000),
    outlineVariant = Color(0xFF333333),
    error = Color(0xFFB30000),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFD6D6),
    onErrorContainer = Color(0xFF000000),
)

private val FocusLightColors = lightColorScheme(
    primary = Color(0xFF334155),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E8F0),
    onPrimaryContainer = Color(0xFF0F172A),
    secondary = Color(0xFF4A5568),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8ECEF),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF475569),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2E8F0),
    onTertiaryContainer = Color(0xFF0F172A),
    background = Color(0xFFF4F5F6),
    onBackground = Color(0xFF1E293B),
    surface = Color(0xFFFAFAFB),
    onSurface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFFECEEF0),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF4F5F6),
    surfaceContainerHigh = Color(0xFFECEEF0),
    surfaceContainerHighest = Color(0xFFE2E5E8),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E5E8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val FocusDarkColors = darkColorScheme(
    primary = Color(0xFF94A3B8),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF263140),
    onPrimaryContainer = Color(0xFFE2E8F0),
    secondary = Color(0xFF8A99AD),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF222B36),
    onSecondaryContainer = Color(0xFFCBD5E1),
    tertiary = Color(0xFF7D90A6),
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = Color(0xFF1E2936),
    onTertiaryContainer = Color(0xFFCBD5E1),
    background = Color(0xFF111418),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF181D23),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF222932),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF0C0F12),
    surfaceContainerLow = Color(0xFF15191F),
    surfaceContainer = Color(0xFF181D23),
    surfaceContainerHigh = Color(0xFF222932),
    surfaceContainerHighest = Color(0xFF2B3440),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF242E3B),
    error = Color(0xFFCF6679),
    onError = Color(0xFF111418),
    errorContainer = Color(0xFF5A1E24),
    onErrorContainer = Color(0xFFF9DEDC),
)

fun accentSwatchColor(accent: NormalAccentColor): Color = when (accent) {
    NormalAccentColor.ROASTED_PECAN -> Color(0xFF8A5A3B)
    NormalAccentColor.SAGE_MOSS -> Color(0xFF375436)
    NormalAccentColor.OCEAN_SLATE -> Color(0xFF3B5F7A)
    NormalAccentColor.TERRACOTTA_CLAY -> Color(0xFFB85D43)
    NormalAccentColor.AMBER_OCHRE -> Color(0xFFB57C2E)
    NormalAccentColor.DEEP_PLUM -> Color(0xFF6B425E)
    NormalAccentColor.COBALT_INK -> Color(0xFF354F8C)
    NormalAccentColor.CHARCOAL_STONE -> Color(0xFF4A4542)
}

fun normalLightColorScheme(accent: NormalAccentColor): ColorScheme = when (accent) {
    NormalAccentColor.ROASTED_PECAN -> LearnHarnessLightColors
    NormalAccentColor.SAGE_MOSS -> LearnHarnessLightColors.copy(
        primary = Color(0xFF375436),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCEAD9),
        onPrimaryContainer = Color(0xFF142614),
        secondary = Color(0xFF566B55),
        tertiary = Color(0xFF8A5A3B),
        tertiaryContainer = Color(0xFFF0DCC8),
        onTertiaryContainer = Color(0xFF3B2414),
    )
    NormalAccentColor.OCEAN_SLATE -> LearnHarnessLightColors.copy(
        primary = Color(0xFF3B5F7A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD7E6F2),
        onPrimaryContainer = Color(0xFF13293A),
        secondary = Color(0xFF5C7182),
    )
    NormalAccentColor.TERRACOTTA_CLAY -> LearnHarnessLightColors.copy(
        primary = Color(0xFFB85D43),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF7DFD7),
        onPrimaryContainer = Color(0xFF461A0E),
        secondary = Color(0xFF876257),
    )
    NormalAccentColor.AMBER_OCHRE -> LearnHarnessLightColors.copy(
        primary = Color(0xFFB57C2E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF7E8CF),
        onPrimaryContainer = Color(0xFF3E2607),
        secondary = Color(0xFF826C4E),
    )
    NormalAccentColor.DEEP_PLUM -> LearnHarnessLightColors.copy(
        primary = Color(0xFF6B425E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEFE0EA),
        onPrimaryContainer = Color(0xFF2E1426),
        secondary = Color(0xFF755D6D),
    )
    NormalAccentColor.COBALT_INK -> LearnHarnessLightColors.copy(
        primary = Color(0xFF354F8C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCE4F7),
        onPrimaryContainer = Color(0xFF112045),
        secondary = Color(0xFF586580),
    )
    NormalAccentColor.CHARCOAL_STONE -> LearnHarnessLightColors.copy(
        primary = Color(0xFF4A4542),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE6E2DF),
        onPrimaryContainer = Color(0xFF1F1C1A),
        secondary = Color(0xFF6E6763),
    )
}

fun normalDarkColorScheme(accent: NormalAccentColor): ColorScheme = when (accent) {
    NormalAccentColor.ROASTED_PECAN -> LearnHarnessDarkColors
    NormalAccentColor.SAGE_MOSS -> LearnHarnessDarkColors.copy(
        primary = Color(0xFF95C492),
        onPrimary = Color(0xFF142614),
        primaryContainer = Color(0xFF243B23),
        onPrimaryContainer = Color(0xFFDCEAD9),
        secondary = Color(0xFFA7BAA5),
        tertiary = Color(0xFFD4A27F),
        tertiaryContainer = Color(0xFF473224),
        onTertiaryContainer = Color(0xFFF2E8DF),
    )
    NormalAccentColor.OCEAN_SLATE -> LearnHarnessDarkColors.copy(
        primary = Color(0xFF8FB8D6),
        onPrimary = Color(0xFF13293A),
        primaryContainer = Color(0xFF21394D),
        onPrimaryContainer = Color(0xFFD7E6F2),
        secondary = Color(0xFFA1B4C4),
    )
    NormalAccentColor.TERRACOTTA_CLAY -> LearnHarnessDarkColors.copy(
        primary = Color(0xFFE59982),
        onPrimary = Color(0xFF461A0E),
        primaryContainer = Color(0xFF52271B),
        onPrimaryContainer = Color(0xFFF7DFD7),
        secondary = Color(0xFFC4A197),
    )
    NormalAccentColor.AMBER_OCHRE -> LearnHarnessDarkColors.copy(
        primary = Color(0xFFE2B56E),
        onPrimary = Color(0xFF3E2607),
        primaryContainer = Color(0xFF4B3310),
        onPrimaryContainer = Color(0xFFF7E8CF),
        secondary = Color(0xFFC2AE91),
    )
    NormalAccentColor.DEEP_PLUM -> LearnHarnessDarkColors.copy(
        primary = Color(0xFFC89BB9),
        onPrimary = Color(0xFF2E1426),
        primaryContainer = Color(0xFF412438),
        onPrimaryContainer = Color(0xFFEFE0EA),
        secondary = Color(0xFFB89FB0),
    )
    NormalAccentColor.COBALT_INK -> LearnHarnessDarkColors.copy(
        primary = Color(0xFF8FA8E0),
        onPrimary = Color(0xFF112045),
        primaryContainer = Color(0xFF1F3059),
        onPrimaryContainer = Color(0xFFDCE4F7),
        secondary = Color(0xFFA3AFC9),
    )
    NormalAccentColor.CHARCOAL_STONE -> LearnHarnessDarkColors.copy(
        primary = Color(0xFFB8B0AA),
        onPrimary = Color(0xFF1F1C1A),
        primaryContainer = Color(0xFF36322F),
        onPrimaryContainer = Color(0xFFE6E2DF),
        secondary = Color(0xFFA8A09B),
    )
}

fun learnHarnessColorScheme(
    style: ThemeStyle,
    darkTheme: Boolean,
    normalAccent: NormalAccentColor = NormalAccentColor.ROASTED_PECAN,
): ColorScheme = when (style) {
    ThemeStyle.NORMAL -> if (darkTheme) normalDarkColorScheme(normalAccent) else normalLightColorScheme(normalAccent)
    ThemeStyle.DIGITAL_ART -> if (darkTheme) DigitalArtDarkColors else DigitalArtLightColors
    ThemeStyle.SCI_FI -> if (darkTheme) SciFiDarkColors else SciFiLightColors
    ThemeStyle.HIGH_CONTRAST -> if (darkTheme) HighContrastDarkColors else HighContrastLightColors
    ThemeStyle.FOCUS -> if (darkTheme) FocusDarkColors else FocusLightColors
}

data class ThemePreviewPalette(
    val background: Color,
    val surface: Color,
    val primary: Color,
    val secondary: Color,
    val outline: Color,
)

fun themePreviewPalette(
    style: ThemeStyle,
    normalAccent: NormalAccentColor,
): ThemePreviewPalette = when (style) {
    ThemeStyle.NORMAL -> {
        val scheme = normalLightColorScheme(normalAccent)
        ThemePreviewPalette(
            background = scheme.background,
            surface = scheme.surface,
            primary = scheme.primary,
            secondary = scheme.tertiary,
            outline = scheme.outline,
        )
    }
    ThemeStyle.DIGITAL_ART -> ThemePreviewPalette(
        background = DigitalArtDarkColors.background,
        surface = DigitalArtDarkColors.surface,
        primary = DigitalArtDarkColors.primary,
        secondary = DigitalArtDarkColors.secondary,
        outline = DigitalArtDarkColors.outline,
    )
    ThemeStyle.SCI_FI -> ThemePreviewPalette(
        background = SciFiDarkColors.background,
        surface = SciFiDarkColors.surface,
        primary = SciFiDarkColors.primary,
        secondary = SciFiDarkColors.secondary,
        outline = SciFiDarkColors.primary.copy(alpha = 0.45f),
    )
    ThemeStyle.HIGH_CONTRAST -> ThemePreviewPalette(
        background = HighContrastDarkColors.background,
        surface = HighContrastDarkColors.surface,
        primary = HighContrastDarkColors.primary,
        secondary = HighContrastDarkColors.secondary,
        outline = HighContrastDarkColors.outline,
    )
    ThemeStyle.FOCUS -> ThemePreviewPalette(
        background = FocusLightColors.background,
        surface = FocusLightColors.surface,
        primary = FocusLightColors.primary,
        secondary = FocusLightColors.secondary,
        outline = FocusLightColors.outline,
    )
}

fun learnHarnessTypography(
    fontScale: Float = 1f,
    style: ThemeStyle = ThemeStyle.NORMAL,
): Typography {
    val labelFont = if (style == ThemeStyle.SCI_FI) FontFamily.Monospace else FontFamily.Default
    val headlineWeight = if (style == ThemeStyle.HIGH_CONTRAST) FontWeight.Bold else FontWeight.SemiBold
    val bodyWeight = if (style == ThemeStyle.HIGH_CONTRAST) FontWeight.Medium else FontWeight.Normal
    val labelWeight = if (style == ThemeStyle.HIGH_CONTRAST) FontWeight.Bold else FontWeight.SemiBold
    val bodyLineScale = if (style == ThemeStyle.FOCUS) 1.08f else 1f
    return Typography(
        headlineSmall = TextStyle(
            fontSize = (20f * fontScale).sp,
            lineHeight = (26f * fontScale).sp,
            fontWeight = headlineWeight,
        ),
        titleMedium = TextStyle(
            fontSize = (16f * fontScale).sp,
            lineHeight = (22f * fontScale).sp,
            fontWeight = headlineWeight,
        ),
        titleSmall = TextStyle(
            fontSize = (14f * fontScale).sp,
            lineHeight = (20f * fontScale).sp,
            fontWeight = headlineWeight,
        ),
        bodyLarge = TextStyle(
            fontSize = (15f * fontScale).sp,
            lineHeight = (22f * fontScale * bodyLineScale).sp,
            fontWeight = bodyWeight,
        ),
        bodyMedium = TextStyle(
            fontSize = (14f * fontScale).sp,
            lineHeight = (20f * fontScale * bodyLineScale).sp,
            fontWeight = bodyWeight,
        ),
        bodySmall = TextStyle(
            fontSize = (12f * fontScale).sp,
            lineHeight = (18f * fontScale * bodyLineScale).sp,
            fontWeight = bodyWeight,
        ),
        labelLarge = TextStyle(
            fontSize = (14f * fontScale).sp,
            lineHeight = (18f * fontScale).sp,
            fontWeight = labelWeight,
            fontFamily = labelFont,
        ),
        labelMedium = TextStyle(
            fontSize = (12f * fontScale).sp,
            lineHeight = (16f * fontScale).sp,
            fontWeight = if (style == ThemeStyle.HIGH_CONTRAST) FontWeight.Bold else FontWeight.Medium,
            fontFamily = labelFont,
        ),
        labelSmall = TextStyle(
            fontSize = (11f * fontScale).sp,
            lineHeight = (14f * fontScale).sp,
            fontWeight = labelWeight,
            fontFamily = labelFont,
        ),
    )
}

val LearnHarnessTypography = learnHarnessTypography(1f)

@Composable
fun LearnHarnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    themeStyle: ThemeStyle = ThemeStyle.NORMAL,
    normalAccentColor: NormalAccentColor = NormalAccentColor.ROASTED_PECAN,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = learnHarnessColorScheme(
            style = themeStyle,
            darkTheme = darkTheme,
            normalAccent = normalAccentColor,
        ),
        shapes = learnHarnessShapes(themeStyle),
        typography = learnHarnessTypography(fontScale = fontScale, style = themeStyle),
        content = content,
    )
}
