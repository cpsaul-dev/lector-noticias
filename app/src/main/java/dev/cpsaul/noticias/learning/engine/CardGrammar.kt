package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/** Género gramatical, para darle a cada artículo (der, die, das) su color en la tarjeta. */
enum class GrammaticalGender(val germanArticle: String) {
    MASCULINE("der"),
    FEMININE("die"),
    NEUTER("das")
}

/**
 * Lo que se lee de un vistazo en el reverso de una tarjeta:
 * - [headline]: la palabra como se aprende en alemán («die Regierung, -en», «an|kommen · ist angekommen»);
 * - [gender]: para colorear el artículo;
 * - [governs]: qué caso o preposición pide («+ Dativ»);
 * - [regionalNote]: uso austriaco u otra nota regional;
 * - [collocation]: combinaciones de palabras típicas («eine Entscheidung treffen»);
 * - [more]: el resto de la gramática, que solo se enseña si se pide.
 */
data class CardGrammar(
    val headline: String,
    val gender: GrammaticalGender? = null,
    val governs: String? = null,
    val regionalNote: String? = null,
    val collocation: String? = null,
    /** El resto de la gramática como (clave normalizada, valor): la interfaz pone la etiqueta en su idioma. */
    val moreEntries: List<Pair<String, String>> = emptyList()
) {
    /** El resto como texto, con la clave tal cual («Tense: Präteritum»). */
    val more: List<String> get() = moreEntries.map { (k, v) -> "${CardGrammarFormatter.labelFor(k)}: $v" }
}

object CardGrammarFormatter {

    // Claves que pide el prompt actual y alias de respuestas antiguas o en otros idiomas
    private val ARTICLE_KEYS = listOf("article", "artikel", "articulo", "artículo")
    private val GENDER_KEYS = listOf("gender", "genus", "genero", "género")
    private val PLURAL_KEYS = listOf("plural", "pluralform", "plural_form")
    private val PREFIX_KEYS = listOf("separableprefix", "separable_prefix", "prefix", "trennbaresprafix")
    private val AUX_KEYS = listOf("auxiliary", "hilfsverb", "auxiliar")
    private val PARTICIPLE_KEYS = listOf("partizipii", "partizip2", "partizip_ii", "pastparticiple", "participio")
    private val GOVERNS_KEYS = listOf("governs", "case", "kasus", "rektion", "caso")
    private val REGIONAL_KEYS = listOf("austrian", "regional", "austriaco", "österreichisch")
    private val COLLOCATION_KEYS = listOf("collocation", "collocations", "kollokation", "colocacion", "colocación")
    private val PLURALE_TANTUM_KEYS = listOf("pluraletantum", "plurale_tantum", "pluralonly", "onlyplural")
    private val REFLEXIVE_KEYS = listOf("reflexive", "reflexiv", "reflexivo")

    /** «yes», «true», «ja», «sí»: lo que la IA escribe para una clave de sí o no. */
    internal fun isYes(value: String?): Boolean {
        val v = value?.trim()?.lowercase(Locale.ROOT) ?: return false
        return v in setOf("yes", "true", "ja", "sí", "si", "1", "y")
    }

    fun format(
        lemma: String,
        surfaceForm: String,
        partOfSpeech: String,
        grammar: Map<String, String>,
        targetLang: String
    ): CardGrammar {
        val normalized = grammar
            .mapKeys { it.key.trim().lowercase(Locale.ROOT).replace(" ", "") }
            .mapValues { it.value.trim() }
            .filterValues { it.isNotBlank() && !it.equals("null", ignoreCase = true) && it != "-" }
        fun pick(keys: List<String>): String? = keys.firstNotNullOfOrNull { normalized[it] }
        val used = mutableSetOf<String>()
        fun take(keys: List<String>): String? {
            val key = keys.firstOrNull { normalized.containsKey(it) } ?: return null
            used += key
            return normalized[key]
        }

        val word = lemma.ifBlank { surfaceForm }.trim()
        val group = PartOfSpeech.group(partOfSpeech)
        val isGerman = targetLang.lowercase(Locale.ROOT).startsWith("de")

        val governs = take(GOVERNS_KEYS)
        val regional = take(REGIONAL_KEYS)
        val collocation = take(COLLOCATION_KEYS)

        var gender: GrammaticalGender? = null
        val headline = when {
            // Solo plural (die Eltern, die Leute): sin color de género, porque «die» aquí no es femenino
            isGerman && group != PosGroup.VERB && isYes(pick(PLURALE_TANTUM_KEYS)) -> {
                take(PLURALE_TANTUM_KEYS)
                take(ARTICLE_KEYS)
                take(GENDER_KEYS)
                take(PLURAL_KEYS)
                "die $word (Pl.)"
            }
            isGerman && (group == PosGroup.NOUN || pick(ARTICLE_KEYS) != null || pick(GENDER_KEYS) != null) &&
                group != PosGroup.VERB -> {
                val article = take(ARTICLE_KEYS)
                val genderValue = take(GENDER_KEYS)
                gender = genderFrom(article) ?: genderFrom(genderValue)
                val plural = take(PLURAL_KEYS)
                buildString {
                    gender?.let { append(it.germanArticle).append(' ') }
                    append(word)
                    pluralNotation(word, plural)?.let { append(", ").append(it) }
                }
            }
            isGerman && group == PosGroup.VERB -> {
                val prefix = take(PREFIX_KEYS)
                val aux = take(AUX_KEYS)
                val participle = take(PARTICIPLE_KEYS)
                val base = if (!prefix.isNullOrBlank() && word.lowercase(Locale.GERMAN).startsWith(prefix.lowercase(Locale.GERMAN)) &&
                    word.length > prefix.length
                ) {
                    word.substring(0, prefix.length) + "|" + word.substring(prefix.length)
                } else {
                    word
                }
                // Verbo reflexivo: «sich entscheiden» (si la IA no lo puso ya en el lema)
                val reflexive = isYes(pick(REFLEXIVE_KEYS)).also { if (it) take(REFLEXIVE_KEYS) }
                val withSich = if (reflexive && !base.lowercase(Locale.GERMAN).startsWith("sich ")) "sich $base" else base
                val perfect = listOfNotNull(auxForm(aux), participle).joinToString(" ")
                if (perfect.isBlank()) withSich else "$withSich · $perfect"
            }
            else -> word
        }

        val more = normalized
            .filterKeys { it !in used }
            .map { (k, v) -> k to v }

        return CardGrammar(
            headline = headline,
            gender = gender,
            governs = governs,
            regionalNote = regional,
            collocation = collocation,
            moreEntries = more
        )
    }

    fun genderFrom(value: String?): GrammaticalGender? {
        val v = value?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when {
            v == "der" || v == "m" || v.startsWith("mask") || v.startsWith("masc") -> GrammaticalGender.MASCULINE
            v == "die" || v == "f" || v.startsWith("fem") -> GrammaticalGender.FEMININE
            v == "das" || v == "n" || v.startsWith("neut") || v.startsWith("neu") -> GrammaticalGender.NEUTER
            else -> null
        }
    }

    /** «Regierungen» → «-en»; «Lehrer» → «-»; con cambio de vocal se deja la forma entera («Väter»). */
    fun pluralNotation(singular: String, plural: String?): String? {
        val p = plural?.trim()?.removePrefix("die ")?.trim() ?: return null
        if (p.isBlank()) return null
        if (p.startsWith("-")) return p
        if (p.equals(singular, ignoreCase = true)) return "-"
        if (p.startsWith(singular, ignoreCase = true)) return "-" + p.substring(singular.length)
        return p
    }

    private fun auxForm(aux: String?): String? {
        val a = aux?.trim()?.lowercase(Locale.GERMAN) ?: return null
        val hasBoth = (a.contains("haben") || a.contains("hat")) && (a.contains("sein") || a.contains("ist"))
        return when {
            // Verbos con los dos auxiliares (fahren: hat/ist gefahren)
            hasBoth -> "hat/ist"
            a.startsWith("sein") || a == "ist" -> "ist"
            a.startsWith("haben") || a == "hat" -> "hat"
            a.isBlank() -> null
            else -> aux.trim()
        }
    }

    internal fun labelFor(key: String): String = key.replaceFirstChar { it.titlecase(Locale.ROOT) }
}

/** Para no crear dos tarjetas de la misma palabra con el mismo sentido cuando la IA cambia la clave. */
object VocabularyMatcher {
    private val STOP = setOf(
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "a", "al",
        "the", "an", "to", "of", "der", "die", "das", "le", "les", "une", "des"
    )

    fun sameSense(
        lemmaA: String,
        posA: String,
        meaningA: String,
        lemmaB: String,
        posB: String,
        meaningB: String
    ): Boolean {
        if (!lemmaA.trim().equals(lemmaB.trim(), ignoreCase = true)) return false
        val ga = PartOfSpeech.group(posA)
        val gb = PartOfSpeech.group(posB)
        if (ga != null && gb != null && ga != gb) return false
        val a = meaningStems(meaningA)
        val b = meaningStems(meaningB)
        if (a.isEmpty() || b.isEmpty()) return false
        return a.intersect(b).isNotEmpty()
    }

    private fun meaningStems(meaning: String): Set<String> = meaning
        .lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}]+"))
        .filter { it.length >= 3 && it !in STOP }
        .map { it.take(5) }
        .toSet()
}
