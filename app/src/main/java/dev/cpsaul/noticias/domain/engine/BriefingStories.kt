package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * Historia de la Edición: un artículo principal y, si otros medios cuentan lo mismo,
 * un artículo por cada una de esas otras fuentes.
 */
data class BriefingStory(
    val lead: ArticleEntity,
    val related: List<ArticleEntity> = emptyList(),
    /**
     * Artículos de la historia que su medio tiene arriba en el feed, con su puesto (0 = el primero).
     * Ver [FeedProminence]. Vacío si ningún medio da esa señal.
     */
    val prominentRanks: Map<String, Int> = emptyMap()
) {
    val articles: List<ArticleEntity> get() = listOf(lead) + related
    val sourceCount: Int get() = articles.map { it.feedId }.distinct().size
    val isMultiSource: Boolean get() = sourceCount >= 2
}

/**
 * Arma la Edición por historias en vez de por artículos sueltos, reutilizando los grupos
 * de [VisualStoryClusterer] (TF-IDF sobre título y entradilla, sin IA y en el dispositivo).
 *
 * - Cada grupo aporta un solo candidato, así la misma noticia no ocupa dos huecos.
 * - Las historias que cubren varios medios reciben un pequeño empujón en la selección.
 * - Los artículos fuera de cualquier grupo cuentan como historias de una sola fuente.
 * - 1.31.0: si un medio la tiene arriba en su feed (solo los feeds con orden editorial, ver
 *   [FeedProminence]), sube un poco: el mejor puesto entre sus artículos, no la suma, para que
 *   pese lo que destaca cada medio sin que la historia de un medio con varios feeds se dispare.
 */
object BriefingStoryBuilder {

    /** Empujón por cada fuente adicional (en las mismas unidades que la puntuación: ms). */
    internal const val EXTRA_SOURCE_BONUS = 30L * 60_000L
    private const val MAX_BONUS_SOURCES = 4
    private const val UNREAD_STORY_BONUS = 900_000L
    const val MAX_RELATED_SOURCES = 8

    fun build(
        articles: List<ArticleEntity>,
        clusters: List<StoryCluster>,
        maxItems: Int = DailyBriefingSelector.MAX_BRIEFING_ITEMS,
        /** Puesto de cada artículo que su medio tiene arriba (de [dev.cpsaul.noticias.data.local.FeedProminenceStore]). */
        prominenceRanks: Map<String, Int> = emptyMap()
    ): List<BriefingStory> {
        if (articles.isEmpty()) return emptyList()
        val byId = articles.associateBy { it.id }
        val clusterByArticle = HashMap<String, StoryCluster>(articles.size)
        clusters.forEach { cluster ->
            cluster.articles.forEach { clusterByArticle.putIfAbsent(it.id, cluster) }
        }

        // Un candidato por historia: el artículo más completo y reciente de su grupo. No depende de
        // si está leído, para que la tarjeta no cambie de titular al volver de leerla.
        val storyOf = LinkedHashMap<String, Pair<ArticleEntity, List<ArticleEntity>>>()
        for (article in articles) {
            val cluster = clusterByArticle[article.id]
            val key = cluster?.clusterId ?: "single-${article.id}"
            if (key in storyOf) continue
            val members = cluster?.articles?.mapNotNull { byId[it.id] }?.ifEmpty { null } ?: listOf(article)
            val lead = members.maxBy { DailyBriefingSelector.baseScore(it) }
            storyOf[key] = lead to members
        }

        val membersByLead = storyOf.values.associate { (lead, members) -> lead.id to members }
        val boosted = storyOf.values.map { (lead, members) ->
            val extraSources = (members.map { it.feedId }.distinct().size - 1).coerceIn(0, MAX_BONUS_SOURCES)
            val unreadBonus = if (members.any { !it.isRead }) UNREAD_STORY_BONUS else 0L
            val bestRank = members.mapNotNull { prominenceRanks[it.id] }.minOrNull()
            lead to DailyBriefingSelector.baseScore(lead) + unreadBonus + extraSources * EXTRA_SOURCE_BONUS +
                FeedProminence.bonusForRank(bestRank)
        }
        val ranked = boosted.sortedByDescending { it.second }.map { it.first }
        val selected = DailyBriefingSelector.selectRanked(ranked, maxItems)

        return selected.map { lead ->
            val related = relatedSources(lead, membersByLead[lead.id].orEmpty())
            val shownRanks = (listOf(lead) + related).mapNotNull { a -> prominenceRanks[a.id]?.let { a.id to it } }.toMap()
            BriefingStory(lead = lead, related = related, prominentRanks = shownRanks)
        }
    }

    /** Un artículo (el más reciente) por cada otra fuente del grupo. */
    internal fun relatedSources(lead: ArticleEntity, members: List<ArticleEntity>): List<ArticleEntity> =
        members.asSequence()
            .filter { it.id != lead.id && it.feedId != lead.feedId }
            .sortedByDescending { it.publishedAt }
            .distinctBy { it.feedId }
            .take(MAX_RELATED_SOURCES)
            .toList()
}
