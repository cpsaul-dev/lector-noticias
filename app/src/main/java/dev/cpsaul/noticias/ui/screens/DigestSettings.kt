package dev.cpsaul.noticias.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.digest.DigestCenter
import dev.cpsaul.noticias.digest.DigestSettings
import dev.cpsaul.noticias.digest.WeeklyReportText
import dev.cpsaul.noticias.ui.components.SettingsDivider
import dev.cpsaul.noticias.ui.components.SettingsGroup
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.components.SettingsSectionLabel
import dev.cpsaul.noticias.ui.theme.Fiordo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** 1.17.0: Ajustes › Resúmenes: resumen diario, informe semanal y «Ver mi semana». */
@Composable
fun DigestSettingsSection() {
    val context = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    remember { DigestCenter.load(context); true }
    val settings by DigestCenter.settings.collectAsStateWithLifecycle()
    var pendingEnable by remember { mutableStateOf<((DigestSettings) -> DigestSettings)?>(null) }
    var weeklyLines by remember { mutableStateOf<List<String>?>(null) }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val change = pendingEnable
        pendingEnable = null
        if (granted && change != null) {
            DigestCenter.update(context, change)
        } else if (!granted) {
            Toast.makeText(context, res.getString(R.string.resumen_notifications_off), Toast.LENGTH_LONG).show()
        }
    }

    /** Encender pide antes el permiso de notificaciones (Android 13+); apagar no. */
    fun enable(on: Boolean, change: (DigestSettings) -> DigestSettings) {
        if (on && !DigestCenter.canNotify(context)) {
            pendingEnable = change
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DigestCenter.update(context, change)
        }
    }

    val timeText = LocalTime.of(settings.hour, settings.minute)
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

    Column {
        SettingsSectionLabel(stringResource(R.string.resumen_section))
        SettingsGroup {
            SettingsRow(
                icon = Icons.Default.NotificationsActive,
                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                title = stringResource(R.string.resumen_daily_row),
                subtitle = stringResource(R.string.resumen_daily_sub, timeText),
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                        if (settings.dailyEnabled) {
                            TextButton(onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, m -> DigestCenter.update(context) { it.copy(hour = h, minute = m) } },
                                    settings.hour,
                                    settings.minute,
                                    DateFormat.is24HourFormat(context)
                                ).show()
                            }) {
                                Text(stringResource(R.string.resumen_hour_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Switch(
                            checked = settings.dailyEnabled,
                            onCheckedChange = { on -> enable(on) { it.copy(dailyEnabled = on) } }
                        )
                    }
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Today,
                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                title = stringResource(R.string.resumen_weekly_row),
                subtitle = stringResource(R.string.resumen_weekly_sub),
                trailing = {
                    Switch(
                        checked = settings.weeklyEnabled,
                        onCheckedChange = { on -> enable(on) { it.copy(weeklyEnabled = on) } }
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                icon = Icons.Default.Insights,
                iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                title = stringResource(R.string.resumen_weekly_view),
                subtitle = stringResource(R.string.resumen_weekly_view_sub),
                trailing = {
                    TextButton(onClick = {
                        scope.launch {
                            val report = withContext(Dispatchers.IO) { DigestCenter.weeklyReport(context) }
                            weeklyLines = WeeklyReportText.lines(context, report)
                        }
                    }) {
                        Text(stringResource(R.string.resumen_weekly_view_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            )
        }
    }

    weeklyLines?.let { lines ->
        AlertDialog(
            onDismissRequest = { weeklyLines = null },
            title = { Text(stringResource(R.string.resumen_weekly_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = {
                TextButton(onClick = { weeklyLines = null }) {
                    Text(stringResource(R.string.action_close), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}
