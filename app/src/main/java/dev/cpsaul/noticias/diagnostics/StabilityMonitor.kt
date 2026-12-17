package dev.cpsaul.noticias.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Process
import android.os.SystemClock
import dev.cpsaul.noticias.BuildConfig
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.learning.data.LearningDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Lo que se enseña en Ajustes y, una vez, al abrir tras un cierre. */
data class StabilitySummary(
    /** Mediana de los últimos arranques en frío, en ms; 0 si aún no hay. */
    val medianColdStartMs: Long = 0L,
    /** Cierres (errores, bloqueos y cierres nativos) de los últimos 7 días. */
    val closesLast7Days: Int = 0
)

/**
 * Chequeo de estabilidad y arranque (1.16.0), apoyado en el informe de errores que ya existe:
 *
 * - Bloqueos (ANR) y cierres nativos que el propio Android apuntó (`ApplicationExitInfo`): el
 *   manejador de errores de Java no los ve, así que antes no llegaban al informe. Ahora sí, una vez.
 * - Tiempo de arranque en frío (desde que arranca el proceso hasta el primer dibujo): se guardan
 *   los últimos y, si uno pasa de [SLOW_START_MS], va al informe.
 * - Comprobación de las dos bases de datos (`PRAGMA quick_check`) una vez por versión.
 * - Si la última vez Pulse se cerró por un error, al abrir se ofrece mandar el informe.
 */
object StabilityMonitor {

    private const val PREFS = "pulse_estabilidad"
    private const val KEY_EXIT_CHECKED_AT = "exit_checked_at"
    private const val KEY_STARTS = "cold_starts"
    private const val KEY_CLOSES = "closes"
    private const val KEY_DB_CHECKED_VERSION = "db_checked_version"
    private const val KEY_LAST_LAUNCH_AT = "last_launch_at"

    const val SLOW_START_MS = 5_000L
    private const val KEEP_STARTS = 10
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _summary = MutableStateFlow(StabilitySummary())
    val summary: StateFlow<StabilitySummary> = _summary.asStateFlow()

    /** true si al abrir hay que ofrecer mandar el informe (la última vez hubo un cierre). */
    private val _crashNotice = MutableStateFlow(false)
    val crashNotice: StateFlow<Boolean> = _crashNotice.asStateFlow()

    @Volatile
    private var coldStartRecorded = false

    /** Al crear la actividad. [isColdStart]: sin estado guardado (no es un giro de pantalla). */
    fun onLaunch(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { checkPreviousExits(app) }
            runCatching { checkDatabasesOncePerVersion(app) }
            refreshSummary(app)
        }
    }

    /** Primer dibujo de la pantalla. Solo cuenta el primero del proceso (arranque en frío). */
    fun onFirstFrame(context: Context) {
        if (coldStartRecorded) return
        coldStartRecorded = true
        val elapsed = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()
        // Un proceso que llevaba vivo en segundo plano (WorkManager) no es un arranque en frío.
        if (elapsed <= 0 || elapsed > 60_000L) return
        val app = context.applicationContext
        scope.launch {
            val p = prefs(app)
            val starts = StabilityMath.pushBounded(StabilityMath.parseLongs(p.getString(KEY_STARTS, "")), elapsed, KEEP_STARTS)
            p.edit().putString(KEY_STARTS, starts.joinToString(",")).apply()
            if (elapsed > SLOW_START_MS) {
                ErrorLog.record(app, "Arranque lento", StabilityEvent("El arranque en frío tardó $elapsed ms"))
            }
            refreshSummary(app)
        }
    }

    fun dismissCrashNotice() {
        _crashNotice.value = false
    }

    private fun checkPreviousExits(app: Context) {
        val p = prefs(app)
        val lastLaunch = p.getLong(KEY_LAST_LAUNCH_AT, 0L)
        val now = System.currentTimeMillis()
        p.edit().putLong(KEY_LAST_LAUNCH_AT, now).apply()

        val am = app.getSystemService(ActivityManager::class.java) ?: return
        val checkedAt = p.getLong(KEY_EXIT_CHECKED_AT, 0L)
        val exits = am.getHistoricalProcessExitReasons(app.packageName, 0, 16)
            .filter { it.timestamp > checkedAt }
        val closes = StabilityMath.parseLongs(p.getString(KEY_CLOSES, "")).toMutableList()
        var crashed = false
        for (exit in exits.sortedBy { it.timestamp }) {
            val kind = StabilityMath.kindOf(exit.reason, exit.importance) ?: continue
            closes += exit.timestamp
            crashed = true
            // Los errores de Java ya los guardó el manejador; aquí solo lo que él no ve.
            if (exit.reason == ApplicationExitInfo.REASON_CRASH) continue
            val trace = runCatching {
                exit.traceInputStream?.use { it.readBytes().toString(Charsets.UTF_8).take(MAX_TRACE) }
            }.getOrNull()
            val text = buildString {
                append(kind)
                append(" · ").append(exit.description.orEmpty())
                append(" · importancia ").append(exit.importance)
                if (!trace.isNullOrBlank()) append("\n").append(trace)
            }
            ErrorLog.record(app, "Cierre anterior: $kind", StabilityEvent(text))
        }
        val cutoff = now - WEEK_MS
        p.edit()
            .putLong(KEY_EXIT_CHECKED_AT, exits.maxOfOrNull { it.timestamp }?.coerceAtLeast(checkedAt) ?: checkedAt)
            .putString(KEY_CLOSES, closes.filter { it >= cutoff }.joinToString(","))
            .apply()
        // Solo si hubo un cierre desde la última vez que se abrió Pulse (y no en el primer arranque).
        if (crashed && lastLaunch > 0 && ErrorLog.reportCount(app) > 0) _crashNotice.value = true
    }

    private fun checkDatabasesOncePerVersion(app: Context) {
        val p = prefs(app)
        if (p.getInt(KEY_DB_CHECKED_VERSION, 0) == BuildConfig.VERSION_CODE) return
        val problems = buildList {
            quickCheck { NewsDatabase.getInstance(app).openHelper.readableDatabase }?.let { add("pulso_news.db: $it") }
            quickCheck { LearningDatabase.getInstance(app).openHelper.readableDatabase }?.let { add("learning.db: $it") }
        }
        if (problems.isNotEmpty()) {
            ErrorLog.record(app, "Comprobación de la base de datos", StabilityEvent(problems.joinToString("\n")))
        }
        p.edit().putInt(KEY_DB_CHECKED_VERSION, BuildConfig.VERSION_CODE).apply()
    }

    /** null si la base está bien; si no, lo que dice SQLite. */
    private fun quickCheck(open: () -> androidx.sqlite.db.SupportSQLiteDatabase): String? = runCatching {
        open().query("PRAGMA quick_check").use { c ->
            val lines = buildList { while (c.moveToNext()) add(c.getString(0)) }
            lines.takeUnless { it == listOf("ok") }?.joinToString("; ")?.take(500)
        }
    }.getOrElse { e -> "no se pudo comprobar (${e.javaClass.simpleName})" }

    private fun refreshSummary(app: Context) {
        val p = prefs(app)
        val starts = StabilityMath.parseLongs(p.getString(KEY_STARTS, ""))
        val closes = StabilityMath.parseLongs(p.getString(KEY_CLOSES, ""))
        _summary.value = StabilitySummary(
            medianColdStartMs = StabilityMath.median(starts),
            closesLast7Days = closes.count { it >= System.currentTimeMillis() - WEEK_MS }
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val MAX_TRACE = 12_000
}

/** Un aviso para el informe que no viene de una excepción (bloqueo, arranque lento…). */
class StabilityEvent(message: String) : Exception(message) {
    override fun fillInStackTrace(): Throwable = this
}

/** Cuentas sin Android (se prueban en la JVM). */
object StabilityMath {
    // Mismos valores que ApplicationExitInfo (API 30).
    private const val REASON_LOW_MEMORY = 3
    private const val REASON_CRASH = 4
    private const val REASON_CRASH_NATIVE = 5
    private const val REASON_ANR = 6
    private const val REASON_INITIALIZATION_FAILURE = 7
    private const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
    private const val IMPORTANCE_FOREGROUND = 100

    /** Qué cierres son fallos de Pulse; null para los normales (el usuario la cerró, Android liberó memoria…). */
    fun kindOf(reason: Int, importance: Int): String? = when (reason) {
        REASON_CRASH -> "Error"
        REASON_CRASH_NATIVE -> "Cierre nativo"
        REASON_ANR -> "Bloqueo (ANR)"
        REASON_INITIALIZATION_FAILURE -> "Fallo al arrancar"
        REASON_EXCESSIVE_RESOURCE_USAGE -> "Uso excesivo de recursos"
        // Sin memoria con Pulse en pantalla sí es un problema; en segundo plano es lo normal.
        REASON_LOW_MEMORY -> if (importance <= IMPORTANCE_FOREGROUND) "Sin memoria en primer plano" else null
        else -> null
    }

    fun parseLongs(text: String?): List<Long> =
        text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }

    fun pushBounded(values: List<Long>, value: Long, max: Int): List<Long> = (values + value).takeLast(max)

    fun median(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}
