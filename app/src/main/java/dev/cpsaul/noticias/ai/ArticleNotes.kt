package dev.cpsaul.noticias.ai

/** Tipos de nota bajo un párrafo: las dos salen de los verificadores, sin IA. */
enum class NoteKind {
    VERIFIER_VERDICT,
    VERIFIER_RELATED
}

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
    val publisher: String? = null,
    val url: String? = null,
    val verdict: String? = null
)

/**
 * Coloca las notas de los verificadores bajo el párrafo donde está su frase. Como mucho [MAX_NOTES].
 */
object ArticleNotesBuilder {

    const val MAX_NOTES = 5

    /** Los mismos bloques que pinta el lector (párrafos separados por una línea en blanco). */
    fun blocks(markdown: String): List<String> =
        markdown.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }

    fun build(blocks: List<String>, verifiers: List<VerifierHit>): List<ArticleNote> {
        val normalizedBlocks = blocks.map(QuoteMatcher::normalize)
        fun anchor(quote: String): Int {
            val q = QuoteMatcher.normalize(quote)
            if (q.length < 12) return -1
            return normalizedBlocks.indexOfFirst { it.contains(q) }
        }
        return verifiers.mapNotNull { hit ->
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
            .sortedBy { it.kind.ordinal }
            .take(MAX_NOTES)
            .sortedWith(compareBy({ it.blockIndex }, { it.kind.ordinal }))
    }
}
