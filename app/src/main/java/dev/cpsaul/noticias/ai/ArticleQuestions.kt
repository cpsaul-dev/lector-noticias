package dev.cpsaul.noticias.ai

import org.json.JSONObject

/** Cómo terminó una pregunta sobre la noticia. */
enum class AskStatus {
    /** La IA respondió y la app comprobó la respuesta en el texto. */
    ANSWERED,

    /** El artículo no responde a la pregunta (lo dijo la IA). */
    NOT_IN_TEXT,

    /** La IA respondió con algo que no está en el artículo: no se enseña. */
    UNVERIFIED,

    /** La IA no devolvió el JSON pedido. */
    UNUSABLE
}

/** Una pregunta del lector y lo que se enseña de la respuesta. */
data class AskTurn(
    val question: String,
    val status: AskStatus,
    val answer: String = "",
    /** Frases literales del artículo que respaldan [answer], ya comprobadas. */
    val quotes: List<String> = emptyList(),
    val origin: ExecutionTarget? = null,
    /** Lo que se encontró fuera del artículo (2.3.0); null si no se buscó. Siempre va aparte de [answer]. */
    val web: WebAnswer? = null
)

/** Pregunta y respuesta ya comprobada que se manda con la siguiente pregunta, para entender «¿y por qué?». */
data class AskContext(val question: String, val answer: String)

/**
 * «Preguntar» del botón de IA (1.12.0, Saúl): preguntas abiertas sobre la noticia que se responden
 * solo con el texto del artículo. La IA devuelve la respuesta y las frases literales en que se apoya;
 * la app comprueba sin IA que cada frase esté en el artículo y que la respuesta no traiga cifras,
 * nombres, etiquetas ni citas que no estén en los párrafos de esas frases. Si no pasa, no se enseña.
 * Si el artículo no lo dice, se dice «El artículo no lo dice».
 */
object ArticleQuestions {

    const val MAX_QUESTION_CHARS = 300
    const val MAX_QUOTES = 3

    /** Preguntas anteriores que van con la nueva (solo las respondidas), para las de seguimiento. */
    const val MAX_CONTEXT_TURNS = 2

    /** Preguntas que se guardan en pantalla por artículo. */
    const val MAX_TURNS = 10

    /** Pregunta lista para el prompt: una línea, sin delimitadores y con un tope de longitud. */
    fun cleanQuestion(raw: String): String =
        PromptData.sanitize(raw).replace(Regex("""\s+"""), " ").trim().take(MAX_QUESTION_CHARS).trim()

    /** Las últimas respuestas comprobadas, para mandarlas con la pregunta siguiente. */
    fun contextFrom(turns: List<AskTurn>): List<AskContext> =
        turns.mapNotNull { turn ->
            val outside = turn.web?.takeIf { it.status == WebAskStatus.ANSWERED }?.points?.joinToString(" ") { it.text }
            val answer = if (turn.status == AskStatus.ANSWERED) turn.answer else outside
            answer?.let { AskContext(turn.question, it) }
        }.takeLast(MAX_CONTEXT_TURNS)

    /**
     * Lee y comprueba la respuesta. null si no es el JSON pedido.
     * [articleText] es el titular y el cuerpo, como los ve el lector.
     */
    fun parse(
        rawResponse: String,
        question: String,
        articleText: String,
        outputLanguage: String,
        sourceLanguage: String
    ): AskTurn? {
        val cleaned = rawResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        if (!obj.has("en_el_texto") && !obj.has("respuesta")) return null

        val inText = obj.optBoolean("en_el_texto", true)
        val answer = obj.optString("respuesta").trim()
        if (!inText || answer.isBlank()) return AskTurn(question, AskStatus.NOT_IN_TEXT)

        val rawQuotes = obj.optJSONArray("citas")?.let { array ->
            (0 until array.length()).map { array.optString(it).trim().trim('"', '«', '»', '“', '”', '„').trim() }
        }.orEmpty().filter { it.isNotBlank() }
        // Solo cuentan las frases que están literales en el artículo (sin las órdenes a una IA que traiga).
        val quotes = rawQuotes.filter { QuoteMatcher.appearsIn(it, articleText) }.distinct().take(MAX_QUOTES)
        if (quotes.isEmpty()) return AskTurn(question, AskStatus.UNVERIFIED)

        // La respuesta se comprueba contra el titular y los párrafos de sus frases, no contra todo el
        // artículo, para que una frase real no sirva de percha a lo que la IA recuerda.
        val title = articleText.lineSequence().firstOrNull().orEmpty()
        val paragraphs = (listOf(title) + quotes.mapNotNull { QuoteMatcher.paragraphOf(it, articleText) }).distinct()
        val report = GroundingChecker.check(
            output = answer,
            sources = paragraphs,
            checkNames = GroundingChecker.namesComparable(outputLanguage, sourceLanguage),
            outputLanguage = outputLanguage
        )
        if (!report.isGrounded) return AskTurn(question, AskStatus.UNVERIFIED)
        val cited = quotes.map { quote -> EvidenceCheck.citedSentence(quote, QuoteMatcher.paragraphOf(quote, articleText) ?: quote) }
        // 2.9.0: en el mismo idioma, además, tiene que hablar de lo citado y no decir lo contrario.
        if (sourceLanguage.lowercase().take(2) == outputLanguage.lowercase().take(2) && !EvidenceCheck.answers(answer, paragraphs, cited)) {
            return AskTurn(question, AskStatus.UNVERIFIED)
        }
        return AskTurn(question, AskStatus.ANSWERED, answer = answer, quotes = quotes)
    }
}
