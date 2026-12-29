package dev.cpsaul.noticias.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import dev.cpsaul.noticias.ui.components.ArticleSourceRow
import dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout
import dev.cpsaul.noticias.ui.components.NEWS_FADE_IN_MS
import dev.cpsaul.noticias.ui.components.NEWS_FADE_OUT_MS
import dev.cpsaul.noticias.ui.components.NewsListScope
import dev.cpsaul.noticias.ui.components.PhotoInPlace
import dev.cpsaul.noticias.ui.components.rememberFilePhoto
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText

/** Noticias de la Portada compuesta: la principal en el centro y dos a cada lado. */
internal const val FRONT_STORIES = 5

private const val CARD_RATIO = 1.87f
private val FIRST_ROW_PHOTO = 236.dp
private val SINGLE_LEAD_PHOTO = 340.dp

/**
 * Portada en tablet horizontal (1.41.0): la noticia principal en el centro y las cuatro siguientes en dos
 * columnas a los lados (2.ª y 4.ª a la izquierda, 3.ª y 5.ª a la derecha).
 */
@Composable
internal fun ComposedFront(
    stories: List<ArticleEntity>,
    item: @Composable (ArticleEntity, ArticleItemStyle) -> Unit
) {
    val rest = stories.drop(1)
    val left = rest.filterIndexed { i, _ -> i % 2 == 0 }
    val right = rest.filterIndexed { i, _ -> i % 2 == 1 }
    Column(modifier = Modifier.padding(bottom = Fiordo.inset)) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics { isTraversalGroup = true },
            horizontalArrangement = Arrangement.spacedBy(if (LocalAdaptiveLayout.current.stackedTopBar) 24.dp else 32.dp)
        ) {
            if (left.isNotEmpty()) SideStories(left, item, Modifier.weight(1f))
            // Lector de pantalla: la principal, primero.
            Box(modifier = Modifier.weight(2.1f).semantics { isTraversalGroup = true; traversalIndex = -1f }) {
                StorySwap(stories.first()) { item(it, ArticleItemStyle.FRONT) }
            }
            if (right.isNotEmpty()) SideStories(right, item, Modifier.weight(1f))
        }
    }
}

/** Un sitio de la Portada compuesta: si entra otra noticia, una se funde con la otra (2.5.3). */
@Composable
private fun StorySwap(article: ArticleEntity, content: @Composable (ArticleEntity) -> Unit) {
    AnimatedContent(
        targetState = article,
        contentKey = { it.id },
        transitionSpec = {
            fadeIn(tween(NEWS_FADE_IN_MS)) togetherWith fadeOut(tween(NEWS_FADE_OUT_MS)) using SizeTransform(clip = false)
        },
        label = "portada_story"
    ) { content(it) }
}

@Composable
private fun SideStories(
    stories: List<ArticleEntity>,
    item: @Composable (ArticleEntity, ArticleItemStyle) -> Unit,
    modifier: Modifier
) {
    Column(modifier = modifier.semantics { isTraversalGroup = true }) {
        stories.forEachIndexed { index, article ->
            if (index > 0) HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(bottom = Fiordo.inset)
            )
            StorySwap(article) { item(it, ArticleItemStyle.CARD) }
        }
    }
}

/**
 * Una sección en tablet: «Todas» abre con una noticia a dos columnas y cada categoría con una a lo ancho,
 * con la foto al lado; el resto, tarjetas con foto. Sin foto, la primera es una tarjeta más.
 */
internal fun NewsListScope.tabletSection(
    articles: List<ArticleEntity>,
    isAll: Boolean,
    columns: Int,
    item: @Composable (ArticleEntity, ArticleItemStyle, Dp?) -> Unit
) {
    val lead = articles.first().takeIf { !it.imageLocalPath.isNullOrBlank() }
    if (lead == null) {
        news(articles, key = { it.id }) { item(it, ArticleItemStyle.CARD, null) }
        return
    }
    if (!isAll) {
        lead(key = lead.id, columns = columns) { item(lead, ArticleItemStyle.SIDE_LEAD, null) }
        news(articles.drop(1), key = { it.id }) { item(it, ArticleItemStyle.CARD, null) }
        return
    }
    // Las que caen en la primera fila llevan la foto igual de alta que la principal.
    val beside = (columns - 2).coerceAtLeast(0)
    lead(key = lead.id, columns = 2) {
        item(lead, ArticleItemStyle.CARD_WIDE, if (beside == 0) SINGLE_LEAD_PHOTO else FIRST_ROW_PHOTO)
    }
    news(articles.drop(1).take(beside), key = { it.id }) { item(it, ArticleItemStyle.CARD, FIRST_ROW_PHOTO) }
    news(articles.drop(1 + beside), key = { it.id }) { item(it, ArticleItemStyle.CARD, null) }
}

/** Noticia de tablet con la foto encima o, en [ArticleItemStyle.SIDE_LEAD], a la izquierda. */
@Composable
internal fun TabletArticleCard(
    article: ArticleEntity,
    sourceName: String,
    style: ArticleItemStyle,
    photoHeight: Dp?,
    modifier: Modifier = Modifier
) {
    when (style) {
        ArticleItemStyle.FRONT -> Column(
            modifier = modifier.fillMaxWidth().padding(bottom = Fiordo.gapLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
        ) {
            CardPhoto(article, large = true, Modifier.fillMaxWidth().aspectRatio(if (LocalAdaptiveLayout.current.composedFront) 1.55f else 1.89f))
            Headline(article, FiordoText.frontHeadline, maxLines = 5, align = TextAlign.Center)
            Excerpt(article, maxLines = 3, align = TextAlign.Center)
            ArticleSourceRow(article = article, sourceName = sourceName, kindLabel = pieceKindLabel(article))
        }
        ArticleItemStyle.SIDE_LEAD -> Row(
            modifier = modifier.fillMaxWidth().padding(bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CardPhoto(article, large = true, Modifier.weight(1.3f).height(300.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Fiordo.gap)) {
                Headline(article, FiordoText.sideLeadHeadline, maxLines = 5)
                Excerpt(article, maxLines = 4)
                ArticleSourceRow(article = article, sourceName = sourceName, kindLabel = pieceKindLabel(article))
            }
        }
        else -> Column(
            modifier = modifier.fillMaxWidth().padding(bottom = Fiordo.gapLarge),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
        ) {
            val wide = style == ArticleItemStyle.CARD_WIDE
            CardPhoto(
                article,
                large = wide,
                Modifier.fillMaxWidth().then(if (photoHeight != null) Modifier.height(photoHeight) else Modifier.aspectRatio(CARD_RATIO))
            )
            Headline(article, if (wide) FiordoText.leadHeadline.copy(fontWeight = FontWeight.Bold) else FiordoText.storyHeadline, maxLines = 4)
            // Sin foto queda sitio para la entradilla.
            if (article.imageLocalPath.isNullOrBlank()) Excerpt(article, maxLines = 4)
            ArticleSourceRow(article = article, sourceName = sourceName, kindLabel = pieceKindLabel(article))
        }
    }
}

/** La foto guarda su sitio mientras se lee del disco; si no hay forma de enseñarla, no deja hueco. */
@Composable
private fun CardPhoto(article: ArticleEntity, large: Boolean, modifier: Modifier) {
    if (article.imageLocalPath.isNullOrBlank()) return
    val photo = rememberFilePhoto(article.imageLocalPath, maxDimensionPx = if (large) 1280 else 640)
    PhotoInPlace(photo, Fiordo.cornerCard, modifier)
}

@Composable
private fun Headline(article: ArticleEntity, style: TextStyle, maxLines: Int, align: TextAlign = TextAlign.Start) = Text(
    text = article.title,
    style = style,
    fontWeight = if (article.isRead) FontWeight.Normal else style.fontWeight ?: FontWeight.SemiBold,
    color = if (article.isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    textAlign = align,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis
)

@Composable
private fun Excerpt(article: ArticleEntity, maxLines: Int, align: TextAlign = TextAlign.Start) {
    val excerpt = remember(article.id, article.summary, article.contentMarkdown.length) {
        article.summary ?: ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown)
    }
    if (excerpt.isBlank()) return
    Text(
        text = excerpt,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 560.dp)
    )
}
