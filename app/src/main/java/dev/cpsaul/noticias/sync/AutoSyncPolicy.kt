package dev.cpsaul.noticias.sync

/** Cuándo se actualizan las noticias solas al abrir la app o volver a ella. */
object AutoSyncPolicy {
    const val STALE_AFTER_MS = 30L * 60_000L

    /** Los tests que arrancan la app lo apagan para no sincronizar por la red. */
    @Volatile
    var enabled: Boolean = true

    /**
     * Sí, si la última sincronización tiene más de 30 minutos y no se ha intentado ya en esos
     * 30 minutos (sin red, no se reintenta en cada vuelta a la app).
     */
    fun shouldSync(lastSyncAt: Long, lastAttemptAt: Long, now: Long): Boolean =
        enabled && now - lastSyncAt >= STALE_AFTER_MS && now - lastAttemptAt >= STALE_AFTER_MS
}
