package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity

/**
 * Historia de la Edición: un artículo principal y, si otros medios cuentan lo mismo,
 * un artículo por cada una de esas otras fuentes.
 */
data class BriefingStory(
    val lead: ArticleEntity,
    val related: List<ArticleEntity> = emptyList()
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
        maxItems: Int = DailyBriefingSelector.MAX_BRIEFING_ITEMS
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
            lead to DailyBriefingSelector.baseScore(lead) + unreadBonus + extraSources * EXTRA_SOURCE_BONUS
        }
        val ranked = boosted.sortedByDescending { it.second }.map { it.first }
        val selected = DailyBriefingSelector.selectRanked(ranked, maxItems)

        return selected.map { lead ->
            BriefingStory(lead = lead, related = relatedSources(lead, membersByLead[lead.id].orEmpty()))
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
