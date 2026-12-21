package dev.cpsaul.noticias.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.ArticleLimits
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.remote.recipeLabelsFrom
import dev.cpsaul.noticias.data.repository.ArticleOwnership
import dev.cpsaul.noticias.diagnostics.ErrorLog
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * §6 Estrategia de Sincronización Offline mediante WorkManager:
 * Restricciones estrictas de conectividad (NetworkType.CONNECTED) y batería no baja (BatteryNotLow).
 * Sincroniza feeds RSS/Atom/JSON, extrae Markdown offline, cachea imágenes y actualiza ClaimReview.
 */
class PeriodicSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = NewsDatabase.getInstance(applicationContext)
            val dao = db.newsDao()
            val prefs = AppPreferences(applicationContext)
            val imageCache = ImageDiskCache(File(applicationContext.filesDir, "article_images"))
            val fetcher = FeedNetworkFetcher(imageDiskCache = imageCache, recipeLabels = recipeLabelsFrom(applicationContext))
            val factCheckRepo = FactCheckRepository(dao)

            factCheckRepo.ensureSeedCatalogLoaded(applicationContext)

            val prominence = dev.cpsaul.noticias.data.local.FeedProminenceStore.get(applicationContext)
            val feeds = dao.getAllFeeds()
            val owners = dao.getArticleOwners().associateTo(HashMap()) { it.id to it.feedId }

            for (feed in feeds) {
                val res = fetcher.fetchFeed(feed, ArticleOwnership.knownItemIds(feed.id, owners))
                // Se guarda el estado entero (ETag, fallos y espera), como en la sincronización manual.
                dao.updateFeedSyncState(
                    feed.id, res.feed.lastSyncedAt, res.feed.etag, res.feed.lastModified,
                    res.feed.consecutiveFailures, res.feed.backoffUntil
                )
                if (res.error == null) {
                    // Cada artículo, solo de su fuente: así no se cuela en otra categoría.
                    val claimed = ArticleOwnership.claim(res.newArticles, owners)
                    // Lo que el medio tiene arriba en su feed (1.30.0), como en la sincronización manual.
                    res.editorialTopItemIds?.let { top ->
                        prominence.record(feed.id, top.mapNotNull { ArticleOwnership.storedId(feed.id, it, owners) })
                    }
                    if (claimed.isNotEmpty()) dao.insertNewArticles(claimed.map(ArticleLimits::capped))
                }
            }

            // Sin recortar aquí, la tabla crecía hasta la siguiente sincronización manual.
            runCatching { dev.cpsaul.noticias.data.repository.NewsRepository.trimArticles(dao) }

            val fcConfig = prefs.state.value.factCheckConfig
            if (fcConfig.offlineCatalogEnabled) {
                runCatching { factCheckRepo.syncOpenFactCheckFeeds() }
            }
            if (fcConfig.claimReviewDumpUrl.isNotBlank()) {
                runCatching { factCheckRepo.syncRemoteDump(fcConfig.claimReviewDumpUrl) }
            }

            Result.success()
        } catch (e: CancellationException) {
            // 1.13.5: WorkManager para el trabajo (sin red, batería baja, otra sincronización):
            // no es un error y no va al informe.
            throw e
        } catch (e: Exception) {
            ErrorLog.record(applicationContext, "Sincronización periódica", e)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "noticias_periodic_sync"

        fun defaultConstraints(): Constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PeriodicSyncWorker>(4, TimeUnit.HOURS)
                .setConstraints(defaultConstraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
