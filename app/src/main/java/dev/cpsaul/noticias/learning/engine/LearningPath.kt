package dev.cpsaul.noticias.learning.engine

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Todas las prácticas de Aprender. [name] se guarda en disco: no renombrar. */
enum class LearningPractice { REVIEW, DECK, DICTATION, NUMBERS, FORMS, GRAMMAR, WORD_ORDER, PRONUNCIATION, WRITING }

/**
 * Los cuatro pasos del camino (1.36.0), de lo fácil a lo difícil: recuerdas la palabra, la reconoces
 * al oído, la usas bien en la frase y al final la dices o la escribes tú. [name] se guarda en disco.
 */
enum class PathStep(val practices: List<LearningPractice>) {
    RECALL(listOf(LearningPractice.REVIEW, LearningPractice.DECK)),
    LISTEN(listOf(LearningPractice.DICTATION, LearningPractice.NUMBERS)),
    BUILD(listOf(LearningPractice.FORMS, LearningPractice.GRAMMAR, LearningPractice.WORD_ORDER)),
    USE(listOf(LearningPractice.PRONUNCIATION, LearningPractice.WRITING));

    companion object {
        fun of(practice: LearningPractice): PathStep = entries.first { practice in it.practices }
    }
}

/** Lo que llevas hoy: pasos hechos y pasos sin material (sus frases aún no existen). */
data class PathProgress(
    val done: Set<PathStep> = emptySet(),
    val skipped: Set<PathStep> = emptySet()
) {
    fun withDone(step: PathStep) = PathProgress(done + step, skipped - step)
    fun withSkipped(step: PathStep) = if (step in done) this else copy(skipped = skipped + step)
}

/** Lo que hace falta saber para elegir los ejercicios de hoy. */
data class PathInputs(
    val dueCards: Int,
    val isGerman: Boolean,
    /** Gramática y Escribir necesitan la IA elegida. */
    val aiAvailable: Boolean,
    /** Pronunciar necesita el reconocimiento de voz del propio móvil. */
    val speechAvailable: Boolean,
    val dictationLeft: Int = 0,
    val grammarLeft: Int = 0,
    val grammarNeedsPractice: Boolean = false,
    val epochDay: Long
)

enum class StepStatus { DONE, NOTHING_TODAY, PENDING }

/** Un paso tal como sale en la portada: su estado y el ejercicio de hoy. */
data class PathStepPlan(val step: PathStep, val practice: LearningPractice, val status: StepStatus)

/** El camino de hoy: qué ejercicio toca en cada paso y cuál es el siguiente. Sin IA y sin red. */
object LearningPath {
    /** Unos 20 segundos por tarjeta, contando la vuelta y la nota. */
    const val SECONDS_PER_CARD = 20

    fun plan(inputs: PathInputs, progress: PathProgress): List<PathStepPlan> = PathStep.entries.map { step ->
        val practice = todayPractice(step, inputs)
        val status = when {
            step in progress.done -> StepStatus.DONE
            step in progress.skipped || practice == null -> StepStatus.NOTHING_TODAY
            step == PathStep.RECALL && inputs.dueCards <= 0 -> StepStatus.NOTHING_TODAY
            else -> StepStatus.PENDING
        }
        PathStepPlan(step, practice ?: step.practices.first(), status)
    }

    /** El primer paso que queda por hacer; null si el camino de hoy está completo. */
    fun next(plan: List<PathStepPlan>): PathStepPlan? = plan.firstOrNull { it.status == StepStatus.PENDING }

    /** El ejercicio de hoy de un paso; null si en este móvil no hay ninguno posible. */
    fun todayPractice(step: PathStep, inputs: PathInputs): LearningPractice? = when (step) {
        PathStep.RECALL -> LearningPractice.REVIEW
        PathStep.LISTEN -> when {
            inputs.dictationLeft > 0 || !inputs.isGerman -> LearningPractice.DICTATION
            // Dos días de dictado y uno de números
            Math.floorMod(inputs.epochDay, 3L) == 2L -> LearningPractice.NUMBERS
            else -> LearningPractice.DICTATION
        }
        PathStep.BUILD -> {
            val grammarFirst = inputs.aiAvailable &&
                (inputs.grammarLeft > 0 || (inputs.grammarNeedsPractice && Math.floorMod(inputs.epochDay, 2L) == 0L))
            if (grammarFirst) {
                LearningPractice.GRAMMAR
            } else {
                rotate(step.practices.filter { isAvailable(it, inputs) }, inputs.epochDay)
            }
        }
        PathStep.USE -> rotate(step.practices.filter { isAvailable(it, inputs) }, inputs.epochDay)
    }

    /** Si el ejercicio puede salir solo en el camino. Los demás se siguen pudiendo elegir a mano. */
    private fun isAvailable(practice: LearningPractice, inputs: PathInputs): Boolean = when (practice) {
        LearningPractice.NUMBERS, LearningPractice.FORMS -> inputs.isGerman
        LearningPractice.GRAMMAR, LearningPractice.WRITING -> inputs.aiAvailable
        LearningPractice.PRONUNCIATION -> inputs.speechAvailable
        else -> true
    }

    private fun rotate(options: List<LearningPractice>, epochDay: Long): LearningPractice? =
        if (options.isEmpty()) null else options[Math.floorMod(epochDay, options.size.toLong()).toInt()]

    /** Tarjetas de la ronda: las que tocan, como mucho una ronda. */
    fun cardsInRound(due: Int): Int = min(max(due, 0), ReviewSessionPlanner.SESSION_SIZE)

    fun cardMinutes(cards: Int): Int = max(1, ceil(cards * SECONDS_PER_CARD / 60.0).toInt())

    /** Minutos que quedan del camino de hoy. */
    fun minutesLeft(plan: List<PathStepPlan>, minutesOf: (LearningPractice) -> Int): Int =
        plan.filter { it.status == StepStatus.PENDING }.sumOf { minutesOf(it.practice) }
}
