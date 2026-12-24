package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.domain.engine.OutletSites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Baja el icono de un medio desde su propia web (1.40.0). */
class OutletIconFetcher(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    /** [reachable]: la web contestó algo; si no, puede ser la red y se reintenta antes. */
    class Result(val bytes: ByteArray?, val reachable: Boolean)

    /** La web que declara el feed, para los agregadores (sus artículos son de webs distintas). */
    suspend fun siteFromFeed(feedUrl: String): String? = withContext(Dispatchers.IO) {
        get(feedUrl, MAX_FEED_BYTES, truncate = true).bytes?.let { OutletSites.siteOfFeed(it.toString(Charsets.UTF_8)) }
    }

    /**
     * El mejor icono de [siteUrl]. [sideOf] devuelve el lado en píxeles de una imagen, o null si no se
     * puede dibujar o no es más o menos cuadrada.
     */
    suspend fun fetch(siteUrl: String, sideOf: (ByteArray) -> Int?): Result = withContext(Dispatchers.IO) {
        // Los iconos se declaran en la cabecera: basta el principio de la página.
        val page = get(siteUrl, MAX_HTML_BYTES, truncate = true)
        if (!page.reachable) return@withContext page
        var best: ByteArray? = null
        var bestSide = 0
        suspend fun tryAll(urls: List<String>) {
            for (url in urls) {
                if (bestSide >= OutletSites.MIN_GOOD_SIDE) return
                coroutineContext.ensureActive()
                val bytes = get(url, MAX_ICON_BYTES, truncate = false).bytes ?: continue
                val side = sideOf(bytes) ?: continue
                if (side > bestSide) {
                    best = bytes
                    bestSide = side
                }
            }
        }
        val html = page.bytes?.toString(Charsets.UTF_8)
        tryAll(OutletSites.iconCandidates(html, siteUrl))
        if (bestSide < OutletSites.MIN_GOOD_SIDE) {
            OutletSites.manifestUrl(html, siteUrl)?.let { url ->
                get(url, MAX_FEED_BYTES, truncate = false).bytes
                    ?.let { tryAll(OutletSites.manifestIcons(it.toString(Charsets.UTF_8), url)) }
            }
        }
        Result(best, reachable = true)
    }

    private fun get(url: String, maxBytes: Long, truncate: Boolean): Result = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@use Result(null, reachable = true)
            val source = res.body.source()
            val tooBig = source.request(maxBytes + 1)
            if (tooBig && !truncate) return@use Result(null, reachable = true)
            Result(source.buffer.readByteArray(minOf(source.buffer.size, maxBytes)), reachable = true)
        }
    }.getOrElse { Result(null, reachable = false) }

    private companion object {
        const val USER_AGENT = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
        const val MAX_HTML_BYTES = 384L * 1024
        const val MAX_FEED_BYTES = 64L * 1024
        const val MAX_ICON_BYTES = 1024L * 1024
    }
}
