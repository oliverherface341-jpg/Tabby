package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TabulaSemanticColors(
    val nodeWeb: Color,
    val nodeTaught: Color,
    val nodeInferred: Color,
    val edgeGlow: Color,
    val subtleGrid: Color
)

val LocalTabulaColors = staticCompositionLocalOf {
    TabulaSemanticColors(
        nodeWeb = CyanBioluminescent,
        nodeTaught = MintElectric,
        nodeInferred = AmberSpark,
        edgeGlow = ObsidianOutline,
        subtleGrid = ObsidianSurfaceVariant
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = CyanBioluminescent,
    onPrimary = ObsidianBg,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = TextPrimaryDark,
    secondary = MintElectric,
    onSecondary = ObsidianBg,
    secondaryContainer = MintContainerDark,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = AmberSpark,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = TextPrimaryDark,
    error = CoralAlert,
    onError = ObsidianBg,
    errorContainer = CoralContainerDark,
    onErrorContainer = TextPrimaryDark,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = ObsidianOutline,
    outlineVariant = ObsidianSurfaceVariant
)

private val LightColorScheme = lightColorScheme(
    primary = SkyDeep,
    onPrimary = Color.White,
    primaryContainer = SkyContainerLight,
    onPrimaryContainer = TextPrimaryLight,
    secondary = EmeraldDeep,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = AmberDeep,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = TextPrimaryLight,
    error = RedDeep,
    onError = Color.White,
    errorContainer = RedContainerLight,
    onErrorContainer = TextPrimaryLight,
    background = PaperBg,
    onBackground = TextPrimaryLight,
    surface = PaperSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = PaperOutline,
    outlineVariant = PaperSurfaceVariant
)

private val TabulaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TabulaTheme(
    darkTheme: Boolean = true, // Default to Obsidian Neural Lab; follows toggle or dark-first precision aesthetic
    content: @Composable () -> Unit
) {
    val useDark = darkTheme || isSystemInDarkTheme()
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val semanticColors = if (useDark) {
        TabulaSemanticColors(
            nodeWeb = CyanBioluminescent,
            nodeTaught = MintElectric,
            nodeInferred = AmberSpark,
            edgeGlow = ObsidianOutline,
            subtleGrid = ObsidianSurfaceVariant
        )
    } else {
        TabulaSemanticColors(
            nodeWeb = SkyDeep,
            nodeTaught = EmeraldDeep,
            nodeInferred = AmberDeep,
            edgeGlow = PaperOutline,
            subtleGrid = PaperSurfaceVariant
        )
    }

    CompositionLocalProvider(LocalTabulaColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TabulaTypography,
            shapes = TabulaShapes,
            content = content
        )
    }
}
