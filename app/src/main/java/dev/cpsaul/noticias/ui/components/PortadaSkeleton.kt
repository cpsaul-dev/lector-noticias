package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo

/**
 * 1.26.0: lo que enseña la Portada en el instante en que se abre la app, antes de que salga lo
 * guardado: la forma de la página (foto, titular y filas), quieta y en tonos del papel. Sustituye al
 * aviso «no hay noticias» que se veía un momento aunque sí las hubiera.
 */
@Composable
fun PortadaSkeleton(modifier: Modifier = Modifier) {
    val label = androidx.compose.ui.res.stringResource(R.string.portada_loading)
    val tone = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Fiordo.gutter, vertical = Fiordo.gap)
            .semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(Fiordo.cornerCard)
                .background(tone)
        )
        Bar(tone, widthFraction = 0.92f, height = 22.dp)
        Bar(tone, widthFraction = 0.64f, height = 22.dp)
        Bar(tone, widthFraction = 0.36f, height = 12.dp)
        repeat(4) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(Fiordo.gap)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                    Bar(tone, widthFraction = 0.3f, height = 10.dp)
                    Bar(tone, widthFraction = 1f, height = 16.dp)
                    Bar(tone, widthFraction = 0.7f, height = 16.dp)
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(Fiordo.cornerSmall)
                        .background(tone)
                )
            }
        }
    }
}

@Composable
private fun Bar(color: androidx.compose.ui.graphics.Color, widthFraction: Float, height: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(Fiordo.cornerSmall)
            .background(color)
    )
}
