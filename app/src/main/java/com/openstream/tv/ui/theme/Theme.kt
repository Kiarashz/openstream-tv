package com.openstream.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Background = Color(0xFF0A0E17)
    val Surface = Color(0xFF121826)
    val Card = Color(0xFF192235)
    val CardFocused = Color(0xFF212E47)
    val Accent = Color(0xFF22D3EE)
    val AccentDark = Color(0xFF0891B2)
    val Favorite = Color(0xFFFBBF24)
    val LiveBadge = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val Divider = Color(0xFF25324A)
    val Success = Color(0xFF34D399)
    val Error = Color(0xFFFB7185)
}

private val DarkColors = darkColorScheme(
    primary = AppColors.Accent,
    onPrimary = Color(0xFF042F38),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF042F38),
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.Card,
    onSurfaceVariant = AppColors.TextSecondary,
    error = AppColors.Error,
    onError = Color(0xFF2B060D),
    outline = AppColors.Divider
)

@Composable
fun OpenStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
