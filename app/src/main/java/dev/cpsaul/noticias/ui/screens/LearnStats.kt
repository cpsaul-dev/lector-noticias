package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.engine.LearningStatsSummary
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.time.LocalDate
import java.time.format.TextStyle

/** Altura de la barra del día con más repasos. */
private val LOAD_BAR_MAX = 56.dp

/**
 * Estadísticas de Aprender (1.15.0), solo con tus datos: racha, mejor racha, palabras dominadas y
 * cuántos repasos tocan cada uno de los próximos 7 días. Sin rojo ni cifras de fallos.
 */
@Composable
fun LearningStatsCard(stats: LearningStatsSummary, modifier: Modifier = Modifier) {
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                StatFigure(
                    value = stats.streakDays.toString(),
                    label = stringResource(R.string.learn_stats_streak),
                    modifier = Modifier.weight(1f)
                )
                StatFigure(
                    value = stats.bestStreakDays.toString(),
                    label = stringResource(R.string.learn_stats_best_streak),
                    modifier = Modifier.weight(1f)
                )
                StatFigure(
                    value = stats.masteredWords.toString(),
                    label = stringResource(R.string.learn_stats_mastered, stats.totalWords),
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = stringResource(R.string.learn_stats_load_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DailyLoadBars(load = stats.dailyLoad)
            if (stats.newWaiting > 0) {
                Text(
                    text = pluralStringResource(R.plurals.learn_stats_new_waiting, stats.newWaiting, stats.newWaiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = pluralStringResource(R.plurals.learn_stats_active_30, stats.activeDaysLast30, stats.activeDaysLast30),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatFigure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Siete barras (hoy y los 6 días siguientes) con su cifra encima; TalkBack lee el resumen. */
@Composable
private fun DailyLoadBars(load: List<Int>) {
    val max = (load.maxOrNull() ?: 0).coerceAtLeast(1)
    val today = remember { LocalDate.now() }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val todayLabel = stringResource(R.string.learn_stats_today)
    val labels = remember(today, locale, todayLabel, load.size) {
        load.indices.map { i ->
            if (i == 0) todayLabel else today.plusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        }
    }
    val a11y = stringResource(
        R.string.learn_stats_load_a11y,
        labels.zip(load).joinToString(", ") { (d, n) -> "$d $n" }
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = a11y },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        load.forEachIndexed { i, n ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = n.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                val height = if (n == 0) 2.dp else LOAD_BAR_MAX * (n.toFloat() / max)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(height.coerceAtLeast(2.dp))
                        .background(
                            if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                            Fiordo.cornerSmall
                        )
                )
                Text(
                    text = labels[i],
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
