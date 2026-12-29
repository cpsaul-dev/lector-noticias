package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.TimelineEntry
import dev.cpsaul.noticias.ai.TopicTimeline
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.remote.WebNewsSearch
import dev.cpsaul.noticias.ui.screens.OriginChip
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.text.DateFormat
import java.util.Date

const val TOPIC_TIMELINE_TAG = "topic_timeline"

/**
 * «Contexto» (2.9.0): noticias del mismo tema en una línea temporal, de la más antigua a la más nueva. Cada
 * punto es una noticia real con su fecha, su medio y su enlace. La frase de la IA lleva debajo la cita literal
 * que la respalda; si no se pudo comprobar, sale el titular del medio.
 */
@Composable
fun TopicTimelineCard(
    timeline: TopicTimeline,
    onOpenArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    originLabel: String? = null
) {
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().testTag(TOPIC_TIMELINE_TAG)
    ) {
        Column(modifier = Modifier.padding(Fiordo.inset)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Fiordo.gapSmall)) {
                Text(
                    text = stringResource(R.string.context_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                if (originLabel != null) OriginChip(originLabel)
            }
            timeline.entries.forEachIndexed { index, entry ->
                TimelineStep(
                    entry = entry,
                    isFirst = index == 0,
                    isLast = index == timeline.entries.lastIndex,
                    onOpen = { if (WebNewsSearch.isWebArticle(entry.article)) onOpenUrl(entry.article.url) else onOpenArticle(entry.article) }
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall), modifier = Modifier.padding(top = Fiordo.gapSmall)) {
                if (timeline.dropped > 0) SmallNote(pluralStringResource(R.plurals.context_dropped, timeline.dropped, timeline.dropped))
                if (timeline.webFailed) SmallNote(stringResource(R.string.context_web_failed))
                SmallNote(stringResource(if (timeline.origin != null) R.string.context_footer else R.string.context_footer_headlines))
            }
        }
    }
}

@Composable
private fun TimelineStep(entry: TimelineEntry, isFirst: Boolean, isLast: Boolean, onOpen: () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val dot = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val date = remember(entry.article.publishedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.article.publishedAt))
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Fiordo.minTouch)
            .then(if (entry.isCurrent) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen))
            .drawBehind {
                val x = 5.dp.toPx()
                val y = 15.dp.toPx()
                drawLine(line, Offset(x, if (isFirst) y else 0f), Offset(x, if (isLast) y else size.height), 2.dp.toPx())
                drawCircle(dot, (if (entry.isCurrent) 5.dp else 4.dp).toPx(), Offset(x, y))
            }
            .padding(start = 22.dp, top = 6.dp, bottom = 10.dp)
    ) {
        Text(
            text = date + if (entry.isCurrent) " · " + stringResource(R.string.story_you_are_reading) else "",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (entry.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = "${entry.sentence ?: entry.article.title} [${entry.number}]", style = MaterialTheme.typography.bodyMedium)
        entry.quote?.let { CitedQuote(it) }
        SourceName("[${entry.number}] ${entry.sourceName}", isLink = !entry.isCurrent)
    }
}
