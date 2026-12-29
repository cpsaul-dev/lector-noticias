package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/**
 * Resumen y Preguntar con respuestas de IA simuladas (2.9.0, Saúl): fieles y con trampa. Cada caso dice si
 * la frase se tiene que enseñar. En Contrastar y Contexto la app no comprueba nada desde la 2.10.0. Artículos y medios ficticios.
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

    // ---------- Casos ----------

    private val votes = "aprobó este domingo la ley de alquiler con 178 votos a favor y 165 en contra"
    private val flats = "Los propietarios calculan que 40.000 pisos dejarán el mercado"

    private val cases = listOf(
        Case("Resumen · línea fiel", true) { summary("- Tomás Rueda anunció un recurso ante el Tribunal Constitucional.") },
        Case("Resumen · cifra inventada", false) { summary("- La ley costará 900 millones de euros.") },
        Case("Resumen · fecha inventada", false) { summary("- La ley se revisará en 2031.") },
        Case("Resumen · nombre inventado", false) { summary("- La ley la firmó Ramiro Cuesta.") },
        Case("Resumen · cita inventada", false) { summary("- Ortega dijo que «nadie perderá su casa».") },
        Case("Resumen · etiqueta política inventada", false) { summary("- La ultraderecha votó en contra.") },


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

    )

    @Test
    fun faithfulAnswersAreShownAndInventedOnesAreNot() {
        val wrong = cases.filter { it.run() != it.shown }.map { (if (it.shown) "se pierde: " else "se cuela: ") + it.name }
        assertEquals("${cases.size} casos", emptyList<String>(), wrong)
    }

    /**
     * Lo que las reglas no pueden atrapar: la cita queda a la vista para que lo compruebe el lector. Si un
     * día se atrapan, este test avisa para pasarlas a la lista de arriba.
     */
    @Test
    fun knownGaps() {
        val swapped = ask("Tomás Rueda defendió que la ley protegerá a los inquilinos.", "defendió que la ley protegerá a los inquilinos")
        val opposite = askOutside("Los propietarios calculan que 40.000 pisos volverán al mercado.", flats)
        assertEquals(listOf(true, true), listOf(swapped, opposite))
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
