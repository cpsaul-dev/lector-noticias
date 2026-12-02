package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.FsrsRating
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random

/**
 * Cola de una sesión de repaso con tarjetas.
 * Una tarjeta marcada «Otra vez» vuelve al final de la cola (paso de reaprendizaje del mismo día);
 * las demás notas la sacan de la sesión.
 */
data class ReviewSessionState(
    val queue: List<String>,
    val totalCards: Int,
    val reviewed: Int = 0,
    val failed: Int = 0
) {
    val current: String? get() = queue.firstOrNull()
    val isFinished: Boolean get() = queue.isEmpty()
    val remaining: Int get() = queue.size

    fun afterGrade(rating: FsrsRating): ReviewSessionState {
        val head = current ?: return this
        val rest = queue.drop(1)
        return if (rating == FsrsRating.AGAIN) {
            copy(queue = rest + head, reviewed = reviewed + 1, failed = failed + 1)
        } else {
            copy(queue = rest, reviewed = reviewed + 1)
        }
    }

    companion object {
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

object DictationEngine {
    const val OPTION_COUNT = 4
    const val BLANK = "_____"

    /**
     * Crea el ejercicio o devuelve null si la palabra no aparece en la frase
     * o no hay suficientes distractores distintos.
     */
    fun build(
        vocabId: String,
        sentence: String,
        answer: String,
        translation: String,
        distractorPool: List<String>,
        locale: Locale,
        random: Random
    ): DictationExercise? {
        val cleanSentence = sentence.trim()
        val cleanAnswer = answer.trim()
        if (cleanSentence.isBlank() || cleanAnswer.isBlank()) return null
        val span = UnicodeTextTokenizer.tokenizeWords(cleanSentence, locale)
            .firstOrNull { it.text.equals(cleanAnswer, ignoreCase = true) }
            ?: return null
        val shownAnswer = span.text
        val cloze = cleanSentence.replaceRange(span.start, span.end, BLANK)

        val answerKey = shownAnswer.lowercase(locale)
        val sentenceWords = UnicodeTextTokenizer.tokenizeWords(cleanSentence, locale)
            .map { it.text.lowercase(locale) }
            .toSet()
        val candidates = distractorPool
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.contains(' ') }
            .distinctBy { it.lowercase(locale) }
            .filter { it.lowercase(locale) != answerKey && it.lowercase(locale) !in sentenceWords }
        if (candidates.size < OPTION_COUNT - 1) return null

        // Se prefieren distractores de longitud parecida, para que no se adivine por la forma
        val distractors = candidates
            .shuffled(random)
            .sortedBy { kotlin.math.abs(it.length - shownAnswer.length) }
            .take((OPTION_COUNT - 1) * 2)
            .shuffled(random)
            .take(OPTION_COUNT - 1)
            .map { matchCase(it, shownAnswer, locale) }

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

    private fun matchCase(word: String, model: String, locale: Locale): String =
        if (model.firstOrNull()?.isUpperCase() == true) {
            word.replaceFirstChar { it.titlecase(locale) }
        } else {
            word
        }
}

/** Racha de días con algún repaso y repasos de hoy, calculados en la zona horaria del móvil. */
data class LearningDailyActivity(
    val reviewsToday: Int,
    val streakDays: Int
)

object LearningStreak {
    fun compute(
        reviewTimestamps: List<Long>,
        nowMillis: Long,
        zone: ZoneId
    ): LearningDailyActivity {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val days: Set<LocalDate> = reviewTimestamps
            .map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            .toSet()
        val reviewsToday = reviewTimestamps.count {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today
        }
        // La racha sigue viva hoy aunque aún no hayas repasado: cuenta desde ayer
        var day = if (today in days) today else today.minusDays(1)
        var streak = 0
        while (day in days) {
            streak++
            day = day.minusDays(1)
        }
        return LearningDailyActivity(reviewsToday = reviewsToday, streakDays = streak)
    }
}

/** Palabras que aún no dominas: las que consultaste o guardaste, sin consolidar ni marcar como sabidas. */
object UnknownWordMarker {
    fun spansToMark(text: String, markedForms: Set<String>, locale: Locale): List<IntRange> {
        if (markedForms.isEmpty() || text.isBlank()) return emptyList()
        return UnicodeTextTokenizer.tokenizeWords(text, locale)
            .filter { it.text.lowercase(locale) in markedForms }
            .map { it.start until it.end }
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
    val knownPercentAtLeast: Int?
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
