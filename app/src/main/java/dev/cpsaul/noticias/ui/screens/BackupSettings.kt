package dev.cpsaul.noticias.ui.screens

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.DeepLUsage
import dev.cpsaul.noticias.backup.BackupChanges
import dev.cpsaul.noticias.backup.BackupManager
import dev.cpsaul.noticias.ui.components.SettingsDivider
import dev.cpsaul.noticias.ui.components.SettingsGroup
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.components.SettingsSectionLabel
import dev.cpsaul.noticias.ui.theme.Fiordo
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 1.15.0: Ajustes › Copia y sincronización. Guardar y restaurar una copia, y sincronizar entre
 * móviles con un archivo de la nube del usuario (ver [BackupManager]).
 */
@Composable
fun BackupAndSyncSection() {
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    remember { BackupManager.load(context); true }
    val sync by BackupManager.state.collectAsStateWithLifecycle()
    var showSyncSetup by remember { mutableStateOf(false) }
    var showSyncManage by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun describe(changes: BackupChanges): String =
        if (changes.isEmpty) {
            res.getString(R.string.copia_no_changes)
        } else {
            res.getString(R.string.copia_changes, changes.wordsAdded, changes.bookmarksAdded, changes.feedsAdded)
        }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching { BackupManager.exportTo(context, uri) }.isSuccess
            toast(res.getString(if (ok) R.string.copia_export_done else R.string.copia_export_error))
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { BackupManager.importFrom(context, uri) }
                .onSuccess { toast(describe(it)) }
                .onFailure { toast(res.getString(R.string.copia_import_error)) }
        }
    }

    fun afterSync(changes: BackupChanges?) {
        if (changes == null) {
            toast(res.getString(R.string.copia_sync_error))
        } else {
            toast(res.getString(R.string.copia_sync_done, describe(changes)))
        }
    }

    val createSyncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch { afterSync(BackupManager.startSync(context, uri)) }
    }
    val pickSyncLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch { afterSync(BackupManager.startSync(context, uri)) }
    }

    val syncSubtitle = when {
        sync.syncUri == null -> stringResource(R.string.copia_sync_off)
        sync.running -> stringResource(R.string.copia_sync_running)
        else -> {
            val name = sync.syncFileName ?: stringResource(R.string.copia_sync_file_name)
            val whenText = if (sync.lastSyncAt > 0) {
                DateUtils.getRelativeTimeSpanString(sync.lastSyncAt).toString()
            } else {
                stringResource(R.string.copia_sync_never)
            }
            if (sync.lastFailed) {
                stringResource(R.string.copia_sync_failed, name)
            } else {
                stringResource(R.string.copia_sync_on, name, whenText)
            }
        }
    }

    Column {
        SettingsSectionLabel(stringResource(R.string.copia_section))
        SettingsGroup {
            SettingsRow(
                icon = Icons.Default.CloudSync,
                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                title = stringResource(R.string.copia_sync_title),
                subtitle = syncSubtitle,
                onClick = { if (sync.syncUri == null) showSyncSetup = true else showSyncManage = true },
                trailing = {
                    if (sync.syncUri == null) {
                        TextButton(onClick = { showSyncSetup = true }) {
                            Text(stringResource(R.string.copia_sync_action_on), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        TextButton(
                            enabled = !sync.running,
                            onClick = { scope.launch { afterSync(BackupManager.syncNow(context)) } }
                        ) {
                            Text(stringResource(R.string.copia_sync_action_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Backup,
                iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(R.string.copia_export_title),
                subtitle = stringResource(R.string.copia_export_sub),
                trailing = {
                    TextButton(onClick = {
                        exportLauncher.launch("${res.getString(R.string.copia_file_name)}-${LocalDate.now()}.json")
                    }) {
                        Text(stringResource(R.string.copia_export_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Restore,
                iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(R.string.copia_import_title),
                subtitle = stringResource(R.string.copia_import_sub),
                trailing = {
                    TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) {
                        Text(stringResource(R.string.copia_import_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            )
        }
    }

    if (showSyncSetup) {
        AlertDialog(
            onDismissRequest = { showSyncSetup = false },
            title = { Text(stringResource(R.string.copia_sync_dialog_title)) },
            text = { Text(stringResource(R.string.copia_sync_dialog_body)) },
            confirmButton = {
                Button(onClick = {
                    showSyncSetup = false
                    createSyncLauncher.launch(res.getString(R.string.copia_sync_file_name))
                }) {
                    Text(stringResource(R.string.copia_sync_create), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSyncSetup = false
                    pickSyncLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                }) {
                    Text(stringResource(R.string.copia_sync_pick), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showSyncManage) {
        AlertDialog(
            onDismissRequest = { showSyncManage = false },
            title = { Text(stringResource(R.string.copia_sync_manage_title)) },
            text = {
                Text(stringResource(R.string.copia_sync_manage_body, sync.syncFileName ?: stringResource(R.string.copia_sync_file_name)))
            },
            confirmButton = {
                Button(onClick = {
                    showSyncManage = false
                    scope.launch { afterSync(BackupManager.syncNow(context)) }
                }) {
                    Text(stringResource(R.string.copia_sync_action_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSyncManage = false
                    BackupManager.stopSync(context)
                }) {
                    Text(stringResource(R.string.copia_sync_stop), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

/** 1.15.0: barra del cupo mensual de DeepL bajo su fila de Ajustes (en color de aviso desde el 80 %). */
@Composable
fun DeepLUsageBar(usage: DeepLUsage) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val nf = java.text.NumberFormat.getIntegerInstance(locale)
    val left = (usage.limit - usage.characterCount).coerceAtLeast(0L)
    val percentLeft = ((1.0 - usage.fraction) * 100).toInt().coerceIn(0, 100)
    val color = if (usage.nearLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = Fiordo.inset, bottom = Fiordo.gap)) {
        LinearProgressIndicator(
            progress = { usage.fraction.toFloat().coerceIn(0f, 1f) },
            color = color,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.deepl_usage_left, nf.format(left), percentLeft),
            style = MaterialTheme.typography.bodySmall,
            color = if (usage.nearLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Fiordo.gapSmall)
        )
    }
}
