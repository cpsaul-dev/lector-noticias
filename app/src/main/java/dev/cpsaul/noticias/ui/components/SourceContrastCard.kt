package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ContrastSide
import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.ai.SourceQuote
import dev.cpsaul.noticias.ai.SourceText
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.ui.screens.OriginChip
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.text.DateFormat
import java.util.Date

/**
 * «Contrastar» (2.10.1): un debate. La pregunta en disputa, quién contesta que sí y quién que no. Cada opinión tiene dos partes que no se
 * confunden: lo que escribe la IA, con su rótulo, y la cita del medio, con su raya, su nombre y su enlace.
 * Sobria, sin colores por medio ni etiquetas de sesgo.
 */
@Composable
fun SourceContrastCard(
    contrast: SourceContrast,
    onOpenArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    originLabel: String? = null
) {
    val open = { source: SourceText -> source.saved?.let(onOpenArticle) ?: onOpenUrl(source.url) }
    AiSourcesCard(stringResource(R.string.contrast_title), originLabel, modifier) {
        if (contrast.debates.isEmpty()) {
            Text(
                text = pluralStringResource(R.plurals.contrast_nothing_different, contrast.outletsRead, contrast.outletsRead),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        contrast.debates.forEachIndexed { index, debate ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle(debate.question)
            DebateSide(stringResource(R.string.contrast_yes), debate.yes, open)
            DebateSide(stringResource(R.string.contrast_no), debate.no, open)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SectionTitle(stringResource(R.string.contrast_verifiers))
        contrast.factChecks.forEach { check ->
            WrittenByAi(check.text)
            OutletQuote(check.quote, onOpen = { open(check.quote.source) })
        }
        if (contrast.factChecks.isEmpty()) {
            val gap = contrast.verifierGap
            if (gap != null) SmallNote(stringResource(R.string.factcheck_language_gap, java.util.Locale.forLanguageTag(gap).getDisplayLanguage(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])))
            else SmallNote(stringResource(if (contrast.factCheckersReached) R.string.factcheck_none_found else R.string.contrast_verifiers_unreachable))
        }
        if (contrast.webFailed || !contrast.isEmpty) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (contrast.webFailed) SmallNote(stringResource(R.string.contrast_web_failed))
        if (!contrast.isEmpty) SmallNote(stringResource(R.string.contrast_footer))
    }
}

/** Un lado del debate: «Sí» o «No» y, debajo, quién lo defiende, con qué argumento y la cita. */
@Composable
private fun DebateSide(answer: String, sides: List<ContrastSide>, open: (SourceText) -> Unit) {
    sides.forEach { side ->
        Row(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = Fiordo.cornerSmall, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = answer,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                )
            }
            Text(text = side.holder, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        }
        WrittenByAi(side.argument)
        // Si la opinión sale del artículo que se está leyendo no hay nada que abrir.
        OutletQuote(side.quote, onOpen = { open(side.quote.source) }.takeIf { side.quote.source.number != SourceText.OPEN })
    }
}

/** Tarjeta de una función de IA que enseña de dónde sale cada cosa: título, chip de la IA y contenido. */
@Composable
internal fun AiSourcesCard(title: String, originLabel: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(Fiordo.inset), verticalArrangement = Arrangement.spacedBy(Fiordo.gap)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                if (originLabel != null) OriginChip(originLabel)
            }
            content()
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() }
    )
}

/** Una frase de la IA, siempre con su rótulo encima. */
@Composable
internal fun WrittenByAi(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = stringResource(R.string.ai_written_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1
            )
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Lo que dice el medio, con sus palabras: la cita (o su titular), una raya al lado y el enlace. */
@Composable
internal fun OutletQuote(quote: SourceQuote, onOpen: (() -> Unit)?) {
    val line = MaterialTheme.colorScheme.primary
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Fiordo.minTouch)
            .then(if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen))
            .drawBehind { drawRect(line, Offset.Zero, Size(3.dp.toPx(), size.height)) }
            .padding(start = Fiordo.gap, top = 4.dp, bottom = 4.dp)
    ) {
        Text(
            text = "«${quote.text ?: quote.source.title}»",
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (onOpen == null) SmallNote(stringResource(R.string.contrast_this_article)) else SourceLine(quote.source)
    }
}

/** Medio (con el veredicto, si es un verificador que lo publica) y fecha. */
@Composable
internal fun SourceLine(source: SourceText) {
    val date = source.publishedAt.takeIf { it > 0L }?.let { at ->
        remember(at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = source.verdict?.let { stringResource(R.string.factcheck_verdict_by, source.outlet, it) } ?: source.outlet,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (date != null) SmallNote(date)
    }
}

@Composable
internal fun SmallNote(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
