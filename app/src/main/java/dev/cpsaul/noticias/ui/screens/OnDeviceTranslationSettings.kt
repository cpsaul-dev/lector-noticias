package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.LanguageModelState
import dev.cpsaul.noticias.ai.OnDeviceLanguages
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.util.Locale

private const val GOOGLE_TRANSLATE_PAGE = "https://translate.google.com"

/**
 * Ajustes › Traducción › Traducción en el móvil (1.38.0): descargar y borrar los idiomas de ML Kit, cuándo
 * se usa y el aviso legal que pide Google.
 */
@Composable
fun OnDeviceTranslationRow(
    languages: Map<String, LanguageModelState>,
    onRefresh: () -> Unit,
    onDownload: (language: String, allowMobileData: Boolean) -> Unit,
    onDelete: (language: String) -> Unit,
    isMetered: () -> Boolean
) {
    LaunchedEffect(Unit) { onRefresh() }
    var open by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val ready = languages.filter { (code, state) -> state == LanguageModelState.READY && code != OnDeviceLanguages.BUILT_IN }
        .keys.map { languageName(it, locale) }
    SettingsRow(
        icon = Icons.Default.DownloadForOffline,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.settings_google_title),
        subtitle = if (ready.isEmpty()) {
            stringResource(R.string.settings_google_none)
        } else {
            stringResource(R.string.settings_google_ready, ready.joinToString(", "))
        },
        showChevron = true,
        onClick = { open = true }
    )
    if (open) {
        OnDeviceTranslationDialog(languages, onDownload, onDelete, isMetered, onDismiss = { open = false })
    }
}

@Composable
private fun OnDeviceTranslationDialog(
    languages: Map<String, LanguageModelState>,
    onDownload: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    isMetered: () -> Boolean,
    onDismiss: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val uriHandler = LocalUriHandler.current
    var askMobileData by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_google_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
            ) {
                Text(stringResource(R.string.settings_google_body), style = MaterialTheme.typography.bodyMedium)
                languages.forEach { (code, state) ->
                    LanguageModelRow(
                        code = code,
                        name = languageName(code, locale),
                        state = state,
                        onDownload = { if (isMetered()) askMobileData = code else onDownload(code, false) },
                        onDelete = { onDelete(code) }
                    )
                }
                Text(
                    stringResource(R.string.settings_google_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.google_translate_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { runCatching { uriHandler.openUri(GOOGLE_TRANSLATE_PAGE) } }) {
                    Text(stringResource(R.string.settings_google_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    )
    askMobileData?.let { code ->
        AlertDialog(
            onDismissRequest = { askMobileData = null },
            title = { Text(stringResource(R.string.settings_google_mobile_data_title)) },
            text = { Text(stringResource(R.string.settings_google_mobile_data_body, languageName(code, locale), OnDeviceLanguages.DOWNLOAD_MB)) },
            confirmButton = {
                Button(onClick = {
                    askMobileData = null
                    onDownload(code, true)
                }) {
                    Text(stringResource(R.string.settings_google_download), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { askMobileData = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

@Composable
private fun LanguageModelRow(
    code: String,
    name: String,
    state: LanguageModelState,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val status = when {
        code == OnDeviceLanguages.BUILT_IN -> stringResource(R.string.settings_google_built_in)
        state == LanguageModelState.READY -> stringResource(R.string.settings_google_state_ready)
        state == LanguageModelState.DOWNLOADING -> stringResource(R.string.settings_google_state_downloading)
        state == LanguageModelState.ERROR -> stringResource(R.string.settings_google_state_error)
        else -> stringResource(R.string.settings_google_state_size, OnDeviceLanguages.DOWNLOAD_MB)
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = Fiordo.minTouch),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (state == LanguageModelState.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (code != OnDeviceLanguages.BUILT_IN && state != LanguageModelState.DOWNLOADING) {
            val delete = state == LanguageModelState.READY
            val label = stringResource(if (delete) R.string.settings_google_delete else R.string.settings_google_download)
            TextButton(
                onClick = if (delete) onDelete else onDownload,
                modifier = Modifier.semantics { contentDescription = "$label: $name" }
            ) {
                Text(label, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** «Alemán», en el idioma de la app. */
private fun languageName(code: String, locale: Locale): String =
    Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
