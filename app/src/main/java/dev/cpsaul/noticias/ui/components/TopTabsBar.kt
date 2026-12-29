package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText

const val TOP_TABS_TAG = "top_tabs"

private val BAR_HEIGHT = 68.dp
private val TAB_HEIGHT = 52.dp

/**
 * Cabecera de la tablet (1.41.0, elegida por Saúl): en una sola fila el logo con la fecha debajo, las
 * pestañas (Portada, cada categoría y Aprender) y los iconos. Si no cabe, las pestañas bajan a una segunda
 * fila. Una raya fina separa Portada y Aprender de las categorías.
 */
@Composable
fun TopTabsBar(
    title: String,
    /** Portada, las secciones de noticias y Aprender, en ese orden. */
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onProfileClick: () -> Unit,
    profilePhoto: ByteArray?,
    profileName: String,
    modifier: Modifier = Modifier,
    isSyncing: Boolean = false,
    syncProgress: () -> Float = { 0f },
    actions: @Composable RowScope.() -> Unit = {}
) {
    val layout = LocalAdaptiveLayout.current
    // El avatar toca en 48 dp y el dibujo es menor: así queda a la par del margen.
    val endPadding = layout.pageMargin - 8.dp
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT).padding(start = layout.pageMargin, end = endPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Brand(title, isSyncing, syncProgress, modifier = if (layout.stackedTopBar) Modifier.weight(1f) else Modifier.padding(end = Fiordo.gapSmall))
            if (!layout.stackedTopBar) {
                Tabs(tabs, selectedIndex, onSelect, PaddingValues(horizontal = Fiordo.gap), Arrangement.Center, Modifier.weight(1f))
            }
            actions()
            HeaderProfileAction(
                photo = profilePhoto,
                name = profileName,
                contentDescription = stringResource(R.string.nav_profile),
                onClick = onProfileClick,
                modifier = Modifier.testTag(HEADER_PROFILE_TAG)
            )
        }
        if (layout.stackedTopBar) {
            Tabs(tabs, selectedIndex, onSelect, PaddingValues(horizontal = layout.pageMargin - TAB_PADDING), Arrangement.Start, Modifier.fillMaxWidth())
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun Brand(title: String, isSyncing: Boolean, syncProgress: () -> Float, modifier: Modifier) {
    val date = rememberHeaderDate()
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.testTag(HEADER_BRAND_TAG),
            horizontalArrangement = Arrangement.spacedBy(HEADER_MARK_GAP),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PulseMark()
            Text(
                text = title,
                style = FiordoText.masthead,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.alignByBaseline()
            )
            SyncWave(
                isSyncing = isSyncing,
                progress = syncProgress,
                modifier = Modifier.width(SYNC_WAVE_MIN_WIDTH).alignBy { it.measuredHeight },
                overhang = SYNC_WAVE_OVERHANG
            )
        }
        if (date.isNotBlank()) {
            Text(
                text = date,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = HEADER_MARK_WIDTH + HEADER_MARK_GAP).testTag(HEADER_DATE_TAG)
            )
        }
    }
}

/** Más allá de su sitio, el muelle llega hasta donde acaba la fecha, sin tocar las pestañas. */
private val SYNC_WAVE_OVERHANG = 21.dp

private val TAB_PADDING = 14.dp
private val DIVIDER_WIDTH = 1.dp
private val DIVIDER_SPACE = Fiordo.gapSmall * 2 + DIVIDER_WIDTH

/**
 * 1 si la palabra de la pestaña [index] cabe entera en la fila; baja hasta 0 en cuanto el borde la toca, así
 * que nunca se ve cortada («Tecn», «lemania»), ni quieta ni mientras la fila se mueve.
 */
private fun LazyListState.wholeWordAlpha(index: Int, startInset: Float, endInset: Float): Float {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return 1f
    val left = item.offset + startInset - info.viewportStartOffset
    val right = info.viewportEndOffset - (item.offset + item.size - endInset)
    return edgeAlpha(left, right, fade = endInset)
}

/** Opacidad de una palabra según lo que le falta a cada lado para tocar el borde (negativo: ya cortada). */
internal fun edgeAlpha(left: Float, right: Float, fade: Float): Float = (minOf(left, right) / fade).coerceIn(0f, 1f)

@Composable
private fun Tabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    contentPadding: PaddingValues,
    arrangement: Arrangement.Horizontal,
    modifier: Modifier
) {
    val rowState = rememberLazyListState()
    val selected by rememberUpdatedState(selectedIndex)
    // Con muchas categorías la fila se desliza; la elegida queda siempre a la vista.
    LaunchedEffect(rowState, tabs.size) {
        var first = true
        snapshotFlow { selected }.collect {
            rowState.centerOnItem(it, animate = !first)
            first = false
        }
    }
    // La caja da el ancho: RowGestureLock mete la fila en otra y «weight» no llegaba.
    Box(modifier = modifier) {
        RowGestureLock { rowModifier ->
            LazyRow(
                state = rowState,
                contentPadding = contentPadding,
                horizontalArrangement = arrangement,
                verticalAlignment = Alignment.CenterVertically,
                modifier = rowModifier.fillMaxWidth().height(TAB_HEIGHT).selectableGroup().testTag(TOP_TABS_TAG)
            ) {
                items(tabs.size) { index ->
                    val divided = index == 1 || index == tabs.lastIndex
                    Row(
                        modifier = Modifier.graphicsLayer {
                            // Solo palabras enteras: la que no cabe se desvanece al llegar al borde (2.5.3).
                            alpha = if (index == selected) 1f else rowState.wholeWordAlpha(
                                index = index,
                                startInset = (if (divided) TAB_PADDING + DIVIDER_SPACE else TAB_PADDING).toPx(),
                                endInset = TAB_PADDING.toPx()
                            )
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (divided) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = Fiordo.gapSmall)
                                    .width(DIVIDER_WIDTH)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                        TopTab(label = tabs[index], selected = index == selectedIndex, onClick = { onSelect(index) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TopTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = TAB_PADDING),
        contentAlignment = Alignment.Center
    ) {
        // Reserva el ancho de la negrita: al elegir una pestaña, las de al lado no se mueven.
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.alpha(0f).clearAndSetSemantics {}
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = TAB_HEIGHT - 3.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
        )
    }
}
