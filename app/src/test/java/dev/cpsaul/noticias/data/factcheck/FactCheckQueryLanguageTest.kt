package dev.cpsaul.noticias.data.factcheck

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class FactCheckQueryLanguageTest {

    private fun art(title: String, body: String) =
        ArticleEntity(id = "a", feedId = "f", title = title, contentMarkdown = body, url = "https://orf.at/1", publishedAt = 1L)

    @Test
    fun googleIsAskedInTheArticlesLanguageNotTheApps() {
        val german = art("Regierung einigt sich auf das Budget", "Die Regierung und die Opposition haben sich auf das Budget für das nächste Jahr geeinigt, sagte der Kanzler.")
        assertEquals("de", FactCheckRepository.queryLanguage(german, appLanguage = "es"))
    }

    @Test
    fun unknownLanguageFallsBackToTheApp() {
        assertEquals("es", FactCheckRepository.queryLanguage(art("OK", "1 2 3"), appLanguage = "es"))
    }
}
