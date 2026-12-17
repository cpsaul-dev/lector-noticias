package dev.cpsaul.noticias.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.diagnostics.StabilityMonitor
import dev.cpsaul.noticias.ui.components.SettingsRow

/** 1.16.0: Ajustes › Datos › Estabilidad: arranque medio y cierres de la última semana. */
@Composable
fun StabilityRow() {
    val summary by StabilityMonitor.summary.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val subtitle = if (summary.medianColdStartMs > 0) {
        stringResource(
            R.string.estabilidad_sub,
            String.format(locale, stringResource(R.string.estabilidad_seconds), summary.medianColdStartMs / 1000.0),
            summary.closesLast7Days
        )
    } else {
        stringResource(R.string.estabilidad_sub_empty, summary.closesLast7Days)
    }
    SettingsRow(
        icon = Icons.Default.MonitorHeart,
        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = stringResource(R.string.estabilidad_title),
        subtitle = subtitle
    )
}
