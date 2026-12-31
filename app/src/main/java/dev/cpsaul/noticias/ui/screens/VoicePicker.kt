package dev.cpsaul.noticias.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.NaturalVoice
import dev.cpsaul.noticias.learning.audio.NaturalVoiceState
import dev.cpsaul.noticias.learning.audio.NaturalVoiceStatus
import dev.cpsaul.noticias.learning.audio.SapereVoices
import dev.cpsaul.noticias.learning.audio.SapereVoicesState
import dev.cpsaul.noticias.learning.audio.VoiceSample
import dev.cpsaul.noticias.learning.engine.NaturalVoicePlan
import dev.cpsaul.noticias.learning.engine.VOICE_LANGUAGES
import dev.cpsaul.noticias.learning.engine.VOICE_MODELS
import dev.cpsaul.noticias.learning.engine.Voice
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.util.Locale

/** Marca de cada voz en la lista, para los tests. */
fun voiceRowTag(voiceId: String) = "voz_$voiceId"
const val USUAL_VOICE_TAG = "voz_de_siempre"

private val PREVIEWS = mapOf(
    "es" to "Buenos días. Así suena esta voz cuando lee las noticias.",
    "de" to "Guten Morgen aus Wien. So klingt die Stimme beim Vorlesen der Nachrichten.",
    "en" to "Good morning. This is how this voice sounds when it reads the news.",
    "fr" to "Bonjour. Voici comment cette voix lit les actualités."
)

/** Lo que se puede hacer con las voces. */
internal class VoiceActions(
    val onChoose: (String, Voice?) -> Unit,
    val onPlay: (Voice) -> Unit,
    val onStop: () -> Unit,
    val onInstall: (Voice) -> Unit,
    val onRemove: (Voice) -> Unit,
    /** Cambia el estilo de la voz natural de siempre y la hace sonar en ese idioma. */
    val onOtherStyle: (String) -> Unit
)

/** Las voces elegidas («Español: Julia · Alemán: Vera»), o null si no hay ninguna. */
@Composable
internal fun chosenVoicesText(state: SapereVoicesState): String? {
    val shown = LocalConfiguration.current.locales[0]
    return VOICE_LANGUAGES.mapNotNull { language ->
        val id = state.chosen[language]?.takeIf { it in state.installed } ?: return@mapNotNull null
        voicesOf(language).find { it.id == id }?.let { "${languageName(language, shown)}: ${it.name}" }
    }.joinToString(" · ").ifEmpty { null }
}

private fun voicesOf(language: String) = VOICE_MODELS.filter { it.language == language }.flatMap { it.voices }

private fun languageName(code: String, shown: Locale) =
    Locale.forLanguageTag(code).getDisplayLanguage(shown).replaceFirstChar { it.titlecase(shown) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePickerSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sapere = remember { SapereVoices.get(context) }
    val natural = remember { NaturalVoice.get(context) }
    val sample = remember { VoiceSample(context.applicationContext) }
    DisposableEffect(sample) { onDispose(sample::stop) }
    val state by sapere.state.collectAsState()
    val naturalState by natural.state.collectAsState()
    val playing by sample.playing.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        VoicePickerContent(
            state = state,
            natural = naturalState,
            playing = playing,
            missingBytes = sapere::missingBytes,
            actions = VoiceActions(
                onChoose = sapere::choose,
                onPlay = { sample.play(it.id) },
                onStop = sample::stop,
                onInstall = sapere::install,
                onRemove = sapere::delete,
                onOtherStyle = { language ->
                    sample.stop()
                    natural.setSpeaker((natural.state.value.speaker + 1) % NaturalVoicePlan.SPEAKERS)
                    natural.speakOnce(PREVIEWS.getValue(language), language, 0.92f)
                }
            )
        )
    }
}

@Composable
internal fun VoicePickerContent(
    state: SapereVoicesState,
    natural: NaturalVoiceState,
    playing: String?,
    missingBytes: (Voice) -> Long,
    actions: VoiceActions
) {
    val shown = LocalConfiguration.current.locales[0]
    var language by rememberSaveable { mutableStateOf(shown.language.takeIf { it in VOICE_LANGUAGES } ?: VOICE_LANGUAGES.first()) }
    val chosen = state.chosen[language]?.takeIf { it in state.installed }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = Fiordo.gapLarge)
    ) {
        Column(Modifier.padding(horizontal = Fiordo.gutter)) {
            Text(
                stringResource(R.string.voices_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(R.string.voices_details),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Fiordo.gapSmall)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                VOICE_LANGUAGES.forEach { code ->
                    FilterChip(
                        selected = code == language,
                        onClick = {
                            actions.onStop()
                            language = code
                        },
                        label = { Text(languageName(code, shown), maxLines = 1) }
                    )
                }
            }
        }
        UsualVoiceRow(isChosen = chosen == null, natural = natural, language = language, actions = actions)
        voicesOf(language).groupBy { it.region }.forEach { (region, voices) ->
            if (region != null) {
                Text(
                    Locale.Builder().setRegion(region).build().getDisplayCountry(shown),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = Fiordo.gutter, end = Fiordo.gutter, top = Fiordo.gap)
                        .semantics { heading() }
                )
            }
            voices.forEach { voice ->
                VoiceRow(voice, language, voice.id == chosen, state, voice.id == playing, missingBytes, actions)
            }
        }
    }
}

/** Volver a la voz de antes: la natural si está bajada, o la del móvil. */
@Composable
private fun UsualVoiceRow(isChosen: Boolean, natural: NaturalVoiceState, language: String, actions: VoiceActions) {
    val hasNatural = natural.enabled && natural.status == NaturalVoiceStatus.Ready
    PickerRow(
        name = stringResource(R.string.voices_usual),
        details = if (hasNatural) {
            stringResource(R.string.voices_usual_natural, natural.speaker + 1, NaturalVoicePlan.SPEAKERS)
        } else {
            stringResource(R.string.voices_usual_phone)
        },
        isChosen = isChosen,
        canChoose = true,
        tag = USUAL_VOICE_TAG,
        onClick = { actions.onChoose(language, null) }
    ) {
        if (hasNatural) {
            TextButton(onClick = { actions.onOtherStyle(language) }) {
                Text(stringResource(R.string.voices_other_style), maxLines = 1)
            }
        }
    }
}

@Composable
private fun VoiceRow(
    voice: Voice,
    language: String,
    isChosen: Boolean,
    state: SapereVoicesState,
    isPlaying: Boolean,
    missingBytes: (Voice) -> Long,
    actions: VoiceActions
) {
    val isInstalled = voice.id in state.installed
    val progress = state.progress[voice.id]
    val isBroken = VOICE_MODELS.any { it.id in state.broken && voice in it.voices }
    val context = LocalContext.current
    val hasFailed = voice.id in state.failed
    PickerRow(
        name = voice.name,
        details = when {
            progress != null -> stringResource(R.string.voices_progress, progress)
            hasFailed -> stringResource(R.string.voices_failed)
            isBroken -> stringResource(R.string.voices_broken)
            isInstalled -> null
            else -> missingBytes(voice).takeIf { it > 0 }
                ?.let { stringResource(R.string.voices_size, Formatter.formatShortFileSize(context, it)) }
        },
        isError = hasFailed || isBroken,
        progress = progress,
        isChosen = isChosen,
        canChoose = isInstalled,
        tag = voiceRowTag(voice.id),
        // Una que no está bajada solo se puede probar.
        onClick = { if (isInstalled) actions.onChoose(language, voice) else actions.onPlay(voice) }
    ) {
        if (isPlaying) {
            PickerButton(Icons.Default.Stop, stringResource(R.string.voices_stop), actions.onStop)
        } else {
            PickerButton(Icons.Default.PlayArrow, stringResource(R.string.voices_play, voice.name)) { actions.onPlay(voice) }
        }
        when {
            progress != null ->
                PickerButton(Icons.Default.Close, stringResource(R.string.voices_cancel, voice.name)) { actions.onRemove(voice) }
            isInstalled ->
                PickerButton(Icons.Default.Delete, stringResource(R.string.voices_delete, voice.name)) { actions.onRemove(voice) }
            else ->
                PickerButton(Icons.Default.Download, stringResource(R.string.voices_download, voice.name)) { actions.onInstall(voice) }
        }
    }
}

@Composable
private fun PickerButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = description) }
}

@Composable
private fun PickerRow(
    name: String,
    details: String?,
    isChosen: Boolean,
    canChoose: Boolean,
    tag: String,
    onClick: () -> Unit,
    isError: Boolean = false,
    progress: Int? = null,
    actions: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .selectable(isChosen, role = if (canChoose) Role.RadioButton else Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(start = Fiordo.gutter, end = Fiordo.gapSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // El hueco del círculo se guarda siempre, para que los nombres queden en línea.
        RadioButton(selected = isChosen, onClick = null, enabled = canChoose, modifier = Modifier.padding(end = Fiordo.gap))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (details != null) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (progress != null) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
        }
        actions()
    }
}
