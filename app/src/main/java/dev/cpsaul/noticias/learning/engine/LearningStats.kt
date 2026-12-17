package dev.cpsaul.noticias.learning.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Estadísticas de Aprender (1.15.0), solo con tus datos: racha y mejor racha, palabras dominadas y la
 * carga de repasos de los próximos días según FSRS. Sin listas de frecuencia ni estimaciones de fuera.
 */
data class LearningStatsSummary(
    /** Racha actual (con el día perdonado por semana, como en Hoy). */
    val streakDays: Int,
    /** La racha más larga de los últimos 400 días, con la misma regla. */
    val bestStreakDays: Int,
    /** Palabras que ya dominas (las mismas que el lector deja de subrayar). */
    val masteredWords: Int,
    /** Palabras de tu vocabulario en este idioma. */
    val totalWords: Int,
    /** Repasos que tocan cada día desde hoy: [0] = hoy (con los atrasados), [1] = mañana… */
    val dailyLoad: List<Int>,
    /** Palabras nuevas que esperan su primer repaso (entran como mucho 10 al día). */
    val newWaiting: Int,
    /** Días con práctica en los últimos 30. */
    val activeDaysLast30: Int
) {
    val hasData: Boolean get() = totalWords > 0 || streakDays > 0 || activeDaysLast30 > 0
}

object LearningStatsCalculator {
    const val LOAD_DAYS = 7

    /** Una tarjeta en el calendario: cuándo vuelve y si ya se repasó alguna vez. */
    data class ScheduledCard(val nextReviewMillis: Long, val started: Boolean)

    fun compute(
        activityTimestamps: List<Long>,
        cards: List<ScheduledCard>,
        masteredWords: Int,
        totalWords: Int,
        nowMillis: Long,
        zone: ZoneId
    ): LearningStatsSummary {
        val days = activityTimestamps.map { day(it, zone) }.toSet()
        val today = day(nowMillis, zone)
        val current = LearningStreak.compute(activityTimestamps, nowMillis, zone).streakDays
        return LearningStatsSummary(
            streakDays = current,
            bestStreakDays = maxOf(bestStreak(days), current),
            masteredWords = masteredWords,
            totalWords = totalWords,
            dailyLoad = dailyLoad(cards.filter { it.started }.map { it.nextReviewMillis }, nowMillis, zone),
            newWaiting = cards.count { !it.started },
            activeDaysLast30 = days.count { !it.isAfter(today) && ChronoUnit.DAYS.between(it, today) < 30 }
        )
    }

    /**
     * Repasos por día desde hoy: lo atrasado cuenta en hoy, y lo que vuelve después de [days] días no
     * se cuenta.
     */
    fun dailyLoad(dueMillis: List<Long>, nowMillis: Long, zone: ZoneId, days: Int = LOAD_DAYS): List<Int> {
        val today = day(nowMillis, zone)
        val load = IntArray(days)
        dueMillis.forEach { ms ->
            val offset = ChronoUnit.DAYS.between(today, day(ms, zone)).coerceAtLeast(0L)
            if (offset < days) load[offset.toInt()]++
        }
        return load.toList()
    }

    /** La racha más larga con la regla de Hoy: un día sin práctica se perdona una vez cada 7 días. */
    fun bestStreak(days: Set<LocalDate>): Int = days.maxOfOrNull { streakEndingAt(days, it) } ?: 0

    private fun streakEndingAt(days: Set<LocalDate>, end: LocalDate): Int {
        var cursor = end
        var streak = 0
        var lastGrace: LocalDate? = null
        while (true) {
            if (cursor in days) {
                streak++
            } else {
                val graceAvailable = lastGrace == null ||
                    ChronoUnit.DAYS.between(cursor, lastGrace) >= LearningStreak.GRACE_WINDOW_DAYS
                if (!graceAvailable || cursor.minusDays(1) !in days) break
                lastGrace = cursor
            }
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}

/**
 * Texto para compartir una tarjeta (1.15.0): la palabra como se aprende, su traducción y la frase.
 * Solo lo que se ve en el reverso; nunca notas ni datos de repaso.
 */
object CardShareText {
    fun build(headline: String, meaning: String, sentence: String, regionalNote: String?, footer: String): String =
        buildList {
            val head = headline.trim()
            val tr = meaning.trim()
            add(if (tr.isNotBlank()) "$head — $tr" else head)
            regionalNote?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
            sentence.trim().takeIf { it.isNotBlank() }?.let { add("«$it»") }
            footer.trim().takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("\n")
}
