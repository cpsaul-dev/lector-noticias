package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/**
 * Cuánto más tiene que moverse el dedo en horizontal para que un pager (pestañas, categorías,
 * artículos del lector) se quede con el gesto, frente a lo que necesita una lista vertical.
 *
 * Con el doble (1.12.2) un pulgar que arrancaba en arco pasaba el umbral antes de empezar a bajar y
 * la pantalla se deslizaba de lado (Saúl, 1.33). Con el triple (24 dp) ese arranque ya no basta.
 */
const val PAGER_TOUCH_SLOP_FACTOR = 3f

/** tan(60°): un gesto es horizontal si se aparta como mucho 30° de la horizontal, como en Compose. */
private const val HORIZONTAL_RATIO = 1.732f

/** Por debajo de esta fracción de página, un pager que se está colocando ya parece quieto. */
private const val SETTLING_FRACTION = 0.15f

/**
 * Umbral táctil que depende de la dirección del dedo. Mientras el gesto no sea claramente
 * horizontal es inalcanzable, y si pasa a ser vertical queda así hasta que se levanta el dedo.
 */
internal class HorizontalLockViewConfiguration(
    private val base: ViewConfiguration,
    private val factor: Float
) : ViewConfiguration by base {
    private var dx = 0f
    private var dy = 0f
    private var lockedVertical = false

    private val isHorizontal: Boolean get() = abs(dx) >= abs(dy) * HORIZONTAL_RATIO

    fun reset() {
        dx = 0f
        dy = 0f
        lockedVertical = false
    }

    fun add(change: Offset) {
        dx += change.x
        dy += change.y
        if (abs(dy) >= base.touchSlop && !isHorizontal) lockedVertical = true
    }

    override val touchSlop: Float
        get() = if (lockedVertical || !isHorizontal) Float.MAX_VALUE else base.touchSlop * factor
}

/** La configuración de la pantalla sin tocar, para devolvérsela al contenido de cada página. */
private val LocalUnscaledViewConfiguration = staticCompositionLocalOf<ViewConfiguration?> { null }

/** Sigue el dedo antes que nadie (pasada inicial, sin consumir) y aplica el umbral por dirección. */
@Composable
private fun HorizontalGestureLock(
    factor: Float,
    onFingerDown: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val base = LocalUnscaledViewConfiguration.current ?: LocalViewConfiguration.current
    val locked = remember(base, factor) { HorizontalLockViewConfiguration(base, factor) }
    Box(
        modifier = Modifier.pointerInput(locked) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                locked.reset()
                onFingerDown(true)
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        locked.add(change.positionChangeIgnoreConsumed())
                    } while (event.changes.any { it.pressed })
                } finally {
                    onFingerDown(false)
                }
            }
        },
        propagateMinConstraints = true
    ) {
        CompositionLocalProvider(
            LocalUnscaledViewConfiguration provides base,
            LocalViewConfiguration provides locked,
            content = content
        )
    }
}

/**
 * Envuelve un `HorizontalPager` para que solo se mueva con un gesto claramente horizontal
 * ([PAGER_TOUCH_SLOP_FACTOR]), también donde no hay una lista que compita (la cabecera).
 *
 * [content] recibe el valor para `userScrollEnabled`: es `false` mientras la página termina de
 * colocarse sin ningún dedo encima. Compose da al pager cualquier toque durante esa animación, sin
 * mirar la dirección, y al bajar justo después de cambiar de página la pantalla se iba de lado.
 *
 * El contenido de cada página debe ir dentro de [PageContentSlop], que le devuelve el umbral normal.
 */
@Composable
fun PagerGestureSlop(state: PagerState, content: @Composable (userScrollEnabled: Boolean) -> Unit) {
    var fingerDown by remember { mutableStateOf(false) }
    val userScrollEnabled by remember(state) {
        derivedStateOf {
            fingerDown || !state.isScrollInProgress ||
                abs(state.currentPageOffsetFraction) >= SETTLING_FRACTION
        }
    }
    HorizontalGestureLock(factor = PAGER_TOUCH_SLOP_FACTOR, onFingerDown = { fingerDown = it }) {
        content(userScrollEnabled)
    }
}

/**
 * Coloca la página en la mitad de tiempo que el valor por defecto (unos 250 ms en vez de 450), para
 * que dos deslizamientos seguidos cuenten los dos: durante el tramo final el pager no atiende al dedo.
 */
@Composable
fun quickPagerFling(state: PagerState): TargetedFlingBehavior = PagerDefaults.flingBehavior(
    state = state,
    snapAnimationSpec = spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = 1f)
)

/** Lo que le sobra a la fila al llegar a su tope no pasa al pager de fuera. */
private object KeepHorizontalScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(available.x, 0f)
}

/**
 * Para una fila que se desliza en horizontal dentro de un pager (las categorías de Artículos): no se
 * mueve al bajar el dedo sobre ella y, al llegar a su tope, no arrastra la pestaña.
 * [content] recibe el `modifier` que debe llevar la fila.
 */
@Composable
fun RowGestureLock(content: @Composable (rowModifier: Modifier) -> Unit) {
    HorizontalGestureLock(factor = 1f, onFingerDown = {}) {
        content(Modifier.nestedScroll(KeepHorizontalScroll))
    }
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
