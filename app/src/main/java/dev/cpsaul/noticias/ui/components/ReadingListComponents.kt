package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.ReadingListEntity
import dev.cpsaul.noticias.data.local.ReadingLists
import dev.cpsaul.noticias.ui.theme.Fiordo

/** Nombre visible de una lista: «Leer luego» se traduce; las demás, como las llamó el usuario. */
@Composable
fun readingListName(list: ReadingListEntity): String =
    if (list.id == ReadingLists.READ_LATER) stringResource(R.string.reading_list_read_later) else list.name

/**
 * Hoja «Añadir a una lista» del lector (1.16.0): una casilla por lista (Leer luego primero) y
 * «Lista nueva», que crea la lista con el artículo dentro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingListPickerSheet(
    lists: List<ReadingListEntity>,
    selected: Set<String>,
    onToggle: (listId: String) -> Unit,
    onCreate: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showNew by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Fiordo.gutter)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = stringResource(R.string.reading_list_add_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            lists.forEach { list ->
                val checked = list.id in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Fiordo.minTouch)
                        .clickable(role = Role.Checkbox) { onToggle(list.id) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(
                        text = readingListName(list),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp).weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Fiordo.minTouch)
                    .clickable(role = Role.Button) { showNew = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.reading_list_new),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
    if (showNew) {
        ReadingListNameDialog(
            title = stringResource(R.string.reading_list_new),
            initial = "",
            onConfirm = { name ->
                onCreate(name)
                showNew = false
            },
            onDismiss = { showNew = false }
        )
    }
}

/** Nombre de una lista nueva o de una que se renombra. */
@Composable
fun ReadingListNameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 40) draft = it },
                label = { Text(stringResource(R.string.reading_list_name_label)) },
                placeholder = { Text(stringResource(R.string.reading_list_name_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(draft) }, enabled = draft.isNotBlank()) {
                Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    )
}
