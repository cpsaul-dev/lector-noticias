package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.domain.engine.PageCheckResult
import dev.cpsaul.noticias.domain.engine.PageStatus
import dev.cpsaul.noticias.domain.engine.PaidKind
import dev.cpsaul.noticias.domain.engine.TextReport

/**
 * «Cómo está hecho este texto» (1.22.0): señales del propio artículo, sin IA (ver [TextReport]).
 * Sigue los indicadores del Trust Project («¿cuál es su fuente?», «¿noticia u opinión?») y los pasos de
 * los verificadores (rastrear el dato hasta su origen, dos fuentes independientes, la foto con búsqueda
 * inversa). Describe; no puntúa ni dice si la noticia es verdad.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextReportCard(
    report: TextReport,
    author: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** «Comprobar la página original» (1.22.0): null oculta la sección. */
    onCheckPage: (() -> Unit)? = null,
    isCheckingPage: Boolean = false,
    pageCheck: PageCheckResult? = null
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.text_report_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Note(stringResource(R.string.text_report_intro))

        // Avisos: lo que el lector suele no ver y cambia cómo leer la pieza.
        val warnings = buildList {
            report.paidOrPress?.let { marker ->
                add(
                    stringResource(
                        if (marker.kind == PaidKind.SPONSORED) R.string.text_report_sponsored else R.string.text_report_press_release,
                        marker.evidence
                    )
                )
            }
            if (report.isBreaking) add(stringResource(R.string.text_report_breaking, TextReportHours))
            report.correctionNote?.let { add(stringResource(R.string.text_report_correction, it)) }
            report.oldDates?.let { add(stringResource(R.string.text_report_old_dates, it.newestYear, it.publishedYear)) }
            if (report.headlineFiguresNotInBody.isNotEmpty()) {
                add(stringResource(R.string.text_report_headline_figures, report.headlineFiguresNotInBody.joinToString(", ")))
            }
            if (report.headlineNamesNotInBody.isNotEmpty()) {
                add(stringResource(R.string.text_report_headline_names, report.headlineNamesNotInBody.joinToString(", ")))
            }
            if (report.headlineIsQuestion) add(stringResource(R.string.text_report_headline_question))
            if (report.isExcerpt) add(stringResource(R.string.text_report_excerpt))
        }
        if (warnings.isNotEmpty()) {
            Label(stringResource(R.string.text_report_section_notes))
            warnings.forEach { Text(text = "· $it", style = MaterialTheme.typography.bodyMedium) }
        }

        Label(stringResource(R.string.text_report_section_sources))
        Text(
            text = pluralStringResource(R.plurals.text_report_named_sources, report.namedSourceSentences, report.namedSourceSentences),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = pluralStringResource(R.plurals.text_report_quotes, report.quotes, report.quotes),
            style = MaterialTheme.typography.bodyMedium
        )
        if (report.anonymousSourceSentences.isEmpty()) {
            Text(text = stringResource(R.string.text_report_no_anonymous), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                text = pluralStringResource(
                    R.plurals.text_report_anonymous_sources,
                    report.anonymousSourceSentences.size,
                    report.anonymousSourceSentences.size
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            report.anonymousSourceSentences.forEach { Quote(it) }
        }
        if (report.agencies.isNotEmpty()) {
            Text(
                text = stringResource(R.string.text_report_agency, report.agencies.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(
            text = if (author.isNullOrBlank()) stringResource(R.string.text_report_no_byline)
            else stringResource(R.string.text_report_byline, author.trim()),
            style = MaterialTheme.typography.bodyMedium
        )

        if (report.figureSentences > 0) {
            Label(stringResource(R.string.text_report_section_figures))
            Text(
                text = pluralStringResource(R.plurals.text_report_figures, report.figureSentences, report.figureSentences),
                style = MaterialTheme.typography.bodyMedium
            )
            if (report.figuresWithoutSourceCount > 0) {
                Text(
                    text = pluralStringResource(
                        R.plurals.text_report_figures_no_source,
                        report.figuresWithoutSourceCount,
                        report.figuresWithoutSourceCount
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                report.figuresWithoutSource.forEach { Quote(it) }
            }
        }

        if (report.primarySources.isNotEmpty() || report.linkedSites.isNotEmpty()) {
            Label(stringResource(R.string.text_report_section_origin))
            Note(stringResource(R.string.text_report_origin_note))
            report.primarySources.forEach { source ->
                LinkRow(
                    text = if (source.linkedByArticle) stringResource(R.string.text_report_primary_linked, source.name)
                    else stringResource(R.string.text_report_primary_home, source.name),
                    url = source.url,
                    onOpenUrl = onOpenUrl
                )
            }
            val primaryUrls = report.primarySources.map { it.url }.toSet()
            report.linkedSites.filter { it.url !in primaryUrls }.forEach { site ->
                LinkRow(text = stringResource(R.string.text_report_linked_site, site.host), url = site.url, onOpenUrl = onOpenUrl)
            }
        }

        if (report.imageSearch.isNotEmpty()) {
            Label(stringResource(R.string.text_report_section_photo))
            Note(stringResource(R.string.text_report_photo_note))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                report.imageSearch.forEach { link ->
                    TextButton(onClick = { onOpenUrl(link.url) }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(text = link.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (onCheckPage != null) {
            Label(stringResource(R.string.page_check_section))
            Note(stringResource(R.string.page_check_note))
            when {
                isCheckingPage -> Text(text = stringResource(R.string.page_check_running), style = MaterialTheme.typography.bodyMedium)
                pageCheck != null -> PageCheckLines(pageCheck, onOpenUrl)
            }
            TextButton(onClick = onCheckPage, enabled = !isCheckingPage, contentPadding = PaddingValues(0.dp)) {
                Text(text = stringResource(R.string.page_check_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Note(stringResource(R.string.text_report_footer))
    }
}

@Composable
private fun PageCheckLines(result: PageCheckResult, onOpenUrl: (String) -> Unit) {
    val time = remember(result.checkedAt) {
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(result.checkedAt))
    }
    val statusText = when (result.status) {
        PageStatus.PUBLISHED -> stringResource(R.string.page_check_published, time)
        PageStatus.GONE -> stringResource(R.string.page_check_gone, time)
        PageStatus.REDIRECTED_AWAY -> stringResource(R.string.page_check_redirected, time)
        PageStatus.BLOCKED -> stringResource(R.string.page_check_blocked, time)
        PageStatus.UNREACHABLE -> stringResource(R.string.page_check_unreachable, time)
    }
    Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
    result.newTitle?.let { Text(text = stringResource(R.string.page_check_new_title, it), style = MaterialTheme.typography.bodyMedium) }
    result.correctionNote?.let { Quote(it) }
    result.modifiedAt?.let { at ->
        val date = remember(at) {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(at))
        }
        Text(text = stringResource(R.string.page_check_modified, date), style = MaterialTheme.typography.bodyMedium)
    }
    LinkRow(text = stringResource(R.string.page_check_archive), url = result.archiveUrl, onOpenUrl = onOpenUrl)
}

/** Horas que cuentan como última hora (lo mismo que [dev.cpsaul.noticias.domain.engine.TextReports.BREAKING_HOURS]). */
private val TextReportHours = dev.cpsaul.noticias.domain.engine.TextReports.BREAKING_HOURS.toInt()

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun Note(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Quote(text: String) {
    Text(text = "«$text»", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
}

@Composable
private fun LinkRow(text: String, url: String, onOpenUrl: (String) -> Unit) {
    TextButton(onClick = { onOpenUrl(url) }, contentPadding = PaddingValues(0.dp)) {
        Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
