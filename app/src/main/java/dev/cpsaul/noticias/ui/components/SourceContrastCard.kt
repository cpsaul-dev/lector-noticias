package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ContrastEntry
import dev.cpsaul.noticias.ai.SourceContrast
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.SourceProfiles

/**
 * Tarjeta del contraste de fuentes: en qué coinciden, un bloque por medio con su cita
 * comprobada y lo que solo cuentan algunos. Sobria, sin colores por medio ni etiquetas de sesgo.
 */
@Composable
fun SourceContrastCard(
    contrast: SourceContrast,
    currentArticleId: String,
    onOpenArticle: (ArticleEntity) -> Unit,
    modifier: Modifier = Modifier,
    /** Los medios encontrados en internet no están en la app: se abren en el navegador. */
    onOpenUrl: (String) -> Unit = {}
) {
    Surface(
        shape = dev.cpsaul.noticias.ui.theme.Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.contrast_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )

            if (contrast.points.isNotEmpty()) {
                SectionLabel(stringResource(R.string.contrast_shared))
                contrast.points.forEach { point ->
                    Text(
                        text = "• ${point.text} (${point.sources.joinToString(", ")})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            contrast.entries.forEach { entry ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                EntryBlock(entry, isCurrent = entry.article.id == currentArticleId, onOpenArticle = onOpenArticle, onOpenUrl = onOpenUrl)
            }

            contrast.missing?.let { missing ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel(stringResource(R.string.contrast_missing))
                Text(text = missing, style = MaterialTheme.typography.bodyMedium)
            }

            if (contrast.webCount > 0) {
                Text(
                    text = androidx.compose.ui.res.pluralStringResource(R.plurals.contrast_web_note, contrast.webCount, contrast.webCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.contrast_web_chosen_by_google),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (contrast.noForeignOutlets) {
                Text(
                    text = stringResource(R.string.contrast_no_foreign_outlets),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (contrast.webCountries.size == 1 && contrast.webCount > 1) {
                Text(
                    text = stringResource(R.string.contrast_all_web_one_country, countryName(contrast.webCountries.first())),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (contrast.webCount == 0 && contrast.webFailed) {
                Text(
                    text = stringResource(R.string.contrast_web_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = stringResource(R.string.contrast_footer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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
private fun EntryBlock(
    entry: ContrastEntry,
    isCurrent: Boolean,
    onOpenArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val fromWeb = dev.cpsaul.noticias.data.remote.WebNewsSearch.isWebArticle(entry.article)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = entry.sourceName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (fromWeb) {
            // P4 (1.8.0): país e idioma de cada medio encontrado en internet.
            val scope = dev.cpsaul.noticias.data.remote.WebNewsSearch.scopeOf(entry.article)
            Text(
                text = listOfNotNull(
                    stringResource(R.string.contrast_found_on_web),
                    scope?.let { countryName(it.first) },
                    scope?.let { languageName(it.second) }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        SourceProfiles.forUrl(entry.article.url)?.let { profile ->
            Text(
                text = stringResource(profile.label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        when {
            entry.quote != null -> {
                entry.focus?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    text = "«${entry.quote}»",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic
                )
                Text(
                    text = stringResource(R.string.contrast_quote_checked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            entry.quoteRejected -> Text(
                text = stringResource(R.string.contrast_quote_rejected),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> Text(
                text = stringResource(R.string.contrast_no_answer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!isCurrent) {
            TextButton(
                onClick = { if (fromWeb) onOpenUrl(entry.article.url) else onOpenArticle(entry.article) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                Text(
                    text = stringResource(R.string.contrast_read_in, entry.sourceName),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Nombre del país en el idioma del móvil («AT» → «Austria»). */
@Composable
private fun countryName(code: String): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return java.util.Locale.Builder().setRegion(code).build().getDisplayCountry(locale).ifBlank { code }
}

/** Nombre del idioma en el idioma del móvil («de» → «alemán»). */
@Composable
private fun languageName(code: String): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return java.util.Locale.Builder().setLanguage(code).build().getDisplayLanguage(locale).ifBlank { code }
}
