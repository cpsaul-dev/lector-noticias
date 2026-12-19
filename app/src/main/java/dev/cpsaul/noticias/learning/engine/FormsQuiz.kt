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
    enum class Kind { ARTICLE, AUXILIARY, PLURAL, CASE }

    /** La regla que explica la respuesta (1.24.0); la interfaz la escribe en su idioma. */
    enum class RuleKind { GENDER_SUFFIX, GENDER_SUFFIX_MOSTLY, GENDER_SUFFIX_EXCEPTION, PLURAL_EN, PLURAL_NEN, PLURAL_NONE, PLURAL_FEMININE_E, AUX_SEIN, AUX_HABEN, CASE_TWO_WAY }

    data class Rule(val kind: RuleKind, val suffix: String = "", val article: String = "")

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
        val answerLine: String,
        val rule: Rule? = null
    )

    val ARTICLES = listOf("der", "die", "das")
    val AUXILIARIES = listOf("haben", "sein")
    val CASES = listOf("Akkusativ", "Dativ", "Genitiv", "Akkusativ / Dativ")
    const val ROUND_SIZE = 8

    fun build(words: List<Word>, random: Random, count: Int = ROUND_SIZE): List<Item> {
        // Una pregunta por palabra, elegida al azar entre las que admite (artículo o plural, por ejemplo)
        val items = words.mapNotNull { w -> itemsFor(w).takeIf { it.isNotEmpty() }?.random(random) }
        // Primero las que estás aprendiendo; las conocidas solo si faltan
        val knownIds = words.filter { it.known }.map { it.vocabId }.toSet()
        val (known, learning) = items.partition { it.vocabId in knownIds }
        return (learning.shuffled(random) + known.shuffled(random)).take(count)
    }

    fun itemFor(word: Word): Item? = itemsFor(word).firstOrNull()

    /** Todas las preguntas que admite una palabra: artículo, plural, auxiliar o caso. */
    fun itemsFor(word: Word): List<Item> {
        if (word.sentence.isBlank()) return emptyList()
        val g = word.grammar.mapKeys { it.key.trim().lowercase(Locale.ROOT).replace(" ", "") }.mapValues { it.value.trim() }
        val focus = listOf(word.surfaceForm, word.lemma).firstOrNull { it.isNotBlank() && word.sentence.contains(it) }
            ?: return emptyList()
        return listOfNotNull(basicItem(word), pluralItem(word, g, focus), caseItem(word, g, focus))
    }

    private fun basicItem(word: Word): Item? {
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
                answerLine = "${gender.germanArticle} ${word.lemma.ifBlank { word.surfaceForm }}",
                rule = GenderHints.hintFor(word.lemma.ifBlank { word.surfaceForm }, gender)?.let { (hint, exception) ->
                    Rule(
                        when {
                            exception -> RuleKind.GENDER_SUFFIX_EXCEPTION
                            hint.always -> RuleKind.GENDER_SUFFIX
                            else -> RuleKind.GENDER_SUFFIX_MOSTLY
                        },
                        suffix = hint.suffix,
                        article = hint.gender.germanArticle
                    )
                }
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
                answerLine = line,
                rule = Rule(if (sein) RuleKind.AUX_SEIN else RuleKind.AUX_HABEN)
            )
        }
        return null
    }
    // --- Plural (1.24.0) ---

    /** El plural completo («Regierungen») a partir de lo guardado: «-en», «¨-er», «die Regierungen»… */
    fun resolvePlural(singular: String, plural: String?): String? {
        val raw = plural?.trim()?.removePrefix("die ")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (raw.contains(' ') || raw.contains('/') || raw.contains(',')) return null
        val umlautMark = raw.contains('¨') || raw.contains('\u0308')
        val clean = raw.replace("¨", "").replace("\u0308", "")
        if (!clean.startsWith("-")) return clean.takeIf { it.first().isLetter() }
        val ending = clean.removePrefix("-")
        if (ending.any { !it.isLetter() }) return null
        val base = if (umlautMark) umlaut(singular) ?: return null else singular
        return base + ending
    }

    /** Pone la diéresis en la última vocal que la admite («Vater» → «Väter», «Haus» → «Häus»). */
    fun umlaut(word: String): String? {
        val lower = word.lowercase(Locale.GERMAN)
        val au = lower.lastIndexOf("au")
        val single = lower.indexOfLast { it == 'a' || it == 'o' || it == 'u' }
        if (au >= 0 && au + 1 == single) {
            return word.substring(0, au) + (if (word[au].isUpperCase()) "Ä" else "ä") + word.substring(au + 1)
        }
        if (single < 0) return null
        val c = word[single]
        val repl = when (c) { 'a' -> 'ä'; 'o' -> 'ö'; 'u' -> 'ü'; 'A' -> 'Ä'; 'O' -> 'Ö'; 'U' -> 'Ü'; else -> return null }
        return word.substring(0, single) + repl + word.substring(single + 1)
    }

    /** Plurales que existen en alemán para una palabra así: de aquí salen las opciones falsas. */
    fun pluralCandidates(singular: String): List<String> {
        val s = singular.trim()
        val l = s.lowercase(Locale.GERMAN)
        val out = linkedSetOf<String>()
        if (l.endsWith("e") || l.endsWith("el") || l.endsWith("er")) out += s + "n" else out += s + "en"
        if (!l.endsWith("e")) out += s + "e"
        out += s + "er"
        out += s + "s"
        out += s
        umlaut(s)?.let { u ->
            if (!l.endsWith("e")) out += u + "e"
            out += u + "er"
            out += u
        }
        return out.toList()
    }

    private fun pluralItem(word: Word, g: Map<String, String>, focus: String): Item? {
        if (PartOfSpeech.group(word.partOfSpeech) != PosGroup.NOUN) return null
        if (CardGrammarFormatter.isYes(g["pluraletantum"])) return null
        val singular = word.lemma.ifBlank { word.surfaceForm }.trim()
        if (singular.isBlank() || singular.contains(' ')) return null
        val plural = resolvePlural(singular, g["plural"] ?: g["pluralform"]) ?: return null
        val distractors = pluralCandidates(singular).filter { !it.equals(plural, ignoreCase = false) }
        if (distractors.size < 3) return null
        val options = (distractors.take(3) + plural).sortedBy { it.length }.map { "die $it" }
        val gender = CardGrammarFormatter.genderFrom(g["article"] ?: g["artikel"] ?: g["gender"] ?: g["genus"])
        val article = gender?.germanArticle?.let { "$it " }.orEmpty()
        return Item(
            vocabId = word.vocabId,
            kind = Kind.PLURAL,
            sentence = word.sentence,
            focus = focus,
            options = options,
            correctIndex = options.indexOf("die $plural"),
            answerLine = "$article$singular · die $plural",
            rule = pluralRule(singular, plural, gender)
        )
    }

    /** Reglas de plural que casi no fallan, y solo si coinciden con la respuesta. */
    fun pluralRule(singular: String, plural: String, gender: GrammaticalGender?): Rule? {
        val l = singular.lowercase(Locale.GERMAN)
        val ending = if (plural.startsWith(singular)) plural.substring(singular.length) else null
        listOf("ung", "heit", "keit", "schaft", "ion", "tät").firstOrNull { l.endsWith(it) }?.let {
            return if (ending == "en") Rule(RuleKind.PLURAL_EN, suffix = it) else null
        }
        if (l.endsWith("in") && gender == GrammaticalGender.FEMININE && ending == "nen") return Rule(RuleKind.PLURAL_NEN, suffix = "in")
        listOf("chen", "lein").firstOrNull { l.endsWith(it) }?.let {
            return if (ending == "") Rule(RuleKind.PLURAL_NONE, suffix = it) else null
        }
        if (l.endsWith("e") && gender == GrammaticalGender.FEMININE && ending == "n") return Rule(RuleKind.PLURAL_FEMININE_E, suffix = "e")
        return null
    }

    // --- Caso que pide (1.24.0) ---

    /** Índice en [CASES] según lo guardado («+ Dativ», «Akk.», «dative»…); null si no está claro. */
    fun caseIndex(governs: String?): Int? {
        val v = governs?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        val akk = Regex("akk|acc|acus").containsMatchIn(v)
        val dat = Regex("dat").containsMatchIn(v)
        val gen = Regex("gen(?!er)").containsMatchIn(v)
        if (Regex("nom").containsMatchIn(v)) return null
        return when {
            akk && dat && !gen -> 3
            akk && !dat && !gen -> 0
            dat && !akk && !gen -> 1
            gen && !akk && !dat -> 2
            else -> null
        }
    }

    private fun caseItem(word: Word, g: Map<String, String>, focus: String): Item? {
        val governs = listOf("governs", "case", "kasus", "rektion", "caso").firstNotNullOfOrNull { g[it] }
        val index = caseIndex(governs) ?: return null
        val lemma = word.lemma.ifBlank { word.surfaceForm }
        return Item(
            vocabId = word.vocabId,
            kind = Kind.CASE,
            sentence = word.sentence,
            focus = focus,
            options = CASES,
            correctIndex = index,
            answerLine = "$lemma ${governs.orEmpty().trim()}".trim(),
            rule = if (index == 3) Rule(RuleKind.CASE_TWO_WAY) else null
        )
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
