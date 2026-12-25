package dev.cpsaul.noticias.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Medidas fijas del estilo Fiordo. Toda pantalla nueva usa estos valores en vez de números sueltos,
 * para que márgenes y esquinas sean iguales en Portada, Artículos, lector, Perfil y Ajustes.
 */
object Fiordo {
    /** Margen lateral de cada pantalla. */
    val gutter = 20.dp

    /** Relleno interior de una tarjeta o fila. */
    val inset = 16.dp

    /** Separación pequeña entre elementos de una misma fila. */
    val gapSmall = 8.dp

    /** Separación normal entre bloques. */
    val gap = 12.dp

    /** Separación grande entre secciones. */
    val gapLarge = 24.dp

    /** Tamaño mínimo de todo lo que se toca (accesibilidad). */
    val minTouch = 48.dp

    /** Esquina pequeña: chips, etiquetas, miniaturas y campos. */
    val cornerSmall = RoundedCornerShape(8.dp)

    /** Esquina de tarjeta: tarjetas, fotos grandes y bloques de IA. */
    val cornerCard = RoundedCornerShape(16.dp)

    /** Esquina de hoja: menús flotantes y hojas inferiores. */
    val cornerSheet = RoundedCornerShape(24.dp)

    /** Burbuja propia de una conversación («Preguntar»): esquina de tarjeta salvo la de abajo a la derecha. */
    val bubbleMine = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp)

    /** Burbuja de respuesta: esquina de tarjeta salvo la de abajo a la izquierda. */
    val bubbleReply = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
}

/** Formas de Material alineadas con las esquinas Fiordo. */
internal val PulseShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = Fiordo.cornerSmall,
    medium = Fiordo.cornerCard,
    large = Fiordo.cornerCard,
    extraLarge = Fiordo.cornerSheet
)

/**
 * Escala tipográfica Fiordo: interfaz y titulares de las listas en sans del sistema con
 * interlineado amplio; el serif queda para el titular y los encabezados dentro del lector (ver [FiordoText]).
 */
internal val PulseTypography: Typography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(lineHeight = 26.sp),
        bodyMedium = base.bodyMedium.copy(lineHeight = 22.sp),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp)
    )
}

/** Estilos editoriales con nombre, para no repetir tamaños sueltos en cada pantalla. */
object FiordoText {
    /** Nombre de la mancheta («The Voile») y título de cada sección principal. */
    val masthead: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineSmall.copy(
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp
        )

    /**
     * Acción escrita de las barras de arriba («Escuchar», «Buscar», «Perfil», «Guardar», «Más»): palabras
     * en lugar de iconos, en minúsculas normales y sans, como el resto de Fiordo (1.29.1).
     */
    val headerAction: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelLarge.copy(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp
        )

    /** Titular de la noticia principal de Portada (sans, como pide Fiordo). */
    val leadHeadline: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineSmall.copy(
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.2).sp
        )

    /** Titular de la noticia principal en tablet, centrado bajo la foto (1.41.0). */
    val frontHeadline: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineLarge.copy(
            fontSize = 32.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.4).sp
        )

    /** Titular de la primera noticia de una categoría en tablet, al lado de su foto (1.41.0). */
    val sideLeadHeadline: TextStyle
        @Composable @ReadOnlyComposable
        get() = frontHeadline.copy(fontSize = 27.sp, lineHeight = 34.sp)

    /** Titular de una noticia en una lista (sans). */
    val storyHeadline: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium.copy(lineHeight = 22.sp)

    /** Titular de un artículo abierto en el lector. */
    val articleTitle: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineMedium.copy(
            fontFamily = EditorialSerifFamily,
            fontWeight = FontWeight.SemiBold
        )

    /** Encabezados dentro del cuerpo de un artículo (# , ## y ###). */
    val bodyHeading1: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineSmall.copy(fontFamily = EditorialSerifFamily, fontWeight = FontWeight.Bold)

    val bodyHeading2: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleLarge.copy(fontFamily = EditorialSerifFamily, fontWeight = FontWeight.SemiBold)

    val bodyHeading3: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium.copy(fontFamily = EditorialSerifFamily, fontWeight = FontWeight.SemiBold)

    /** Nombre del medio junto a su icono, en las tarjetas y en el lector (1.40.0). */
    val sourceName: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp
        )

    /** Rótulo pequeño de una sección, en mayúsculas discretas. */
    val eyebrow: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)

    /** Etiqueta de sección en mayúsculas (Ajustes, Perfil, Fuentes). */
    val sectionLabel: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)

    /** Título de una subpantalla (Ajustes, Fuentes, Acerca de…). */
    val screenTitle: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )
}
