package dev.cpsaul.noticias.learning.engine

import java.util.Locale
import kotlin.random.Random

/**
 * Práctica «Formas» (1.24.0), sin IA y sin conexión: con la gramática que ya guardaste de tus
 * palabras se pregunta el artículo de un sustantivo (der, die, das) o el auxiliar del Perfekt de un
 * verbo (haben o sein). Siempre en tu frase. Solo entran palabras con un dato claro (nada de
 * «haben/sein» ni sustantivos sin artículo).
 */
object FormsQuiz {
    enum class Kind { ARTICLE, AUXILIARY }

    data class Word(
        val vocabId: String,
        val lemma: String,
        val surfaceForm: String,
        val partOfSpeech: String,
        val grammar: Map<String, String>,
        val sentence: String,
        val known: Boolean = false
    )

    data class Item(
        val vocabId: String,
        val kind: Kind,
        val sentence: String,
        /** El trozo de la frase que se marca (la palabra tal como sale). */
        val focus: String,
        val options: List<String>,
        val correctIndex: Int,
        /** Lo que se aprende, tras responder: «die Regierung» o «ist angekommen». */
        val answerLine: String
    )

    val ARTICLES = listOf("der", "die", "das")
    val AUXILIARIES = listOf("haben", "sein")
    const val ROUND_SIZE = 8

    fun build(words: List<Word>, random: Random, count: Int = ROUND_SIZE): List<Item> {
        val items = words.mapNotNull(::itemFor)
        // Primero las que estás aprendiendo; las conocidas solo si faltan
        val knownIds = words.filter { it.known }.map { it.vocabId }.toSet()
        val (known, learning) = items.partition { it.vocabId in knownIds }
        return (learning.shuffled(random) + known.shuffled(random)).take(count)
    }

    fun itemFor(word: Word): Item? {
        if (word.sentence.isBlank()) return null
        val g = word.grammar.mapKeys { it.key.trim().lowercase(Locale.ROOT) }.mapValues { it.value.trim() }
        val group = PartOfSpeech.group(word.partOfSpeech)
        val focus = listOf(word.surfaceForm, word.lemma).firstOrNull { it.isNotBlank() && word.sentence.contains(it) }
            ?: return null
        if (group == PosGroup.NOUN && !CardGrammarFormatter.isYes(g["pluraletantum"])) {
            val gender = CardGrammarFormatter.genderFrom(g["article"] ?: g["artikel"] ?: g["gender"] ?: g["genus"])
                ?: return null
            return Item(
                vocabId = word.vocabId,
                kind = Kind.ARTICLE,
                sentence = word.sentence,
                focus = focus,
                options = ARTICLES,
                correctIndex = ARTICLES.indexOf(gender.germanArticle),
                answerLine = "${gender.germanArticle} ${word.lemma.ifBlank { word.surfaceForm }}"
            )
        }
        if (group == PosGroup.VERB) {
            val aux = (g["auxiliary"] ?: g["hilfsverb"] ?: g["auxiliar"])?.lowercase(Locale.GERMAN) ?: return null
            val haben = aux.contains("haben") || aux == "hat"
            val sein = aux.contains("sein") || aux == "ist"
            if (haben == sein) return null // los dos o ninguno: no hay una sola respuesta
            val participle = (g["partizipii"] ?: g["partizip ii"] ?: g["partizip2"]).orEmpty()
            val answer = if (sein) "sein" else "haben"
            val line = if (participle.isNotBlank()) "${if (sein) "ist" else "hat"} $participle" else answer
            return Item(
                vocabId = word.vocabId,
                kind = Kind.AUXILIARY,
                sentence = word.sentence,
                focus = focus,
                options = AUXILIARIES,
                correctIndex = AUXILIARIES.indexOf(answer),
                answerLine = line
            )
        }
        return null
    }
}

/**
 * Mazos por tema (1.24.0): tus palabras agrupadas por la categoría de los artículos donde las
 * buscaste (Política, Economía…), más un mazo de austriacismos. Solo mazos con [MIN_WORDS] o más.
 */
object ThemeDecks {
    const val MIN_WORDS = 3
    const val AUSTRIAN_KEY = "__austriacismos"

    data class Word(val vocabId: String, val articleIds: Set<String>, val austrian: Boolean)

    data class Deck(val key: String, val label: String, val vocabIds: List<String>) {
        val isAustrian: Boolean get() = key == AUSTRIAN_KEY
    }

    fun build(words: List<Word>, categoryOfArticle: Map<String, String>): List<Deck> {
        val byCategory = linkedMapOf<String, MutableSet<String>>()
        words.forEach { w ->
            w.articleIds.mapNotNull { categoryOfArticle[it]?.trim()?.takeIf(String::isNotBlank) }.toSet().forEach { cat ->
                byCategory.getOrPut(cat) { linkedSetOf() } += w.vocabId
            }
        }
        val themes = byCategory
            .filterValues { it.size >= MIN_WORDS }
            .map { (cat, ids) -> Deck(cat, cat, ids.toList()) }
            .sortedWith(compareByDescending<Deck> { it.vocabIds.size }.thenBy { it.label.lowercase(Locale.ROOT) })
        val austrian = words.filter { it.austrian }.map { it.vocabId }.distinct()
        return if (austrian.size >= MIN_WORDS) themes + Deck(AUSTRIAN_KEY, "", austrian) else themes
    }

    /** Si la gramática guardada marca la palabra como austriaca (clave «austrian» u otra regional). */
    fun isAustrian(grammar: Map<String, String>): Boolean = grammar.any { (k, v) ->
        k.trim().lowercase(Locale.ROOT) in setOf("austrian", "regional", "austriaco", "österreichisch") &&
            v.isNotBlank() && !v.equals("no", ignoreCase = true) && !v.equals("null", ignoreCase = true)
    }
}
