package dev.cpsaul.noticias.learning.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import dev.cpsaul.noticias.learning.engine.NaturalVoicePlan
import dev.cpsaul.noticias.learning.engine.SpeechPart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** En qué punto está la voz natural del móvil. */
sealed interface NaturalVoiceStatus {
    /** No está bajada. */
    data object NotInstalled : NaturalVoiceStatus

    /** Bajándose: [percent] de 0 a 100, o null si no se sabe el total. */
    data class Downloading(val percent: Int?) : NaturalVoiceStatus

    /** Bajada pero desactivada (se usa la voz del sistema). */
    data object Installed : NaturalVoiceStatus

    /** Bajada y cargándose en memoria (unos segundos). */
    data object Loading : NaturalVoiceStatus

    /** Lista para leer. */
    data object Ready : NaturalVoiceStatus

    /** Algo falló (sin red, sin espacio, el móvil no la puede cargar…). */
    data class Failed(val message: String) : NaturalVoiceStatus
}

data class NaturalVoiceState(
    val status: NaturalVoiceStatus = NaturalVoiceStatus.NotInstalled,
    /** Si se usa la voz natural cuando está lista (si no, la del sistema). */
    val enabled: Boolean = true,
    /** Estilo de voz del modelo, de 0 a [NaturalVoicePlan.SPEAKERS] - 1. */
    val speaker: Int = 0
)

/**
 * Voz natural dentro de Pulse: Supertonic 3 (Supertone, licencia OpenRAIL-M) con sherpa-onnx
 * (Apache-2.0). Se baja una vez desde la página oficial de sherpa-onnx, se guarda en la app y
 * lee sin red, sin claves y sin mandar el texto a ningún sitio. Si no está o falla, Pulse sigue
 * con la voz del sistema.
 *
 * Avisa como el motor del sistema (inicio, palabra que suena, final) con los mismos ids de trozo
 * (`<base>#p<n>`), para que el reproductor y el resaltado funcionen igual con las dos voces.
 */
class NaturalVoice private constructor(context: Context) {

    interface Listener {
        fun onStart(utteranceId: String)
        fun onRange(utteranceId: String, start: Int, end: Int)
        fun onDone(utteranceId: String)
        fun onError(utteranceId: String)
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val modelDir = File(appContext.filesDir, "voz-natural/${NaturalVoicePlan.MODEL_NAME}")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Un solo hilo para el modelo: sherpa-onnx no genera dos audios a la vez con el mismo objeto. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val modelDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val _state = MutableStateFlow(
        NaturalVoiceState(
            status = when {
                !isInstalled() -> NaturalVoiceStatus.NotInstalled
                prefs.getBoolean(KEY_ENABLED, true) -> NaturalVoiceStatus.Loading
                else -> NaturalVoiceStatus.Installed
            },
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            speaker = prefs.getInt(KEY_SPEAKER, 0).coerceIn(0, NaturalVoicePlan.SPEAKERS - 1)
        )
    )
    val state: StateFlow<NaturalVoiceState> = _state.asStateFlow()

    @Volatile
    private var tts: OfflineTts? = null
    private var loadJob: Job? = null
    private var downloadJob: Job? = null
    private var speakJob: Job? = null

    /** Pista de audio de lo que suena ahora; cada lectura tiene la suya (ver [stop]). */
    @Volatile
    private var current: Playback? = null

    /** Audio ya generado de la frase siguiente (texto, idioma, voz, velocidad) → muestras. */
    @Volatile
    private var prefetched: Pair<String, FloatArray>? = null
    private var prefetchJob: Job? = null

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** true si está lista, activada y sabe leer [langCode]. */
    fun canSpeak(langCode: String): Boolean {
        val st = _state.value
        return st.enabled && st.status == NaturalVoiceStatus.Ready && tts != null && NaturalVoicePlan.supports(langCode)
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _state.update { st ->
            val status = when {
                !enabled && st.status == NaturalVoiceStatus.Loading -> NaturalVoiceStatus.Installed
                else -> st.status
            }
            st.copy(enabled = enabled, status = status)
        }
        if (enabled) warmUp()
    }

    fun setSpeaker(speaker: Int) {
        val s = speaker.coerceIn(0, NaturalVoicePlan.SPEAKERS - 1)
        prefs.edit().putInt(KEY_SPEAKER, s).apply()
        prefetched = null
        _state.update { it.copy(speaker = s) }
    }

    // ---------- Descarga y carga ----------

    private fun isInstalled(): Boolean =
        NaturalVoicePlan.isComplete(NaturalVoicePlan.REQUIRED_FILES.associateWith { File(modelDir, it).length() })

    /** Carga el modelo en memoria en segundo plano, si está bajado y activado. */
    fun warmUp() {
        if (!_state.value.enabled || tts != null || !isInstalled()) return
        if (loadJob?.isActive == true) return
        _state.update { it.copy(status = NaturalVoiceStatus.Loading) }
        loadJob = scope.launch(modelDispatcher) {
            val loaded = runCatching { OfflineTts(config = modelConfig()) }
            loaded.onSuccess { engine ->
                tts = engine
                _state.update { it.copy(status = NaturalVoiceStatus.Ready) }
            }.onFailure { e ->
                _state.update { it.copy(status = NaturalVoiceStatus.Failed(e.message ?: e.javaClass.simpleName)) }
            }
        }
    }

    private fun modelConfig(): OfflineTtsConfig {
        val dir = modelDir.absolutePath
        return OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = "$dir/duration_predictor.int8.onnx",
                    textEncoder = "$dir/text_encoder.int8.onnx",
                    vectorEstimator = "$dir/vector_estimator.int8.onnx",
                    vocoder = "$dir/vocoder.int8.onnx",
                    ttsJson = "$dir/tts.json",
                    unicodeIndexer = "$dir/unicode_indexer.bin",
                    voiceStyle = "$dir/voice.bin"
                ),
                numThreads = THREADS,
                debug = false
            )
        )
    }

    /** Baja el modelo (unos 130 MB) y lo deja listo. Se puede llamar otra vez si falló. */
    fun download() {
        if (downloadJob?.isActive == true) return
        _state.update { it.copy(status = NaturalVoiceStatus.Downloading(0)) }
        downloadJob = scope.launch {
            val tmp = File(modelDir.parentFile, "${NaturalVoicePlan.MODEL_NAME}.parcial")
            try {
                tmp.deleteRecursively()
                tmp.mkdirs()
                val client = OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build()
                client.newCall(Request.Builder().url(NaturalVoicePlan.MODEL_URL).build()).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val body = checkNotNull(response.body)
                    val total = body.contentLength()
                    val counting = CountingStream(body.byteStream()) { read ->
                        _state.update { it.copy(status = NaturalVoiceStatus.Downloading(NaturalVoicePlan.percent(read, total))) }
                    }
                    extract(counting, tmp)
                }
                val sizes = NaturalVoicePlan.REQUIRED_FILES.associateWith { File(tmp, it).length() }
                check(NaturalVoicePlan.isComplete(sizes)) { "incomplete" }
                releaseModel()
                modelDir.deleteRecursively()
                modelDir.parentFile?.mkdirs()
                check(tmp.renameTo(modelDir)) { "rename" }
                _state.update { it.copy(status = NaturalVoiceStatus.Loading, enabled = true) }
                prefs.edit().putBoolean(KEY_ENABLED, true).apply()
                warmUp()
            } catch (e: Exception) {
                tmp.deleteRecursively()
                if (e is kotlinx.coroutines.CancellationException) {
                    _state.update { it.copy(status = if (isInstalled()) NaturalVoiceStatus.Loading else NaturalVoiceStatus.NotInstalled) }
                    if (isInstalled()) warmUp()
                    throw e
                }
                _state.update { it.copy(status = NaturalVoiceStatus.Failed(e.message ?: e.javaClass.simpleName)) }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    /** Desempaqueta solo los ficheros conocidos del .tar.bz2, sin carpetas. */
    private suspend fun extract(input: InputStream, into: File) {
        TarArchiveInputStream(BZip2CompressorInputStream(input.buffered(BUFFER))).use { tar ->
            while (true) {
                coroutineContext.ensureActive()
                val entry = tar.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = NaturalVoicePlan.storedName(entry.name) ?: continue
                File(into, name).outputStream().buffered(BUFFER).use { out -> tar.copyTo(out, BUFFER) }
            }
        }
    }

    /** Borra el modelo bajado (libera unos 130 MB). */
    fun delete() {
        downloadJob?.cancel()
        stop()
        scope.launch(modelDispatcher) {
            releaseModel()
            modelDir.deleteRecursively()
            _state.update { it.copy(status = NaturalVoiceStatus.NotInstalled) }
        }
    }

    private fun releaseModel() {
        prefetched = null
        runCatching { tts?.release() }
        tts = null
    }

    // ---------- Lectura ----------

    /**
     * Lee los [parts] de una frase uno tras otro, con su pausa, y avisa a [listener] con los ids
     * `<base>#p<n>`. [prefetchNext] es el texto que vendrá después, para tenerlo generado a tiempo.
     */
    fun speak(
        base: String,
        parts: List<SpeechPart>,
        langCode: String,
        rate: Float,
        volume: Float,
        listener: Listener,
        prefetchNext: List<SpeechPart> = emptyList()
    ) {
        stop()
        if (parts.isEmpty()) return
        val lang = NaturalVoicePlan.modelLanguage(langCode)
        val speaker = _state.value.speaker
        speakJob = scope.launch {
            val lastId = "$base#p${parts.lastIndex}"
            try {
                val playback = newPlayback() ?: error("AudioTrack")
                playback.track.setVolume(volume)
                playback.track.play()
                var next = async(modelDispatcher) { samplesFor(parts[0].text, lang, speaker, rate) }
                for ((i, part) in parts.withIndex()) {
                    val samples = next.await()
                    if (i + 1 < parts.size) {
                        next = async(modelDispatcher) { samplesFor(parts[i + 1].text, lang, speaker, rate) }
                    } else if (prefetchNext.isNotEmpty()) {
                        prefetch(prefetchNext.first().text, lang, speaker, rate)
                    }
                    val id = "$base#p$i"
                    if (i == 0) listener.onStart(id)
                    playback.play(samples, part.text) { start, end -> listener.onRange(id, start, end) }
                    if (part.pauseAfterMs > 0 && i < parts.lastIndex) playback.writeSilence(part.pauseAfterMs)
                }
                playback.waitUntilPlayed()
                if (current === playback) listener.onDone(lastId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (current == null) return@launch // se paró a mano: no es un fallo
                _state.update { it.copy(status = NaturalVoiceStatus.Failed(e.message ?: e.javaClass.simpleName)) }
                releaseModel()
                listener.onError(lastId)
            }
        }
    }

    /** Dice una palabra o frase suelta (dictado, tarjetas). */
    fun speakOnce(text: String, langCode: String, rate: Float) {
        stop()
        if (text.isBlank()) return
        val lang = NaturalVoicePlan.modelLanguage(langCode)
        val speaker = _state.value.speaker
        speakJob = scope.launch {
            runCatching {
                val samples = withContext(modelDispatcher) { samplesFor(text, lang, speaker, rate) }
                val playback = newPlayback() ?: return@runCatching
                playback.track.setVolume(1f)
                playback.track.play()
                playback.play(samples, text) { _, _ -> }
                playback.waitUntilPlayed()
            }
        }
    }

    /** Para lo que esté sonando al momento. */
    fun stop() {
        speakJob?.cancel()
        speakJob = null
        // Se suelta la pista: así una escritura que estaba esperando vuelve enseguida y nunca
        // suena tarde audio de la frase anterior. La siguiente lectura crea otra.
        val old = current
        current = null
        old?.let { p ->
            runCatching {
                p.track.pause()
                p.track.flush()
                p.track.release()
            }
        }
    }

    fun release() {
        stop()
        prefetchJob?.cancel()
    }

    private fun prefetch(text: String, lang: String, speaker: Int, rate: Float) {
        val key = key(text, lang, speaker, rate)
        if (prefetched?.first == key) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(modelDispatcher) {
            val samples = runCatching { generate(text, lang, speaker, rate) }.getOrNull() ?: return@launch
            prefetched = key to samples
        }
    }

    /** Audio de [text]: el ya preparado si es el que se generó por adelantado, o uno nuevo. */
    private fun samplesFor(text: String, lang: String, speaker: Int, rate: Float): FloatArray {
        val key = key(text, lang, speaker, rate)
        prefetched?.let { (k, samples) -> if (k == key) return samples }
        return generate(text, lang, speaker, rate)
    }

    private fun generate(text: String, lang: String, speaker: Int, rate: Float): FloatArray {
        val engine = checkNotNull(tts) { "model not loaded" }
        val config = GenerationConfig(sid = speaker, speed = rate, extra = mapOf("lang" to lang))
        return engine.generateWithConfig(text.trim(), config).samples
    }

    private fun key(text: String, lang: String, speaker: Int, rate: Float) = "$lang|$speaker|$rate|${text.trim()}"

    // ---------- Audio ----------

    private fun newPlayback(): Playback? {
        val rate = tts?.sampleRate() ?: return null
        val minBuffer = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val created = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuffer, rate * 4 / 5))
            .build()
        return Playback(created, rate).also { current = it }
    }

    /** Una pista de audio y lo que se lleva escrito en ella. */
    private class Playback(val track: AudioTrack, private val sampleRate: Int) {
        private var framesWritten = 0L

        private fun head(): Long = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL

        /**
         * Escribe [samples] en trozos pequeños y, mientras suena, avisa de la palabra de [text] que va
         * sonando (estimada por la parte del audio que ya se oyó).
         */
        suspend fun play(samples: FloatArray, text: String, onWord: (Int, Int) -> Unit) {
            val startFrame = framesWritten
            val total = samples.size.coerceAtLeast(1)
            var lastWord: IntRange? = null
            fun report() {
                val played = head() - startFrame
                if (played < 0) return
                val word = NaturalVoicePlan.wordAt(text, played.toDouble() / total) ?: return
                if (word != lastWord) {
                    lastWord = word
                    onWord(word.first, word.last + 1)
                }
            }
            var offset = 0
            val chunk = (sampleRate / 10).coerceAtLeast(256)
            while (offset < samples.size) {
                coroutineContext.ensureActive()
                val written = track.write(samples, offset, minOf(chunk, samples.size - offset), AudioTrack.WRITE_BLOCKING)
                if (written <= 0) {
                    coroutineContext.ensureActive()
                    error("AudioTrack write $written")
                }
                offset += written
                framesWritten += written
                report()
            }
            // Lo último que se escribió aún está sonando: se sigue marcando casi hasta el final,
            // dejando 0,2 s en la pista para que el trozo siguiente empalme sin corte.
            var waited = 0L
            while (head() < framesWritten - sampleRate / 5 && waited < MAX_DRAIN_MS) {
                coroutineContext.ensureActive()
                report()
                delay(POLL_MS)
                waited += POLL_MS
            }
        }

        suspend fun writeSilence(millis: Long) {
            val frames = (sampleRate * millis / 1000).toInt()
            val zeros = FloatArray(frames)
            var offset = 0
            while (offset < frames) {
                coroutineContext.ensureActive()
                val written = track.write(zeros, offset, minOf(frames - offset, sampleRate / 10), AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
                framesWritten += written
            }
        }

        suspend fun waitUntilPlayed() {
            var waited = 0L
            while (head() < framesWritten && waited < MAX_DRAIN_MS) {
                coroutineContext.ensureActive()
                delay(POLL_MS)
                waited += POLL_MS
            }
        }
    }

    /** Cuenta lo que se va leyendo de la descarga, para el progreso. */
    private class CountingStream(input: InputStream, private val onProgress: (Long) -> Unit) : FilterInputStream(input) {
        private var count = 0L
        private var lastReport = 0L

        override fun read(): Int = super.read().also { if (it >= 0) advance(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) advance(it.toLong()) }

        private fun advance(n: Long) {
            count += n
            if (count - lastReport >= REPORT_EVERY) {
                lastReport = count
                onProgress(count)
            }
        }
    }

    companion object {
        private const val PREFS = "voz_natural"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SPEAKER = "speaker"
        private const val THREADS = 2
        private const val BUFFER = 64 * 1024
        private const val POLL_MS = 40L
        private const val MAX_DRAIN_MS = 3_000L
        private const val REPORT_EVERY = 512L * 1024L

        @Volatile
        private var instance: NaturalVoice? = null

        fun get(context: Context): NaturalVoice =
            instance ?: synchronized(this) {
                instance ?: NaturalVoice(context).also { instance = it }
            }
    }
}
