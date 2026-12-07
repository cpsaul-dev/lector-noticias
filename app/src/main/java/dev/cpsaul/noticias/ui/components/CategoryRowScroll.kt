package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState

/**
 * Cuánto hay que desplazar una fila para que el elemento quede centrado en la parte visible.
 * Positivo = hacia el final. La fila recorta el valor en los extremos (`scrollBy` no pasa de ahí),
 * así la primera y la última categoría quedan pegadas al borde en vez de centradas.
 */
internal fun centerScrollDelta(
    itemOffset: Int,
    itemSize: Int,
    viewportStart: Int,
    viewportEnd: Int
): Float {
    val itemCenter = itemOffset + itemSize / 2f
    val viewportCenter = (viewportStart + viewportEnd) / 2f
    return itemCenter - viewportCenter
}

/** Lleva el elemento [index] al centro de la fila (o lo más cerca que permitan los bordes). */
internal suspend fun LazyListState.centerOnItem(index: Int, animate: Boolean) {
    if (index < 0) return
    if (layoutInfo.totalItemsCount == 0) return
    val target = index.coerceAtMost(layoutInfo.totalItemsCount - 1)
    if (layoutInfo.visibleItemsInfo.none { it.index == target }) {
        // Fuera de la pantalla: primero se trae a la vista y luego se centra.
        scrollToItem(target)
    }
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == target } ?: return
    val delta = centerScrollDelta(item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset)
    if (delta == 0f) return
    if (animate) animateScrollBy(delta) else scrollBy(delta)
}
