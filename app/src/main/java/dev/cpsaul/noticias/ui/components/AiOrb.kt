package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Orbo de IA (2.8.0, Saúl): el aro de luz de su app Mi correo con los colores de D'Voile, azul fiordo y
 * terracota. Va sobre un disco opaco para que el texto del artículo no se vea a través. Quieto en reposo
 * (no gasta batería); mientras la IA trabaja, gira con una chispa de luz. Con el menú abierto lleva una X.
 */
@Composable
fun AiOrb(
    isWorking: Boolean,
    expanded: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val sky = if (dark) Color(0xFFBFD9E9) else Color(0xFF6E9FBF)
    val clay = if (dark) scheme.tertiary else Color(0xFFC0693F)
    val fjord = scheme.primary
    // La animación solo existe mientras trabaja, y su valor se lee al pintar: girar no recompone nada.
    val turn: State<Float>? = if (isWorking) {
        rememberInfiniteTransition(label = "orbo").animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = infiniteRepeatable(tween(TURN_MS, easing = LinearEasing)),
            label = "giro"
        )
    } else {
        null
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = scheme.surfaceContainerLowest,
        contentColor = fjord,
        shadowElevation = 8.dp,
        modifier = modifier
            .size(AI_ORB_SIZE)
            .semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { drawRing(fjord, sky, clay, turn?.value) }
            if (expanded && !isWorking) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** Tamaño del orbo: el del botón de IA de siempre. */
val AI_ORB_SIZE = 60.dp

/** Resplandor, aro en degradado y, si gira ([turn] en grados), la chispa. [turn] nulo: en reposo. */
private fun DrawScope.drawRing(fjord: Color, sky: Color, clay: Color, turn: Float?) {
    val angle = turn ?: 0f
    // El resplandor respira una vez por vuelta.
    val glow = if (turn == null) 0.55f else 0.75f + 0.35f * sin(2 * PI.toFloat() * angle / FULL_TURN)
    val r = size.minDimension / 2 * 0.86f
    val ringRadius = r * 0.86f
    val halo = r * 1.16f
    val colors = listOf(fjord, fjord, sky, clay, clay, sky, fjord)
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent, 0.5f to sky.copy(alpha = 0.30f * glow), 1f to Color.Transparent,
            center = center, radius = halo
        ),
        halo
    )
    rotate(angle) {
        drawCircle(Brush.sweepGradient(colors.map { it.copy(alpha = 0.30f) }, center), ringRadius, style = Stroke(r * 0.46f))
        drawCircle(Brush.sweepGradient(colors, center), ringRadius, style = Stroke(r * 0.24f))
        drawCircle(Color.White.copy(alpha = 0.35f), ringRadius, style = Stroke(r * 0.045f))
        if (turn != null) {
            val spark = Offset(center.x, center.y - ringRadius)
            drawCircle(
                Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0.7f), Color.Transparent), spark, r * 0.3f),
                r * 0.3f,
                spark
            )
        }
    }
}

private const val FULL_TURN = 360f
private const val TURN_MS = 2000
