package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.ui.theme.Fiordo

/**
 * Auriculares de la cabecera (2.11.0): escuchar las noticias de esta pantalla, en titulares o completas.
 * Mientras suenan es «Pausa»; lo demás (seguir, siguiente, velocidad) está en la barra de lo que suena.
 */
@Composable
fun PodcastButton(playback: PlaybackUiState, onPause: () -> Unit, onStart: (full: Boolean) -> Unit) {
    val playing = playback.isPodcast && playback.isPlaying
    var choosing by remember { mutableStateOf(false) }
    Box {
        HeaderIconAction(
            icon = if (playing) Icons.Outlined.PauseCircle else Icons.Outlined.Headphones,
            contentDescription = stringResource(if (playing) R.string.podcast_pause else R.string.podcast_listen),
            onClick = { if (playing) onPause() else choosing = true }
        )
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            PodcastChoice(stringResource(R.string.podcast_headlines), stringResource(R.string.podcast_headlines_desc)) {
                choosing = false
                onStart(false)
            }
            PodcastChoice(stringResource(R.string.podcast_full), stringResource(R.string.podcast_full_desc)) {
                choosing = false
                onStart(true)
            }
        }
    }
}

@Composable
private fun PodcastChoice(title: String, description: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column(modifier = Modifier.padding(vertical = Fiordo.gapSmall)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        },
        onClick = onClick
    )
}

/**
 * Los auriculares en la fila de arriba de la tablet: en Aprender se desvanecen, pero guardan su hueco. Si lo
 * soltaran, las pestañas (centradas en el sitio libre) saltarían de lado al cambiar de una a otra.
 */
@Composable
fun PodcastSlot(visible: Boolean, playback: PlaybackUiState, onPause: () -> Unit, onStart: (full: Boolean) -> Unit) {
    Box(modifier = Modifier.size(Fiordo.minTouch)) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            PodcastButton(playback = playback, onPause = onPause, onStart = onStart)
        }
    }
}
