package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.noticias.learning.engine.NaturalVoicePlan
import dev.cpsaul.noticias.learning.engine.SpeechPart
import dev.cpsaul.noticias.learning.engine.Voice
import dev.cpsaul.noticias.learning.engine.VoiceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Convierte texto en sonido con un modelo. Se usa desde un solo hilo. */
internal interface Synthesizer {
    val sampleRate: Int

    /** Da el sonido por partes, según se hace, hasta que [sink] devuelve false. */
    fun speak(text: String, language: String, voice: Voice, sink: (ShortArray) -> Boolean)
    fun close()
}

/**
 * Lee con las voces de Sapere. El sonido empieza antes de tener la frase entera, y la frase
 * siguiente se va haciendo mientras suena esta. Si el móvil no da abasto, espera a tener más
 * antes de seguir ([margin]), en lugar de sonar a trompicones.
 *
 * Avisa con los mismos ids que [NaturalVoice] (`<base>#p<n>`).
 */
internal class VoiceReader(
    private val open: (VoiceModel) -> Synthesizer,
    private val newOutput: (sampleRate: Int) -> SoundOutput = ::SpeakerOutput,
    private val onBroken: (VoiceModel) -> Unit = {},
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Un solo hilo para los modelos: usan todos los núcleos rápidos. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val modelDispatcher = dispatcher.limitedParallelism(1)

    private data class Key(val text: String, val language: String, val voiceId: String)

    /** El sonido de un texto, que puede estar aún haciéndose. */
    private class Sound {
        private val parts = ArrayList<ShortArray>()

        /** Cambia cada vez que llega algo o se acaba. */
        val version = MutableStateFlow(0)

        @Volatile
        var sampleRate = 0

        @Volatile
        var frames = 0L

        @Volatile
        var isComplete = false

        @Volatile
        var failure: Throwable? = null

        @Volatile
        var isUnwanted = false

        fun add(part: ShortArray): Boolean {
            synchronized(parts) { parts.add(part) }
            frames += part.size
            version.value++
            return !isUnwanted
        }

        fun part(index: Int): ShortArray? = synchronized(parts) { parts.getOrNull(index) }

        fun finish(error: Throwable? = null) {
            failure = error
            isComplete = true
            version.value++
        }
    }

    private class Piece(val id: String, val text: String, val start: Long, val sound: Sound)

    private val sounds = LinkedHashMap<Key, Sound>()

    /** Modelos abiertos, del menos al más reciente. Dos, para los modos que alternan idiomas. */
    private val openModels = LinkedHashMap<String, Synthesizer>()
    private var reading: Job? = null
    private var idle: Job? = null

    @Volatile
    private var output: SoundOutput? = null

    @Volatile
    private var speed = 1f

    @Volatile
    private var margin = MARGIN_MS

    @Synchronized
    fun speak(
        base: String,
        parts: List<SpeechPart>,
        model: VoiceModel,
        voice: Voice,
        speed: Float,
        volume: Float,
        listener: NaturalVoice.Listener,
        prefetchNext: List<SpeechPart> = emptyList()
    ) {
        stopReading()
        if (parts.isEmpty()) return
        this.speed = speed
        val language = model.language
        fun key(part: SpeechPart) = Key(part.text.trim(), language, voice.id)
        val wanted = (parts + prefetchNext).map(::key).toSet()
        sounds.entries.removeAll { (key, sound) ->
            (key !in wanted || sound.failure != null).also { if (it) sound.isUnwanted = true }
        }
        for (key in wanted) sounds.getOrPut(key) { make(key, model, voice) }
        val mine = parts.map { sounds.getValue(key(it)) }
        reading = scope.launch {
            try {
                read(base, parts, mine, volume, listener)
                coroutineContext.ensureActive()
                listener.onDone("$base#p${parts.lastIndex}")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                coroutineContext.ensureActive()
                onBroken(model)
                listener.onError("$base#p${parts.lastIndex}")
            }
        }
    }

    private fun make(key: Key, model: VoiceModel, voice: Voice): Sound {
        val sound = Sound()
        scope.launch(modelDispatcher) {
            if (sound.isUnwanted) return@launch
            try {
                val synthesizer = opened(model)
                sound.sampleRate = synthesizer.sampleRate
                synthesizer.speak(key.text, key.language, voice, sound::add)
                sound.finish()
            } catch (e: Throwable) {
                // También UnsatisfiedLinkError: en un móvil sin este motor lee la voz de siempre.
                sound.finish(e)
            }
        }
        return sound
    }

    private fun opened(model: VoiceModel): Synthesizer {
        val found = openModels.remove(model.id)
        if (found == null) {
            while (openModels.size >= MOST_MODELS) {
                val oldest = openModels.keys.first()
                openModels.remove(oldest)?.close()
            }
        }
        return (found ?: open(model)).also { openModels[model.id] = it }
    }

    private suspend fun read(
        base: String,
        parts: List<SpeechPart>,
        mine: List<Sound>,
        volume: Float,
        listener: NaturalVoice.Listener
    ) {
        val pieces = ArrayList<Piece>()
        var speaker: SoundOutput? = null
        var written = 0L
        var lastWord: Pair<Int, IntRange>? = null

        fun reportWord() {
            val played = speaker?.played ?: return
            val index = pieces.indexOfLast { it.start <= played }
            val piece = pieces.getOrNull(index) ?: return
            val total = if (piece.sound.isComplete) piece.sound.frames else maxOf(piece.sound.frames, estimate(piece))
            val word = NaturalVoicePlan.wordAt(piece.text, (played - piece.start).toDouble() / total.coerceAtLeast(1)) ?: return
            if (lastWord == index to word) return
            lastWord = index to word
            listener.onRange(piece.id, word.first, word.last + 1)
        }

        /** Espera a que [enough] del sonido esté hecho, sin dejar de marcar la palabra. */
        suspend fun await(sound: Sound, enough: () -> Boolean) {
            while (!sound.isComplete && !enough()) {
                val version = sound.version.value
                if (sound.isComplete || enough()) break
                withTimeoutOrNull(POLL_MS) { sound.version.first { it != version } }
                reportWord()
            }
            sound.failure?.let { throw it }
        }

        suspend fun write(out: SoundOutput, samples: ShortArray, sampleRate: Int) {
            val step = sampleRate / 10
            for (from in samples.indices step step) {
                coroutineContext.ensureActive()
                val count = minOf(step, samples.size - from)
                out.write(samples, from, count)
                written += count
                reportWord()
            }
        }

        try {
            for ((i, part) in parts.withIndex()) {
                val sound = mine[i]
                fun marginFrames() = (sound.sampleRate * (margin / 1000f) * speed).toLong()
                await(sound) { sound.sampleRate > 0 && sound.frames >= marginFrames() }
                val rate = sound.sampleRate
                if (rate <= 0) throw IOException("sample rate")
                val out = speaker ?: newOutput(rate).also {
                    speaker = it
                    output = it
                    it.setVolume(volume)
                    it.setSpeed(speed)
                    // Se pudo parar mientras se abría.
                    coroutineContext.ensureActive()
                }
                val piece = Piece("$base#p$i", part.text, written, sound)
                pieces += piece
                if (i == 0) listener.onStart(piece.id)
                var index = 0
                while (true) {
                    val ready = sound.part(index)
                    if (ready != null) {
                        write(out, ready, rate)
                        index++
                        continue
                    }
                    if (sound.isComplete) break
                    val since = System.nanoTime()
                    await(sound) { sound.part(index) != null }
                    if ((System.nanoTime() - since) / 1_000_000 > LONGEST_WAIT_MS && !sound.isComplete) {
                        margin = (margin * 2).coerceAtMost(LONGEST_MARGIN_MS)
                        val from = sound.frames
                        await(sound) { sound.frames - from >= marginFrames() }
                    }
                }
                sound.failure?.let { throw it }
                // La pausa entre frases la pone el reproductor.
                val pause = if (i == parts.lastIndex) 0L else part.pauseAfterMs
                if (pause > 0) write(out, ShortArray((rate * pause / 1000).toInt()), rate)
            }
            // Lo último aún está sonando.
            val out = speaker ?: return
            var still = 0L
            var before = out.played
            while (before < written && still < MAX_STILL_MS) {
                delay(POLL_MS)
                reportWord()
                val now = out.played
                still = if (now == before) still + POLL_MS else 0
                before = now
            }
        } finally {
            speaker?.let {
                if (output === it) output = null
                it.close()
            }
        }
    }

    /** Lo que durará un texto que aún se está haciendo: unas 15 letras por segundo. */
    private fun estimate(piece: Piece): Long = piece.text.length.toLong() * piece.sound.sampleRate / 15

    /** Cambia la velocidad de lo que suena, sin cortarlo. */
    fun setSpeed(speed: Float) {
        this.speed = speed
        output?.setSpeed(speed)
    }

    /** Calla. Los modelos se sueltan si no se vuelve a leer en un rato, porque ocupan mucha memoria. */
    @Synchronized
    fun stop() {
        stopReading()
        if (sounds.isEmpty()) return
        idle = scope.launch {
            delay(IDLE_MS)
            releaseModels()
        }
    }

    private fun stopReading() {
        idle?.cancel()
        idle = null
        reading?.cancel()
        reading = null
        output?.silence()
        output = null
    }

    @Synchronized
    private fun releaseModels() {
        sounds.values.forEach { it.isUnwanted = true }
        sounds.clear()
        scope.launch(modelDispatcher) {
            openModels.values.forEach { it.close() }
            openModels.clear()
        }
    }

    companion object {
        private const val MOST_MODELS = 2
        private const val MARGIN_MS = 600
        private const val LONGEST_MARGIN_MS = 12_000
        private const val LONGEST_WAIT_MS = 400
        private const val POLL_MS = 40L
        private const val MAX_STILL_MS = 3_000L
        private const val IDLE_MS = 5 * 60_000L
    }
}

/** Un modelo abierto con el motor de Rust. */
internal class NativeSynthesizer(private val voices: SapereVoices, private val model: VoiceModel) : Synthesizer {
    private val handle = NativeSpeech.open(voices.pathOf(model))
    override val sampleRate = NativeSpeech.sampleRate(handle)

    override fun speak(text: String, language: String, voice: Voice, sink: (ShortArray) -> Boolean) =
        NativeSpeech.speak(handle, text, language, voices.pathOf(model, voice), voice.volume) { sink(it) }

    override fun close() = NativeSpeech.close(handle)
}
