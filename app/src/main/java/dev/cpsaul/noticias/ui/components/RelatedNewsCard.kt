package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.RelatedItem
import dev.cpsaul.noticias.ai.RelatedNews
import dev.cpsaul.noticias.ai.SourceText
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.ui.theme.Fiordo

const val RELATED_NEWS_TAG = "related_news"

/**
 * «Contexto» (2.10.0): arriba, si la hay, la línea temporal de cómo se ha llegado hasta aquí; debajo, noticias
 * relacionadas. El titular, el medio, la fecha y el enlace son de cada noticia; la frase de la IA lleva su rótulo.
 */
@Composable
fun RelatedNewsCard(
    related: RelatedNews,
    onOpenArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    originLabel: String? = null
) {
    val open = { source: SourceText -> source.saved?.let(onOpenArticle) ?: onOpenUrl(source.url) }
    AiSourcesCard(stringResource(R.string.context_title), originLabel, modifier.testTag(RELATED_NEWS_TAG)) {
        if (related.timeline.isNotEmpty()) {
            SectionTitle(stringResource(R.string.context_timeline))
            Column {
                related.timeline.forEachIndexed { index, step ->
                    TimelineStep(step, isFirst = index == 0, isLast = index == related.timeline.lastIndex, onOpen = { open(step.source) })
                }
            }
        }
        if (related.items.isNotEmpty()) {
            if (related.timeline.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle(stringResource(R.string.context_related))
        }
        related.items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NewsWithReason(item, Modifier.clickable(role = Role.Button) { open(item.source) })
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (related.webFailed) SmallNote(stringResource(R.string.context_web_failed))
        SmallNote(stringResource(R.string.context_footer))
    }
}

/** Un suceso de la línea temporal, con su punto y el tramo de línea que lo une a los de al lado. */
@Composable
private fun TimelineStep(step: RelatedItem, isFirst: Boolean, isLast: Boolean, onOpen: () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.primary
    NewsWithReason(
        step,
        Modifier
            .clickable(role = Role.Button, onClick = onOpen)
            .drawBehind {
                val x = 5.dp.toPx()
                val y = 11.dp.toPx()
                drawLine(line, Offset(x, if (isFirst) y else 0f), Offset(x, if (isLast) y else size.height), 2.dp.toPx())
                drawCircle(dot, 4.dp.toPx(), Offset(x, y))
            }
            .padding(start = 22.dp, bottom = if (isLast) 0.dp else Fiordo.gapLarge)
    )
}

@Composable
private fun NewsWithReason(item: RelatedItem, modifier: Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall), modifier = Modifier.fillMaxWidth().heightIn(min = Fiordo.minTouch).then(modifier)) {
        Text(text = item.source.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        SourceLine(item.source)
        if (item.text.isNotBlank()) WrittenByAi(item.text)
    }
}
