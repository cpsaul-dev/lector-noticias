package dev.cpsaul.noticias.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * «Puntos discutibles» (1.8.0): la IA propone, la app comprueba. Una frase que no está literal
 * en el artículo, un tipo inventado o una explicación con datos nuevos no llegan al lector.
 */
class ArticleNotesTest {

    private val article = """
        **Bruselas.** La red eléctrica europea cerró el tercer trimestre con un 62 % de la electricidad procedente de fuentes renovables, según el informe trimestral que publicó este martes la asociación de operadores de transporte.

        El informe atribuye parte del avance a las interconexiones entre países. Los enlaces reforzados entre España, Francia y Alemania permitieron recortar un 18 % los vertidos.

        «Tenemos la energía, pero no siempre la red para moverla», declaró la presidenta de la asociación, Marta Lindqvist.

        Los operadores prevén instalar 22 gigavatios hora (GWh) de baterías antes de 2030. Fuentes del sector aseguran que el plan se retrasará un año.
    """.trimIndent()

    private fun parse(raw: String) = DebatablePointsParser.parse(raw, article, "es", "es")

    @Test
    fun keepsOnlyPointsWhoseSentenceIsInTheArticle() {
        val raw = """{"puntos": [
            {"cita": "Los operadores prevén instalar 22 gigavatios hora (GWh) de baterías antes de 2030", "tipo": "prevision", "atribuido_a": "Los operadores", "por_que": "Es una previsión hasta 2030: no se puede comprobar todavía."},
            {"cita": "Los operadores prevén instalar 25 gigavatios hora de baterías antes de 2030", "tipo": "cifra", "atribuido_a": "", "por_que": "x"},
            {"cita": "El informe atribuye parte del avance a las interconexiones entre países", "tipo": "causa", "atribuido_a": "", "por_que": "Relaciona causa y efecto."}
        ]}"""
        val result = parse(raw)!!
        assertEquals(2, result.points.size)
        assertEquals(1, result.dropped)
        assertEquals(NoteKind.FORECAST, result.points[0].kind)
        assertEquals("Los operadores", result.points[0].attributedTo)
        assertEquals(NoteKind.CAUSE, result.points[1].kind)
    }

    @Test
    fun unknownTypeIsDropped() {
        val raw = """{"puntos": [{"cita": "El informe atribuye parte del avance a las interconexiones entre países", "tipo": "sesgo_ideologico", "atribuido_a": "", "por_que": "x"}]}"""
        val result = parse(raw)!!
        assertTrue(result.points.isEmpty())
        assertEquals(1, result.dropped)
    }

    /** P0: la explicación no puede traer una cifra o un nombre que no estén en el texto. */
    @Test
    fun explanationWithNewDataIsReplacedByTheDefault() {
        val raw = """{"puntos": [
            {"cita": "Fuentes del sector aseguran que el plan se retrasará un año", "tipo": "sin_fuente_publica", "atribuido_a": "Fuentes del sector", "por_que": "Según Eurostat, el 40 % de estos planes se retrasa."}
        ]}"""
        val point = parse(raw)!!.points.single()
        assertEquals(NoteKind.NO_PUBLIC_SOURCE, point.kind)
        assertNull(point.why)
    }

    @Test
    fun attributionThatIsNotInTheTextIsRemoved() {
        val raw = """{"puntos": [{"cita": "El informe atribuye parte del avance a las interconexiones entre países", "tipo": "causa", "atribuido_a": "Comisión Europea", "por_que": "Relaciona causa y efecto."}]}"""
        assertNull(parse(raw)!!.points.single().attributedTo)
    }

    @Test
    fun emptyListMeansNothingDebatableAndBadJsonIsNull() {
        val empty = parse("""```json
            {"puntos": []}
            ```""")!!
        assertTrue(empty.points.isEmpty())
        assertEquals(0, empty.dropped)
        assertNull(parse("No hay puntos discutibles."))
    }

    @Test
    fun atMostFivePoints() {
        val sentences = listOf(
            "La red eléctrica europea cerró el tercer trimestre con un 62 % de la electricidad",
            "El informe atribuye parte del avance a las interconexiones entre países",
            "Los enlaces reforzados entre España, Francia y Alemania permitieron recortar un 18 % los vertidos",
            "Tenemos la energía, pero no siempre la red para moverla",
            "Los operadores prevén instalar 22 gigavatios hora (GWh) de baterías antes de 2030",
            "Fuentes del sector aseguran que el plan se retrasará un año"
        )
        val raw = JSONObject().put(
            "puntos",
            org.json.JSONArray(sentences.map { JSONObject().put("cita", it).put("tipo", "cifra").put("por_que", "") })
        ).toString()
        assertEquals(DebatablePointsParser.MAX_POINTS, parse(raw)!!.points.size)
    }

    @Test
    fun notesGoUnderTheirParagraphAndParagraphsWithoutPointsGetNothing() {
        val raw = """{"puntos": [
            {"cita": "Fuentes del sector aseguran que el plan se retrasará un año", "tipo": "sin_fuente_publica", "atribuido_a": "", "por_que": "No dice quién."},
            {"cita": "El informe atribuye parte del avance a las interconexiones entre países", "tipo": "causa", "atribuido_a": "", "por_que": "Relaciona causa y efecto."}
        ]}"""
        val blocks = ArticleNotesBuilder.blocks(article)
        val notes = ArticleNotesBuilder.build(blocks, parse(raw)!!.points, emptyList())
        assertEquals(listOf(1, 3), notes.map { it.blockIndex })
        assertFalse(notes.any { it.blockIndex == 0 || it.blockIndex == 2 })
    }

    @Test
    fun verifierNotesComeFirstAndReplaceTheSameAiPoint() {
        val raw = """{"puntos": [
            {"cita": "El informe atribuye parte del avance a las interconexiones entre países", "tipo": "causa", "atribuido_a": "", "por_que": "Relaciona causa y efecto."}
        ]}"""
        val verifiers = listOf(
            VerifierHit("Full Fact", "https://fullfact.org/x", "Engañoso", "El informe atribuye parte del avance a las interconexiones entre países."),
            VerifierHit("Maldita.es", "https://maldita.es/y", null, "Una frase que no está en el artículo de ninguna manera.")
        )
        val notes = ArticleNotesBuilder.build(ArticleNotesBuilder.blocks(article), parse(raw)!!.points, verifiers)
        val note = notes.single()
        assertEquals(NoteKind.VERIFIER_VERDICT, note.kind)
        assertEquals("Engañoso", note.verdict)
        assertNotNull(note.url)
    }

    @Test
    fun neverMoreThanFiveNotes() {
        val points = ArticleNotesBuilder.blocks(article).flatMap { block ->
            block.split(Regex("""(?<=\.)\s+""")).filter { it.split(' ').size >= 6 }
                .map { DebatablePoint(NoteKind.FIGURE, it.trim().trimEnd('.'), null, null) }
        }
        assertTrue(points.size > ArticleNotesBuilder.MAX_NOTES)
        assertEquals(ArticleNotesBuilder.MAX_NOTES, ArticleNotesBuilder.build(ArticleNotesBuilder.blocks(article), points, emptyList()).size)
    }

    /** La respuesta de ejemplo de la plantilla pasa entera por el parser contra su propio artículo. */
    @Test
    fun templateExampleOutputPassesTheParser() {
        val dir = listOf(File("src/main/assets/ai-templates"), File("app/src/main/assets/ai-templates")).first { it.exists() }
        val e = JSONObject(File(dir, "templates_examples.json").readText()).getJSONObject("examples")
            .getJSONObject(NewsAiRules.TASK_QUICK_SOURCE_AUDIT)
        val text = e.getString("prompt_filled").lines().drop(1).dropLast(1).joinToString("\n")
        val result = DebatablePointsParser.parse(e.getString("output_example"), text, "es", "es")!!
        assertEquals(0, result.dropped)
        assertTrue(result.points.isNotEmpty())
        result.points.forEach { assertNotNull("Explicación sin comprobar: ${it.quote}", it.why) }
    }
}
