package dev.cpsaul.noticias.ai

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [OnDeviceTranslator] con ML Kit. El texto no sale del móvil; Google recibe solo datos de uso. */
class MlKitTranslator : OnDeviceTranslator {
    private val models: RemoteModelManager get() = RemoteModelManager.getInstance()

    override suspend fun downloadedLanguages(): Set<String> =
        models.getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet() + OnDeviceLanguages.BUILT_IN

    override suspend fun download(language: String, allowMobileData: Boolean) {
        val conditions = DownloadConditions.Builder().apply { if (!allowMobileData) requireWifi() }.build()
        models.download(model(language), conditions).await()
    }

    override suspend fun delete(language: String) {
        models.deleteDownloadedModel(model(language)).await()
    }

    override suspend fun translate(texts: List<String>, source: String, target: String): List<String> {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(tag(source))
            .setTargetLanguage(tag(target))
            .build()
        return Translation.getClient(options).use { client ->
            texts.map { text ->
                // Entre línea y línea se mira si se ha tocado «detener».
                currentCoroutineContext().ensureActive()
                client.translate(text).await()
            }
        }
    }

    private fun model(language: String) = TranslateRemoteModel.Builder(tag(language)).build()

    private fun tag(language: String): String =
        requireNotNull(TranslateLanguage.fromLanguageTag(language)) { "ML Kit no traduce «$language»" }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            val error = task.exception
            when {
                task.isCanceled -> continuation.cancel()
                error != null -> continuation.resumeWithException(error)
                else -> continuation.resume(task.result)
            }
        }
    }
}

/** De dónde sale el traductor del móvil; los tests ponen uno simulado (ML Kit no corre en Robolectric). */
object OnDeviceTranslators {
    var factory: () -> OnDeviceTranslator = { MlKitTranslator() }
}
