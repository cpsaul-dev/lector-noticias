package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal const val SYNC_WAVE_TAG = "sync_wave"

/** Sitio que el nombre deja siempre libre a su derecha, también con letra grande. */
internal val SYNC_WAVE_MIN_WIDTH = 22.dp

private val WAVE_HEIGHT = 11.dp
private val WAVE_STROKE = 3.dp
private val WAVE_LENGTH = 15.dp
private val WAVE_MAX_WIDTH = 160.dp

/** Se mete en el hueco que la fila deja tras el nombre, para salir pegada a su última letra. */
private val WAVE_START = 5.dp

private const val FADE_MS = 450
private const val FADE_DELAY_MS = 130

/** Lo que tarda y la curva con la que Material aplana la onda: la recta baja a la vez y no se despega de la base. */
private const val FLATTEN_MS = 500
private val FlattenEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** Al empezar ya se ve un trozo; el final se guarda para cuando de verdad acaba (faltan los verificadores). */
internal fun syncWaveLength(progress: Float): Float = 0.14f + 0.78f * progress.coerceIn(0f, 1f)

/** Con la onda entera queda este margen, para que el rebote del muelle no se corte. */
private const val FULL_LENGTH = 0.93f

/**
 * Muelle que sale del nombre mientras se actualiza (2.6.0, lo eligió Saúl en lugar del círculo de 1.43.1).
 * Es la línea ondulada de Material 3 Expressive: crece con rebote según terminan las fuentes y, al acabar, se
 * tensa y se desvanece. Se apoya en la base del nombre: va en una fila con `alignBy { it.measuredHeight }`.
 * Reserva siempre su sitio, así que al cargar no se mueve nada. [overhang]: lo que puede dibujar fuera de él.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SyncWave(isSyncing: Boolean, progress: () -> Float, modifier: Modifier = Modifier, overhang: Dp = 0.dp) {
    val length = remember { Animatable(0f, visibilityThreshold = 0.001f) }
    val flat = remember { Animatable(0f) }
    val opacity = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val currentProgress by rememberUpdatedState(progress)

    LaunchedEffect(isSyncing) {
        if (isSyncing) {
            length.snapTo(0f)
            flat.snapTo(0f)
            opacity.snapTo(1f)
            snapshotFlow { syncWaveLength(currentProgress()) }.collectLatest { length.animateTo(it, spring) }
        } else if (opacity.value > 0f) {
            coroutineScope {
                launch { length.animateTo(1f, spring) }
                launch { flat.animateTo(1f, tween(FLATTEN_MS, easing = FlattenEasing)) }
            }
            opacity.animateTo(0f, tween(FADE_MS, delayMillis = FADE_DELAY_MS))
        }
    }

    val fading by remember { derivedStateOf { opacity.value > 0f } }
    Box(modifier = modifier.height(WAVE_HEIGHT)) {
        if (isSyncing || fading) {
            val label = stringResource(R.string.sync_in_progress)
            val stroke = with(LocalDensity.current) { Stroke(width = WAVE_STROKE.toPx(), cap = StrokeCap.Round) }
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val start = WAVE_START.roundToPx()
                        val width = (constraints.maxWidth + overhang.roundToPx() + start).coerceAtMost(WAVE_MAX_WIDTH.roundToPx())
                        val placeable = measurable.measure(Constraints.fixed(width, WAVE_HEIGHT.roundToPx()))
                        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-start, 0) }
                    }
                    .graphicsLayer {
                        alpha = opacity.value
                        translationY = (WAVE_HEIGHT - WAVE_STROKE).toPx() / 2 * flat.value
                    }
                    .testTag(SYNC_WAVE_TAG)
            ) {
                LinearWavyProgressIndicator(
                    progress = { (length.value * FULL_LENGTH).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = label },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                    stroke = stroke,
                    trackStroke = stroke,
                    gapSize = 0.dp,
                    stopSize = 0.dp,
                    amplitude = { if (isSyncing) 1f else 0f },
                    wavelength = WAVE_LENGTH,
                    waveSpeed = WAVE_LENGTH
                )
            }
        }
    }
}

/** Mide el nombre dejando sitio para [SyncWave]: con letra muy grande se reduce antes que taparla. */
internal fun Modifier.leaveRoomForSyncWave(gap: Dp): Modifier = layout { measurable, constraints ->
    val room = (SYNC_WAVE_MIN_WIDTH + gap).roundToPx()
    val placeable = measurable.measure(
        if (constraints.hasBoundedWidth) constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth - room).coerceAtLeast(0)) else constraints
    )
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
}
