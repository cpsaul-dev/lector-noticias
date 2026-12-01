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

@Composable
fun rememberScaledFileBitmap(
    filePath: String?,
    maxDimensionPx: Int = 960
): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = filePath, key2 = maxDimensionPx) {
        value = if (filePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(filePath)
                    if (!file.exists()) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return bitmap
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
