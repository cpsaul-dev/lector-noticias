package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Cómo se reparte la pantalla (1.41.0, diseño «Una sola fila arriba»). En un móvil en vertical es siempre
 * [Phone]: píldora abajo y una columna. El lector va siempre a pantalla completa.
 */
data class AdaptiveLayout(
    /** Móvil tumbado: Portada, Artículos y Aprender en un carril, porque de alto no sobra nada. */
    val useRail: Boolean = false,
    /** Tablet y plegable abierto: Portada, cada categoría y Aprender en una fila arriba. */
    val topTabs: Boolean = false,
    /** La fila de pestañas va debajo del logo y los iconos porque a su lado no cabe. */
    val stackedTopBar: Boolean = false,
    /** Aprender en dos partes: el camino a la izquierda y el paso elegido a la derecha. */
    val learnTwoPane: Boolean = false,
    /** Columnas de noticias. */
    val newsColumns: Int = 1
) {
    /** Portada compuesta: la principal en el centro y dos noticias a cada lado. */
    val composedFront: Boolean get() = topTabs && newsColumns >= 3

    /** Margen a los lados del contenido. */
    val pageMargin: Dp get() = if (topTabs && !stackedTopBar) 40.dp else if (topTabs) 32.dp else 0.dp

    companion object {
        val Phone = AdaptiveLayout()
    }
}

/** Ancho máximo de una pantalla de una sola columna (Perfil, Ajustes, prácticas…). */
val SINGLE_COLUMN_MAX_WIDTH = 720.dp

/** Ancho máximo del artículo: en horizontal sobra sitio a los lados y la columna crece. */
fun readerMaxWidth(widthDp: Int, heightDp: Int): Dp = if (widthDp > heightDp) 820.dp else 680.dp

/** Ancho máximo del camino de Aprender. */
val LEARN_MAX_WIDTH = 600.dp

private const val WIDTH_MEDIUM = 600
private const val WIDTH_LEARN_TWO_PANE = 720
private const val WIDTH_EXPANDED = 840
private const val WIDTH_ONE_ROW_BAR = 1000
private const val WIDTH_FOUR_COLUMNS = 1100
private const val HEIGHT_MEDIUM = 480
private const val RAIL_WIDTH = 80

/**
 * Reparto según el tamaño de la ventana (los cortes de WindowSizeClass: 600 y 840 dp de ancho, 480 de
 * alto), no según el aparato: vale igual para tablet, plegable y pantalla dividida.
 */
fun adaptiveLayoutFor(widthDp: Int, heightDp: Int): AdaptiveLayout {
    if (widthDp < WIDTH_MEDIUM) return AdaptiveLayout.Phone
    if (heightDp < HEIGHT_MEDIUM) {
        return AdaptiveLayout(useRail = true, newsColumns = if (widthDp - RAIL_WIDTH >= WIDTH_MEDIUM) 2 else 1)
    }
    return AdaptiveLayout(
        topTabs = true,
        stackedTopBar = widthDp < WIDTH_ONE_ROW_BAR,
        learnTwoPane = widthDp >= WIDTH_LEARN_TWO_PANE,
        newsColumns = when {
            widthDp >= WIDTH_FOUR_COLUMNS -> 4
            widthDp >= WIDTH_EXPANDED -> 3
            else -> 2
        }
    )
}

@Composable
fun rememberAdaptiveLayout(): AdaptiveLayout {
    val configuration = LocalConfiguration.current
    return remember(configuration.screenWidthDp, configuration.screenHeightDp) {
        adaptiveLayoutFor(widthDp = configuration.screenWidthDp, heightDp = configuration.screenHeightDp)
    }
}

/** Reparto de la pantalla para las listas; sin nadie que lo ponga (pruebas de una pantalla suelta), móvil. */
val LocalAdaptiveLayout = staticCompositionLocalOf { AdaptiveLayout.Phone }

/** Lo que se puede poner en una [NewsList]: elementos a todo lo ancho y noticias, que van en columnas. */
interface NewsListScope {
    fun wide(key: Any? = null, content: @Composable () -> Unit)
    fun <T> news(items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit)

    /** Una noticia que ocupa [columns] columnas (todas si no hay tantas). */
    fun lead(key: Any, columns: Int, content: @Composable () -> Unit)
}

/**
 * Lista de noticias: `LazyColumn` con una columna (el móvil, como siempre) y cuadrícula con más. El
 * número de cada elemento es el mismo en las dos, así que al girar la pantalla la lista sigue donde estaba.
 */
@Composable
internal fun NewsList(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    columns: Int = LocalAdaptiveLayout.current.newsColumns,
    /** Hueco entre columnas. */
    columnGap: Dp = 0.dp,
    content: NewsListScope.() -> Unit
) {
    val position = rememberSaveable(saver = NewsListPosition.Saver) { NewsListPosition(0, 0) }
    remember(columns) { position.use(grid = columns > 1) }
    if (columns <= 1) {
        LazyColumn(
            state = position.list,
            modifier = modifier,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) { ColumnNews(this).content() }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = position.grid,
            modifier = modifier,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(columnGap)
        ) { GridNews(this).content() }
    }
}

private class ColumnNews(private val scope: LazyListScope) : NewsListScope {
    override fun wide(key: Any?, content: @Composable () -> Unit) = scope.item(key = key) { content() }
    override fun <T> news(items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit) =
        scope.items(items, key = key, contentType = { "article_row" }) { content(it) }
    override fun lead(key: Any, columns: Int, content: @Composable () -> Unit) = scope.item(key = key) { content() }
}

private class GridNews(private val scope: LazyGridScope) : NewsListScope {
    override fun wide(key: Any?, content: @Composable () -> Unit) =
        scope.item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
    override fun <T> news(items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit) =
        scope.items(items, key = key, contentType = { "article_row" }) { content(it) }
    override fun lead(key: Any, columns: Int, content: @Composable () -> Unit) =
        scope.item(key = key, span = { GridItemSpan(columns.coerceAtMost(maxLineSpan)) }) { content() }
}

/** Dónde está la lista, compartido entre la columna y la cuadrícula. */
private class NewsListPosition(index: Int, offset: Int) {
    val list = LazyListState(index, offset)
    val grid = LazyGridState(index, offset)
    private var usesGrid: Boolean? = null

    fun use(grid: Boolean): Boolean {
        val before = usesGrid
        usesGrid = grid
        if (before == null || before == grid) return grid
        // La ventana cambió de ancho sin recrear la pantalla: la otra lista se coloca en el mismo sitio.
        if (grid) this.grid.requestScrollToItem(list.firstVisibleItemIndex) else list.requestScrollToItem(this.grid.firstVisibleItemIndex)
        return grid
    }

    companion object {
        val Saver = listSaver<NewsListPosition, Int>(
            save = {
                if (it.usesGrid == true) {
                    listOf(it.grid.firstVisibleItemIndex, it.grid.firstVisibleItemScrollOffset)
                } else {
                    listOf(it.list.firstVisibleItemIndex, it.list.firstVisibleItemScrollOffset)
                }
            },
            restore = { NewsListPosition(it[0], it[1]) }
        )
    }
}

/**
 * Márgenes que centran una lista en una columna de [maxWidth]. La lista sigue ocupando todo el ancho, así
 * que se desplaza también con el pulgar en el borde de la tablet; con `widthIn` esos lados no respondían.
 * El ancho se apunta al medir, antes de que la lista pida sus márgenes: vale desde el primer fotograma.
 */
internal class CenteredMargins(private val maxWidth: Dp, private val minMargin: Dp) {
    private var width by mutableStateOf(0.dp)

    val measured: Modifier = Modifier.layout { measurable, constraints ->
        width = constraints.maxWidth.toDp()
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    fun padding(top: Dp, bottom: Dp): PaddingValues = object : PaddingValues {
        private val side get() = maxOf(minMargin, (width - maxWidth) / 2 + minMargin)
        override fun calculateLeftPadding(layoutDirection: LayoutDirection) = side
        override fun calculateRightPadding(layoutDirection: LayoutDirection) = side
        override fun calculateTopPadding() = top
        override fun calculateBottomPadding() = bottom
    }
}
