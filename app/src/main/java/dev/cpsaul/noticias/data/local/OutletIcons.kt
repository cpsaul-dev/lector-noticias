package dev.cpsaul.noticias.data.local

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.cpsaul.noticias.data.remote.OutletIconFetcher
import dev.cpsaul.noticias.domain.engine.OutletSites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Iconos de los medios (1.40.0). Viven en su propia carpeta, fuera de la caché de fotos: no se borran
 * al hacer sitio ni al vaciarla, así que salen sin conexión y también en los artículos guardados.
 * Son pocos (uno por web, 96 px) y se tienen todos en memoria.
 *
 * Cada fuente tiene su propio estado: cuando llega un icono solo se repintan las tarjetas de ese
 * medio, no la lista entera.
 */
object OutletIcons {
    /** Lado del icono guardado: 32 dp (el del lector) en una pantalla de 3x. */
    const val SIDE_PX = 96

    /** Por debajo se vería borroso: mejor la inicial. */
    private const val MIN_SIDE_PX = 32

    private const val DAY_MS = 24 * 3_600_000L
    private const val REFRESH_MS = 90 * DAY_MS
    private const val RETRY_NONE_MS = 7 * DAY_MS
    private const val RETRY_UNREACHABLE_MS = 3_600_000L
    private const val PARALLEL = 4
    private const val FEED_KEY = "feed_"
    private const val NEXT_KEY = "next_"

    private val byFeed = ConcurrentHashMap<String, MutableState<ImageBitmap?>>()
    private val byHost = ConcurrentHashMap<String, MutableState<ImageBitmap?>>()
    private val loadedState = mutableStateOf(false)

    /** Ya se leyó el disco: hasta entonces no se pinta la letra, para que no parpadee antes del icono. */
    val loaded: State<Boolean> get() = loadedState

    fun ofFeed(feedId: String): State<ImageBitmap?> = byFeed.getOrPut(feedId) { mutableStateOf(null) }

    /** Por web, para los guardados cuya fuente ya se borró. */
    fun ofHost(host: String): State<ImageBitmap?> = byHost.getOrPut(host) { mutableStateOf(null) }

    private fun dir(context: Context) = File(context.filesDir, "outlet_icons").apply { mkdirs() }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("outlet_icons", Context.MODE_PRIVATE)

    private fun fileFor(context: Context, host: String) = File(dir(context), "$host.png")

    /** Lee del disco los iconos guardados. Fuera del hilo principal. */
    fun load(context: Context) {
        dir(context).listFiles().orEmpty().filter { it.name.endsWith(".png") }.forEach { file ->
            val icon = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return@forEach
            publishHost(file.name.removeSuffix(".png"), icon)
        }
        prefs(context).all.forEach { (key, host) ->
            if (key.startsWith(FEED_KEY) && host is String) link(key.removePrefix(FEED_KEY), host)
        }
        loadedState.value = true
    }

    /**
     * Busca los iconos que falten. [articleUrls]: direcciones de los artículos de cada fuente, para
     * saber de qué web es. Un medio sin icono se vuelve a mirar en una semana; uno con icono, a los 90 días.
     */
    suspend fun refresh(
        context: Context,
        feeds: List<FeedEntity>,
        articleUrls: Map<String, List<String>>,
        fetcher: OutletIconFetcher = OutletIconFetcher(),
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val prefs = prefs(context)
        val gate = Semaphore(PARALLEL)
        // Una sola búsqueda por web, aunque la compartan varias fuentes (ORF, El País…).
        val sites = coroutineScope {
            feeds.filter { !articleUrls[it.id].isNullOrEmpty() }.map { feed ->
                async { gate.withPermit { feed.id to siteFor(prefs, feed, articleUrls.getValue(feed.id), fetcher) } }
            }.awaitAll()
        }.mapNotNull { (id, site) -> site?.let { id to it } }
        sites.forEach { (feedId, site) ->
            val host = OutletSites.hostKey(site) ?: return@forEach
            if (prefs.getString(FEED_KEY + feedId, null) != host) prefs.edit().putString(FEED_KEY + feedId, host).apply()
            link(feedId, host)
        }
        coroutineScope {
            sites.map { it.second }.distinctBy { OutletSites.hostKey(it) }.map { site ->
                async { gate.withPermit { refreshSite(context, prefs, site, sites, fetcher, nowMs) } }
            }.awaitAll()
        }
        Unit
    }

    private suspend fun siteFor(
        prefs: SharedPreferences,
        feed: FeedEntity,
        urls: List<String>,
        fetcher: OutletIconFetcher
    ): String? {
        OutletSites.siteOfArticles(urls)?.let { return it }
        prefs.getString(FEED_KEY + feed.id, null)?.let { return "https://$it/" }
        return fetcher.siteFromFeed(feed.url)
    }

    private suspend fun refreshSite(
        context: Context,
        prefs: SharedPreferences,
        site: String,
        sites: List<Pair<String, String>>,
        fetcher: OutletIconFetcher,
        nowMs: Long
    ) {
        val host = OutletSites.hostKey(site) ?: return
        if (prefs.getLong(NEXT_KEY + host, 0L) > nowMs) return
        val result = fetcher.fetch(site, ::sideOf)
        val icon = result.bytes?.let { bytes -> runCatching { normalize(bytes) }.getOrNull() }
        val wait = when {
            icon != null -> REFRESH_MS
            result.reachable -> RETRY_NONE_MS
            else -> RETRY_UNREACHABLE_MS
        }
        if (icon != null) {
            val target = fileFor(context, host)
            val tmp = File(target.parentFile, "$host.tmp")
            tmp.outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(target)) return
            publishHost(host, icon)
            sites.forEach { (feedId, other) -> if (OutletSites.hostKey(other) == host) link(feedId, host) }
        }
        prefs.edit().putLong(NEXT_KEY + host, nowMs + wait).apply()
    }

    private fun publishHost(host: String, icon: Bitmap) {
        icon.prepareToDraw()
        byHost.getOrPut(host) { mutableStateOf(null) }.value = icon.asImageBitmap()
    }

    private fun link(feedId: String, host: String) {
        val icon = byHost[host]?.value ?: return
        val state = byFeed.getOrPut(feedId) { mutableStateOf(null) }
        if (state.value !== icon) state.value = icon
    }

    /** Lado de la imagen, o null si no se puede leer, es diminuta o es un logotipo alargado. */
    internal fun sideOf(bytes: ByteArray): Int? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val min = minOf(bounds.outWidth, bounds.outHeight)
        val max = maxOf(bounds.outWidth, bounds.outHeight)
        return min.takeIf { it >= MIN_SIDE_PX && max <= it * 1.3 }
    }

    /**
     * Deja el icono listo para recortarse en círculo. Si llena el cuadrado, tal cual; si va suelto
     * sobre transparente, encogido y sobre blanco (u oscuro si el dibujo es claro), para que se vea
     * en los dos temas.
     */
    internal fun normalize(bytes: ByteArray): Bitmap? {
        val side = sideOf(bytes) ?: return null
        var sample = 1
        while (side / (sample * 2) >= SIDE_PX) sample *= 2
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val fills = fillsCircle(source)
        val out = Bitmap.createBitmap(SIDE_PX, SIDE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(if (!fills && isLight(source)) Color.rgb(28, 30, 33) else Color.WHITE)
        val scale = SIDE_PX * (if (fills) 1f else 0.68f) / if (fills) minOf(source.width, source.height) else maxOf(source.width, source.height)
        val w = (source.width * scale).roundToInt()
        val h = (source.height * scale).roundToInt()
        val left = (SIDE_PX - w) / 2
        val top = (SIDE_PX - h) / 2
        canvas.drawBitmap(source, null, Rect(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** ¿Es opaco el borde del círculo inscrito? */
    private fun fillsCircle(b: Bitmap): Boolean {
        val points = 32
        val opaque = (0 until points).count { i ->
            val a = 2 * Math.PI * i / points
            val x = (b.width * (0.5 + 0.46 * cos(a))).toInt().coerceIn(0, b.width - 1)
            val y = (b.height * (0.5 + 0.46 * sin(a))).toInt().coerceIn(0, b.height - 1)
            Color.alpha(b.getPixel(x, y)) > 200
        }
        return opaque >= points * 0.9
    }

    private fun isLight(b: Bitmap): Boolean {
        var sum = 0.0
        var count = 0
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val p = b.getPixel(x, y)
            if (Color.alpha(p) > 128) {
                sum += Color.luminance(p)
                count++
            }
        }
        return count > 0 && sum / count > 0.7
    }

    internal fun resetForTests() {
        byFeed.clear()
        byHost.clear()
        loadedState.value = false
    }
}
