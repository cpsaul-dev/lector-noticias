package dev.cpsaul.noticias.ui.screens

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.domain.engine.FeedCategories

/** Editar una fuente: nombre, dirección y categoría (una existente o una nueva). */
@Composable
fun EditFeedDialog(
    feed: FeedEntity,
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (title: String, url: String, category: String) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(feed.id) { mutableStateOf(feed.title) }
    var url by remember(feed.id) { mutableStateOf(feed.url) }
    var category by remember(feed.id) { mutableStateOf(feed.category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feed_edit_title)) },
        text = {
            EditFeedFields(
                title = title,
                url = url,
                category = category,
                categories = categories,
                onTitleChange = { title = it },
                onUrlChange = { url = it },
                onCategoryChange = { category = it },
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, url, category) },
                enabled = url.isNotBlank()
            ) { Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    )
}

/** Campos de una fuente: nombre, dirección y categoría, con chips de las categorías existentes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditFeedFields(
    title: String,
    url: String,
    category: String,
    categories: List<String>,
    onTitleChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.category_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.feed_url_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = category,
            onValueChange = onCategoryChange,
            label = { Text(stringResource(R.string.feed_category_label)) },
            supportingText = { Text(stringResource(R.string.feed_category_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = FeedCategories.clean(category).equals(cat, ignoreCase = true),
                    onClick = { onCategoryChange(cat) },
                    label = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

/**
 * Crear ([original] null) o editar una categoría: nombre y qué fuentes tiene. Marcar una fuente
 * la trae aquí desde su categoría; desmarcar una de las suyas la pasa a «General».
 */
@Composable
fun EditCategoryDialog(
    original: String?,
    feeds: List<FeedEntity>,
    onDismiss: () -> Unit,
    onSave: (name: String, feedIds: Set<String>) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember(original) { mutableStateOf(original.orEmpty()) }
    var selected by remember(original) {
        mutableStateOf(feeds.filter { original != null && it.category == original }.map { it.id }.toSet())
    }
    val canSave = FeedCategories.clean(name).isNotEmpty() && (original != null || selected.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (original == null) R.string.category_new else R.string.category_edit_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.category_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.category_sources_label),
                    style = MaterialTheme.typography.labelLarge
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    feeds.forEach { feed ->
                        val checked = feed.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Checkbox) {
                                    selected = if (checked) selected - feed.id else selected + feed.id
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(feed.title, style = MaterialTheme.typography.bodyMedium)
                                if (feed.category != original) {
                                    Text(
                                        text = stringResource(R.string.category_feed_in, feed.category),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                if (original != null && original != FeedCategories.DEFAULT) {
                    Text(
                        text = stringResource(R.string.category_removed_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, selected) }, enabled = canSave) {
                Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    )
}

/** Al borrar una categoría con fuentes: pasarlas a «General» o eliminarlas también. */
@Composable
fun DeleteCategoryDialog(
    name: String,
    feedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (deleteFeeds: Boolean) -> Unit
) {
    val count = pluralStringResource(R.plurals.sources_plural, feedCount, feedCount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.category_delete_title)) },
        text = { Text(stringResource(R.string.category_delete_body, name, count)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (name != FeedCategories.DEFAULT) {
                    TextButton(onClick = { onConfirm(false) }) {
                        Text(stringResource(R.string.category_delete_move), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = { onConfirm(true) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.category_delete_all), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    )
}
