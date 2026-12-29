package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** «Contexto» (2.9.0): la app pone las noticias, las fechas y los enlaces; la IA solo resume con cita. */
class TopicTimelineTest {

    private fun article(id: String, day: String, title: String, body: String, host: String = "$id.example") = ArticleEntity(
        id = id, feedId = host, title = title, contentMarkdown = body, url = "https://$host/$id",
        publishedAt = Instant.parse("${day}T10:00:00Z").toEpochMilli()
    )

    private val current = article(
        "hoy", "2026-12-20", "El Congreso vota la ley de vivienda",
        "El Congreso votará mañana la ley de vivienda. La ley de vivienda limita el precio del alquiler en las zonas tensionadas."
    )
    private val october = article(
        "oct", "2026-10-02", "El Gobierno presenta la ley de vivienda",
        "El Gobierno presentó este viernes la ley de vivienda, que limitará el alquiler en las ciudades con precios altos."
    )
    private val november = article(
        "nov", "2026-11-11", "Los caseros rechazan la ley de vivienda",
        "Las asociaciones de propietarios rechazaron la ley de vivienda y anunciaron un recurso ante los tribunales."
    )

    private fun select(vararg found: ArticleEntity) = TopicTimelineBuilder.select(current, found.toList(), { it.id }, ZoneOffset.UTC)

    @Test
    fun storiesGoFromOldestToNewestWithTheOpenOneMarked() {
        val entries = select(november, october)
        assertEquals(listOf("oct", "nov", "hoy"), entries.map { it.article.id })
        assertEquals(listOf(1, 2, 3), entries.map { it.number })
        assertEquals(listOf(false, false, true), entries.map { it.isCurrent })
    }

    @Test
    fun sameDaySameUrlUndatedAndRepeatedStoriesAreLeftOut() {
        val sameDay = article("otro", "2026-12-20", "La ley de vivienda, a votación", "x")
        val sameUrl = october.copy(id = "copia")
        val undated = october.copy(id = "sin", url = "https://sin.example/1", publishedAt = 0L)
        val sameOutletDay = article("oct2", "2026-10-02", "Claves de la ley", "x", host = "oct.example")
        assertEquals(listOf("oct", "hoy"), select(sameDay, october, sameUrl, undated, sameOutletDay).map { it.article.id })
        assertTrue(select(sameDay).isEmpty())
    }

    @Test
    fun manyStoriesAreSpreadOverTimeAndKeepTheFirst() {
        val many = (1..25).map { article("n$it", "2026-11-%02d".format(it), "Noticia $it de vivienda", "x") }
        val entries = TopicTimelineBuilder.select(current, many, { it.id }, ZoneOffset.UTC)
        assertEquals(TopicTimelineBuilder.MAX_ENTRIES, entries.size)
        assertEquals("n1", entries.first().article.id)
        assertEquals("hoy", entries.last().article.id)
        assertEquals("n25", entries[entries.size - 2].article.id)
    }

    private fun answer(n: Int, text: String, quote: String, same: Boolean = true) =
        """{"noticia": $n, "mismo_tema": $same, "texto": "$text", "cita": "$quote"}"""
    private fun parse(vararg items: String) = TopicTimelineBuilder.parse("""{"hitos": [${items.joinToString(",")}]}""", select(october, november), "es")!!

    @Test
    fun aSentenceIsShownOnlyWithItsQuoteInThatStory() {
        val timeline = parse(
            answer(1, "El Gobierno presentó la ley de vivienda, que limitará el alquiler.", "El Gobierno presentó este viernes la ley de vivienda"),
            // Cita de otra noticia.
            answer(2, "El Gobierno presentó la ley de vivienda.", "El Gobierno presentó este viernes la ley de vivienda"),
            // Cita real, frase con un dato de memoria.
            answer(3, "El Congreso votará la ley de vivienda, aprobada en 2023 por Pedro Sánchez.", "El Congreso votará mañana la ley de vivienda")
        )
        assertEquals("El Gobierno presentó la ley de vivienda, que limitará el alquiler.", timeline.entries[0].sentence)
        assertNull(timeline.entries[1].sentence)
        assertNull(timeline.entries[1].quote)
        assertNull(timeline.entries[2].sentence)
        assertEquals(2, timeline.dropped)
        assertEquals(3, timeline.entries.size)
    }

    @Test
    fun otherTopicsLeaveButTheOpenStoryNeverDoes() {
        val timeline = parse(answer(1, "", "", same = false), answer(3, "", "", same = false))
        assertEquals(listOf("nov", "hoy"), timeline.entries.map { it.article.id })
        assertEquals(listOf(1, 2), timeline.entries.map { it.number })
    }

    /** La IA no puede añadir noticias: un número que no existe no sale en ninguna parte. */
    @Test
    fun theAiCannotAddStories() {
        val timeline = parse(answer(7, "En 2019 se aprobó otra ley.", "una cita que nadie ha escrito nunca"))
        assertEquals(3, timeline.entries.size)
        assertTrue(timeline.entries.all { it.sentence == null })
        assertNull(TopicTimelineBuilder.parse("Antecedentes: …", select(october), "es"))
    }

    @Test
    fun topicTermsAreTheWordsTheStoryRepeats() {
        val terms = TopicTimelineBuilder.topicTerms(current)
        assertEquals(3, terms.size)
        assertTrue(terms.toString(), "vivienda" in terms)
        val german = article(
            "de", "2026-12-20", "Regierung beschließt neues Klimagesetz im Nationalrat",
            "Das Klimagesetz kommt. Der Nationalrat hat das Klimagesetz beschlossen. Im Nationalrat stimmte die Opposition dagegen."
        )
        assertEquals(setOf("klimagesetz", "nationalrat"), TopicTimelineBuilder.topicTerms(german).take(2).toSet())
    }
}
