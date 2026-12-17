package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.ai.PieceKind
import dev.cpsaul.noticias.ai.PieceKindDetector
import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * Qué artículos entran en la Portada (1.21.1). Lo usan la app y el resumen diario en notificación,
 * para que los dos enseñen las mismas historias: sin recetas (tienen su categoría en Artículos) y
 * sin opinión (va en su sección de Artículos desde la 1.19.0).
 */
object PortadaSelection {

    data class Split(
        /** Noticias que pueden ir en Portada, en el mismo orden que llegaron. */
        val news: List<ArticleEntity>,
        /** Artículos de opinión (columna, tribuna, editorial…), sin contar recetas. */
        val opinionIds: Set<String>
    )

    fun split(articles: List<ArticleEntity>, recipeFeedIds: Set<String>): Split {
        val opinionIds = articles.asSequence()
            .filter { it.feedId !in recipeFeedIds }
            .filter { PieceKindDetector.detect(it) == PieceKind.OPINION }
            .map { it.id }
            .toSet()
        val news = articles.filterNot { it.feedId in recipeFeedIds || it.id in opinionIds }
        return Split(news, opinionIds)
    }
}
