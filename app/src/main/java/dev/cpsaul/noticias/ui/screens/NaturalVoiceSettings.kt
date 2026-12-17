package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.NaturalVoice
import dev.cpsaul.noticias.learning.audio.NaturalVoiceStatus
import dev.cpsaul.noticias.learning.engine.NaturalVoicePlan
import dev.cpsaul.noticias.ui.components.SettingsDivider
import dev.cpsaul.noticias.ui.components.SettingsGroup
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.components.SettingsSectionLabel

const val CONTINUOUS_LISTENING_TAG = "continuous_listening"

/** Frase de prueba de la voz: alemán de Austria, que es lo que más se escucha en Pulse. */
private const val PREVIEW_DE = "Guten Morgen aus Wien. So klingt die neue Stimme beim Vorlesen der Nachrichten."

/** Sección «Voz de lectura» de Ajustes: bajar, activar, elegir y borrar la voz natural. */
fun LazyListScope.naturalVoiceSettingsItem(
    continuousListening: Boolean = true,
    onSetContinuousListening: ((Boolean) -> Unit)? = null
) {
    item(key = "voz-natural") { NaturalVoiceSettings(continuousListening, onSetContinuousListening) }
}

@Composable
fun NaturalVoiceSettings(
    continuousListening: Boolean = true,
    onSetContinuousListening: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val voice = remember { NaturalVoice.get(context) }
    val state by voice.state.collectAsState()
    val status = state.status

    SettingsSectionLabel(stringResource(R.string.natural_voice_section))
    SettingsGroup {
        // «Lectura continua» (1.21.0): al acabar un artículo con «Escuchar», sigue el siguiente de la lista.
        if (onSetContinuousListening != null) {
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                title = stringResource(R.string.continuous_listening_title),
                subtitle = stringResource(R.string.continuous_listening_desc),
                onClick = { onSetContinuousListening(!continuousListening) },
                trailing = {
                    Switch(
                        checked = continuousListening,
                        onCheckedChange = onSetContinuousListening,
                        modifier = Modifier.testTag(CONTINUOUS_LISTENING_TAG)
                    )
                }
            )
            SettingsDivider()
        }
        val subtitle = when (status) {
            NaturalVoiceStatus.NotInstalled -> stringResource(R.string.natural_voice_not_installed, NaturalVoicePlan.APPROX_DOWNLOAD_MB)
            is NaturalVoiceStatus.Downloading -> status.percent?.let { stringResource(R.string.natural_voice_downloading_percent, it) }
                ?: stringResource(R.string.natural_voice_downloading)
            NaturalVoiceStatus.Installed -> stringResource(R.string.natural_voice_off)
            NaturalVoiceStatus.Loading -> stringResource(R.string.natural_voice_loading)
            NaturalVoiceStatus.Ready -> stringResource(R.string.natural_voice_ready)
            is NaturalVoiceStatus.Failed -> stringResource(R.string.natural_voice_failed)
        }
        val installed = status == NaturalVoiceStatus.Ready || status == NaturalVoiceStatus.Loading ||
            status == NaturalVoiceStatus.Installed
        SettingsRow(
            icon = Icons.Default.RecordVoiceOver,
            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            title = stringResource(R.string.natural_voice_title),
            subtitle = subtitle,
            trailing = {
                when {
                    installed -> Switch(checked = state.enabled, onCheckedChange = { voice.setEnabled(it) })
                    status is NaturalVoiceStatus.Downloading -> TextButton(onClick = { voice.cancelDownload() }) {
                        Text(stringResource(R.string.natural_voice_cancel), maxLines = 1)
                    }
                    else -> TextButton(onClick = { voice.download() }) {
                        Text(stringResource(R.string.natural_voice_download), maxLines = 1)
                    }
                }
            }
        )
        if (status == NaturalVoiceStatus.Ready) {
            SettingsDivider()
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                title = stringResource(R.string.natural_voice_speaker, state.speaker + 1, NaturalVoicePlan.SPEAKERS),
                subtitle = stringResource(R.string.natural_voice_speaker_hint),
                onClick = {
                    voice.setSpeaker((state.speaker + 1) % NaturalVoicePlan.SPEAKERS)
                    voice.speakOnce(PREVIEW_DE, "de", 0.92f)
                },
                trailing = {
                    TextButton(onClick = { voice.speakOnce(PREVIEW_DE, "de", 0.92f) }) {
                        Text(stringResource(R.string.natural_voice_try), maxLines = 1)
                    }
                }
            )
        }
        if (installed || status is NaturalVoiceStatus.Failed) {
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Delete,
                iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(R.string.natural_voice_delete),
                subtitle = stringResource(R.string.natural_voice_delete_sub, NaturalVoicePlan.APPROX_DOWNLOAD_MB),
                onClick = { voice.delete() }
            )
        }
        if (status == NaturalVoiceStatus.NotInstalled) {
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Download,
                iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(R.string.natural_voice_about_title),
                subtitle = stringResource(R.string.natural_voice_about)
            )
        }
    }
}
