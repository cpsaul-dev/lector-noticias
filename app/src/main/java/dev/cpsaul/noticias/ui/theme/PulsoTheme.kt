package dev.cpsaul.noticias.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import dev.cpsaul.noticias.data.local.ThemeMode

/**
 * Tipografía editorial serif reservada exclusivamente para titulares de contenido (§6.3).
 * Cabecera, navegación, Ajustes y botones mantienen la tipografía del sistema.
 */
val EditorialSerifFamily: FontFamily = FontFamily.Serif

/**
 * Paleta Escandinava Clara (Papel y Fiordo):
 * papel cálido #F7F6F2, piedra suave #EFECE6, carbón #1C1E21, azul fiordo #2E5A78 y terracota #B86B4B.
 */
internal val NordicLightScheme = lightColorScheme(
    primary = Color(0xFF2E5A78),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E4EE),
    onPrimaryContainer = Color(0xFF102A3C),
    secondary = Color(0xFF53636E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE6EA),
    onSecondaryContainer = Color(0xFF192730),
    tertiary = Color(0xFFA05838),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3DFD6),
    onTertiaryContainer = Color(0xFF3E1C0E),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF1C1E21),
    surface = Color(0xFFF7F6F2),
    onSurface = Color(0xFF1C1E21),
    surfaceVariant = Color(0xFFEAE6DE),
    // 1.19.0: algo más oscuros para pasar de 4,5:1 (WCAG AA) también sobre las tarjetas más oscuras.
    onSurfaceVariant = Color(0xFF565C64),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F0EA),
    surfaceContainer = Color(0xFFEFECE6),
    surfaceContainerHigh = Color(0xFFE7E3DB),
    surfaceContainerHighest = Color(0xFFDFDAD0),
    outline = Color(0xFF8C8981),
    outlineVariant = Color(0xFFDAD5CB),
    inverseSurface = Color(0xFF1C1E21),
    inverseOnSurface = Color(0xFFF5F3EE)
)

/**
 * Paleta Escandinava Oscura (Pizarra Nórdica):
 * pizarra profunda #141619, piedra oscura #1E2126, papel #ECEAE4, azul hielo #8AB4D0 y arena #D99578.
 */
internal val NordicDarkScheme = darkColorScheme(
    primary = Color(0xFF8AB4D0),
    onPrimary = Color(0xFF0E293A),
    primaryContainer = Color(0xFF1F3E54),
    onPrimaryContainer = Color(0xFFD6E4EE),
    secondary = Color(0xFFB5C3CC),
    onSecondary = Color(0xFF202E37),
    secondaryContainer = Color(0xFF2E3C46),
    onSecondaryContainer = Color(0xFFDFE6EA),
    tertiary = Color(0xFFD99578),
    onTertiary = Color(0xFF3F1D0E),
    tertiaryContainer = Color(0xFF572D1C),
    onTertiaryContainer = Color(0xFFF3DFD6),
    background = Color(0xFF141619),
    onBackground = Color(0xFFECEAE4),
    surface = Color(0xFF141619),
    onSurface = Color(0xFFECEAE4),
    surfaceVariant = Color(0xFF262A31),
    onSurfaceVariant = Color(0xFFA6A9AE),
    surfaceContainerLowest = Color(0xFF0F1114),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1E2126),
    surfaceContainerHigh = Color(0xFF262A31),
    surfaceContainerHighest = Color(0xFF2F343C),
    outline = Color(0xFF7B8088),
    outlineVariant = Color(0xFF343840),
    inverseSurface = Color(0xFFECEAE4),
    inverseOnSurface = Color(0xFF141619)
)

/**
 * Tema Material 3 Expressive de Pulso en estética escandinava (§6.2 de ESTANDAR_DISENO.md):
 * utiliza `MaterialExpressiveTheme` + `MotionScheme.expressive()`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PulsoTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) NordicDarkScheme else NordicLightScheme

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = PulseTypography,
        shapes = PulseShapes,
        content = content
    )
}
