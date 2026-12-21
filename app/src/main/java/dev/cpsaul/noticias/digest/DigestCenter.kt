package dev.cpsaul.noticias.digest

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.ArticleLimits
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.diagnostics.ErrorLog
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.BriefingStoryBuilder
import dev.cpsaul.noticias.domain.engine.PortadaSelection
import dev.cpsaul.noticias.domain.engine.RecipeFeeds
import dev.cpsaul.noticias.domain.engine.VisualStoryClusterer
import dev.cpsaul.noticias.learning.data.LearningDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

data class DigestSettings(
    val dailyEnabled: Boolean = false,
    val hour: Int = 8,
    val minute: Int = 0,
    val weeklyEnabled: Boolean = false
)

/**
 * Resumen diario de Portada y informe semanal en notificación (1.17.0). Sin IA: los titulares son los
 * de Portada (las mismas historias) y el informe sale de lo que guarda el móvil.
 */
object DigestCenter {
    private const val PREFS = "pulse_resumenes"
    private const val KEY_DAILY = "daily"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_WEEKLY = "weekly"
    private const val KEY_LAST_DAILY = "last_daily_day"
    private const val KEY_LAST_WEEKLY = "last_weekly_day"
    private const val WORK = "pulse_resumen_diario"
    private const val CHANNEL_DAILY = "resumen_diario"
    private const val CHANNEL_WEEKLY = "informe_semanal"
    private const val ID_DAILY = 4101
    private const val ID_WEEKLY = 4102
    const val MAX_HEADLINES = 5

    private val _settings = MutableStateFlow(DigestSettings())
    val settings: StateFlow<DigestSettings> = _settings.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): DigestSettings {
        if (!loaded) {
            val p = prefs(context)
            _settings.value = DigestSettings(
                dailyEnabled = p.getBoolean(KEY_DAILY, false),
                hour = p.getInt(KEY_HOUR, 8).coerceIn(0, 23),
                minute = p.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
                weeklyEnabled = p.getBoolean(KEY_WEEKLY, false)
            )
            loaded = true
        }
        return _settings.value
    }

    fun update(context: Context, transform: (DigestSettings) -> DigestSettings) {
        val before = load(context)
        val after = transform(before)
        prefs(context).edit()
            .putBoolean(KEY_DAILY, after.dailyEnabled)
            .putInt(KEY_HOUR, after.hour)
            .putInt(KEY_MINUTE, after.minute)
            .putBoolean(KEY_WEEKLY, after.weeklyEnabled)
            .apply()
        _settings.value = after
        schedule(context, replace = after.hour != before.hour || after.minute != before.minute)
    }

    /** Al abrir la app y al cambiar los ajustes: una tarea al día a la hora elegida, o ninguna. */
    fun schedule(context: Context, replace: Boolean = false) {
        val s = load(context)
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (!s.dailyEnabled && !s.weeklyEnabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val delay = DigestTiming.delayUntil(LocalDateTime.now(), s.hour, s.minute)
        val request = PeriodicWorkRequestBuilder<DigestWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(false).build())
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK,
            if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun canNotify(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Lo que hace la tarea diaria: el resumen (si toca) y, los lunes, el informe de la semana. */
    suspend fun runDaily(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        val s = load(context)
        val p = prefs(context)
        val today = now.toLocalDate()
        if (s.dailyEnabled && p.getString(KEY_LAST_DAILY, null) != today.toString()) {
            val stories = portadaStories(context)
            val titles = NewsDatabase.getInstance(context).newsDao().getAllFeeds().associate { it.id to it.title }
            if (stories.isNotEmpty() && postDaily(context, stories, titles)) {
                p.edit().putString(KEY_LAST_DAILY, today.toString()).apply()
            }
        }
        if (s.weeklyEnabled && today.dayOfWeek == DayOfWeek.MONDAY && p.getString(KEY_LAST_WEEKLY, null) != today.toString()) {
            val report = weeklyReport(context)
            if (!report.isEmpty && postWeekly(context, report)) {
                p.edit().putString(KEY_LAST_WEEKLY, today.toString()).apply()
            }
        }
    }

    /** Las historias de Portada, igual que en la app (sin recetas ni opinión). */
    suspend fun portadaStories(context: Context): List<BriefingStory> {
        val dao = NewsDatabase.getInstance(context).newsDao()
        val feeds = dao.getAllFeeds()
        val recipeIds = feeds.filter { RecipeFeeds.isRecipeFeed(it.category, it.url, FeedCatalog.recipeSourceUrls) }
            .map { it.id }.toSet()
        // Las mismas que la Portada de la app: sin recetas ni opinión (1.21.1).
        val articles = try {
            dao.observeArticles().first()
        } catch (e: Exception) {
            // Como en la app (1.13.5): una fila demasiado grande se recorta y se vuelve a leer.
            if (!ArticleLimits.isCursorReadFailure(e)) throw e
            ArticleLimits.capStoredRows(dao)
            dao.observeArticles().first()
        }
        val news = PortadaSelection.split(articles, recipeIds).news
        if (news.isEmpty()) return emptyList()
        val clusters = VisualStoryClusterer.cluster(news.take(MAX_CLUSTERED))
        return BriefingStoryBuilder.build(
            news, clusters,
            prominenceRanks = dev.cpsaul.noticias.data.local.FeedProminenceStore.get(context).ranks()
        )
    }

    /** El informe de los últimos 7 días, con lo que hay en el móvil. */
    suspend fun weeklyReport(context: Context, now: Long = System.currentTimeMillis()): WeeklyReport {
        val feeds = NewsDatabase.getInstance(context).newsDao().getAllFeeds().associate { it.id to (it.title to it.category) }
        val learning = LearningDatabase.getInstance(context).backupDao()
        val events = learning.events()
        // Palabra nueva = la primera vez que se guardó una frase suya.
        val firstSeen = learning.contexts().groupBy { it.vocabId }.values.map { list -> list.minOf { it.createdAt } }
        return WeeklyReport.build(
            now = now,
            zone = ZoneId.systemDefault(),
            reads = ReadingLog.read(context),
            feeds = feeds,
            reviews = events.map { ReviewEntry(it.reviewedAtMillis, practice = it.elapsedDays < 0) },
            newWordTimes = firstSeen,
            sessions = learning.sessions().map { SessionEntry(it.startedAtMillis, it.activeMillis, it.audioOnlyMillis + it.readAndHeardMillis) }
        )
    }

    private fun postDaily(context: Context, stories: List<BriefingStory>, feeds: Map<String, String>): Boolean {
        if (!canNotify(context)) return false
        ensureChannels(context)
        val lines = stories.take(MAX_HEADLINES).map { story ->
            val source = feeds[story.lead.feedId].orEmpty()
            if (source.isBlank()) "• ${story.lead.title}" else "• ${story.lead.title} — $source"
        }
        val title = context.getString(R.string.resumen_daily_title)
        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setContentTitle(title)
            .setContentText(stories.first().lead.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return notifySafely(context, ID_DAILY, notification)
    }

    private fun postWeekly(context: Context, report: WeeklyReport): Boolean {
        if (!canNotify(context)) return false
        ensureChannels(context)
        val text = WeeklyReportText.lines(context, report).joinToString("\n")
        val notification = NotificationCompat.Builder(context, CHANNEL_WEEKLY)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setContentTitle(context.getString(R.string.resumen_weekly_title))
            .setContentText(WeeklyReportText.lines(context, report).first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return notifySafely(context, ID_WEEKLY, notification)
    }

    private fun notifySafely(context: Context, id: Int, notification: android.app.Notification): Boolean {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            // Permiso quitado entre medias.
            false
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DAILY, context.getString(R.string.resumen_channel_daily), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WEEKLY, context.getString(R.string.resumen_channel_weekly), NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val MAX_CLUSTERED = 250
}

class DigestWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        DigestCenter.runDaily(applicationContext)
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ErrorLog.record(applicationContext, "Resumen diario", e)
        Result.success()
    }
}
