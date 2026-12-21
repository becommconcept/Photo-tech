package com.becommconcept.phototech.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.becommconcept.phototech.model.ThemeMode

/** Couleur d'accent : teinte claire pour le thème sombre, teinte foncée pour le thème clair. */
data class Accent(val name: String, val onDark: Color, val onLight: Color)

val Accents = listOf(
    Accent("Bleu", Color(0xFF7AB8FF), Color(0xFF1F5FBF)),
    Accent("Indigo", Color(0xFF9FA8FF), Color(0xFF3F4BB8)),
    Accent("Violet", Color(0xFFC3A1FF), Color(0xFF6A3DB8)),
    Accent("Rose", Color(0xFFFF9EC7), Color(0xFFB8336F)),
    Accent("Corail", Color(0xFFFF9F8A), Color(0xFFB8432B)),
    Accent("Orange", Color(0xFFFFB870), Color(0xFFA35200)),
    Accent("Ambre", Color(0xFFFFD166), Color(0xFF7F5900)),
    Accent("Vert", Color(0xFF7EDC9A), Color(0xFF1F7A3D)),
    Accent("Turquoise", Color(0xFF6FE0D6), Color(0xFF00756C)),
    Accent("Sable", Color(0xFFE3CFA8), Color(0xFF7A6236)),
)

val DangerDark = Color(0xFFFF8A80)
val DangerLight = Color(0xFFB3261E)

@Composable
fun PhotoTechTheme(mode: ThemeMode, accentIndex: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val accent = Accents[accentIndex.coerceIn(0, Accents.lastIndex)]
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent.onDark,
            onPrimary = Color(0xFF101114),
            primaryContainer = accent.onDark.copy(alpha = 0.22f).compositeOver(Color(0xFF16181D)),
            onPrimaryContainer = Color(0xFFF2F3F5),
            secondary = accent.onDark,
            background = Color(0xFF0E0F12),
            onBackground = Color(0xFFF2F3F5),
            surface = Color(0xFF0E0F12),
            onSurface = Color(0xFFF2F3F5),
            surfaceVariant = Color(0xFF1C1E24),
            onSurfaceVariant = Color(0xFFB4B8C2),
            surfaceContainer = Color(0xFF16181D),
            surfaceContainerHigh = Color(0xFF1C1E24),
            outline = Color(0xFF3A3D46),
            error = DangerDark,
        )
    } else {
        lightColorScheme(
            primary = accent.onLight,
            onPrimary = Color.White,
            primaryContainer = accent.onLight.copy(alpha = 0.14f).compositeOver(Color.White),
            onPrimaryContainer = Color(0xFF16181D),
            secondary = accent.onLight,
            background = Color(0xFFF7F7F9),
            onBackground = Color(0xFF16181D),
            surface = Color(0xFFF7F7F9),
            onSurface = Color(0xFF16181D),
            surfaceVariant = Color(0xFFECEDF1),
            onSurfaceVariant = Color(0xFF4A4E58),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFECEDF1),
            outline = Color(0xFFC6C8CF),
            error = DangerLight,
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(
        red = red * a + background.red * (1 - a),
        green = green * a + background.green * (1 - a),
        blue = blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}
