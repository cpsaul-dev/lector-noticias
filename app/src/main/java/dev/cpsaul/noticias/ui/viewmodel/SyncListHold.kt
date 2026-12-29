package dev.cpsaul.noticias.ui.viewmodel

import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * Qué artículos enseñan las listas mientras se sincroniza (2.5.3). Cada fuente que terminaba metía los suyos
 * al momento, y Portada y las categorías se recolocaban cada medio segundo. Ahora se quedan los que había,
 * al día en lo demás (leído, guardado, foto, borrado), y los nuevos entran juntos al acabar o, si la
 * sincronización se alarga, cada [maxHoldMs].
 */
internal class SyncListHold(private val maxHoldMs: Long = 8_000L) {
    data class Listed(val articles: List<ArticleEntity>, /** Hay cambios esperando. */ val isHeld: Boolean)

    private var shown: List<ArticleEntity> = emptyList()
    private var holdingSince: Long? = null

    fun pick(articles: List<ArticleEntity>, syncing: Boolean, now: Long): Listed {
        if (!syncing || shown.isEmpty()) return release(articles, null)
        val since = holdingSince ?: now.also { holdingSince = it }
        if (now - since >= maxHoldMs) return release(articles, now)
        if (articles !== shown) {
            val fresh = articles.associateBy { it.id }
            val updated = shown.mapNotNull { fresh[it.id] }
            // Mismos datos, misma lista: así no se rehace la Portada.
            if (updated != shown) shown = updated
        }
        return Listed(shown, isHeld = true)
    }

    private fun release(articles: List<ArticleEntity>, since: Long?): Listed {
        shown = articles
        holdingSince = since
        return Listed(articles, isHeld = false)
    }
}
