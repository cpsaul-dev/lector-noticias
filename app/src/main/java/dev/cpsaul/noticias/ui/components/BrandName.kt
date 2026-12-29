package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.FiordoText

internal const val BRAND_TILE_TAG = "brand_tile"

private const val TILE_ID = "tile"

/** Alto del icono respecto a la letra (22 de 28 sp): lo que mide una mayúscula y un poco más. */
private const val TILE_EM = 22f / 28f
private const val TILE_GAP_EM = 3f / 28f

/** Baja esta parte de su alto, para que sobresalga lo mismo por arriba que por debajo de las letras. */
private const val TILE_DROP = 1f / 22f

/**
 * Nombre de la app en la cabecera con su icono en el sitio de la primera letra (2.7.0, elegido por Saúl).
 * El icono va dentro del texto y se mide en em: se apoya en la base y encoge con la letra. El texto sigue
 * siendo «D'Voile» entero para TalkBack. Con letra grande el nombre se reduce un poco antes que cortarse.
 */
@Composable
internal fun BrandName(title: String, modifier: Modifier = Modifier) {
    val text = remember(title) {
        buildAnnotatedString {
            if (title.isNotEmpty()) appendInlineContent(TILE_ID, alternateText = title.take(1))
            append(title.drop(1))
        }
    }
    Text(
        text = text,
        modifier = modifier,
        style = FiordoText.masthead,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = FiordoText.masthead.fontSize),
        inlineContent = BrandTile
    )
}

private val BrandTile = mapOf(
    TILE_ID to InlineTextContent(
        Placeholder(width = (TILE_EM + TILE_GAP_EM).em, height = TILE_EM.em, placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_brand_tile),
            contentDescription = null,
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .graphicsLayer { translationY = size.height * TILE_DROP }
                .testTag(BRAND_TILE_TAG)
        )
    }
)
