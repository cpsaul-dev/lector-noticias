package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortadaPodcastTest {
    private val phrases = PodcastPhrases(
        intro = "Portada de D'Voile.",
        storyHeader = "Historia %1\$d de %2\$d, de %3\$s.",
        storyHeaderNoSource = "Historia %1\$d de %2\$d.",
        outro = "Eso es todo."
    )
    private val detect: (String) -> String = { if (it.contains("Regierung")) "de" else "unknown" }

    @Test
    fun eachStoryIsReadInItsOwnLanguageWithAppLinksInBetween() {
        val lines = PortadaPodcast.build(
            listOf(
                PodcastStory("Regierung einigt sich auf Budget", "Die Regierung hat sich geeinigt. Das Budget steht. Mehr folgt.", "Der Standard"),
                PodcastStory("El Gobierno aprueba el presupuesto", "", "")
            ),
            appLang = "es",
            phrases = phrases,
            detectLang = detect
        )
        assertEquals(listOf("intro", "s0-h", "s0-t", "s0-x", "s1-h", "s1-t", "outro"), lines.map { it.id })
        assertEquals("Historia 1 de 2, de Der Standard.", lines[1].text)
        assertEquals("de", lines[2].lang)
        assertEquals("Die Regierung hat sich geeinigt. Das Budget steht.", lines[3].text)
        assertEquals("Historia 2 de 2.", lines[4].text)
        assertEquals("es", lines[5].lang)
        assertEquals(4, PortadaPodcast.nextStoryStart(lines, 2))
        // La última historia no tiene siguiente: «Siguiente» para.
        assertEquals(null, PortadaPodcast.nextStoryStart(lines, 5))
    }

    @Test
    fun leadDropsMarkdownLinksAndTheRepeatedTitle() {
        val text = "## Titular\n\n**Primera** frase con [enlace](https://x.example/a). Segunda frase https://x.example. Tercera."
        assertEquals("Primera frase con enlace. Segunda frase.", PortadaPodcast.lead(text, "Titular"))
    }

    @Test
    fun longTextIsCutOnAWord() {
        val long = "Palabra ".repeat(200).trim() + "."
        val lead = PortadaPodcast.lead(long, "")
        assertTrue(lead.length <= 421)
        assertTrue(lead.endsWith("…"))
    }

    @Test
    fun noStoriesNoAudio() {
        assertTrue(PortadaPodcast.build(emptyList(), "es", phrases, detect).isEmpty())
    }

    @Test
    fun anteriorVuelveAlPrincipioDeLaNoticiaYLuegoALaDeAntes() {
        fun line(id: String, story: Int) = PodcastLine(id, id, "es", story)
        val lines = listOf(
            line("intro", -1), line("s0-h", 0), line("s0-t", 0), line("s0-x", 0), line("s1-h", 1), line("s1-t", 1), line("s1-x", 1), line("outro", -1)
        )
        assertEquals(4, PortadaPodcast.previousStoryStart(lines, 6))
        assertEquals(1, PortadaPodcast.previousStoryStart(lines, 4))
        assertEquals(0, PortadaPodcast.previousStoryStart(lines, 1))
    }
}
