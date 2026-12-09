package dev.cpsaul.noticias.ai

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.13.0: traducción con DeepL (clave del usuario, sin respaldo de la IA). */
class DeepLClientTest {

    private fun withServer(vararg responses: MockResponse, block: suspend (MockWebServer, DeepLClient) -> Unit) {
        val server = MockWebServer()
        responses.forEach { server.enqueue(it) }
        server.start()
        try {
            runBlocking { block(server, DeepLClient(baseUrlOverride = server.url("/"))) }
        } finally {
            server.close()
        }
    }

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    @Test
    fun freeKeysGoToTheFreeEndpoint() {
        assertTrue(DeepLClient.isFreeKey("abcd-1234:fx"))
        assertTrue(DeepLClient.isFreeKey("  abcd-1234:fx \n"))
        assertFalse(DeepLClient.isFreeKey("abcd-1234"))
        assertEquals("https://api-free.deepl.com/", DeepLClient.FREE_URL)
    }

    @Test
    fun targetCodesUseTheVariantsDeepLAsksFor() {
        assertEquals("ES", DeepLClient.targetCode("es"))
        assertEquals("DE", DeepLClient.targetCode("de"))
        assertEquals("EN-GB", DeepLClient.targetCode("en"))
        assertEquals("PT-PT", DeepLClient.targetCode("pt"))
        assertEquals("ZH-HANS", DeepLClient.targetCode("zh"))
    }

    @Test
    fun austrianGermanIsTranslatedToSpanishWithTheKeyInTheHeader() = withServer(
        ok("""{"translations":[{"detected_source_language":"DE","text":"El canciller habló el lunes en Viena."},{"detected_source_language":"DE","text":"La reunión empezó a las 9 horas."}]}""")
    ) { server, client ->
        val res = client.translate(
            "secret-key:fx",
            listOf("Der Bundeskanzler sprach am Montag in Wien.", "Die Sitzung begann um 9 Uhr."),
            "es"
        )
        assertTrue(res is DeepLResult.Success)
        assertEquals(
            listOf("El canciller habló el lunes en Viena.", "La reunión empezó a las 9 horas."),
            (res as DeepLResult.Success).data
        )
        val req = server.takeRequest()
        assertEquals("/v2/translate", req.url.encodedPath)
        assertEquals("DeepL-Auth-Key secret-key:fx", req.headers["Authorization"])
        val body = JSONObject(req.body?.utf8().orEmpty())
        assertEquals("ES", body.getString("target_lang"))
        // Sin source_lang: DeepL detecta el alemán (también el de Austria).
        assertFalse(body.has("source_lang"))
        assertEquals(2, body.getJSONArray("text").length())
    }

    @Test
    fun errorsSayWhatFailed() {
        assertEquals(DeepLError.BAD_KEY, DeepLClient.errorFor(403))
        assertEquals(DeepLError.QUOTA_EXCEEDED, DeepLClient.errorFor(456))
        assertEquals(DeepLError.TOO_MANY_REQUESTS, DeepLClient.errorFor(429))
        assertEquals(DeepLError.SERVER, DeepLClient.errorFor(503))
    }

    @Test
    fun quotaExceededIsReportedAsSuch() = withServer(
        MockResponse.Builder().code(456).body("""{"message":"Quota exceeded"}""").build()
    ) { _, client ->
        val res = client.translate("k:fx", listOf("Hallo"), "es")
        assertEquals(DeepLResult.Failure(DeepLError.QUOTA_EXCEEDED, 456), res)
    }

    @Test
    fun noKeyNeverCallsDeepL() = withServer() { server, client ->
        assertEquals(DeepLResult.Failure(DeepLError.NO_KEY), client.translate("  ", listOf("Hallo"), "es"))
        assertEquals(DeepLResult.Failure(DeepLError.NO_KEY), client.usage(""))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aResponseWithFewerTranslationsIsRejected() = withServer(
        ok("""{"translations":[{"text":"Uno"}]}""")
    ) { _, client ->
        val res = client.translate("k:fx", listOf("Eins", "Zwei"), "es")
        assertTrue(res is DeepLResult.Failure && res.error == DeepLError.BAD_RESPONSE)
    }

    @Test
    fun usageWarnsNearTheMonthlyLimit() = withServer(
        ok("""{"character_count":410000,"character_limit":500000}""")
    ) { server, client ->
        val res = client.usage("k:fx")
        val usage = (res as DeepLResult.Success).data
        assertEquals(410_000L, usage.characterCount)
        assertEquals(500_000L, usage.limit)
        assertTrue(usage.nearLimit)
        assertEquals("/v2/usage", server.takeRequest().url.encodedPath)
        assertFalse(DeepLUsage(100_000, 500_000).nearLimit)
        // Sin límite en la respuesta, el del plan gratis.
        assertEquals(500_000L, DeepLUsage(1, 0).limit)
    }

    @Test
    fun markdownMarksAndParagraphsAreKept() {
        val block = "## Wien wählt\n\nDer Bürgermeister sprach.\n- Erster Punkt\n- Zweiter Punkt\n\n> Ein Zitat"
        val lines = DeepLMarkdown.lines(block)
        val texts = DeepLMarkdown.textsToTranslate(lines)
        assertEquals(
            listOf("Wien wählt", "Der Bürgermeister sprach.", "Erster Punkt", "Zweiter Punkt", "Ein Zitat"),
            texts
        )
        val rebuilt = DeepLMarkdown.rebuild(
            lines,
            listOf("Viena vota", "El alcalde habló.", "Primer punto", "Segundo punto", "Una cita")
        )
        assertEquals(
            "## Viena vota\n\nEl alcalde habló.\n- Primer punto\n- Segundo punto\n\n> Una cita",
            rebuilt
        )
    }

    @Test
    fun aMissingTranslationKeepsTheOriginalLine() {
        val lines = DeepLMarkdown.lines("Eins\nZwei")
        assertEquals("Uno\nZwei", DeepLMarkdown.rebuild(lines, listOf("Uno")))
    }
}
