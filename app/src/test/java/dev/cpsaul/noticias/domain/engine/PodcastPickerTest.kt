package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PodcastPickerTest {
    private val detect: (String) -> String = { text -> text.substringAfter("[").substringBefore("]") }

    private fun article(id: String, lang: String, read: Boolean = false) = ArticleEntity(
        id = id, feedId = "f", title = "[$lang] $id", contentMarkdown = "", url = "https://e.org/$id", publishedAt = 0L, isRead = read
    )

    private fun ids(list: List<ArticleEntity>) = list.map { it.id }

    @Test
    fun soloEnElIdiomaDelMovilYPrimeroLasNoLeidas() {
        val list = listOf(article("a", "es", read = true), article("b", "de"), article("c", "es"), article("d", "unknown"), article("e", "es"))
        assertEquals(listOf("c", "e", "a"), ids(PodcastPicker.fromList(list, "es", detectLang = detect)))
        assertEquals(listOf("c"), ids(PodcastPicker.fromList(list, "es", max = 1, detectLang = detect)))
    }

    @Test
    fun conElMovilEnUnIdiomaQueNoSeReconoceEntraLoDesconocido() {
        val list = listOf(article("a", "es"), article("b", "unknown"))
        assertEquals(listOf("b"), ids(PodcastPicker.fromList(list, "it", detectLang = detect)))
    }

    @Test
    fun deUnaHistoriaEnAlemanSeLeeElMedioEnEspanol() {
        val stories = listOf(
            BriefingStory(article("de1", "de"), listOf(article("es1", "es"))),
            BriefingStory(article("de2", "de")),
            BriefingStory(article("es3", "es"))
        )
        assertEquals(listOf("es1", "es3"), ids(PodcastPicker.fromStories(stories, "es", detectLang = detect)))
    }
}
