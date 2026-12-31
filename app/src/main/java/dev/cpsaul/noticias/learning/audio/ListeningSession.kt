package dev.cpsaul.noticias.learning.audio

import android.content.Context
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.ArticleBodies
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.domain.engine.PodcastLine
import dev.cpsaul.noticias.domain.engine.PodcastPlace
import dev.cpsaul.noticias.domain.engine.PortadaPodcast
import dev.cpsaul.noticias.learning.engine.KaraokeMode
import dev.cpsaul.noticias.learning.engine.ListenQueue
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.model.BimodalMode
import dev.cpsaul.noticias.ui.screens.OPINION_SECTION
import dev.cpsaul.noticias.ui.screens.stripRepeatedTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** El audio pasó solo de un artículo a otro. */
data class ListenAdvance(val from: String, val to: String)

/** Título y medio de lo que suena, para la pantalla de bloqueo. */
data class NowListening(val title: String, val detail: String)

/** Cuándo se para solo. */
sealed interface SleepTimer {
    data class Minutes(val count: Int) : SleepTimer
    data object EndOfNews : SleepTimer
}

data class ListeningState(
    /** Artículos en cola, en orden. El que suena no está en ella. */
    val queue: List<String> = emptyList(),
    val advance: ListenAdvance? = null,
    /** De dónde son los titulares cargados; null si no son titulares. */
    val headlines: PodcastPlace? = null,
    val sleepTimer: SleepTimer? = null,
    /** El artículo que suena con «Escuchar» o con el pódcast. */
    val now: NowListening? = null
)

/**
 * Lo que se escucha y lo que viene después (2.11.0). Vive con la app y no con la pantalla: así el pódcast
 * pasa de una noticia a otra con la pantalla apagada y también con la app cerrada.
 */
class ListeningSession private constructor(private val app: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dao = NewsDatabase.getInstance(app).newsDao()
    private val preferences = AppPreferences.get(app)
    val controller = LearningAudioController(app)

    private val _state = MutableStateFlow(ListeningState())
    val state: StateFlow<ListeningState> = _state.asStateFlow()

    /**
     * La lista desde la que empezaste a escuchar y por dónde va. Se fija al pulsar «Escuchar»: abrir
     * después otro artículo desde otra lista no cambia lo que sonará a continuación (2.1.0).
     */
    private var list: List<String> = emptyList()
    private var anchor: String? = null

    /** Lo que ya sonó desde la cola, para no repetirlo al volver a la lista. */
    private val playedFromQueue = mutableSetOf<String>()

    /** Lo que ya sonó, para «Noticia anterior». */
    private val history = ArrayDeque<String>()
    private var headlineLines: List<PodcastLine> = emptyList()
    private var loading: Job? = null
    private var sleeping: Job? = null

    init {
        controller.onArticleFinished = ::onFinished
    }

    // ---------- Qué suena ----------

    /** Olvida la lista y lo oído: empieza otra escucha. La cola se queda. */
    @Synchronized
    fun startList(ids: List<String>, from: String?) {
        loading?.cancel()
        list = ids
        anchor = from
        playedFromQueue.clear()
        history.clear()
        headlineLines = emptyList()
        _state.update { it.copy(headlines = null) }
    }

    /** Lee un artículo entero en su idioma. Con [announce] dice antes el medio y el titular. */
    fun play(article: ArticleEntity, announce: Boolean = false, leadInMs: Long = 0L) {
        loading?.cancel()
        val current = controller.state.value
        if (current.articleId == article.id && current.sourceKey == PODCAST && current.totalItems > 0) {
            if (!current.isPlaying) controller.play()
            return
        }
        loading = scope.launch { load(article, announce, leadInMs) }
    }

    /** Noticias completas, una detrás de otra. Lo que tenías en la cola va después. */
    fun playPodcast(articles: List<ArticleEntity>) {
        val first = articles.firstOrNull() ?: return
        startList(emptyList(), null)
        val ids = articles.map { it.id }
        _state.update { it.copy(queue = ids.drop(1) + (it.queue - ids.toSet())) }
        controller.stop()
        play(first, announce = true)
    }

    /** Resumen corto: titular y comienzo de cada noticia (ver [PortadaPodcast]). */
    fun playHeadlines(lines: List<PodcastLine>, place: PodcastPlace, appLang: String) {
        startList(emptyList(), null)
        headlineLines = lines
        _state.update { it.copy(headlines = place, now = null) }
        controller.setKaraokeMode(KaraokeMode.OFF)
        controller.loadPlaylist(
            items = lines.map { BilingualPlaylistItem(sentenceId = it.id, l2Text = it.text, lang = it.lang) },
            l2Lang = appLang,
            l1Lang = appLang,
            bimodalMode = BimodalMode.OFF,
            variantHash = PortadaPodcast.AUDIO_ID,
            articleId = PortadaPodcast.AUDIO_ID,
            sourceKey = PortadaPodcast.AUDIO_ID
        )
        controller.play()
    }

    private suspend fun load(listed: ArticleEntity, announce: Boolean, leadInMs: Long) {
        // Las listas traen el cuerpo recortado (1.26.0).
        val article = if (ArticleBodies.isPartial(listed)) {
            withContext(Dispatchers.IO) { runCatching { dao.getArticleBody(listed.id) }.getOrNull() }
                ?.let { listed.copy(contentMarkdown = it) } ?: listed
        } else {
            listed
        }
        val source = withContext(Dispatchers.IO) { runCatching { dao.getAllFeeds().firstOrNull { it.id == article.feedId }?.title }.getOrNull() }.orEmpty()
        val appLang = Locale.getDefault().language.ifBlank { "es" }
        val learning = preferences.state.value.learning
        val (lang, items) = withContext(Dispatchers.Default) {
            // Idioma del artículo (voz alemana para un artículo en alemán); si no se detecta, el que se aprende o el del móvil.
            val lang = SpeechVoices.resolveSpeechLanguage(
                text = article.contentMarkdown,
                explicit = null,
                fallback = if (learning.enabled) learning.targetLanguage else appLang
            )
            // Mismos párrafos e ids que muestra el lector, para resaltar lo que suena.
            val sentences = LearningAudioController.originalSentences(
                contentMarkdown = stripRepeatedTitle(article.contentMarkdown, article.title),
                title = article.title,
                locale = UnicodeTextTokenizer.localeForLanguage(lang)
            )
            lang to announcement(article, source, appLang, lang, announce) +
                LearningAudioController.buildPlaylist(sentences, emptyMap())
        }
        _state.update { it.copy(headlines = null, now = NowListening(article.title, source)) }
        controller.setKaraokeMode(KaraokeMode.OFF)
        controller.loadPlaylist(
            items = items,
            l2Lang = lang,
            l1Lang = learning.explanationLanguage,
            bimodalMode = BimodalMode.OFF,
            variantHash = "$PODCAST:${article.id}",
            articleId = article.id,
            sourceKey = PODCAST
        )
        controller.play(leadInMs)
    }

    private fun announcement(article: ArticleEntity, source: String, appLang: String, lang: String, announce: Boolean) = buildList {
        if (!announce) return@buildList
        if (source.isNotBlank()) add(BilingualPlaylistItem("anuncio-medio", app.getString(R.string.podcast_from, source), lang = appLang))
        add(BilingualPlaylistItem("anuncio-titular", article.title.trim().trimEnd('.') + ".", lang = lang))
    }

    // ---------- Pasar de una a otra ----------

    /**
     * Al acabar un artículo suena el siguiente de la cola (2.1.0). Sin cola, con «Lectura continua»
     * (1.21.0), el siguiente de la lista; esto último solo con «Escuchar»: con karaoke o traducción se para.
     */
    private fun onFinished(finished: PlaybackUiState): Boolean {
        // Oída entera cuenta como leída: el próximo pódcast trae otras.
        if (finished.sourceKey == PODCAST) {
            scope.launch(Dispatchers.IO) { runCatching { dao.setArticleRead(finished.articleId, true) } }
        }
        if (_state.value.sleepTimer == SleepTimer.EndOfNews) {
            _state.update { it.copy(sleepTimer = null) }
            return false
        }
        return advance(finished)
    }

    /** Pone la siguiente noticia de la cola o de la lista. Falso si no hay nada más. */
    @Synchronized
    private fun advance(from: PlaybackUiState): Boolean {
        val step = nextStep(from) ?: return false
        scope.launch {
            loading?.cancel()
            loading = launch {
                var next: ListenQueue.Step? = step
                while (next != null) {
                    val article = article(next.articleId)
                    if (article != null) {
                        _state.update { it.copy(advance = ListenAdvance(from.articleId, article.id)) }
                        load(article, announce = true, leadInMs = BETWEEN_NEWS_MS)
                        return@launch
                    }
                    // Se borró mientras esperaba en la cola.
                    next = nextStep(from)
                }
                controller.pause()
                controller.onPlaybackStopped()
            }
        }
        return true
    }

    @Synchronized
    private fun nextStep(from: PlaybackUiState): ListenQueue.Step? {
        val step = ListenQueue.next(
            queue = _state.value.queue,
            list = list,
            anchor = anchor,
            continuous = preferences.state.value.continuousListening && from.sourceKey == PODCAST,
            alreadyPlayed = playedFromQueue
        ) ?: return null
        if (step.fromQueue) playedFromQueue.add(step.articleId) else anchor = step.articleId
        if (from.sourceKey == PODCAST && history.lastOrNull() != from.articleId) history.addLast(from.articleId)
        _state.update { it.copy(queue = step.queue) }
        return step
    }

    private suspend fun article(id: String): ArticleEntity? =
        withContext(Dispatchers.IO) { runCatching { dao.getArticleById(id) }.getOrNull() }

    /** Noticia siguiente. En la última de los titulares, sigue la cola o se para. */
    fun next() {
        val current = controller.state.value
        if (current.sourceKey == PortadaPodcast.AUDIO_ID) {
            PortadaPodcast.nextStoryStart(headlineLines, current.currentIndex)
                ?.takeIf { headlineLines[it].storyIndex >= 0 }
                ?.let { return controller.seekTo(it) }
            if (!advance(current)) controller.stop()
            return
        }
        advance(current)
    }

    /** Vuelve al principio de la noticia o, si acaba de empezar, a la anterior. */
    @Synchronized
    fun previous() {
        val current = controller.state.value
        if (current.sourceKey == PortadaPodcast.AUDIO_ID) {
            controller.seekTo(PortadaPodcast.previousStoryStart(headlineLines, current.currentIndex))
            return
        }
        if (current.currentIndex > ANNOUNCEMENT_LINES || history.isEmpty()) {
            controller.seekTo(0)
            return
        }
        val id = history.removeLast()
        _state.update { it.copy(queue = listOf(current.articleId) + (it.queue - current.articleId)) }
        loading?.cancel()
        loading = scope.launch { article(id)?.let { load(it, announce = true, leadInMs = 0L) } }
    }

    // ---------- Cola ----------

    fun toggleQueued(id: String) = _state.update { it.copy(queue = ListenQueue.toggle(it.queue, id)) }

    fun moveUp(id: String) = _state.update { it.copy(queue = ListenQueue.moveUp(it.queue, id)) }

    fun clearQueue() = _state.update { it.copy(queue = emptyList()) }

    fun removeFromQueue(id: String) = _state.update { it.copy(queue = it.queue - id) }

    /** Pone ya un artículo de la cola; los demás siguen esperando. */
    @Synchronized
    fun playFromQueue(id: String) {
        val current = controller.state.value
        if (current.sourceKey == PODCAST) history.addLast(current.articleId)
        playedFromQueue.add(id)
        headlineLines = emptyList()
        removeFromQueue(id)
        loading?.cancel()
        loading = scope.launch { article(id)?.let { load(it, announce = true, leadInMs = 0L) } }
    }

    fun consumeAdvance() = _state.update { it.copy(advance = null) }

    // ---------- Parar ----------

    /** Se cancela una noticia que se estaba preparando: va a sonar otra cosa. */
    fun cancelLoading() {
        loading?.cancel()
        headlineLines = emptyList()
        _state.update { it.copy(headlines = null, now = null) }
    }

    fun stop() {
        startList(emptyList(), null)
        sleepAfter(null)
        _state.update { it.copy(now = null) }
        controller.stop()
    }

    /** Para lo que suena y vacía la cola. */
    fun close() {
        clearQueue()
        stop()
    }

    fun sleepAfter(timer: SleepTimer?) {
        sleeping?.cancel()
        _state.update { it.copy(sleepTimer = timer) }
        if (timer !is SleepTimer.Minutes) return
        sleeping = scope.launch {
            delay(timer.count * 60_000L)
            _state.update { it.copy(sleepTimer = null) }
            loading?.cancel()
            controller.pause()
        }
    }

    /** Título y medio para los controles de fuera de la app; null si suena algo de «Aprender». */
    fun nowListening(playback: PlaybackUiState): NowListening? {
        val place = _state.value.headlines?.takeIf { playback.sourceKey == PortadaPodcast.AUDIO_ID } ?: return _state.value.now?.takeIf { playback.isPodcast }
        val story = headlineLines.getOrNull(playback.currentIndex)?.storyIndex ?: -1
        val title = headlineLines.firstOrNull { it.storyIndex == story && it.id.endsWith("-t") }?.text?.trimEnd('.')
        val name = headlinesTitle(app, place)
        return NowListening(title ?: name, if (title == null) app.getString(R.string.app_name) else name)
    }

    /** La pantalla se cerró: si no suena nada, se suelta la voz. */
    fun onUiClosed() {
        if (controller.state.value.isPlaying || loading?.isActive == true) return
        stop()
        controller.release()
        synchronized(Companion) { if (instance === this) instance = null }
    }

    companion object {
        private const val PODCAST = LearningAudioController.PODCAST_SOURCE

        /** Pausa entre una noticia y la siguiente. */
        private const val BETWEEN_NEWS_MS = 1_200L

        /** Medio y titular. */
        private const val ANNOUNCEMENT_LINES = 2

        @Volatile
        private var instance: ListeningSession? = null

        fun get(context: Context): ListeningSession {
            val app = context.applicationContext
            // Otro contexto de aplicación (los tests crean uno nuevo cada vez): instancia nueva.
            return synchronized(this) {
                instance?.takeIf { it.app === app } ?: ListeningSession(app).also { instance = it }
            }
        }

        /** «Titulares de Portada», «Titulares de Política» o «Titulares». */
        fun headlinesTitle(context: Context, place: PodcastPlace): String = when {
            place.isPortada -> context.getString(R.string.podcast_headlines_of, context.getString(R.string.nav_briefing))
            place.category == OPINION_SECTION ->
                context.getString(R.string.podcast_headlines_of, context.getString(R.string.feed_opinion_section))
            place.category != null -> context.getString(R.string.podcast_headlines_of, place.category)
            else -> context.getString(R.string.podcast_headlines)
        }
    }
}
