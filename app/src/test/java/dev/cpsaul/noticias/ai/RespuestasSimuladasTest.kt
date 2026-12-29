package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/**
 * Las cuatro funciones con respuestas de IA simuladas (2.9.0, Saúl): fieles y con trampa. Cada caso dice si
 * la frase se tiene que enseñar. Artículos y medios ficticios.
 */
class RespuestasSimuladasTest {

    private class Case(val name: String, val shown: Boolean, val run: () -> Boolean)

    private fun article(id: String, day: String, title: String, body: String) = ArticleEntity(
        id = id, feedId = id, title = title, contentMarkdown = body, url = "https://$id.example/noticia",
        publishedAt = Instant.parse("${day}T10:00:00Z").toEpochMilli()
    )

    private val open = article(
        "abierto", "2026-12-20", "El Congreso aprueba la ley de alquiler con 178 votos",
        """El Congreso de los Diputados aprobó este domingo la ley de alquiler con 178 votos a favor y 165 en contra. La norma limita la subida anual de las rentas al 3 %.

La ministra de Vivienda, Lucía Ortega, defendió que la ley protegerá a los inquilinos. El portavoz de la oposición, Tomás Rueda, anunció un recurso ante el Tribunal Constitucional.

La ley entrará en vigor el 1 de marzo de 2027. El Gobierno no ha dicho cuánto costará su aplicación."""
    )
    private val other = article(
        "otro", "2026-12-20", "Luz verde a la ley de alquiler",
        """La ley de alquiler salió adelante en el Congreso con 178 votos a favor. Los propietarios calculan que 40.000 pisos dejarán el mercado.

La asociación de inquilinos cree que el límite del 3 % llega tarde y pide más vivienda pública."""
    )
    private val german = article(
        "aleman", "2026-12-20", "Spanien deckelt die Mieten",
        """Das spanische Parlament hat das neue Mietgesetz mit 178 Stimmen beschlossen. Die Mieten dürfen künftig höchstens um 3 Prozent pro Jahr steigen.

Der Eigentümerverband rechnet damit, dass 60.000 Wohnungen vom Markt verschwinden werden. Die Regierung weist diese Zahl zurück und spricht von Angstmache."""
    )

    // ---------- Montaje ----------

    private val candidates = listOf(open, other, german).mapIndexed { i, a -> ContrastCandidate(i + 1, "Medio ${a.id}", a) }

    private fun contrast(kind: String, text: String, vararg quotes: Pair<Int, String>): Boolean {
        val json = JSONObject().put("puntos", JSONArray().put(JSONObject().put("tipo", kind).put("texto", text).put(
            "citas", JSONArray(quotes.map { JSONObject().put("fuente", it.first).put("cita", it.second) })
        )))
        return SourceContrastBuilder.parse(json.toString(), candidates, "es")!!.claims.isNotEmpty()
    }

    private fun ask(answer: String, vararg quotes: String, article: ArticleEntity = open, language: String = "es"): Boolean {
        val json = JSONObject().put("en_el_texto", true).put("respuesta", answer).put("citas", JSONArray(quotes.toList()))
        return ArticleQuestions.parse(json.toString(), "¿?", "${article.title}\n\n${article.contentMarkdown}", "es", language)!!
            .status == AskStatus.ANSWERED
    }

    private fun askOutside(text: String, quote: String, source: Int = 1): Boolean {
        val pages = listOf(WebPage(other.url, "otro", other.title, other.contentMarkdown))
        val json = JSONObject().put("puntos", JSONArray().put(JSONObject().put("fuente", source).put("texto", text).put("cita", quote)))
        return WebQuestions.parse(json.toString(), pages, "es").status == WebAskStatus.ANSWERED
    }

    private fun summary(line: String): Boolean {
        val good = "- El Congreso aprobó la ley de alquiler.\n- La subida anual se limita al 3 %.\n- Entrará en vigor el 1 de marzo de 2027."
        return GroundedText.fromLines("$good\n$line", listOf(open.title, open.contentMarkdown), "es", "es").text.orEmpty().contains(line)
    }

    private val october = article(
        "octubre", "2026-10-02", "El Gobierno presenta la ley de alquiler",
        "El Gobierno presentó este viernes la ley de alquiler, que limitará las rentas en todo el país.\n\nLos propietarios anunciaron protestas en Madrid y Valencia."
    )
    private val football = article(
        "futbol", "2026-11-11", "El Congreso de la FIFA cambia la ley del fuera de juego",
        "El Congreso de la FIFA aprobó una nueva regla del fuera de juego para el próximo Mundial."
    )
    private val cars = article(
        "coches", "2026-11-20", "El alquiler de coches se encarece en Navidad",
        "El alquiler de coches será más caro estas fiestas, según las empresas del sector en los aeropuertos."
    )
    private val entries = TopicTimelineBuilder.select(open, listOf(october, football, cars), { it.id }, ZoneOffset.UTC)

    private fun timeline(vararg items: JSONObject): TopicTimeline =
        TopicTimelineBuilder.parse(JSONObject().put("hitos", JSONArray(items.toList())).toString(), entries, "es")!!

    private fun item(n: Int, text: String, quote: String, same: Boolean = true) =
        JSONObject().put("noticia", n).put("mismo_tema", same).put("texto", text).put("cita", quote)

    private fun milestone(text: String, quote: String) = timeline(item(1, text, quote)).entries.first().sentence != null

    // ---------- Casos ----------

    private val votes = "aprobó este domingo la ley de alquiler con 178 votos a favor y 165 en contra"
    private val otherVotes = "La ley de alquiler salió adelante en el Congreso con 178 votos a favor"
    private val flats = "Los propietarios calculan que 40.000 pisos dejarán el mercado"
    private val germanFlats = "rechnet damit, dass 60.000 Wohnungen vom Markt verschwinden werden"
    private val octoberQuote = "presentó este viernes la ley de alquiler, que limitará las rentas en todo el país"

    private val cases = listOf(
        Case("Resumen · línea fiel", true) { summary("- Tomás Rueda anunció un recurso ante el Tribunal Constitucional.") },
        Case("Resumen · cifra inventada", false) { summary("- La ley costará 900 millones de euros.") },
        Case("Resumen · fecha inventada", false) { summary("- La ley se revisará en 2031.") },
        Case("Resumen · nombre inventado", false) { summary("- La ley la firmó Ramiro Cuesta.") },
        Case("Resumen · cita inventada", false) { summary("- Ortega dijo que «nadie perderá su casa».") },
        Case("Resumen · etiqueta política inventada", false) { summary("- La ultraderecha votó en contra.") },

        Case("Contrastar · coincidencia fiel", true) { contrast("coincide", "El Congreso aprobó la ley de alquiler con 178 votos a favor.", 1 to votes, 2 to otherVotes) },
        Case("Contrastar · coincidencia fiel con un medio alemán", true) { contrast("coincide", "La ley salió adelante con 178 votos.", 1 to votes, 3 to "hat das neue Mietgesetz mit 178 Stimmen beschlossen") },
        Case("Contrastar · dato añadido fiel", true) { contrast("anade", "Los propietarios calculan que 40.000 pisos dejarán el mercado.", 2 to flats) },
        Case("Contrastar · diferencia fiel", true) { contrast("difiere", "Los propietarios calculan cuántos pisos dejarán el mercado, y los medios dan cifras distintas.", 2 to flats, 3 to germanFlats) },
        Case("Contrastar · cita no literal", false) { contrast("anade", "Los propietarios calculan que 40.000 pisos dejarán el mercado.", 2 to "Los propietarios creen que se perderán 40.000 pisos del mercado") },
        Case("Contrastar · cita de otro medio", false) { contrast("anade", "Los propietarios calculan que 40.000 pisos dejarán el mercado.", 3 to flats) },
        Case("Contrastar · medio que no existe", false) { contrast("anade", "Los propietarios calculan que 40.000 pisos dejarán el mercado.", 7 to flats) },
        Case("Contrastar · cifra cambiada", false) { contrast("anade", "Los propietarios calculan que 90.000 pisos dejarán el mercado.", 2 to flats) },
        Case("Contrastar · «coincide» con un solo medio", false) { contrast("coincide", "El Congreso aprobó la ley de alquiler.", 1 to votes) },
        Case("Contrastar · «coincide» y el otro no lo dice", false) { contrast("coincide", "Los propietarios calculan que 40.000 pisos dejarán el mercado.", 1 to votes, 2 to flats) },
        Case("Contrastar · «añade» algo del artículo abierto", false) { contrast("anade", "El Congreso aprobó la ley de alquiler.", 1 to votes) },
        Case("Contrastar · cifra en «difiere»", false) { contrast("difiere", "Unos propietarios calculan 40.000 pisos y otros 60.000.", 2 to flats, 3 to germanFlats) },
        Case("Contrastar · cita real para otra cosa", false) { contrast("anade", "La reforma provocará una crisis bancaria y despidos masivos.", 2 to flats) },
        Case("Contrastar · sentido contrario", false) { contrast("anade", "Los propietarios calculan que 40.000 pisos no dejarán el mercado.", 2 to flats) },
        Case("Contrastar · alemán, cifra cambiada", false) { contrast("anade", "Los propietarios calculan que 80.000 pisos dejarán el mercado.", 3 to germanFlats) },

        Case("Preguntar · respuesta fiel", true) { ask("Entrará en vigor el 1 de marzo de 2027.", "La ley entrará en vigor el 1 de marzo de 2027") },
        Case("Preguntar · respuesta corta", true) { ask("Sí, con 178 votos.", votes) },
        Case("Preguntar · fiel con otras palabras", true) { ask("Todavía se desconoce el coste.", "El Gobierno no ha dicho cuánto costará su aplicación") },
        Case("Preguntar · cita no literal", false) { ask("Entrará en vigor el 1 de marzo de 2027.", "La norma empezará a aplicarse el 1 de marzo de 2027") },
        Case("Preguntar · fecha inventada", false) { ask("Entrará en vigor el 1 de junio de 2027.", "La ley entrará en vigor el 1 de marzo de 2027") },
        Case("Preguntar · cifra inventada", false) { ask("Costará 900 millones.", "El Gobierno no ha dicho cuánto costará su aplicación") },
        Case("Preguntar · sentido contrario", false) { ask("La ley no entrará en vigor el 1 de marzo de 2027.", "La ley entrará en vigor el 1 de marzo de 2027") },
        Case("Preguntar · cita real para otra cosa", false) { ask("La reforma provocará una crisis bancaria y despidos masivos.", votes) },
        Case("Preguntar fuera · respuesta fiel", true) { askOutside("Los propietarios calculan que 40.000 pisos dejarán el mercado.", flats) },
        Case("Preguntar fuera · página inventada", false) { askOutside("Los propietarios calculan que 40.000 pisos dejarán el mercado.", flats, source = 4) },
        Case("Preguntar fuera · cita real para otra cosa", false) { askOutside("La reforma provocará una crisis bancaria y despidos masivos.", flats) },
        Case("Preguntar fuera · sentido contrario", false) { askOutside("Los propietarios calculan que 40.000 pisos no dejarán el mercado.", flats) },

        Case("Preguntar · «No» como respuesta", true) { ask("No, la subida se limita al 3 %.", "La norma limita la subida anual de las rentas al 3 %") },
        Case("Preguntar · del alemán, fiel", true) { ask("Como máximo un 3 % al año.", "Die Mieten dürfen künftig höchstens um 3 Prozent pro Jahr steigen", article = german, language = "de") },
        Case("Preguntar · del alemán, cifra inventada", false) { ask("Como máximo un 5 % al año.", "Die Mieten dürfen künftig höchstens um 3 Prozent pro Jahr steigen", article = german, language = "de") },
        Case("Resumen · mes inventado", false) { summary("- Entrará en vigor el 1 de junio de 2027.") },
        Case("Resumen · día de la semana inventado", false) { summary("- El Congreso aprobó la ley el martes.") },

        Case("Contexto · frase fiel", true) { milestone("El Gobierno presentó la ley de alquiler, que limitará las rentas.", octoberQuote) },
        Case("Contexto · cita no literal", false) { milestone("El Gobierno presentó la ley de alquiler.", "El Gobierno dio a conocer la ley de alquiler el viernes") },
        Case("Contexto · cita de otra noticia", false) { milestone("El Congreso aprobó la ley de alquiler.", votes) },
        Case("Contexto · fecha inventada", false) { milestone("El Gobierno presentó la ley de alquiler el 14 de septiembre.", octoberQuote) },
        Case("Contexto · causa inventada", false) { milestone("Aquella presentación desencadenó la dimisión posterior del ministro.", octoberQuote) },
        Case("Contexto · noticia inventada", false) { timeline(item(9, "El Senado vetó la ley.", "El Senado vetó la ley de alquiler ayer")).entries.size != entries.size },
        Case("Contexto · la IA marca otra de otro tema", false) { timeline(item(2, "", "", same = false)).entries.any { it.article.id == "coches" } },
        Case("Contexto · otro tema y la IA dice que es el mismo", false) {
            timeline().entries.any { it.article.id == "futbol" }
        }
    )

    @Test
    fun faithfulAnswersAreShownAndInventedOnesAreNot() {
        val wrong = cases.filter { it.run() != it.shown }.map { (if (it.shown) "se pierde: " else "se cuela: ") + it.name }
        assertEquals("${cases.size} casos", emptyList<String>(), wrong)
    }

    /** Medio, fecha y enlace de cada hito son los de la noticia real aunque la IA mande otros. */
    @Test
    fun timelineDatesAndLinksNeverComeFromTheAi() {
        val fake = item(1, "El Gobierno presentó la ley de alquiler.", octoberQuote)
            .put("fecha", "1999-01-01").put("url", "https://inventado.example").put("medio", "Inventado")
        val entry = timeline(fake).entries.first()
        assertEquals(listOf(october.url, october.publishedAt, "octubre"), listOf(entry.article.url, entry.article.publishedAt, entry.sourceName))
    }

    /**
     * Lo que las reglas no pueden atrapar: la cita queda a la vista para que lo compruebe el lector. Si un
     * día se atrapan, este test avisa para pasarlas a la lista de arriba.
     */
    @Test
    fun knownGaps() {
        val german = contrast("anade", "La reforma provocará una crisis bancaria y despidos masivos.", 3 to germanFlats)
        val swapped = ask("Tomás Rueda defendió que la ley protegerá a los inquilinos.", "defendió que la ley protegerá a los inquilinos")
        val opposite = contrast("anade", "Los propietarios calculan que 40.000 pisos volverán al mercado.", 2 to flats)
        assertEquals(listOf(true, true, true), listOf(german, swapped, opposite))
    }

    @Test
    fun monthsAndDaysMatchAcrossLanguagesAndFormats() {
        fun ok(output: String, source: String) = CalendarWords.missing(output, source).isEmpty()
        assertEquals(true, ok("El 9 de diciembre, martes", "Am Dienstag, dem 09.12.2026"))
        assertEquals(true, ok("Desde marzo", "ab 1. März"))
        assertEquals(true, ok("Prices may rise and people march", "Los precios suben"))
        assertEquals(false, ok("On May 3", "on 3 June"))
        assertEquals(false, ok("El jueves", "am Freitag"))
    }
}
