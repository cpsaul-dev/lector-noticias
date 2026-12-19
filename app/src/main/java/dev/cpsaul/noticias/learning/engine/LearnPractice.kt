package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.FsrsRating
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random

/**
 * Cola de una sesión de repaso con tarjetas.
 * Una tarjeta marcada «Otra vez» vuelve al final de la cola (paso de reaprendizaje del mismo día)
 * como mucho [MAX_REQUEUES] veces por ronda; después sale y FSRS la trae en la ronda siguiente, para
 * que una palabra difícil no deje la ronda sin terminar. Las demás notas la sacan de la sesión.
 */
data class ReviewSessionState(
    val queue: List<String>,
    val totalCards: Int,
    val reviewed: Int = 0,
    val failed: Int = 0,
    val requeues: Map<String, Int> = emptyMap(),
    /** Tarjetas apartadas en esta ronda (palabras que se resisten); no cuentan como repasadas. */
    val skipped: Int = 0
) {
    /** Cambia con cada paso (nota o apartar): la tarjeta siguiente sale boca arriba. */
    val step: Int get() = reviewed + skipped

    /** «Apartar 2 semanas»: la tarjeta actual sale de la ronda sin nota. */
    fun skipCurrent(): ReviewSessionState {
        val head = current ?: return this
        return copy(queue = queue.drop(1).filter { it != head }, skipped = skipped + 1)
    }

    val current: String? get() = queue.firstOrNull()
    val isFinished: Boolean get() = queue.isEmpty()
    val remaining: Int get() = queue.size

    fun afterGrade(rating: FsrsRating): ReviewSessionState {
        val head = current ?: return this
        val rest = queue.drop(1)
        return if (rating == FsrsRating.AGAIN) {
            val times = requeues[head] ?: 0
            val again = if (times < MAX_REQUEUES) rest + head else rest
            copy(queue = again, reviewed = reviewed + 1, failed = failed + 1, requeues = requeues + (head to times + 1))
        } else {
            copy(queue = rest, reviewed = reviewed + 1)
        }
    }

    companion object {
        /** Veces que «Otra vez» devuelve una tarjeta a la cola en una misma ronda. */
        const val MAX_REQUEUES = 2

        fun start(vocabIds: List<String>): ReviewSessionState {
            val distinct = vocabIds.distinct()
            return ReviewSessionState(queue = distinct, totalCards = distinct.size)
        }
    }
}

/** Un ejercicio de dictado: oyes la frase entera y eliges la palabra que falta. */
data class DictationExercise(
    val vocabId: String,
    val fullSentence: String,
    val clozeSentence: String,
    val answer: String,
    val options: List<String>,
    val correctIndex: Int,
    val translation: String
)

/** Una palabra que puede servir de distractor; [partOfSpeech] es null si no lo sabemos (lista de frecuencia). */
data class DistractorCandidate(val text: String, val partOfSpeech: String? = null)

/** Grupos gramaticales amplios, para comparar categorías que la IA escribe de formas distintas. */
enum class PosGroup { NOUN, VERB, ADJECTIVE, ADVERB, FUNCTION, OTHER }

object PartOfSpeech {
    fun group(pos: String?): PosGroup? {
        val p = pos?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (p.isBlank()) return null
        return when {
            listOf("noun", "nomen", "substantiv", "sustantivo", "propn", "proper").any { p.contains(it) } -> PosGroup.NOUN
            listOf("aux", "verb", "verbo").any { p.contains(it) } -> PosGroup.VERB
            listOf("adj", "adjetivo").any { p.contains(it) } -> PosGroup.ADJECTIVE
            listOf("adv", "adverbio").any { p.contains(it) } -> PosGroup.ADVERB
            listOf(
                "det", "art", "pron", "prep", "adp", "conj", "cconj", "sconj", "part", "präp", "konj"
            ).any { p.contains(it) } -> PosGroup.FUNCTION
            else -> PosGroup.OTHER
        }
    }
}

object DictationEngine {
    const val OPTION_COUNT = 4
    const val BLANK = "_____"

    /** Palabras funcionales del alemán: se descartan sin entender la frase, así que no sirven de distractor. */
    private val GERMAN_FUNCTION_WORDS = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "eines",
        "und", "oder", "aber", "denn", "sondern", "doch", "dass", "weil", "wenn", "als", "ob", "wie",
        "nicht", "kein", "keine", "auch", "noch", "schon", "nur", "sehr", "so", "zu", "um", "an",
        "auf", "aus", "bei", "mit", "nach", "von", "vor", "für", "durch", "gegen", "ohne", "über",
        "unter", "zwischen", "in", "im", "am", "zum", "zur", "vom", "beim", "ins", "ich", "du", "er",
        "sie", "es", "wir", "ihr", "man", "sich", "mich", "dich", "uns", "euch", "ihm", "ihn", "ihnen",
        "sein", "seine", "ihre", "mein", "dein", "unser", "dies", "diese", "dieser", "dieses", "was",
        "wer", "wo", "hier", "da", "dort", "ja", "nein", "ist", "sind", "war", "hat", "haben", "wird",
        "werden", "wurde", "kann", "muss", "soll", "will", "bis", "seit", "während", "etwa", "rund"
    )

    /** Terminaciones típicas de sustantivos alemanes, para sacar sustantivos de una lista en minúsculas. */
    private val GERMAN_NOUN_SUFFIXES = listOf(
        "ung", "heit", "keit", "schaft", "tion", "sion", "tät", "nis", "ment", "tum", "ling", "ismus", "ist", "chen"
    )

    /** Compatibilidad: distractores sin categoría gramatical. */
    fun build(
        vocabId: String,
        sentence: String,
        answer: String,
        translation: String,
        distractorPool: List<String>,
        locale: Locale,
        random: Random
    ): DictationExercise? = build(
        vocabId = vocabId,
        sentence = sentence,
        answer = answer,
        translation = translation,
        answerPartOfSpeech = null,
        candidates = distractorPool.map { DistractorCandidate(it) },
        locale = locale,
        random = random
    )

    /**
     * Crea el ejercicio o devuelve null si la palabra no aparece en la frase
     * o no hay suficientes distractores distintos.
     * Los distractores son de la misma clase de palabra (en alemán, un sustantivo solo compite con
     * sustantivos, que también llevan mayúscula), sin palabras funcionales y, si se puede, con la misma
     * terminación y una longitud parecida: así hay que entender la frase para acertar.
     */
    fun build(
        vocabId: String,
        sentence: String,
        answer: String,
        translation: String,
        answerPartOfSpeech: String?,
        candidates: List<DistractorCandidate>,
        locale: Locale,
        random: Random
    ): DictationExercise? {
        val cleanSentence = sentence.trim()
        val cleanAnswer = answer.trim()
        if (cleanSentence.isBlank() || cleanAnswer.isBlank()) return null
        val tokens = UnicodeTextTokenizer.tokenizeWords(cleanSentence, locale)
        val span = tokens.firstOrNull { it.text.equals(cleanAnswer, ignoreCase = true) } ?: return null
        val shownAnswer = span.text
        val cloze = cleanSentence.replaceRange(span.start, span.end, BLANK)

        val isGerman = locale.language == "de"
        val answerKey = shownAnswer.lowercase(locale)
        val sentenceWords = tokens.map { it.text.lowercase(locale) }.toSet()
        val answerGroup = PartOfSpeech.group(answerPartOfSpeech)
        val answerIsNoun = isGerman && (
            answerGroup == PosGroup.NOUN ||
                (answerGroup == null && span.start > 0 && shownAnswer.first().isUpperCase())
            )
        val answerIsFunction = answerGroup == PosGroup.FUNCTION || (isGerman && answerKey in GERMAN_FUNCTION_WORDS)

        fun isNoun(c: DistractorCandidate): Boolean {
            val g = PartOfSpeech.group(c.partOfSpeech)
            return g == PosGroup.NOUN || (g == null && c.text.first().isUpperCase())
        }

        val clean = candidates
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotBlank() && !it.text.contains(' ') }
            .distinctBy { it.text.lowercase(locale) }
            .filter { it.text.lowercase(locale) != answerKey && it.text.lowercase(locale) !in sentenceWords }
            .filter { answerIsFunction || !(isGerman && it.text.lowercase(locale) in GERMAN_FUNCTION_WORDS) }

        // Sustantivos de la lista de frecuencia (en minúscula y sin categoría): por la terminación
        fun looksLikeLowercaseNoun(c: DistractorCandidate): Boolean =
            c.partOfSpeech == null && GERMAN_NOUN_SUFFIXES.any { c.text.lowercase(locale).endsWith(it) }

        var pool = if (isGerman) {
            if (answerIsNoun) clean.filter { isNoun(it) } else clean.filter { !isNoun(it) && !looksLikeLowercaseNoun(it) }
        } else {
            clean
        }
        if (isGerman && answerIsNoun && pool.size < OPTION_COUNT - 1) {
            // Faltan sustantivos en tu vocabulario: se completan con los de la lista con terminación de sustantivo
            pool = pool + clean
                .filter { !isNoun(it) && it.partOfSpeech == null }
                .filter { w -> GERMAN_NOUN_SUFFIXES.any { w.text.lowercase(locale).endsWith(it) } }
                .map { it.copy(text = it.text.replaceFirstChar { c -> c.titlecase(locale) }, partOfSpeech = "noun") }
        }
        if (pool.size < OPTION_COUNT - 1) return null

        val ending = answerKey.takeLast(2)
        // De oído: primero las que suenan parecido (Stadt / Staat / statt, schon / schön), que obligan
        // a escuchar; después, misma clase de palabra, misma terminación y largo parecido
        val distractors = pool
            .shuffled(random)
            .sortedWith(
                compareBy<DistractorCandidate> {
                    if (isGerman && PhoneticKey.soundsAlike(it.text, shownAnswer)) 0 else 1
                }
                    .thenBy {
                        val g = PartOfSpeech.group(it.partOfSpeech)
                        if (answerGroup != null && g == answerGroup) 0 else 1
                    }
                    .thenBy { if (it.text.lowercase(locale).endsWith(ending)) 0 else 1 }
                    .thenBy { kotlin.math.abs(it.text.length - shownAnswer.length) }
            )
            .let { sorted ->
                val alike = if (isGerman) sorted.takeWhile { PhoneticKey.soundsAlike(it.text, shownAnswer) } else emptyList()
                // Las parecidas siempre entran; el resto, con algo de variedad
                val rest = sorted.drop(alike.size).take((OPTION_COUNT - 1) * 2).shuffled(random)
                (alike.take(OPTION_COUNT - 1) + rest).take(OPTION_COUNT - 1)
            }
            .map { if (isGerman && answerIsNoun) it.text else matchCase(it.text, shownAnswer, locale) }

        val options = (distractors + shownAnswer).shuffled(random)
        return DictationExercise(
            vocabId = vocabId,
            fullSentence = cleanSentence,
            clozeSentence = cloze,
            answer = shownAnswer,
            options = options,
            correctIndex = options.indexOf(shownAnswer),
            translation = translation
        )
    }

    /** Copia la mayúscula o la minúscula inicial de la respuesta, en los dos sentidos. */
    private fun matchCase(word: String, model: String, locale: Locale): String =
        if (model.firstOrNull()?.isUpperCase() == true) {
            word.replaceFirstChar { it.titlecase(locale) }
        } else {
            word.replaceFirstChar { it.lowercase(locale) }
        }
}

/**
 * Qué tarjetas entran en una ronda de repaso. Las rondas son cortas y tienen final, y cada día entra
 * un número limitado de palabras nuevas: si guardas 40 palabras de golpe, no llegan todas a la vez.
 */
object ReviewSessionPlanner {
    /** Tarjetas por ronda. */
    const val SESSION_SIZE = 10

    /** Palabras nuevas (sin repasar nunca) que entran cada día. Las demás esperan sin contar como atrasadas. */
    const val NEW_CARDS_PER_DAY = 10

    data class Candidate(val id: String, val isNew: Boolean, val dueMillis: Long)

    /** Los repasos primero (por fecha), y después las nuevas que caben hoy. */
    fun availableToday(due: List<Candidate>, newAlreadyToday: Int, newPerDay: Int = NEW_CARDS_PER_DAY): List<String> {
        val reviews = due.filter { !it.isNew }.sortedBy { it.dueMillis }
        val newAllowed = (newPerDay - newAlreadyToday).coerceAtLeast(0)
        val news = due.filter { it.isNew }.sortedBy { it.dueMillis }.take(newAllowed)
        return (reviews + news).map { it.id }
    }

    fun nextRound(
        due: List<Candidate>,
        newAlreadyToday: Int,
        newPerDay: Int = NEW_CARDS_PER_DAY,
        sessionSize: Int = SESSION_SIZE
    ): List<String> = availableToday(due, newAlreadyToday, newPerDay).take(sessionSize)
}

/**
 * Racha de días con práctica y repasos de hoy, calculados en la zona horaria del móvil.
 * [activeDaysThisMonth] cuenta los días con práctica del mes en curso.
 */
data class LearningDailyActivity(
    val reviewsToday: Int,
    val streakDays: Int,
    val activeDaysThisMonth: Int = 0,
    /** Días con práctica o lectura de lunes a hoy (objetivo semanal, 1.22.0). */
    val activeDaysThisWeek: Int = 0,
    /** Días de esta semana con actividad (1 = lunes … 7 = domingo), para los puntos de la semana (1.28.0). */
    val activeWeekdays: Set<Int> = emptySet(),
    /** Hoy de 1 (lunes) a 7 (domingo). */
    val todayWeekday: Int = 1
)

object LearningStreak {
    /** Días que se perdonan: uno por cada 7, para que un mal día no borre la racha. */
    const val GRACE_WINDOW_DAYS = 7L

    /**
     * [reviewTimestamps] son repasos y dictados (cuentan para el objetivo de hoy);
     * [otherActivityTimestamps] es otra práctica que mantiene la racha, como la lectura.
     */
    fun compute(
        reviewTimestamps: List<Long>,
        nowMillis: Long,
        zone: ZoneId,
        otherActivityTimestamps: List<Long> = emptyList()
    ): LearningDailyActivity {
        fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = day(nowMillis)
        val days: Set<LocalDate> = (reviewTimestamps + otherActivityTimestamps).map(::day).toSet()
        val reviewsToday = reviewTimestamps.count { day(it) == today }

        // La racha sigue viva hoy aunque aún no hayas practicado: cuenta desde ayer.
        // Un día sin práctica se perdona una vez cada 7 días; dos seguidos la cortan.
        var cursor = if (today in days) today else today.minusDays(1)
        var streak = 0
        var lastGrace: LocalDate? = null
        while (true) {
            if (cursor in days) {
                streak++
            } else {
                val graceAvailable = lastGrace == null ||
                    java.time.temporal.ChronoUnit.DAYS.between(cursor, lastGrace) >= GRACE_WINDOW_DAYS
                val previousIsActive = cursor.minusDays(1) in days
                if (!graceAvailable || !previousIsActive) break
                lastGrace = cursor
            }
            cursor = cursor.minusDays(1)
        }
        val activeThisMonth = days.count { it.year == today.year && it.month == today.month }
        return LearningDailyActivity(
            reviewsToday = reviewsToday,
            streakDays = streak,
            activeDaysThisMonth = activeThisMonth,
            activeDaysThisWeek = WeeklyGoal.activeDaysThisWeek(reviewTimestamps + otherActivityTimestamps, nowMillis, zone),
            activeWeekdays = WeeklyGoal.activeWeekdays(reviewTimestamps + otherActivityTimestamps, nowMillis, zone),
            todayWeekday = today.dayOfWeek.value
        )
    }
}

/** La frase con la palabra tapada, para el paso de producción de una tarjeta ya dominada. */
object ProductionStep {
    const val MIN_REPS = 3
    const val MIN_CONSECUTIVE_GOOD = 2

    /**
     * Si esta tarjeta pide recordar la palabra en alemán hoy: solo con palabras ya dominadas, y una
     * de cada tres más o menos (depende de la palabra y del día, así no cambia al girar la pantalla).
     */
    fun shouldAsk(vocabId: String, reps: Int, consecutiveGood: Int, epochDay: Long): Boolean {
        if (reps < MIN_REPS || consecutiveGood < MIN_CONSECUTIVE_GOOD) return false
        return Math.floorMod((vocabId.hashCode().toLong() * 31L + epochDay), 3L) == 0L
    }

    /** La frase con la primera aparición de la palabra tapada, o null si no aparece. */
    fun cloze(sentence: String, forms: Set<String>, locale: Locale): String? {
        if (sentence.isBlank() || forms.isEmpty()) return null
        val lower = forms.map { it.lowercase(locale) }.toSet()
        val span = UnicodeTextTokenizer.tokenizeWords(sentence, locale)
            .firstOrNull { it.text.lowercase(locale) in lower } ?: return null
        return sentence.replaceRange(span.start, span.end, DictationEngine.BLANK)
    }
}

/** Palabras que aún no dominas: las que guardaste para repasar, sin consolidar ni marcar como sabidas. */
object UnknownWordMarker {
    fun spansToMark(text: String, markedForms: Set<String>, locale: Locale): List<IntRange> {
        if (markedForms.isEmpty() || text.isBlank()) return emptyList()
        return UnicodeTextTokenizer.tokenizeWords(text, locale)
            .filter { it.text.lowercase(locale) in markedForms }
            .map { it.start until it.end }
    }

    /**
     * Como [spansToMark], y si la palabra es un verbo separable que en la frase va partido
     * («kündigt … an»), marca también el prefijo suelto que va detrás del verbo.
     */
    fun spansWithSeparablePrefix(
        text: String,
        markedForms: Set<String>,
        separablePrefix: String?,
        locale: Locale
    ): List<IntRange> {
        val base = spansToMark(text, markedForms, locale)
        val prefix = separablePrefix?.trim()?.lowercase(locale).orEmpty()
        if (prefix.isBlank()) return base
        val tokens = UnicodeTextTokenizer.tokenizeWords(text, locale)
        // La forma conjugada va sin prefijo («kündigt» de «ankündigen»): se busca por la raíz
        val stems = markedForms.filter { it.startsWith(prefix) && it.length > prefix.length }
            .map { it.removePrefix(prefix).removeSuffix("en").removeSuffix("n") }
            .filter { it.length >= 3 }
        val verb = tokens.firstOrNull { it.text.lowercase(locale) in markedForms }
            ?: tokens.firstOrNull { t -> stems.any { t.text.lowercase(locale).startsWith(it) } }
            ?: return base
        val particle = tokens.lastOrNull { it.start > verb.start && it.text.lowercase(locale) == prefix } ?: return base
        return (base + listOf(verb.start until verb.end, particle.start until particle.end)).distinct().sortedBy { it.first }
    }
}

/** Cuál de tus frases reales sale hoy para una palabra: cambia cada día y es estable dentro del día. */
object ContextRotation {
    fun pick(sentences: List<String>, vocabId: String, epochDay: Long): String? {
        if (sentences.isEmpty()) return null
        val index = Math.floorMod(epochDay + vocabId.hashCode().toLong(), sentences.size.toLong()).toInt()
        return sentences[index]
    }
}

/**
 * Lo que sabemos de verdad de un artículo según tus datos: palabras que ya conoces y que estás aprendiendo.
 * Nunca se da por conocida una palabra que no está en tu vocabulario.
 */
data class ArticleWordStats(
    /** Palabras distintas del artículo que ya conoces. */
    val knownWords: Int,
    /** Palabras distintas del artículo que guardaste y aún estás aprendiendo. */
    val learningWords: Int,
    /** Porcentaje mínimo del texto que conoces; null mientras no haya datos suficientes. */
    val knownPercentAtLeast: Int?,
    /** Nivel aproximado del texto original (A2–C1), sin IA; null si es muy corto. */
    val estimatedLevel: dev.cpsaul.noticias.learning.model.CefrLevel? = null
) {
    val isEmpty: Boolean get() = knownWords == 0 && learningWords == 0 && knownPercentAtLeast == null
}

object ArticleWordCounter {
    /** Hasta que no conoces al menos estas palabras, el porcentaje no dice nada y no se enseña. */
    const val MIN_KNOWN_WORDS_FOR_PERCENT = 300

    fun compute(
        text: String,
        locale: Locale,
        knownForms: Set<String>,
        learningForms: Set<String>,
        knownVocabularySize: Int
    ): ArticleWordStats {
        val tokens = UnicodeTextTokenizer.tokenizeWords(text, locale).map { it.text.lowercase(locale) }
        if (tokens.isEmpty()) return ArticleWordStats(0, 0, null)
        val distinct = tokens.toSet()
        val known = distinct.count { it in knownForms }
        val learning = distinct.count { it !in knownForms && it in learningForms }
        val percent = if (knownVocabularySize >= MIN_KNOWN_WORDS_FOR_PERCENT) {
            (tokens.count { it in knownForms } * 100) / tokens.size
        } else {
            null
        }
        return ArticleWordStats(knownWords = known, learningWords = learning, knownPercentAtLeast = percent)
    }
}
