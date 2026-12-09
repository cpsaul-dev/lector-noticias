package dev.cpsaul.noticias.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/**
 * Cuánto más tiene que moverse el dedo en horizontal para que un pager (pestañas, categorías,
 * artículos del lector) se quede con el gesto, frente a lo que necesita una lista vertical.
 *
 * Con el mismo umbral en los dos ejes ganaba el primero que lo pasaba: un scroll que arrancaba
 * algo torcido (por debajo de 45°) se lo llevaba el pager y la pantalla se deslizaba de lado
 * (Saúl, 1.11). Con el doble, el pager solo gana si el gesto es claramente horizontal
 * (por debajo de unos 26° respecto a la horizontal); un deslizamiento normal sigue funcionando.
 */
const val PAGER_TOUCH_SLOP_FACTOR = 2f

/** Umbral que tendrá un pager envuelto en [PagerGestureSlop], a partir del de la pantalla. */
internal fun pagerTouchSlop(baseSlop: Float): Float = baseSlop * PAGER_TOUCH_SLOP_FACTOR

private class ScaledSlopViewConfiguration(
    private val base: ViewConfiguration,
    factor: Float
) : ViewConfiguration by base {
    override val touchSlop: Float = base.touchSlop * factor
}

/** La configuración de la pantalla sin escalar, para devolvérsela al contenido de cada página. */
private val LocalUnscaledViewConfiguration = staticCompositionLocalOf<ViewConfiguration?> { null }

/**
 * Envuelve un `HorizontalPager` para que pida un gesto claramente horizontal ([PAGER_TOUCH_SLOP_FACTOR]).
 * El contenido de cada página debe ir dentro de [PageContentSlop], que le devuelve el umbral normal:
 * si no, las listas de dentro también tendrían el umbral grande.
 */
@Composable
fun PagerGestureSlop(content: @Composable () -> Unit) {
    val base = LocalUnscaledViewConfiguration.current ?: LocalViewConfiguration.current
    val scaled = remember(base) { ScaledSlopViewConfiguration(base, PAGER_TOUCH_SLOP_FACTOR) }
    CompositionLocalProvider(
        LocalUnscaledViewConfiguration provides base,
        LocalViewConfiguration provides scaled,
        content = content
    )
}

/** Devuelve el umbral normal dentro de una página de un pager envuelto en [PagerGestureSlop]. */
@Composable
fun PageContentSlop(content: @Composable () -> Unit) {
    val base = LocalUnscaledViewConfiguration.current
    if (base == null) {
        content()
    } else {
        CompositionLocalProvider(LocalViewConfiguration provides base, content = content)
    }
}
