package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = Vermilion,
    onPrimary = Color(0xFF1A0402),
    primaryContainer = VermilionContainer,
    onPrimaryContainer = OnVermilionContainer,
    secondary = AmberBubble,
    onSecondary = Color(0xFF2B1B00),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = JadeReady,
    onTertiary = Color(0xFF032118),
    tertiaryContainer = JadeContainer,
    onTertiaryContainer = OnJadeContainer,
    background = InkVoid,
    onBackground = InkChalk,
    surface = InkSurface,
    onSurface = InkChalk,
    surfaceVariant = InkSurfaceElevated,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = InkVoid,
    surfaceContainerLow = InkSurface,
    surfaceContainer = InkSurfaceElevated,
    surfaceContainerHigh = InkSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2C3242),
    outline = InkOutline,
    outlineVariant = InkOutlineSubtle,
    error = SignalError,
    onError = Color(0xFF2B070A),
    errorContainer = SignalErrorContainer,
    onErrorContainer = OnSignalErrorContainer,
)

private val StudioLightColorScheme = lightColorScheme(
    primary = VermilionDark,
    onPrimary = Color.White,
    primaryContainer = PaperVermilionContainer,
    onPrimaryContainer = PaperOnVermilionContainer,
    secondary = PaperAmber,
    onSecondary = Color.White,
    secondaryContainer = PaperAmberContainer,
    onSecondaryContainer = Color(0xFF3E2200),
    tertiary = PaperJade,
    onTertiary = Color.White,
    tertiaryContainer = PaperJadeContainer,
    onTertiaryContainer = Color(0xFF053829),
    background = PaperBg,
    onBackground = PaperInk,
    surface = PaperSurface,
    onSurface = PaperInk,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = PaperMuted,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = Color(0xFFF6F1EA),
    surfaceContainer = PaperElevated,
    surfaceContainerHigh = Color(0xFFEBE4D8),
    surfaceContainerHighest = Color(0xFFE2D9CA),
    outline = PaperOutline,
    outlineVariant = Color(0xFFE7DFD3),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MangaDubTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = StudioShapes,
        content = content,
    )
}
