package dev.cpsaul.noticias.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ArticleNote
import dev.cpsaul.noticias.ai.NoteKind

/** Nombre corto de cada tipo de nota (METODOLOGIA.md §4). */
@Composable
fun noteKindLabel(kind: NoteKind): String = stringResource(
    when (kind) {
        NoteKind.VERIFIER_VERDICT -> R.string.note_kind_verifier_verdict
        NoteKind.VERIFIER_RELATED -> R.string.note_kind_verifier_related
        NoteKind.FIGURE -> R.string.note_kind_figure
        NoteKind.NO_PUBLIC_SOURCE -> R.string.note_kind_no_public_source
        NoteKind.FORECAST -> R.string.note_kind_forecast
        NoteKind.CAUSE -> R.string.note_kind_cause
        NoteKind.OPEN_DEBATE -> R.string.note_kind_open_debate
        NoteKind.DISPUTED_TERM -> R.string.note_kind_disputed_term
        NoteKind.OPINION -> R.string.note_kind_opinion
        NoteKind.TESTIMONY -> R.string.note_kind_testimony
        NoteKind.SATIRE -> R.string.note_kind_satire
    }
)

/** Qué significa cada tipo, cuando la IA no dio una explicación comprobable. */
@Composable
private fun noteKindMeaning(kind: NoteKind): String = stringResource(
    when (kind) {
        NoteKind.VERIFIER_VERDICT -> R.string.note_meaning_verifier_verdict
        NoteKind.VERIFIER_RELATED -> R.string.note_meaning_verifier_related
        NoteKind.FIGURE -> R.string.note_meaning_figure
        NoteKind.NO_PUBLIC_SOURCE -> R.string.note_meaning_no_public_source
        NoteKind.FORECAST -> R.string.note_meaning_forecast
        NoteKind.CAUSE -> R.string.note_meaning_cause
        NoteKind.OPEN_DEBATE -> R.string.note_meaning_open_debate
        NoteKind.DISPUTED_TERM -> R.string.note_meaning_disputed_term
        NoteKind.OPINION -> R.string.note_meaning_opinion
        NoteKind.TESTIMONY -> R.string.note_meaning_testimony
        NoteKind.SATIRE -> R.string.note_meaning_satire
    }
)

/**
 * Nota discreta bajo un párrafo (1.8.0): una raya fina y el tipo en una línea. Al tocarla se abre
 * la frase exacta, por qué conviene mirarla y cómo se encontró (IA comprobada o verificador).
 */
@Composable
fun ArticleNoteView(note: ArticleNote, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(note.quote, note.kind) { mutableStateOf(false) }
    val accent = if (note.kind.fromVerifier) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
    val openState = stringResource(if (expanded) R.string.note_state_open else R.string.note_state_closed)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(accent)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics { stateDescription = openState }
            ) {
                val label = noteKindLabel(note.kind) + (note.verdict?.let { ": $it" } ?: "")
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (expanded) "−" else "+",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text(
                        text = "«${note.quote}»",
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic
                    )
                    Text(
                        text = note.why ?: noteKindMeaning(note.kind),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    note.attributedTo?.let {
                        Text(
                            text = stringResource(R.string.note_attributed_to, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (note.kind.fromVerifier) {
                            stringResource(R.string.note_method_checker, note.publisher.orEmpty())
                        } else {
                            stringResource(R.string.note_method_ai)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    note.url?.let { url ->
                        TextButton(onClick = { onOpenUrl(url) }) {
                            Text(
                                text = stringResource(R.string.note_open_check),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
