package dev.cpsaul.noticias.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Accesibilidad (1.15.0): el texto de Fiordo, claro y oscuro, se lee con al menos 4,5:1 (WCAG AA)
 * sobre los fondos donde aparece; los bordes de controles, con al menos 3:1.
 */
class ColorContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb).toDouble() / minOf(la, lb).toDouble()
    }

    private fun check(name: String, scheme: ColorScheme) {
        val text = listOf(
            "onSurface/surface" to (scheme.onSurface to scheme.surface),
            "onSurfaceVariant/surface" to (scheme.onSurfaceVariant to scheme.surface),
            "onSurfaceVariant/surfaceContainer" to (scheme.onSurfaceVariant to scheme.surfaceContainer),
            "onSurfaceVariant/surfaceContainerHighest" to (scheme.onSurfaceVariant to scheme.surfaceContainerHighest),
            "primary/surface" to (scheme.primary to scheme.surface),
            "primary/surfaceContainer" to (scheme.primary to scheme.surfaceContainer),
            "onPrimary/primary" to (scheme.onPrimary to scheme.primary),
            "onPrimaryContainer/primaryContainer" to (scheme.onPrimaryContainer to scheme.primaryContainer),
            "onSecondaryContainer/secondaryContainer" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "onTertiaryContainer/tertiaryContainer" to (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "tertiary/surface" to (scheme.tertiary to scheme.surface),
            "onTertiary/tertiary" to (scheme.onTertiary to scheme.tertiary)
        )
        text.forEach { (pair, colors) ->
            val r = ratio(colors.first, colors.second)
            assertTrue("$name $pair = ${"%.2f".format(r)} < 4.5", r >= 4.5)
        }
        val outline = ratio(scheme.outline, scheme.surface)
        assertTrue("$name outline/surface = ${"%.2f".format(outline)} < 3", outline >= 3.0)
    }

    @Test
    fun lightThemeIsReadable() = check("Claro", NordicLightScheme)

    @Test
    fun darkThemeIsReadable() = check("Oscuro", NordicDarkScheme)
}
