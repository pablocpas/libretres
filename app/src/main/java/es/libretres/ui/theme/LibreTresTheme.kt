package es.libretres.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults

/**
 * Paleta propia de LibreTres. La app es oscura siempre: el catálogo se ve
 * sobre imágenes y los directos sobre negro, así que el tema claro no aporta y
 * el reproductor ya impone fondo negro. Neutros compartidos con openrtve; cada
 * app pone su acento.
 */
private val Accent = Color(0xFFFF8A3D)
private val OnAccent = Color(0xFF241206)
private val Background = Color(0xFF090A0F)
private val OnBackground = Color(0xFFF2F2F5)
private val SurfaceColor = Color(0xFF141620)
private val SurfaceVariant = Color(0xFF232636)

private val MobileColors = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = Color(0xFF4A2A12),
    onPrimaryContainer = Color(0xFFFFDCC7),
    secondary = Color(0xFF9FB6D8),
    onSecondary = Color(0xFF122031),
    secondaryContainer = Color(0xFF1F2B3D),
    onSecondaryContainer = Color(0xFFD9E6F7),
    tertiary = Color(0xFFC5A888),
    onTertiary = Color(0xFF2B1D10),
    tertiaryContainer = Color(0xFF33271D),
    onTertiaryContainer = Color(0xFFF3E2D0),
    background = Background,
    onBackground = OnBackground,
    surface = SurfaceColor,
    onSurface = OnBackground,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnBackground.copy(alpha = 0.8f),
    outline = Color(0xFF3C4152),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0A0A),
)

private val TvColors = androidx.tv.material3.darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = Color(0xFF4A2A12),
    onPrimaryContainer = Color(0xFFFFDCC7),
    secondary = Color(0xFF9FB6D8),
    onSecondary = Color(0xFF122031),
    secondaryContainer = Color(0xFF1F2B3D),
    onSecondaryContainer = Color(0xFFD9E6F7),
    background = Background,
    onBackground = OnBackground,
    surface = SurfaceColor,
    onSurface = OnBackground,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnBackground.copy(alpha = 0.8f),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0A0A),
)

@Composable
fun LibreTresTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MobileColors, content = content)
}

/**
 * Tema de TV. Envuelve el contenido en una `Surface` de tv-material para que
 * `LocalContentColor` sea claro (sin ella el texto sale negro) y aplica también el
 * tema de Material 3 móvil por si algún componente de esa librería se usa en TV.
 */
@Composable
fun LibreTresTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MobileColors) {
        androidx.tv.material3.MaterialTheme(colorScheme = TvColors) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                colors = SurfaceDefaults.colors(containerColor = Background, contentColor = OnBackground),
            ) {
                content()
            }
        }
    }
}
