package dev.cpsaul.noticias.learning.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.cpsaul.noticias.domain.engine.PortadaPodcast
import dev.cpsaul.noticias.learning.engine.KaraokeMode
import dev.cpsaul.noticias.learning.engine.KaraokeTiming
import dev.cpsaul.noticias.learning.engine.ReadAlong
import dev.cpsaul.noticias.learning.engine.SenseChunker
import dev.cpsaul.noticias.learning.engine.SpeechPart
import dev.cpsaul.noticias.learning.engine.SpeechText
import dev.cpsaul.noticias.learning.engine.VariantChunker
import dev.cpsaul.noticias.learning.model.AlignedSentence
import dev.cpsaul.noticias.learning.model.BimodalMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.Locale

data class BilingualPlaylistItem(
    val sentenceId: String,
    val l2Text: String,
    val l1Text: String? = null,
    /** 1.18.0: idioma propio de esta frase (resumen hablado de Portada); null = el de la lista. */
    val lang: String? = null
)

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isTtsReady: Boolean = false,
    val currentIndex: Int = 0,
    val currentSentenceId: String? = null,
    val activeL2Text: String = "",
    val activeL1Subtitle: String? = null,
    val bimodalMode: BimodalMode = BimodalMode.OFF,
    val speechRate: Float = 1.0f,
    val totalItems: Int = 0,
    val variantHash: String = "",
    /** true mientras la voz lee la frase en el idioma que se aprende (la que se ve en pantalla). */
    val isSpeakingL2: Boolean = true,
    /** Palabra que se está pronunciando, como posiciones dentro de [activeL2Text]; -1 si no se sabe. */
    val spokenWordStart: Int = -1,
    val spokenWordEnd: Int = -1,
    /** Artículo y texto (original, versión o traducción) cargados en el reproductor. */
    val articleId: String = "",
    val sourceKey: String = "",
    /** Idioma de la voz actual y, si no hay voz instalada para él, ese idioma (se usa la voz por defecto). */
    val speakingLang: String = "",
    val missingVoiceLang: String? = null,
    /** País de la voz que suena (AT, DE…), para saber si es acento austriaco o alemán; null si no se sabe. */
    val voiceCountry: String? = null,
    /** Modo karaoke del modo aprender (bucle, escucha y repite, voz silenciada o huecos). */
    val karaokeMode: KaraokeMode = KaraokeMode.OFF,
    /** true durante el silencio de «Escucha y repite»: es tu turno de leer la frase. */
    val isRepeatGap: Boolean = false,
    /** Cuántas veces se ha leído un artículo hasta el final (sube en 1 al acabar): «Lectura continua». */
    val finishedCount: Int = 0
) {
    /** «Escuchar», el pódcast o los titulares: lo que se oye seguido, sin mirar la pantalla. */
    val isPodcast: Boolean
        get() = totalItems > 0 && (sourceKey == LearningAudioController.PODCAST_SOURCE || sourceKey == PortadaPodcast.AUDIO_ID)

    /**
     * Lo que necesita el lector de [readerArticleId] (1.37.0). Si suena otra cosa, sin la frase ni la
     * palabra del momento: cambian varias veces por segundo y repintaban artículos que no suenan.
     */
    fun forReader(readerArticleId: String): PlaybackUiState =
        if (articleId == readerArticleId) this
        else copy(
            // 2.1.0: para este artículo no suena nada, aunque otro siga sonando en la barra.
            isPlaying = false,
            currentIndex = 0,
            currentSentenceId = null,
            activeL2Text = "",
            activeL1Subtitle = null,
            spokenWordStart = -1,
            spokenWordEnd = -1,
            isRepeatGap = false,
            isSpeakingL2 = true
        )
}

/**
 * Controlador de síntesis de voz 100 % offline con Android System TTS (sin tokens IA ni TTS en nube)
 * y soporte para el modo bimodal M1–M5 (§13, §13b).
 * Nunca realiza llamadas a la IA desde el reproductor.
 */
class LearningAudioController(context: Context) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var playlist: List<BilingualPlaylistItem> = emptyList()
    private var l2Lang: String = "de"
    private var l1Lang: String = "es"
    private var alternatingStep: Int = 0 // 0 = L2, 1 = L1 en M5
    /** Id del último trozo de la frase que suena: cuando acaba, se pasa a lo siguiente. */
    @Volatile
    private var currentUtteranceId: String? = null
    /** Prefijo de los trozos de la frase que suena (`sent_…#p<n>`) y los trozos, para el resaltado. */
    @Volatile
    private var currentPartsBase: String? = null
    @Volatile
    private var currentParts: List<SpeechPart> = emptyList()
    /** Cuándo empezó a sonar la frase actual, para medir cuánto dura (pausa de «Escucha y repite»). */
    @Volatile
    private var utteranceStartedAt: Long = 0L
    /** Lo que tardó la última frase en sonar, o null si no se sabe. */
    @Volatile
    private var lastSpokenMillis: Long? = null
    /** «Repite por bloques»: qué bloque de la frase suena (== número de bloques: la frase entera). */
    @Volatile
    private var chunkStep: Int = 0
    /** Dónde empieza, dentro de la frase que se ve, el texto que suena (un bloque o la frase entera). */
    @Volatile
    private var spokenOffset: Int = 0
    private val voiceByLang = mutableMapOf<String, android.speech.tts.Voice?>()
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> pause()
                // Una llamada o un aviso: se para un momento y el pódcast sigue solo al acabar.
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (_state.value.isPlaying) {
                    val resumeLater = _state.value.isPodcast
                    if (resumeLater) pause(keepFocus = true) else pause()
                    isInterrupted = resumeLater
                }
                AudioManager.AUDIOFOCUS_GAIN -> if (isInterrupted) play()
            }
        }
        .build()

    /** Otra app tiene el sonido un momento: al devolverlo, se sigue. */
    @Volatile
    private var isInterrupted = false

    /** La voz natural se genera también con la pantalla apagada: sin esto, el móvil se dormía entre frases. */
    private val wakeLock = appContext.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dvoile:escuchar")
        .apply { setReferenceCounted(false) }

    /** Auriculares desconectados: se pausa, para que no suene por el altavoz. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }
    private val isWatchingUnplug = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun holdDevice() {
        runCatching { wakeLock.acquire(MAX_LISTENING_MS) }
        if (isWatchingUnplug.compareAndSet(false, true)) {
            runCatching { appContext.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }
        }
    }

    private fun releaseDevice() {
        runCatching { if (wakeLock.isHeld) wakeLock.release() }
        if (isWatchingUnplug.compareAndSet(true, false)) runCatching { appContext.unregisterReceiver(unplugged) }
    }

    internal fun forgetChosenVoices() {
        synchronized(voiceByLang) { voiceByLang.clear() }
    }

    /** País de la última voz puesta con [applyLanguage]. */
    @Volatile
    private var lastVoiceCountry: String? = null

    /** Voz natural de la app (Supertonic); si no está bajada o activada, se usa la del sistema. */
    private val naturalVoice = NaturalVoice.get(appContext)

    /** Avisos de la voz natural, con los mismos ids de trozo que el motor del sistema. */
    private val naturalListener = object : NaturalVoice.Listener {
        override fun onStart(utteranceId: String) = handleStart(utteranceId)
        override fun onRange(utteranceId: String, start: Int, end: Int) = handleRange(utteranceId, start, end)
        override fun onDone(utteranceId: String) = handleDone(utteranceId)
        override fun onError(utteranceId: String) {
            // La voz natural falló (y ya no se usará): esta frase se repite con la del sistema.
            val base = currentPartsBase ?: return
            if (utteranceId.startsWith("$base#") && _state.value.isPlaying) speakCurrent()
        }
    }

    /** Palabra o frase pedida antes de que la voz estuviera lista. */
    @Volatile
    private var pendingSingle: Pair<String, String>? = null

    init {
        activeInstance = WeakReference(this)
        // El motor que tenga puesto el móvil. En 1.10.0 se cambiaba solo a Google TTS y, si ahí no
        // estaba bajada la voz alemana, leía el alemán con la voz española: ya no se cambia de motor.
        // La voz natural va aparte, dentro de la app (NaturalVoice).
        tts = createEngine(null)
        naturalVoice.warmUp()
    }

    /**
     * Arranca la voz con [enginePackage] (null = el motor por defecto del móvil). Si el motor elegido
     * no arranca, se vuelve al de por defecto.
     */
    private fun createEngine(enginePackage: String?): TextToSpeech {
        lateinit var created: TextToSpeech
        val listener = TextToSpeech.OnInitListener { status ->
            if (status != TextToSpeech.SUCCESS && enginePackage != null) {
                // Se cambia después, no aquí dentro: el aviso puede llegar antes de que el constructor acabe.
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching { created.shutdown() }
                    synchronized(voiceByLang) { voiceByLang.clear() }
                    tts = createEngine(null)
                }
                return@OnInitListener
            }
            onEngineReady(status == TextToSpeech.SUCCESS)
        }
        created = if (enginePackage != null) TextToSpeech(appContext, listener, enginePackage) else TextToSpeech(appContext, listener)
        return created
    }

    private fun onEngineReady(ready: Boolean) {
        _state.update { it.copy(isTtsReady = ready) }
        if (ready) {
            runCatching { tts?.setAudioAttributes(audioAttributes) }
            pendingSingle?.let { (word, lang) ->
                pendingSingle = null
                speakSingleWord(word, lang)
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId != null) handleStart(utteranceId)
                }

                // Lectura sincronizada: el motor avisa de cada palabra que va a pronunciar.
                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    if (utteranceId != null) handleRange(utteranceId, start, end)
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null) handleDone(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == null) return
                    val base = currentPartsBase
                    // Si falla un trozo, se salta la frase entera (el resto ya no cuadra).
                    if (utteranceId == currentUtteranceId || (base != null && utteranceId.startsWith("$base#"))) {
                        advanceAfterUtterance()
                    }
                }
            })
        }
    }

    private fun handleStart(utteranceId: String) {
        val base = currentPartsBase ?: return
        if (utteranceId == "$base#p0") {
            utteranceStartedAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    /** Palabra que suena, en posiciones del trozo preparado; se pasan a posiciones de la frase que se ve. */
    private fun handleRange(utteranceId: String, start: Int, end: Int) {
        val part = partFor(utteranceId) ?: return
        val local = part.sourceRange(start, end) ?: return
        val range = (local.first + spokenOffset)..(local.last + spokenOffset)
        _state.update { st ->
            if (!st.isSpeakingL2 || range.last + 1 > st.activeL2Text.length) st
            else st.copy(spokenWordStart = range.first, spokenWordEnd = range.last + 1)
        }
    }

    private fun handleDone(utteranceId: String) {
        if (utteranceId == leadInId) {
            leadInId = null
            if (_state.value.isPlaying) speakCurrent()
            return
        }
        // Solo avanza la frase actual (no una palabra suelta ni una frase ya interrumpida).
        if (utteranceId == currentUtteranceId) {
            if (utteranceId.startsWith("sent_") && utteranceStartedAt > 0L) {
                lastSpokenMillis = android.os.SystemClock.elapsedRealtime() - utteranceStartedAt
            }
            advanceAfterUtterance()
        }
    }

    /** Trozo de la frase actual al que pertenece [utteranceId], o null si es de otra cosa. */
    private fun partFor(utteranceId: String?): SpeechPart? {
        val base = currentPartsBase ?: return null
        if (utteranceId == null || !utteranceId.startsWith("$base#p")) return null
        val index = utteranceId.removePrefix("$base#p").toIntOrNull() ?: return null
        return currentParts.getOrNull(index)
    }

    fun loadPlaylist(
        items: List<BilingualPlaylistItem>,
        l2Lang: String,
        l1Lang: String,
        bimodalMode: BimodalMode,
        variantHash: String,
        startIndex: Int = 0,
        articleId: String = "",
        sourceKey: String = ""
    ) {
        this.playlist = items
        this.l2Lang = l2Lang
        this.l1Lang = l1Lang
        val safeIdx = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val effectiveMode = resolveEffectiveMode(bimodalMode, items)
        val item = items.getOrNull(safeIdx)
        _state.update {
            it.copy(
                isPlaying = false,
                currentIndex = safeIdx,
                currentSentenceId = item?.sentenceId,
                activeL2Text = item?.l2Text.orEmpty(),
                activeL1Subtitle = subtitleForMode(effectiveMode, item),
                bimodalMode = effectiveMode,
                totalItems = items.size,
                variantHash = variantHash,
                articleId = articleId,
                sourceKey = sourceKey,
                speakingLang = l2Lang,
                missingVoiceLang = null,
                spokenWordStart = -1,
                spokenWordEnd = -1
            )
        }
    }

    fun setBimodalMode(mode: BimodalMode) {
        val currentIdx = _state.value.currentIndex
        val item = playlist.getOrNull(currentIdx)
        val effectiveMode = resolveEffectiveMode(mode, playlist)
        alternatingStep = 0
        _state.update {
            it.copy(
                bimodalMode = effectiveMode,
                activeL1Subtitle = subtitleForMode(effectiveMode, item)
            )
        }
        if (_state.value.isPlaying) {
            speakCurrent()
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 1.6f)
        _state.update { it.copy(speechRate = clamped) }
        tts?.setSpeechRate(clamped * NATURAL_RATE_FACTOR)
    }

    /** Cambia el modo karaoke. El bucle empieza a 0,8×, que es más fácil de imitar. */
    fun setKaraokeMode(mode: KaraokeMode) {
        if (_state.value.karaokeMode == mode) return
        chunkStep = 0
        _state.update { it.copy(karaokeMode = mode, isRepeatGap = false) }
        if (mode == KaraokeMode.LOOP && _state.value.speechRate > 1.0f) setSpeechRate(0.8f)
        if (_state.value.isPlaying) {
            alternatingStep = 0
            speakCurrent()
        }
    }

    /**
     * Pone a sonar la frase tocada (en el bucle, se repite). Devuelve false si no está en lo que hay
     * cargado, para que la pantalla cargue el artículo antes.
     */
    fun playSentence(sentenceText: String): Boolean {
        val index = KaraokeTiming.indexOfSentence(playlist.map { it.l2Text }, sentenceText) ?: return false
        alternatingStep = 0
        if (_state.value.isPlaying) {
            jumpTo(index)
        } else {
            val item = playlist[index]
            val mode = _state.value.bimodalMode
            _state.update {
                it.copy(
                    currentIndex = index,
                    currentSentenceId = item.sentenceId,
                    activeL2Text = item.l2Text,
                    activeL1Subtitle = subtitleForMode(mode, item)
                )
            }
            play()
        }
        return true
    }

    /**
     * Dice una palabra o una frase suelta. [rateOverride] (p. ej. «Más despacio» en el dictado) cambia
     * la velocidad solo para esta vez, sin tocar la del reproductor. Si el móvil no tiene voz para
     * [langCode], lo deja en [PlaybackUiState.missingVoiceLang] para avisar.
     */
    fun speakSingleWord(word: String, langCode: String, rateOverride: Float? = null) {
        if (word.isBlank()) return
        if (naturalVoice.canSpeak(langCode)) {
            if (_state.value.isPlaying) pause()
            currentPartsBase = null
            _state.update { it.copy(missingVoiceLang = null) }
            naturalVoice.speakOnce(
                SpeechText.normalizeForSpeech(word, langCode),
                langCode,
                (rateOverride ?: _state.value.speechRate).coerceIn(0.5f, 2.0f) * NATURAL_RATE_FACTOR
            )
            return
        }
        if (!_state.value.isTtsReady) {
            // La voz aún arranca: se dice en cuanto esté lista (p. ej. la primera frase del dictado)
            pendingSingle = word to langCode
            return
        }
        if (_state.value.isPlaying) pause()
        val engine = tts ?: return
        val hasVoice = applyLanguage(engine, langCode)
        _state.update { it.copy(missingVoiceLang = if (hasVoice) null else langCode) }
        engine.setSpeechRate((rateOverride ?: _state.value.speechRate).coerceIn(0.5f, 2.0f) * NATURAL_RATE_FACTOR)
        currentPartsBase = null
        engine.speak(
            SpeechText.normalizeForSpeech(word, langCode),
            TextToSpeech.QUEUE_FLUSH,
            null,
            "word_${System.currentTimeMillis()}"
        )
    }

    /** Silencio que se está oyendo antes de la primera frase (ver [play]). */
    @Volatile
    private var leadInId: String? = null

    /** [leadInMs]: silencio antes de empezar, para separar una noticia de la anterior. */
    fun play(leadInMs: Long = 0L) {
        if (playlist.isEmpty() || !(_state.value.isTtsReady || naturalVoice.canSpeak(l2Lang))) return
        alternatingStep = 0
        chunkStep = 0
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
        isInterrupted = false
        holdDevice()
        startBackgroundService()
        _state.update { it.copy(isPlaying = true) }
        if (leadInMs > 0L && startLeadIn(leadInMs)) return
        speakCurrent()
    }

    private fun startLeadIn(millis: Long): Boolean {
        val engine = tts?.takeIf { _state.value.isTtsReady } ?: return false
        val id = "lead_${System.nanoTime()}"
        leadInId = id
        if (engine.playSilentUtterance(millis, TextToSpeech.QUEUE_FLUSH, id) == TextToSpeech.SUCCESS) return true
        leadInId = null
        return false
    }

    /** Para la lectura y descarga el artículo: el minirreproductor desaparece. */
    fun stop() {
        pause()
        onPlaybackStopped()
        playlist = emptyList()
        _state.update {
            it.copy(
                currentIndex = 0,
                currentSentenceId = null,
                activeL2Text = "",
                activeL1Subtitle = null,
                totalItems = 0,
                articleId = "",
                sourceKey = "",
                missingVoiceLang = null
            )
        }
    }

    fun pause() = pause(keepFocus = false)

    private fun pause(keepFocus: Boolean) {
        isInterrupted = false
        leadInId = null
        currentUtteranceId = null
        currentPartsBase = null
        tts?.stop()
        naturalVoice.stop()
        _state.update { it.copy(isPlaying = false, isRepeatGap = false, spokenWordStart = -1, spokenWordEnd = -1) }
        when {
            // El pódcast en pausa se queda en la pantalla de bloqueo, para seguir desde ahí.
            !_state.value.isPodcast -> onPlaybackStopped()
            keepFocus -> releaseDevice()
            else -> {
                releaseDevice()
                runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
            }
        }
    }

    fun nextSentence() {
        val next = _state.value.currentIndex + 1
        if (next >= playlist.size) {
            pause()
            return
        }
        alternatingStep = 0
        jumpTo(next)
    }

    /** 1.18.0: salta a la frase [index] (p. ej. la historia siguiente del resumen de Portada). */
    fun seekTo(index: Int) {
        if (index !in playlist.indices) return
        alternatingStep = 0
        jumpTo(index)
    }

    fun previousSentence() {
        val prev = (_state.value.currentIndex - 1).coerceAtLeast(0)
        alternatingStep = 0
        jumpTo(prev)
    }

    private fun jumpTo(index: Int) {
        val item = playlist.getOrNull(index) ?: return
        chunkStep = 0
        val mode = _state.value.bimodalMode
        _state.update {
            it.copy(
                currentIndex = index,
                currentSentenceId = item.sentenceId,
                activeL2Text = item.l2Text,
                activeL1Subtitle = subtitleForMode(mode, item),
                spokenWordStart = -1,
                spokenWordEnd = -1,
                isRepeatGap = false
            )
        }
        if (_state.value.isPlaying) {
            speakCurrent()
        }
    }

    private fun speakCurrent() {
        leadInId = null
        val st = _state.value
        val item = playlist.getOrNull(st.currentIndex) ?: return
        val (fullText, lang) = utteranceFor(st.bimodalMode, item, alternatingStep, l1Lang, l2Lang)
        val speakingL2 = fullText == item.l2Text && lang == l2Lang
        // «Repite por bloques»: suena solo el bloque de ahora; tras el último, la frase entera
        val block = if (st.karaokeMode == KaraokeMode.CHUNKS && speakingL2) {
            chunksFor(item).getOrNull(chunkStep)
        } else {
            null
        }
        val textToSpeak = block?.let { fullText.substring(it) } ?: fullText
        spokenOffset = block?.first ?: 0
        val base = "sent_${st.currentIndex}_${alternatingStep}_${System.nanoTime()}"
        val parts = SpeechText.prepare(textToSpeak, lang)
        currentParts = parts
        currentPartsBase = base
        currentUtteranceId = "$base#p${(parts.size - 1).coerceAtLeast(0)}"
        if (parts.isNotEmpty() && naturalVoice.canSpeak(lang)) {
            tts?.stop()
            _state.update {
                it.copy(
                    isSpeakingL2 = speakingL2,
                    spokenWordStart = -1,
                    spokenWordEnd = -1,
                    speakingLang = lang,
                    missingVoiceLang = null,
                    voiceCountry = null,
                    isRepeatGap = false
                )
            }
            utteranceStartedAt = 0L
            lastSpokenMillis = null
            val silent = st.karaokeMode == KaraokeMode.SILENT_NARRATOR && speakingL2
            // La frase siguiente se genera mientras suena esta, para que no haya espera entre frases.
            val next = playlist.getOrNull(st.currentIndex + 1)
                ?.takeIf { st.bimodalMode == BimodalMode.OFF || st.bimodalMode == BimodalMode.M2_CAPTIONED || st.bimodalMode == BimodalMode.M1_SUBTITLED }
                ?.let { SpeechText.prepare(it.l2Text, lang) }
                .orEmpty()
            naturalVoice.speak(
                base = base,
                parts = parts,
                langCode = lang,
                rate = st.speechRate * NATURAL_RATE_FACTOR,
                volume = if (silent) 0f else 1f,
                listener = naturalListener,
                prefetchNext = if (st.karaokeMode == KaraokeMode.LOOP) parts else next
            )
            return
        }
        val engine = tts ?: return
        val hasVoice = applyLanguage(engine, lang)
        _state.update {
            it.copy(
                isSpeakingL2 = speakingL2,
                spokenWordStart = -1,
                spokenWordEnd = -1,
                speakingLang = lang,
                missingVoiceLang = if (hasVoice) null else lang,
                voiceCountry = if (hasVoice) lastVoiceCountry else null,
                isRepeatGap = false
            )
        }
        utteranceStartedAt = 0L
        lastSpokenMillis = null
        engine.setSpeechRate(st.speechRate * NATURAL_RATE_FACTOR)
        // Voz silenciada: el motor sigue avisando de cada palabra, así el resaltado lleva el ritmo real.
        val params = if (st.karaokeMode == KaraokeMode.SILENT_NARRATOR && speakingL2) {
            android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0f) }
        } else {
            null
        }
        if (parts.isEmpty()) {
            engine.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, params, currentUtteranceId)
            return
        }
        // La frase va en trozos, con un silencio donde la puntuación pide pausa (; : rayas, paréntesis).
        parts.forEachIndexed { i, part ->
            val queue = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(part.text, queue, params, "$base#p$i")
            if (part.pauseAfterMs > 0 && i < parts.lastIndex) {
                engine.playSilentUtterance(part.pauseAfterMs, TextToSpeech.QUEUE_ADD, "$base#g$i")
            }
        }
    }

    private fun advanceAfterUtterance() {
        val st = _state.value
        if (!st.isPlaying) return
        val item = playlist.getOrNull(st.currentIndex)
        if (st.bimodalMode == BimodalMode.M5_ALTERNATING && alternatingStep == 0 && !item?.l1Text.isNullOrBlank()) {
            alternatingStep = 1
            speakCurrent()
            return
        }
        alternatingStep = 0
        when (st.karaokeMode) {
            KaraokeMode.LOOP -> {
                // Bucle: la misma frase otra vez, hasta que toques otra o pares.
                speakCurrent()
                return
            }
            KaraokeMode.LISTEN_REPEAT -> if (!st.isRepeatGap && startRepeatGap(st, item)) return
            KaraokeMode.CHUNKS -> {
                // Bloque → tu turno → siguiente bloque… → frase entera → tu turno → siguiente frase
                val blocks = item?.let { chunksFor(it) }.orEmpty()
                val spoken = blocks.getOrNull(chunkStep)?.let { item?.l2Text?.substring(it) } ?: item?.l2Text.orEmpty()
                if (!st.isRepeatGap && startRepeatGap(st, item, spoken)) return
                if (blocks.size > 1 && chunkStep < blocks.size) {
                    chunkStep++
                    speakCurrent()
                    return
                }
                chunkStep = 0
            }
            // Lectura normal: un respiro corto entre frases para procesar la que acaba de sonar
            KaraokeMode.OFF -> if (!st.isRepeatGap && st.currentIndex + 1 < playlist.size && startSentencePause(st, item)) return
            else -> Unit
        }
        if (st.currentIndex + 1 < playlist.size) {
            jumpTo(st.currentIndex + 1)
        } else {
            // Fin del artículo: vuelve al principio, en pausa.
            currentUtteranceId = null
            val first = playlist.firstOrNull()
            _state.update {
                it.copy(
                    isPlaying = false,
                    currentIndex = 0,
                    currentSentenceId = first?.sentenceId,
                    activeL2Text = first?.l2Text.orEmpty(),
                    activeL1Subtitle = subtitleForMode(it.bimodalMode, first),
                    spokenWordStart = -1,
                    spokenWordEnd = -1,
                    finishedCount = it.finishedCount + 1
                )
            }
            // «Lectura continua»: si viene otro artículo, el servicio y el foco de audio siguen
            // (con la pantalla apagada Android no deja volver a arrancar el servicio).
            if (onArticleFinished?.invoke(st) != true) onPlaybackStopped()
        }
    }

    /**
     * Se llama al acabar de leer un artículo entero. Devuelve true si se va a cargar otro a
     * continuación («Lectura continua», 1.21.0).
     */
    @Volatile
    var onArticleFinished: ((PlaybackUiState) -> Boolean)? = null

    /**
     * «Escucha y repite»: silencio del largo de la frase (de 4 a 12 s) para leerla en voz alta.
     * Al acabar, [advanceAfterUtterance] pasa a la siguiente. Devuelve false si no se pudo.
     */
    private fun startRepeatGap(
        st: PlaybackUiState,
        item: BilingualPlaylistItem?,
        spokenText: String = item?.l2Text.orEmpty()
    ): Boolean {
        val engine = tts ?: return false
        val pause = KaraokeTiming.repeatPauseMillis(lastSpokenMillis, spokenText, st.speechRate)
        val gapId = "gap_${st.currentIndex}_${System.nanoTime()}"
        currentUtteranceId = gapId
        currentPartsBase = null
        _state.update { it.copy(isRepeatGap = true, spokenWordStart = -1, spokenWordEnd = -1) }
        return engine.playSilentUtterance(pause, TextToSpeech.QUEUE_FLUSH, gapId) == TextToSpeech.SUCCESS
    }

    /** Bloques de sentido de la frase (posiciones en su texto); 0 o 1 bloque = se dice entera. */
    private fun chunksFor(item: BilingualPlaylistItem): List<IntRange> =
        SenseChunker.chunks(item.l2Text, java.util.Locale.forLanguageTag(l2Lang)).takeIf { it.size > 1 }.orEmpty()

    /**
     * Silencio entre frases en la lectura normal: según cómo acaba la frase (punto, pregunta, puntos
     * suspensivos, título) y más largo al cerrar un párrafo. Al acabar, [advanceAfterUtterance] sigue.
     */
    private fun startSentencePause(st: PlaybackUiState, item: BilingualPlaylistItem?): Boolean {
        val engine = tts ?: return false
        val gapId = "gap_${st.currentIndex}_${System.nanoTime()}"
        val next = playlist.getOrNull(st.currentIndex + 1)
        val pause = if (item == null) {
            KaraokeTiming.SENTENCE_PAUSE_MS
        } else {
            SpeechText.pauseAfterSentence(item.l2Text, SpeechText.endsParagraph(item.sentenceId, next?.sentenceId))
        }
        currentUtteranceId = gapId
        currentPartsBase = null
        _state.update { it.copy(isRepeatGap = true, spokenWordStart = -1, spokenWordEnd = -1) }
        return engine.playSilentUtterance(
            pause,
            TextToSpeech.QUEUE_FLUSH,
            gapId
        ) == TextToSpeech.SUCCESS
    }

    /**
     * Pone la mejor voz instalada para [langCode] (por ejemplo, voz alemana para un artículo en alemán).
     * Devuelve false si el móvil no tiene voz para ese idioma y se queda la voz por defecto.
     */
    private fun applyLanguage(engine: TextToSpeech, langCode: String): Boolean {
        val voice = synchronized(voiceByLang) { voiceByLang[langCode] } ?: run {
            val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            val candidates = voices.map { v ->
                VoiceCandidate(
                    name = v.name,
                    language = v.locale.language,
                    country = v.locale.country,
                    quality = v.quality,
                    needsNetwork = v.isNetworkConnectionRequired,
                    notInstalled = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
                )
            }
            val best = SpeechVoices.chooseVoice(
                candidates,
                langCode,
                SpeechVoices.defaultCountryFor(langCode),
                preferCountryEvenIfOnline = preferRegionalVoice
            )
            voices.firstOrNull { it.name == best?.name }
        }?.also { found -> synchronized(voiceByLang) { voiceByLang[langCode] = found } }
        if (voice != null && runCatching { engine.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
            lastVoiceCountry = voice.locale.country.ifBlank { null }
            return true
        }
        lastVoiceCountry = null
        val result = runCatching { engine.setLanguage(Locale.forLanguageTag(langCode)) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        return result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
    }

    private fun startBackgroundService() {
        // Servicio en primer plano para que Android no corte la lectura con la pantalla apagada.
        LearningPlaybackService.start(appContext)
    }

    /** Se acabó de escuchar: suelta el sonido, el móvil y la notificación. */
    internal fun onPlaybackStopped() {
        releaseDevice()
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        LearningPlaybackService.finish()
    }

    fun release() {
        onPlaybackStopped()
        naturalVoice.stop()
        if (activeInstance?.get() === this) activeInstance = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        @Volatile
        private var activeInstance: WeakReference<LearningAudioController>? = null

        val SPEECH_RATES = listOf(0.7f, 0.8f, 1.0f, 1.25f, 1.5f)

        /**
         * Ajustes › «Voz de Austria aunque pida red» (1.22.0). Al cambiarlo se olvida la voz elegida,
         * para que la próxima frase ya suene con la nueva.
         */
        @Volatile
        var preferRegionalVoice: Boolean = false
            set(value) {
                if (field == value) return
                field = value
                activeInstance?.get()?.forgetChosenVoices()
            }

        /**
         * Las voces del sistema a 1× van algo deprisa para escuchar prensa (y más en otro idioma):
         * lo que la app llama «1×» es un 8 % más lento que el 1× del motor.
         */
        const val NATURAL_RATE_FACTOR = 0.92f

        /** Velocidad de «Más despacio» en el dictado: para separar las palabras de una frase de prensa. */
        const val SLOW_RATE = 0.7f

        /** Siguiente velocidad del ciclo; si la actual no está en la lista, vuelve a 1×. */
        fun nextSpeechRate(current: Float): Float {
            val idx = SPEECH_RATES.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
            return if (idx < 0) 1.0f else SPEECH_RATES[(idx + 1) % SPEECH_RATES.size]
        }

        /** Fuente de lo que suena con «Escuchar» y con el pódcast de noticias completas. */
        const val PODCAST_SOURCE = "podcast"

        /** Tope del bloqueo de suspensión, por si algo no lo suelta. */
        private const val MAX_LISTENING_MS = 6 * 60 * 60_000L

        /** Frases del artículo original tal como se ven en el lector, con ids `s_<párrafo>_<frase>`. */
        fun originalSentences(contentMarkdown: String, title: String, locale: Locale): List<AlignedSentence> {
            val paragraphs = VariantChunker.splitParagraphs(contentMarkdown, title, limit = Int.MAX_VALUE)
                .map { ReadAlong.displayForm(it).first }
            return VariantChunker.sourceSentences(paragraphs, locale)
                .map { AlignedSentence(id = it.id, text = it.text, sourceRefs = listOf(it.id)) }
        }

        /** Qué texto y en qué idioma se pronuncia para una frase según el modo bimodal. */
        internal fun utteranceFor(
            mode: BimodalMode,
            item: BilingualPlaylistItem,
            step: Int,
            l1Lang: String,
            l2Lang: String
        ): Pair<String, String> {
            return when (mode) {
                BimodalMode.M3_REVERSED -> (item.l1Text ?: item.l2Text) to (if (item.l1Text != null) l1Lang else l2Lang)
                BimodalMode.M5_ALTERNATING -> {
                    if (step == 0 || item.l1Text.isNullOrBlank()) {
                        item.l2Text to (item.lang ?: l2Lang)
                    } else {
                        item.l1Text to l1Lang
                    }
                }
                else -> item.l2Text to (item.lang ?: l2Lang)
            }
        }

        /**
         * Regla §13b: en segundo plano o sin líneas L1 pre-cacheadas, degrada a M2_CAPTIONED.
         */
        internal fun resolveEffectiveMode(requested: BimodalMode, items: List<BilingualPlaylistItem>): BimodalMode {
            if (requested == BimodalMode.OFF || requested == BimodalMode.M2_CAPTIONED) return requested
            val hasL1 = items.any { !it.l1Text.isNullOrBlank() }
            return if (hasL1) requested else BimodalMode.M2_CAPTIONED
        }

        internal fun subtitleForMode(mode: BimodalMode, item: BilingualPlaylistItem?): String? = when (mode) {
            BimodalMode.M1_SUBTITLED, BimodalMode.M4_BOTH, BimodalMode.M5_ALTERNATING -> item?.l1Text
            else -> null
        }

        fun buildPlaylist(
            l2Sentences: List<AlignedSentence>,
            l1BySentenceId: Map<String, String>
        ): List<BilingualPlaylistItem> = l2Sentences.map { s ->
            BilingualPlaylistItem(
                sentenceId = s.id,
                l2Text = s.text,
                l1Text = l1BySentenceId[s.id]
            )
        }

        fun buildL1SentenceMap(
            l1Variant: dev.cpsaul.noticias.learning.model.ArticleVariantContent?,
            l2Sentences: List<AlignedSentence>
        ): Map<String, String> {
            val l1Sentences = l1Variant?.sentences.orEmpty()
            if (l1Sentences.isEmpty()) return emptyMap()
            val byId = l1Sentences.associateBy { it.id }
            val bySourceRef = mutableMapOf<String, String>()
            l1Sentences.forEach { s ->
                s.sourceRefs.forEach { ref -> bySourceRef.putIfAbsent(ref, s.text) }
            }
            return buildMap {
                l2Sentences.forEachIndexed { idx, l2 ->
                    val matched = byId[l2.id]?.text
                        ?: l2.sourceRefs.firstNotNullOfOrNull { bySourceRef[it] }
                        ?: l1Sentences.getOrNull(idx)?.text
                    if (!matched.isNullOrBlank()) {
                        put(l2.id, matched)
                    }
                }
            }
        }
    }
}
