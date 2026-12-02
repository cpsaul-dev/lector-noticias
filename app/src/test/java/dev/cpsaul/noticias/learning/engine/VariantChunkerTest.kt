package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VariantChunkerTest {

    /** Artículo largo: 14 párrafos de unas 3 frases (≈ 5.000 caracteres), como una noticia normal. */
    private val longArticle: String = (0 until 14).joinToString("\n\n") { i ->
        "Die Regierung kündigte am Montag ein Paket von ${i + 10} Milliarden Euro an. " +
            "Die Maßnahmen betreffen vor allem die Energie und den Verkehr in der Region. " +
            "Experten erwarten, dass die Wirkung erst in einigen Jahren sichtbar wird."
    }

    /** Simula una respuesta correcta de la IA: traduce cada frase fuente 1:1 al español. */
    private fun fakeModelAnswer(chunk: VariantChunker.Chunk, withTitle: Boolean): String {
        val arr = JSONArray()
        chunk.sentences.forEachIndexed { n, s ->
            val numbers = Regex("""\d+""").findAll(s.text).joinToString(" ") { it.value }
            arr.put(
                JSONObject()
                    .put("id", "t$n")
                    .put("text", "El gobierno de la región anunció las medidas para que la energía llegue $numbers.".replace("  ", " "))
                    .put("sourceRefs", JSONArray(listOf(s.id)))
            )
        }
        val obj = JSONObject().put("estimatedCefr", "B1").put("sentences", arr)
        if (withTitle) obj.put("title", "El gobierno anuncia un paquete")
        return "```json\n$obj\n```"
    }

    @Test
    fun longArticleIsSplitIntoSeveralSmallChunksWithinTokenBudget() {
        val paragraphs = VariantChunker.splitParagraphs(longArticle, "Titel")
        val sentences = VariantChunker.sourceSentences(paragraphs, Locale.GERMAN)
        val chunks = VariantChunker.chunk(sentences)

        assertEquals(14, paragraphs.size)
        assertTrue("debe repartirse en varios tramos", chunks.size >= 3)
        // Cada párrafo va entero en un único tramo y no se pierde ninguna frase.
        assertEquals(paragraphs.indices.toList(), chunks.flatMap { it.paragraphIndices })
        assertEquals(sentences.map { it.id }, chunks.flatMap { it.sentenceIds })
        chunks.forEach { chunk ->
            assertTrue(chunk.sourceChars <= VariantChunker.DEFAULT_MAX_CHUNK_CHARS)
            val budget = VariantChunker.maxOutputTokensFor(chunk)
            assertTrue(budget in 512..2_048)
            // El texto del tramo viaja una sola vez (antes iba dos veces: por párrafos y por frases).
            val source = VariantChunker.formatChunkSource(chunk, null)
            // Una línea por frase fuente, sin bloque de párrafos duplicado.
            assertEquals(chunk.sentences.map { "${it.id}: ${it.text}" }, source.trim().lines())
        }
    }

    @Test
    fun chunkAnswersAssembleIntoAVariantThatPassesTheValidator() {
        val paragraphs = VariantChunker.splitParagraphs(longArticle, "Titel")
        val sentences = VariantChunker.sourceSentences(paragraphs, Locale.GERMAN)
        val chunks = VariantChunker.chunk(sentences)

        val aligned = chunks.flatMap { chunk ->
            val parsed = VariantChunker.parseChunk(fakeModelAnswer(chunk, chunk.index == 0), chunk, expectTitle = chunk.index == 0)
            assertTrue(parsed.toString(), parsed is VariantChunker.ChunkParseResult.Valid)
            (parsed as VariantChunker.ChunkParseResult.Valid).sentences
        }
        // Los ids se derivan de la frase fuente, así la versión L1 se empareja por id.
        assertEquals(sentences.map { it.id }, aligned.map { it.id })

        val json = VariantChunker.assembleVariantJson("El gobierno anuncia un paquete", "B1", aligned)
        val result = VariantValidator.parseAndValidateVariant(
            rawJson = json,
            sourceParagraphs = paragraphs,
            sourceSentenceIds = sentences.map { it.id },
            targetLanguage = "es",
            versionType = ArticleVersionType.TRANSLATED,
            modelId = "test",
            origin = Origin.ON_DEVICE
        )
        assertTrue(result.toString(), result is VariantValidationResult.Valid)
        val content = (result as VariantValidationResult.Valid).content
        assertEquals(14, content.paragraphs.size)
        assertEquals(listOf(3), content.paragraphs[3].sourceParagraphIndices)
    }

    @Test
    fun parseChunkRejectsMissingOrForeignSourceRefs() {
        val sentences = VariantChunker.sourceSentences(listOf("Eins ist hier. Zwei ist dort."), Locale.GERMAN)
        val chunk = VariantChunker.chunk(sentences).single()

        val missing = """{"title":"T","sentences":[{"id":"a","text":"Uno está aquí.","sourceRefs":["s_0_0"]}]}"""
        assertTrue(VariantChunker.parseChunk(missing, chunk, expectTitle = true) is VariantChunker.ChunkParseResult.Invalid)

        val foreign = """{"title":"T","sentences":[{"id":"a","text":"Uno y dos.","sourceRefs":["s_0_0","s_0_1","s_9_9"]}]}"""
        assertTrue(VariantChunker.parseChunk(foreign, chunk, expectTitle = true) is VariantChunker.ChunkParseResult.Invalid)

        val extraField = """{"title":"T","notes":"x","sentences":[{"id":"a","text":"Uno y dos.","sourceRefs":["s_0_0","s_0_1"]}]}"""
        assertTrue(VariantChunker.parseChunk(extraField, chunk, expectTitle = true) is VariantChunker.ChunkParseResult.Invalid)

        val noTitle = """{"sentences":[{"id":"a","text":"Uno y dos.","sourceRefs":["s_0_0","s_0_1"]}]}"""
        assertTrue(VariantChunker.parseChunk(noTitle, chunk, expectTitle = true) is VariantChunker.ChunkParseResult.Invalid)
        assertTrue(VariantChunker.parseChunk(noTitle, chunk, expectTitle = false) is VariantChunker.ChunkParseResult.Valid)
    }

    @Test
    fun adaptedSplitSentencesGetUniqueIdsAndMergedSentencesKeepAllRefs() {
        val sentences = VariantChunker.sourceSentences(listOf("Eins ist hier. Zwei ist dort."), Locale.GERMAN)
        val chunk = VariantChunker.chunk(sentences).single()
        val raw = """{"sentences":[
            {"id":"a","text":"Uno.","sourceRefs":["s_0_0"]},
            {"id":"b","text":"Está aquí.","sourceRefs":["s_0_0"]},
            {"id":"c","text":"Dos está allí.","sourceRefs":["s_0_1"]}]}"""
        val parsed = VariantChunker.parseChunk(raw, chunk, expectTitle = false) as VariantChunker.ChunkParseResult.Valid
        assertEquals(listOf("s_0_0", "s_0_0.1", "s_0_1"), parsed.sentences.map { it.id })
        assertNull(parsed.title)
    }

    @Test
    fun splitParagraphsSkipsImagesAndFallsBackToTitle() {
        val md = "![foto](a.jpg)\n\nPrimer párrafo.\n\n\n\nSegundo párrafo."
        assertEquals(listOf("Primer párrafo.", "Segundo párrafo."), VariantChunker.splitParagraphs(md, "T"))
        assertEquals(listOf("Solo título"), VariantChunker.splitParagraphs("", "Solo título"))
    }
}
