package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.model.VocabState
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

data class FsrsCardState(
    val stabilityDays: Double = 0.0,
    val difficulty: Double = 5.0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val consecutiveGoodWithoutLapse: Int = 0,
    val lastReviewMillis: Long = 0L,
    val nextReviewMillis: Long = 0L,
    val state: VocabState = VocabState.ENCOUNTERED
)

/**
 * Planificador FSRS determinista local con versión y pesos por defecto fijados (FSRS-4.5/5).
 * La retención nunca se almacena: se deriva de `stabilityDays` y el tiempo transcurrido.
 */
object FsrsScheduler {
    /** v2: fórmulas de dificultad de FSRS-4.5 (antes se mezclaba la de FSRS-5 y casi todo nacía con D=1). */
    const val VERSION = "fsrs-4.5-v2"

    /** Dificultad con la que nace una tarjeta con «Bien» (D0(3) = w4); también la de las tarjetas antiguas al repararlas. */
    val DEFAULT_DIFFICULTY: Double get() = W[4]
    const val DEFAULT_DESIRED_RETENTION = 0.90
    const val CONSOLIDATION_MIN_STABILITY_DAYS = 21.0
    const val CONSOLIDATION_MIN_REPS_WITHOUT_LAPSE = 3

    /** Paso de reaprendizaje del mismo día: una tarjeta fallada («Otra vez») vuelve a los 10 minutos. */
    const val RELEARN_STEP_MILLIS = 10L * 60_000L

    private const val FACTOR = 19.0 / 81.0
    private const val DECAY = -0.5
    private const val DAY_MS = 86_400_000L

    // Pesos por defecto FSRS-4.5 (fijados, sin optimización personalizada con pocos datos)
    private val W = doubleArrayOf(
        0.4872, 1.4003, 3.7145, 13.8206,
        5.1618, 1.2298, 0.8975, 0.031,
        1.6474, 0.1367, 1.0461, 2.1072,
        0.0793, 0.3246, 1.587, 0.2272,
        2.8755
    )

    fun computeRetrievability(stabilityDays: Double, elapsedDays: Double): Double {
        if (stabilityDays <= 0.0) return 0.0
        val t = max(0.0, elapsedDays)
        return (1.0 + FACTOR * t / stabilityDays).pow(DECAY).coerceIn(0.0, 1.0)
    }

    fun derivedRetention(card: FsrsCardState, nowMillis: Long): Double {
        if (card.lastReviewMillis <= 0L || card.stabilityDays <= 0.0) return 0.0
        val elapsedDays = max(0.0, (nowMillis - card.lastReviewMillis).toDouble() / DAY_MS)
        return computeRetrievability(card.stabilityDays, elapsedDays)
    }

    fun review(
        current: FsrsCardState,
        rating: FsrsRating,
        nowMillis: Long,
        desiredRetention: Double = DEFAULT_DESIRED_RETENTION,
        /** Semilla de la variación del intervalo (p. ej. el id de la palabra); null = sin variación. */
        fuzzSeed: Int? = null
    ): FsrsCardState {
        val clampedRetention = desiredRetention.coerceIn(0.75, 0.97)
        val isFirstReview = current.reps == 0 || current.stabilityDays <= 0.0

        val newDifficulty: Double
        val newStability: Double
        val newReps: Int
        val newLapses: Int
        val newConsecutiveGood: Int

        if (isFirstReview) {
            newDifficulty = initDifficulty(rating)
            newStability = initStability(rating)
            newReps = 1
            // No saberla la primera vez no es olvidarla: no cuenta como fallo
            newLapses = current.lapses
            newConsecutiveGood = if (rating == FsrsRating.AGAIN) 0 else 1
        } else {
            val elapsedDays = max(0.0, (nowMillis - current.lastReviewMillis).toDouble() / DAY_MS)
            val r = computeRetrievability(current.stabilityDays, elapsedDays)
            newDifficulty = nextDifficulty(current.difficulty, rating)
            if (rating == FsrsRating.AGAIN) {
                newStability = nextForgetStability(newDifficulty, current.stabilityDays, r)
                newReps = current.reps + 1
                newLapses = current.lapses + 1
                newConsecutiveGood = 0
            } else {
                newStability = nextRecallStability(newDifficulty, current.stabilityDays, r, rating)
                newReps = current.reps + 1
                newLapses = current.lapses
                newConsecutiveGood = current.consecutiveGoodWithoutLapse + 1
            }
        }

        val intervalDays = fuzz(nextIntervalDays(newStability, clampedRetention), fuzzSeed, newReps)
        // Al fallar, FSRS actualiza estabilidad y dificultad, pero la tarjeta se repasa hoy mismo
        val nextReview = if (rating == FsrsRating.AGAIN) {
            nowMillis + RELEARN_STEP_MILLIS
        } else {
            nowMillis + (intervalDays * DAY_MS).roundToLong()
        }

        val newState = computeState(
            previous = current.state,
            rating = rating,
            stabilityDays = newStability,
            consecutiveGood = newConsecutiveGood
        )

        return FsrsCardState(
            stabilityDays = newStability,
            difficulty = newDifficulty,
            reps = newReps,
            lapses = newLapses,
            consecutiveGoodWithoutLapse = newConsecutiveGood,
            lastReviewMillis = nowMillis,
            nextReviewMillis = nextReview,
            state = newState
        )
    }

    /** Cuándo volvería la tarjeta con cada nota, para enseñarlo en los botones («10 min», «3 d»…). */
    fun previewNextReviewMillis(
        current: FsrsCardState,
        nowMillis: Long,
        desiredRetention: Double = DEFAULT_DESIRED_RETENTION
    ): Map<FsrsRating, Long> = FsrsRating.entries.associateWith { rating ->
        review(current, rating, nowMillis, desiredRetention).nextReviewMillis - nowMillis
    }

    fun computeState(
        previous: VocabState,
        rating: FsrsRating,
        stabilityDays: Double,
        consecutiveGood: Int
    ): VocabState {
        if (rating == FsrsRating.AGAIN) {
            return VocabState.LEARNING
        }
        val consolidated = stabilityDays >= CONSOLIDATION_MIN_STABILITY_DAYS &&
            consecutiveGood >= CONSOLIDATION_MIN_REPS_WITHOUT_LAPSE
        return when {
            consolidated -> VocabState.CONSOLIDATED
            previous == VocabState.CONSOLIDATED -> VocabState.CONSOLIDATED
            else -> VocabState.LEARNING
        }
    }

    /**
     * Variación pequeña (±5 %) de los intervalos de 3 días o más, estable para la misma palabra y repaso:
     * así las palabras guardadas del mismo artículo no vuelven todas el mismo día.
     */
    internal fun fuzz(intervalDays: Double, seed: Int?, reps: Int): Double {
        if (seed == null || intervalDays < FUZZ_MIN_DAYS) return intervalDays
        val unit = kotlin.random.Random(seed * 31 + reps).nextDouble()
        return intervalDays * (1.0 - FUZZ_FRACTION + 2.0 * FUZZ_FRACTION * unit)
    }

    private const val FUZZ_MIN_DAYS = 3.0
    private const val FUZZ_FRACTION = 0.05

    fun nextIntervalDays(stabilityDays: Double, desiredRetention: Double): Double {
        val raw = (stabilityDays / FACTOR) * (desiredRetention.pow(1.0 / DECAY) - 1.0)
        return max(1.0, min(36_500.0, raw))
    }

    private fun initStability(rating: FsrsRating): Double = max(0.1, W[rating.value - 1])

    /** FSRS-4.5: D0(G) = w4 − (G − 3)·w5. */
    internal fun initDifficulty(rating: FsrsRating): Double =
        (W[4] - (rating.value - 3) * W[5]).coerceIn(1.0, 10.0)

    /** FSRS-4.5: D' = w7·D0(3) + (1 − w7)·(D − w6·(G − 3)), con reversión a la media hacia D0(«Bien»). */
    internal fun nextDifficulty(d: Double, rating: FsrsRating): Double {
        val nextD = d - W[6] * (rating.value - 3)
        val meanReverted = W[7] * initDifficulty(FsrsRating.GOOD) + (1.0 - W[7]) * nextD
        return meanReverted.coerceIn(1.0, 10.0)
    }

    /**
     * Las tarjetas guardadas con la fórmula antigua tienen la dificultad hundida en 1: se reparan una vez
     * con la dificultad media al repasarlas. Estabilidad y fechas se conservan.
     */
    fun repairLegacy(card: FsrsCardState, version: String?): FsrsCardState =
        if (version == VERSION || card.reps == 0) card else card.copy(difficulty = DEFAULT_DIFFICULTY)

    private fun nextRecallStability(d: Double, s: Double, r: Double, rating: FsrsRating): Double {
        val hardPenalty = if (rating == FsrsRating.HARD) W[15] else 1.0
        val easyBonus = if (rating == FsrsRating.EASY) W[16] else 1.0
        val factor = 1.0 + exp(W[8]) *
            (11.0 - d) *
            s.pow(-W[9]) *
            (exp((1.0 - r) * W[10]) - 1.0) *
            hardPenalty *
            easyBonus
        return max(0.1, s * factor)
    }

    private fun nextForgetStability(d: Double, s: Double, r: Double): Double {
        val sPost = W[11] *
            d.pow(-W[12]) *
            ((s + 1.0).pow(W[13]) - 1.0) *
            exp((1.0 - r) * W[14])
        return max(0.1, min(s, sPost))
    }
}
