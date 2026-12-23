package com.wakedna.alarm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WakeDarkColorScheme = darkColorScheme(
    primary = WakeOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1F10),
    onPrimaryContainer = Color(0xFFFFD8C7),
    secondary = WakeTeal,
    onSecondary = Color(0xFF042230),
    secondaryContainer = Color(0xFF103447),
    onSecondaryContainer = Color(0xFFC9EEFF),
    tertiary = WakeMint,
    onTertiary = Color(0xFF032A1B),
    background = DarkBg,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = DarkOutline,
    error = WakeRed,
    onError = Color.White
)

@Composable
fun WakeDnaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WakeDarkColorScheme,
        typography = WakeDnaTypography,
        content = content
    )
}
