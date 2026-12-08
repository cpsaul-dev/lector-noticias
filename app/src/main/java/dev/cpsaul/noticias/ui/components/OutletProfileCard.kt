package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.domain.engine.OutletProfile
import dev.cpsaul.noticias.domain.engine.OutletProfiles
import java.util.Calendar

/**
 * Ficha del medio (1.8.0, P0.a y P8): hechos, la línea que el medio declara y mediciones publicadas,
 * cada dato con su fuente y año. Sin colores, sin puntuación única y sin nada que escriba la IA.
 * Si no hay datos, lo dice.
 */
@Composable
fun OutletProfileCard(
    sourceName: String,
    profile: OutletProfile?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val english = LocalConfiguration.current.locales[0].language == "en"
    val year = Calendar.getInstance().get(Calendar.YEAR)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = profile?.name ?: sourceName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (profile == null || profile.isEmpty) {
            Text(text = stringResource(R.string.outlet_no_data), style = MaterialTheme.typography.bodyMedium)
        } else {
            if (profile.facts.isNotEmpty()) {
                ProfileLabel(stringResource(R.string.outlet_facts))
                profile.facts.forEach { fact ->
                    Text(text = if (english) fact.textEn else fact.textEs, style = MaterialTheme.typography.bodyMedium)
                    SourceLink(fact.sourceUrl, fact.checkedOn, onOpenUrl)
                }
            }
            profile.declaredLine?.let { line ->
                ProfileLabel(stringResource(R.string.outlet_declared_line))
                Text(text = "«${line.quote}»", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
                Text(
                    text = stringResource(R.string.outlet_declared_line_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SourceLink(line.sourceUrl, line.checkedOn, onOpenUrl)
            }
            ProfileLabel(stringResource(R.string.outlet_measurements))
            if (profile.measurements.isEmpty()) {
                Text(text = stringResource(R.string.outlet_no_measurement), style = MaterialTheme.typography.bodyMedium)
            } else {
                profile.measurements.forEach { m ->
                    Text(text = if (english) m.textEn else m.textEs, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(R.string.outlet_measurement_source, m.sourceName, m.year, if (english) m.methodEn else m.methodEs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (OutletProfiles.isOld(m, year)) {
                        Text(
                            text = stringResource(R.string.outlet_measurement_old, m.year),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SourceLink(m.sourceUrl, m.checkedOn, onOpenUrl)
                }
                if (profile.measurements.map { it.sourceName }.distinct().size > 1) {
                    Text(
                        text = stringResource(R.string.outlet_measurements_differ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.outlet_footer),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun SourceLink(url: String, checkedOn: String, onOpenUrl: (String) -> Unit) {
    TextButton(onClick = { onOpenUrl(url) }, contentPadding = PaddingValues(0.dp)) {
        Text(
            text = stringResource(R.string.outlet_source_link, checkedOn),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
