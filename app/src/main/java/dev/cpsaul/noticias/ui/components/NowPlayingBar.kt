package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.LearningAudioController
import dev.cpsaul.noticias.learning.audio.SleepTimer
import dev.cpsaul.noticias.ui.screens.formatSpeechRate
import dev.cpsaul.noticias.ui.theme.Fiordo

/** Alto de la barra de lo que suena. */
val NOW_PLAYING_HEIGHT = 56.dp

const val NOW_PLAYING_TAG = "now_playing"

/**
 * Hueco que las listas dejan abajo mientras hay barra (2.1.0), para que la última noticia no quede debajo.
 * No cambia al pasar del artículo que suena a otro: así deslizar no rehace la lista del lector.
 */
val LocalNowPlayingInset = compositionLocalOf<Dp> { 0.dp }

/**
 * La cola desde el menú de una noticia o del lector. Se consulta al abrir el menú: las tarjetas no se
 * repintan cuando cambia la cola.
 */
class ListenQueueActions(
    val isQueued: (articleId: String) -> Boolean,
    /** Falso para el artículo que ya suena. */
    val canQueue: (articleId: String) -> Boolean,
    val toggle: (articleId: String) -> Unit,
    val size: () -> Int,
    val open: () -> Unit
)

val LocalListenQueue = staticCompositionLocalOf<ListenQueueActions?> { null }

/** Lo que enseña la barra; [sentence] y [sentences] solo mueven el anillo. */
data class NowPlaying(
    val title: String,
    val isPlaying: Boolean,
    val sentence: Int,
    val sentences: Int,
    val queued: Int,
    /** Hay algo cargado: la hoja lleva sus controles aunque no quede nada en cola. */
    val isLoaded: Boolean = false,
    val hasNext: Boolean = queued > 0
)

/**
 * Lo que suena, visible al salir del artículo (2.1.0): pausa, título (tocarlo vuelve al artículo), cola,
 * siguiente y cerrar. En el propio artículo no sale: ahí está la píldora con las frases y la velocidad.
 */
@Composable
fun NowPlayingBar(
    now: NowPlaying,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onOpenQueue: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpen,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(NOW_PLAYING_HEIGHT)
            .testTag(NOW_PLAYING_TAG)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { if (now.sentences > 0) (now.sentence + 1f) / now.sentences else 0f },
                    modifier = Modifier.size(44.dp).clearAndSetSemantics {},
                    strokeWidth = 3.dp,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
                PlayPauseButton(isPlaying = now.isPlaying, onToggle = onToggle)
            }
            Column(modifier = Modifier.weight(1f).padding(start = Fiordo.gapSmall)) {
                Text(
                    text = now.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (now.queued > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.listen_queue_count, now.queued, now.queued),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (now.isLoaded || now.queued > 0) {
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = stringResource(R.string.listen_queue_open))
                }
            }
            if (now.hasNext) {
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.listen_queue_next))
                }
            }
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.listen_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.audio_pause else R.string.audio_play),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

/** Una noticia de la cola. */
data class QueuedArticle(val id: String, val title: String, val source: String)

/** Mandos de la hoja (2.11.0): noticia anterior y siguiente, velocidad y parar solo. */
class ListenControls(
    val speechRate: Float,
    val sleepTimer: SleepTimer?,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSetSpeed: (Float) -> Unit,
    val onSetSleepTimer: (SleepTimer?) -> Unit,
    /** Con titulares no hay «Al acabar esta noticia»: son un solo audio. */
    val canStopAtEnd: Boolean = true
)

private val SLEEP_MINUTES = listOf(15, 30, 45)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListenOptions(controls: ListenControls) {
    Column(modifier = Modifier.padding(horizontal = Fiordo.gutter)) {
        OptionsLabel(stringResource(R.string.podcast_speed))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
            LearningAudioController.SPEECH_RATES.forEach { rate ->
                FilterChip(
                    selected = kotlin.math.abs(rate - controls.speechRate) < 0.01f,
                    onClick = { controls.onSetSpeed(rate) },
                    label = { Text(formatSpeechRate(rate), maxLines = 1) }
                )
            }
        }
        OptionsLabel(stringResource(R.string.podcast_sleep))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
            val timers = SLEEP_MINUTES.map { SleepTimer.Minutes(it) } +
                (if (controls.canStopAtEnd) listOf(SleepTimer.EndOfNews) else emptyList())
            timers.forEach { timer ->
                val selected = timer == controls.sleepTimer
                FilterChip(
                    selected = selected,
                    // Tocar el elegido lo quita.
                    onClick = { controls.onSetSleepTimer(if (selected) null else timer) },
                    label = {
                        Text(
                            when (timer) {
                                is SleepTimer.Minutes -> stringResource(R.string.podcast_sleep_minutes, timer.count)
                                SleepTimer.EndOfNews -> stringResource(R.string.podcast_sleep_end)
                            },
                            maxLines = 1
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun OptionsLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.padding(top = Fiordo.gapSmall)
    )
}

/** La cola: lo que suena arriba y lo que viene, en orden. Tocar una la pone ya. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenQueueSheet(
    /** Título de lo que suena; null si no hay nada cargado. */
    current: String?,
    isPlaying: Boolean,
    queue: List<QueuedArticle>,
    onToggle: () -> Unit,
    onPlay: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    controls: ListenControls? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Con los mandos arriba, a media altura la cola quedaba fuera de la vista.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        ListenQueueContent(current, isPlaying, queue, onToggle, onPlay, onMoveUp, onRemove, onClear, controls)
    }
}

@Composable
internal fun ListenQueueContent(
    current: String?,
    isPlaying: Boolean,
    queue: List<QueuedArticle>,
    onToggle: () -> Unit,
    onPlay: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    controls: ListenControls? = null
) {
    LazyColumn(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
        item(key = "titulo") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = Fiordo.gutter, end = Fiordo.gapSmall)
            ) {
                Text(
                    text = stringResource(R.string.listen_queue_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                if (queue.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.listen_queue_clear), maxLines = 1)
                    }
                }
            }
        }
        if (current != null) {
            item(key = "sonando") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = Fiordo.gutter, end = Fiordo.gapSmall).heightIn(min = 64.dp)
                ) {
                    QueueText(
                        title = current,
                        detail = stringResource(if (isPlaying) R.string.listen_queue_playing else R.string.listen_queue_paused),
                        strong = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (controls != null) {
                        IconButton(onClick = controls.onPrevious) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.podcast_previous))
                        }
                    }
                    PlayPauseButton(isPlaying = isPlaying, onToggle = onToggle)
                    if (controls != null) {
                        IconButton(onClick = controls.onNext) {
                            Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.listen_queue_next))
                        }
                    }
                }
            }
            if (controls != null) item(key = "opciones") { ListenOptions(controls) }
        }
        itemsIndexed(queue, key = { _, it -> it.id }) { index, article ->
            Surface(
                onClick = { onPlay(article.id) },
                color = androidx.compose.ui.graphics.Color.Transparent,
                modifier = Modifier.animateItem()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = Fiordo.gutter, end = Fiordo.gapSmall).heightIn(min = 64.dp)
                ) {
                    QueueText(title = article.title, detail = article.source, strong = false, modifier = Modifier.weight(1f))
                    if (index > 0) {
                        IconButton(onClick = { onMoveUp(article.id) }) {
                            Icon(
                                Icons.Default.ArrowUpward,
                                contentDescription = stringResource(R.string.listen_queue_move_up, article.title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { onRemove(article.id) }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.listen_queue_remove_named, article.title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item(key = "ayuda") {
            Text(
                text = stringResource(if (queue.isEmpty()) R.string.listen_queue_empty else R.string.listen_queue_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Fiordo.gutter, vertical = Fiordo.gap)
            )
        }
    }
}

@Composable
private fun QueueText(title: String, detail: String, strong: Boolean, modifier: Modifier) {
    Column(modifier = modifier.padding(vertical = Fiordo.gapSmall)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (strong) FontWeight.SemiBold else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (strong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
