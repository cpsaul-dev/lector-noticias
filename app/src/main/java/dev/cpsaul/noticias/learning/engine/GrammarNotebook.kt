package dev.cpsaul.noticias.learning.engine

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Familias de gramática para agrupar los puntos que escribe la IA («Dativ nach mit», «Perfekt mit sein»…). */
enum class GrammarFamily { CASES, VERBS, WORD_ORDER, ENDINGS, ARTICLES, OTHER }

/** Una pregunta de gramática ya respondida: el punto, tu frase y el trozo sobre el que se preguntó. */
data class GrammarNote(
    val point: String,
    val sentence: String,
    val focus: String,
    val correct: Boolean,
    val atMillis: Long
) {
    val family: GrammarFamily get() = GrammarNotebook.familyOf(point)
}

/**
 * Cuaderno de gramática (1.23.0): lo que practicas en «Gramática», con tus propias frases como
 * ejemplos. Sirve para tres cosas, siempre con tus datos y sin porcentajes ni contadores de fallos:
 * - «Tus ejemplos»: por cada punto, las frases de tus lecturas donde lo viste.
 * - «Para practicar más»: la familia que más te ha costado últimamente (solo el nombre).
 * - Gramática adaptativa: la siguiente ronda pide a la IA, si la frase lo permite, esa familia.
 */
object GrammarNotebook {
    const val MAX_NOTES = 300

    /** Se miran las últimas respuestas: lo de hace meses ya no dice qué te cuesta hoy. */
    const val RECENT_WINDOW = 40

    /** Hacen falta al menos 2 fallos recientes en una familia para recomendarla. */
    const val MIN_MISSES = 2

    fun familyOf(point: String): GrammarFamily {
        val p = point.lowercase(Locale.ROOT)
        fun has(vararg keys: String) = keys.any { p.contains(it) }
        return when {
            has("artikel", "article", "genus", "gender", "género", "genero") -> GrammarFamily.ARTICLES
            has("endung", "ending", "adjektiv", "adjective", "adjetivo", "deklination", "declension", "declinación") -> GrammarFamily.ENDINGS
            has("kasus", "case", "caso", "dativ", "akkusativ", "genitiv", "nominativ", "präposition", "praeposition", "preposition", "preposición", "rektion") -> GrammarFamily.CASES
            has("stellung", "position", "word order", "orden", "nebensatz", "subordinate", "subordinada", "inversion", "inversión", "satzbau") -> GrammarFamily.WORD_ORDER
            has(
                "verb", "perfekt", "präteritum", "prateritum", "plusquam", "passiv", "passive", "konjunktiv", "subjunctive",
                "trennbar", "separable", "modal", "reflexiv", "reflexive", "partizip", "infinitiv", "imperativ", "futur", "tiempo", "tense"
            ) -> GrammarFamily.VERBS
            else -> GrammarFamily.OTHER
        }
    }

    /** La familia que más te ha costado en las últimas respuestas; null si nada destaca. */
    fun toPractise(notes: List<GrammarNote>): GrammarFamily? {
        val recent = notes.sortedBy { it.atMillis }.takeLast(RECENT_WINDOW)
        return recent.filter { !it.correct && it.family != GrammarFamily.OTHER }
            .groupingBy { it.family }
            .eachCount()
            .filterValues { it >= MIN_MISSES }
            .entries
            // Empate: la del fallo más reciente
            .sortedWith(
                compareByDescending<Map.Entry<GrammarFamily, Int>> { it.value }
                    .thenByDescending { e -> recent.lastOrNull { !it.correct && it.family == e.key }?.atMillis ?: 0L }
            )
            .firstOrNull()
            ?.key
    }

    /** Lo que más practicas (por número de preguntas), para la línea neutra del cuaderno. */
    fun mostPractised(notes: List<GrammarNote>, limit: Int = 2): List<String> =
        notes.groupBy { normalizePoint(it.point) }
            .filterKeys { it.isNotBlank() }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, List<GrammarNote>>> { it.value.size }.thenByDescending { e -> e.value.maxOf { it.atMillis } })
            .take(limit)
            .map { e -> e.value.maxBy { it.atMillis }.point.trim() }

    /** Tus ejemplos por punto (el más reciente primero), con como mucho [perPoint] frases distintas. */
    fun examples(notes: List<GrammarNote>, perPoint: Int = 3, maxPoints: Int = 8): List<Pair<String, List<GrammarNote>>> =
        notes.groupBy { normalizePoint(it.point) }
            .filterKeys { it.isNotBlank() }
            .values
            .map { group ->
                val sorted = group.sortedByDescending { it.atMillis }
                sorted.first().point.trim() to sorted.distinctBy { it.sentence.trim() }.take(perPoint)
            }
            .sortedByDescending { (_, list) -> list.first().atMillis }
            .take(maxPoints)

    /** Pista para la IA (en inglés, como el resto del prompt); null = sin preferencia. */
    fun promptHint(family: GrammarFamily?): String? = when (family) {
        GrammarFamily.CASES -> "case after a preposition or verb"
        GrammarFamily.VERBS -> "verb forms (Perfekt, separable verbs, passive or Konjunktiv)"
        GrammarFamily.WORD_ORDER -> "verb position and word order"
        GrammarFamily.ENDINGS -> "adjective endings"
        GrammarFamily.ARTICLES -> "article and gender of a noun"
        GrammarFamily.OTHER, null -> null
    }

    fun add(notes: List<GrammarNote>, note: GrammarNote): List<GrammarNote> =
        (notes + note).sortedBy { it.atMillis }.takeLast(MAX_NOTES)

    private fun normalizePoint(point: String): String = point.trim().lowercase(Locale.ROOT)

    fun toJson(notes: List<GrammarNote>): String = JSONArray().apply {
        notes.forEach { n ->
            put(
                JSONObject()
                    .put("point", n.point).put("sentence", n.sentence).put("focus", n.focus)
                    .put("correct", n.correct).put("at", n.atMillis)
            )
        }
    }.toString()

    fun fromJson(json: String?): List<GrammarNote> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val point = o.optString("point").trim()
            val sentence = o.optString("sentence").trim()
            if (point.isBlank() || sentence.isBlank()) return@mapNotNull null
            GrammarNote(point, sentence, o.optString("focus"), o.optBoolean("correct"), o.optLong("at"))
        }
    }
}
