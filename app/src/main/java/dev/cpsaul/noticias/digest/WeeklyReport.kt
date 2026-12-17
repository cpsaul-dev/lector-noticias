package dev.cpsaul.noticias.digest

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Un artículo leído: cuándo y de qué fuente (ver [ReadingLog]). */
data class ReadEntry(val atMillis: Long, val articleId: String, val feedId: String)

/** Un repaso de Aprender; [practice] = dictado, gramática o escribir (no una tarjeta). */
data class ReviewEntry(val atMillis: Long, val practice: Boolean)

/** Lo que se necesita de una sesión de lectura de Aprender. */
data class SessionEntry(val startedAtMillis: Long, val activeMillis: Long, val listenedMillis: Long)

/**
 * Informe semanal de lectura y aprendizaje (1.17.0): los últimos 7 días contados hasta [WeeklyReport.build]'s
 * `now`, comparados con los 7 anteriores. Todo sale del propio móvil; nada va a la IA ni a la red.
 */
data class WeeklyReport(
    val articlesRead: Int,
    val articlesReadPreviousWeek: Int,
    /** Categorías más leídas, con cuántos artículos (como mucho 3). */
    val topCategories: List<Pair<String, Int>>,
    /** Medios más leídos, con cuántos artículos (como mucho 3). */
    val topSources: List<Pair<String, Int>>,
    /** Días de la semana con algo leído o repasado (0–7). */
    val activeDays: Int,
    val cardReviews: Int,
    val practiceExercises: Int,
    val newWords: Int,
    val learningMinutes: Int,
    val listeningMinutes: Int,
    /** Días seguidos, hasta hoy, con algún repaso de tarjetas. */
    val reviewStreakDays: Int
) {
    val isEmpty: Boolean get() = articlesRead == 0 && cardReviews == 0 && practiceExercises == 0 && newWords == 0

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val WEEK_MS = 7 * DAY_MS

        fun build(
            now: Long,
            zone: ZoneId,
            reads: List<ReadEntry>,
            feeds: Map<String, Pair<String, String>>,
            reviews: List<ReviewEntry>,
            newWordTimes: List<Long>,
            sessions: List<SessionEntry>
        ): WeeklyReport {
            val weekStart = now - WEEK_MS
            val prevStart = weekStart - WEEK_MS
            // Un artículo cuenta una vez aunque se abra varias veces.
            val thisWeek = reads.filter { it.atMillis in weekStart..now }.distinctBy { it.articleId }
            val prevWeek = reads.filter { it.atMillis in prevStart until weekStart }.distinctBy { it.articleId }
            fun top(key: (ReadEntry) -> String?): List<Pair<String, Int>> = thisWeek
                .mapNotNull(key).filter { it.isNotBlank() }
                .groupingBy { it }.eachCount()
                .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(3).map { it.key to it.value }

            val weekReviews = reviews.filter { it.atMillis in weekStart..now }
            fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            val activeDays = (thisWeek.map { day(it.atMillis) } + weekReviews.map { day(it.atMillis) }).toSet().size
            val weekSessions = sessions.filter { it.startedAtMillis in weekStart..now }

            val reviewDays = reviews.filter { !it.practice }.map { day(it.atMillis) }.toSet()
            var streak = 0
            var d = day(now)
            // Si hoy aún no repasaste, la racha sigue viva desde ayer.
            if (d !in reviewDays) d = d.minusDays(1)
            while (d in reviewDays) {
                streak++
                d = d.minusDays(1)
            }

            return WeeklyReport(
                articlesRead = thisWeek.size,
                articlesReadPreviousWeek = prevWeek.size,
                topCategories = top { feeds[it.feedId]?.second },
                topSources = top { feeds[it.feedId]?.first },
                activeDays = activeDays,
                cardReviews = weekReviews.count { !it.practice },
                practiceExercises = weekReviews.count { it.practice },
                newWords = newWordTimes.count { it in weekStart..now },
                learningMinutes = (weekSessions.sumOf { it.activeMillis } / 60_000L).toInt(),
                listeningMinutes = (weekSessions.sumOf { it.listenedMillis } / 60_000L).toInt(),
                reviewStreakDays = streak
            )
        }
    }
}
