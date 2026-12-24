package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.minimumInteractiveComponentSize
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.ClusterComparison
import dev.cpsaul.noticias.ui.viewmodel.StorySummaryState

private fun sourceName(article: ArticleEntity, feedTitlesById: Map<String, String>): String =
    feedTitlesById[article.feedId] ?: article.author?.takeIf { it.isNotBlank() } ?: article.feedId

/**
 * Franja discreta bajo una tarjeta de la Edición: "3 fuentes · El País, BBC, +1".
 * Solo se muestra si la historia la cuentan al menos dos medios.
 */
@Composable
fun StorySourcesStrip(
    story: BriefingStory,
    feedTitlesById: Map<String, String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!story.isMultiSource) return
    val names = story.articles.map { sourceName(it, feedTitlesById) }.distinct()
    val shown = names.take(2).joinToString(", ")
    val rest = names.size - 2
    val label = buildString {
        append(stringResource(R.string.story_sources_count, story.sourceCount))
        append(" · ")
        append(shown)
        if (rest > 0) append(", +").append(rest)
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // Zona táctil de 48 dp aunque la píldora se vea más baja (accesibilidad).
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Vista de una historia con varias fuentes: resumen combinado con IA (etiquetado como
 * contenido generado, §8.3), comparación determinista de respaldo y lista de fuentes.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun StoryGroupSheet(
    story: BriefingStory,
    feedTitlesById: Map<String, String>,
    summary: StorySummaryState?,
    comparison: ClusterComparison,
    onRequestSummary: (force: Boolean) -> Unit,
    onSelectArticle: (ArticleEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(story.lead.id) { onRequestSummary(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.story_sheet_subtitle, story.sourceCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = story.lead.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            CombinedSummaryCard(summary = summary, onRetry = { onRequestSummary(true) })

            if (summary?.text.isNullOrBlank() && summary?.isLoading != true) {
                DeterministicComparison(comparison)
            }

            Text(
                text = stringResource(R.string.story_sources_title),
                style = MaterialTheme.typography.titleSmall
            )
            Column {
                story.articles.forEachIndexed { index, article ->
                    if (index > 0) HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                onDismiss()
                                onSelectArticle(article)
                            }
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // 1.31.0: el medio la tiene arriba en su feed (orden editorial real, sin IA).
                        val featuredLabel = stringResource(R.string.story_source_featured)
                        val name = sourceName(article, feedTitlesById)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutletIcon(article = article, name = name, size = 18.dp)
                            Text(
                                text = name + if (article.id in story.prominentRanks) " · $featuredLabel" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = article.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CombinedSummaryCard(summary: StorySummaryState?, onRetry: () -> Unit) {
    val originLabel = when (summary?.origin) {
        ExecutionTarget.CLOUD_GATEWAY -> stringResource(R.string.ai_origin_cloud)
        ExecutionTarget.CHATGPT_OAUTH -> stringResource(R.string.ai_origin_chatgpt)
        else -> stringResource(R.string.ai_origin_on_device)
    }
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.story_combined_summary),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                if (!summary?.text.isNullOrBlank()) {
                    // Etiqueta explícita de contenido sintético (§8.3, EU AI Act).
                    Text(
                        text = stringResource(R.string.story_ai_label, originLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            when {
                summary?.isLoading == true -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                    Text(
                        text = stringResource(R.string.story_summary_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                !summary?.text.isNullOrBlank() -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = summary?.text.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    // P0: aviso de las líneas quitadas por traer datos que no estaban en los textos.
                    summary?.statusMessage?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = summary?.statusMessage ?: stringResource(R.string.story_summary_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.story_summary_retry), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeterministicComparison(comparison: ClusterComparison) {
    if (comparison.sharedTerms.isEmpty() && comparison.uniqueBySource.values.all { it.isEmpty() }) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (comparison.sharedTerms.isNotEmpty()) {
            Text(
                text = stringResource(R.string.story_shared_terms),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comparison.sharedTerms.forEach { term ->
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(
                            text = term,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        val unique = comparison.uniqueBySource.filterValues { it.isNotEmpty() }
        if (unique.isNotEmpty()) {
            Text(
                text = stringResource(R.string.story_unique_terms),
                style = MaterialTheme.typography.titleSmall
            )
            unique.forEach { (source, terms) ->
                Text(
                    text = "$source: ${terms.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
