package dev.cpsaul.noticias.learning.engine

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** La práctica que «Empezar» añade después de las tarjetas (1.28.0). */
enum class SuggestedPractice { DICTATION, GRAMMAR, FORMS, WORD_ORDER }

/**
 * La sesión de hoy de la portada de Aprender: un solo botón «Empezar» que hace la ronda de
 * tarjetas que toca y después una práctica corta elegida por la app. Sin IA y sin red.
 *
 * Qué práctica:
 * 1. La que dejaste a medias hoy (dictado y luego gramática).
 * 2. Gramática si el cuaderno dice que una familia te cuesta.
 * 3. Si no, una rotación por días: dictado, formas y ordena la frase (formas solo en alemán).
 */
object DailySession {
    /** Unos 20 segundos por tarjeta, contando la vuelta y la nota. */
    const val SECONDS_PER_CARD = 20

    fun suggest(
        dictationLeft: Int,
        grammarLeft: Int,
        grammarNeedsPractice: Boolean,
        isGerman: Boolean,
        epochDay: Long
    ): SuggestedPractice {
        if (dictationLeft > 0) return SuggestedPractice.DICTATION
        if (grammarLeft > 0 || grammarNeedsPractice) return SuggestedPractice.GRAMMAR
        val rotation = if (isGerman) {
            listOf(SuggestedPractice.DICTATION, SuggestedPractice.FORMS, SuggestedPractice.WORD_ORDER)
        } else {
            listOf(SuggestedPractice.DICTATION, SuggestedPractice.WORD_ORDER)
        }
        return rotation[Math.floorMod(epochDay, rotation.size.toLong()).toInt()]
    }

    /** Tarjetas de la ronda: las que tocan, como mucho una ronda. */
    fun cardsInRound(due: Int, roundSize: Int = ReviewSessionPlanner.SESSION_SIZE): Int =
        min(max(due, 0), roundSize)

    /** Minutos aproximados de toda la sesión (tarjetas + práctica), al menos 1. */
    fun minutes(cards: Int, practiceMinutes: Int): Int =
        max(1, ceil(cards * SECONDS_PER_CARD / 60.0).toInt() + max(practiceMinutes, 0))
}
