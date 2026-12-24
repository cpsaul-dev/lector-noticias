package dev.cpsaul.noticias.ui.components

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Caché en memoria de miniaturas ya decodificadas. Al volver a una tarjeta con el scroll
 * la imagen sale al instante, sin leer ni decodificar otra vez el archivo.
 * Tope: 1/8 de la memoria de la app (lo que recomienda Android para cachés de bitmaps).
 */
internal object DecodedImageCache {
    private val maxBytes = Runtime.getRuntime().maxMemory() / 8

    private val cache = SizedLruCache<ImageBitmap>(maxBytes) { (it.width.toLong() * it.height * 4).coerceAtLeast(1) }

    fun key(path: String, maxDimensionPx: Int): String = "$path@$maxDimensionPx"

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

/** LRU por tamaño en bytes: al pasarse del tope se descarta lo usado hace más tiempo. */
internal class SizedLruCache<V : Any>(
    private val maxBytes: Long,
    private val sizeOf: (V) -> Long
) {
    private val map = LinkedHashMap<String, V>(16, 0.75f, true)
    private var bytes = 0L

    @Synchronized
    fun get(key: String): V? = map[key]

    @Synchronized
    fun put(key: String, value: V) {
        map.put(key, value)?.let { bytes -= sizeOf(it) }
        bytes += sizeOf(value)
        val iterator = map.entries.iterator()
        while (bytes > maxBytes && iterator.hasNext()) {
            val eldest = iterator.next()
            if (eldest.key == key) continue
            bytes -= sizeOf(eldest.value)
            iterator.remove()
        }
    }

    @Synchronized
    fun size(): Int = map.size
}

@Composable
fun rememberScaledFileBitmap(
    filePath: String?,
    maxDimensionPx: Int = 960
): ImageBitmap? = rememberFilePhoto(filePath, maxDimensionPx).bitmap

/** Foto de un archivo: [isLoading] mientras se lee o se recupera, y después la imagen (o nada). */
internal data class FilePhoto(val bitmap: ImageBitmap?, val isLoading: Boolean)

@Composable
internal fun rememberFilePhoto(filePath: String?, maxDimensionPx: Int): FilePhoto {
    val cacheKey = filePath?.takeIf { it.isNotBlank() }?.let { DecodedImageCache.key(it, maxDimensionPx) }
    val photo by produceState(
        initialValue = cacheKey?.let { DecodedImageCache.get(it) }
            .let { FilePhoto(it, isLoading = it == null && cacheKey != null) },
        key1 = filePath,
        key2 = maxDimensionPx
    ) {
        val path = filePath
        if (path.isNullOrBlank() || cacheKey == null) {
            value = FilePhoto(null, isLoading = false)
            return@produceState
        }
        DecodedImageCache.get(cacheKey)?.let {
            value = FilePhoto(it, isLoading = false)
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            decodeScaledFile(path, maxDimensionPx) ?: run {
                // Sin archivo (caché borrada o llena, o la descarga falló) o archivo roto: se vuelve
                // a bajar la foto de la web y se intenta otra vez. Una noticia con foto no se queda sin ella.
                File(path).takeIf { it.exists() }?.delete()
                if (ImageRecovery.tryRecover(path)) decodeScaledFile(path, maxDimensionPx) else null
            }
        }?.also { DecodedImageCache.put(cacheKey, it) }
        value = FilePhoto(decoded, isLoading = false)
    }
    return photo
}

private fun decodeScaledFile(path: String, maxDimensionPx: Int): ImageBitmap? = runCatching {
    val file = File(path)
    if (!file.exists() || file.length() == 0L) return@runCatching null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    // Se sube a la gráfica antes de enseñarla: si no, la subida caía en el fotograma en que aparece.
    BitmapFactory.decodeFile(file.absolutePath, opts)?.also { it.prepareToDraw() }?.asImageBitmap()
}.getOrNull()

/**
 * Recupera fotos de noticias cuyo archivo local ya no está. La app conecta [recover] con el
 * repositorio (que sabe la dirección web de cada foto). Un fallo (sin red) se reintenta pasado un minuto.
 */
object ImageRecovery {
    @Volatile
    var recover: (suspend (String) -> Boolean)? = null

    private val lastAttempt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val RETRY_AFTER_MS = 60_000L

    suspend fun tryRecover(path: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val fn = recover ?: return false
        val previous = lastAttempt[path]
        if (previous != null && nowMs - previous < RETRY_AFTER_MS) return false
        lastAttempt[path] = nowMs
        val ok = runCatching { fn(path) }.getOrDefault(false)
        if (ok) lastAttempt.remove(path)
        return ok
    }

    internal fun resetForTests() {
        lastAttempt.clear()
        recover = null
    }
}

@Composable
fun rememberScaledBytesBitmap(
    bytes: ByteArray?,
    maxDimensionPx: Int = 384
): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = bytes, key2 = maxDimensionPx) {
        value = if (bytes == null || bytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return bitmap
}

private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    if (width <= 0 || height <= 0 || maxDim <= 0) return 1
    var inSampleSize = 1
    var halfW = width
    var halfH = height
    while (halfW / 2 >= maxDim || halfH / 2 >= maxDim) {
        inSampleSize *= 2
        halfW /= 2
        halfH /= 2
    }
    return inSampleSize
}
