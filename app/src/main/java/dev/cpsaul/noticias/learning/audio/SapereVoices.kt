package dev.cpsaul.noticias.learning.audio

import android.content.Context
import android.util.Log
import dev.cpsaul.noticias.learning.engine.VOICE_MODELS
import dev.cpsaul.noticias.learning.engine.Voice
import dev.cpsaul.noticias.learning.engine.VoiceFile
import dev.cpsaul.noticias.learning.engine.VoiceModel
import dev.cpsaul.noticias.learning.engine.voiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Qué voces de Sapere hay en el móvil y cuál lee cada idioma. */
data class SapereVoicesState(
    /** Ids de las voces bajadas. */
    val installed: Set<String> = emptySet(),
    /** Las que se están bajando, de 0 a 100. */
    val progress: Map<String, Int> = emptyMap(),
    /** Las que no se pudieron bajar la última vez. */
    val failed: Set<String> = emptySet(),
    /** Idioma → voz elegida. Sin voz elegida, lee la natural de siempre o la del móvil. */
    val chosen: Map<String, String> = emptyMap(),
    /** Modelos que este móvil no pudo abrir: hasta reiniciar la app se usa otra voz. */
    val broken: Set<String> = emptySet()
)

/** Las voces de Sapere: bajarlas, borrarlas y elegir una por idioma. Leen sin red. */
class SapereVoices internal constructor(
    private val folder: File,
    private val readChosen: () -> Map<String, String>,
    private val saveChosen: (Map<String, String>) -> Unit,
    private val models: List<VoiceModel> = VOICE_MODELS,
    private val openIncluded: (String) -> InputStream
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    /** Un cambio cada vez por modelo, porque sus voces comparten ficheros. */
    private val order = models.associate { it.id to Mutex() }
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _state = MutableStateFlow(
        SapereVoicesState(
            installed = models.flatMap { model -> model.voices.filter { isComplete(model, it) }.map { it.id } }.toSet(),
            chosen = readChosen()
        )
    )
    val state: StateFlow<SapereVoicesState> = _state.asStateFlow()

    private fun folderOf(model: VoiceModel) = File(folder, model.id)
    private fun has(model: VoiceModel, file: VoiceFile) = File(folderOf(model), file.name).length() == file.size
    private fun isComplete(model: VoiceModel, voice: Voice) = has(model, voice.file) && model.files.all { has(model, it) }
    private fun modelOf(voice: Voice) = models.first { voice in it.voices }

    fun pathOf(model: VoiceModel): String = File(folderOf(model), model.files.first().name).path
    fun pathOf(model: VoiceModel, voice: Voice): String = File(folderOf(model), voice.file.name).path

    /** La voz que lee [langCode], o null si no hay ninguna elegida, bajada y que funcione. */
    fun voiceFor(langCode: String): Pair<VoiceModel, Voice>? {
        val st = _state.value
        val id = st.chosen[voiceLanguage(langCode)]?.takeIf { it in st.installed } ?: return null
        for (model in models) {
            if (model.id in st.broken) continue
            model.voices.find { it.id == id }?.let { return model to it }
        }
        return null
    }

    /** Lo que falta por bajar para tener [voice]: el modelo se baja una vez para todas sus voces. */
    fun missingBytes(voice: Voice): Long {
        val model = modelOf(voice)
        return (model.files + voice.file).filterNot { it.isIncluded || has(model, it) }.sumOf { it.size }
    }

    /** Elige [voice] para [language]; null vuelve a la voz de siempre. */
    fun choose(language: String, voice: Voice?) {
        _state.update { st ->
            st.copy(chosen = if (voice == null) st.chosen - language else st.chosen + (language to voice.id))
        }
        saveChosen(_state.value.chosen)
    }

    internal fun markBroken(model: VoiceModel) = _state.update { it.copy(broken = it.broken + model.id) }

    /** Baja [voice] y la elige. Si se corta, la próxima vez sigue por donde iba. */
    fun install(voice: Voice) {
        val st = _state.value
        if (voice.id in st.progress || voice.id in st.installed) return
        val model = modelOf(voice)
        val previous = jobs[voice.id]
        _state.update { it.copy(progress = it.progress + (voice.id to 0), failed = it.failed - voice.id) }
        jobs[voice.id] = scope.launch {
            try {
                previous?.join()
                order.getValue(model.id).withLock {
                    val into = folderOf(model)
                    if (!into.isDirectory && !into.mkdirs()) throw IOException("mkdirs $into")
                    val missing = (model.files + voice.file).filterNot { has(model, it) }
                    val total = missing.sumOf { it.size }.coerceAtLeast(1)
                    var before = 0L
                    for (file in missing) {
                        if (file.isIncluded) copy(file, into) else download(model, file, into) { read ->
                            report(voice, ((before + read) * 100 / total).toInt().coerceIn(0, 100))
                        }
                        before += file.size
                    }
                    coroutineContext.ensureActive()
                    _state.update {
                        it.copy(installed = it.installed + voice.id, progress = it.progress - voice.id, broken = it.broken - model.id)
                    }
                    choose(model.language, voice)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo bajar ${voice.id}", e)
                _state.update { it.copy(progress = it.progress - voice.id, failed = it.failed + voice.id) }
            }
        }
    }

    private fun report(voice: Voice, percent: Int) = _state.update { st ->
        val now = st.progress[voice.id]
        if (now == null || now == percent) st else st.copy(progress = st.progress + (voice.id to percent))
    }

    fun cancel(voice: Voice) = remove(voice)

    fun delete(voice: Voice) = remove(voice)

    /** Quita los ficheros de [voice] y, si nadie más usa el modelo, también el modelo. */
    private fun remove(voice: Voice) {
        val model = modelOf(voice)
        val running = jobs[voice.id]
        running?.cancel()
        _state.update {
            it.copy(installed = it.installed - voice.id, progress = it.progress - voice.id, failed = it.failed - voice.id)
        }
        if (_state.value.chosen[model.language] == voice.id) {
            // Si queda otra voz bajada del idioma, sigue leyendo una de Sapere.
            val other = models.filter { it.language == model.language }.flatMap { it.voices }
                .find { it.id in _state.value.installed }
            choose(model.language, other)
        }
        jobs[voice.id] = scope.launch {
            running?.join()
            order.getValue(model.id).withLock {
                val st = _state.value
                val isShared = model.voices.any { it.id != voice.id && (it.id in st.installed || it.id in st.progress) }
                if (isShared) {
                    for (name in listOf(voice.file.name, "${voice.file.name}.part")) File(folderOf(model), name).delete()
                } else {
                    folderOf(model).deleteRecursively()
                }
            }
        }
    }

    private fun copy(file: VoiceFile, into: File) {
        val part = File(into, "${file.name}.part")
        openIncluded(file.path).use { input -> part.outputStream().use { input.copyTo(it) } }
        finish(part, File(into, file.name))
    }

    private suspend fun download(model: VoiceModel, file: VoiceFile, into: File, onRead: (Long) -> Unit) {
        val part = File(into, "${file.name}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        // Son largos: si se corta la conexión, no se empieza de cero.
        val start = part.length().takeIf { it < file.size } ?: 0L
        val request = Request.Builder().url(model.address + file.path)
        if (start > 0) request.header("Range", "bytes=$start-")
        http.newCall(request.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            var count = if (response.code == 206) start else 0L
            if (count > 0) {
                part.inputStream().use { input ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
            }
            FileOutputStream(part, count > 0).use { output ->
                val input = response.body.byteStream()
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    count += read
                    onRead(count)
                }
            }
        }
        val checksum = digest.digest().joinToString("") { "%02x".format(it) }
        if (checksum != file.checksum) {
            part.delete()
            throw IOException("La descarga de ${file.name} está dañada")
        }
        finish(part, File(into, file.name))
    }

    private fun finish(part: File, target: File) {
        if (!part.renameTo(target)) throw IOException("rename ${target.name}")
    }

    companion object {
        private const val TAG = "SapereVoices"
        private const val PREFS = "voces_sapere"
        private const val KEY_CHOSEN = "elegidas"

        @Volatile
        private var instance: SapereVoices? = null

        fun get(context: Context): SapereVoices = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(context: Context): SapereVoices {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return SapereVoices(
                // Se pueden volver a bajar: no van en la copia de seguridad de Android.
                folder = File(context.noBackupFilesDir, "voces"),
                readChosen = {
                    prefs.getStringSet(KEY_CHOSEN, null).orEmpty()
                        .associate { it.substringBefore('=') to it.substringAfter('=') }
                },
                saveChosen = { chosen ->
                    prefs.edit().putStringSet(KEY_CHOSEN, chosen.map { "${it.key}=${it.value}" }.toSet()).apply()
                },
                openIncluded = context.assets::open
            )
        }
    }
}
