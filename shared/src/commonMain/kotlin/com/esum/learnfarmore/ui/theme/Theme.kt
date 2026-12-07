package com.esum.learnfarmore.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

fun learnHarnessTypography(fontScale: Float = 1f): Typography = Typography(
    headlineSmall = TextStyle(
        fontSize = (20f * fontScale).sp,
        lineHeight = (26f * fontScale).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = (16f * fontScale).sp,
        lineHeight = (22f * fontScale).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = (14f * fontScale).sp,
        lineHeight = (20f * fontScale).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = (15f * fontScale).sp,
        lineHeight = (22f * fontScale).sp,
    ),
    bodyMedium = TextStyle(
        fontSize = (14f * fontScale).sp,
        lineHeight = (20f * fontScale).sp,
    ),
    bodySmall = TextStyle(
        fontSize = (12f * fontScale).sp,
        lineHeight = (18f * fontScale).sp,
    ),
    labelLarge = TextStyle(
        fontSize = (14f * fontScale).sp,
        lineHeight = (18f * fontScale).sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = (12f * fontScale).sp,
        lineHeight = (16f * fontScale).sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = (11f * fontScale).sp,
        lineHeight = (14f * fontScale).sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

val LearnHarnessTypography = learnHarnessTypography(1f)

@Composable
fun LearnHarnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) LearnHarnessDarkColors else LearnHarnessLightColors,
        shapes = LearnHarnessShapes,
        typography = learnHarnessTypography(fontScale),
        content = content,
    )
}
