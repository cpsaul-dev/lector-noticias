package dev.cpsaul.noticias.ai

import org.json.JSONObject

/**
 * Tipos de nota bajo un párrafo (1.8.0, METODOLOGIA.md §4), de más a menos prioritaria.
 * Las dos primeras salen de los verificadores, sin IA; el resto, del botón «Puntos discutibles».
 */
enum class NoteKind(val jsonKey: String?) {
    VERIFIER_VERDICT(null),
    VERIFIER_RELATED(null),
    FIGURE("cifra"),
    NO_PUBLIC_SOURCE("sin_fuente_publica"),
    FORECAST("prevision"),
    CAUSE("causa"),
    OPEN_DEBATE("debate_abierto"),
    DISPUTED_TERM("termino_disputado"),
    OPINION("valoracion"),
    TESTIMONY("testimonio"),
    /** 1.8.1: la IA puede señalar que la pieza parece de humor aunque la app no conozca el medio. */
    SATIRE("satira");

    val fromVerifier: Boolean get() = jsonKey == null

    companion object {
        fun fromJson(key: String): NoteKind? {
            val clean = key.trim().lowercase().replace('ó', 'o').replace(' ', '_')
            return entries.firstOrNull { it.jsonKey != null && it.jsonKey == clean }
        }
    }
}

/** Un punto discutible que pasó las comprobaciones: su frase está literal en el artículo. */
data class DebatablePoint(
    val kind: NoteKind,
    val quote: String,
    /** Quién lo dice según el texto; solo si ese nombre está en el artículo. */
    val attributedTo: String?,
    /** Explicación de la IA; null si traía datos que no están en el texto (se usa la del tipo). */
    val why: String?
)

data class DebatablePoints(
    val points: List<DebatablePoint>,
    val dropped: Int,
    /** Puntos con un tipo que no está en la lista (no cuentan como frases que no están en el texto). */
    val unknownKinds: Int = 0
)

/** Una verificación publicada que coincide con el artículo (sin IA). */
data class VerifierHit(
    val publisher: String,
    val url: String,
    /** Veredicto solo si viene de ClaimReview; null = «verificación relacionada». */
    val verdict: String?,
    /** La frase del artículo que más se parece a lo verificado. */
    val articleSentence: String?
)

/** Una nota anclada a un bloque (párrafo) del cuerpo. */
data class ArticleNote(
    val kind: NoteKind,
    val blockIndex: Int,
    val quote: String,
    val why: String? = null,
    val attributedTo: String? = null,
    val publisher: String? = null,
    val url: String? = null,
    val verdict: String? = null
)

/**
 * «Puntos discutibles» (1.8.0). La IA solo propone frases; la app decide qué se enseña:
 * la frase tiene que estar literal en el artículo, el tipo tiene que ser uno de la lista y la
 * explicación no puede traer cifras, nombres ni etiquetas que no estén en el texto (P0).
 */
object DebatablePointsParser {

    const val MAX_POINTS = 5

    /** null si la respuesta no es el JSON pedido. */
    fun parse(rawResponse: String, articleText: String, outputLanguage: String, sourceLanguage: String): DebatablePoints? {
        val cleaned = rawResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        val array = obj.optJSONArray("puntos") ?: return null
        val checkNames = GroundingChecker.namesComparable(outputLanguage, sourceLanguage)
        val normalizedArticle = QuoteMatcher.normalize(articleText)
        var dropped = 0
        var unknownKinds = 0
        val seen = mutableSetOf<String>()
        val points = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index)
            val kind = item?.optString("tipo")?.let(NoteKind::fromJson)
            val quote = item?.optString("cita").orEmpty().trim().trim('"', '«', '»', '“', '”', '„').trim()
            if (kind == null || !QuoteMatcher.appearsIn(quote, articleText) || !seen.add(QuoteMatcher.normalize(quote))) {
                dropped++
                if (item != null && kind == null) unknownKinds++
                return@mapNotNull null
            }
            // 1.8.1: quien lo dice tiene que estar en el mismo párrafo que la frase, no en cualquier parte.
            val paragraph = QuoteMatcher.paragraphOf(quote, articleText)?.let(QuoteMatcher::normalize) ?: normalizedArticle
            val attributed = item.optString("atribuido_a").trim()
                .takeIf { it.length >= 2 && paragraph.contains(QuoteMatcher.normalize(it)) }
            val why = item.optString("por_que").trim()
                .takeIf { it.isNotBlank() && GroundingChecker.check(it, listOf(articleText), checkNames, outputLanguage).isGrounded }
            DebatablePoint(kind, quote, attributed, why)
        }
        return DebatablePoints(points.take(MAX_POINTS), dropped, unknownKinds)
    }
}

/**
 * Coloca las notas bajo el párrafo donde está su frase. Si un párrafo no tiene nada discutible,
 * no lleva nada. Como mucho [MAX_NOTES]; los verificadores van primero.
 */
object ArticleNotesBuilder {

    const val MAX_NOTES = 5

    /** Los mismos bloques que pinta el lector (párrafos separados por una línea en blanco). */
    fun blocks(markdown: String): List<String> =
        markdown.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }

    fun build(blocks: List<String>, points: List<DebatablePoint>, verifiers: List<VerifierHit>): List<ArticleNote> {
        val normalizedBlocks = blocks.map(QuoteMatcher::normalize)
        fun anchor(quote: String): Int {
            val q = QuoteMatcher.normalize(quote)
            if (q.length < 12) return -1
            return normalizedBlocks.indexOfFirst { it.contains(q) }
        }
        val fromVerifiers = verifiers.mapNotNull { hit ->
            val sentence = hit.articleSentence ?: return@mapNotNull null
            val block = anchor(sentence)
            if (block < 0) return@mapNotNull null
            ArticleNote(
                kind = if (hit.verdict != null) NoteKind.VERIFIER_VERDICT else NoteKind.VERIFIER_RELATED,
                blockIndex = block,
                quote = sentence,
                publisher = hit.publisher,
                url = hit.url,
                verdict = hit.verdict
            )
        }.distinctBy { it.blockIndex to QuoteMatcher.normalize(it.quote) }
        val verifierQuotes = fromVerifiers.map { QuoteMatcher.normalize(it.quote) }
        val fromAi = points.mapNotNull { point ->
            val block = anchor(point.quote)
            if (block < 0) return@mapNotNull null
            val q = QuoteMatcher.normalize(point.quote)
            // La misma frase ya tiene nota de un verificador: manda la del verificador.
            if (verifierQuotes.any { it.contains(q) || q.contains(it) }) return@mapNotNull null
            ArticleNote(point.kind, block, point.quote, why = point.why, attributedTo = point.attributedTo)
        }
        return (fromVerifiers + fromAi)
            .sortedBy { it.kind.ordinal }
            .take(MAX_NOTES)
            .sortedWith(compareBy({ it.blockIndex }, { it.kind.ordinal }))
    }
}
