package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity

/** De dónde salen las noticias del pódcast: Portada o una categoría de Artículos (null = «Todas»). */
data class PodcastPlace(val isPortada: Boolean, val category: String? = null) {
    companion object {
        val PORTADA = PodcastPlace(isPortada = true)
    }
}

/**
 * Qué noticias entran en el pódcast (2.11.0): solo las que están en el idioma del móvil, primero las
 * que no has leído y, dentro de cada grupo, en el orden de la pantalla. Sin IA y sin traducir nada.
 */
object PodcastPicker {
    const val MAX_NEWS = 10

    /** Idiomas que sabe reconocer el detector: con el móvil en otro, entra lo que no reconoce. */
    private val DETECTABLE = setOf("es", "de", "en", "fr")

    fun fromList(
        articles: List<ArticleEntity>,
        appLang: String,
        max: Int = MAX_NEWS,
        detectLang: (String) -> String
    ): List<ArticleEntity> {
        val (read, unread) = articles.partition { it.isRead }
        return (unread + read).asSequence().filter { inLanguage(it, appLang, detectLang) }.take(max).toList()
    }

    /** De cada historia de Portada, el artículo que se ve o, si está en otro idioma, uno de los demás medios. */
    fun fromStories(
        stories: List<BriefingStory>,
        appLang: String,
        max: Int = MAX_NEWS,
        detectLang: (String) -> String
    ): List<ArticleEntity> {
        val picked = stories.mapNotNull { story -> story.articles.firstOrNull { inLanguage(it, appLang, detectLang) } }
        return picked.sortedBy { it.isRead }.take(max)
    }

    private fun inLanguage(article: ArticleEntity, appLang: String, detectLang: (String) -> String): Boolean {
        // El idioma, con titular y texto juntos: un titular solo es corto para saberlo.
        val detected = detectLang("${article.title} ${article.contentMarkdown}")
        return detected == appLang || (detected == "unknown" && appLang !in DETECTABLE)
    }
}
