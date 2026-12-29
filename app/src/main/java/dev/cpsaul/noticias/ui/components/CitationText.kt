package dev.cpsaul.noticias.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink

/** Una frase con sus citas numeradas detrás, «… [1] [3]». Tocar un número abre esa cita. */
@Composable
fun CitedText(text: String, numbers: List<Int>, onOpen: (Int) -> Unit, modifier: Modifier = Modifier) {
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold))
    Text(
        text = buildAnnotatedString {
            append(text)
            numbers.forEach { number ->
                append(" ")
                withLink(LinkAnnotation.Clickable("cita-$number", link) { onOpen(number) }) { append("[$number]") }
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
    )
}
