package com.legendjournal.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

private val Gold = Color(0xFFD4AF37)
private val Night = Color(0xFF10131F)
private val Ink = Color(0xFF1A1F30)
private val Raised = Color(0xFF252B40)
private val Parchment = Color(0xFFEDE8DA)

private val colors = darkColorScheme(
    primary = Gold, onPrimary = Night, secondary = Gold, onSecondary = Night,
    secondaryContainer = Color(0xFF4A4020), onSecondaryContainer = Parchment,
    background = Night, onBackground = Parchment, surface = Night, onSurface = Parchment,
    surfaceVariant = Raised, onSurfaceVariant = Color(0xFFBDB8A8),
    surfaceContainer = Ink, surfaceContainerHigh = Ink, surfaceContainerHighest = Raised,
    outline = Color(0xFF6B6650)
)

// Serif headings give it the feel of a book. Body text stays plain and easy to read.
private val base = Typography()
private val type = base.copy(
    headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif),
    titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif),
    titleMedium = base.titleMedium.copy(fontFamily = FontFamily.Serif)
)

@Composable fun LegendTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = colors, typography = type,
    shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp)),
    content = content)
