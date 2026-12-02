package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.AlignedSentence
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Divide un artículo en tramos pequeños para generar versiones traducidas o adaptadas
 * con varias llamadas cortas a la IA, en lugar de una sola llamada que se cortaba
 * por el límite de tokens.
 *
 * Cada tramo contiene párrafos enteros. La IA solo devuelve frases alineadas
 * (`sentences[]`); los párrafos se reconstruyen en la app a partir de `sourceRefs`,
 * así el texto no viaja dos veces ni en el prompt ni en la respuesta.
 */
object VariantChunker {
    const val DEFAULT_MAX_CHUNK_CHARS = 1_400
    const val MAX_SOURCE_PARAGRAPHS = 40

    private val sourceIdRegex = Regex("""^s_(\d+)_(\d+)$""")
    private val allowedChunkRootKeys = setOf("title", "estimatedCefr", "sentences")
    private val allowedSentenceKeys = setOf("id", "text", "sourceRefs")

    data class SourceSentence(val id: String, val paragraphIndex: Int, val text: String)

    data class Chunk(
        val index: Int,
        val paragraphIndices: List<Int>,
        val sentences: List<SourceSentence>
    ) {
        val sourceChars: Int get() = sentences.sumOf { it.text.length }
        val sentenceIds: List<String> get() = sentences.map { it.id }
    }

    sealed class ChunkParseResult {
        data class Valid(
            val title: String?,
            val estimatedCefr: String?,
            val sentences: List<AlignedSentence>
        ) : ChunkParseResult()

        data class Invalid(val reason: String) : ChunkParseResult()
    }

    /** Separa el cuerpo en párrafos igual que el lector (sin imágenes Markdown). */
    fun splitParagraphs(
        contentMarkdown: String,
        fallbackTitle: String,
        limit: Int = MAX_SOURCE_PARAGRAPHS
    ): List<String> =
        contentMarkdown
            .split(Regex("""\n{2,}"""))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("![") }
            .ifEmpty { listOf(fallbackTitle) }
            .take(limit)

    /** Frases fuente con identificadores estables `s_<párrafo>_<frase>`. */
    fun sourceSentences(paragraphs: List<String>, locale: Locale = Locale.ROOT): List<SourceSentence> =
        paragraphs.flatMapIndexed { pIdx, p ->
            val spans = UnicodeTextTokenizer.splitSentences(p, locale)
            if (spans.isEmpty()) {
                listOf(SourceSentence("s_${pIdx}_0", pIdx, p))
            } else {
                spans.mapIndexed { sIdx, span -> SourceSentence("s_${pIdx}_$sIdx", pIdx, span.text) }
            }
        }

    /** Agrupa párrafos enteros en tramos de hasta [maxChars] caracteres de texto fuente. */
    fun chunk(
        sentences: List<SourceSentence>,
        maxChars: Int = DEFAULT_MAX_CHUNK_CHARS
    ): List<Chunk> {
        val byParagraph = sentences.groupBy { it.paragraphIndex }.toSortedMap()
        val chunks = mutableListOf<Chunk>()
        var currentParagraphs = mutableListOf<Int>()
        var currentSentences = mutableListOf<SourceSentence>()
        var currentChars = 0
        for ((pIdx, pSentences) in byParagraph) {
            val pChars = pSentences.sumOf { it.text.length }
            if (currentParagraphs.isNotEmpty() && currentChars + pChars > maxChars) {
                chunks += Chunk(chunks.size, currentParagraphs, currentSentences)
                currentParagraphs = mutableListOf()
                currentSentences = mutableListOf()
                currentChars = 0
            }
            currentParagraphs += pIdx
            currentSentences += pSentences
            currentChars += pChars
        }
        if (currentParagraphs.isNotEmpty()) {
            chunks += Chunk(chunks.size, currentParagraphs, currentSentences)
        }
        return chunks
    }

    /** Presupuesto de salida para un tramo: el texto traducido más el JSON, con margen. */
    fun maxOutputTokensFor(chunk: Chunk): Int =
        ((chunk.sourceChars / 3.0) * 1.4 + 160 + chunk.sentences.size * 18).toInt().coerceIn(512, 2_048)

    /** Bloque de datos que se envía a la IA para un tramo (una línea por frase). */
    fun formatChunkSource(chunk: Chunk, title: String?): String = buildString {
        if (title != null) append("Title: ").append(title).append("\n\n")
        chunk.sentences.forEach { s -> append(s.id).append(": ").append(s.text).append('\n') }
    }

    /**
     * Valida la respuesta de un tramo: JSON sin campos extra, cada frase con texto y
     * `sourceRefs` que pertenecen al tramo, y todas las frases fuente del tramo cubiertas.
     * Reasigna ids estables derivados de la primera referencia fuente.
     */
    fun parseChunk(raw: String, chunk: Chunk, expectTitle: Boolean): ChunkParseResult {
        val json = runCatching { JSONObject(extractJsonObject(raw)) }.getOrNull()
            ?: return ChunkParseResult.Invalid("JSON inválido en el tramo ${chunk.index + 1}")
        val unknown = json.keys().asSequence().filter { it !in allowedChunkRootKeys }.toList()
        if (unknown.isNotEmpty()) {
            return ChunkParseResult.Invalid("Campos no permitidos: ${unknown.joinToString()}")
        }
        val title = json.optString("title").trim().takeIf { it.isNotBlank() }
        if (expectTitle && title == null) {
            return ChunkParseResult.Invalid("Falta el título")
        }
        val arr: JSONArray = json.optJSONArray("sentences")
            ?: return ChunkParseResult.Invalid("Falta sentences[] en el tramo ${chunk.index + 1}")

        val validIds = chunk.sentenceIds.toSet()
        val covered = mutableSetOf<String>()
        val usedIds = mutableMapOf<String, Int>()
        val out = mutableListOf<AlignedSentence>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
                ?: return ChunkParseResult.Invalid("Elemento inválido en sentences[$i]")
            if (obj.keys().asSequence().any { it !in allowedSentenceKeys }) {
                return ChunkParseResult.Invalid("Campos extra en sentences[$i]")
            }
            val text = obj.optString("text").trim()
            val refsArr = obj.optJSONArray("sourceRefs")
            val refs = if (refsArr == null) emptyList() else {
                (0 until refsArr.length()).mapNotNull { j -> refsArr.optString(j).trim().takeIf { it.isNotBlank() } }
            }
            if (text.isBlank() || refs.isEmpty()) {
                return ChunkParseResult.Invalid("Alineación incompleta en sentences[$i]")
            }
            if (refs.any { it !in validIds }) {
                return ChunkParseResult.Invalid("Referencia fuente desconocida en sentences[$i]")
            }
            covered += refs
            val base = refs.first()
            val n = usedIds.getOrDefault(base, 0)
            usedIds[base] = n + 1
            val id = if (n == 0) base else "$base.$n"
            out += AlignedSentence(id = id, text = text, sourceRefs = refs)
        }
        if (out.isEmpty()) return ChunkParseResult.Invalid("sentences[] vacío en el tramo ${chunk.index + 1}")
        if (!validIds.all { it in covered }) {
            return ChunkParseResult.Invalid("Faltan frases fuente en el tramo ${chunk.index + 1}")
        }
        return ChunkParseResult.Valid(
            title = title,
            estimatedCefr = json.optString("estimatedCefr").trim().takeIf { it.isNotBlank() },
            sentences = out
        )
    }

    fun paragraphIndexOf(sourceId: String): Int? =
        sourceIdRegex.matchEntire(sourceId)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Une los tramos en el JSON de variante que entiende [VariantValidator]:
     * los párrafos se forman agrupando frases consecutivas por el párrafo de su primera referencia.
     */
    fun assembleVariantJson(
        title: String,
        estimatedCefr: String,
        sentences: List<AlignedSentence>
    ): String {
        val sentencesArr = JSONArray()
        sentences.forEach { s ->
            sentencesArr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("text", s.text)
                    .put("sourceRefs", JSONArray(s.sourceRefs))
            )
        }
        val paragraphsArr = JSONArray()
        var groupKey: Int? = null
        val groupTexts = mutableListOf<String>()
        val groupIndices = linkedSetOf<Int>()
        fun flush() {
            if (groupTexts.isEmpty()) return
            paragraphsArr.put(
                JSONObject()
                    .put("id", "p_${paragraphsArr.length()}")
                    .put("text", groupTexts.joinToString(" "))
                    .put("sourceParagraphIndices", JSONArray(groupIndices.toList()))
            )
            groupTexts.clear()
            groupIndices.clear()
        }
        sentences.forEach { s ->
            val pIdx = s.sourceRefs.firstNotNullOfOrNull { paragraphIndexOf(it) } ?: groupKey ?: 0
            if (groupKey != null && pIdx != groupKey) flush()
            groupKey = pIdx
            groupTexts += s.text
            s.sourceRefs.mapNotNullTo(groupIndices) { paragraphIndexOf(it) }
        }
        flush()
        return JSONObject()
            .put("title", title)
            .put("estimatedCefr", estimatedCefr)
            .put("sentences", sentencesArr)
            .put("paragraphs", paragraphsArr)
            .toString()
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }
}
