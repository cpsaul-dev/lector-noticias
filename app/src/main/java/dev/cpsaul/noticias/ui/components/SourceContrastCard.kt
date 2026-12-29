package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.cpsaul.noticias.ai.ClaimKind
import dev.cpsaul.noticias.ai.ContrastCitation
import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.data.factcheck.FactCheckMatch
import dev.cpsaul.noticias.data.factcheck.FactCheckRecheck
import dev.cpsaul.noticias.data.factcheck.VerifierCoverage
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.remote.WebNewsSearch
import dev.cpsaul.noticias.domain.engine.SourceProfiles
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.ui.screens.OriginChip
import dev.cpsaul.noticias.ui.theme.Fiordo
import java.text.DateFormat
import java.util.Date

/**
 * «Contrastar» (2.9.0): primero lo que dicen los verificadores, sin IA; después lo que cuentan otros medios,
 * cada frase con sus citas [1] [2] [3], y al final las citas con su texto literal, su medio y su enlace.
 * Sobria, sin colores por medio ni etiquetas de sesgo.
 */
@Composable
fun SourceContrastCard(
    contrast: SourceContrast,
    /** El artículo abierto: sus citas no llevan enlace, porque ya lo estás leyendo. */
    article: ArticleEntity,
    onOpenArticle: (ArticleEntity) -> Unit,
    modifier: Modifier = Modifier,
    /** Qué IA redactó las frases; null si aún no hay ninguna. */
    originLabel: String? = null,
    /** Los medios encontrados en internet no están en la app: se abren en el navegador. */
    onOpenUrl: (String) -> Unit = {}
) {
    fun open(target: ArticleEntity) {
        when {
            target.id == article.id -> Unit
            WebNewsSearch.isWebArticle(target) -> onOpenUrl(target.url)
            else -> onOpenArticle(target)
        }
    }
    val byNumber = remember(contrast.citations) { contrast.citations.associateBy { it.number } }
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.contrast_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                if (originLabel != null) OriginChip(originLabel)
            }

            VerifiersBlock(contrast.verifiers, article, onOpenUrl)

            ClaimKind.entries.forEach { kind ->
                val claims = contrast.claims.filter { it.kind == kind }
                if (claims.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SectionLabel(
                        stringResource(
                            when (kind) {
                                ClaimKind.SHARED -> R.string.contrast_shared
                                ClaimKind.DIFFERENT -> R.string.contrast_different
                                ClaimKind.ADDED -> R.string.contrast_added
                            }
                        )
                    )
                    claims.forEach { claim ->
                        CitedText(claim.text, claim.citations, onOpen = { number -> byNumber[number]?.let { open(it.article) } })
                    }
                }
            }

            if (contrast.citations.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel(stringResource(R.string.contrast_citations))
                contrast.citations.forEach { citation ->
                    CitationRow(citation, isCurrent = citation.article.id == article.id, onOpen = { open(citation.article) })
                }
            }

            ContrastNotes(contrast)
        }
    }
}

/** Lo que dicen los verificadores, o por qué no hay nada: que no salga nada no quiere decir que sea verdad. */
@Composable
private fun VerifiersBlock(verifiers: FactCheckRecheck?, article: ArticleEntity, onOpenUrl: (String) -> Unit) {
    SectionLabel(stringResource(R.string.contrast_verifiers))
    if (verifiers == null) {
        SmallNote(stringResource(R.string.factcheck_recheck_offline))
        return
    }
    val time = remember(verifiers.checkedAtMillis) {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(verifiers.checkedAtMillis))
    }
    val consulted = verifiers.consulted.joinToString(", ")
    verifiers.matches.forEachIndexed { index, match -> VerifierRow(index + 1, match, onOpenUrl) }
    if (verifiers.matches.isEmpty() && consulted.isNotBlank()) {
        Text(stringResource(R.string.factcheck_none_found), style = MaterialTheme.typography.bodyMedium)
    }
    if (consulted.isNotBlank()) SmallNote(stringResource(R.string.factcheck_recheck_consulted, consulted, time))
    if (!verifiers.feedsReached) SmallNote(stringResource(R.string.factcheck_recheck_offline))
    val language = remember(article.id) { UnicodeTextTokenizer.detectLanguage(article.contentMarkdown) }
    if (VerifierCoverage.hasGap(language)) SmallNote(stringResource(R.string.factcheck_language_gap, languageName(language)))
    if (verifiers.matches.isNotEmpty()) SmallNote(stringResource(R.string.factcheck_recheck_footer))
}

@Composable
private fun VerifierRow(number: Int, match: FactCheckMatch, onOpenUrl: (String) -> Unit) {
    val entry = match.entry
    val verdict = match.verdict
    NumberedRow(number, onOpen = { onOpenUrl(entry.reviewUrl) }.takeIf { entry.reviewUrl.startsWith("http") }) {
        SourceName(
            if (verdict != null) stringResource(R.string.factcheck_verdict_by, entry.publisherName, verdict)
            else stringResource(R.string.factcheck_related_by, entry.publisherName),
            isLink = entry.reviewUrl.startsWith("http")
        )
        entry.publishedDate?.takeIf { it.isNotBlank() }?.let { SmallNote(it.take(10)) }
        CitedQuote(entry.claimText)
        match.articleSentence?.let { SmallNote(stringResource(R.string.factcheck_matched_sentence, it)) }
    }
}

@Composable
private fun CitationRow(citation: ContrastCitation, isCurrent: Boolean, onOpen: () -> Unit) {
    val article = citation.article
    val fromWeb = WebNewsSearch.isWebArticle(article)
    // P4 (1.8.0): país e idioma de cada medio encontrado en internet.
    val scope = if (fromWeb) WebNewsSearch.scopeOf(article) else null
    val details = listOfNotNull(
        stringResource(R.string.contrast_this_article).takeIf { isCurrent },
        article.publishedAt.takeIf { it > 0L }?.let { at -> remember(at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) } },
        stringResource(R.string.contrast_found_on_web).takeIf { fromWeb },
        scope?.let { countryName(it.first) },
        scope?.let { languageName(it.second) },
        SourceProfiles.forUrl(article.url)?.let { stringResource(it.label) }
    ).joinToString(" · ")
    NumberedRow(citation.number, onOpen = onOpen.takeIf { !isCurrent }) {
        SourceName(citation.sourceName, isLink = !isCurrent)
        if (details.isNotBlank()) SmallNote(details)
        CitedQuote(citation.quote)
    }
}

/** Una cita: el número a la izquierda y, a la derecha, el medio y su texto. Toda la fila abre el enlace. */
@Composable
internal fun NumberedRow(number: Int, onOpen: (() -> Unit)?, content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Fiordo.minTouch)
            .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = "[$number]",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 26.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) { content() }
    }
}

@Composable
internal fun SourceName(text: String, isLink: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (isLink) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        textDecoration = if (isLink) TextDecoration.Underline else null
    )
}

@Composable
internal fun CitedQuote(text: String) {
    Text(text = "«$text»", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
}

@Composable
internal fun SmallNote(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun ContrastNotes(contrast: SourceContrast) {
    if (contrast.origin == null) return
    contrast.sameText.forEach { names -> SmallNote(stringResource(R.string.coverage_same_text, names.joinToString(", "))) }
    if (contrast.dropped > 0) SmallNote(pluralStringResource(R.plurals.ask_outside_dropped, contrast.dropped, contrast.dropped))
    if (contrast.webCount > 0) {
        SmallNote(pluralStringResource(R.plurals.contrast_web_note, contrast.webCount, contrast.webCount))
        SmallNote(stringResource(R.string.contrast_web_chosen_by_google))
    }
    if (contrast.noForeignOutlets) {
        SmallNote(stringResource(R.string.contrast_no_foreign_outlets))
    } else if (contrast.webCountries.size == 1 && contrast.webCount > 1) {
        SmallNote(stringResource(R.string.contrast_all_web_one_country, countryName(contrast.webCountries.first())))
    }
    if (contrast.webCount == 0 && contrast.webFailed) SmallNote(stringResource(R.string.contrast_web_failed))
    if (contrast.claims.isNotEmpty()) SmallNote(stringResource(R.string.contrast_footer))
}

/** Nombre del país en el idioma del móvil («AT» → «Austria»). */
@Composable
internal fun countryName(code: String): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return java.util.Locale.Builder().setRegion(code).build().getDisplayCountry(locale).ifBlank { code }
}

/** Nombre del idioma en el idioma del móvil («de» → «alemán»). */
@Composable
internal fun languageName(code: String): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return java.util.Locale.Builder().setLanguage(code).build().getDisplayLanguage(locale).ifBlank { code }
}
