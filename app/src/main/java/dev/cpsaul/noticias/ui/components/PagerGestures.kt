package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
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

/** Lo que se espera a un pager quieto entre dos páginas antes de colocarlo. */
private const val STUCK_WAIT_MS = 100L

/**
 * Umbral táctil que depende de la dirección del dedo. Mientras el gesto no sea claramente
 * horizontal es inalcanzable, y si pasa a ser vertical queda así hasta que se levanta el dedo.
 */
internal class HorizontalLockViewConfiguration(
    private val base: ViewConfiguration,
    private val factor: Float,
    /** Si el pager puede moverse hacia donde va el dedo (`dx` > 0, a la derecha). */
    private val canDrag: (dx: Float) -> Boolean = { true }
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
        get() = if (lockedVertical || !isHorizontal || !canDrag(dx)) Float.MAX_VALUE else base.touchSlop * factor
}

/**
 * Decide cuándo un deslizamiento en la página [hostPage] de [outer] (Artículos) puede cambiar de
 * pestaña: solo si al apoyar el dedo [inner] (las categorías) ya estaba quieto en la primera, hacia
 * la página anterior, o en la última, hacia la siguiente. En el resto solo se cambia de categoría,
 * toque donde toque el dedo y por rápido que se deslice (Saúl, 2.0.0).
 *
 * Se decide una vez por gesto: el que llega a la última categoría no sigue hacia Aprender.
 */
@Stable
class NestedPagerGate(private val outer: PagerState, private val hostPage: Int, private val inner: PagerState) {
    private var gestureAllowsPrevious by mutableStateOf(true)
    private var gestureAllowsNext by mutableStateOf(true)

    private val onHost: Boolean get() = outer.currentPage == hostPage
    private val outerMoving: Boolean get() = outer.isScrollInProgress || outer.currentPageOffsetFraction != 0f
    private val innerAtRest: Boolean get() = !inner.isScrollInProgress && !outerMoving

    /** El dedo se apoyó cuando [hostPage] aún se estaba colocando: ese gesto no mueve nada de lado. */
    private var gestureIgnored = false

    private val allowsPrevious: Boolean
        get() = !onHost || (innerAtRest && inner.currentPage == 0)
    private val allowsNext: Boolean
        get() = !onHost || (innerAtRest && inner.currentPage >= inner.pageCount - 1)

    /** Si este gesto o, sin dedo encima, el próximo puede mover las pestañas hacia algún lado. */
    internal fun isOpen(fingerDown: Boolean): Boolean =
        if (fingerDown) gestureAllowsPrevious || gestureAllowsNext else allowsPrevious || allowsNext

    internal fun onFingerDown() {
        gestureAllowsPrevious = allowsPrevious
        gestureAllowsNext = allowsNext
        gestureIgnored = onHost && outerMoving
    }

    internal fun canDrag(dx: Float): Boolean = if (dx > 0f) gestureAllowsPrevious else gestureAllowsNext

    /**
     * Va por fuera de [outer]. Mientras se coloca, Compose le da los toques y también lo que se arrastra
     * en [inner], así que dos deslizamientos seguidos desde Portada se saltaban Artículos entero.
     */
    internal val outerConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (gestureIgnored && source == NestedScrollSource.UserInput) Offset(available.x, 0f) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity =
            if (gestureIgnored) Velocity(available.x, 0f) else Velocity.Zero
    }

    /** Va en el contenido de [hostPage]: para lo que le sobra a [inner] antes de que llegue a [outer]. */
    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.x == 0f || canDrag(available.x)) Offset.Zero else Offset(available.x, 0f)

        /** Aquí y no después: [inner], en su tope, se queda con la velocidad y un golpe rápido no pasaba de pestaña. */
        override suspend fun onPreFling(available: Velocity): Velocity = settleOuter(available.x) ?: Velocity.Zero

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settleOuter(available.x)?.let { return it }
            return if (available.x == 0f || canDrag(available.x)) Velocity.Zero else Velocity(available.x, 0f)
        }
    }

    /** Cómo se coloca [outer]; lo pone [PagerGestureSlop]. */
    internal var outerFling: FlingBehavior? = null

    /**
     * Coloca [outer] cuando el gesto de [inner] lo deja entre dos páginas, vaya el dedo hacia donde vaya
     * al soltar. No se puede dejar a Compose: al levantar el dedo la puerta se cierra
     * (`userScrollEnabled` = `false`) y un pager desactivado ignora la inercia que le llega de dentro,
     * así que la pantalla se quedaba partida entre Artículos y Aprender (Saúl, 2.1.0).
     */
    private suspend fun settleOuter(velocityX: Float): Velocity? {
        val fling = outerFling ?: return null
        if (outer.isScrollInProgress || outer.currentPageOffsetFraction == 0f) return null
        outer.scroll { with(fling) { performFling(-velocityX) } }
        return Velocity(velocityX, 0f)
    }
}

/** La configuración de la pantalla sin tocar, para devolvérsela al contenido de cada página. */
private val LocalUnscaledViewConfiguration = staticCompositionLocalOf<ViewConfiguration?> { null }

/** Sigue el dedo antes que nadie (pasada inicial, sin consumir) y aplica el umbral por dirección. */
@Composable
private fun HorizontalGestureLock(
    factor: Float,
    onFingerDown: (Boolean) -> Unit,
    gate: NestedPagerGate? = null,
    content: @Composable () -> Unit
) {
    val base = LocalUnscaledViewConfiguration.current ?: LocalViewConfiguration.current
    val locked = remember(base, factor, gate) {
        HorizontalLockViewConfiguration(base, factor) { dx -> gate?.canDrag(dx) ?: true }
    }
    Box(
        modifier = (if (gate != null) Modifier.nestedScroll(gate.outerConnection) else Modifier).pointerInput(locked) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                locked.reset()
                gate?.onFingerDown()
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
 * Con [gate], además, solo se mueve cuando el pager de dentro ha llegado a su tope.
 *
 * El contenido de cada página debe ir dentro de [PageContentSlop], que le devuelve el umbral normal.
 */
@Composable
fun PagerGestureSlop(
    state: PagerState,
    gate: NestedPagerGate? = null,
    content: @Composable (userScrollEnabled: Boolean) -> Unit
) {
    var fingerDown by remember { mutableStateOf(false) }
    val userScrollEnabled by remember(state, gate) {
        derivedStateOf {
            (gate == null || gate.isOpen(fingerDown)) && (
                fingerDown || !state.isScrollInProgress ||
                    abs(state.currentPageOffsetFraction) >= SETTLING_FRACTION
                )
        }
    }
    if (gate != null) {
        val fling = quickPagerFling(state)
        SideEffect { gate.outerFling = fling }
    }
    SettleWhenLeftBetweenPages(state) { fingerDown }
    HorizontalGestureLock(factor = PAGER_TOUCH_SLOP_FACTOR, onFingerDown = { fingerDown = it }, gate = gate) {
        content(userScrollEnabled)
    }
}

/**
 * Red de seguridad: si una animación o un gesto se interrumpe y el pager queda quieto entre dos
 * páginas sin ningún dedo encima, se asienta en la que más se ve.
 *
 * Espera un momento porque entre soltar el dedo y colocarse hay un hueco en el que el pager aún no se
 * mueve. La animación no puede ir dentro de un `collectLatest` que observe el propio pager: su primer
 * fotograma emitía otro valor y la cancelaba (así fallaba la red anterior, en MainActivity).
 */
@Composable
private fun SettleWhenLeftBetweenPages(state: PagerState, fingerDown: () -> Boolean) {
    LaunchedEffect(state) {
        fun isStuck() = !fingerDown() && !state.isScrollInProgress && state.currentPageOffsetFraction != 0f
        while (true) {
            snapshotFlow { isStuck() }.first { it }
            delay(STUCK_WAIT_MS)
            if (!isStuck()) continue
            try {
                state.animateScrollToPage(state.currentPage)
            } catch (e: CancellationException) {
                // Otro gesto o animación tomó el pager: se sigue vigilando. Si se va la pantalla, se acaba.
                currentCoroutineContext().ensureActive()
            }
        }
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
