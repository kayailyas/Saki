package com.yazboz.sakiplayer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * Yalnızca koyu tema (saki.md §3). OLED dostu katmanlı koyu palet,
 * light tema şeması bilinçli olarak yoktur.
 */
private val SakiColorScheme = darkColorScheme(
    primary = SakiAccent,
    onPrimary = SakiTextPrimary,
    background = SakiBackground,
    onBackground = SakiTextPrimary,
    surface = SakiSurface,
    onSurface = SakiTextPrimary,
    surfaceVariant = SakiSurfaceLight,
    onSurfaceVariant = SakiTextSecondary,
    secondary = SakiAccent,
    onSecondary = SakiTextPrimary,
    tertiary = SakiAccent,
    onTertiary = SakiTextPrimary,
)

@Composable
fun SakiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SakiColorScheme,
        content = content,
    )
}
