package com.synapse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.synapse.app.data.AppColorTheme
import com.synapse.app.data.AppFontChoice

private val Canvas = Color(0xFFF7F7F5)
private val Surface = Color(0xFFFFFFFF)
private val Ink = Color(0xFF202520)
private val MutedInk = Color(0xFF626A63)
private val Green = Color(0xFF446957)
private val PaleGreen = Color(0xFFE8EEE9)
private val Hairline = Color(0xFFE6E8E3)

private val ForestColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = PaleGreen,
    onPrimaryContainer = Ink,
    secondary = Color(0xFF68796A),
    background = Canvas,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1F2EF),
    onSurfaceVariant = MutedInk,
    outline = Hairline,
    error = Color(0xFFB34336)
)

private val MidnightColors = darkColorScheme(
    primary = Color(0xFFA8C9B2),
    onPrimary = Color(0xFF173124),
    primaryContainer = Color(0xFF314A3B),
    onPrimaryContainer = Color(0xFFE0F0E4),
    secondary = Color(0xFFB8C9B8),
    background = Color(0xFF171A17),
    onBackground = Color(0xFFE4E8E2),
    surface = Color(0xFF202420),
    onSurface = Color(0xFFE4E8E2),
    surfaceVariant = Color(0xFF2C322D),
    onSurfaceVariant = Color(0xFFB8C0B8),
    outline = Color(0xFF434B44),
    error = Color(0xFFFFB4A9)
)

@Composable
fun SynapseTheme(
    theme: AppColorTheme = AppColorTheme.FOREST,
    fontChoice: AppFontChoice = AppFontChoice.SYSTEM,
    content: @Composable () -> Unit
) {
    val colorScheme = when (theme) {
        AppColorTheme.FOREST -> ForestColors
        AppColorTheme.MIDNIGHT -> MidnightColors
        AppColorTheme.OCEAN -> lightColorScheme(
            primary = Color(0xFF176B72),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD4ECEC),
            onPrimaryContainer = Color(0xFF102F32),
            secondary = Color(0xFF4F7378),
            background = Color(0xFFF2F8F8),
            onBackground = Color(0xFF172729),
            surface = Color.White,
            onSurface = Color(0xFF172729),
            surfaceVariant = Color(0xFFE6F0F0),
            onSurfaceVariant = Color(0xFF526669),
            outline = Color(0xFFD2E1E1),
            error = Color(0xFFB34336)
        )
        AppColorTheme.SAND -> lightColorScheme(
            primary = Color(0xFF76552D),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFEEDFC8),
            onPrimaryContainer = Color(0xFF332414),
            secondary = Color(0xFF806D56),
            background = Color(0xFFFAF6EF),
            onBackground = Color(0xFF2C2923),
            surface = Color(0xFFFFFCF7),
            onSurface = Color(0xFF2C2923),
            surfaceVariant = Color(0xFFF1EADF),
            onSurfaceVariant = Color(0xFF6D655A),
            outline = Color(0xFFE4D9C8),
            error = Color(0xFFB34336)
        )
    }
    val fontFamily = when (fontChoice) {
        AppFontChoice.SYSTEM -> FontFamily.Default
        AppFontChoice.SERIF -> FontFamily.Serif
        AppFontChoice.MONOSPACE -> FontFamily.Monospace
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typographyFor(fontFamily),
        content = content
    )
}

private fun typographyFor(fontFamily: FontFamily): Typography {
    val defaults = Typography()
    return defaults.copy(
        displayLarge = defaults.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = defaults.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = defaults.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = defaults.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = defaults.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = defaults.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = defaults.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = defaults.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = defaults.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = defaults.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = defaults.labelSmall.copy(fontFamily = fontFamily)
    )
}
