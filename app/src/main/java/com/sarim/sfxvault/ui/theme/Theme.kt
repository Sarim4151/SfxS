package com.sarim.sfxvault.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val StudioObsidian = Color(0xFF0B0D12)
val StudioSurface = Color(0xFF141821)
val StudioSurfaceHigh = Color(0xFF1C2230)
val StudioEmerald = Color(0xFF00E5A0)
val StudioCoral = Color(0xFFFF6B4A)
val StudioTextPrimary = Color(0xFFF2F4F8)
val StudioTextMuted = Color(0xFF8F9BB3)
val StudioBorder = Color(0xFF262E40)

private val SfxDarkColorScheme = darkColorScheme(
    primary = StudioEmerald,
    onPrimary = Color(0xFF042219),
    secondary = StudioCoral,
    onSecondary = Color.White,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurfaceHigh,
    onSurfaceVariant = StudioTextMuted,
    outline = StudioBorder
)

@Composable
fun SfxVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SfxDarkColorScheme,
        content = content
    )
}
