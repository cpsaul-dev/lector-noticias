package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText

/**
 * Acción escrita de las barras de arriba: una palabra en lugar de un icono de Material. Desde 1.29.1 va
 * en minúsculas normales (sin versalitas de periódico), en el estilo sobrio de Fiordo. Toca en 48 dp de alto y nunca salta a dos líneas.
 * [contentDescription] es lo que lee TalkBack cuando la palabra sola se queda corta
 * («Buscar» → «Buscar artículos»).
 */
@Composable
fun EditorialTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    uppercase: Boolean = false,
    style: TextStyle = FiordoText.headerAction
) {
    val locale = LocalConfiguration.current.locales[0]
    val shown = if (uppercase) text.uppercase(locale) else text
    val label = contentDescription ?: text
    Box(
        modifier = modifier
            .heightIn(min = Fiordo.minTouch)
            .clip(Fiordo.cornerSmall)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                this.contentDescription = label
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = shown,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}
