package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.domain.engine.PortadaPodcast
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.ui.theme.Fiordo

/** 1.18.0: ¿está cargado el resumen hablado de Portada? */
fun PlaybackUiState.isPortadaAudio(): Boolean = articleId == PortadaPodcast.AUDIO_ID && totalItems > 0

/**
 * Acción de la cabecera de Portada (1.29, en texto): «Escuchar» el resumen hablado o «Pausa».
 * TalkBack lee la frase completa («Escuchar la portada»).
 */
@Composable
fun PortadaListenButton(playback: PlaybackUiState, onToggle: () -> Unit) {
    val playing = playback.isPortadaAudio() && playback.isPlaying
    // 1.32.0: icono de auriculares (pausa mientras suena), como el botón de escuchar del lector
    HeaderIconAction(
        icon = if (playing) Icons.Outlined.PauseCircle else Icons.Outlined.Headphones,
        contentDescription = stringResource(if (playing) R.string.portada_audio_pause else R.string.portada_audio_listen),
        onClick = onToggle
    )
}

/**
 * «Escuchar» en la fila de arriba de la tablet: fuera de Portada se desvanece, pero guarda su hueco. Si lo
 * soltara, las pestañas (centradas en el sitio libre) saltarían de lado al cambiar de una a otra.
 */
@Composable
fun PortadaListenSlot(visible: Boolean, playback: PlaybackUiState, onToggle: () -> Unit) {
    Box(modifier = Modifier.size(Fiordo.minTouch)) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            PortadaListenButton(playback = playback, onToggle = onToggle)
        }
    }
}

/** Tira bajo la cabecera mientras suena Portada: lo que se lee, pausa, siguiente historia y parar. */
@Composable
fun PortadaAudioStrip(
    playback: PlaybackUiState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit
) {
    if (!playback.isPortadaAudio()) return
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = Fiordo.gapSmall)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = Fiordo.inset)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.portada_audio_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = playback.activeL2Text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(if (playback.isPlaying) R.string.portada_audio_pause else R.string.portada_audio_listen),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.portada_audio_next),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            IconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.portada_audio_stop),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
