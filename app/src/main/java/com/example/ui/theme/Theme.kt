package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val AlMufakiraColorScheme = lightColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    primaryContainer = AccentSoftBlue,
    onPrimaryContainer = AccentHoverBlue,
    secondary = MutedGray,
    onSecondary = Color.White,
    secondaryContainer = SurfaceGray,
    onSecondaryContainer = InkDark,
    background = AppBg,
    onBackground = InkDark,
    surface = AppBg,
    onSurface = InkDark,
    surfaceVariant = SurfaceGray,
    onSurfaceVariant = MutedGray,
    surfaceContainerLowest = AppBg,
    surfaceContainerLow = SurfaceGray,
    surfaceContainer = SurfaceGray,
    surfaceContainerHigh = Color(0xFFF2F2F2),
    surfaceContainerHighest = Color(0xFFEAEAEA),
    outline = LineGray,
    outlineVariant = LineGray,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerSoftRed,
    onErrorContainer = DangerRed,
)

private val AlMufakiraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AlMufakiraTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = AlMufakiraColorScheme,
            typography = Typography,
            shapes = AlMufakiraShapes,
            content = content,
        )
    }
}
