package dev.cpsaul.noticias.digest

import java.time.Duration
import java.time.LocalDateTime

/** Cuánto falta hasta la próxima hora elegida (hoy si aún no pasó; si no, mañana). */
object DigestTiming {
    fun delayUntil(now: LocalDateTime, hour: Int, minute: Int): Duration {
        var next = now.toLocalDate().atTime(hour, minute)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}
