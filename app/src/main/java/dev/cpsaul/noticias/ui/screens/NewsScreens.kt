package dev.cpsaul.noticias.ui.screens

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import dev.cpsaul.noticias.ui.components.NewsList
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.ClusterComparison
import dev.cpsaul.noticias.ui.components.ArticleSourceRow
import dev.cpsaul.noticias.ui.components.OutletIcon
import dev.cpsaul.noticias.ui.components.ReaderSourceHeader
import dev.cpsaul.noticias.ui.components.StoryGroupSheet
import dev.cpsaul.noticias.ui.components.StorySourcesStrip
import dev.cpsaul.noticias.ui.viewmodel.StorySummaryState
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import dev.cpsaul.noticias.ui.components.centerOnItem
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import dev.cpsaul.noticias.ui.components.PageContentSlop
import dev.cpsaul.noticias.ui.components.PagerGestureSlop
import dev.cpsaul.noticias.ui.components.quickPagerFling
import dev.cpsaul.noticias.ui.components.RowGestureLock
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.focusRequester
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ActionKind
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import dev.cpsaul.noticias.ui.components.articlePhotoItem
import dev.cpsaul.noticias.ui.components.markdownBlockKey
import dev.cpsaul.noticias.ui.components.markdownBodyItems
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.ArticleFactCheckState
import java.io.File

/**
 * Minutos de lectura (190 palabras/min). Cuenta las palabras en una sola pasada, sin partir el
 * texto en una lista: se llama al pintar cada tarjeta del feed.
 */
/** Sección «Opinión» de Artículos: no es una categoría de fuentes, así que no puede chocar con un nombre. */
internal const val OPINION_SECTION = "\u0001opinion"

/** Las secciones de Artículos en su orden: «Todas» (null), las categorías y, si hay, «Opinión». */
internal fun articleSectionKeys(categories: List<String>, hasOpinion: Boolean): List<String?> =
    listOf<String?>(null) + categories + (if (hasOpinion) listOf(OPINION_SECTION) else emptyList())

@Composable
internal fun articleSectionLabel(section: String?): String = when (section) {
    null -> stringResource(R.string.feed_all_categories)
    OPINION_SECTION -> stringResource(R.string.feed_opinion_section)
    else -> section
}

/**
 * Artículos de cada sección de Artículos (1.33.0): «Todas» (clave null) sin repetir una noticia que
 * traen dos fuentes, «Opinión» aparte y cada categoría solo con los de sus fuentes (estanca). Se
 * calcula fuera del hilo principal, en una pasada, en vez de filtrar 1.500 artículos al pintar cada página.
 */
internal fun buildArticleSections(
    articles: List<ArticleEntity>,
    feedCategoriesById: Map<String, String>,
    opinionIds: Set<String>
): Map<String?, List<ArticleEntity>> {
    val all = ArrayList<ArticleEntity>()
    val opinion = ArrayList<ArticleEntity>()
    val seenAll = HashSet<String>()
    val seenOpinion = HashSet<String>()
    val byCategory = HashMap<String, ArrayList<ArticleEntity>>()
    for (article in articles) {
        val dedupKey = article.url.ifBlank { article.id }
        if (article.id in opinionIds) {
            if (seenOpinion.add(dedupKey)) opinion += article
            continue
        }
        if (seenAll.add(dedupKey)) all += article
        feedCategoriesById[article.feedId]?.let { cat -> byCategory.getOrPut(cat) { ArrayList() } += article }
    }
    val out = HashMap<String?, List<ArticleEntity>>(byCategory.size + 2)
    out[null] = all
    out[OPINION_SECTION] = opinion
    out.putAll(byCategory)
    return out
}

/** [lengthFactor] (1.26.0): cuánto más largo es el cuerpo entero que el recibido (listas). */
internal fun estimateReadingMinutes(markdown: String, lengthFactor: Float = 1f): Int {
    var words = 0
    var inWord = false
    for (ch in markdown) {
        if (ch.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            words++
        }
    }
    return ((words * lengthFactor) / 190).toInt().coerceAtLeast(1)
}

@Composable
internal fun LocalThumbnail(
    imageLocalPath: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    large: Boolean = cornerRadius == 0.dp
) {
    if (imageLocalPath.isNullOrBlank()) return
    val maxDim = if (large) 960 else 256
    val bitmap = dev.cpsaul.noticias.ui.components.rememberScaledFileBitmap(imageLocalPath, maxDimensionPx = maxDim)
        ?: return

    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(cornerRadius))
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BriefingScreen(
    articles: List<ArticleEntity>,
    feedTitlesById: Map<String, String>,
    existingFeedUrls: Set<String>,
    isSyncing: Boolean,
    isAddingFeed: Boolean,
    onSelectArticle: (ArticleEntity) -> Unit,
    onToggleBookmark: (ArticleEntity) -> Unit,
    onToggleRead: (ArticleEntity) -> Unit,
    onShareArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSyncNow: () -> Unit,
    onAddFeed: (title: String, url: String, category: String, onDone: (Boolean) -> Unit) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    onDeleteArticle: (ArticleEntity) -> Unit = {},
    stories: List<BriefingStory> = emptyList(),
    storySummaries: Map<String, StorySummaryState> = emptyMap(),
    onSummarizeStory: (BriefingStory, Boolean) -> Unit = { _, _ -> },
    compareStory: (BriefingStory) -> ClusterComparison = { ClusterComparison(it.lead.title, it.sourceCount, emptyList(), emptyMap()) },
    /** Aún no ha salido lo guardado (1.26.0): esqueleto en vez del aviso de Portada vacía. */
    isLoading: Boolean = false,
    /** Sin conexión (1.34.0): aviso en una línea y lo guardado. */
    isOffline: Boolean = false
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    val storyByLeadId = remember(stories) { stories.associateBy { it.lead.id } }
    var openStoryLeadId by rememberSaveable { mutableStateOf<String?>(null) }
    val totalCount = articles.size
    val readCount = articles.count { it.isRead }
    val progress = if (totalCount > 0) readCount.toFloat() / totalCount.toFloat() else 0f
    val displayedArticles = remember(articles, onlyUnread) {
        if (onlyUnread) articles.filter { !it.isRead } else articles
    }

    val layout = dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout.current
    // Píldora nórdica interactiva: tocar filtra solo las lecturas pendientes
    val progressRow: @Composable () -> Unit = {
        Surface(
            shape = Fiordo.cornerSmall,
            color = if (onlyUnread) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(Fiordo.cornerSmall)
                .clickable(enabled = totalCount > 0, role = Role.Button) { onlyUnread = !onlyUnread }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Fiordo.gap, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when {
                        onlyUnread -> stringResource(R.string.briefing_filter_unread)
                        totalCount > 0 -> stringResource(R.string.briefing_progress, readCount, totalCount)
                        else -> stringResource(R.string.briefing_title)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (onlyUnread) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.weight(1f).height(2.dp),
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
                // El botón no se cambia por un indicador: era más bajo y las noticias saltaban 24 dp.
                // El progreso se ve en la cabecera (SyncRing).
                IconButton(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    modifier = Modifier.size(Fiordo.minTouch)
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = stringResource(R.string.action_sync_now),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    dev.cpsaul.noticias.ui.components.PullToSync(onSync = onSyncNow, modifier = modifier) {
        NewsList(
            modifier = Modifier.fillMaxSize(),
            columns = if (layout.composedFront) 3 else layout.newsColumns,
            columnGap = if (layout.topTabs) Fiordo.gapLarge else 0.dp,
            contentPadding = PaddingValues(
                start = layout.pageMargin,
                end = layout.pageMargin,
                top = 0.dp,
                bottom = bottomPadding.calculateBottomPadding() + 96.dp
            )
        ) {
            wide(key = "main_header") {
                Column {
                    header()
                    if (layout.topTabs) {
                        Spacer(modifier = Modifier.height(Fiordo.gapLarge))
                    }
                    if (isOffline) dev.cpsaul.noticias.ui.components.OfflineNotice(sideMargin = if (layout.topTabs) 0.dp else Fiordo.gutter)
                }
            }

            // En tablet va al final: arriba manda la noticia principal.
            if (!layout.topTabs) wide { progressRow() }

            if (displayedArticles.isEmpty() && isLoading) {
                wide(key = "portada_skeleton") {
                    dev.cpsaul.noticias.ui.components.PortadaSkeleton()
                }
            } else if (displayedArticles.isEmpty()) {
                if (layout.topTabs) wide(key = "portada_progress") { progressRow() }
                wide {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = when {
                                isSyncing -> stringResource(R.string.sync_in_progress)
                                onlyUnread && articles.isNotEmpty() -> stringResource(R.string.briefing_progress, readCount, totalCount)
                                isOffline -> stringResource(R.string.offline_empty)
                                else -> stringResource(R.string.briefing_empty)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!onlyUnread) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showAddDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.feed_add_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(onClick = onSyncNow, enabled = !isSyncing) {
                                    Text(stringResource(R.string.action_sync_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } else {
                val item: @Composable (ArticleEntity, ArticleItemStyle) -> Unit = { article, style ->
                    Column(
                        modifier = Modifier.padding(horizontal = if (layout.topTabs) 0.dp else Fiordo.gutter),
                        horizontalAlignment = if (style == ArticleItemStyle.FRONT) Alignment.CenterHorizontally else Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ArticleListItem(
                            article = article,
                            sourceName = feedTitlesById[article.feedId] ?: article.author.orEmpty(),
                            style = style,
                            onSelect = { onSelectArticle(article) },
                            onToggleBookmark = { onToggleBookmark(article) },
                            onToggleRead = { onToggleRead(article) },
                            onDelete = { onDeleteArticle(article) },
                            onShare = { onShareArticle(article) },
                            onOpenOriginal = { onOpenUrl(article.url) }
                        )
                        storyByLeadId[article.id]?.let { story ->
                            StorySourcesStrip(
                                story = story,
                                feedTitlesById = feedTitlesById,
                                onClick = { openStoryLeadId = story.lead.id }
                            )
                        }
                    }
                }
                val hero = displayedArticles.first()
                if (layout.composedFront) {
                    wide(key = "hero-${hero.id}") { ComposedFront(displayedArticles.take(FRONT_STORIES), item) }
                    news(displayedArticles.drop(FRONT_STORIES), key = { it.id }) { item(it, ArticleItemStyle.ROW) }
                } else {
                    // Primera noticia como Tarjeta Hero editorial (24 dp)
                    wide(key = "hero-${hero.id}") { item(hero, if (layout.topTabs) ArticleItemStyle.FRONT else ArticleItemStyle.LEAD) }
                    // Resto de lecturas de la edición diaria en tarjetas horizontales con miniatura
                    news(displayedArticles.drop(1), key = { it.id }) {
                        item(it, if (layout.topTabs) ArticleItemStyle.CARD else ArticleItemStyle.ROW)
                    }
                }
                if (layout.topTabs) wide(key = "portada_progress") { progressRow() }
                // Cierre de la edición: la lista termina, sin invitar a seguir haciendo scroll.
                wide(key = "briefing_end") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Fiordo.gutter, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.width(48.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (totalCount > 0 && readCount >= totalCount) R.string.briefing_end_done else R.string.briefing_end
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.briefing_end_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    // Con un artículo abierto desde aquí la hoja se aparta (es una ventana: taparía el lector) y vuelve al salir.
    val onScreen = dev.cpsaul.noticias.ui.components.LocalHomeOnScreen.current
    openStoryLeadId?.takeIf { onScreen }?.let { storyByLeadId[it] }?.let { story ->
        val comparison = remember(story) { compareStory(story) }
        StoryGroupSheet(
            story = story,
            feedTitlesById = feedTitlesById,
            summary = storySummaries[story.lead.id],
            comparison = comparison,
            onRequestSummary = { force -> onSummarizeStory(story, force) },
            onSelectArticle = onSelectArticle,
            onDismiss = { openStoryLeadId = null }
        )
    }

    if (showAddDialog) {
        AddFeedDialog(
            existingFeedUrls = existingFeedUrls,
            isAdding = isAddingFeed,
            onDismiss = { if (!isAddingFeed) showAddDialog = false },
            onConfirm = { title, url, cat ->
                onAddFeed(title, url, cat) { ok -> if (ok) showAddDialog = false }
            }
        )
    }
}

/**
 * Cómo se pinta una noticia en una lista: la principal de Portada, o una fila con o sin entradilla. En
 * tablet (1.41.0), además: tarjeta con la foto encima ([CARD], y [CARD_WIDE] a dos columnas), la principal
 * de Portada con el titular centrado ([FRONT]) y la primera de una categoría, con la foto al lado ([SIDE_LEAD]).
 */
internal enum class ArticleItemStyle { LEAD, ROW, ROW_WITH_EXCERPT, CARD, CARD_WIDE, FRONT, SIDE_LEAD }

/**
 * Una noticia en cualquier lista (Portada, Artículos, Guardados y Buscar): misma tarjeta, mismos
 * gestos (deslizar y mantener pulsado) y misma foto, para que todas las listas se vean igual.
 */
@Composable
internal fun ArticleListItem(
    article: ArticleEntity,
    sourceName: String,
    style: ArticleItemStyle,
    onSelect: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    /** Texto de la acción de quitar: «Borrar» en las listas de noticias, «Quitar de la lista» en una lista. */
    deleteLabel: Int = R.string.action_delete_article,
    /** «Leer luego» en el menú (1.16.0); null si no se ofrece aquí. */
    onToggleReadLater: (() -> Unit)? = null,
    isInReadLater: Boolean = false,
    /** Alto de la foto en las tarjetas de tablet; null, según su ancho. */
    photoHeight: Dp? = null
) {
    SwipeableArticleWrapper(
        article = article,
        cornerRadius = 8.dp,
        onSelect = onSelect,
        onToggleBookmark = onToggleBookmark,
        onToggleRead = onToggleRead,
        onDelete = onDelete,
        onShare = onShare,
        onOpenOriginal = onOpenOriginal,
        deleteLabel = deleteLabel,
        onToggleReadLater = onToggleReadLater,
        isInReadLater = isInReadLater
    ) { cardModifier ->
        when (style) {
            ArticleItemStyle.LEAD -> HeroArticleCard(article = article, sourceName = sourceName, modifier = cardModifier)
            ArticleItemStyle.ROW, ArticleItemStyle.ROW_WITH_EXCERPT -> ScandinavianArticleCard(
                article = article,
                sourceName = sourceName,
                showExcerpt = style == ArticleItemStyle.ROW_WITH_EXCERPT,
                modifier = cardModifier
            )
            else -> TabletArticleCard(article = article, sourceName = sourceName, style = style, photoHeight = photoHeight, modifier = cardModifier)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableArticleWrapper(
    article: ArticleEntity,
    cornerRadius: Dp,
    onSelect: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit = {},
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    deleteLabel: Int = R.string.action_delete_article,
    onToggleReadLater: (() -> Unit)? = null,
    isInReadLater: Boolean = false,
    content: @Composable (Modifier) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }

    Box {
        content(
            Modifier
                // Con ratón, el botón derecho abre el mismo menú que mantener pulsado.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            // En la pasada inicial: si no, el clic llegaba antes a «abrir».
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.forEach { it.consume() }
                                showMenu = true
                            }
                        }
                    }
                }
                .clip(RoundedCornerShape(cornerRadius))
                .combinedClickable(
                    onClickLabel = stringResource(R.string.article_open_label),
                    onLongClickLabel = stringResource(R.string.article_more_options),
                    onClick = onSelect,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showMenu = true
                    }
                )
        )

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (article.isRead) R.string.article_mark_unread else R.string.article_mark_read
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        if (article.isRead) Icons.Default.MarkEmailUnread else Icons.Default.DoneAll,
                        contentDescription = null
                    )
                },
                onClick = {
                    showMenu = false
                    onToggleRead()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (article.isBookmarked) R.string.action_swipe_unsave else R.string.article_bookmark
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        if (article.isBookmarked) Icons.Default.BookmarkBorder else Icons.Default.Bookmark,
                        contentDescription = null
                    )
                },
                onClick = {
                    showMenu = false
                    onToggleBookmark()
                }
            )
            if (onToggleReadLater != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(if (isInReadLater) R.string.reading_list_remove_read_later else R.string.reading_list_read_later),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            if (isInReadLater) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        showMenu = false
                        onToggleReadLater()
                    }
                )
            }
            val listenQueue = dev.cpsaul.noticias.ui.components.LocalListenQueue.current
            if (listenQueue != null && listenQueue.canQueue(article.id)) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(if (listenQueue.isQueued(article.id)) R.string.listen_queue_remove else R.string.listen_queue_add),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        listenQueue.toggle(article.id)
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(deleteLabel), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onDelete()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.article_share), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onShare()
                }
            )
            if (article.url.startsWith("http")) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.article_open_original), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        showMenu = false
                        onOpenOriginal()
                    }
                )
            }
        }
    }
}

@Composable
private fun HeroArticleCard(
    article: ArticleEntity,
    sourceName: String,
    modifier: Modifier = Modifier
) {
    val headline: @Composable (Modifier, Int) -> Unit = { textModifier, leadLines ->
        Column(modifier = textModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = article.title,
                style = FiordoText.leadHeadline,
                fontWeight = if (article.isRead) FontWeight.Normal else FontWeight.SemiBold,
                color = if (article.isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            val lead = remember(article.id, article.summary, article.contentMarkdown.length) {
                article.summary ?: ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown)
            }
            Text(
                text = lead,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = leadLines,
                overflow = TextOverflow.Ellipsis
            )
            ArticleSourceRow(article = article, sourceName = sourceName, kindLabel = pieceKindLabel(article))
        }
    }
    // En columnas, foto y titular a la par: a todo lo ancho la foto quedaba en una franja.
    val sideBySide = dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout.current.newsColumns > 1
    val sidePhoto = dev.cpsaul.noticias.ui.components.rememberFilePhoto(article.imageLocalPath.takeIf { sideBySide }, maxDimensionPx = 960)
    if (sidePhoto.bitmap != null || sidePhoto.isLoading) {
        Row(
            modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = Fiordo.gapLarge),
            horizontalArrangement = Arrangement.spacedBy(Fiordo.gapLarge),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Guarda su sitio mientras se lee del disco: el titular no salta de lado cuando aparece.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(220.dp)
                    .clip(Fiordo.cornerSmall)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                sidePhoto.bitmap?.let {
                    Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                }
            }
            headline(Modifier.weight(1f), 4)
        }
        return
    }

    // Fiordo: sin tarjeta, imagen con esquinas suaves y titular sans en negrita
    Column(modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
        LocalThumbnail(
            imageLocalPath = article.imageLocalPath,
            cornerRadius = 8.dp,
            large = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
        )
        headline(Modifier.padding(top = 12.dp), 2)
    }
}

@Composable
private fun ScandinavianArticleCard(
    article: ArticleEntity,
    sourceName: String,
    showExcerpt: Boolean,
    modifier: Modifier = Modifier
) {
    // §5.B: Interfaz editorial limpia sin semáforos invasivos
    // Fiordo: fila plana separada por una línea fina
    Column(modifier = modifier.fillMaxWidth()) {
        androidx.compose.material3.HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Row(
            modifier = Modifier.padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = article.title,
                    style = FiordoText.storyHeadline,
                    fontWeight = if (article.isRead) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (article.isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (showExcerpt) {
                    // 1.33.0: la entradilla se saca una vez por artículo, no en cada repintado al desplazar.
                    val excerpt = remember(article.id, article.summary, article.contentMarkdown.length) {
                        article.summary ?: ReadabilityMarkdownExtractor.extractLeadParagraph(article.contentMarkdown)
                    }
                    Text(
                        text = excerpt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ArticleSourceRow(article = article, sourceName = sourceName, kindLabel = pieceKindLabel(article))
            }
            LocalThumbnail(
                imageLocalPath = article.imageLocalPath,
                cornerRadius = 8.dp,
                modifier = Modifier.size(72.dp)
            )
        }
    }
}

/** «Opinión» o «Sátira» si la dirección o el titular lo dicen (sin IA); null si es noticia. */
@Composable
internal fun pieceKindLabel(article: ArticleEntity): String? {
    val kind = remember(article.id, article.url, article.title) { dev.cpsaul.noticias.ai.PieceKindDetector.detect(article) }
    return when (kind) {
        dev.cpsaul.noticias.ai.PieceKind.OPINION -> stringResource(R.string.piece_kind_opinion)
        dev.cpsaul.noticias.ai.PieceKind.SATIRE -> stringResource(R.string.piece_kind_satire)
        dev.cpsaul.noticias.ai.PieceKind.NEWS -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    articles: List<ArticleEntity>,
    feedTitlesById: Map<String, String>,
    existingFeedUrls: Set<String>,
    categories: List<String>,
    selectedCategory: String?,
    searchQuery: String,
    isAddingFeed: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSelectArticle: (ArticleEntity) -> Unit,
    onToggleBookmark: (ArticleEntity) -> Unit,
    onToggleRead: (ArticleEntity) -> Unit,
    onShareArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    onSyncNow: () -> Unit,
    onAddFeed: (title: String, url: String, category: String, onDone: (Boolean) -> Unit) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    feedCategoriesById: Map<String, String> = emptyMap(),
    onDeleteArticle: (ArticleEntity) -> Unit = {},
    /** Artículos de opinión: salen solo en la sección «Opinión», al final de la fila (1.15.0). */
    opinionIds: Set<String> = emptySet(),
    /** «Leer luego» desde el menú de cada artículo (1.16.0). */
    readLaterIds: Set<String> = emptySet(),
    onToggleReadLater: ((ArticleEntity) -> Unit)? = null,
    /** Secciones ya calculadas por el ViewModel (1.33.0); null las calcula aquí. */
    articleSections: Map<String?, List<ArticleEntity>>? = null,
    /** Sin conexión (1.34.0): aviso en una línea y lo guardado. */
    isOffline: Boolean = false,
    /** El pager de categorías, si lo comparte con la fila de arriba de la tablet; null crea uno propio. */
    pagerState: androidx.compose.foundation.pager.PagerState? = null
) {
    val layout = dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout.current
    var showAddDialog by remember { mutableStateOf(false) }
    val hasOpinion = opinionIds.isNotEmpty()
    val sections = remember(categories, hasOpinion) { articleSectionKeys(categories, hasOpinion) }
    val initialPage = remember(sections, selectedCategory) {
        sections.indexOf(selectedCategory).coerceAtLeast(0)
    }
    val sectionPagerState = pagerState ?: androidx.compose.foundation.pager.rememberPagerState(
        initialPage = initialPage,
        pageCount = { sections.size }
    )
    val scope = rememberCoroutineScope()

    val currentSections by androidx.compose.runtime.rememberUpdatedState(sections)
    val currentSelectedCategory by androidx.compose.runtime.rememberUpdatedState(selectedCategory)
    val categoryRowState = androidx.compose.foundation.lazy.rememberLazyListState()

    // ViewModel → pager. Al cambiar la lista de secciones (llegan las fuentes, se añade una
    // categoría) la página se recoloca sin animar en la categoría elegida, para que un índice
    // viejo no apunte a otra categoría.
    LaunchedEffect(sections) {
        val idx = sections.indexOf(selectedCategory)
        if (idx < 0) {
            sectionPagerState.scrollToPage(0)
            if (selectedCategory != null) onSelectCategory(null)
        } else if (sectionPagerState.currentPage != idx && !sectionPagerState.isScrollInProgress) {
            sectionPagerState.scrollToPage(idx)
        }
    }
    LaunchedEffect(selectedCategory) {
        val idx = currentSections.indexOf(selectedCategory)
        // Mientras el pager ya va hacia una página (toque o deslizamiento), no se reinicia la animación.
        if (idx < 0 || sectionPagerState.isScrollInProgress) return@LaunchedEffect
        if (sectionPagerState.currentPage != idx) {
            sectionPagerState.animateScrollToPage(idx)
        }
    }
    // Pager → ViewModel, solo cuando el pager se asienta: reaccionar a currentPage elegiría cada
    // sección intermedia y cortaría la animación. Con la clave solo en settledPage, un cambio de
    // secciones no devuelve la elección a «Todas» antes de recolocar la página.
    LaunchedEffect(sectionPagerState.settledPage) {
        val cat = currentSections.getOrNull(sectionPagerState.settledPage)
        if (cat != currentSelectedCategory) {
            onSelectCategory(cat)
        }
    }
    // La fila de categorías sigue a la página: la elegida queda siempre a la vista (centrada si
    // cabe). Antes la fila no se movía y la categoría elegida podía quedar fuera de la pantalla.
    LaunchedEffect(sectionPagerState, categoryRowState) {
        var first = true
        androidx.compose.runtime.snapshotFlow { sectionPagerState.targetPage }
            .collect { page ->
                categoryRowState.centerOnItem(page, animate = !first)
                first = false
            }
    }

    dev.cpsaul.noticias.ui.components.PullToSync(onSync = onSyncNow, modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            header()
            if (isOffline) dev.cpsaul.noticias.ui.components.OfflineNotice(sideMargin = if (layout.topTabs) layout.pageMargin else Fiordo.gutter)

            if (sections.size > 1 && !layout.topTabs) {
                RowGestureLock { rowModifier ->
                    LazyRow(
                        state = categoryRowState,
                        contentPadding = PaddingValues(horizontal = Fiordo.gutter),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = rowModifier.fillMaxWidth().padding(bottom = 6.dp)
                    ) {
                        items(sections.size) { idx ->
                            val cat = sections[idx]
                            val isSelected = sectionPagerState.targetPage == idx
                            val label = articleSectionLabel(cat)
                            Column(
                                modifier = Modifier
                                    .selectable(
                                        selected = isSelected,
                                        role = androidx.compose.ui.semantics.Role.Tab,
                                        onClick = {
                                            scope.launch { sectionPagerState.animateScrollToPage(idx) }
                                        }
                                    )
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(2.dp)
                                        .background(
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }
                }
            }

            PagerGestureSlop(sectionPagerState) { userScrollEnabled ->
                androidx.compose.foundation.pager.HorizontalPager(
                    state = sectionPagerState,
                    userScrollEnabled = userScrollEnabled,
                    flingBehavior = quickPagerFling(sectionPagerState),
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    PageContentSlop {
                        val pageCategory = sections.getOrNull(page)
                        // «Todas»: una noticia que traen dos fuentes sale una vez. Cada categoría,
                        // solo con los artículos de sus fuentes (estanca). La opinión, aparte (1.15.0).
                        // 1.33.0: las secciones llegan hechas; sin ellas (pruebas) se calculan aquí una vez.
                        val computedSections = if (articleSections == null) {
                            remember(articles, feedCategoriesById, opinionIds) {
                                buildArticleSections(articles, feedCategoriesById, opinionIds)
                            }
                        } else {
                            null
                        }
                        val pageArticles = (articleSections ?: computedSections).orEmpty()[pageCategory].orEmpty()

                        NewsList(
                            modifier = Modifier.fillMaxSize(),
                            columnGap = if (layout.topTabs) Fiordo.gapLarge else 0.dp,
                            contentPadding = PaddingValues(
                                start = layout.pageMargin,
                                end = layout.pageMargin,
                                top = if (layout.topTabs) Fiordo.gapLarge else 6.dp,
                                bottom = bottomPadding.calculateBottomPadding() + 96.dp
                            )
                        ) {
                            if (pageArticles.isEmpty()) {
                                wide {
                                    Text(
                                        text = if (searchQuery.isNotBlank() || pageCategory != null) {
                                            stringResource(R.string.feed_search_empty)
                                        } else {
                                            stringResource(R.string.briefing_empty)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = Fiordo.gutter, vertical = 24.dp)
                                    )
                                }
                            } else {
                                val item: @Composable (ArticleEntity, ArticleItemStyle, Dp?) -> Unit = { article, style, photoHeight ->
                                    ArticleListItem(
                                        article = article,
                                        sourceName = feedTitlesById[article.feedId] ?: article.author.orEmpty(),
                                        style = style,
                                        onSelect = { onSelectArticle(article) },
                                        onToggleBookmark = { onToggleBookmark(article) },
                                        onToggleRead = { onToggleRead(article) },
                                        onDelete = { onDeleteArticle(article) },
                                        onShare = { onShareArticle(article) },
                                        onOpenOriginal = { onOpenUrl(article.url) },
                                        onToggleReadLater = onToggleReadLater?.let { toggle -> { toggle(article) } },
                                        isInReadLater = article.id in readLaterIds,
                                        photoHeight = photoHeight
                                    )
                                }
                                if (layout.topTabs) {
                                    tabletSection(pageArticles, isAll = pageCategory == null, columns = layout.newsColumns, item = item)
                                } else {
                                    news(pageArticles, key = { it.id }) { article ->
                                        Box(modifier = Modifier.padding(horizontal = Fiordo.gutter)) {
                                            item(article, ArticleItemStyle.ROW_WITH_EXCERPT, null)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddFeedDialog(
            existingFeedUrls = existingFeedUrls,
            isAdding = isAddingFeed,
            onDismiss = { if (!isAddingFeed) showAddDialog = false },
            onConfirm = { title, url, cat ->
                onAddFeed(title, url, cat) { ok -> if (ok) showAddDialog = false }
            }
        )
    }
}

@Composable
fun SavedScreen(
    articles: List<ArticleEntity>,
    feedTitlesById: Map<String, String>,
    onSelectArticle: (ArticleEntity) -> Unit,
    onToggleBookmark: (ArticleEntity) -> Unit,
    onToggleRead: (ArticleEntity) -> Unit,
    onShareArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    onDeleteArticle: (ArticleEntity) -> Unit = {},
    /** Para una lista de lectura (1.16.0): su texto vacío y «Quitar de la lista» en vez de «Borrar». */
    emptyText: Int = R.string.saved_empty,
    deleteLabel: Int = R.string.action_delete_article
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = 0.dp,
            bottom = bottomPadding.calculateBottomPadding() + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        item(key = "main_header") {
            header()
        }

        if (articles.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.BookmarkBorder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = stringResource(emptyText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            items(articles, key = { it.id }) { article ->
                Box(modifier = Modifier.padding(horizontal = Fiordo.gutter)) {
                    ArticleListItem(
                        article = article,
                        sourceName = feedTitlesById[article.feedId] ?: article.author.orEmpty(),
                        style = ArticleItemStyle.ROW_WITH_EXCERPT,
                        onSelect = { onSelectArticle(article) },
                        onToggleBookmark = { onToggleBookmark(article) },
                        onToggleRead = { onToggleRead(article) },
                        onDelete = { onDeleteArticle(article) },
                        onShare = { onShareArticle(article) },
                        onOpenOriginal = { onOpenUrl(article.url) },
                        deleteLabel = deleteLabel
                    )
                }
            }
        }
    }
}

/**
 * Fiordo: pestaña Buscar de la píldora de navegación (sustituye a Guardados, que pasa al Perfil).
 */
@Composable
fun SearchScreen(
    query: String,
    results: List<ArticleEntity>,
    feedTitlesById: Map<String, String>,
    isActive: Boolean,
    onQueryChange: (String) -> Unit,
    onSelectArticle: (ArticleEntity) -> Unit,
    onToggleBookmark: (ArticleEntity) -> Unit,
    onToggleRead: (ArticleEntity) -> Unit,
    onShareArticle: (ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    onDeleteArticle: (ArticleEntity) -> Unit = {},
    recentSearches: List<String> = emptyList(),
    onCommitSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {}
) {
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(isActive) {
        if (isActive && query.isBlank()) {
            kotlinx.coroutines.delay(150)
            runCatching { focusRequester.requestFocus() }
        } else if (!isActive) {
            focusManager.clearFocus()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        header()
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.feed_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.feed_search_clear)
                        )
                    }
                }
            },
            singleLine = true,
            shape = Fiordo.cornerSmall,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSearch = {
                    onCommitSearch(query)
                    focusManager.clearFocus()
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Fiordo.gutter, vertical = 8.dp)
                .focusRequester(focusRequester)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = bottomPadding.calculateBottomPadding() + 96.dp
            )
        ) {
            when {
                query.isBlank() && recentSearches.isNotEmpty() -> {
                    item(key = "recent_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.search_recent_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { heading() }
                            )
                            androidx.compose.material3.TextButton(onClick = onClearRecentSearches) {
                                Text(stringResource(R.string.search_recent_clear), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    items(recentSearches, key = { "recent_$it" }) { term ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClickLabel = stringResource(R.string.search_recent_use)) { onQueryChange(term) }
                                .padding(horizontal = Fiordo.gutter),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = term,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                query.isBlank() -> item {
                    Text(
                        text = stringResource(R.string.search_idle_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Fiordo.gutter, vertical = 16.dp)
                    )
                }
                results.isEmpty() -> item {
                    Text(
                        text = stringResource(R.string.feed_search_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Fiordo.gutter, vertical = 16.dp)
                    )
                }
                else -> items(results, key = { it.id }) { article ->
                    Box(modifier = Modifier.padding(horizontal = Fiordo.gutter)) {
                        ArticleListItem(
                            article = article,
                            sourceName = feedTitlesById[article.feedId] ?: article.author.orEmpty(),
                            style = ArticleItemStyle.ROW_WITH_EXCERPT,
                            onSelect = { onSelectArticle(article) },
                            onToggleBookmark = { onToggleBookmark(article) },
                            onToggleRead = { onToggleRead(article) },
                            onDelete = { onDeleteArticle(article) },
                            onShare = { onShareArticle(article) },
                            onOpenOriginal = { onOpenUrl(article.url) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class
)
@Composable
fun ArticleDetailScreen(
    article: ArticleEntity,
    sourceName: String,
    /** Tamaño del texto al leer (Ajustes › Apariencia); multiplica la escala del sistema. */
    textScale: Float = 1f,
    timelineArticles: List<ArticleEntity>,
    /** El mismo suceso en otros medios estos días (1.15.0), con el abierto primero. */
    coverageArticles: List<ArticleEntity> = emptyList(),
    /** Nombre de cada fuente, para la cronología y la cobertura. */
    feedTitlesById: Map<String, String> = emptyMap(),
    aiState: ArticleAiState,
    factCheckState: ArticleFactCheckState,
    /** La hoja de verificadores pedida desde el botón de IA fijo ya se abrió. */
    onFactCheckSheetShown: () -> Unit = {},
    /** La hoja «Cómo está hecho» pedida desde el botón de IA fijo ya se abrió. */
    onTextReportShown: () -> Unit = {},
    /** «Comprobar la página original» (1.22.0): pide la página del medio ahora. */
    onCheckOriginalPage: () -> Unit = {},
    cloudAllowed: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    /** En el panel de una tablet hay barra (Aa, Guardar, Más) pero no «Volver»: la lista está al lado. */
    showTopBar: Boolean = showBackButton,
    onToggleBookmark: () -> Unit,
    onSummarize: () -> Unit,
    onQuickAction: (ActionKind) -> Unit,
    onAnalyzeContrast: () -> Unit,
    onStopAi: (String) -> Unit,
    onVerifyClaims: (String) -> Unit,
    /** «Recontrastar con verificadores»: consulta ahora a los verificadores (Más opciones). */
    onRecheckFactCheckers: (String) -> Unit = {},
    /** «Ya la conozco» desde la ficha de palabra. */
    onMarkWordKnown: ((String) -> Unit)? = null,
    onOpenUrl: (String) -> Unit,
    onShareArticle: (ArticleEntity) -> Unit,
    onSelectRelatedArticle: (ArticleEntity) -> Unit,
    modifier: Modifier = Modifier,
    learningPrefs: dev.cpsaul.noticias.data.local.LearningPreferences = dev.cpsaul.noticias.data.local.LearningPreferences(),
    learningState: dev.cpsaul.noticias.ui.viewmodel.ArticleLearningState = dev.cpsaul.noticias.ui.viewmodel.ArticleLearningState(),
    playbackState: dev.cpsaul.noticias.learning.audio.PlaybackUiState = dev.cpsaul.noticias.learning.audio.PlaybackUiState(),
    onSelectVersion: (dev.cpsaul.noticias.learning.model.ArticleVersionType, dev.cpsaul.noticias.learning.model.CefrLevel?) -> Unit = { _, _ -> },
    onTapWord: (word: String, spanStart: Int, spanEnd: Int, sentence: String) -> Unit = { _, _, _, _ -> },
    onLongPressSentence: (sentence: String, surrounding: String) -> Unit = { _, _ -> },
    onDismissLookup: () -> Unit = {},
    onToggleSaveWord: (String, Boolean) -> Unit = { _, _ -> },
    onSpeakWord: (String, String) -> Unit = { _, _ -> },
    onPlayAudio: () -> Unit = {},
    /** «Escuchar»: el artículo completo en su idioma, como un pódcast (sin la hoja de Aprender). */
    onListenArticle: () -> Unit = {},
    onPauseAudio: () -> Unit = {},
    /** Reanudar desde la píldora, donde se quedó. */
    onResumeAudio: () -> Unit = onPlayAudio,
    /** «Buscar en el artículo» abierto o cerrado: la barra de lo que suena se aparta (2.1.0). */
    onFindVisibilityChanged: (Boolean) -> Unit = {},
    onNextSentence: () -> Unit = {},
    onPrevSentence: () -> Unit = {},
    onStopAudio: () -> Unit = {},
    onSetAudioSpeed: (Float) -> Unit = {},
    onSelectBimodal: (dev.cpsaul.noticias.learning.model.BimodalMode) -> Unit = {},
    onGenerateComprehension: () -> Unit = {},
    /** «Repasa las palabras que buscaste» al terminar el artículo. */
    onReviewArticleWords: () -> Unit = {},
    onAddArticleWords: () -> Unit = {},
    onEstimateCoverage: () -> Unit = {},
    showFloatingAiButton: Boolean = true,
    onShowOriginal: () -> Unit = {},
    onShowTranslation: () -> Unit = {},
    /** Quién traduce si se toca «Traducir» (1.38.0): con Google, el botón lo dice. */
    translator: dev.cpsaul.noticias.ai.ArticleTranslator = dev.cpsaul.noticias.ai.ArticleTranslator.DEEPL,
    /** DeepL puede traducir ahora: una traducción de Google ofrece repetirla con DeepL. */
    deepLAvailable: Boolean = false,
    /** El botón junto al aviso de la traducción: «Traducir con Google» o «Descargar». */
    onTranslationOffer: () -> Unit = {},
    onTranslateWithDeepL: () -> Unit = {},
    onLearningSheetShown: () -> Unit = {},
    /** Palabras que aún no dominas (minúscula): se marcan en el texto al leer en modo aprender. */
    learningMarkedWords: Set<String> = emptySet(),
    /** Vocabulario nuevo (guardado y aún sin repasar): otro color de subrayado. */
    learningNewWords: Set<String> = emptySet(),
    /** «Buscar en esta frase» de la ficha que salió del glosario personal. */
    onLookupWithAi: () -> Unit = {},
    onSelectKaraoke: (dev.cpsaul.noticias.learning.engine.KaraokeMode) -> Unit = {},
    /** Karaoke «Bucle»: suena en bucle la frase tocada. */
    onPlaySentence: (String) -> Unit = {},
    /** «Preguntar» (1.12.0): manda una pregunta abierta sobre la noticia. */
    onAskQuestion: (String) -> Unit = {},
    /** El lector abrió o cerró «Preguntar» como pidió el botón de IA fijo. */
    onAskPanelRequestHandled: () -> Unit = {},
    /** «Buscar también fuera» en «Preguntar» (2.3.0). */
    askOutside: Boolean = false,
    onSetAskOutside: (Boolean) -> Unit = {},
    /** «Preguntar» se abrió o cerró: el botón de IA fijo oculta «Escuchar» mientras está abierto. */
    onAskPanelVisibilityChanged: (Boolean) -> Unit = {},
    /** «Aa» (1.21.0): tamaño del texto y tema desde el propio lector; null oculta el botón. */
    onSetTextScale: ((Float) -> Unit)? = null,
    themeMode: dev.cpsaul.noticias.data.local.ThemeMode = dev.cpsaul.noticias.data.local.ThemeMode.SYSTEM,
    onSetThemeMode: ((dev.cpsaul.noticias.data.local.ThemeMode) -> Unit)? = null,
    /** Listas de lectura (1.16.0) y en cuáles está este artículo. */
    readingLists: List<dev.cpsaul.noticias.data.local.ReadingListEntity> = emptyList(),
    listsWithArticle: Set<String> = emptySet(),
    onToggleInReadingList: (listId: String) -> Unit = {},
    onCreateReadingList: (name: String) -> Unit = {},
    /**
     * false mientras la página aún está entrando o es la vecina de la que lees (1.37.0): se ve igual,
     * pero no pide verificaciones, resúmenes ni cálculos hasta que de verdad es la que lees.
     */
    isActive: Boolean = true
) {
    var showAiMenu by remember(article.id) { mutableStateOf(false) }
    var showListPicker by remember(article.id) { mutableStateOf(false) }
    if (showListPicker) {
        dev.cpsaul.noticias.ui.components.ReadingListPickerSheet(
            lists = readingLists,
            selected = listsWithArticle,
            onToggle = onToggleInReadingList,
            onCreate = onCreateReadingList,
            onDismiss = { showListPicker = false }
        )
    }
    // «Preguntar» (1.12.4): cuadro flotante a la izquierda del botón de IA.
    var showAskPanel by remember(article.id) { mutableStateOf(false) }
    // El botón de IA fijo (fuera del lector) abre o cierra «Preguntar» a través del estado.
    LaunchedEffect(showAskPanel, isActive) { if (isActive) onAskPanelVisibilityChanged(showAskPanel) }
    LaunchedEffect(aiState.askPanelRequest) {
        aiState.askPanelRequest?.let { open ->
            showAskPanel = open
            onAskPanelRequestHandled()
        }
    }
    // En modo aprender se calcula al abrir qué parte del texto ya conoces
    // Se recalcula cuando cambian tus palabras (guardar, repasar o «Ya la conozco»)
    LaunchedEffect(article.id, learningPrefs.enabled, learningMarkedWords, isActive) {
        if (learningPrefs.enabled && isActive) onEstimateCoverage()
    }
    var showFactCheckSheet by remember(article.id) { mutableStateOf(false) }
    var showOutletSheet by remember(article.id) { mutableStateOf(false) }
    // «Cómo está hecho este texto» (1.22.0): sin IA; el botón de IA fijo lo pide a través del estado.
    var showTextReportSheet by remember(article.id) { mutableStateOf(false) }
    LaunchedEffect(factCheckState.textReportRequested) {
        if (factCheckState.textReportRequested) {
            showTextReportSheet = true
            onTextReportShown()
        }
    }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // Ficha de medios (1.8.0): datos escritos a mano, con fuente y año; la IA no los toca.
    val outletProfiles by androidx.compose.runtime.produceState(OutletProfilesCache.loaded.orEmpty()) {
        value = OutletProfilesCache.load(appContext)
    }
    // El botón de IA fijo (fuera del lector) pide abrir los verificadores a través del estado.
    LaunchedEffect(factCheckState.sheetRequested) {
        if (factCheckState.sheetRequested) {
            showFactCheckSheet = true
            onFactCheckSheetShown()
        }
    }
    var showLearningSheet by remember(article.id) { mutableStateOf(false) }
    // El modo de escucha que elegiste la última vez (Normal, Repite o Huecos)
    val savedKaraoke = runCatching { dev.cpsaul.noticias.learning.engine.KaraokeMode.valueOf(learningPrefs.karaokeMode) }
        .getOrDefault(dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF)
    // El botón de IA fijo (fuera del lector) pide abrir «Aprender» a través del estado.
    LaunchedEffect(learningState.optionsSheetRequested) {
        if (learningState.optionsSheetRequested) {
            showLearningSheet = true
            onLearningSheetShown()
        }
    }
    var tappedWordPreview by remember(article.id) { mutableStateOf("") }

    // Karaoke del modo aprender. «Huecos»: frases ya respondidas o ya pasadas, y opciones falladas de la actual.
    val karaokeMode = if (learningPrefs.enabled && playbackState.articleId == article.id) {
        playbackState.karaokeMode
    } else {
        dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF
    }
    val clozeActive = karaokeMode == dev.cpsaul.noticias.learning.engine.KaraokeMode.CLOZE
    // Bucle elegido aunque el artículo aún no suene: tocar una frase la carga y la repite
    // (antes abría la ficha de palabra hasta pulsar Escuchar).
    val loopSelected = learningPrefs.enabled &&
        playbackState.karaokeMode == dev.cpsaul.noticias.learning.engine.KaraokeMode.LOOP
    val learningLocale = remember(learningPrefs.targetLanguage) {
        dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(learningPrefs.targetLanguage)
    }
    var clozeRevealed by remember(article.id) { mutableStateOf(emptySet<String>()) }
    var clozeWrong by remember(article.id) { mutableStateOf(emptySet<String>()) }
    var clozePrevSentence by remember(article.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(playbackState.currentSentenceId, clozeActive) {
        // La frase que acaba de pasar se enseña entera: lo que no diste a tiempo no cuenta como fallo.
        if (clozeActive) clozePrevSentence?.let { clozeRevealed = clozeRevealed + it }
        clozePrevSentence = dev.cpsaul.noticias.learning.engine.KaraokeCloze.key(playbackState.activeL2Text)
            .takeIf { it.isNotEmpty() }
        clozeWrong = emptySet()
    }
    var tappedSentenceContext by remember(article.id) { mutableStateOf("") }
    var isZenMode by remember(article.id) { mutableStateOf(false) }
    // «Buscar en el artículo» (1.21.0): mientras está abierto se ve solo el titular y el texto, con lo buscado resaltado.
    var findOpen by remember(article.id) { mutableStateOf(false) }
    var findQuery by remember(article.id) { mutableStateOf("") }
    var findIndex by remember(article.id) { mutableStateOf(0) }
    var showDisplaySheet by remember(article.id) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = findOpen && isActive) { findOpen = false }
    val currentOnFindVisibilityChanged by androidx.compose.runtime.rememberUpdatedState(onFindVisibilityChanged)
    LaunchedEffect(findOpen, isActive) { if (isActive) currentOnFindVisibilityChanged(findOpen) }
    // La página sigue montada al pasar a la de al lado (1.37.0): al dejarla se cierra lo que tenía abierto.
    var wasActive by remember(article.id) { mutableStateOf(false) }
    LaunchedEffect(isActive) {
        if (isActive) {
            wasActive = true
        } else if (wasActive) {
            findOpen = false
            showAskPanel = false
            showAiMenu = false
        }
    }
    // Píldora del reproductor (1.14.0): mientras suena este artículo ocupa el sitio del botón de
    // auriculares, a la izquierda del de IA. En pausa sigue visible para poder reanudar; con
    // «Preguntar» abierto se aparta (el audio sigue) para no quedar debajo del cuadro.
    val playerShown = playbackState.articleId == article.id && playbackState.totalItems > 0 &&
        !isZenMode && !showAskPanel
    val localeLang = LocalConfiguration.current.locales[0].language.ifBlank { "es" }
    val cancelledText = stringResource(R.string.ai_operation_cancelled)
    val readingMins = remember(article.id, article.contentMarkdown.length) {
        estimateReadingMinutes(article.contentMarkdown)
    }

    // El resumen guardado solo vale en el idioma del móvil; si cambió, se pide otra vez.
    val storedSummary = article.summary?.takeIf { dev.cpsaul.noticias.ai.StoredSummary.isCurrent(article, localeLang) }
    val hasAiSummary = !aiState.summaryText.isNullOrBlank() || storedSummary != null
    val persistedOrigin = remember(article.summaryOrigin) {
        dev.cpsaul.noticias.ai.StoredSummary.originTarget(article.summaryOrigin)
    }
    val originLabel = aiOriginLabel(aiState.summaryOrigin ?: persistedOrigin)
        ?: stringResource(R.string.summary_lead_fallback)

    LaunchedEffect(article.id, isActive) {
        if (isActive && !factCheckState.checkedOnce && !factCheckState.isChecking) {
            onVerifyClaims(localeLang)
        }
    }

    LaunchedEffect(article.id, localeLang, isActive) {
        if (isActive && aiState.summaryText == null && !aiState.isLoading &&
            dev.cpsaul.noticias.ai.StoredSummary.isStale(article, localeLang)
        ) {
            onSummarize()
        }
    }

    val scrollBehavior = androidx.compose.material3.TopAppBarDefaults.enterAlwaysScrollBehavior()

    // Lo que se busca es el texto que estás leyendo: la traducción si está abierta, la versión de
    // «Aprender» si hay una activa o, si no, el artículo.
    val readerBody = remember(article.id, article.contentMarkdown, article.title) { ReaderBodies.of(article) }
    val findMarkdown = when {
        !findOpen -> ""
        !aiState.translatedBody.isNullOrBlank() && aiState.showTranslation -> aiState.translatedBody
        learningPrefs.enabled && learningState.variant != null &&
            learningState.activeVersion != dev.cpsaul.noticias.learning.model.ArticleVersionType.ORIGINAL ->
            learningState.variant?.paragraphs.orEmpty().joinToString("\n\n") { it.text }
        else -> readerBody.markdown
    }
    val findBlocks = remember(findMarkdown) { dev.cpsaul.noticias.ai.ArticleNotesBuilder.blocks(findMarkdown) }
    val findHits = remember(findBlocks, findQuery) {
        dev.cpsaul.noticias.domain.engine.ReaderFind.hits(findBlocks, findQuery)
    }
    val findHitsCount = findHits.size
    val activeFindHit = findHits.getOrNull(findIndex.coerceAtMost(findHits.lastIndex))

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (findOpen) {
                ReaderFindBar(
                    query = findQuery,
                    onQueryChange = {
                        findQuery = it
                        findIndex = 0
                    },
                    total = findHitsCount,
                    current = findIndex,
                    onStep = { step -> findIndex = dev.cpsaul.noticias.domain.engine.ReaderFind.step(findIndex, findHitsCount, step) },
                    onClose = { findOpen = false }
                )
            } else {
                AnimatedVisibility(visible = showTopBar && !isZenMode, enter = fadeIn(), exit = fadeOut()) {
                    ReaderTopBar(
                        onBack = onBack.takeIf { showBackButton },
                        scrollBehavior = scrollBehavior,
                        actions = { compact ->
                            ReaderTopActions(
                                compact = compact,
                                isBookmarked = article.isBookmarked,
                                canOpenOriginal = article.url.startsWith("http"),
                                inReadingList = listsWithArticle.isNotEmpty(),
                                onOpenReadingLists = { showListPicker = true },
                                onToggleBookmark = onToggleBookmark,
                                onShare = { onShareArticle(article) },
                                onOpenOriginal = { onOpenUrl(article.url) },
                                onFind = {
                                    showAiMenu = false
                                    showAskPanel = false
                                    findOpen = true
                                },
                                articleId = article.id,
                                onDisplay = if (onSetTextScale != null || onSetThemeMode != null) {
                                    { showDisplaySheet = true }
                                } else null
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // Los márgenes del sistema ya están en innerPadding: así «Escuchar» no suma otra vez la
                // barra de navegación y queda a la altura del botón de IA (1.12.1).
                .consumeWindowInsets(innerPadding)
                .pointerInput(article.id) {
                    detectTapGestures(onDoubleTap = { isZenMode = !isZenMode })
                },
            contentAlignment = Alignment.TopCenter
        ) {
            // Lectura en voz alta: la lista sigue a la frase que suena (ver followReadAlong).
            // Al volver a un artículo a medio leer se sigue donde lo dejaste (mientras la app siga abierta).
            val articleListState = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = ReaderPositions.get(article.id)?.first ?: 0,
                initialFirstVisibleItemScrollOffset = ReaderPositions.get(article.id)?.second ?: 0
            )
            var positionRestored by remember(article.id) { mutableStateOf(false) }
            // Si el artículo llega recortado de la lista, el párrafo donde lo dejaste puede no estar todavía:
            // se va a él en cuanto llega el texto entero.
            val savedPosition = remember(article.id) { ReaderPositions.get(article.id) }
            val openedPartial = remember(article.id) { dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(article) }
            LaunchedEffect(article.id, article.contentMarkdown.length) {
                if (savedPosition != null && openedPartial && !positionRestored &&
                    !dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(article)
                ) {
                    positionRestored = true
                    articleListState.scrollToItem(savedPosition.first, savedPosition.second)
                }
            }
            androidx.compose.runtime.DisposableEffect(article.id) {
                onDispose {
                    ReaderPositions.save(
                        articleId = article.id,
                        index = articleListState.firstVisibleItemIndex,
                        offset = articleListState.firstVisibleItemScrollOffset,
                        finished = !articleListState.canScrollForward
                    )
                }
            }
            var readAlongTop by remember(article.id) { mutableStateOf<Pair<String, Int>?>(null) }
            val readAlongParagraph = dev.cpsaul.noticias.learning.engine.ReadAlong
                .paragraphIndexOf(playbackState.currentSentenceId)
            val followsReadAlong = playbackState.isPlaying && playbackState.articleId == article.id &&
                playbackState.totalItems > 0
            LaunchedEffect(followsReadAlong, playbackState.currentSentenceId, readAlongTop) {
                if (!followsReadAlong || readAlongParagraph == null) return@LaunchedEffect
                val top = readAlongTop?.takeIf { it.first == playbackState.currentSentenceId }?.second
                followReadAlong(articleListState, readAlongParagraph, top)
            }
            // Teclado: buscar en el artículo y pasar de pantalla en pantalla, dejando un par de líneas ya leídas.
            dev.cpsaul.noticias.ui.components.AppShortcutEffect(enabled = isActive) { shortcut ->
                val screen = articleListState.layoutInfo.viewportSize.height * 0.85f
                when (shortcut) {
                    dev.cpsaul.noticias.ui.components.AppShortcut.FIND -> {
                        showAiMenu = false
                        showAskPanel = false
                        findOpen = true
                    }
                    dev.cpsaul.noticias.ui.components.AppShortcut.PAGE_DOWN -> articleListState.animateScrollBy(screen)
                    dev.cpsaul.noticias.ui.components.AppShortcut.PAGE_UP -> articleListState.animateScrollBy(-screen)
                    else -> Unit
                }
            }
            // Progreso de lectura: una línea fina arriba, como en los lectores de «leer después».
            val readProgress by remember(articleListState) {
                derivedStateOf { readingProgressOf(articleListState) }
            }
            // Notas bajo el párrafo (1.8.0): las de verificadores salen solas, sin IA; las demás, con
            // «Puntos discutibles». Solo en el texto original, que es donde están las frases.
            val articleNotes by androidx.compose.runtime.produceState(
                emptyList<dev.cpsaul.noticias.ai.ArticleNote>(), readerBody, aiState.debatablePoints, factCheckState.matches
            ) {
                // Casar cada nota con su frase recorre todo el texto: fuera del hilo de la interfaz.
                value = articleNotesOf(readerBody, aiState.debatablePoints?.points.orEmpty(), factCheckState.matches)
            }
            val notesByBlock = remember(articleNotes) { articleNotes.groupBy { it.blockIndex } }
            // «Buscar en el artículo»: al cambiar de coincidencia, se lleva a la vista una sola vez
            // (si luego mueves el texto con el dedo, no te devuelve a ella).
            var listBounds by remember { mutableStateOf(0f to 0f) }
            var pendingFindScroll by remember(article.id) { mutableStateOf(false) }
            val readerScope = rememberCoroutineScope()
            val findScrollMarginPx = with(LocalDensity.current) { 96.dp.toPx() }
            LaunchedEffect(findOpen, activeFindHit) {
                if (!findOpen || activeFindHit == null) return@LaunchedEffect
                pendingFindScroll = true
                if (articleListState.layoutInfo.visibleItemsInfo.none { it.key == markdownBlockKey(activeFindHit.block) }) {
                    // Buscando solo hay titular, foto (si tiene) y párrafos.
                    val firstBlock = if (article.imageLocalPath.isNullOrBlank()) 1 else 2
                    articleListState.scrollToItem(firstBlock + activeFindHit.block)
                }
            }
            // La lista se vuelve a describir con cada palabra que suena: partir el texto va fuera.
            val shownTranslation = aiState.translatedBody?.takeIf { aiState.showTranslation && it.isNotBlank() }
            val translatedBlocks = remember(shownTranslation) {
                dev.cpsaul.noticias.ai.ArticleNotesBuilder.blocks(shownTranslation.orEmpty())
            }
            val audioLoadedHere = playbackState.articleId == article.id && playbackState.totalItems > 0
            val readAlongText = if (audioLoadedHere) shownTranslation ?: readerBody.markdown else ""
            val readAlongParagraphs = remember(readAlongText) { readAlongParagraphsOf(readAlongText) }
            val windowSize = LocalConfiguration.current
            val readerWidth = dev.cpsaul.noticias.ui.components.readerMaxWidth(windowSize.screenWidthDp, windowSize.screenHeightDp)
            val readerMargins = remember(readerWidth) {
                dev.cpsaul.noticias.ui.components.CenteredMargins(maxWidth = readerWidth, minMargin = Fiordo.gutter)
            }
            val baseDensity = LocalDensity.current
            val readerDensity = remember(baseDensity, textScale) {
                androidx.compose.ui.unit.Density(baseDensity.density, baseDensity.fontScale * textScale)
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides readerDensity) {
            LazyColumn(
                state = articleListState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(readerMargins.measured)
                    .onGloballyPositioned { coords ->
                        val top = coords.positionInRoot().y
                        listBounds = top to top + coords.size.height
                    },
                // Abajo: botón de IA (60 dp + 14 dp de margen), un hueco de 34 dp y la barra de gestos del
                // sistema, que el botón ya respeta; así la última tarjeta nunca queda debajo del botón.
                contentPadding = readerMargins.padding(
                    top = 6.dp,
                    bottom = 108.dp + dev.cpsaul.noticias.ui.components.LocalNowPlayingInset.current + androidx.compose.foundation.layout.WindowInsets.navigationBars
                        .asPaddingValues().calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Titular editorial serif (§6.3)
                item {
                    ReaderSourceHeader(
                        article = article,
                        sourceName = sourceName,
                        readingMinutes = readingMins,
                        kindLabel = pieceKindLabel(article),
                        onOpenOutlet = { showOutletSheet = true }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = aiState.translatedTitle?.takeIf { aiState.showTranslation && it.isNotBlank() } ?: article.title,
                        style = FiordoText.articleTitle,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                }

                if (findOpen) {
                    // Buscando: solo el texto, sin tarjetas ni karaoke, con cada coincidencia resaltada.
                    markdownBodyItems(
                        blocks = findBlocks,
                        imageLocalPath = article.imageLocalPath,
                        findQuery = findQuery,
                        activeFindHit = activeFindHit,
                        onActiveFindTop = { y ->
                            if (pendingFindScroll) {
                                pendingFindScroll = false
                                val (top, bottom) = listBounds
                                val margin = findScrollMarginPx
                                // Solo se mueve si la coincidencia no se ve bien (arriba o tapada abajo).
                                if (y < top + margin || y > bottom - 2 * margin) {
                                    readerScope.launch { articleListState.animateScrollBy(y - top - margin) }
                                }
                            }
                        }
                    )
                } else {
                // Resumen IA solo si el usuario ya lo ha generado (sin duplicar el primer párrafo por defecto)
                if (hasAiSummary) {
                    item {
                        AiResultCard(
                            title = stringResource(R.string.summary_title),
                            text = aiState.summaryText ?: storedSummary.orEmpty(),
                            originLabel = originLabel,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (!aiState.quickActionText.isNullOrBlank()) {
                    item {
                        AiResultCard(
                            title = stringResource(R.string.ai_sheet_title),
                            text = aiState.quickActionText,
                            icon = Icons.Default.AutoAwesome,
                            originLabel = aiOriginLabel(aiState.quickActionOrigin) ?: originLabel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                aiState.contrast?.let { contrast ->
                    item {
                        dev.cpsaul.noticias.ui.components.SourceContrastCard(
                            contrast = contrast,
                            currentArticleId = article.id,
                            onOpenArticle = onSelectRelatedArticle,
                            onOpenUrl = onOpenUrl
                        )
                    }
                }

                if (!aiState.statusMessage.isNullOrBlank()) {
                    item { ReaderNote(text = aiState.statusMessage) }
                }
                val translationAction: Pair<Int, () -> Unit>? = when {
                    aiState.isLoading -> null
                    aiState.translationOffer is dev.cpsaul.noticias.ai.TranslationOffer.UseGoogle ->
                        R.string.translate_with_google to onTranslationOffer
                    aiState.translationOffer is dev.cpsaul.noticias.ai.TranslationOffer.Download ->
                        R.string.google_download_languages to onTranslationOffer
                    aiState.showTranslation && deepLAvailable && aiState.translationOrigin == ExecutionTarget.GOOGLE_ON_DEVICE ->
                        R.string.translate_with_deepl to onTranslateWithDeepL
                    else -> null
                }
                if (translationAction != null) {
                    item(key = "translation_action") {
                        FilledTonalButton(onClick = translationAction.second) {
                            Text(stringResource(translationAction.first), maxLines = 1, softWrap = false)
                        }
                    }
                }

                // Error de «Aprender», visible en el lector (mientras genera, solo gira el botón de IA)
                if (learningPrefs.enabled && !learningState.isVariantLoading &&
                    !learningState.errorMessage.isNullOrBlank() && !learningState.isLookupLoading &&
                    learningState.activeLookup == null && learningState.activeSentenceAnalysis == null
                ) {
                    item {
                        ReaderNote(text = learningState.errorMessage.orEmpty(), isError = true)
                    }
                }

                // Traducción en el lugar del texto original (con «Ver original» para volver)
                val translatedBody = aiState.translatedBody
                val hasTranslation = !translatedBody.isNullOrBlank()
                // Mientras traduce no hay cabecera: el trabajo de la IA se ve solo en el botón que gira.
                if (hasTranslation) {
                    item {
                        val translationOriginLabel = aiOriginLabel(aiState.translationOrigin)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Translate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                if (aiState.showTranslation && aiState.translationOrigin == ExecutionTarget.GOOGLE_ON_DEVICE) {
                                    GoogleTranslateBadge()
                                } else {
                                    Text(
                                        text = buildString {
                                            append(
                                                if (aiState.showTranslation) stringResource(R.string.translation_label)
                                                else stringResource(R.string.translation_available)
                                            )
                                            if (translationOriginLabel != null) append(" · ").append(translationOriginLabel)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (hasTranslation) {
                                TextButton(onClick = if (aiState.showTranslation) onShowOriginal else onShowTranslation) {
                                    Text(
                                        stringResource(
                                            if (aiState.showTranslation) R.string.translation_show_original
                                            else R.string.translation_show_translated
                                        ), maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Cuerpo del artículo: modo interactivo por párrafo si Aprender Idiomas está activo; Markdown estándar si no
                val activeVariant = if (learningPrefs.enabled &&
                    learningState.activeVersion != dev.cpsaul.noticias.learning.model.ArticleVersionType.ORIGINAL
                ) {
                    learningState.variant
                } else null

                if (hasTranslation && aiState.showTranslation && audioLoadedHere) {
                    // Mientras se escucha, el texto se muestra por párrafos para resaltar lo que suena.
                    readAlongItems(
                        paragraphs = readAlongParagraphs,
                        imageLocalPath = article.imageLocalPath,
                        playback = playbackState,
                        onActiveSentenceTop = { id, top -> readAlongTop = id to top }
                    )
                } else if (hasTranslation && aiState.showTranslation) {
                    if (articleNotes.isNotEmpty()) {
                        item(key = "notes_only_original") {
                            ReaderNote(text = stringResource(R.string.notes_only_original))
                        }
                    }
                    markdownBodyItems(blocks = translatedBlocks, imageLocalPath = article.imageLocalPath)
                } else if (learningPrefs.enabled && activeVariant != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "${stringResource(R.string.learning_variant_label)} · ${activeVariant.estimatedCefr}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            TextButton(
                                onClick = {
                                    onSelectVersion(dev.cpsaul.noticias.learning.model.ArticleVersionType.ORIGINAL, null)
                                }
                            ) {
                                Text(stringResource(R.string.learning_version_original), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    items(activeVariant.paragraphs, key = { it.id }) { p ->
                        InteractiveLearningParagraph(
                            text = p.text,
                            targetLang = activeVariant.targetLanguage,
                            markedWords = learningMarkedWords,
                            newWords = learningNewWords,
                            isActiveAudioSentence = playbackState.isPlaying &&
                                playbackState.activeL2Text.isNotBlank() &&
                                p.text.contains(playbackState.activeL2Text.trim()),
                            spokenSentence = playbackState.activeL2Text.takeIf { playbackState.isPlaying },
                            spokenWordStart = playbackState.spokenWordStart,
                            spokenWordEnd = playbackState.spokenWordEnd,
                            onTapWord = { word, start, end, sentence ->
                                tappedWordPreview = word
                                tappedSentenceContext = sentence
                                onTapWord(word, start, end, sentence)
                            },
                            onLongPressSentence = { sentence, surrounding ->
                                onLongPressSentence(sentence, surrounding)
                            },
                            clozeActive = clozeActive,
                            clozeRevealed = clozeRevealed,
                            onTapSentence = if (loopSelected) {
                                onPlaySentence
                            } else null
                        )
                    }
                } else if (learningPrefs.enabled) {
                    // Sin el titular repetido al principio del cuerpo, igual que en la lectura normal.
                    val rawParagraphs = readerBody.learningParagraphs
                    articlePhotoItem(article.imageLocalPath)
                    item(key = "lp_known_words") {
                        KnownWordsChip(
                            stats = learningState.wordStats,
                            showMarkedLegend = learningMarkedWords.isNotEmpty(),
                            showNewLegend = learningNewWords.isNotEmpty()
                        )
                    }
                    items(rawParagraphs.size, key = { "lp_$it" }, contentType = { "lp" }) { idx ->
                        val pText = rawParagraphs[idx]
                        InteractiveLearningParagraph(
                            text = pText,
                            targetLang = learningPrefs.targetLanguage,
                            markedWords = learningMarkedWords,
                            newWords = learningNewWords,
                            isActiveAudioSentence = playbackState.isPlaying &&
                                playbackState.activeL2Text.isNotBlank() &&
                                pText.contains(playbackState.activeL2Text.trim()),
                            spokenSentence = playbackState.activeL2Text.takeIf { playbackState.isPlaying },
                            spokenWordStart = playbackState.spokenWordStart,
                            spokenWordEnd = playbackState.spokenWordEnd,
                            onTapWord = { word, start, end, sentence ->
                                tappedWordPreview = word
                                tappedSentenceContext = sentence
                                onTapWord(word, start, end, sentence)
                            },
                            onLongPressSentence = { sentence, surrounding ->
                                onLongPressSentence(sentence, surrounding)
                            },
                            clozeActive = clozeActive,
                            clozeRevealed = clozeRevealed,
                            onTapSentence = if (loopSelected) {
                                onPlaySentence
                            } else null
                        )
                    }
                } else if (audioLoadedHere) {
                    readAlongItems(
                        paragraphs = readAlongParagraphs,
                        imageLocalPath = article.imageLocalPath,
                        playback = playbackState,
                        onActiveSentenceTop = { id, top -> readAlongTop = id to top }
                    )
                } else {
                    if (articleNotes.isNotEmpty()) {
                        item(key = "notes_header") {
                            ReaderNote(
                                text = pluralStringResource(R.plurals.notes_header, articleNotes.size, articleNotes.size)
                            )
                        }
                    }
                    // Cuerpo Markdown offline completo como protagonista absoluto (§2 10.A)
                    markdownBodyItems(
                        blocks = readerBody.blocks,
                        imageLocalPath = article.imageLocalPath,
                        afterBlock = if (notesByBlock.isEmpty()) null else { index ->
                            notesByBlock[index]?.forEach { note ->
                                dev.cpsaul.noticias.ui.components.ArticleNoteView(note = note, onOpenUrl = onOpenUrl)
                            }
                        }
                    )
                }

                if (learningPrefs.enabled) {
                    item {
                        ComprehensionSectionCard(
                            questions = learningState.comprehensionQuestions,
                            isLoading = learningState.isQuestionsLoading,
                            onGenerate = onGenerateComprehension,
                            lookedUpCount = learningState.lookedUpCount,
                            onReviewLookedUp = onReviewArticleWords,
                            onAddWords = onAddArticleWords,
                            isAddingWords = learningState.isAddingWords,
                            addedWordsCount = learningState.addedWordsCount
                        )
                    }
                }

                // Verificación inline solo si se encontraron coincidencias reales
                if (factCheckState.matches.isNotEmpty()) {
                    item {
                        FactCheckSectionCard(
                            state = factCheckState,
                            onOpenSource = onOpenUrl
                        )
                    }
                }

                // Cómo lo cuentan otros medios (1.15.0): titulares y medios, sin IA y sin veredicto.
                if (coverageArticles.size > 1) {
                    item {
                        val coverageSignals = remember(coverageArticles, outletProfiles) {
                            dev.cpsaul.noticias.domain.engine.CoverageSignalsEngine.analyze(coverageArticles, outletProfiles)
                        }
                        CoverageCard(
                            articles = coverageArticles,
                            signals = coverageSignals,
                            currentId = article.id,
                            feedTitlesById = feedTitlesById,
                            onSelect = onSelectRelatedArticle,
                            onAnalyzeContrast = onAnalyzeContrast
                        )
                    }
                }

                // Cronología: la misma noticia a lo largo de los días (1.15.0, antes nunca salía)
                if (timelineArticles.size > 1) {
                    item {
                        TimelineCard(
                            articles = timelineArticles,
                            currentId = article.id,
                            feedTitlesById = feedTitlesById,
                            onSelect = onSelectRelatedArticle
                        )
                    }
                }
                }
            }

            }

            if (readProgress > 0f) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { readProgress },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(2.dp)
                        // Lo dice la posición del scroll; TalkBack no necesita anunciarlo a cada paso.
                        .clearAndSetSemantics {},
                    trackColor = androidx.compose.ui.graphics.Color.Transparent,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
            }

            // Con el menú de IA abierto, el artículo se oscurece entero: nada queda tapado a medias
            // y tocar fuera lo cierra (G12).
            AnimatedVisibility(
                visible = showAiMenu && !isZenMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.matchParentSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = { showAiMenu = false }
                        )
                        .clearAndSetSemantics {}
                )
            }

            // Botón único de IA (Resumen, Traducir, Verificar, Preguntar y Aprender) y, a su izquierda, «Escuchar» (1.12.3).
            AnimatedVisibility(
                visible = showFloatingAiButton && !isZenMode && !findOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    // Con «Preguntar» abierto el botón sube con el teclado, debajo del cuadro, y se le ve girar.
                    .then(if (showAskPanel) Modifier.imePadding() else Modifier)
                    .padding(horizontal = Fiordo.gutter, vertical = 14.dp)
            ) {
                FloatingAiActionHub(
                    aiState = aiState,
                    isWorking = aiState.isLoading || learningState.isVariantLoading,
                    cancelledText = cancelledText,
                    expanded = showAiMenu,
                    onToggleExpanded = {
                        showAiMenu = !showAiMenu
                        if (showAiMenu) showAskPanel = false
                    },
                    onDismiss = { showAiMenu = false },
                    onSummarize = onSummarize,
                    onQuickAction = onQuickAction,
                    onAnalyzeContrast = onAnalyzeContrast,
                    onCheckFactCheckers = {
                        onRecheckFactCheckers(localeLang)
                        showFactCheckSheet = true
                    },
                    onStopAi = { onStopAi(cancelledText) },
                    translator = translator,
                    onOpenTextReport = { showTextReportSheet = true },
                    onAsk = { showAskPanel = true },
                    onOpenLearning = if (learningPrefs.enabled) {
                        {
                            onEstimateCoverage()
                            showLearningSheet = true
                        }
                    } else null,
                    // Mientras suena este artículo, el minirreproductor ocupa su sitio
                    // y, con «Preguntar» abierto, el cuadro: se oculta para no quedar debajo.
                    onListen = if ((playbackState.articleId == article.id && playbackState.totalItems > 0) || showAskPanel) null else onListenArticle
                )
            }

            // «Preguntar» (1.12.6, Saúl: «se ve cortado y solapado»): en la 1.12.4 el cuadro iba a la izquierda
            // del botón de IA y en un móvil quedaba estrecho (título y sugerencias cortados). Ahora va a lo ancho,
            // justo encima del botón de IA, que sube con el teclado mientras el cuadro está abierto. Nunca pasa
            // del espacio libre ni del 72 % de la pantalla: se encoge la conversación, no la cabecera ni el campo.
            AnimatedVisibility(
                visible = showAskPanel && !isZenMode && !showAiMenu,
                enter = fadeIn() + androidx.compose.animation.expandVertically(expandFrom = Alignment.Bottom),
                exit = fadeOut() + androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Bottom),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = ASK_PANEL_SIDE, end = ASK_PANEL_SIDE, top = Fiordo.gapSmall, bottom = ASK_PANEL_ABOVE_AI_BUTTON)
            ) {
                AskChatPanel(
                    turns = aiState.askTurns,
                    pending = aiState.askPending,
                    error = aiState.askError,
                    originLabel = aiOriginLabel(aiState.askTurns.lastOrNull()?.origin),
                    onSend = onAskQuestion,
                    onClose = { showAskPanel = false },
                    outside = askOutside,
                    onSetOutside = onSetAskOutside,
                    outsidePending = aiState.askOutsidePending,
                    articleTitle = article.title,
                    onOpenUrl = onOpenUrl
                )
            }

            // El minirreproductor sigue visible en pausa para poder reanudar; la X detiene la lectura.
            // Con «Preguntar» abierto se aparta (el audio sigue) para no quedar encima del cuadro.
            // Con el menú de IA abierto se aparta para no quedar debajo de sus opciones.
            if (playerShown && !showAiMenu && !findOpen) {
                BimodalMiniPlayerStrip(
                    playback = playbackState,
                    onTogglePlayPause = {
                        if (playbackState.isPlaying) onPauseAudio() else onResumeAudio()
                    },
                    onPrev = onPrevSentence,
                    onNext = onNextSentence,
                    onClose = onStopAudio,
                    karaokeContent = if (karaokeMode != dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF) {
                        {
                            val sentence = playbackState.activeL2Text
                            val sentenceKey = dev.cpsaul.noticias.learning.engine.KaraokeCloze.key(sentence)
                            val clozeSource = learningState.variant
                                ?.takeIf { learningState.activeVersion != dev.cpsaul.noticias.learning.model.ArticleVersionType.ORIGINAL }
                                ?.paragraphs?.joinToString("\n") { it.text }
                                ?: article.contentMarkdown
                            val options = remember(sentenceKey, clozeActive, learningMarkedWords, clozeSource) {
                                val range = if (clozeActive) {
                                    dev.cpsaul.noticias.learning.engine.KaraokeCloze.target(sentence, learningMarkedWords, learningLocale)
                                } else null
                                range?.let { r ->
                                    val answer = sentence.substring(r)
                                    answer to dev.cpsaul.noticias.learning.engine.KaraokeCloze.options(answer, clozeSource, learningLocale)
                                }
                            }
                            KaraokeStatusCard(
                                playback = playbackState,
                                clozeOptions = if (options != null && sentenceKey !in clozeRevealed) options.second else emptyList(),
                                clozeWrong = clozeWrong,
                                onPickCloze = { picked ->
                                    if (options != null && picked == options.first) {
                                        clozeRevealed = clozeRevealed + sentenceKey
                                    } else {
                                        clozeWrong = clozeWrong + picked
                                    }
                                }
                            )
                        }
                    } else null,
                    // En la fila del botón de IA (60 dp a 14 dp del borde): la píldora, de 56 dp, centrada con él,
                    // y pausa en el punto exacto del botón de auriculares (12 dp a la izquierda del de IA).
                    endSpace = Fiordo.gutter + PLAYER_AI_BUTTON + Fiordo.gap - PLAYER_PILL_END_INSET,
                    onSetSpeed = onSetAudioSpeed,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
                )
            }
        }
    }

    if (learningPrefs.enabled &&
        (learningState.isLookupLoading || learningState.activeLookup != null || learningState.lookupError != null)
    ) {
        // La palabra suena en el idioma del texto que se lee (Traducido o Adaptado pueden ser otro).
        val lookupLang = learningState.variant
            ?.takeIf { learningState.activeVersion != dev.cpsaul.noticias.learning.model.ArticleVersionType.ORIGINAL }
            ?.targetLanguage?.takeIf { it.isNotBlank() }
            ?: learningPrefs.targetLanguage
        WordLookupBottomSheet(
            wordLabel = tappedWordPreview,
            isLoading = learningState.isLookupLoading,
            result = learningState.activeLookup,
            isSaved = learningState.activeLookupSaved,
            vocabId = learningState.activeLookupVocabId,
            errorMessage = learningState.lookupError,
            onSpeakWord = { w -> onSpeakWord(w, lookupLang) },
            onToggleSave = onToggleSaveWord,
            onExplainSentence = if (tappedSentenceContext.isNotBlank()) {
                { onLongPressSentence(tappedSentenceContext, article.contentMarkdown.take(600)) }
            } else null,
            onDismiss = onDismissLookup,
            onMarkKnown = onMarkWordKnown?.let { mark -> { id: String -> mark(id); onDismissLookup() } },
            fromGlossary = learningState.activeLookupFromGlossary,
            onLookupWithAi = onLookupWithAi
        )
    }

    if (learningPrefs.enabled &&
        (learningState.isSentenceLoading || learningState.activeSentenceAnalysis != null || learningState.sentenceError != null)
    ) {
        SentenceAnalysisBottomSheet(
            isLoading = learningState.isSentenceLoading,
            result = learningState.activeSentenceAnalysis,
            errorMessage = learningState.sentenceError,
            onDismiss = onDismissLookup
        )
    }

    if (learningPrefs.enabled && showLearningSheet) {
        val level = runCatching { dev.cpsaul.noticias.learning.model.CefrLevel.valueOf(learningPrefs.cefrLevel) }
            .getOrDefault(dev.cpsaul.noticias.learning.model.CefrLevel.B1)
        LearningOptionsBottomSheet(
            learningState = learningState,
            cefrLevel = level,
            playbackState = playbackState,
            wordStats = learningState.wordStats,
            onSelectVersion = { v, c ->
                showLearningSheet = false
                onSelectVersion(v, c)
            },
            onPlayAudio = onPlayAudio,
            onPauseAudio = onPauseAudio,
            onDismiss = { showLearningSheet = false },
            onSelectKaraoke = onSelectKaraoke,
            selectedKaraoke = savedKaraoke,
            subtitlesOn = learningPrefs.bimodalMode == dev.cpsaul.noticias.learning.model.BimodalMode.M1_SUBTITLED.name,
            onToggleSubtitles = {
                onSelectBimodal(
                    if (learningPrefs.bimodalMode == dev.cpsaul.noticias.learning.model.BimodalMode.M1_SUBTITLED.name) {
                        dev.cpsaul.noticias.learning.model.BimodalMode.OFF
                    } else {
                        dev.cpsaul.noticias.learning.model.BimodalMode.M1_SUBTITLED
                    }
                )
            }
        )
    }

    if (showDisplaySheet) {
        ReaderDisplaySheet(
            textScale = textScale,
            themeMode = themeMode,
            onSetTextScale = onSetTextScale,
            onSetThemeMode = onSetThemeMode,
            onDismiss = { showDisplaySheet = false }
        )
    }

    if (showOutletSheet) {
        val outletSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showOutletSheet = false },
            sheetState = outletSheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Fiordo.gutter)
                    .padding(bottom = 28.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                dev.cpsaul.noticias.ui.components.OutletProfileCard(
                    sourceName = sourceName,
                    profile = dev.cpsaul.noticias.domain.engine.OutletProfiles.forUrl(outletProfiles, article.url),
                    onOpenUrl = onOpenUrl
                )
            }
        }
    }

    if (showTextReportSheet) {
        val reportSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val report = remember(article.id, article.contentMarkdown) {
            dev.cpsaul.noticias.domain.engine.TextReports.analyze(
                title = article.title,
                body = article.contentMarkdown,
                url = article.url,
                author = article.author,
                publishedAt = article.publishedAt,
                isTruncated = article.isTruncated,
                imageUrl = article.imageUrl
            )
        }
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showTextReportSheet = false },
            sheetState = reportSheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Fiordo.gutter)
                    .padding(bottom = 28.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                dev.cpsaul.noticias.ui.components.TextReportCard(
                    report = report,
                    author = article.author,
                    onOpenUrl = onOpenUrl,
                    onCheckPage = if (article.url.startsWith("http")) onCheckOriginalPage else null,
                    isCheckingPage = factCheckState.isCheckingPage,
                    pageCheck = factCheckState.pageCheck
                )
            }
        }
    }

    if (showFactCheckSheet) {
        val fcSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showFactCheckSheet = false },
            sheetState = fcSheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Fiordo.gutter)
                    .padding(bottom = 28.dp)
            ) {
                FactCheckRecheckCard(
                    state = factCheckState,
                    onRecheck = { onRecheckFactCheckers(localeLang) },
                    onOpenSource = onOpenUrl,
                    articleLanguage = remember(article.id) {
                        dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
                    }
                )
            }
        }
    }
}

/** Etiqueta de test de «Más», el menú de la barra del lector (1.29). */
const val READER_MORE_TAG = "reader_more"

/**
 * Barra del lector en texto (1.29, opción A «Texto, como un periódico»): «‹ Volver» a la izquierda y
 * acciones escritas a la derecha, sin iconos de Material. Se esconde al bajar, como antes.
 * Con poco ancho (menos de 380 dp o letra grande) «Compartir» pasa a «Más» para que nada se corte.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReaderTopBar(
    onBack: (() -> Unit)?,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
    actions: @Composable (compact: Boolean) -> Unit
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compact = maxWidth < 380.dp || fontScale > 1.15f
        androidx.compose.material3.TopAppBar(
            title = {},
            navigationIcon = {
                if (onBack != null) dev.cpsaul.noticias.ui.components.EditorialTextAction(
                    text = stringResource(R.string.reader_back_label),
                    onClick = onBack,
                    contentDescription = stringResource(R.string.action_back),
                    color = MaterialTheme.colorScheme.onSurface,
                    uppercase = false,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            actions = { actions(compact) },
            scrollBehavior = scrollBehavior
        )
    }
}

/**
 * Acciones de la barra del lector, escritas (1.29): «Aa», «Guardar», «Compartir» y «Más». Dentro de
 * «Más»: buscar en el artículo, listas de lectura y abrir la web original. Escuchar no va aquí (1.9.0):
 * es el botón de abajo, junto al de IA. Verificar va en el botón de IA (1.7.0).
 */
@Composable
private fun ReaderTopActions(
    compact: Boolean,
    isBookmarked: Boolean,
    canOpenOriginal: Boolean,
    inReadingList: Boolean = false,
    onOpenReadingLists: () -> Unit = {},
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    onFind: () -> Unit = {},
    articleId: String = "",
    onDisplay: (() -> Unit)? = null
) {
    val listenQueue = dev.cpsaul.noticias.ui.components.LocalListenQueue.current
    var moreOpen by remember { mutableStateOf(false) }
    // «Aa»: tamaño del texto y tema (1.21.0)
    if (onDisplay != null) {
        dev.cpsaul.noticias.ui.components.EditorialTextAction(
            text = stringResource(R.string.reader_display_short),
            onClick = onDisplay,
            contentDescription = stringResource(R.string.reader_display),
            uppercase = false,
            style = FiordoText.headerAction.copy(fontSize = 16.sp, letterSpacing = 0.sp),
            modifier = Modifier.testTag(READER_DISPLAY_TAG)
        )
    }
    val bookmarkLabel = stringResource(if (isBookmarked) R.string.article_bookmarked else R.string.article_bookmark)
    dev.cpsaul.noticias.ui.components.EditorialTextAction(
        text = bookmarkLabel,
        onClick = onToggleBookmark,
        contentDescription = bookmarkLabel,
        color = if (isBookmarked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
    )
    if (!compact) {
        dev.cpsaul.noticias.ui.components.EditorialTextAction(
            text = stringResource(R.string.reader_share_short),
            onClick = onShare,
            contentDescription = stringResource(R.string.article_share)
        )
    }
    Box {
        dev.cpsaul.noticias.ui.components.EditorialTextAction(
            text = stringResource(R.string.reader_more_short),
            onClick = { moreOpen = true },
            contentDescription = stringResource(R.string.article_more_options),
            modifier = Modifier.testTag(READER_MORE_TAG)
        )
        androidx.compose.material3.DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(stringResource(R.string.reader_find), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { moreOpen = false; onFind() },
                modifier = Modifier.testTag(READER_FIND_TAG)
            )
            // Listas de lectura (1.16.0): «Leer luego» y las listas por tema
            androidx.compose.material3.DropdownMenuItem(
                text = {
                    Text(
                        stringResource(if (inReadingList) R.string.reading_list_in_lists else R.string.reading_list_add_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                onClick = { moreOpen = false; onOpenReadingLists() }
            )
            // Cola de escucha (2.1.0)
            if (listenQueue != null && listenQueue.canQueue(articleId)) {
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(if (listenQueue.isQueued(articleId)) R.string.listen_queue_remove else R.string.listen_queue_add),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = { moreOpen = false; listenQueue.toggle(articleId) }
                )
            }
            if (listenQueue != null && listenQueue.size() > 0) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(R.string.listen_queue_open), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { moreOpen = false; listenQueue.open() }
                )
            }
            if (compact) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(R.string.article_share), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { moreOpen = false; onShare() }
                )
            }
            if (canOpenOriginal) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(stringResource(R.string.article_open_original), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { moreOpen = false; onOpenOriginal() }
                )
            }
        }
    }
}

/** Etiqueta de test del botón «Escuchar», a la izquierda del botón de IA. */
const val READER_LISTEN_TAG = "reader_listen"

/**
 * «Escuchar» (1.12.3): botón redondo pequeño, solo con los auriculares, a la izquierda del botón de
 * IA y centrado con él. 48 dp para que se toque bien; TalkBack lo lee como «Escuchar».
 */
@Composable
internal fun ListenMiniButton(onClick: () -> Unit) {
    val label = stringResource(R.string.audio_listen)
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 4.dp,
        modifier = Modifier
            .size(48.dp)
            .testTag(READER_LISTEN_TAG)
            .semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = Icons.Default.Headphones, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

/** Cronología: otras noticias de la misma historia, como filas finas que se pueden tocar. */
private fun storySourceName(article: ArticleEntity, feedTitlesById: Map<String, String>): String =
    feedTitlesById[article.feedId]?.takeIf { it.isNotBlank() }
        ?: article.author?.takeIf { it.isNotBlank() }
        ?: dev.cpsaul.noticias.ai.PieceKindDetector.hostOf(article.url).orEmpty()

@Composable
private fun storyDate(publishedAt: Long, withTime: Boolean): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = if (withTime) "d MMM · HH:mm" else "EEE d MMM"
    return remember(publishedAt, locale, withTime) {
        if (publishedAt <= 0L) "" else java.time.format.DateTimeFormatter.ofPattern(pattern, locale)
            .format(java.time.Instant.ofEpochMilli(publishedAt).atZone(java.time.ZoneId.systemDefault()))
    }
}

/** Una fila de historia: medio y fecha arriba, titular debajo; la del artículo abierto no se toca. */
@Composable
private fun StoryRow(
    article: ArticleEntity,
    sourceName: String,
    eyebrow: String,
    title: String,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    androidx.compose.material3.HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Fiordo.minTouch)
            .clickable(enabled = !isCurrent, role = Role.Button, onClick = onClick)
            .padding(vertical = Fiordo.gap),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutletIcon(article = article, name = sourceName, size = 18.dp)
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isCurrent) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * «Cómo lo cuentan» (1.15.0): el mismo suceso en varios medios, uno por medio. Solo titulares y
 * medios para comparar enfoques; la app no dice quién acierta. «Contrastar» pide a la IA el
 * contraste con citas literales comprobadas (el de Verificar).
 */
@Composable
private fun CoverageCard(
    articles: List<ArticleEntity>,
    signals: dev.cpsaul.noticias.domain.engine.CoverageSignals = dev.cpsaul.noticias.domain.engine.CoverageSignals.EMPTY,
    currentId: String,
    feedTitlesById: Map<String, String>,
    onSelect: (ArticleEntity) -> Unit,
    onAnalyzeContrast: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.coverage_title).uppercase(),
            style = FiordoText.eyebrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.coverage_note, articles.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = Fiordo.gapSmall)
        )
        articles.forEach { a ->
            val isCurrent = a.id == currentId
            val name = storySourceName(a, feedTitlesById)
            val date = storyDate(a.publishedAt, withTime = true)
            // País e idioma de cada medio (1.22.0, V3.11): «AT · de». Sin dato, no se pone nada.
            val origin = signals.origins[a.id]?.let { o -> listOfNotNull(o.country, o.language).joinToString(" · ") }.orEmpty()
            val eyebrow = listOf(name, origin, date, if (isCurrent) stringResource(R.string.story_you_are_reading) else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            StoryRow(article = a, sourceName = name, eyebrow = eyebrow, title = a.title, isCurrent = isCurrent, onClick = { onSelect(a) })
        }
        CoverageSignalsNotes(signals = signals, articles = articles, feedTitlesById = feedTitlesById)
        TextButton(onClick = onAnalyzeContrast, modifier = Modifier.padding(top = 4.dp)) {
            Text(stringResource(R.string.coverage_contrast_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Lo que se ve al poner juntos los medios (1.22.0), sin IA y sin veredicto: el mismo texto en varios
 * medios (no son fuentes independientes), cifras que no coinciden con la frase de cada uno, y si todos
 * los medios son de un mismo país.
 */
@Composable
private fun CoverageSignalsNotes(
    signals: dev.cpsaul.noticias.domain.engine.CoverageSignals,
    articles: List<ArticleEntity>,
    feedTitlesById: Map<String, String>
) {
    if (signals.sameText.isEmpty() && signals.figureDifferences.isEmpty() && signals.singleCountry == null) return
    val byId = remember(articles) { articles.associateBy { it.id } }
    fun nameOf(id: String): String = byId[id]?.let { storySourceName(it, feedTitlesById) } ?: id
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = Fiordo.gapSmall),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        signals.sameText.forEach { group ->
            val names = group.articleIds.map(::nameOf).distinct().joinToString(", ")
            Text(
                text = if (group.agency != null) stringResource(R.string.coverage_same_text_agency, names, group.agency)
                else stringResource(R.string.coverage_same_text, names),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        signals.figureDifferences.forEach { diff ->
            Text(
                text = stringResource(R.string.coverage_figures_differ, diff.noun),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
            diff.mentions.forEach { m ->
                val when_ = storyDate(m.publishedAt, withTime = true)
                Text(
                    text = "${nameOf(m.articleId)} · $when_: «${m.sentence}»",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (signals.figureDifferences.isNotEmpty()) {
            Text(
                text = stringResource(R.string.coverage_figures_differ_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        signals.singleCountry?.let { country ->
            Text(
                text = stringResource(R.string.coverage_single_country, java.util.Locale.Builder().setRegion(country).build().displayCountry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Cronología (1.15.0): la noticia día a día, de la más antigua a la más nueva. */
@Composable
private fun TimelineCard(
    articles: List<ArticleEntity>,
    currentId: String,
    feedTitlesById: Map<String, String> = emptyMap(),
    onSelect: (ArticleEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.timeline_title).uppercase(),
            style = FiordoText.eyebrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = Fiordo.gapSmall)
        )
        articles.forEach { step ->
            val isCurrent = step.id == currentId
            val date = storyDate(step.publishedAt, withTime = false)
            val eyebrow = listOf(date, storySourceName(step, feedTitlesById), if (isCurrent) stringResource(R.string.story_you_are_reading) else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            StoryRow(article = step, sourceName = storySourceName(step, feedTitlesById), eyebrow = eyebrow, title = step.title, isCurrent = isCurrent, onClick = { onSelect(step) })
        }
    }
}

/**
 * Insignia oficial «powered by Google Translate» (1.38.0): Google obliga a ponerla, sin modificar, junto a
 * cada traducción suya, también sin conexión. Va a color sobre claro y en blanco sobre oscuro.
 */
@Composable
private fun GoogleTranslateBadge() {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(
            if (dark) R.drawable.google_translate_badge_white else R.drawable.google_translate_badge
        ),
        contentDescription = stringResource(R.string.translation_label) + " · " + stringResource(R.string.ai_origin_google_translate),
        modifier = Modifier.height(16.dp)
    )
}

/** Nombre de dónde salió un resultado de IA, o null si no salió de ninguna IA. */
@Composable
private fun aiOriginLabel(target: ExecutionTarget?): String? = when (target) {
    ExecutionTarget.LOCAL_ONNX_GEMMA -> stringResource(R.string.ai_origin_on_device)
    ExecutionTarget.CLOUD_GATEWAY -> stringResource(R.string.ai_origin_cloud)
    ExecutionTarget.CHATGPT_OAUTH -> stringResource(R.string.ai_origin_chatgpt)
    ExecutionTarget.DEEPL -> stringResource(R.string.ai_origin_deepl)
    ExecutionTarget.GOOGLE_ON_DEVICE -> stringResource(R.string.ai_origin_google_translate)
    ExecutionTarget.DETERMINISTIC_FALLBACK, null -> null
}

/** Tarjeta de un resultado de IA en el lector: título, chip de origen (§8.3) y texto. */
@Composable
private fun AiResultCard(
    title: String,
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    originLabel: String? = null
) {
    Surface(
        shape = Fiordo.cornerCard,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (originLabel != null) OriginChip(originLabel)
            }
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = contentColor)
        }
    }
}

/** Chip que dice qué IA hizo un texto (en el dispositivo, nube o ChatGPT). */
@Composable
private fun OriginChip(label: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/** Aviso corto dentro del lector (estado de la IA o error de Aprender). */
@Composable
private fun ReaderNote(text: String, isError: Boolean = false) {
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Fiordo.inset, vertical = Fiordo.gap)
        )
    }
}

/**
 * «Recontrastar con verificadores»: lo que se consultó y cuándo, y cada verificación con su
 * verificador, fecha, enlace y la frase del artículo con la que se emparejó. El veredicto solo
 * aparece si el verificador lo publica en ClaimReview; si no, es una «verificación relacionada».
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FactCheckRecheckCard(
    state: ArticleFactCheckState,
    onRecheck: () -> Unit,
    onOpenSource: (String) -> Unit,
    articleLanguage: String = "es"
) {
    val recheck = state.recheck
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
    ) {
        Text(
            text = stringResource(R.string.factcheck_recheck_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (dev.cpsaul.noticias.data.factcheck.VerifierCoverage.hasGap(articleLanguage)) {
            val languageName = remember(articleLanguage) {
                java.util.Locale.forLanguageTag(articleLanguage).getDisplayLanguage(java.util.Locale.getDefault())
            }
            ReaderNote(text = stringResource(R.string.factcheck_language_gap, languageName))
        }
        when {
            state.isRechecking -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {
                    liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                }
            ) {
                LoadingIndicator(modifier = Modifier.size(22.dp))
                Text(
                    text = stringResource(R.string.factcheck_recheck_running),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            recheck == null -> Unit
            else -> {
                val time = remember(recheck.checkedAtMillis) {
                    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(recheck.checkedAtMillis))
                }
                val consulted = recheck.consulted.joinToString(", ")
                if (!recheck.feedsReached) {
                    ReaderNote(text = stringResource(R.string.factcheck_recheck_offline))
                }
                if (recheck.matches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.factcheck_recheck_none, consulted, time),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    recheck.matches.forEach { match ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        FactCheckMatchBlock(match = match, onOpenSource = onOpenSource)
                    }
                    Text(
                        text = stringResource(R.string.factcheck_recheck_consulted, consulted, time),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.factcheck_recheck_footer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!state.isRechecking) {
            OutlinedButton(
                onClick = onRecheck,
                modifier = Modifier.fillMaxWidth().heightIn(min = Fiordo.minTouch)
            ) {
                Text(stringResource(R.string.factcheck_recheck_again), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FactCheckMatchBlock(
    match: dev.cpsaul.noticias.data.factcheck.FactCheckMatch,
    onOpenSource: (String) -> Unit
) {
    val entry = match.entry
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val verdict = match.verdict
        Text(
            text = if (verdict != null) {
                stringResource(R.string.factcheck_verdict_by, entry.publisherName, verdict)
            } else {
                stringResource(R.string.factcheck_related_by, entry.publisherName)
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (verdict != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = "«${entry.claimText}»", style = MaterialTheme.typography.bodyMedium)
        entry.publishedDate?.takeIf { it.isNotBlank() }?.let { date ->
            Text(
                text = date.take(10),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        match.articleSentence?.let { sentence ->
            Text(
                text = stringResource(R.string.factcheck_matched_sentence, sentence),
                style = MaterialTheme.typography.bodySmall,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (entry.reviewUrl.startsWith("http")) {
            TextButton(
                onClick = { onOpenSource(entry.reviewUrl) },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
            ) {
                Text(stringResource(R.string.factcheck_open_source), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FactCheckSectionCard(
    state: ArticleFactCheckState,
    onOpenSource: (String) -> Unit
) {
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.FactCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.factcheck_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            when {
                state.isChecking -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(
                        text = stringResource(R.string.factcheck_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.matches.isEmpty() -> Text(
                    text = stringResource(R.string.factcheck_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> state.matches.forEach { entry: ClaimReviewEntry ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "«${entry.claimText}»",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiary
                            ) {
                                Text(
                                    text = entry.ratingLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = entry.publisherName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (entry.reviewUrl.startsWith("http")) {
                                TextButton(
                                    onClick = { onOpenSource(entry.reviewUrl) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(stringResource(R.string.factcheck_open_source), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AddFeedDialog(
    existingFeedUrls: Set<String>,
    isAdding: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Fiordo.gutter)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.feed_add_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
            ) {
                item {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.feed_url_label)) },
                        placeholder = { Text(stringResource(R.string.feed_url_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        enabled = !isAdding,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onDone = {
                                if (url.trim().length >= 4 && !isAdding) {
                                    onConfirm(name, url, category)
                                }
                            }
                        ),
                        shape = Fiordo.cornerCard,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.feed_name_label)) },
                        singleLine = true,
                        enabled = !isAdding,
                        shape = Fiordo.cornerCard,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(stringResource(R.string.feed_category_label)) },
                        singleLine = true,
                        enabled = !isAdding,
                        shape = Fiordo.cornerCard,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isAdding) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            LoadingIndicator(modifier = Modifier.size(22.dp))
                            Text(
                                text = stringResource(R.string.feed_discovering),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.feed_curated_title).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(FeedCatalog.curatedSources, key = { it.url }) { src ->
                    val alreadyAdded = src.url in existingFeedUrls
                    Surface(
                        shape = Fiordo.cornerSmall,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${src.category} · ${src.language.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (alreadyAdded) {
                                Text(
                                    text = stringResource(R.string.feed_already_added),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                TextButton(
                                    enabled = !isAdding,
                                    onClick = { onConfirm(src.title, src.url, src.category) }
                                ) {
                                    Text(stringResource(R.string.action_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss, enabled = !isAdding) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = { onConfirm(name, url, category) },
                    enabled = url.trim().length >= 4 && !isAdding
                ) {
                    Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Botón de IA del lector (1.7.1): Resumen, Traducir, Verificar y, con el modo aprender idiomas,
 * Aprender (abre la misma hoja que el altavoz). Antes (1.7.0) eran tres acciones, todas de IA, en pastillas de una línea pegadas al
 * botón. «Verificar» abre en el mismo sitio sus cuatro opciones (Contexto, Puntos discutibles,
 * Contraste de fuentes y Verificadores) con «Atrás» para volver. Mientras la IA trabaja, el botón gira
 * y tocarlo la detiene.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingAiActionHub(
    aiState: ArticleAiState,
    /** La IA está trabajando (tarea del lector o versión de «Aprender»): el botón gira. */
    isWorking: Boolean,
    cancelledText: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDismiss: () -> Unit,
    onSummarize: () -> Unit,
    onQuickAction: (ActionKind) -> Unit,
    onAnalyzeContrast: () -> Unit,
    onCheckFactCheckers: () -> Unit,
    onStopAi: () -> Unit,
    modifier: Modifier = Modifier,
    /** Quién traduce ahora: Google pide que el botón lo nombre (1.38.0). */
    translator: dev.cpsaul.noticias.ai.ArticleTranslator = dev.cpsaul.noticias.ai.ArticleTranslator.DEEPL,
    /** «Cómo está hecho» (1.22.0): señales del propio texto, sin IA. Nulo: no sale. */
    onOpenTextReport: (() -> Unit)? = null,
    /** Abre la hoja «Aprender» del artículo. Nulo si el modo aprender idiomas está apagado: no sale. */
    onOpenLearning: (() -> Unit)? = null,
    /** «Preguntar» (1.12.0): abre la hoja para preguntar sobre la noticia. Nulo: no sale. */
    onAsk: (() -> Unit)? = null,
    /**
     * «Escuchar» (1.12.3): botón pequeño a la izquierda del botón de IA que lee el artículo completo como un
     * pódcast. Nulo (por ejemplo, mientras suena y está el minirreproductor): no sale.
     */
    onListen: (() -> Unit)? = null,
    /**
     * Con otra cosa sonando (2.1.0), «Escuchar» pregunta: ahora o a la cola. Nulo: suena sin preguntar.
     */
    onToggleQueued: (() -> Unit)? = null,
    isQueued: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    var verifyOpen by remember(expanded) { mutableStateOf(false) }
    fun act(action: () -> Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onDismiss()
        action()
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AnimatedVisibility(
            visible = expanded && !isWorking,
            enter = fadeIn() + androidx.compose.animation.expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + androidx.compose.animation.shrinkVertically(shrinkTowards = Alignment.Bottom)
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!verifyOpen) {
                    AiMenuPill(Icons.Default.AutoAwesome, stringResource(R.string.ai_tile_summary)) { act(onSummarize) }
                    AiMenuPill(
                        Icons.Default.Translate,
                        stringResource(
                            if (translator == dev.cpsaul.noticias.ai.ArticleTranslator.GOOGLE_ON_DEVICE) R.string.translate_with_google
                            else R.string.quick_action_translate
                        )
                    ) {
                        act { onQuickAction(ActionKind.TRANSLATE) }
                    }
                    if (onAsk != null) {
                        AiMenuPill(Icons.Default.QuestionAnswer, stringResource(R.string.ask_menu_pill)) { act(onAsk) }
                    }
                    AiMenuPill(Icons.Default.VerifiedUser, stringResource(R.string.ai_tile_verify)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        verifyOpen = true
                    }
                    if (onOpenLearning != null) {
                        AiMenuPill(Icons.Default.School, stringResource(R.string.learning_action_pill)) { act(onOpenLearning) }
                    }
                } else {
                    AiMenuPill(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.ai_verify_back), muted = true) {
                        verifyOpen = false
                    }
                    if (onOpenTextReport != null) {
                        AiMenuPill(Icons.AutoMirrored.Filled.Article, stringResource(R.string.ai_verify_text_report)) {
                            act(onOpenTextReport)
                        }
                    }
                    AiMenuPill(Icons.Default.History, stringResource(R.string.ai_tile_context)) {
                        act { onQuickAction(ActionKind.BACKGROUND_CONTEXT) }
                    }
                    AiMenuPill(Icons.Default.VerifiedUser, stringResource(R.string.ai_verify_sources)) {
                        act { onQuickAction(ActionKind.SOURCE_AUDIT) }
                    }
                    AiMenuPill(Icons.Default.Public, stringResource(R.string.ai_verify_contrast)) { act(onAnalyzeContrast) }
                    AiMenuPill(Icons.AutoMirrored.Filled.FactCheck, stringResource(R.string.ai_verify_checkers)) {
                        act(onCheckFactCheckers)
                    }
                }
            }
        }

        // La IA trabajando se ve solo en el botón: el icono de carga gira en lugar de las estrellas.
        // Tocarlo mientras gira detiene la IA.
        val stopLabel = stringResource(R.string.action_stop_ai)
        val aiLabel = stringResource(R.string.ai_sheet_title)
        // «Escuchar» pequeño a la izquierda del botón de IA, en la misma fila y centrado con él (1.12.3)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(visible = onListen != null && !expanded, enter = fadeIn(), exit = fadeOut()) {
            var choosing by remember { mutableStateOf(false) }
            Box {
                ListenMiniButton(onClick = { if (onToggleQueued != null) choosing = true else onListen?.invoke() })
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.listen_now), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null) },
                        onClick = {
                            choosing = false
                            onListen?.invoke()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(if (isQueued) R.string.listen_queue_remove else R.string.listen_queue_add),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                        onClick = {
                            choosing = false
                            onToggleQueued?.invoke()
                        }
                    )
                }
            }
        }
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (aiState.isLoading) onStopAi() else onToggleExpanded()
            },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .size(60.dp)
                .semantics { contentDescription = if (aiState.isLoading) stopLabel else aiLabel }
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isWorking) {
                    LoadingIndicator(
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (expanded) Icons.Default.Close else Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
        }
    }
}

/** Margen a cada lado del cuadro «Preguntar». */
private val ASK_PANEL_SIDE = 12.dp

/** El botón de IA del lector: la píldora del reproductor le deja este sitio en su fila. */
private val PLAYER_AI_BUTTON = 60.dp

/** Hueco bajo el cuadro «Preguntar» (el botón sube con el teclado): el botón de IA (60 dp a 14 dp del borde) y 10 dp de aire. */
private val ASK_PANEL_ABOVE_AI_BUTTON = 84.dp

/** Alto máximo del cuadro respecto a la pantalla, para que siempre se vea algo del artículo detrás. */
private const val ASK_PANEL_MAX_HEIGHT_FRACTION = 0.72f

/** Etiqueta de prueba del cuadro «Preguntar». */
const val ASK_PANEL_TAG = "ask_panel"

/**
 * «Preguntar» (1.12.6): cuadro flotante encima del botón de IA, a lo ancho de la pantalla. Arriba, el título
 * y la X; en medio, la conversación en burbujas (tus preguntas a la derecha; las respuestas, con las frases
 * del artículo en que se apoyan, a la izquierda), que es lo único que se desplaza; abajo, siempre a la vista,
 * el campo para seguir preguntando. Mientras llega la respuesta solo gira el botón de IA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskChatPanel(
    turns: List<dev.cpsaul.noticias.ai.AskTurn>,
    pending: String?,
    error: String?,
    originLabel: String?,
    onSend: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    outside: Boolean = false,
    onSetOutside: (Boolean) -> Unit = {},
    outsidePending: Boolean = false,
    articleTitle: String = "",
    onOpenUrl: (String) -> Unit = {}
) {
    var question by remember { mutableStateOf("") }
    val busy = pending != null || outsidePending
    val canSend = question.trim().length >= 2 && !busy
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun send(text: String) {
        if (text.trim().length < 2 || busy) return
        onSend(text.trim())
        question = ""
        // Se baja el teclado para ver la conversación y el botón de IA girando mientras responde.
        keyboard?.hide()
    }
    val scroll = androidx.compose.foundation.rememberScrollState()
    // Siempre al final de la conversación: al llegar una respuesta y al encogerse el cuadro con el teclado.
    LaunchedEffect(scroll) {
        androidx.compose.runtime.snapshotFlow { scroll.maxValue }.collect { scroll.animateScrollTo(it) }
    }
    val maxPanelHeight = (LocalConfiguration.current.screenHeightDp * ASK_PANEL_MAX_HEIGHT_FRACTION).dp
    Surface(
        shape = Fiordo.cornerSheet,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(max = maxPanelHeight)
            .testTag(ASK_PANEL_TAG)
    ) {
        Column {
            // Cabecera: icono, título en una línea y la X, sin nada más que le quite sitio.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = Fiordo.inset, end = 4.dp, top = 4.dp)
            ) {
                Icon(
                    Icons.Default.QuestionAnswer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(Fiordo.gapSmall))
                Text(
                    text = stringResource(R.string.ask_sheet_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ask_close))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            // La conversación: ocupa lo que quede y es lo único que se desplaza.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(scroll)
                    .padding(horizontal = ASK_BUBBLE_EDGE, vertical = Fiordo.gap),
                verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
            ) {
                if (turns.isEmpty() && pending == null) {
                    Text(
                        text = stringResource(if (outside) R.string.ask_sheet_hint_outside else R.string.ask_sheet_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall),
                        verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
                    ) {
                        listOf(
                            stringResource(R.string.ask_suggestion_who),
                            stringResource(R.string.ask_suggestion_why),
                            stringResource(R.string.ask_suggestion_next)
                        ).forEach { suggestion ->
                            androidx.compose.material3.SuggestionChip(
                                onClick = { send(suggestion) },
                                label = { Text(suggestion, maxLines = 1, softWrap = false) },
                                shape = Fiordo.cornerSmall
                            )
                        }
                    }
                }
                turns.forEachIndexed { index, turn ->
                    AskBubble(text = turn.question, mine = true)
                    when (turn.status) {
                        dev.cpsaul.noticias.ai.AskStatus.ANSWERED -> AskBubble(text = turn.answer, mine = false, quotes = turn.quotes)
                        dev.cpsaul.noticias.ai.AskStatus.NOT_IN_TEXT -> AskBubble(text = stringResource(R.string.ask_not_in_text), mine = false, strong = true)
                        dev.cpsaul.noticias.ai.AskStatus.UNVERIFIED -> AskBubble(text = stringResource(R.string.ask_unverified), mine = false)
                        dev.cpsaul.noticias.ai.AskStatus.UNUSABLE -> AskBubble(text = stringResource(R.string.ask_unusable), mine = false)
                    }
                    // Quién respondió, bajo la última respuesta (antes iba en la cabecera y la cortaba).
                    if (index == turns.lastIndex && originLabel != null && pending == null) OriginChip(originLabel)
                    turn.web?.let { AskOutsideBubble(it, turn.question, articleTitle, onOpenUrl) }
                }
                if (outsidePending) AskBubble(text = stringResource(R.string.ask_outside_searching), mine = false)
                if (pending != null) AskBubble(text = pending, mine = true)
                if (error != null) AskBubble(text = error, mine = false, isError = true)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            // «Buscar también fuera» (2.3.0, Saúl): un interruptor, no un botón. Toda la fila se toca.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = outside, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onSetOutside)
                    .heightIn(min = Fiordo.minTouch)
                    .padding(horizontal = Fiordo.inset)
                    .testTag(ASK_OUTSIDE_TAG)
            ) {
                Text(
                    text = stringResource(R.string.ask_outside_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.Switch(checked = outside, onCheckedChange = null)
            }
            // El campo, siempre visible: crece hasta 3 líneas y el botón de enviar queda abajo, junto al pulgar.
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = ASK_BUBBLE_EDGE, end = 4.dp, top = Fiordo.gapSmall, bottom = Fiordo.gapSmall)
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(dev.cpsaul.noticias.ai.ArticleQuestions.MAX_QUESTION_CHARS) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.ask_field_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 3,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Send
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send(question) }),
                    shape = Fiordo.cornerCard
                )
                androidx.compose.material3.FilledIconButton(
                    onClick = { send(question) },
                    enabled = canSend,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.ask_send))
                }
            }
        }
    }
}

/** Separación entre las burbujas y el borde del cuadro (Saúl: un tercio de la de la 1.12.4, de 36 a 12 dp). */
private val ASK_BUBBLE_EDGE = 12.dp

/** Ancho máximo de una burbuja respecto a la conversación, para que se note de quién es cada una. */
private const val ASK_BUBBLE_WIDTH_FRACTION = 0.86f

/** Una burbuja de «Preguntar»: tu pregunta a la derecha, la respuesta a la izquierda con sus frases del artículo. */
@Composable
private fun AskBubble(
    text: String,
    mine: Boolean,
    quotes: List<String> = emptyList(),
    strong: Boolean = false,
    isError: Boolean = false
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = if (mine) Fiordo.bubbleMine else Fiordo.bubbleReply,
            color = when {
                mine -> MaterialTheme.colorScheme.primaryContainer
                isError -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            },
            contentColor = when {
                mine -> MaterialTheme.colorScheme.onPrimaryContainer
                isError -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.fillMaxWidth(ASK_BUBBLE_WIDTH_FRACTION).wrapContentWidth(if (mine) Alignment.End else Alignment.Start)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = Fiordo.gap, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (strong) FontWeight.SemiBold else null)
                quotes.forEach { quote ->
                    Text(
                        text = "«$quote»",
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        color = LocalContentColor.current.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}

/** Etiqueta de prueba del interruptor «Buscar también fuera». */
const val ASK_OUTSIDE_TAG = "ask_outside"

/**
 * «Fuera del artículo» (2.3.0): burbuja aparte y con su rótulo, para que nunca se confunda con lo que dice
 * el artículo. Cada frase lleva debajo su cita literal y el medio, que abre la página.
 */
@Composable
private fun AskOutsideBubble(
    answer: dev.cpsaul.noticias.ai.WebAnswer,
    question: String,
    articleTitle: String,
    onOpenUrl: (String) -> Unit
) {
    val failed = answer.status == dev.cpsaul.noticias.ai.WebAskStatus.FAILED
    Surface(
        shape = Fiordo.bubbleReply,
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(ASK_BUBBLE_WIDTH_FRACTION)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Fiordo.gap, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.ask_outside_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            val message = when (answer.status) {
                dev.cpsaul.noticias.ai.WebAskStatus.ANSWERED -> null
                dev.cpsaul.noticias.ai.WebAskStatus.NOT_FOUND -> stringResource(R.string.ask_outside_not_found)
                dev.cpsaul.noticias.ai.WebAskStatus.UNVERIFIED -> stringResource(R.string.ask_outside_unverified)
                dev.cpsaul.noticias.ai.WebAskStatus.UNUSABLE -> stringResource(R.string.ask_unusable)
                dev.cpsaul.noticias.ai.WebAskStatus.FAILED -> answer.error.orEmpty()
            }
            if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium)
            answer.points.forEach { point ->
                Text(point.text, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "«${point.quote}»",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = LocalContentColor.current.copy(alpha = 0.78f)
                )
                AskSourceLink(sourceLabel(point.page)) { onOpenUrl(point.page.url) }
            }
            val note = when {
                answer.singleOutlet -> stringResource(R.string.ask_outside_single)
                else -> null
            }
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall)
            if (answer.points.isNotEmpty() && answer.dropped > 0) {
                Text(
                    androidx.compose.ui.res.pluralStringResource(R.plurals.ask_outside_dropped, answer.dropped, answer.dropped),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            // Sin respuesta quedan los enlaces de lo que se leyó, para mirarlo tú.
            if (answer.points.isEmpty()) {
                answer.pages.forEach { page -> AskSourceLink(sourceLabel(page)) { onOpenUrl(page.url) } }
            }
            AskSourceLink(stringResource(R.string.ask_outside_google)) {
                onOpenUrl(dev.cpsaul.noticias.ai.WebQuestions.googleUrl(question, articleTitle))
            }
        }
    }
}

/** «elpais.com · 12 dic 2026», o solo el medio si la página no dice su fecha. En Wikipedia, el nombre de la entrada. */
@Composable
private fun sourceLabel(page: dev.cpsaul.noticias.ai.WebPage): String = when {
    page.outlet == "Wikipedia" -> "Wikipedia · ${page.title}"
    page.publishedAt > 0L -> "${page.outlet} · " + remember(page.publishedAt) {
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(page.publishedAt))
    }
    else -> page.outlet
}

@Composable
private fun AskSourceLink(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = Fiordo.minTouch)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
    ) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
        )
    }
}

/** Una acción del menú de IA: pastilla de 48 dp con el texto a la izquierda y el icono a la derecha, en una línea. */
@Composable
private fun AiMenuPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    muted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (muted) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Texto a la izquierda e icono a la derecha, hacia el botón de IA (petición de Saúl, 1.7.1)
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Quita del principio del cuerpo el titular si el extractor lo repite (como «# Titular» o como
 * primera línea igual al título), para no enseñarlo dos veces debajo de la cabecera.
 */
/** Cuerpo del artículo por párrafos, con la frase y la palabra que suenan resaltadas. */
private fun androidx.compose.foundation.lazy.LazyListScope.readAlongItems(
    paragraphs: List<String>,
    imageLocalPath: String?,
    playback: dev.cpsaul.noticias.learning.audio.PlaybackUiState,
    onActiveSentenceTop: (sentenceId: String, topPx: Int) -> Unit
) {
    item(key = "read_along_image") {
        dev.cpsaul.noticias.ui.components.ArticlePhoto(imageLocalPath)
    }
    items(paragraphs.size, key = { "ra_$it" }) { idx ->
        ReadAlongParagraph(
            text = paragraphs[idx],
            playback = playback,
            paragraphIndex = idx,
            onActiveSentenceTop = onActiveSentenceTop
        )
    }
}

/** Los párrafos que se leen en voz alta (los mismos índices que usa el audio). */
private fun readAlongParagraphsOf(markdown: String): List<String> =
    if (markdown.isBlank()) emptyList()
    else dev.cpsaul.noticias.learning.engine.VariantChunker.splitParagraphs(
        contentMarkdown = markdown,
        fallbackTitle = "",
        limit = Int.MAX_VALUE
    ).filter { it.isNotBlank() }

/** Notas bajo el párrafo: las de verificadores y las de «Puntos discutibles», con su bloque del texto. */
private suspend fun articleNotesOf(
    body: ReaderBodies.Body,
    points: List<dev.cpsaul.noticias.ai.DebatablePoint>,
    matches: List<dev.cpsaul.noticias.domain.engine.ClaimReviewEntry>
): List<dev.cpsaul.noticias.ai.ArticleNote> {
    if (points.isEmpty() && matches.isEmpty()) return emptyList()
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val hits = matches.map { entry ->
            dev.cpsaul.noticias.ai.VerifierHit(
                publisher = entry.publisherName,
                url = entry.reviewUrl,
                verdict = entry.ratingLabel.trim().takeIf {
                    it.isNotBlank() && it !in dev.cpsaul.noticias.data.factcheck.FactCheckMatch.NO_VERDICT_LABELS
                },
                articleSentence = dev.cpsaul.noticias.domain.engine.ClaimReviewMatcher
                    .bestMatchingSentence(entry.claimText, body.markdown)
            )
        }
        dev.cpsaul.noticias.ai.ArticleNotesBuilder.build(blocks = body.blocks, points = points, verifiers = hits)
    }
}

/** Ficha de medios (datos escritos a mano): se lee del disco una vez, fuera del hilo de la interfaz. */
private object OutletProfilesCache {
    @Volatile
    var loaded: List<dev.cpsaul.noticias.domain.engine.OutletProfile>? = null
        private set

    suspend fun load(context: android.content.Context): List<dev.cpsaul.noticias.domain.engine.OutletProfile> =
        loaded ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                context.assets.open(dev.cpsaul.noticias.domain.engine.OutletProfiles.ASSET_PATH).bufferedReader()
                    .use { it.readText() }
                    .let(dev.cpsaul.noticias.domain.engine.OutletProfiles::parse)
            }.getOrNull()?.also { loaded = it }.orEmpty()
        }
}

/** Zona cómoda de la pantalla para la frase que suena: ni pegada arriba ni tapada por el minirreproductor. */
private const val READ_ALONG_MIN_FRACTION = 0.12f
private const val READ_ALONG_MAX_FRACTION = 0.55f
private const val READ_ALONG_TARGET_FRACTION = 0.3f

/**
 * Desplaza la lista para que la frase que suena quede hacia un tercio de la pantalla.
 * Si el párrafo no está a la vista, salta a él contando desde cualquier párrafo leído que sí se vea.
 * Si el usuario está arrastrando la lista, o se ha ido lejos del texto, no se le mueve.
 */
private suspend fun followReadAlong(
    state: androidx.compose.foundation.lazy.LazyListState,
    paragraph: Int,
    sentenceTopPx: Int?
) {
    if (state.isScrollInProgress) return
    val info = state.layoutInfo
    val viewport = info.viewportSize.height
    if (viewport <= 0) return
    val target = info.visibleItemsInfo.firstOrNull { it.key == "ra_$paragraph" }
    if (target != null) {
        val y = target.offset + (sentenceTopPx ?: 0)
        if (y < viewport * READ_ALONG_MIN_FRACTION || y > viewport * READ_ALONG_MAX_FRACTION) {
            state.animateScrollBy(y - viewport * READ_ALONG_TARGET_FRACTION)
        }
        return
    }
    val anchor = info.visibleItemsInfo.firstNotNullOfOrNull { item ->
        when (val key = item.key) {
            "read_along_image" -> item.index to -1
            is String -> key.removePrefix("ra_").takeIf { key.startsWith("ra_") }?.toIntOrNull()?.let { item.index to it }
            else -> null
        }
    } ?: return
    val index = anchor.first + (paragraph - anchor.second)
    if (index in 0 until info.totalItemsCount) state.animateScrollToItem(index)
}

/** Líneas de texto (antetítulos) que puede haber antes del titular repetido. */
private const val MAX_LINES_BEFORE_REPEATED_TITLE = 3

/** Un antetítulo es corto («Tirol», «Wien · Politik»); una línea más larga ya es el texto del artículo. */
private const val MAX_KICKER_LENGTH = 40

/**
 * Dónde se quedó la lectura de cada artículo, en memoria y con tope (los 60 últimos).
 * Si lo terminaste, se olvida y vuelve a abrirse por arriba.
 */
internal object ReaderPositions {
    private const val MAX_ENTRIES = 60
    private val positions = object : LinkedHashMap<String, Pair<Int, Int>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Int, Int>>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(articleId: String): Pair<Int, Int>? = positions[articleId]

    @Synchronized
    fun save(articleId: String, index: Int, offset: Int, finished: Boolean) {
        if (finished || (index == 0 && offset == 0)) positions.remove(articleId) else positions[articleId] = index to offset
    }
}

/**
 * Fracción leída del artículo (0..1) según lo que hay en pantalla. Al llegar al final vale 1.
 */
internal fun readingProgressOf(state: androidx.compose.foundation.lazy.LazyListState): Float {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val first = info.visibleItemsInfo.firstOrNull() ?: return 0f
    if (total <= 0) return 0f
    if (!state.canScrollForward) return if (state.canScrollBackward) 1f else 0f
    val insideFirst = if (first.size > 0) (-first.offset).toFloat() / first.size else 0f
    return ((first.index + insideFirst.coerceIn(0f, 1f)) / total).coerceIn(0f, 1f)
}

internal fun stripRepeatedTitle(rawMarkdown: String, title: String): String {
    // 1.13.2: sin los menús de la web que quedaron en artículos guardados antes del filtro.
    val markdown = dev.cpsaul.noticias.domain.engine.PageChromeFilter.clean(rawMarkdown)
    fun norm(text: String) = text.trim().trimStart('#').trim().trim('*', '_').trim().lowercase()
    val target = norm(title)
    if (target.isBlank()) return markdown
    val lines = markdown.lines()
    // Se mira en las primeras líneas de texto (saltando imágenes y líneas vacías): el titular repetido
    // suele ir detrás de la foto y a veces de un antetítulo corto como «Tirol».
    var i = 0
    var textLinesSeen = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank() || line.trimStart().startsWith("![")) {
            i++
            continue
        }
        if (norm(line) == target) break
        textLinesSeen++
        if (textLinesSeen >= MAX_LINES_BEFORE_REPEATED_TITLE || norm(line).length > MAX_KICKER_LENGTH) return markdown
        i++
    }
    if (i >= lines.size) return markdown
    // Con el titular se va también la línea vacía que lo separaba del párrafo siguiente.
    val next = if (i + 1 < lines.size && lines[i + 1].isBlank()) i + 2 else i + 1
    return (lines.subList(0, i) + lines.subList(next, lines.size)).joinToString("\n").trimStart('\n')
}

/** Etiquetas de test de «Buscar en el artículo» y del botón «Aa» del lector. */
const val READER_FIND_TAG = "reader_find"
const val READER_FIND_FIELD_TAG = "reader_find_field"
const val READER_FIND_COUNT_TAG = "reader_find_count"
const val READER_DISPLAY_TAG = "reader_display"

/**
 * Barra de «Buscar en el artículo» (1.21.0): ocupa el sitio de la barra del lector. Cerrar, el campo,
 * «3 de 12» y anterior y siguiente; «Buscar» en el teclado salta a la siguiente coincidencia.
 */
@Composable
private fun ReaderFindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    total: Int,
    current: Int,
    onStep: (Int) -> Unit,
    onClose: () -> Unit
) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val searching = query.trim().length >= dev.cpsaul.noticias.domain.engine.ReaderFind.MIN_QUERY
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.reader_find_close)
                )
            }
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onStep(1) }),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Fiordo.minTouch)
                    .focusRequester(focus)
                    .testTag(READER_FIND_FIELD_TAG),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = Fiordo.minTouch)) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.reader_find_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                }
            )
            if (searching) {
                Text(
                    text = if (total > 0) {
                        stringResource(R.string.reader_find_count, current + 1, total)
                    } else {
                        stringResource(R.string.reader_find_none)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .testTag(READER_FIND_COUNT_TAG)
                        // TalkBack dice «3 de 12» o «Sin resultados» al cambiar, sin tener que buscarlo.
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                )
            }
            IconButton(onClick = { onStep(-1) }, enabled = total > 1) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.reader_find_prev)
                )
            }
            IconButton(onClick = { onStep(1) }, enabled = total > 1) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.reader_find_next)
                )
            }
        }
    }
}

/**
 * «Aa» del lector (1.21.0): el tamaño del texto y el tema (Sistema, Claro u Oscuro) sin salir del
 * artículo. Son los mismos ajustes que en Ajustes › Apariencia; aquí no hay nada más.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderDisplaySheet(
    textScale: Float,
    themeMode: dev.cpsaul.noticias.data.local.ThemeMode,
    onSetTextScale: ((Float) -> Unit)?,
    onSetThemeMode: ((dev.cpsaul.noticias.data.local.ThemeMode) -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Fiordo.gutter)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
        ) {
            Text(
                text = stringResource(R.string.reader_display_title),
                style = FiordoText.screenTitle,
                modifier = Modifier.semantics { heading() }
            )
            if (onSetTextScale != null) {
                Text(
                    text = stringResource(R.string.settings_reader_text_size),
                    style = FiordoText.sectionLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val scales = dev.cpsaul.noticias.data.local.AppPreferences.READER_TEXT_SCALES
                    scales.forEachIndexed { idx, scale ->
                        SegmentedButton(
                            selected = kotlin.math.abs(textScale - scale) < 0.01f,
                            onClick = { onSetTextScale(scale) },
                            shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(idx, scales.size),
                            icon = {}
                        ) {
                            Text(stringResource(R.string.settings_reader_text_size_percent, (scale * 100).toInt()), maxLines = 1)
                        }
                    }
                }
            }
            if (onSetThemeMode != null) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = FiordoText.sectionLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = listOf(
                        dev.cpsaul.noticias.data.local.ThemeMode.SYSTEM to R.string.settings_theme_system,
                        dev.cpsaul.noticias.data.local.ThemeMode.LIGHT to R.string.settings_theme_light,
                        dev.cpsaul.noticias.data.local.ThemeMode.DARK to R.string.settings_theme_dark
                    )
                    modes.forEachIndexed { idx, (mode, label) ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(idx, modes.size),
                            icon = {}
                        ) {
                            Text(stringResource(label), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
