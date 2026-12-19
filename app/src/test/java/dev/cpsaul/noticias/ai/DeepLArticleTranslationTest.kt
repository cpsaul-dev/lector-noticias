package dev.cpsaul.noticias.ai

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.13.1: con DeepL el artículo salía traducido a medias. La salida pasaba por la comprobación de la IA
 * generativa, que tomaba los exónimos de DeepL («Mecklemburgo-Pomerania Occidental») por nombres
 * inventados y dejaba esos párrafos en alemán. Este test traduce un artículo largo en alemán de punta a
 * punta (varios bloques, titulares, lista y citas) con un DeepL falso y exige que no quede ni una línea
 * en alemán.
 */
class DeepLArticleTranslationTest {

    private val es = linkedMapOf(
        "Manuela Schwesig will SPD-Chefin werden" to "Manuela Schwesig quiere ser la líder del SPD",
        "Diesen Artikel anhören" to "Escucha este artículo",
        "Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo." to
            "Para poder escuchar este artículo, necesitas una suscripción a KURIER.",
        "Merkliste" to "Lista de favoritos",
        "Hier können Sie interessante Artikel speichern, um sie später zu lesen und wiederzufinden." to
            "Aquí puedes guardar artículos interesantes para leerlos más tarde y volver a encontrarlos.",
        "Manuela Schwesig will Parteivorsitzende der SPD werden. Die Ministerpräsidentin von Mecklenburg-Vorpommern gab ihre Kandidatur am Abend auf Instagram bekannt. Sie wolle Teil einer Doppelspitze werden, sagte die 52-Jährige." to
            "Manuela Schwesig quiere ser presidenta del SPD. La ministra presidenta de Mecklemburgo-Pomerania Occidental anunció su candidatura por la noche en Instagram. Quiere formar parte de una doble dirección, dijo la política de 52 años.",
        "„Diese Entscheidung habe ich bewusst jetzt getroffen. Denn zunächst ging es um Mecklenburg-Vorpommern. Wir haben in diesem Jahr einen harten Wahlkampf hinter uns. Uns war es wichtig, unser Zuhause vor der AfD zu schützen.“" to
            "«He tomado esta decisión conscientemente ahora. Porque primero se trataba de Mecklemburgo-Pomerania Occidental. Este año hemos tenido una dura campaña electoral. Para nosotros era importante proteger nuestro hogar de la AfD».",
        "Sie betonte, dass sie Ministerpräsidentin in Schwerin bleiben wolle. Der Parteivorstand soll im Jänner in Berlin über die neue Führung beraten, der Parteitag folgt im Frühjahr." to
            "Subrayó que quiere seguir siendo ministra presidenta en Schwerin. La dirección del partido debatirá en enero en Berlín sobre el nuevo liderazgo y el congreso del partido llegará en primavera.",
        "Reaktionen aus der Partei" to "Reacciones en el partido",
        "Mehrere Landesverbände begrüßten die Kandidatur." to "Varias federaciones regionales celebraron la candidatura.",
        "Kritik kam vom Wirtschaftsflügel." to "Las críticas llegaron del ala económica.",
        "Die Jusos forderten eine offene Debatte über den Kurs." to "Los Jusos pidieron un debate abierto sobre el rumbo.",
        "In Umfragen liegt die SPD derzeit bei 15 Prozent, deutlich hinter der Union und der AfD. Die Partei hatte bei der Bundestagswahl im Februar ihr schlechtestes Ergebnis seit 1949 erzielt." to
            "En las encuestas, el SPD está actualmente en el 15 por ciento, claramente por detrás de la Unión y de la AfD. El partido obtuvo en las elecciones al Bundestag de febrero su peor resultado desde 1949.",
        "Schwesig regiert in Mecklenburg-Vorpommern seit 2017. Bei der Landtagswahl im September hatte die SPD ihre Mehrheit knapp verteidigt, die AfD wurde zweitstärkste Kraft." to
            "Schwesig gobierna en Mecklemburgo-Pomerania Occidental desde 2017. En las elecciones regionales de septiembre, el SPD defendió por poco su mayoría y la AfD se convirtió en la segunda fuerza."
    )

    private val article = buildString {
        append("# Manuela Schwesig will SPD-Chefin werden\n\n")
        append("## Diesen Artikel anhören\n\n")
        append("Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo.\n\n")
        append("## Merkliste\n\n")
        append("Hier können Sie interessante Artikel speichern, um sie später zu lesen und wiederzufinden.\n\n")
        append("![Manuela Schwesig](https://example.org/schwesig.jpg)\n\n")
        append(es.keys.elementAt(5)).append("\n\n")
        append(es.keys.elementAt(6)).append("\n\n")
        append(es.keys.elementAt(7)).append("\n\n")
        append("### Reaktionen aus der Partei\n\n")
        append("- Mehrere Landesverbände begrüßten die Kandidatur.\n")
        append("- Kritik kam vom Wirtschaftsflügel.\n")
        append("- Die Jusos forderten eine offene Debatte über den Kurs.\n\n")
        append(es.keys.elementAt(12)).append("\n\n")
        append(es.keys.elementAt(13))
    }

    /** DeepL falso: traduce cada texto con la tabla y cuenta los textos que no conoce. */
    private fun fakeDeepL(unknown: MutableList<String>) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val body = JSONObject(request.body?.utf8().orEmpty())
            val texts = body.getJSONArray("text")
            val out = JSONArray()
            for (i in 0 until texts.length()) {
                val text = texts.getString(i)
                val translated = es[text] ?: text.also { unknown += it }
                out.put(JSONObject().put("detected_source_language", "DE").put("text", translated))
            }
            return MockResponse.Builder().code(200).body(JSONObject().put("translations", out).toString()).build()
        }
    }

    @Test
    fun aLongGermanArticleIsTranslatedFromTopToBottom() {
        val server = MockWebServer()
        val unknown = mutableListOf<String>()
        server.dispatcher = fakeDeepL(unknown)
        server.start()
        try {
            val client = DeepLClient(baseUrlOverride = server.url("/"))
            // Bloques pequeños, como en un artículo largo de verdad.
            val blocks = ArticleTranslationBlocks.split(article, maxChars = 400)
            assertTrue("el artículo debe partirse en varios bloques", blocks.count { it.translatable } >= 4)
            val res = runBlocking {
                DeepLArticleTranslator.translate(
                    blocks = blocks,
                    translateMany = { texts -> DeepLMarkdown.translateBlocks(texts) { client.translateAll("k:fx", it, "es") } }
                )
            }
            // 1.25.0: todo el artículo en una sola petición (antes, una por bloque).
            assertEquals(1, server.requestCount)
            assertTrue(res is DeepLResult.Success)
            val text = (res as DeepLResult.Success).data
            assertEquals("textos sin traducir: $unknown", emptyList<String>(), unknown)
            // Ni una línea del original en alemán (salvo la imagen, que no se traduce).
            es.keys.forEach { german -> assertFalse("quedó en alemán: $german", text.contains(german)) }
            es.values.forEach { spanish -> assertTrue("falta: $spanish", text.contains(spanish)) }
            assertTrue(text.contains("![Manuela Schwesig](https://example.org/schwesig.jpg)"))
            assertTrue(text.contains("- Las críticas llegaron del ala económica."))
            assertTrue(text.startsWith("# Manuela Schwesig quiere ser la líder del SPD"))
            // Mismo número de párrafos que el original
            assertEquals(article.split("\n\n").size, text.split("\n\n").size)
        } finally {
            server.close()
        }
    }

    @Test
    fun exonymsFromDeepLAreKeptEvenThoughTheAiCheckWouldRejectThem() {
        val german = es.keys.elementAt(5)
        val spanish = es.getValue(german)
        // La comprobación de la IA generativa lo rechaza: por eso no se aplica a DeepL.
        assertTrue(GroundingChecker.translationProblems(german, spanish, "es").isNotEmpty())
        val res = runBlocking {
            DeepLArticleTranslator.translate(
                blocks = ArticleTranslationBlocks.split(german),
                translateMany = { texts -> DeepLResult.Success(texts.map { spanish }) }
            )
        }
        assertEquals(DeepLResult.Success(spanish), res)
    }

    @Test
    fun aFailureStopsAndSaysWhy() {
        val res = runBlocking {
            DeepLArticleTranslator.translate(
                blocks = ArticleTranslationBlocks.split(article, maxChars = 400),
                translateMany = { DeepLResult.Failure(DeepLError.QUOTA_EXCEEDED, 456) }
            )
        }
        assertEquals(DeepLResult.Failure(DeepLError.QUOTA_EXCEEDED, 456), res)
    }

    @Test
    fun blocksAndTitleShareOneRequestAndKeepTheirOrder() {
        val calls = mutableListOf<List<String>>()
        val res = runBlocking {
            DeepLMarkdown.translateBlocks(listOf("Titel", "## Kopf\n\n- eins\n- zwei", "Ende")) { texts ->
                calls += texts
                DeepLResult.Success(texts.map { "ES:$it" })
            }
        }
        assertEquals(1, calls.size)
        assertEquals(listOf("Titel", "Kopf", "eins", "zwei", "Ende"), calls.single())
        assertEquals(DeepLResult.Success(listOf("ES:Titel", "## ES:Kopf\n\n- ES:eins\n- ES:zwei", "ES:Ende")), res)
    }

    @Test
    fun aShortAnswerFromDeepLIsAnError() {
        val res = runBlocking {
            DeepLMarkdown.translateBlocks(listOf("a", "b")) { DeepLResult.Success(listOf("x")) }
        }
        assertEquals(DeepLResult.Failure(DeepLError.BAD_RESPONSE), res)
    }

    @Test
    fun batchesRespectDeepLLimits() {
        val many = List(120) { "Satz $it" }
        assertEquals(listOf(0 until 50, 50 until 100, 100 until 120), DeepLBatch.groups(many))
        val long = List(3) { "x".repeat(40_000) }
        assertEquals(listOf(0 until 1, 1 until 2, 2 until 3), DeepLBatch.groups(long))
        // Un texto más largo que el límite va solo, nunca en un grupo vacío.
        assertEquals(listOf(0 until 1), DeepLBatch.groups(listOf("y".repeat(70_000))))
        assertEquals(emptyList<IntRange>(), DeepLBatch.groups(emptyList()))
    }
}
