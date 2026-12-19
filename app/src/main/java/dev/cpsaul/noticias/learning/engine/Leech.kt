package dev.cpsaul.noticias.learning.engine

/**
 * Palabras que se resisten (1.22.0): las que has olvidado muchas veces. Repetirlas igual frustra, así
 * que el reverso enseña otra frase tuya y se pueden apartar un tiempo. Nunca se dice cuántas veces.
 */
object LeechPolicy {
    /** Olvidos a partir de los que una palabra se trata como «se resiste». */
    const val MIN_LAPSES = 5

    /** Días que se aparta una palabra con «Apartar 2 semanas». */
    const val SNOOZE_DAYS = 14L

    fun isLeech(lapses: Int, declaredKnown: Boolean = false): Boolean = !declaredKnown && lapses >= MIN_LAPSES

    fun snoozedUntil(nowMillis: Long): Long = nowMillis + SNOOZE_DAYS * 86_400_000L

    /** Otra frase real de tus lecturas, distinta de la que ya enseña la tarjeta; null si no hay. */
    fun otherSentence(contexts: List<String>, shown: String): String? {
        val current = shown.trim()
        return contexts.map { it.trim() }.filter { it.isNotBlank() && it != current }.distinct().firstOrNull()
    }
}

/**
 * Minutos de cada práctica (1.22.0): la mediana de tus propias sesiones, en vez de un número fijo.
 * Con menos de [MIN_SAMPLES] sesiones se usa el valor por defecto.
 */
object PracticeDurations {
    const val MIN_SAMPLES = 3
    const val MAX_SAMPLES = 10
    const val MIN_SESSION_MILLIS = 15_000L
    const val MAX_SESSION_MILLIS = 60L * 60_000L

    /** Si una sesión de esta duración se guarda (las de segundos o las olvidadas abiertas, no). */
    fun isPlausible(durationMillis: Long): Boolean = durationMillis in MIN_SESSION_MILLIS..MAX_SESSION_MILLIS

    fun minutes(samplesMillis: List<Long>, defaultMinutes: Int): Int {
        val samples = samplesMillis.filter(::isPlausible).takeLast(MAX_SAMPLES)
        if (samples.size < MIN_SAMPLES) return defaultMinutes
        val sorted = samples.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) sorted[mid].toDouble() else (sorted[mid - 1] + sorted[mid]) / 2.0
        return kotlin.math.round(median / 60_000.0).toInt().coerceIn(1, 10)
    }

    /** Añade una sesión a la lista guardada (como mucho [MAX_SAMPLES], la más reciente al final). */
    fun append(samplesMillis: List<Long>, durationMillis: Long): List<Long> =
        if (!isPlausible(durationMillis)) samplesMillis else (samplesMillis + durationMillis).takeLast(MAX_SAMPLES)
}

/**
 * Objetivo semanal (1.22.0): cuántos días de esta semana (de lunes a hoy) has practicado o leído.
 * Es un objetivo de constancia, no de puntos: no cuenta repasos ni fallos.
 */
object WeeklyGoal {
    val OPTIONS = listOf(3, 4, 5, 7)

    fun activeDaysThisWeek(timestamps: List<Long>, nowMillis: Long, zone: java.time.ZoneId): Int {
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        return timestamps
            .map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            .filter { !it.isBefore(monday) && !it.isAfter(today) }
            .toSet()
            .size
    }

    /** Qué días de esta semana (1 = lunes … 7 = domingo) hubo práctica o lectura: los puntos de Aprender (1.28.0). */
    fun activeWeekdays(timestamps: List<Long>, nowMillis: Long, zone: java.time.ZoneId): Set<Int> {
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        return timestamps
            .map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            .filter { !it.isBefore(monday) && !it.isAfter(today) }
            .map { it.dayOfWeek.value }
            .toSet()
    }
}

/** Cuánto vale lo ya calculado de «palabras que conoces» (1.22.0): un minuto, o hasta que cambien tus datos. */
object KnownSetsCache {
    const val TTL_MILLIS = 60_000L

    fun isFresh(computedAtMillis: Long, nowMillis: Long): Boolean =
        nowMillis - computedAtMillis in 0 until TTL_MILLIS
}
