package com.legendjournal.app

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

class Look(val name: String, val accent: Color, val back: Color, val card: Color, val raised: Color,
           val text: Color, val chosen: Color, val light: Boolean = false)

val LOOKS = listOf(
    Look("Gold Night", Color(0xFFD4AF37), Color(0xFF10131F), Color(0xFF1A1F30), Color(0xFF252B40), Color(0xFFEDE8DA), Color(0xFF4A4020)),
    Look("Red Journal", Color(0xFFFF5A66), Color(0xFF141416), Color(0xFF202023), Color(0xFF2C2C31), Color(0xFFF1E8DA), Color(0xFF5A1D24)),
    Look("Ocean", Color(0xFF5CC8E8), Color(0xFF0C1620), Color(0xFF142432), Color(0xFF1E3345), Color(0xFFE3F0F5), Color(0xFF17475A)),
    Look("Forest", Color(0xFF8FCB81), Color(0xFF0F1712), Color(0xFF19261D), Color(0xFF243529), Color(0xFFE7EFE3), Color(0xFF2C4A2B)),
    Look("Lavender", Color(0xFFC3A6FF), Color(0xFF14111F), Color(0xFF1F1A30), Color(0xFF2B2542), Color(0xFFECE7F7), Color(0xFF43356B)),
    Look("Paper (light)", Color(0xFF8A2B22), Color(0xFFF7F1E3), Color(0xFFEFE6D2), Color(0xFFE5D9BF), Color(0xFF2B2620), Color(0xFFF0CFC4), true)
)

var chosenLook by mutableIntStateOf(0)
fun loadLook(c: Context) { chosenLook = c.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("look", 0).coerceIn(LOOKS.indices) }
fun saveLook(c: Context, i: Int) { c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putInt("look", i).apply(); chosenLook = i }

private fun scheme(l: Look) = (if (l.light) lightColorScheme() else darkColorScheme()).copy(
    primary = l.accent, onPrimary = l.back, secondary = l.accent, onSecondary = l.back,
    secondaryContainer = l.chosen, onSecondaryContainer = l.text,
    background = l.back, onBackground = l.text, surface = l.back, onSurface = l.text,
    surfaceVariant = l.raised, onSurfaceVariant = l.text.copy(alpha = 0.75f),
    surfaceContainer = l.card, surfaceContainerHigh = l.card, surfaceContainerHighest = l.raised,
    outline = l.text.copy(alpha = 0.4f))

// Serif headings give it the feel of a book. Body text stays plain and easy to read.
private val base = Typography()
private val type = base.copy(
    headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif),
    titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif),
    titleMedium = base.titleMedium.copy(fontFamily = FontFamily.Serif)
)

@Composable fun LegendTheme(content: @Composable () -> Unit) {
    val look = LOOKS[chosenLook]
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = look.light
                isAppearanceLightNavigationBars = look.light
            }
        }
    }
    MaterialTheme(colorScheme = scheme(look), typography = type,
        shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp)),
        content = content)
}
