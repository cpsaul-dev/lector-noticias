package dev.cpsaul.noticias.ui.viewmodel

import dev.cpsaul.noticias.learning.engine.FormsQuiz.Kind as FormsKind
import dev.cpsaul.noticias.learning.engine.FormsQuiz.RuleKind as FormsRuleKind
import dev.cpsaul.noticias.learning.engine.StudyWordPicks
import dev.cpsaul.noticias.domain.engine.FeedCategories
import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.cpsaul.noticias.R
import dev.cpsaul.conectoria.NucleoAvailability
import dev.cpsaul.noticias.ai.AIException
import dev.cpsaul.noticias.ai.AIResult
import dev.cpsaul.noticias.ai.ActionKind
import dev.cpsaul.noticias.ai.AndroidKeystoreChatGptSessionStore
import dev.cpsaul.noticias.ai.ChatGptAuthResult
import dev.cpsaul.noticias.ai.ChatGptOAuthManager
import dev.cpsaul.noticias.ai.ChatGptOAuthSession
import dev.cpsaul.noticias.ai.ChatGptResponsesConnector
import dev.cpsaul.noticias.ai.CompositeAiConnector
import dev.cpsaul.noticias.ai.DefaultAiHubConnector
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.data.factcheck.FactCheckRepository
import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.AppSettingsState
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FactCheckConfig
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import dev.cpsaul.noticias.data.remote.recipeLabelsFrom
import dev.cpsaul.noticias.data.repository.NewsRepository
import dev.cpsaul.noticias.diagnostics.ErrorLog
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.BriefingStory
import dev.cpsaul.noticias.domain.engine.BriefingStoryBuilder
import dev.cpsaul.noticias.domain.engine.RecipeFeeds
import dev.cpsaul.noticias.domain.engine.StoryCluster
import dev.cpsaul.noticias.domain.engine.TimelineReconstructor
import dev.cpsaul.noticias.domain.engine.VisualStoryClusterer
import dev.cpsaul.noticias.learning.ai.AiHubLinguisticConnector
import dev.cpsaul.noticias.learning.ai.ChatGptLinguisticConnector
import dev.cpsaul.noticias.learning.ai.CompositeLinguisticConnector
import dev.cpsaul.noticias.learning.ai.LinguisticService
import dev.cpsaul.noticias.learning.audio.LearningAudioController
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.learning.data.DueReviewItem
import dev.cpsaul.noticias.learning.data.LearningDatabase
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.LearningRepository
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.model.ArticleVariantContent
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.BimodalMode
import dev.cpsaul.noticias.learning.model.CefrLevel
import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.model.LexicalLookupResult
import dev.cpsaul.noticias.learning.model.SentenceAnalysisResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ArticleAiState(
    val isLoading: Boolean = false,
    val summaryText: String? = null,
    val summaryOrigin: ExecutionTarget? = null,
    val quickActionText: String? = null,
    val quickActionOrigin: ExecutionTarget? = null,
    /** Contraste de puntos de vista con artículos reales de otros medios (citas comprobadas). */
    val contrast: dev.cpsaul.noticias.ai.SourceContrast? = null,
    /** «Puntos discutibles»: frases comprobadas que el lector pone como nota bajo su párrafo. */
    val debatablePoints: dev.cpsaul.noticias.ai.DebatablePoints? = null,
    val statusMessage: String? = null,
    /** Traducción del cuerpo, por bloques, que sustituye al texto original en el lector. */
    val translatedBody: String? = null,
    /** Titular traducido; con la traducción a la vista sustituye al original. */
    val translatedTitle: String? = null,
    val translationOrigin: ExecutionTarget? = null,
    val isTranslating: Boolean = false,
    val translationComplete: Boolean = false,
    /** true: se enseña la traducción en lugar del original. */
    val showTranslation: Boolean = false,
    /** Botón que acompaña al aviso de la traducción: «Traducir con Google» o «Descargar» (1.38.0). */
    val translationOffer: dev.cpsaul.noticias.ai.TranslationOffer? = null,
    /** «Preguntar» (1.12.0): preguntas de esta lectura con su respuesta comprobada. */
    val askTurns: List<dev.cpsaul.noticias.ai.AskTurn> = emptyList(),
    /** Pregunta enviada que aún espera respuesta (el botón de IA gira). */
    val askPending: String? = null,
    /** La respuesta del artículo ya está y se sigue buscando fuera (2.3.0). */
    val askOutsidePending: Boolean = false,
    /** Error de la última pregunta (con la fuente de IA que falló); sale como burbuja en «Preguntar». */
    val askError: String? = null,
    /** El botón de IA fijo pide abrir (true) o cerrar (false) «Preguntar»; el lector lo hace y lo consume. */
    val askPanelRequest: Boolean? = null,
    /** «Preguntar» está abierto en el lector: el botón de IA fijo oculta «Escuchar», que quedaría encima. */
    val askPanelOpen: Boolean = false
)

data class StorySummaryState(
    val isLoading: Boolean = false,
    val text: String? = null,
    val origin: ExecutionTarget? = null,
    val statusMessage: String? = null
)

data class ArticleFactCheckState(
    val isChecking: Boolean = false,
    val matches: List<ClaimReviewEntry> = emptyList(),
    val checkedOnce: Boolean = false,
    /** «Recontrastar con verificadores»: en curso y su último resultado. */
    val isRechecking: Boolean = false,
    val recheck: dev.cpsaul.noticias.data.factcheck.FactCheckRecheck? = null,
    /** El botón de IA fijo pidió abrir la hoja de verificadores; el lector la abre y lo consume. */
    val sheetRequested: Boolean = false,
    /** El botón de IA fijo pidió «Cómo está hecho este texto»; el lector la abre y lo consume. */
    val textReportRequested: Boolean = false,
    /** «Comprobar la página original» (1.22.0): en curso y su último resultado en esta sesión. */
    val isCheckingPage: Boolean = false,
    val pageCheck: dev.cpsaul.noticias.domain.engine.PageCheckResult? = null
)

/** Sesión de repaso con tarjetas que se giran (sección Aprender). */
/** Lo necesario para deshacer la última nota: la tarjeta y la ronda como estaban, y el evento guardado. */
data class ReviewUndo(
    val previousItem: dev.cpsaul.noticias.learning.data.ReviewCardItem,
    val previousSession: dev.cpsaul.noticias.learning.engine.ReviewSessionState,
    val eventId: String
)

data class ReviewSessionUi(
    val isLoading: Boolean = true,
    val session: dev.cpsaul.noticias.learning.engine.ReviewSessionState =
        dev.cpsaul.noticias.learning.engine.ReviewSessionState(emptyList(), 0),
    val cards: Map<String, dev.cpsaul.noticias.learning.data.ReviewCardItem> = emptyMap(),
    /** Cuánto tardaría en volver la tarjeta actual con cada nota, en milisegundos. */
    val previews: Map<FsrsRating, Long> = emptyMap(),
    /** Mientras se guarda una nota los botones no responden: dos toques no califican dos veces. */
    val isGrading: Boolean = false,
    /** Al acabar la ronda: cuántas quedan hoy y cuándo vuelve la siguiente. */
    val outlook: dev.cpsaul.noticias.learning.data.ReviewOutlook? = null,
    /** La última nota, para «Deshacer» (solo la última). */
    val undo: ReviewUndo? = null
) {
    val currentCard: dev.cpsaul.noticias.learning.data.ReviewCardItem?
        get() = session.current?.let { cards[it] }
}

/**
 * Pronunciación (1.18.0): frases de tus lecturas que dices en voz alta; el reconocimiento del propio
 * móvil marca cada palabra como entendida o no. No toca tarjetas ni racha.
 */
data class PronunciationUi(
    val isLoading: Boolean = true,
    val sentences: List<String> = emptyList(),
    val index: Int = 0
) {
    val current: String? get() = sentences.getOrNull(index)
    val isFinished: Boolean get() = !isLoading && index >= sentences.size
}

/** Dictado con opciones: oyes la frase y eliges la palabra que falta. */
data class DictationUi(
    val isLoading: Boolean = true,
    val exercises: List<dev.cpsaul.noticias.learning.engine.DictationExercise> = emptyList(),
    val index: Int = 0,
    val selectedIndex: Int? = null,
    val correctCount: Int = 0
) {
    val current: dev.cpsaul.noticias.learning.engine.DictationExercise? get() = exercises.getOrNull(index)
    val isFinished: Boolean get() = !isLoading && index >= exercises.size
}

/** El camino de Aprender de hoy, con lo que este móvil y tus datos permiten (1.36.0). */
fun NewsUiState.learningPathPlan(today: Long = java.time.LocalDate.now().toEpochDay()): List<dev.cpsaul.noticias.learning.engine.PathStepPlan> =
    dev.cpsaul.noticias.learning.engine.LearningPath.plan(
        dev.cpsaul.noticias.learning.engine.PathInputs(
            dueCards = learningProgress?.dueCardsCount ?: 0,
            isGerman = settings.learning.targetLanguage.lowercase().startsWith("de"),
            aiAvailable = settings.aiSourceMode != AiSourceMode.DISABLED,
            speechAvailable = speechAvailable,
            dictationLeft = learningResume.dictationLeft,
            grammarLeft = learningResume.grammarLeft,
            grammarNeedsPractice = grammarNotebook.toPractise != null,
            epochDay = today
        ),
        if (pathDay == today) pathProgress else dev.cpsaul.noticias.learning.engine.PathProgress()
    )

/** Lo que queda de un dictado o de una ronda de gramática que dejaste a medias (0 = nada). */
data class LearningResume(val dictationLeft: Int = 0, val grammarLeft: Int = 0)

/** Cuaderno de gramática (1.23.0): qué conviene practicar, lo que más practicas y tus ejemplos. */
data class GrammarNotebookUi(
    val toPractise: dev.cpsaul.noticias.learning.engine.GrammarFamily? = null,
    val mostPractised: List<String> = emptyList(),
    val examples: List<Pair<String, List<dev.cpsaul.noticias.learning.engine.GrammarNote>>> = emptyList()
)

/** Gramática en contexto: ronda corta de preguntas sobre frases de tus lecturas. */
data class GrammarPracticeUi(
    val isLoading: Boolean = true,
    /** (id de la palabra, frase) de cada pregunta de la ronda. */
    val sentences: List<Pair<String, String>> = emptyList(),
    val index: Int = 0,
    val exercise: dev.cpsaul.noticias.learning.engine.GrammarExercise? = null,
    val selectedIndex: Int? = null,
    val correctCount: Int = 0,
    val errorMessage: String? = null
) {
    val isFinished: Boolean get() = !isLoading && sentences.isNotEmpty() && index >= sentences.size
}

/** «Ordena la frase» (1.24.0): los trozos que ya colocaste, en orden, y si ya se comprobó. */
data class WordOrderUi(
    val isLoading: Boolean = true,
    val items: List<dev.cpsaul.noticias.learning.engine.WordOrder.Item> = emptyList(),
    val index: Int = 0,
    /** Índices de los trozos colocados, en el orden en que los tocaste. */
    val placed: List<Int> = emptyList(),
    /** null mientras no se comprueba; luego, si acertaste. */
    val result: Boolean? = null,
    val correctCount: Int = 0
) {
    val current: dev.cpsaul.noticias.learning.engine.WordOrder.Item? get() = items.getOrNull(index)
    val isFinished: Boolean get() = !isLoading && items.isNotEmpty() && index >= items.size
}

/** Escribir y corregir: 2 o 3 frases con las palabras de hoy. */
data class WritingPracticeUi(
    val isLoading: Boolean = true,
    val words: List<VocabularyKnowledgeEntity> = emptyList(),
    val text: String = "",
    val isChecking: Boolean = false,
    val feedback: dev.cpsaul.noticias.learning.engine.WritingFeedback? = null,
    val errorMessage: String? = null,
    /** La frase de tus lecturas de cada palabra (por id), para ver cómo se usa. */
    val sentences: Map<String, String> = emptyMap()
)

data class ArticleLearningState(
    val activeVersion: ArticleVersionType = ArticleVersionType.ORIGINAL,
    val isVariantLoading: Boolean = false,
    val variant: ArticleVariantContent? = null,
    val l1Variant: ArticleVariantContent? = null,
    val isLookupLoading: Boolean = false,
    val activeLookup: LexicalLookupResult? = null,
    val activeLookupVocabId: String? = null,
    val activeLookupSaved: Boolean = false,
    /** La ficha salió de tu glosario personal (tus datos, sin IA); se puede pedir a la IA en esta frase. */
    val activeLookupFromGlossary: Boolean = false,
    val isSentenceLoading: Boolean = false,
    val activeSentenceAnalysis: SentenceAnalysisResult? = null,
    /** Palabras del artículo que conoces o estás aprendiendo, según tus datos. */
    val wordStats: dev.cpsaul.noticias.learning.engine.ArticleWordStats? = null,
    val isQuestionsLoading: Boolean = false,
    /** Palabras guardadas que buscaste en este artículo: se ofrecen para repasar al terminarlo. */
    val lookedUpCount: Int = 0,
    /** «Añadir 5 palabras de este texto»: la IA trabajando (giro en la fila). */
    val isAddingWords: Boolean = false,
    /** Cuántas palabras se añadieron al repaso (null = aún no se ha pedido). */
    val addedWordsCount: Int? = null,
    val comprehensionQuestions: List<ComprehensionQuestion> = emptyList(),
    val errorMessage: String? = null,
    /** Error de la ficha de palabra o del análisis de frase: se ve en su hoja, que sigue abierta. */
    val lookupError: String? = null,
    val sentenceError: String? = null,
    /** Pide al lector que abra la hoja «Aprender» (el botón de IA puede estar fuera del lector). */
    val optionsSheetRequested: Boolean = false
)

/** «Escuchar» pasó solo de un artículo a otro; el lector pasa la página si estaba en el primero. */
data class ListenAdvance(val from: String, val to: String)

/** Origen del audio de «Escuchar»: el artículo entero en su idioma. */
private const val PODCAST_SOURCE = "podcast"

data class NewsUiState(
    val feeds: List<FeedEntity> = emptyList(),
    /** Nombre y categoría de cada fuente (1.33.0): la misma instancia mientras no cambien. */
    val feedTitlesById: Map<String, String> = emptyMap(),
    val feedCategoriesById: Map<String, String> = emptyMap(),
    val articles: List<ArticleEntity> = emptyList(),
    /** Artículos de cada sección de Artículos (null = Todas), calculados fuera del hilo principal (1.33.0). */
    val articleSections: Map<String?, List<ArticleEntity>> = emptyMap(),
    /** false hasta la primera carga de la base de datos: entonces Portada enseña su esqueleto. */
    val hasLoadedArticles: Boolean = false,
    val briefingArticles: List<ArticleEntity> = emptyList(),
    val briefingStories: List<BriefingStory> = emptyList(),
    val storySummaries: Map<String, StorySummaryState> = emptyMap(),
    val bookmarkedArticles: List<ArticleEntity> = emptyList(),
    /** Listas de lectura (1.16.0): «Leer luego» primero y luego las del usuario por fecha. */
    val readingLists: List<dev.cpsaul.noticias.data.local.ReadingListEntity> = emptyList(),
    /** Id de lista → ids de sus artículos, el último añadido primero. */
    val readingListItems: Map<String, List<String>> = emptyMap(),
    /** Artículos de opinión (columna, tribuna, editorial…): van en su sección, fuera de la Portada. */
    val opinionArticleIds: Set<String> = emptySet(),
    val clusters: List<StoryCluster> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String? = null,
    val isSyncing: Boolean = false,
    /** Sin internet (1.34.0): se ve lo guardado y no se pide nada a la red. */
    val isOffline: Boolean = false,
    val isAddingFeed: Boolean = false,
    val snackbarMessage: String? = null,
    val settings: AppSettingsState = AppSettingsState(),
    val cloudAllowedInAiHub: Boolean = false,
    val isAiReady: Boolean = false,
    /** Estado de AiHub para Ajustes › IA: null si está conectada y lista; si no, qué le falta. */
    val aiHubIssue: dev.cpsaul.noticias.ai.AiHubIssue? = null,
    val aiHubInstalled: Boolean = false,
    val aiHubConnected: Boolean = false,
    val chatGptSession: ChatGptOAuthSession? = null,
    /** Modelos que la cuenta de ChatGPT puede usar con su plan (`/v1/models`); vacía si no se sabe. */
    val chatGptModels: List<String> = emptyList(),
    /** Uso del mes de la cuenta de DeepL (null hasta que se pide o sin clave). */
    val deepLUsage: dev.cpsaul.noticias.ai.DeepLUsage? = null,
    /** Idiomas para traducir en el móvil y su estado, en el orden de Ajustes (1.38.0). */
    val translationLanguages: Map<String, dev.cpsaul.noticias.ai.LanguageModelState> = emptyMap(),
    val isAuthInProgress: Boolean = false,
    val savedErrorReportsCount: Int = 0,
    val cacheSizeBytes: Long = 0L,
    val articleAiStates: Map<String, ArticleAiState> = emptyMap(),
    val articleFactCheckStates: Map<String, ArticleFactCheckState> = emptyMap(),
    val articleLearningStates: Map<String, ArticleLearningState> = emptyMap(),
    val learningProgress: LearningProgressSummary? = null,
    val learningVocabulary: List<VocabularyKnowledgeEntity> = emptyList(),
    val dueReviewItems: List<DueReviewItem> = emptyList(),
    val learningActivity: dev.cpsaul.noticias.learning.engine.LearningDailyActivity =
        dev.cpsaul.noticias.learning.engine.LearningDailyActivity(reviewsToday = 0, streakDays = 0),
    /** Palabras que aún no dominas, en minúscula, para marcarlas al leer. */
    val learningMarkedWords: Set<String> = emptySet(),
    /** Vocabulario nuevo (guardado y aún sin repasar), en minúscula: otro color de subrayado. */
    val learningNewWords: Set<String> = emptySet(),
    /** Racha, palabras dominadas y carga de los próximos días (Tus palabras). */
    val learningStats: dev.cpsaul.noticias.learning.engine.LearningStatsSummary? = null,
    val reviewSession: ReviewSessionUi? = null,
    val dictation: DictationUi? = null,
    /** Prácticas que dejaste a medias hoy: cuántas preguntas quedan, para seguir donde lo dejaste. */
    val learningResume: LearningResume = LearningResume(),
    /** Pasos del camino de Aprender hechos el día [pathDay] (1.36.0). */
    val pathProgress: dev.cpsaul.noticias.learning.engine.PathProgress = dev.cpsaul.noticias.learning.engine.PathProgress(),
    val pathDay: Long = -1L,
    /** El móvil reconoce la voz sin conexión: sin eso, «Pronunciar» no se propone. */
    val speechAvailable: Boolean = false,
    /** Minutos de cada práctica en la portada de Aprender (tus medianas, 1.22.0). */
    val grammarNotebook: GrammarNotebookUi = GrammarNotebookUi(),
    /** Práctica «Formas» (der/die/das, haben/sein), sin IA (1.24.0). */
    val formsPractice: GrammarPracticeUi? = null,
    /** «Números al oído» (1.24.0): misma pantalla que «Formas», con la cifra solo de oído. */
    val numbersPractice: GrammarPracticeUi? = null,
    /** «Ordena la frase» (1.24.0). */
    val wordOrder: WordOrderUi? = null,
    /** Mazos por tema y de austriacismos (1.24.0). */
    val themeDecks: List<dev.cpsaul.noticias.learning.engine.ThemeDecks.Deck> = emptyList(),
    val practiceMinutes: Map<String, Int> = dev.cpsaul.noticias.learning.data.PracticeTimeStore.DEFAULT_MINUTES,
    val grammarPractice: GrammarPracticeUi? = null,
    val writingPractice: WritingPracticeUi? = null,
    val pronunciation: PronunciationUi? = null,
    val playbackState: PlaybackUiState = PlaybackUiState(),
    /** «Lectura continua»: artículo al que pasó solo el audio; el lector pasa la página a él. */
    val listenAdvance: ListenAdvance? = null,
    /** Artículos en cola para escuchar, en orden (2.1.0). El que suena no está en ella. */
    val listenQueue: List<String> = emptyList(),
    val ftsMatchedIds: Set<String>? = null,
    val visibleFeedLimit: Int = 80
) {
    /** Categorías en el orden que eligió el usuario (las nuevas, al final por orden alfabético). */
    val categories: List<String>
        get() = dev.cpsaul.noticias.domain.engine.FeedCategories.ordered(feeds.map { it.category }, settings.categoryOrder)

    fun filteredArticles(): List<ArticleEntity> {
        val feedCategoryMap = feeds.associate { it.id to it.category }
        val q = searchQuery.trim().lowercase()
        val filtered = articles.filter { article ->
            // 1.15.0: la opinión solo está en su sección, igual que en la lista de Artículos.
            val isOpinion = article.id in opinionArticleIds
            val matchesCat = when (selectedCategory) {
                null -> !isOpinion
                dev.cpsaul.noticias.ui.screens.OPINION_SECTION -> isOpinion
                else -> !isOpinion && feedCategoryMap[article.feedId] == selectedCategory
            }
            val matchesQuery = dev.cpsaul.noticias.domain.engine.ArticleSearch.matches(article, q, ftsMatchedIds)
            matchesCat && matchesQuery
        }
        return if (q.isBlank() && filtered.size > visibleFeedLimit) {
            filtered.take(visibleFeedLimit)
        } else {
            filtered
        }
    }

    fun articlesMatchingSearch(): List<ArticleEntity> {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) return articles
        return articles.filter { article ->
            dev.cpsaul.noticias.domain.engine.ArticleSearch.matches(article, q, ftsMatchedIds)
        }
    }

    /** Artículos de una lista de lectura, en su orden (los que ya no existen no salen). */
    fun readingListArticles(listId: String): List<ArticleEntity> {
        val ids = readingListItems[listId].orEmpty()
        if (ids.isEmpty()) return emptyList()
        val byId = articles.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    /** Quién traduce ahora si se toca «Traducir» (1.38.0): el botón lo dice antes. */
    val defaultTranslator: dev.cpsaul.noticias.ai.ArticleTranslator
        get() = dev.cpsaul.noticias.ai.TranslatorChoice.default(isOffline, settings.deepLQuotaExhausted)

    /** DeepL puede traducir ahora: hay red, cupo, clave y permiso. */
    val deepLAvailable: Boolean
        get() = defaultTranslator == dev.cpsaul.noticias.ai.ArticleTranslator.DEEPL &&
            settings.deepLApiKey.isNotBlank() && settings.deepLConsentAccepted

    /** Listas en las que está [articleId]. */
    fun listsContaining(articleId: String): Set<String> =
        readingListItems.filterValues { articleId in it }.keys

    fun timelineFor(article: ArticleEntity): List<ArticleEntity> {
        val tid = article.timelineId ?: return emptyList()
        return TimelineReconstructor.buildChronology(articles, tid)
    }
}

class NewsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = AppPreferences.get(appContext)
    private val network = dev.cpsaul.noticias.network.NetworkMonitor(appContext)
    private val database = NewsDatabase.getInstance(appContext)

    /** Dictado o gramática a medias de hoy (declarado arriba: `init` ya lo puede leer). */
    private var pausedDictation: Pair<Long, DictationUi>? = null
    private var pausedGrammar: Pair<Long, GrammarPracticeUi>? = null

    /** Lo mismo en disco (semilla y posición), por si el sistema cierra la app entre medias. */
    private val resumeStore by lazy { dev.cpsaul.noticias.learning.data.PracticeResumeStore(appContext) }
    private val pathStore by lazy { dev.cpsaul.noticias.learning.data.PathProgressStore(appContext) }
    private val practiceTimes by lazy { dev.cpsaul.noticias.learning.data.PracticeTimeStore(appContext) }

    /** Cuándo empezó cada práctica abierta («Otra ronda» sigue contando la misma sesión). */
    private val practiceStartedAt = mutableMapOf<String, Long>()

    private fun startPracticeTimer(kind: String) {
        if (kind !in practiceStartedAt) practiceStartedAt[kind] = System.currentTimeMillis()
    }

    private fun stopPracticeTimer(kind: String) {
        val started = practiceStartedAt.remove(kind) ?: return
        runCatching {
            practiceTimes.record(kind, System.currentTimeMillis() - started)
            _uiState.update { it.copy(practiceMinutes = practiceTimes.minutes()) }
        }
    }
    private var dictationSeed = 0L
    private var grammarSeed = 0L
    private val imageCache = ImageDiskCache(File(appContext.filesDir, "article_images"))
    private val chatGptStore = AndroidKeystoreChatGptSessionStore(appContext)
    val chatGptOAuthManager = ChatGptOAuthManager(chatGptStore)

    private val aiHubConnector = DefaultAiHubConnector.create(appContext) {
        preferences.state.value.aiSourceMode != AiSourceMode.DISABLED
    }
    private val chatGptConnector = ChatGptResponsesConnector(
        oauthManager = chatGptOAuthManager,
        // Sin interruptor propio: ChatGPT se usa cuando es la fuente elegida (CompositeAiConnector).
        isEnabled = { true },
        hasConsent = { preferences.state.value.chatGptConsentAccepted },
        selectedModelProvider = { preferences.state.value.chatGptModel }
    )
    private val compositeAiConnector = CompositeAiConnector(
        aiHubConnector = aiHubConnector,
        chatGptConnector = chatGptConnector,
        activeSourceProvider = { preferences.state.value.aiSourceMode },
        aiHubUnavailableReason = { aiHubConnector.unavailableReason() },
        isOnline = network::isOnline
    )
    private val readingListDao = database.readingListDao()
    private val factCheckRepo = FactCheckRepository(database.newsDao())
    private val onDeviceTranslator by lazy { dev.cpsaul.noticias.ai.OnDeviceTranslators.factory() }
    private val repository = NewsRepository(
        dao = database.newsDao(),
        fetcher = FeedNetworkFetcher(imageDiskCache = imageCache, recipeLabels = recipeLabelsFrom(appContext)),
        imageDiskCache = imageCache,
        factCheckRepository = factCheckRepo,
        aiConnector = compositeAiConnector,
        deepL = dev.cpsaul.noticias.ai.DeepLClient.factory(),
        deepLApiKey = { preferences.state.value.deepLApiKey },
        deepLConsent = { preferences.state.value.deepLConsentAccepted },
        prominenceStore = dev.cpsaul.noticias.data.local.FeedProminenceStore.get(appContext),
        isOnline = network::isOnline,
        onDeviceTranslator = onDeviceTranslator
    )

    private val learningDatabase = LearningDatabase.getInstance(appContext)
    private val learningRepository = LearningRepository(appContext, learningDatabase)
    private val compositeLinguisticConnector = CompositeLinguisticConnector(
        aiHubConnector = AiHubLinguisticConnector(aiHubConnector.nucleoClient),
        chatGptConnector = ChatGptLinguisticConnector(
            oauthManager = chatGptOAuthManager,
            selectedModelProvider = { preferences.state.value.chatGptModel },
            accountModels = { chatGptConnector.availableModels() }
        ),
        activeSourceProvider = { preferences.state.value.aiSourceMode },
        chatGptReady = { runCatching { chatGptConnector.checkHealth() }.getOrDefault(false) },
        aiHubUnavailableReason = { aiHubConnector.unavailableReason() },
        isOnline = network::isOnline
    )
    private val linguisticService = LinguisticService(
        connector = compositeLinguisticConnector,
        newsDao = database.newsDao()
    )
    private val audioController = LearningAudioController(appContext)

    /** Se completa con la primera carga de artículos de la base de datos (1.26.0). */
    private val firstLoad = kotlinx.coroutines.CompletableDeferred<Unit>()

    /** Cuerpos enteros de los últimos artículos abiertos (las listas los traen recortados). */
    private val fullBodies = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > FULL_BODY_CACHE
    }

    /**
     * El artículo con el cuerpo entero (1.26.0). Las listas lo traen recortado para que la app abra
     * rápido; el lector, la IA y el audio lo piden aquí.
     */
    suspend fun fullArticle(article: ArticleEntity): ArticleEntity {
        cachedFullArticle(article)?.let { return it }
        val full = withContext(Dispatchers.IO) { repository.withFullBody(article) }
        if (full !== article) synchronized(fullBodies) { fullBodies[article.id] = full.contentMarkdown }
        return full
    }

    /** El artículo entero si ya se leyó (o no venía recortado), sin esperar a la base de datos. */
    fun cachedFullArticle(article: ArticleEntity): ArticleEntity? {
        if (!dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(article)) return article
        val cached = synchronized(fullBodies) { fullBodies[article.id] } ?: return null
        return article.copy(contentMarkdown = cached)
            .takeUnless { dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(it) }
    }

    /**
     * Para el lector (1.37.0): el artículo entero con su texto ya limpio y partido en párrafos, todo
     * fuera del hilo de la interfaz. Se pide para el que se abre y para sus vecinos, así al pasar de
     * página no queda nada por preparar.
     */
    suspend fun readerArticle(article: ArticleEntity): ArticleEntity {
        val full = fullArticle(article)
        withContext(Dispatchers.Default) { dev.cpsaul.noticias.ui.screens.ReaderBodies.warm(full) }
        return full
    }

    /** Artículos cuya página ya se miró en esta sesión: no se vuelve a pedir cada vez que se abren. */
    private val fullTextTried: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /**
     * Al abrir un artículo que llegó cortado, baja el texto entero de su página (1.42.0). Al guardarlo,
     * la lista se relee y el lector pasa solo al texto nuevo. Sin red no hace nada y se reintenta luego.
     */
    fun completeOpenedArticle(article: ArticleEntity) {
        if (!network.isOnline() || !fullTextTried.add(article.id)) return
        viewModelScope.launch {
            try {
                repository.completeArticle(article)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fullTextTried.remove(article.id)
            }
        }
    }

    private val _uiState = MutableStateFlow(NewsUiState())
    val uiState: StateFlow<NewsUiState> = _uiState.asStateFlow()

    /** Parte de las fuentes ya actualizada, de 0 a 1. Fuera de [NewsUiState]: cambia con cada fuente y solo repinta el muelle. */
    private val _syncProgress = MutableStateFlow(0f)
    val syncProgress: StateFlow<Float> = _syncProgress.asStateFlow()

    private var activeAiJob: Job? = null
    /** Último intento de actualización automática al abrir la app (para no repetirlo si falla). */
    private var lastAutoSyncAttempt = 0L
    private var syncJob: Job? = null
    /** Quedó una actualización sin hacer por falta de red: se hace al volver (1.34.0). */
    private var syncWhenOnline = false
    private var activeAiArticleId: String? = null
    private val oldImagesRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    private val outletIconsRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    private var activeLearningJob: Job? = null
    /** Adaptado o Traducido en curso: aparte, para que tocar una palabra no lo cancele. */
    private var variantJob: Job? = null

    init {
        // Listas de lectura (1.16.0): «Leer luego» existe siempre.
        viewModelScope.launch {
            runCatching { readingListDao.insertReadingList(dev.cpsaul.noticias.data.local.ReadingLists.readLater()) }
            combine(readingListDao.observeReadingLists(), readingListDao.observeReadingListItems()) { lists, items ->
                lists to items.groupBy({ it.listId }, { it.articleId })
            }.collect { (lists, items) ->
                _uiState.update { it.copy(readingLists = lists, readingListItems = items) }
                pinOfflineImages()
            }
        }
        ErrorLog.isEnabled = preferences.state.value.saveErrorReports
        // Las fotos que falten en disco se vuelven a bajar al mostrarlas (lista y lector).
        dev.cpsaul.noticias.ui.components.ImageRecovery.recover = { path ->
            network.isOnline() && repository.recoverImage(path)
        }
        // Iconos de los medios (1.40.0): los guardados, en cuanto abre la app.
        viewModelScope.launch(Dispatchers.IO) { dev.cpsaul.noticias.data.local.OutletIcons.load(appContext) }
        // Fotos perdidas de noticias de antes de la 1.3.2: poco a poco, sin frenar el arranque.
        viewModelScope.launch {
            kotlinx.coroutines.delay(OLD_IMAGES_START_DELAY_MS)
            recoverOldImages()
            refreshOutletIcons()
        }
        audioController.onArticleFinished = ::continueListening
        dev.cpsaul.noticias.learning.audio.LearningAudioController.preferRegionalVoice =
            preferences.state.value.learning.preferAustrianVoice
        viewModelScope.launch {
            audioController.state.collect { playback ->
                _uiState.update { it.copy(playbackState = playback) }
            }
        }
        viewModelScope.launch {
            aiHubConnector.availabilityFlow.collect {
                refreshDiagnosticsAndCloudState()
            }
        }
        viewModelScope.launch {
            learningRepository.observeVocabularyForLanguage(
                preferences.state.map { it.learning.targetLanguage }
            ).collect { vocab ->
                _uiState.update { it.copy(learningVocabulary = vocab) }
                refreshLearningStats()
            }
        }
        if (chatGptOAuthManager.session.value != null) refreshChatGptModels()
        viewModelScope.launch {
            // 1.13.5: un fallo al preparar los datos (p. ej. una fila que no cabe en el cursor) se
            // guarda en el informe y la app sigue; antes la cerraba.
            try {
                repository.ensureSeedData(appContext)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Preparar datos al abrir", e)
            }
            // Recetas (1.3.0): la categoría llega una vez, también a quien ya tenía la app.
            val newRecipeSources = if (preferences.recipesSeeded()) 0 else {
                runCatching { repository.addDefaultRecipeSources() }.getOrDefault(-1).also {
                    if (it >= 0) preferences.markRecipesSeeded()
                }
            }
            refreshDiagnosticsAndCloudState()
            if (!repository.hasAnyArticles() || newRecipeSources > 0) {
                syncNow()
            }
        }
        viewModelScope.launch {
            // Trim before the first full-table load so an oversized database can't OOM on launch.
            // 1.26.0: el recorte de filas enormes (recorre toda la tabla) solo una vez por versión.
            val capKey = "rows_capped_${dev.cpsaul.noticias.BuildConfig.VERSION_CODE}"
            val startupPrefs = appContext.getSharedPreferences("arranque", android.content.Context.MODE_PRIVATE)
            val capRows = !startupPrefs.getBoolean(capKey, false)
            runCatching { repository.trimStorage(capRows) }.onSuccess {
                if (capRows) startupPrefs.edit().clear().putBoolean(capKey, true).apply()
            }
            var lastClusterKey: List<String> = emptyList()
            var cachedClusters: List<StoryCluster> = emptyList()
            // 1.33.0: lo caro (Portada, grupos, secciones de Artículos) solo se rehace si cambian los
            // artículos, las fuentes de recetas o lo destacado. Al sincronizar, cada fuente apunta su
            // hora en la tabla de fuentes y antes eso rehacía la Portada entera una vez por fuente.
            var lastArticles: List<ArticleEntity>? = null
            var lastRecipeFeedIds: Set<String> = emptySet()
            var lastRanks: Map<String, Int> = emptyMap()
            var lastFeedCategories: Map<String, String> = emptyMap()
            var cached: ArticleDerived? = null
            val syncHold = SyncListHold()
            combine(
                repository.observeFeeds(),
                repository.observeArticles(),
                repository.observeBookmarkedArticles(),
                preferences.state,
                chatGptOAuthManager.session
            ) { feeds, articles, bookmarked, settings, session ->
                Tuple5(feeds, articles, bookmarked, settings, session)
            }
                // 2.5.3: al acabar la sincronización hay que volver a pasar por aquí para enseñar lo que esperaba.
                .combine(syncingForLists()) { data, syncing -> data to syncing }
                // 1.33.0: pasar las filas de Room a artículos (1.500) ya no ocurre en el hilo principal.
                .flowOn(Dispatchers.Default)
                .conflate()
                .collect { (data, syncing) ->
                val (feeds, articles, bookmarked, settings, session) = data
                val previous = _uiState.value
                val derived = withContext(Dispatchers.Default) {
                    // Mismos datos, misma instancia: así Compose no vuelve a pintar las listas enteras.
                    val feedTitles = feeds.associate { it.id to it.title }
                        .let { if (it == previous.feedTitlesById) previous.feedTitlesById else it }
                    val feedCategories = feeds.associate { it.id to it.category }
                        .let { if (it == previous.feedCategoriesById) previous.feedCategoriesById else it }
                    // Las recetas tienen su categoría en Artículos, pero no entran en la Edición de noticias.
                    val recipeFeedIds = feeds
                        .filter { RecipeFeeds.isRecipeFeed(it.category, it.url, FeedCatalog.recipeSourceUrls) }
                        .map { it.id }.toSet()
                    // 1.31.0: lo que cada medio tiene arriba en su feed (solo si su orden es editorial).
                    // 2.5.3: durante la sincronización las listas no cambian con cada fuente; lo nuevo entra junto.
                    val listed = syncHold.pick(articles, syncing, System.currentTimeMillis())
                    val ranks = if (listed.isHeld) lastRanks else dev.cpsaul.noticias.data.local.FeedProminenceStore.get(appContext).ranks()
                    val reuse = cached?.takeIf {
                        listed.articles === lastArticles && recipeFeedIds == lastRecipeFeedIds &&
                            ranks == lastRanks && feedCategories == lastFeedCategories
                    }
                    val result = reuse ?: run {
                        // 1.15.0: la opinión va aparte de la noticia (sección «Opinión» en Artículos) y no
                        // entra en la Portada. Se reconoce por la sección de la dirección o el titular, sin IA.
                        val (newsArticles, opinionIds) =
                            dev.cpsaul.noticias.domain.engine.PortadaSelection.split(listed.articles, recipeFeedIds)
                        // Clustering is O(n²); only recent articles matter for story groups.
                        val clusterInput = newsArticles.take(MAX_CLUSTERED_ARTICLES)
                        val clusterKey = clusterInput.map { it.id }
                        val c = if (clusterKey != lastClusterKey) {
                            lastClusterKey = clusterKey
                            VisualStoryClusterer.cluster(clusterInput).also { cachedClusters = it }
                        } else {
                            cachedClusters
                        }
                        // La Edición se arma por historias: una por grupo de noticias similares.
                        val stories = BriefingStoryBuilder.build(newsArticles, c, prominenceRanks = ranks)
                        ArticleDerived(
                            stories = stories,
                            clusters = c,
                            opinionIds = opinionIds,
                            sections = dev.cpsaul.noticias.ui.screens.buildArticleSections(listed.articles, feedCategories, opinionIds)
                        )
                    }
                    lastArticles = listed.articles
                    lastRecipeFeedIds = recipeFeedIds
                    lastRanks = ranks
                    lastFeedCategories = feedCategories
                    cached = result
                    Triple(result, feedTitles, feedCategories)
                }
                val (result, feedTitles, feedCategories) = derived
                val stories = result.stories
                _uiState.update { state ->
                    state.copy(
                        feeds = feeds,
                        feedTitlesById = feedTitles,
                        feedCategoriesById = feedCategories,
                        articles = articles,
                        articleSections = result.sections,
                        briefingArticles = if (state.briefingStories === stories) state.briefingArticles else stories.map { it.lead },
                        briefingStories = stories,
                        bookmarkedArticles = bookmarked,
                        opinionArticleIds = result.opinionIds,
                        clusters = result.clusters,
                        settings = settings,
                        chatGptSession = session,
                        hasLoadedArticles = true
                    )
                }
                firstLoad.complete(Unit)
                // Sin conexión (1.21.0): las fotos de los guardados se quedan en la caché y las de la
                // Portada se bajan ya, no al verlas.
                pinOfflineImages()
                prefetchBriefingImages(stories.map { it.lead })
                // 1.33.0: mientras se sincroniza llegan cambios seguidos (uno por fuente). Se pinta como
                // mucho cada medio segundo y lo que llegue entretanto se junta en el siguiente.
                if (_uiState.value.isSyncing) kotlinx.coroutines.delay(SYNC_UI_INTERVAL_MS)
            }
        }
    }

    /** Si las listas deben esperar: hasta un momento después de acabar, porque Room avisa de lo último algo más tarde. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun syncingForLists(): kotlinx.coroutines.flow.Flow<Boolean> {
        var before = false
        return _uiState.map { it.isSyncing }.distinctUntilChanged().transformLatest { syncing ->
            if (before && !syncing) kotlinx.coroutines.delay(SYNC_SETTLE_MS)
            before = syncing
            emit(syncing)
        }
    }

    /**
     * Sin conexión (1.21.0): las fotos de los guardados y, desde la 1.21.1, las de las listas de
     * lectura («Leer luego» sirve justo para leer después, quizá sin red) no se borran de la caché.
     */
    private fun pinOfflineImages() {
        val state = _uiState.value
        val listed = state.readingListItems.values.flatten().toSet()
        val keep = state.bookmarkedArticles.asSequence() +
            state.articles.asSequence().filter { it.id in listed }
        repository.pinImages(keep.mapNotNull { it.imageLocalPath?.takeIf(String::isNotBlank) }.toSet())
    }

    private val briefingPrefetchRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    private var lastBriefingPrefetchKey: List<String> = emptyList()

    /** Precarga de Portada: una tanda cada vez que cambian sus noticias, nunca dos a la vez. */
    private fun prefetchBriefingImages(leads: List<ArticleEntity>) {
        val key = leads.map { it.id }
        if (key.isEmpty() || key == lastBriefingPrefetchKey || !network.isOnline()) return
        if (!briefingPrefetchRunning.compareAndSet(false, true)) return
        lastBriefingPrefetchKey = key
        viewModelScope.launch {
            try {
                repository.prefetchImages(leads.mapNotNull { it.imageLocalPath })
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ErrorLog.record(appContext, "Precargar fotos de Portada", e)
            } finally {
                briefingPrefetchRunning.set(false)
            }
        }
    }

    /** Último fallo de conexión con AiHub guardado en el registro, para no repetirlo en cada refresco. */
    @Volatile
    private var lastRecordedAiHubError: String? = null

    fun refreshDiagnosticsAndCloudState() {
        viewModelScope.launch {
            // info() confirma si D'Voile está emparejada; sin ella, availability dice Ready aunque no lo esté.
            runCatching { aiHubConnector.refreshInfo() }
            val hubAvailability = aiHubConnector.availability.value
            val infoError = aiHubConnector.lastInfoError
            if (infoError != null && infoError != lastRecordedAiHubError) {
                lastRecordedAiHubError = infoError
                ErrorLog.record(appContext, "Conexión con AiHub", IllegalStateException(infoError))
            }
            val cloudGranted = runCatching { aiHubConnector.isCloudGranted() }.getOrDefault(false)
            val aiReady = runCatching { compositeAiConnector.checkHealth() }.getOrDefault(false)
            val reports = ErrorLog.reportCount(appContext)
            val cacheBytes = repository.imageCacheSizeBytes()
            _uiState.update {
                it.copy(
                    cloudAllowedInAiHub = cloudGranted,
                    isAiReady = aiReady,
                    aiHubIssue = aiHubConnector.issue(),
                    aiHubInstalled = hubAvailability !is NucleoAvailability.NotInstalled,
                    aiHubConnected = aiHubConnector.isPaired(),
                    savedErrorReportsCount = reports,
                    cacheSizeBytes = cacheBytes
                )
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    fun setSearchQuery(query: String) {
        // Los ids del índice eran de la búsqueda anterior: hasta que responda, se busca en memoria.
        _uiState.update { it.copy(searchQuery = query, ftsMatchedIds = null) }
        searchJob?.cancel()
        val ftsQuery = dev.cpsaul.noticias.domain.engine.ArticleSearch.ftsQuery(query)
        if (ftsQuery == null) {
            _uiState.update { it.copy(ftsMatchedIds = null) }
            return
        }
        searchJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(250L)
            val ids = runCatching { database.newsDao().searchArticleIdsFts(ftsQuery) }.getOrNull()?.toSet()
            _uiState.update { it.copy(ftsMatchedIds = ids) }
        }
    }

    fun loadMoreFeedArticles() {
        _uiState.update { it.copy(visibleFeedLimit = it.visibleFeedLimit + 80) }
    }

    fun selectCategory(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    /**
     * Al abrir la app o volver a ella: actualiza las noticias si la última sincronización tiene
     * más de 30 minutos (Saúl, 8 de diciembre). Sin aviso: se ve el indicador de actualizar.
     */
    fun syncIfStale(now: Long = System.currentTimeMillis()) {
        if (_uiState.value.isSyncing) return
        if (!network.isOnline()) {
            // Sin gastar el intento: al volver la red se actualiza sin esperar 30 minutos.
            _uiState.update { it.copy(isOffline = true) }
            return
        }
        viewModelScope.launch {
            // 1.26.0: primero lo guardado en pantalla y después la red, para que abrir no espere a
            // la sincronización ni compita con la primera carga.
            kotlinx.coroutines.withTimeoutOrNull(FIRST_LOAD_WAIT_MS) { firstLoad.await() }
            val last = runCatching { repository.lastSyncAt() }.getOrDefault(0L)
            if (!dev.cpsaul.noticias.sync.AutoSyncPolicy.shouldSync(last, lastAutoSyncAttempt, now)) return@launch
            lastAutoSyncAttempt = now
            runSync(announce = false)
        }
    }

    fun syncNow() = runSync(announce = true)

    /**
     * Mira la red mientras la app está en pantalla (1.34.0). Al irse, corta la actualización en curso y
     * pasa a «sin conexión»; al volver, quita el aviso y hace la actualización que quedó pendiente.
     */
    suspend fun watchNetwork() {
        network.states.collect { state ->
            if (state == dev.cpsaul.noticias.network.NetworkState.NONE) {
                goOffline()
                return@collect
            }
            val wasOffline = _uiState.value.isOffline
            // Conectado sin internet confirmado: si ya se vio que nadie contesta, el aviso sigue.
            if (state != dev.cpsaul.noticias.network.NetworkState.VALIDATED) {
                if (!syncWhenOnline) _uiState.update { it.copy(isOffline = false) }
                return@collect
            }
            _uiState.update { it.copy(isOffline = false) }
            recheckDeepLQuota()
            if (!wasOffline && !syncWhenOnline) return@collect
            prefetchBriefingImages(_uiState.value.briefingArticles)
            if (syncWhenOnline) runSync(announce = false) else syncIfStale()
        }
    }

    private fun goOffline() {
        if (_uiState.value.isSyncing) {
            syncWhenOnline = true
            syncJob?.cancel()
            viewModelScope.launch(Dispatchers.IO) { repository.cancelPendingDownloads() }
        }
        _uiState.update { it.copy(isOffline = true, isSyncing = false) }
    }

    /** Sin red no se empieza nada: se avisa (si lo pidió el usuario) y queda pendiente. */
    private fun runSync(announce: Boolean) {
        if (_uiState.value.isSyncing) return
        if (!network.isOnline()) {
            syncWhenOnline = true
            _uiState.update {
                it.copy(
                    isOffline = true,
                    snackbarMessage = if (announce) appContext.getString(R.string.offline_sync_later) else it.snackbarMessage
                )
            }
            return
        }
        syncWhenOnline = false
        launchSync {
            try {
                val fcConfig = preferences.state.value.factCheckConfig
                val summary = repository.syncAllFeeds(
                    claimReviewDumpUrl = fcConfig.claimReviewDumpUrl,
                    syncOpenFactCheck = fcConfig.offlineCatalogEnabled,
                    ignoreBackoff = true,
                    onProgress = { done, total -> _syncProgress.value = done / total.toFloat() }
                )
                syncWhenOnline = summary.noConnection
                val msg = when {
                    summary.noConnection -> appContext.getString(R.string.offline_sync_later)
                    summary.errors.isEmpty() -> appContext.getString(R.string.sync_done_ok, summary.newArticlesCount)
                    else -> appContext.getString(R.string.sync_done_warnings, summary.newArticlesCount, summary.errors.size)
                }
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        isOffline = summary.noConnection,
                        snackbarMessage = if (announce) msg else it.snackbarMessage,
                        cacheSizeBytes = repository.imageCacheSizeBytes()
                    )
                }
                if (!summary.noConnection) {
                    recoverOldImages()
                    refreshOutletIcons()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, if (announce) "Sincronización manual" else "Sincronización al abrir", e)
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        snackbarMessage = if (announce) appContext.getString(R.string.sync_error) else it.snackbarMessage
                    )
                }
            }
        }
    }

    /** Una sincronización cada vez: si la anterior se cortó al irse la red, se espera a que cierre. */
    private fun launchSync(block: suspend () -> Unit) {
        val previous = syncJob
        _syncProgress.value = 0f
        _uiState.update { it.copy(isSyncing = true) }
        syncJob = viewModelScope.launch {
            previous?.join()
            block()
        }
    }

    fun syncSingleFeed(feedId: String) {
        if (_uiState.value.isSyncing) return
        if (!network.isOnline()) {
            _uiState.update { it.copy(isOffline = true, snackbarMessage = appContext.getString(R.string.offline_needs_network)) }
            return
        }
        launchSync {
            try {
                val summary = repository.syncSingleFeed(feedId)
                val msg = if (summary.errors.isEmpty()) {
                    appContext.getString(R.string.sync_feed_done, summary.newArticlesCount)
                } else {
                    summary.errors.first()
                }
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        snackbarMessage = msg,
                        cacheSizeBytes = repository.imageCacheSizeBytes()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Sincronización de fuente", e)
                _uiState.update {
                    it.copy(isSyncing = false, snackbarMessage = appContext.getString(R.string.sync_feed_error))
                }
            }
        }
    }

    fun addFeed(title: String, url: String, category: String, onDone: (Boolean) -> Unit = {}) {
        if (url.isBlank() || _uiState.value.isAddingFeed) return
        if (!network.isOnline()) {
            _uiState.update { it.copy(isOffline = true, snackbarMessage = appContext.getString(R.string.offline_needs_network)) }
            onDone(false)
            return
        }
        val resolved = FeedCategories.resolve(category, existingCategories())
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingFeed = true) }
            when (val res = repository.addAndSyncFeed(title, url, resolved)) {
                is dev.cpsaul.noticias.data.repository.AddFeedResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isAddingFeed = false,
                            snackbarMessage = "${res.feed.title} (+${res.newArticlesCount})",
                            cacheSizeBytes = repository.imageCacheSizeBytes()
                        )
                    }
                    onDone(true)
                    refreshOutletIcons()
                }
                is dev.cpsaul.noticias.data.repository.AddFeedResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isAddingFeed = false,
                            snackbarMessage = res.message
                        )
                    }
                    onDone(false)
                }
            }
        }
    }

    /** Paquete de medios de un país (Perfil › Fuentes): añade lo que falta y sincroniza. */
    fun addFeedPack(packId: String) {
        val pack = dev.cpsaul.noticias.data.remote.FeedPacks.byId(packId) ?: return
        if (_uiState.value.isAddingFeed) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingFeed = true) }
            val added = runCatching { repository.addFeedPack(pack) }
                .onFailure { ErrorLog.record(appContext, "Añadir paquete de medios", it) }
                .getOrDefault(-1)
            _uiState.update {
                it.copy(
                    isAddingFeed = false,
                    snackbarMessage = when {
                        added < 0 -> appContext.getString(R.string.sync_error)
                        added == 0 -> appContext.getString(R.string.feed_pack_nothing_new)
                        else -> appContext.resources.getQuantityString(R.plurals.feed_pack_added, added, added, pack.category)
                    }
                )
            }
            if (added > 0) syncNow()
        }
    }

    fun deleteFeed(feedId: String) {
        viewModelScope.launch {
            repository.deleteFeed(feedId)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.feed_deleted_msg)) }
        }
    }

    private fun existingCategories(): List<String> = _uiState.value.feeds.map { it.category }.distinct()

    /** Guarda nombre, dirección y categoría de una fuente (Perfil › Fuentes). */
    fun updateFeed(feedId: String, title: String, url: String, category: String) {
        if (_uiState.value.feeds.none { it.id == feedId }) return
        val resolved = FeedCategories.resolve(category, existingCategories())
        viewModelScope.launch {
            repository.updateFeed(feedId, title, url, resolved)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.feed_saved_msg)) }
        }
    }

    /**
     * Crea ([original] null) o edita una categoría con su nombre y sus fuentes. Si el nombre
     * coincide con otra categoría (sin mirar mayúsculas), se juntan.
     */
    fun saveCategory(original: String?, name: String, feedIds: Set<String>) {
        val others = existingCategories().filterNot { it == original }
        val resolved = FeedCategories.resolve(name, others)
        if (original == null && feedIds.isEmpty()) return
        val prefs = preferences.state.value
        if (original != null && original != resolved) {
            preferences.setCategoryOrder(FeedCategories.renamed(_uiState.value.categories, original, resolved))
        } else if (original == null && resolved !in prefs.categoryOrder) {
            preferences.setCategoryOrder(_uiState.value.categories + resolved)
        }
        _uiState.update { state ->
            if (original != null && state.selectedCategory == original) state.copy(selectedCategory = resolved) else state
        }
        viewModelScope.launch {
            repository.saveCategory(original, resolved, feedIds)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.category_saved_msg, resolved)) }
        }
    }

    /** Borra una categoría: sus fuentes pasan a «General» o se eliminan, según [deleteFeeds]. */
    fun deleteCategory(name: String, deleteFeeds: Boolean) {
        preferences.setCategoryOrder(_uiState.value.categories.filterNot { it == name })
        _uiState.update { state ->
            if (state.selectedCategory == name) state.copy(selectedCategory = null) else state
        }
        viewModelScope.launch {
            repository.deleteCategory(name, deleteFeeds)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.category_deleted_msg, name)) }
        }
    }

    /** Sube (−1) o baja (+1) una categoría en la fila de Artículos. */
    fun moveCategory(name: String, delta: Int) {
        preferences.setCategoryOrder(FeedCategories.moved(_uiState.value.categories, name, delta))
    }

    fun importOpml(xml: String) {
        viewModelScope.launch {
            val count = runCatching { repository.importOpml(xml) }.getOrDefault(0)
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.opml_imported_msg, count)) }
            if (count > 0) syncNow()
        }
    }

    fun importOpmlFromUri(uri: Uri) {
        viewModelScope.launch {
            val xml = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (!xml.isNullOrBlank()) {
                importOpml(xml)
            } else {
                _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.opml_read_error)) }
            }
        }
    }

    fun exportOpml(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val xml = repository.exportOpml()
            onResult(xml)
        }
    }

    /** Artículos con la marca de leído en camino, para no apuntarlos dos veces. */
    private val pendingRead = mutableSetOf<String>()

    /**
     * Marca el artículo como leído un momento después (1.37.0). Escribirlo hace que Room vuelva a leer
     * la lista entera y que se repinten Portada y Artículos: al instante, eso caía justo en medio de la
     * animación de abrir o de pasar de artículo.
     */
    fun markArticleRead(article: ArticleEntity) {
        if (article.isRead || !pendingRead.add(article.id)) return
        viewModelScope.launch {
            try {
                // 1.17.0: para el informe semanal (la tabla de artículos no guarda cuándo se leyó).
                withContext(Dispatchers.IO) {
                    dev.cpsaul.noticias.digest.ReadingLog.record(appContext, article.id, article.feedId)
                }
                kotlinx.coroutines.delay(MARK_READ_DELAY_MS)
                repository.markRead(article.id, true)
            } finally {
                pendingRead.remove(article.id)
            }
        }
    }

    fun toggleArticleRead(article: ArticleEntity) {
        viewModelScope.launch {
            repository.markRead(article.id, !article.isRead)
        }
    }

    fun toggleBookmark(article: ArticleEntity) {
        viewModelScope.launch {
            repository.toggleBookmark(article)
        }
    }

    /** Mete o saca [article] de la lista [listId]. */
    fun toggleInReadingList(listId: String, article: ArticleEntity) {
        val inList = article.id in _uiState.value.readingListItems[listId].orEmpty()
        viewModelScope.launch {
            if (inList) {
                readingListDao.removeReadingListItem(listId, article.id)
            } else {
                if (listId == dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER) {
                    readingListDao.insertReadingList(dev.cpsaul.noticias.data.local.ReadingLists.readLater())
                }
                readingListDao.addReadingListItem(
                    dev.cpsaul.noticias.data.local.ReadingListItemEntity(listId, article.id, System.currentTimeMillis())
                )
            }
        }
    }

    /** Lista nueva por tema; si llega [article], entra en ella. */
    fun createReadingList(name: String, article: ArticleEntity? = null) {
        val clean = dev.cpsaul.noticias.domain.engine.FeedCategories.clean(name).take(40)
        if (clean.isBlank()) return
        viewModelScope.launch {
            val existing = _uiState.value.readingLists.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            val id = existing?.id ?: "lista-" + java.util.UUID.randomUUID().toString().take(8)
            if (existing == null) {
                readingListDao.insertReadingList(
                    dev.cpsaul.noticias.data.local.ReadingListEntity(id, clean, System.currentTimeMillis())
                )
            }
            if (article != null) {
                readingListDao.addReadingListItem(
                    dev.cpsaul.noticias.data.local.ReadingListItemEntity(id, article.id, System.currentTimeMillis())
                )
            }
        }
    }

    fun renameReadingList(listId: String, name: String) {
        val clean = dev.cpsaul.noticias.domain.engine.FeedCategories.clean(name).take(40)
        if (clean.isBlank() || listId == dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER) return
        viewModelScope.launch { readingListDao.renameReadingList(listId, clean) }
    }

    /** Borra la lista (no sus artículos). «Leer luego» no se borra. */
    fun deleteReadingList(listId: String) {
        viewModelScope.launch { readingListDao.deleteReadingList(listId) }
    }

    fun deleteArticle(article: ArticleEntity) {
        viewModelScope.launch {
            repository.deleteArticle(article.id)
        }
    }

    /**
     * Issue #3 (§7 Estándar AiHub): cancelación inmediata y segura de la tarea de IA en curso.
     */
    fun cancelActiveAiTask(articleId: String, cancelledMessage: String) {
        activeAiJob?.cancel()
        activeAiJob = null
        updateArticleAi(articleId) {
            it.copy(isLoading = false, isTranslating = false, statusMessage = cancelledMessage)
        }
        _uiState.update { it.copy(snackbarMessage = cancelledMessage) }
    }

    fun summarizeArticle(article: ArticleEntity) {
        launchCancellableAiTask(article.id) {
            when (val res = repository.summarizeArticle(article)) {
                is AIResult.Success -> updateArticleAi(article.id) {
                    val grounded = res.data
                    if (grounded.rejected) {
                        it.copy(isLoading = false, statusMessage = appContext.getString(R.string.ai_grounding_rejected))
                    } else {
                        it.copy(
                            isLoading = false,
                            summaryText = grounded.text,
                            summaryOrigin = res.executedOn,
                            statusMessage = joinNotes(groundingRemovedNote(grounded.removedLines), injectionNote(article))
                        )
                    }
                }
                is AIResult.Error -> updateArticleAi(article.id) {
                    it.copy(isLoading = false, statusMessage = formatAiError(res.exception))
                }
            }
        }
    }

    fun runQuickAction(article: ArticleEntity, action: ActionKind) {
        if (action == ActionKind.TRANSLATE) {
            translateArticle(article)
            return
        }
        // 1.8.1: una pieza de un medio satírico no se verifica ni se explica como si fuera real, y en un texto
        // de opinión no se marcan frases sueltas: se dice por qué, sin llamar a la IA.
        val kind = dev.cpsaul.noticias.ai.PieceKindDetector.detect(article)
        val skipReason = when {
            kind == dev.cpsaul.noticias.ai.PieceKind.SATIRE && action == ActionKind.SOURCE_AUDIT -> R.string.notes_satire
            kind == dev.cpsaul.noticias.ai.PieceKind.SATIRE && action == ActionKind.BACKGROUND_CONTEXT -> R.string.context_satire
            kind == dev.cpsaul.noticias.ai.PieceKind.OPINION && action == ActionKind.SOURCE_AUDIT -> R.string.notes_opinion_piece
            else -> null
        }
        if (skipReason != null) {
            updateArticleAi(article.id) { it.copy(isLoading = false, statusMessage = appContext.getString(skipReason)) }
            return
        }
        launchCancellableAiTask(article.id) {
            when (val res = repository.runQuickAction(article, action)) {
                is AIResult.Success -> if (action == ActionKind.BACKGROUND_CONTEXT) {
                    showQuickContext(article, res.data, res.executedOn)
                } else if (action == ActionKind.SOURCE_AUDIT) {
                    showDebatablePoints(article, res.data)
                } else updateArticleAi(article.id) {
                    it.copy(
                        isLoading = false,
                        quickActionText = dev.cpsaul.noticias.ai.AiOpinionLabeler.labelQuickAction(action, res.data),
                        quickActionOrigin = res.executedOn,
                        statusMessage = null
                    )
                }
                is AIResult.Error -> updateArticleAi(article.id) {
                    it.copy(isLoading = false, statusMessage = formatAiError(res.exception))
                }
            }
        }
    }

    /**
     * «Preguntar» (1.12.0): pregunta abierta sobre la noticia. La respuesta solo se enseña si la app
     * la comprueba en el texto ([dev.cpsaul.noticias.ai.ArticleQuestions]); si el artículo no lo dice, se dice.
     */
    fun askArticle(article: ArticleEntity, rawQuestion: String) {
        val question = dev.cpsaul.noticias.ai.ArticleQuestions.cleanQuestion(rawQuestion)
        if (question.length < 2) return
        val previous = dev.cpsaul.noticias.ai.ArticleQuestions.contextFrom(
            _uiState.value.articleAiStates[article.id]?.askTurns.orEmpty()
        )
        launchCancellableAiTask(article.id) {
            updateArticleAi(article.id) { it.copy(askPending = question, askError = null) }
            try {
                when (val res = repository.askArticle(article, question, previous)) {
                    is AIResult.Success -> {
                        val turn = dev.cpsaul.noticias.ai.ArticleQuestions.parse(
                            rawResponse = res.data,
                            question = question,
                            articleText = "${article.title}\n${article.contentMarkdown}",
                            outputLanguage = repository.aiOutputLanguage(),
                            sourceLanguage = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
                        ) ?: dev.cpsaul.noticias.ai.AskTurn(question, dev.cpsaul.noticias.ai.AskStatus.UNUSABLE)
                        val outside = preferences.state.value.askOutside
                        updateArticleAi(article.id) {
                            it.copy(
                                // Con «Buscar también fuera» el botón de IA sigue girando hasta la segunda respuesta.
                                isLoading = outside,
                                askOutsidePending = outside,
                                askPending = null,
                                askTurns = (it.askTurns + turn.copy(origin = res.executedOn))
                                    .takeLast(dev.cpsaul.noticias.ai.ArticleQuestions.MAX_TURNS),
                                statusMessage = injectionNote(article)
                            )
                        }
                        if (outside) askOutside(article, question, previous)
                    }
                    is AIResult.Error -> updateArticleAi(article.id) {
                        // El error sale en el cuadro «Preguntar», que es donde se mira, con la fuente que falló.
                        it.copy(isLoading = false, askPending = null, askError = formatAiError(res.exception, "Preguntar"))
                    }
                }
            } finally {
                // Si se paró o falló a medias, no se queda «Buscando fuera…». Otra pregunta ya puso lo suyo.
                if (activeAiJob === kotlin.coroutines.coroutineContext[Job] || activeAiArticleId != article.id || activeAiJob == null) {
                    updateArticleAi(article.id) { it.copy(askOutsidePending = false) }
                }
                updateArticleAi(article.id) { if (it.askPending == question) it.copy(askPending = null) else it }
            }
        }
    }

    /** Segunda parte de «Preguntar» con «Buscar también fuera»: su respuesta va aparte, en la misma pregunta. */
    private suspend fun askOutside(
        article: ArticleEntity,
        question: String,
        previous: List<dev.cpsaul.noticias.ai.AskContext>
    ) {
        val web = when (val res = repository.askOutside(article, question, previous)) {
            is AIResult.Success -> res.data
            is AIResult.Error -> dev.cpsaul.noticias.ai.WebAnswer(
                dev.cpsaul.noticias.ai.WebAskStatus.FAILED,
                error = formatAiError(res.exception, "Buscar también fuera")
            )
        }
        updateArticleAi(article.id) {
            val last = it.askTurns.lastOrNull()
            val turns = if (last?.question == question) it.askTurns.dropLast(1) + last.copy(web = web) else it.askTurns
            it.copy(isLoading = false, askOutsidePending = false, askTurns = turns)
        }
    }

    fun setAskOutside(enabled: Boolean) = preferences.setAskOutside(enabled)

    fun requestAskPanel(articleId: String, open: Boolean) {
        updateArticleAi(articleId) { it.copy(askPanelRequest = open) }
    }

    fun setAskPanelOpen(articleId: String, open: Boolean) {
        if (_uiState.value.articleAiStates[articleId]?.askPanelOpen == open) return
        updateArticleAi(articleId) { it.copy(askPanelOpen = open) }
    }

    fun consumeAskPanelRequest(articleId: String) {
        updateArticleAi(articleId) { it.copy(askPanelRequest = null) }
    }

    /**
     * Puntos discutibles (1.8.0): solo las frases que están literales en el artículo, con un tipo de
     * la lista. El lector las pone como nota bajo su párrafo; si no hay ninguna, se dice.
     */
    private fun showDebatablePoints(article: ArticleEntity, raw: String) {
        val points = dev.cpsaul.noticias.ai.DebatablePointsParser.parse(
            rawResponse = raw,
            articleText = "${article.title}\n${article.contentMarkdown}",
            outputLanguage = repository.aiOutputLanguage(),
            sourceLanguage = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        )
        updateArticleAi(article.id) {
            when {
                points == null -> it.copy(isLoading = false, statusMessage = appContext.getString(R.string.notes_unusable))
                points.points.isEmpty() && points.dropped == 0 ->
                    it.copy(isLoading = false, debatablePoints = points, statusMessage = appContext.getString(R.string.notes_none))
                points.points.isEmpty() && points.unknownKinds > 0 ->
                    it.copy(isLoading = false, statusMessage = appContext.getString(R.string.notes_unknown_type))
                points.points.isEmpty() -> it.copy(isLoading = false, statusMessage = appContext.getString(R.string.notes_unusable))
                else -> it.copy(
                    isLoading = false,
                    debatablePoints = points,
                    statusMessage = joinNotes(groundingRemovedNote(points.dropped), injectionNote(article))
                )
            }
        }
    }

    /**
     * Contexto rápido (1.8.0, P0): solo los puntos con su cita literal en el artículo y sin datos
     * nuevos. Si no queda ninguno, se dice por qué en lugar de enseñar algo sin comprobar.
     */
    private fun showQuickContext(article: ArticleEntity, raw: String, origin: ExecutionTarget) {
        val articleText = "${article.title}\n${article.contentMarkdown}"
        val context = dev.cpsaul.noticias.ai.QuickContextBuilder.parse(
            rawResponse = raw,
            articleText = articleText,
            outputLanguage = repository.aiOutputLanguage(),
            sourceLanguage = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        )
        updateArticleAi(article.id) {
            when {
                context == null -> it.copy(isLoading = false, statusMessage = appContext.getString(R.string.context_unusable_answer))
                context.points.isEmpty() && context.dropped == 0 ->
                    it.copy(isLoading = false, statusMessage = appContext.getString(R.string.context_none_in_text))
                context.points.isEmpty() -> it.copy(isLoading = false, statusMessage = appContext.getString(R.string.context_unusable_answer))
                else -> it.copy(
                    isLoading = false,
                    quickActionText = dev.cpsaul.noticias.ai.QuickContextBuilder.format(context) + "\n\n" +
                        appContext.getString(R.string.context_footer),
                    quickActionOrigin = origin,
                    statusMessage = joinNotes(groundingRemovedNote(context.dropped), injectionNote(article))
                )
            }
        }
    }

    /**
     * Traduce el artículo entero y lo pone en el lector en lugar del original (no en una tarjeta aparte).
     * Traduce DeepL; sin conexión o con su cupo agotado, ML Kit de Google en el móvil (1.38.0), siempre con
     * su nombre en el botón y en la traducción. [translator] es lo que eligió el usuario con un botón; sin
     * él, un artículo ya traducido se enseña tal cual.
     */
    fun translateArticle(article: ArticleEntity, translator: dev.cpsaul.noticias.ai.ArticleTranslator? = null) {
        stopAudioIfLoaded(article.id)
        val current = _uiState.value.articleAiStates[article.id]
        if (translator == null && current?.translatedBody != null && current.translationComplete) {
            updateArticleAi(article.id) { it.copy(showTranslation = true, statusMessage = null, translationOffer = null) }
            return
        }
        // Si el artículo ya está en el idioma del móvil no hay nada que traducir: se avisa sin llamar a nadie.
        val targetLang = repository.aiOutputLanguage()
        val articleLang = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        if (articleLang == targetLang) {
            updateArticleAi(article.id) {
                it.copy(statusMessage = appContext.getString(R.string.translation_already_in_language), translationOffer = null)
            }
            return
        }
        // 1.13.2: sin los menús de la web, que no hace falta traducir (ni gastar cupo de DeepL en ellos).
        val blocks = dev.cpsaul.noticias.ai.ArticleTranslationBlocks.split(
            dev.cpsaul.noticias.domain.engine.PageChromeFilter.clean(article.contentMarkdown)
        )
        // 1.25.0: titular y cuerpo van juntos, así el artículo nunca queda a medias.
        val hasTitle = article.title.isNotBlank()
        val inputs = (if (hasTitle) listOf(article.title) else emptyList()) + blocks.filter { it.translatable }.map { it.text }
        val chosen = translator ?: _uiState.value.defaultTranslator
        updateArticleAi(article.id) { it.copy(isTranslating = true, statusMessage = null, translationOffer = null) }
        launchCancellableAiTask(article.id) {
            try {
                if (chosen == dev.cpsaul.noticias.ai.ArticleTranslator.DEEPL) {
                    translateWithDeepL(article.id, blocks, inputs, hasTitle)
                } else {
                    translateWithGoogle(article.id, blocks, inputs, hasTitle, articleLang, targetLang)
                }
            } finally {
                updateArticleAi(article.id) { it.copy(isTranslating = false) }
            }
        }
    }

    /**
     * 1.13.0: con la clave del usuario y sin pasar a la IA si falla. 1.13.1: lo que devuelve DeepL se enseña
     * entero, sin la comprobación de la IA generativa (ver DeepLArticleTranslator).
     */
    private suspend fun translateWithDeepL(
        articleId: String,
        blocks: List<dev.cpsaul.noticias.ai.ArticleTranslationBlocks.Block>,
        inputs: List<String>,
        hasTitle: Boolean
    ) {
        when (val res = repository.translateBlocksWithDeepL(articleId, inputs)) {
            is dev.cpsaul.noticias.ai.DeepLResult.Failure -> onDeepLTranslationFailed(articleId, res.error, res.httpCode)
            is dev.cpsaul.noticias.ai.DeepLResult.Success -> {
                // Uso del mes: si pasa del 80 % del límite, se avisa junto a la traducción. 1.25.0: ya no se
                // pregunta a DeepL tras cada artículo; se suma lo enviado y se consulta como mucho una vez al día.
                val usage = deepLUsageAfter(res.data.charsSent)
                showTranslatedArticle(
                    articleId, blocks, res.data.texts, hasTitle, ExecutionTarget.DEEPL,
                    note = usage?.takeIf { it.nearLimit }?.let { deepLNearLimitMessage(it) }
                )
            }
        }
    }

    private fun onDeepLTranslationFailed(articleId: String, error: dev.cpsaul.noticias.ai.DeepLError, httpCode: Int) {
        // 1.13.3: los fallos de DeepL también van al informe de errores (salvo no tener clave o permiso).
        if (error != dev.cpsaul.noticias.ai.DeepLError.NO_KEY && error != dev.cpsaul.noticias.ai.DeepLError.NO_CONSENT) {
            ErrorLog.record(
                appContext,
                "Traducción con DeepL",
                IllegalStateException("DeepL: $error" + if (httpCode > 0) " (HTTP $httpCode)" else "")
            )
        }
        if (error == dev.cpsaul.noticias.ai.DeepLError.QUOTA_EXCEEDED) preferences.setDeepLQuotaExhausted(true)
        updateArticleAi(articleId) {
            it.copy(
                isLoading = false,
                isTranslating = false,
                statusMessage = deepLErrorMessage(error),
                translationOffer = dev.cpsaul.noticias.ai.TranslationOffer.UseGoogle
                    .takeIf { dev.cpsaul.noticias.ai.TranslatorChoice.offersGoogle(error) }
            )
        }
        if (error == dev.cpsaul.noticias.ai.DeepLError.QUOTA_EXCEEDED) {
            refreshDeepLUsage()
        }
    }

    /** ML Kit en el móvil (1.38.0). Si DeepL ya tradujo antes este artículo, se enseña lo suyo, que es mejor. */
    private suspend fun translateWithGoogle(
        articleId: String,
        blocks: List<dev.cpsaul.noticias.ai.ArticleTranslationBlocks.Block>,
        inputs: List<String>,
        hasTitle: Boolean,
        sourceLang: String,
        targetLang: String
    ) {
        val saved = repository.translateBlocksWithDeepL(articleId, inputs, cacheOnly = true)
        if (saved is dev.cpsaul.noticias.ai.DeepLResult.Success) {
            showTranslatedArticle(articleId, blocks, saved.data.texts, hasTitle, ExecutionTarget.DEEPL, note = null)
            return
        }
        when (val res = repository.translateBlocksOnDevice(articleId, inputs, sourceLang, targetLang)) {
            is dev.cpsaul.noticias.ai.OnDeviceResult.Success -> {
                val state = _uiState.value
                val note = when {
                    state.isOffline -> R.string.google_translation_offline_note
                    state.settings.deepLQuotaExhausted -> R.string.google_translation_quota_note
                    else -> R.string.google_translation_note
                }
                showTranslatedArticle(
                    articleId, blocks, res.texts, hasTitle, ExecutionTarget.GOOGLE_ON_DEVICE, appContext.getString(note)
                )
            }
            is dev.cpsaul.noticias.ai.OnDeviceResult.Failure -> onGoogleTranslationFailed(articleId, res)
        }
    }

    private fun onGoogleTranslationFailed(articleId: String, failure: dev.cpsaul.noticias.ai.OnDeviceResult.Failure) {
        failure.cause?.let { ErrorLog.record(appContext, "Traducción en el móvil", it) }
        val missing = failure.missing
        val canDownload = missing.isNotEmpty() && network.isOnline()
        val message = when (failure.error) {
            dev.cpsaul.noticias.ai.OnDeviceError.UNKNOWN_LANGUAGE -> appContext.getString(R.string.google_err_unknown_language)
            dev.cpsaul.noticias.ai.OnDeviceError.FAILED -> appContext.getString(R.string.google_err_failed)
            dev.cpsaul.noticias.ai.OnDeviceError.MISSING_LANGUAGE -> appContext.getString(
                when {
                    !canDownload -> R.string.google_err_missing_offline
                    network.isMetered() -> R.string.google_err_missing_metered
                    else -> R.string.google_err_missing
                },
                languageNames(missing),
                missing.size * dev.cpsaul.noticias.ai.OnDeviceLanguages.DOWNLOAD_MB
            )
        }
        updateArticleAi(articleId) {
            it.copy(
                isLoading = false,
                isTranslating = false,
                statusMessage = message,
                translationOffer = if (canDownload) dev.cpsaul.noticias.ai.TranslationOffer.Download(missing) else null
            )
        }
    }

    private fun showTranslatedArticle(
        articleId: String,
        blocks: List<dev.cpsaul.noticias.ai.ArticleTranslationBlocks.Block>,
        texts: List<String>,
        hasTitle: Boolean,
        origin: ExecutionTarget,
        note: String?
    ) {
        val title = if (hasTitle) dev.cpsaul.noticias.ai.ArticleTranslationBlocks.cleanTitle(texts.first()) else ""
        val body = dev.cpsaul.noticias.ai.DeepLArticleTranslator.join(
            blocks = blocks,
            indices = blocks.indices.filter { blocks[it].translatable },
            translations = texts.drop(if (hasTitle) 1 else 0)
        )
        updateArticleAi(articleId) {
            it.copy(
                isLoading = false,
                isTranslating = false,
                translatedTitle = title.ifBlank { null },
                translatedBody = body,
                translationOrigin = origin,
                showTranslation = true,
                translationComplete = true,
                statusMessage = note,
                translationOffer = null
            )
        }
    }

    /** El botón que sale junto al aviso de la traducción. */
    fun acceptTranslationOffer(article: ArticleEntity) {
        when (val offer = _uiState.value.articleAiStates[article.id]?.translationOffer) {
            null -> Unit
            dev.cpsaul.noticias.ai.TranslationOffer.UseGoogle ->
                translateArticle(article, dev.cpsaul.noticias.ai.ArticleTranslator.GOOGLE_ON_DEVICE)
            is dev.cpsaul.noticias.ai.TranslationOffer.Download -> {
                updateArticleAi(article.id) { it.copy(translationOffer = null) }
                launchCancellableAiTask(article.id) {
                    // El aviso ya dijo el tamaño y, si toca, que gasta datos: tocar el botón es aceptarlo.
                    val ready = offer.languages.all { downloadLanguage(it, allowMobileData = true) }
                    if (ready) {
                        translateArticle(article, dev.cpsaul.noticias.ai.ArticleTranslator.GOOGLE_ON_DEVICE)
                    } else {
                        updateArticleAi(article.id) {
                            it.copy(
                                isLoading = false,
                                statusMessage = appContext.getString(R.string.google_err_download),
                                translationOffer = offer
                            )
                        }
                    }
                }
            }
        }
    }

    /** Mira qué idiomas hay en el móvil (al abrir Ajustes › Traducción). Lo que se está descargando no se toca. */
    fun refreshTranslationLanguages() {
        viewModelScope.launch {
            val downloaded = try {
                onDeviceTranslator.downloadedLanguages()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Idiomas para traducir en el móvil", e)
                return@launch
            }
            _uiState.update { state ->
                val known = state.translationLanguages
                val offered = dev.cpsaul.noticias.ai.OnDeviceLanguages.offered(repository.aiOutputLanguage())
                state.copy(
                    translationLanguages = offered.associateWith { language ->
                        when {
                            language in downloaded -> dev.cpsaul.noticias.ai.LanguageModelState.READY
                            known[language] == dev.cpsaul.noticias.ai.LanguageModelState.READY || known[language] == null ->
                                dev.cpsaul.noticias.ai.LanguageModelState.NOT_DOWNLOADED
                            else -> known.getValue(language)
                        }
                    }
                )
            }
        }
    }

    /** Descarga desde Ajustes. Con datos móviles, la pantalla ya ha preguntado antes ([allowMobileData]). */
    fun downloadTranslationLanguage(language: String, allowMobileData: Boolean) {
        if (_uiState.value.translationLanguages[language] == dev.cpsaul.noticias.ai.LanguageModelState.DOWNLOADING) return
        if (!network.isOnline()) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.offline_needs_network)) }
            return
        }
        viewModelScope.launch { downloadLanguage(language, allowMobileData) }
    }

    fun deleteTranslationLanguage(language: String) {
        viewModelScope.launch {
            try {
                onDeviceTranslator.delete(language)
                setLanguageState(language, dev.cpsaul.noticias.ai.LanguageModelState.NOT_DOWNLOADED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Borrar idioma del móvil", e)
                _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.google_err_delete)) }
            }
        }
    }

    fun isNetworkMetered(): Boolean = network.isMetered()

    /** true si el idioma queda listo. */
    private suspend fun downloadLanguage(language: String, allowMobileData: Boolean): Boolean {
        setLanguageState(language, dev.cpsaul.noticias.ai.LanguageModelState.DOWNLOADING)
        return try {
            onDeviceTranslator.download(language, allowMobileData)
            setLanguageState(language, dev.cpsaul.noticias.ai.LanguageModelState.READY)
            true
        } catch (e: CancellationException) {
            setLanguageState(language, dev.cpsaul.noticias.ai.LanguageModelState.NOT_DOWNLOADED)
            throw e
        } catch (e: Exception) {
            ErrorLog.record(appContext, "Descargar idioma para traducir", e)
            setLanguageState(language, dev.cpsaul.noticias.ai.LanguageModelState.ERROR)
            false
        }
    }

    private fun setLanguageState(language: String, value: dev.cpsaul.noticias.ai.LanguageModelState) =
        _uiState.update { it.copy(translationLanguages = it.translationLanguages + (language to value)) }

    /** «alemán y español», en el idioma de la app. */
    private fun languageNames(codes: Set<String>): String {
        val locale = appContext.resources.configuration.locales[0]
        return android.icu.text.ListFormatter.getInstance(locale)
            .format(codes.map { java.util.Locale.forLanguageTag(it).getDisplayLanguage(locale) })
    }

    /** Texto del error de DeepL: nombra DeepL y dice qué hacer. */
    private fun deepLErrorMessage(error: dev.cpsaul.noticias.ai.DeepLError): String = appContext.getString(
        when (error) {
            dev.cpsaul.noticias.ai.DeepLError.NO_KEY -> R.string.deepl_err_no_key
            dev.cpsaul.noticias.ai.DeepLError.NO_CONSENT -> R.string.deepl_err_no_consent
            dev.cpsaul.noticias.ai.DeepLError.BAD_KEY -> R.string.deepl_err_bad_key
            dev.cpsaul.noticias.ai.DeepLError.QUOTA_EXCEEDED -> R.string.deepl_err_quota
            dev.cpsaul.noticias.ai.DeepLError.TOO_MANY_REQUESTS -> R.string.deepl_err_busy
            dev.cpsaul.noticias.ai.DeepLError.NETWORK -> R.string.deepl_err_network
            dev.cpsaul.noticias.ai.DeepLError.BAD_REQUEST,
            dev.cpsaul.noticias.ai.DeepLError.SERVER,
            dev.cpsaul.noticias.ai.DeepLError.BAD_RESPONSE -> R.string.deepl_err_server
        }
    )

    private fun deepLNearLimitMessage(usage: dev.cpsaul.noticias.ai.DeepLUsage): String {
        val locale = appContext.resources.configuration.locales[0]
        val nf = java.text.NumberFormat.getIntegerInstance(locale)
        return appContext.getString(
            R.string.deepl_near_limit,
            (usage.fraction * 100).toInt().coerceAtMost(100),
            nf.format(usage.limit)
        )
    }

    /** Guarda (o quita, con texto vacío) la clave de DeepL y pide el uso del mes. */
    fun setDeepLApiKey(key: String, consentAccepted: Boolean) {
        if (consentAccepted) preferences.setDeepLConsentAccepted(true)
        preferences.setDeepLApiKey(key)
        // Otra clave es otro cupo.
        preferences.setDeepLQuotaExhausted(false)
        _uiState.update { it.copy(deepLUsage = null) }
        refreshDeepLUsage()
    }

    /** Cuándo se pidió a DeepL el uso del mes por última vez (0 = nunca en esta sesión). */
    private var deepLUsageCheckedAt = 0L

    /**
     * Uso del mes tras mandar [charsSent] caracteres: si se pidió a DeepL hace menos de un día, se suma
     * a lo que ya se sabe; si no, se pide (1.25.0: antes se pedía tras cada traducción).
     */
    private suspend fun deepLUsageAfter(charsSent: Int): dev.cpsaul.noticias.ai.DeepLUsage? {
        val known = _uiState.value.deepLUsage
        val now = System.currentTimeMillis()
        if (known != null && now - deepLUsageCheckedAt < DEEPL_USAGE_MAX_AGE_MS) {
            if (charsSent == 0) return known
            val estimated = known.copy(characterCount = known.characterCount + charsSent)
            _uiState.update { it.copy(deepLUsage = estimated) }
            return estimated
        }
        if (charsSent == 0 && known != null) return known
        val fetched = (repository.deepLUsage() as? dev.cpsaul.noticias.ai.DeepLResult.Success)?.data
        if (fetched != null) {
            deepLUsageCheckedAt = now
            clearQuotaIfRenewed(fetched)
            _uiState.update { it.copy(deepLUsage = fetched) }
        }
        return fetched
    }

    /**
     * Con el cupo agotado, mira como mucho una vez al día si se ha renovado: el plan gratis no dice cuándo
     * (1.38.0). En cuanto se renueva, el lector vuelve a traducir con DeepL.
     */
    private fun recheckDeepLQuota() {
        if (!preferences.state.value.deepLQuotaExhausted) return
        val now = System.currentTimeMillis()
        if (now - preferences.deepLQuotaCheckedAt < DEEPL_USAGE_MAX_AGE_MS) return
        preferences.deepLQuotaCheckedAt = now
        refreshDeepLUsage()
    }

    private fun clearQuotaIfRenewed(usage: dev.cpsaul.noticias.ai.DeepLUsage) {
        if (preferences.state.value.deepLQuotaExhausted && dev.cpsaul.noticias.ai.TranslatorChoice.quotaRenewed(usage)) {
            preferences.setDeepLQuotaExhausted(false)
        }
    }

    /** Pide a DeepL los caracteres usados este mes (para Ajustes y el aviso del límite). */
    fun refreshDeepLUsage() {
        viewModelScope.launch {
            when (val res = repository.deepLUsage()) {
                is dev.cpsaul.noticias.ai.DeepLResult.Success -> {
                    deepLUsageCheckedAt = System.currentTimeMillis()
                    clearQuotaIfRenewed(res.data)
                    _uiState.update { it.copy(deepLUsage = res.data) }
                }
                is dev.cpsaul.noticias.ai.DeepLResult.Failure -> if (res.error == dev.cpsaul.noticias.ai.DeepLError.BAD_KEY) {
                    _uiState.update { it.copy(deepLUsage = null, snackbarMessage = appContext.getString(R.string.deepl_err_bad_key)) }
                }
                null -> _uiState.update { it.copy(deepLUsage = null) }
            }
        }
    }

    /** Vuelve al texto original del artículo (la traducción se queda guardada para volver a ella). */
    fun showOriginalText(articleId: String) {
        stopAudioIfLoaded(articleId)
        updateArticleAi(articleId) { it.copy(showTranslation = false) }
    }

    /**
     * Contraste de fuentes: tus fuentes guardadas del mismo suceso y, además, otros medios que se
     * buscan en internet en ese momento (Google News; pedido por Saúl el 8 de diciembre). Cada medio
     * es un artículo real con su enlace, y cada cita se comprueba en su texto.
     */
    /**
     * Cronología y cobertura del artículo abierto (1.15.0), sin IA. Fuera quedan las recetas y la
     * opinión (salvo el propio artículo): se compara cómo se cuenta una noticia.
     */
    suspend fun storyContextFor(article: ArticleEntity): dev.cpsaul.noticias.domain.engine.StoryContext =
        withContext(Dispatchers.Default) {
            val state = _uiState.value
            val feedTitles = state.feeds.associate { it.id to it.title }
            val recipeFeedIds = state.feeds
                .filter { RecipeFeeds.isRecipeFeed(it.category, it.url, FeedCatalog.recipeSourceUrls) }
                .map { it.id }.toSet()
            if (article.feedId in recipeFeedIds) return@withContext dev.cpsaul.noticias.domain.engine.StoryContext.EMPTY
            val pool = state.articles.filter { it.feedId !in recipeFeedIds }
            dev.cpsaul.noticias.domain.engine.StoryThreads.contextFor(
                current = article,
                articles = pool,
                outletOf = { a ->
                    dev.cpsaul.noticias.ai.SourceContrastBuilder.outletKey(a, feedTitles[a.feedId] ?: a.author ?: a.feedId)
                },
                excludeIds = state.opinionArticleIds - article.id
            )
        }

    fun analyzeContrast(article: ArticleEntity) {
        val feedTitles = _uiState.value.feeds.associate { it.id to it.title }
        val sourceNameOf: (ArticleEntity) -> String = { feedTitles[it.feedId] ?: it.author ?: it.feedId }
        val cluster = _uiState.value.clusters.firstOrNull { c -> c.articles.any { it.id == article.id } }
        launchCancellableAiTask(article.id) {
            // 1.15.0: también los medios de «Cómo lo cuentan», que miran todo el archivo y no solo
            // los artículos agrupados de la Portada.
            val local = (cluster?.articles.orEmpty() + storyContextFor(article).coverage).distinctBy { it.id }
                .map { fullArticle(it) }
            val saved = dev.cpsaul.noticias.ai.SourceContrastBuilder.selectSources(article, local, sourceNameOf)
            val excluded = saved.map { dev.cpsaul.noticias.ai.SourceContrastBuilder.outletKey(it.article, it.sourceName) }.toSet()
            val web = try {
                Result.success(repository.findWebOutlets(article, excluded))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            val webArticles = web.getOrDefault(emptyList())
            val candidates = dev.cpsaul.noticias.ai.SourceContrastBuilder.selectSources(
                current = article,
                group = local + webArticles,
                sourceNameOf = sourceNameOf
            )
            if (!dev.cpsaul.noticias.ai.SourceContrastBuilder.hasEnoughSources(candidates)) {
                updateArticleAi(article.id) {
                    it.copy(
                        isLoading = false,
                        contrast = null,
                        statusMessage = appContext.getString(
                            if (web.isFailure) R.string.contrast_not_enough_sources_offline else R.string.contrast_not_enough_sources,
                            sourceNameOf(article)
                        )
                    )
                }
                return@launchCancellableAiTask
            }
            val items = dev.cpsaul.noticias.ai.SourceContrastBuilder.toPromptItems(candidates)
            when (val res = repository.contrastSources(cluster?.clusterId ?: article.id, items)) {
                is AIResult.Success -> {
                    val contrast = dev.cpsaul.noticias.ai.SourceContrastBuilder.parse(res.data, candidates, repository.aiOutputLanguage())?.copy(
                        webCount = candidates.count { dev.cpsaul.noticias.data.remote.WebNewsSearch.isWebArticle(it.article) },
                        webFailed = web.isFailure,
                        webCountries = candidates.mapNotNull { dev.cpsaul.noticias.data.remote.WebNewsSearch.scopeOf(it.article)?.first }.distinct(),
                        homeCountry = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
                            .let { lang -> if (lang == "unknown") repository.aiOutputLanguage() else lang }
                            .let { lang -> dev.cpsaul.noticias.data.remote.WebNewsSearch.scopesFor(lang).first().gl }
                    )
                    updateArticleAi(article.id) {
                        it.copy(
                            isLoading = false,
                            contrast = contrast,
                            statusMessage = if (contrast == null) appContext.getString(R.string.contrast_unusable_answer) else null
                        )
                    }
                }
                is AIResult.Error -> updateArticleAi(article.id) {
                    it.copy(
                        isLoading = false,
                        statusMessage = dev.cpsaul.noticias.ai.SourceContrastBuilder.unavailableMessage(res.exception)
                    )
                }
            }
        }
    }

    fun verifyArticle(article: ArticleEntity, languageCode: String) {
        viewModelScope.launch {
            updateArticleFactCheck(article.id) { it.copy(isChecking = true) }
            try {
                val matches = repository.verifyArticle(
                    article = article,
                    config = preferences.state.value.factCheckConfig,
                    languageCode = languageCode
                )
                updateArticleFactCheck(article.id) {
                    it.copy(isChecking = false, matches = matches, checkedOnce = true)
                }
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Verificación de noticias", e)
                updateArticleFactCheck(article.id) { it.copy(isChecking = false, checkedOnce = true) }
            }
        }
    }

    /** «Verificar › Verificadores» desde el botón de IA fijo: consulta y pide al lector abrir la hoja. */
    fun openFactCheckers(article: ArticleEntity, languageCode: String) {
        updateArticleFactCheck(article.id) { it.copy(sheetRequested = true) }
        recheckWithFactCheckers(article, languageCode)
    }

    /** «Verificar › Cómo está hecho» desde el botón de IA fijo: sin red ni IA, solo abre la hoja. */
    fun openTextReport(articleId: String) {
        updateArticleFactCheck(articleId) { it.copy(textReportRequested = true) }
    }

    /** Pide la página del medio ahora; un segundo toque mientras comprueba no hace nada. */
    fun checkOriginalPage(article: ArticleEntity) {
        if (_uiState.value.articleFactCheckStates[article.id]?.isCheckingPage == true) return
        updateArticleFactCheck(article.id) { it.copy(isCheckingPage = true) }
        viewModelScope.launch {
            try {
                val result = repository.checkOriginalPage(article)
                updateArticleFactCheck(article.id) { it.copy(isCheckingPage = false, pageCheck = result) }
            } catch (e: CancellationException) {
                updateArticleFactCheck(article.id) { it.copy(isCheckingPage = false) }
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Comprobar la página original", e)
                updateArticleFactCheck(article.id) { it.copy(isCheckingPage = false) }
            }
        }
    }

    fun consumeTextReportRequest(articleId: String) {
        updateArticleFactCheck(articleId) { it.copy(textReportRequested = false) }
    }

    fun consumeFactCheckSheetRequest(articleId: String) {
        updateArticleFactCheck(articleId) { it.copy(sheetRequested = false) }
    }

    /** Recontrasta la noticia con los verificadores ahora mismo; un segundo toque mientras busca no hace nada. */
    fun recheckWithFactCheckers(article: ArticleEntity, languageCode: String) {
        if (_uiState.value.articleFactCheckStates[article.id]?.isRechecking == true) return
        updateArticleFactCheck(article.id) { it.copy(isRechecking = true) }
        viewModelScope.launch {
            try {
                val result = repository.recheckArticle(article, preferences.state.value.factCheckConfig, languageCode)
                updateArticleFactCheck(article.id) { it.copy(isRechecking = false, recheck = result) }
            } catch (e: CancellationException) {
                updateArticleFactCheck(article.id) { it.copy(isRechecking = false) }
                throw e
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Recontrastar con verificadores", e)
                updateArticleFactCheck(article.id) { it.copy(isRechecking = false) }
                _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.factcheck_recheck_error)) }
            }
        }
    }

    private var signInJob: Job? = null

    fun startChatGptSignIn(onLaunchBrowser: (String) -> Unit) {
        if (_uiState.value.isAuthInProgress) return
        signInJob = viewModelScope.launch {
            _uiState.update { it.copy(isAuthInProgress = true) }
            dev.cpsaul.noticias.auth.ChatGptSignInService.start(appContext)
            try {
                val result = chatGptOAuthManager.signInWithLoopback(
                    page = { dev.cpsaul.noticias.auth.chatGptBrowserPage(appContext, it) },
                    onLaunchBrowser = onLaunchBrowser
                )
                _uiState.update { it.copy(isAuthInProgress = false) }
                when (result) {
                    is ChatGptAuthResult.Success -> {
                        preferences.setAiSourceMode(AiSourceMode.CHATGPT_OAUTH)
                        refreshDiagnosticsAndCloudState()
                        _uiState.update {
                            it.copy(
                                snackbarMessage = result.session.email?.let { mail -> "ChatGPT: $mail" }
                                    ?: appContext.getString(R.string.chatgpt_connected_msg)
                            )
                        }
                        // 2.8.1: el navegador sigue delante, con la página de D'Voile. Los modelos se piden antes de
                        // soltar el servicio: sin él, Android puede cortar la red y no se podrían leer.
                        kotlinx.coroutines.withTimeoutOrNull(MODELS_AFTER_SIGN_IN_MS) { loadChatGptModels() }
                    }
                    is ChatGptAuthResult.Error -> {
                        result.detail?.let { ErrorLog.record(appContext, "Iniciar sesión en ChatGPT", IllegalStateException(it)) }
                        _uiState.update { it.copy(snackbarMessage = result.message) }
                    }
                }
            } finally {
                dev.cpsaul.noticias.auth.ChatGptSignInService.stop()
                _uiState.update { it.copy(isAuthInProgress = false) }
            }
        }
    }

    /** Dejar de esperar al navegador (tocar la rueda en Ajustes). */
    fun cancelChatGptSignIn() {
        signInJob?.cancel()
    }

    fun signOutChatGpt() {
        // La fuente elegida no cambia (2.7.1): pasar a AiHub sin pedirlo rompía «una sola fuente, la que eliges».
        chatGptOAuthManager.signOut()
        _uiState.update { it.copy(chatGptModels = emptyList()) }
        refreshDiagnosticsAndCloudState()
        _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.chatgpt_disconnected_msg)) }
    }

    /** Intent «¿Añadir D'Voile?» de AiHub (emparejamiento); null si AiHub no está instalada. */
    fun aiHubPairIntent(): android.content.Intent? = runCatching { aiHubConnector.pairIntent() }.getOrNull()

    /** Intent para abrir AiHub en la sección «Apps», con D'Voile resaltada. */
    fun aiHubSettingsIntent(): android.content.Intent? = runCatching {
        aiHubConnector.openSettingsIntent(dev.cpsaul.conectoria.contract.Contrato.SECTION_APPS)
            ?: aiHubConnector.openSettingsIntent()
    }.getOrNull()

    fun onAiHubPairResult(accepted: Boolean) {
        refreshDiagnosticsAndCloudState()
        val msg = when {
            accepted -> R.string.aihub_paired_msg
            aiHubConnector.availability.value is NucleoAvailability.NotInstalled -> R.string.aihub_not_installed_msg
            else -> R.string.aihub_pair_cancelled_msg
        }
        _uiState.update { it.copy(snackbarMessage = appContext.getString(msg)) }
    }

    fun setThemeMode(mode: ThemeMode) = preferences.setThemeMode(mode)

    fun setReaderTextScale(scale: Float) = preferences.setReaderTextScale(scale)

    fun rememberSearch(query: String) = preferences.addRecentSearch(query)

    fun clearRecentSearches() = preferences.clearRecentSearches()

    fun setAiSourceMode(mode: AiSourceMode) {
        preferences.setAiSourceMode(mode)
        refreshDiagnosticsAndCloudState()
    }

    fun setChatGptEnabled(enabled: Boolean) {
        preferences.setChatGptEnabled(enabled)
        refreshDiagnosticsAndCloudState()
    }

    fun setChatGptConsentAccepted(accepted: Boolean) {
        preferences.setChatGptConsentAccepted(accepted)
        refreshDiagnosticsAndCloudState()
    }

    /**
     * Pide a OpenAI los modelos que la cuenta puede usar con su plan. Si el elegido no está entre
     * ellos (por ejemplo, un nombre antiguo), se elige el primero disponible.
     */
    fun refreshChatGptModels() {
        viewModelScope.launch { loadChatGptModels() }
    }

    private suspend fun loadChatGptModels() {
        val models = runCatching { chatGptConnector.listModels() }.getOrDefault(emptyList())
        _uiState.update { it.copy(chatGptModels = models) }
        if (models.isNotEmpty() && preferences.state.value.chatGptModel !in models) {
            preferences.setChatGptModel(models.first())
        }
    }

    fun setChatGptModel(model: String) {
        preferences.setChatGptModel(model)
    }

    fun exportArticleMarkdown(article: ArticleEntity): String {
        val feedTitle = _uiState.value.feeds.firstOrNull { it.id == article.feedId }?.title ?: article.feedId
        return dev.cpsaul.noticias.domain.engine.MarkdownExporter.exportArticle(article, feedTitle)
    }

    private var storySummaryJob: Job? = null

    /** Resumen combinado con IA de una historia de la Edición (titulares y entradillas, vía Núcleo IA). */
    fun summarizeStory(story: BriefingStory, force: Boolean = false) {
        val key = story.lead.id
        val current = _uiState.value.storySummaries[key]
        if (!force && (current?.isLoading == true || current?.text != null)) return
        val feedTitles = _uiState.value.feeds.associate { it.id to it.title }
        storySummaryJob?.cancel()
        updateStorySummary(key) { it.copy(isLoading = true, statusMessage = null) }
        storySummaryJob = viewModelScope.launch {
            try {
                val res = repository.summarizeStory(story) { article ->
                    feedTitles[article.feedId] ?: article.author ?: article.feedId
                }
                when (res) {
                    is AIResult.Success -> updateStorySummary(key) {
                        if (res.data.rejected) {
                            StorySummaryState(statusMessage = appContext.getString(R.string.ai_grounding_rejected))
                        } else {
                            StorySummaryState(
                                text = res.data.text,
                                origin = res.executedOn,
                                statusMessage = groundingRemovedNote(res.data.removedLines)
                            )
                        }
                    }
                    is AIResult.Error -> updateStorySummary(key) {
                        it.copy(isLoading = false, statusMessage = formatAiError(res.exception))
                    }
                }
            } catch (_: CancellationException) {
                updateStorySummary(key) { it.copy(isLoading = false) }
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Resumen de historia", e)
                updateStorySummary(key) { it.copy(isLoading = false, statusMessage = e.message) }
            }
        }
    }

    fun compareStory(story: BriefingStory): dev.cpsaul.noticias.domain.engine.ClusterComparison =
        compareCluster(StoryCluster(story.lead.id, story.lead.title, story.articles))

    private fun updateStorySummary(key: String, transform: (StorySummaryState) -> StorySummaryState) {
        _uiState.update { state ->
            val current = state.storySummaries[key] ?: StorySummaryState()
            state.copy(storySummaries = state.storySummaries + (key to transform(current)))
        }
    }

    fun compareCluster(cluster: StoryCluster): dev.cpsaul.noticias.domain.engine.ClusterComparison {
        val feedTitles = _uiState.value.feeds.associate { it.id to it.title }
        return dev.cpsaul.noticias.domain.engine.ClusterComparator.compare(cluster, feedTitles)
    }

    fun verifyArticleQuestion(question: String, article: ArticleEntity): dev.cpsaul.noticias.domain.engine.VerifiedQaResult =
        dev.cpsaul.noticias.domain.engine.VerifiedCitationMatcher.findSupportingParagraph(question, article.contentMarkdown)

    suspend fun previewPurge(maxAgeDays: Int): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - maxAgeDays.coerceAtLeast(1) * 24L * 60L * 60_000L
        database.newsDao().countPurgeCandidates(cutoff)
    }

    fun executePurge(maxAgeDays: Int) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - maxAgeDays.coerceAtLeast(1) * 24L * 60L * 60_000L
            database.newsDao().purgeOldUnreadArticles(cutoff)
        }
    }

    fun buildAllowlistedDiagnosticReport(): String =
        dev.cpsaul.noticias.domain.engine.DiagnosticReportBuilder.buildAllowlistedReport(
            appVersion = dev.cpsaul.noticias.BuildConfig.VERSION_NAME,
            feeds = _uiState.value.feeds,
            articleCount = _uiState.value.articles.size,
            aiSourceMode = _uiState.value.settings.aiSourceMode,
            aiReady = _uiState.value.isAiReady,
            cloudGranted = _uiState.value.cloudAllowedInAiHub
        )

    /** «Se quitaron N líneas con datos que no están en el texto» (P0), o null si no se quitó nada. */
    /** 1.8.1: aviso si el artículo traía frases que daban órdenes a la IA y se quitaron. */
    private fun injectionNote(article: ArticleEntity): String? =
        if (dev.cpsaul.noticias.ai.InjectionFilter.strip(article.contentMarkdown).removed > 0) {
            appContext.getString(R.string.ai_injection_removed)
        } else {
            null
        }

    private fun joinNotes(vararg notes: String?): String? =
        notes.filterNotNull().filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }

    private fun groundingRemovedNote(removed: Int): String? =
        if (removed > 0) appContext.resources.getQuantityString(R.plurals.ai_grounding_removed, removed, removed) else null

    private fun formatAiError(exception: AIException, action: String = "Tarea de IA"): String {
        // Se guarda en Documentos › Errores › DVoile para poder diagnosticar fallos de IA sin cuelgue.
        ErrorLog.record(appContext, action, exception)
        return describeAiError(exception)
    }

    /** Texto para el usuario cuando falla una función de «Aprender»; el detalle técnico va al informe de errores. */
    private fun learningErrorText(e: Exception): String {
        ErrorLog.record(appContext, "Aprender idiomas", e)
        return when (e) {
            is dev.cpsaul.noticias.learning.ai.LinguisticException.Typed ->
                e.reason?.takeIf { it.isNotBlank() }?.let(dev.cpsaul.noticias.ai.AiOpinionLabeler::withoutTechnicalDetail)
                    ?: appContext.getString(R.string.ai_unavailable)
            is dev.cpsaul.noticias.learning.ai.LinguisticException.Disabled ->
                appContext.getString(R.string.learning_ai_disabled)
            is dev.cpsaul.noticias.learning.ai.LinguisticException.Timeout ->
                appContext.getString(R.string.ai_err_timeout, (e.timeoutMs / 1000L).toInt())
            is dev.cpsaul.noticias.learning.ai.LinguisticException.InvalidOutput ->
                appContext.getString(R.string.learning_ai_invalid_output)
            else -> appContext.getString(R.string.ai_unavailable)
        }
    }

    private fun isAiDisabled() = preferences.state.value.aiSourceMode == AiSourceMode.DISABLED

    private fun describeAiError(exception: AIException): String = when (exception) {
        is AIException.CloudPolicyBlocked -> appContext.getString(
            if (isAiDisabled()) R.string.learning_ai_disabled else R.string.ai_err_cloud_blocked
        )
        is AIException.OfflineAndCloudRequired ->
            appContext.getString(R.string.ai_err_offline_cloud)
        is AIException.LocalModelOutOfMemory -> appContext.getString(
            if (isAiDisabled()) R.string.learning_ai_disabled else R.string.ai_err_no_engine
        )
        is AIException.ExecutionTimeout ->
            exception.sourceName?.let { "$it: " }.orEmpty() +
                appContext.getString(R.string.ai_err_timeout, (exception.timeoutMs / 1000L).toInt())
        is AIException.RemoteError -> dev.cpsaul.noticias.ai.AiOpinionLabeler.friendlyRemoteErrorMessage(exception.detail)
    }

    fun updateFactCheckConfig(transform: (FactCheckConfig) -> FactCheckConfig) {
        preferences.updateFactCheckConfig(transform)
    }

    fun setContinuousListening(enabled: Boolean) = preferences.setContinuousListening(enabled)

    /** La lista que recorres en el lector, en su orden. */
    private var readerList: List<String> = emptyList()

    /**
     * La lista desde la que empezaste a escuchar y por dónde va. Se fija al pulsar «Escuchar»: abrir
     * después otro artículo desde otra lista no cambia lo que sonará a continuación (2.1.0).
     */
    @Volatile
    private var listenList: List<String> = emptyList()

    @Volatile
    private var listenAnchor: String? = null

    /** Lo que ya sonó desde la cola, para no repetirlo al volver a la lista. */
    private val playedFromQueue: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun setReaderList(ids: List<String>) {
        readerList = ids
    }

    private fun startListenList(list: List<String>, anchor: String?) {
        listenList = list
        listenAnchor = anchor
        playedFromQueue.clear()
    }

    fun consumeListenAdvance() = _uiState.update { it.copy(listenAdvance = null) }

    /** Añade el artículo al final de la cola o lo quita si ya estaba. */
    fun toggleInListenQueue(articleId: String) {
        val adding = articleId !in _uiState.value.listenQueue
        _uiState.update {
            it.copy(
                listenQueue = dev.cpsaul.noticias.learning.engine.ListenQueue.toggle(it.listenQueue, articleId),
                snackbarMessage = if (adding) appContext.getString(R.string.listen_queue_added) else it.snackbarMessage
            )
        }
    }

    fun moveUpInListenQueue(articleId: String) = _uiState.update {
        it.copy(listenQueue = dev.cpsaul.noticias.learning.engine.ListenQueue.moveUp(it.listenQueue, articleId))
    }

    fun clearListenQueue() = _uiState.update { it.copy(listenQueue = emptyList()) }

    /** Pone ya un artículo de la cola; los demás siguen esperando. */
    fun playFromListenQueue(articleId: String) {
        val article = _uiState.value.articles.firstOrNull { it.id == articleId } ?: return
        _uiState.update { it.copy(listenQueue = it.listenQueue - articleId) }
        playedFromQueue.add(articleId)
        startArticleAudio(article, podcast = true)
    }

    /** «Siguiente artículo» de la barra. */
    fun playNextInListenQueue() {
        advanceListening(audioController.state.value.articleId, continuous = false)
    }

    /** Pausa o sigue lo que esté cargado; sin nada cargado, empieza la cola. */
    fun toggleListening() {
        val playback = audioController.state.value
        when {
            playback.totalItems == 0 -> playNextInListenQueue()
            playback.isPlaying -> audioController.pause()
            else -> audioController.play()
        }
    }

    /** Cierra la barra: para lo que suena y vacía la cola. */
    fun closeListening() {
        clearListenQueue()
        stopArticleAudio()
    }

    /** Pone el siguiente de la cola o, con [continuous], de la lista. Falso si no hay nada más. */
    private fun advanceListening(finishedId: String, continuous: Boolean): Boolean {
        val st = _uiState.value
        val byId = st.articles.associateBy { it.id }
        val step = dev.cpsaul.noticias.learning.engine.ListenQueue.next(
            queue = st.listenQueue,
            list = listenList,
            anchor = listenAnchor,
            continuous = continuous,
            alreadyPlayed = playedFromQueue,
            exists = byId::containsKey
        ) ?: return false
        val next = byId.getValue(step.articleId)
        if (step.fromQueue) playedFromQueue.add(next.id) else listenAnchor = next.id
        _uiState.update { it.copy(listenQueue = step.queue, listenAdvance = ListenAdvance(finishedId, next.id)) }
        viewModelScope.launch { startArticleAudio(next, podcast = true) }
        return true
    }

    /**
     * Al acabar un artículo suena el siguiente de la cola (2.1.0). Sin cola, con «Lectura continua»
     * (1.21.0), el siguiente de la lista; esto último solo con «Escuchar» (pódcast): con karaoke o
     * traducción se para.
     */
    private fun continueListening(finished: PlaybackUiState): Boolean = advanceListening(
        finished.articleId,
        continuous = preferences.state.value.continuousListening && finished.sourceKey == PODCAST_SOURCE
    )

    fun setSaveErrorReports(enabled: Boolean) {
        ErrorLog.isEnabled = enabled
        preferences.setSaveErrorReports(enabled)
    }

    /**
     * 1.13.3: junta los informes de errores en un .txt (sin la clave de DeepL ni tokens) y lo pasa
     * a [onShare] para el menú Compartir de Android.
     */
    fun exportErrorReports(onShare: (java.io.File) -> Unit) {
        viewModelScope.launch {
            val secrets = listOf(preferences.state.value.deepLApiKey)
            val file = withContext(Dispatchers.IO) {
                runCatching { ErrorLog.exportFile(appContext, secrets) }.getOrNull()
            }
            if (file != null) {
                onShare(file)
            } else {
                _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.settings_export_reports_failed)) }
            }
        }
    }

    fun clearErrorReports() {
        ErrorLog.clearReports(appContext)
        _uiState.update { it.copy(savedErrorReportsCount = 0) }
    }

    fun clearCaches() {
        viewModelScope.launch {
            repository.clearCaches()
            _uiState.update {
                it.copy(
                    cacheSizeBytes = 0L,
                    snackbarMessage = appContext.getString(R.string.cache_cleared_msg)
                )
            }
        }
    }

    fun setDisplayName(name: String) = preferences.setDisplayName(name)

    fun setProfilePhotoFromUri(uri: Uri, errorMessage: String) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val scale = 512f / maxOf(info.size.width, info.size.height)
                        if (scale < 1f) {
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt(),
                                (info.size.height * scale).toInt()
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                }.getOrNull()
            }
            if (bytes != null) {
                preferences.setProfilePhoto(bytes)
            } else {
                _uiState.update { it.copy(snackbarMessage = errorMessage) }
            }
        }
    }

    fun removeProfilePhoto() = preferences.setProfilePhoto(null)

    private fun launchCancellableAiTask(articleId: String, block: suspend () -> Unit) {
        activeAiJob?.cancel()
        updateArticleAi(articleId) { it.copy(isLoading = true, statusMessage = null, translationOffer = null) }
        activeAiArticleId = articleId
        activeAiJob = viewModelScope.launch {
            try {
                block()
            } catch (_: CancellationException) {
                // Si otra tarea del mismo artículo ya ocupa su lugar, su giro no se apaga aquí.
                val me = coroutineContext[Job]
                if (activeAiJob === me || activeAiArticleId != articleId || activeAiJob == null) {
                    updateArticleAi(articleId) { it.copy(isLoading = false, isTranslating = false) }
                }
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Tarea de IA", e)
                updateArticleAi(articleId) { it.copy(isLoading = false, statusMessage = e.message) }
            }
        }
    }

    private fun updateArticleAi(articleId: String, transform: (ArticleAiState) -> ArticleAiState) {
        _uiState.update { state ->
            val current = state.articleAiStates[articleId] ?: ArticleAiState()
            state.copy(articleAiStates = state.articleAiStates + (articleId to transform(current)))
        }
    }

    private fun updateArticleFactCheck(articleId: String, transform: (ArticleFactCheckState) -> ArticleFactCheckState) {
        _uiState.update { state ->
            val current = state.articleFactCheckStates[articleId] ?: ArticleFactCheckState()
            state.copy(articleFactCheckStates = state.articleFactCheckStates + (articleId to transform(current)))
        }
    }

    private fun updateArticleLearning(articleId: String, transform: (ArticleLearningState) -> ArticleLearningState) {
        _uiState.update { state ->
            val current = state.articleLearningStates[articleId] ?: ArticleLearningState()
            state.copy(articleLearningStates = state.articleLearningStates + (articleId to transform(current)))
        }
    }

    fun updateLearningPreferences(transform: (dev.cpsaul.noticias.data.local.LearningPreferences) -> dev.cpsaul.noticias.data.local.LearningPreferences) {
        val prevLang = preferences.state.value.learning.targetLanguage
        val prevBimodal = preferences.state.value.learning.bimodalMode
        preferences.updateLearningPreferences(transform)
        dev.cpsaul.noticias.learning.audio.LearningAudioController.preferRegionalVoice =
            preferences.state.value.learning.preferAustrianVoice
        val newLang = preferences.state.value.learning.targetLanguage
        // La traducción al escuchar también se cambia desde Ajustes: el reproductor la aplica en el próximo «Escuchar»
        val newBimodal = preferences.state.value.learning.bimodalMode
        if (newBimodal != prevBimodal) {
            runCatching { BimodalMode.valueOf(newBimodal) }.getOrNull()?.let { audioController.setBimodalMode(it) }
        }
        if (prevLang != newLang) {
            // Lo que quedó a medias era del idioma anterior: no se ofrece seguir con él.
            pausedDictation = null
            pausedGrammar = null
            runCatching { resumeStore.clearAll() }
            publishResume()
            viewModelScope.launch {
                val vocab = learningRepository.getDueReviewItems(newLang)
                _uiState.update { it.copy(dueReviewItems = vocab) }
                refreshLearningStats()
            }
        }
    }

    fun refreshLearningStats() {
        publishResume()
        publishPath()
        viewModelScope.launch {
            val lang = preferences.state.value.learning.targetLanguage
            val summary = learningRepository.getProgressSummary(lang)
            val due = learningRepository.getDueReviewItems(lang, limit = 5)
            val activity = learningRepository.getDailyActivity(lang)
            val marked = learningRepository.wordsToMark(lang)
            val stats = runCatching { learningRepository.statsSummary(lang) }.getOrNull()
            val newWords = runCatching { learningRepository.newWordsToMark(lang) }.getOrDefault(emptySet())
            publishGrammarNotebook()
            val decks = runCatching {
                val categoryOfFeed = database.newsDao().getAllFeeds().associate { it.id to it.category }
                val categoryOfArticle = database.newsDao().getArticleOwners()
                    .mapNotNull { o -> categoryOfFeed[o.feedId]?.let { o.id to it } }
                    .toMap()
                learningRepository.themeDecks(lang, categoryOfArticle)
            }.getOrDefault(emptyList())
            val minutes = runCatching { practiceTimes.minutes() }.getOrDefault(dev.cpsaul.noticias.learning.data.PracticeTimeStore.DEFAULT_MINUTES)
            _uiState.update {
                it.copy(
                    practiceMinutes = minutes,
                    themeDecks = decks,
                    learningNewWords = newWords,
                    learningStats = stats,
                    learningProgress = summary,
                    dueReviewItems = due,
                    learningActivity = activity,
                    learningMarkedWords = marked
                )
            }
        }
    }

    // --- Sección Aprender: el camino de cuatro pasos (1.36.0) ---

    private fun publishPath() {
        val lang = preferences.state.value.learning.targetLanguage
        val progress = runCatching { pathStore.load(today(), lang) }.getOrDefault(dev.cpsaul.noticias.learning.engine.PathProgress())
        val speech = dev.cpsaul.noticias.learning.audio.OnDeviceSpeech(appContext).isAvailable
        _uiState.update { it.copy(pathProgress = progress, pathDay = today(), speechAvailable = speech) }
    }

    /** Práctica terminada: su paso del camino queda hecho hoy, venga de «Empezar» o elegida a mano. */
    fun markPracticeDone(practice: dev.cpsaul.noticias.learning.engine.LearningPractice) =
        updatePath { it.withDone(dev.cpsaul.noticias.learning.engine.PathStep.of(practice)) }

    /** Práctica sin frases ni palabras todavía: hoy el camino sigue por el paso siguiente. */
    fun skipPracticeStep(practice: dev.cpsaul.noticias.learning.engine.LearningPractice) =
        updatePath { it.withSkipped(dev.cpsaul.noticias.learning.engine.PathStep.of(practice)) }

    private fun updatePath(
        change: (dev.cpsaul.noticias.learning.engine.PathProgress) -> dev.cpsaul.noticias.learning.engine.PathProgress
    ) {
        val lang = preferences.state.value.learning.targetLanguage
        val updated = change(pathStore.load(today(), lang))
        pathStore.save(today(), lang, updated)
        _uiState.update { it.copy(pathProgress = updated, pathDay = today()) }
    }

    // --- Sección Aprender: repaso con tarjetas ---

    /** Empieza una ronda corta (como mucho 10 tarjetas); «Otra ronda» vuelve a llamarla. */
    fun startReviewSession() {
        val lang = preferences.state.value.learning.targetLanguage
        _uiState.update { it.copy(reviewSession = ReviewSessionUi(isLoading = true)) }
        viewModelScope.launch {
            // Rondas de 10 (el modo foco se quitó en 1.36.0: la portada ya es un solo camino)
            val items = learningRepository.getReviewSessionItems(
                lang,
                sessionSize = dev.cpsaul.noticias.learning.engine.ReviewSessionPlanner.SESSION_SIZE
            )
            val session = dev.cpsaul.noticias.learning.engine.ReviewSessionState.start(items.map { it.vocab.id })
            val cards = items.associateBy { it.vocab.id }
            val outlook = if (items.isEmpty()) learningRepository.reviewOutlook(lang) else null
            _uiState.update {
                it.copy(
                    reviewSession = ReviewSessionUi(
                        isLoading = false,
                        session = session,
                        cards = cards,
                        previews = previewsFor(session.current?.let(cards::get)),
                        outlook = outlook
                    )
                )
            }
        }
    }

    /** Una ronda con las palabras de un mazo (tema o austriacismos), primero las que tocan antes. */
    fun startDeckReview(deckKey: String) {
        val deck = _uiState.value.themeDecks.firstOrNull { it.key == deckKey } ?: return
        _uiState.update { it.copy(reviewSession = ReviewSessionUi(isLoading = true)) }
        viewModelScope.launch {
            val items = learningRepository.deckReviewItems(
                deck.vocabIds,
                limit = dev.cpsaul.noticias.learning.engine.ReviewSessionPlanner.SESSION_SIZE
            )
            val session = dev.cpsaul.noticias.learning.engine.ReviewSessionState.start(items.map { it.vocab.id })
            val cards = items.associateBy { it.vocab.id }
            _uiState.update {
                it.copy(
                    reviewSession = ReviewSessionUi(
                        isLoading = false,
                        session = session,
                        cards = cards,
                        previews = previewsFor(session.current?.let(cards::get)),
                        outlook = null
                    )
                )
            }
        }
    }

    // --- Sección Aprender: «Formas» (der/die/das y haben/sein, sin IA) ---

    private var formsItems: List<dev.cpsaul.noticias.learning.engine.FormsQuiz.Item> = emptyList()

    private fun formsExercise(index: Int): dev.cpsaul.noticias.learning.engine.GrammarExercise? {
        val item = formsItems.getOrNull(index) ?: return null
        val (point, question) = when (item.kind) {
            FormsKind.ARTICLE -> "Artikel" to R.string.forms_question_article
            FormsKind.AUXILIARY -> "Perfekt" to R.string.forms_question_aux
            FormsKind.PLURAL -> "Plural" to R.string.forms_question_plural
            FormsKind.CASE -> "Kasus" to R.string.forms_question_case
        }
        val rule = item.rule?.let(::formsRuleText)
        return dev.cpsaul.noticias.learning.engine.GrammarExercise(
            sentence = item.sentence,
            focus = item.focus,
            point = point,
            question = appContext.getString(question, item.focus),
            options = item.options,
            correctIndex = item.correctIndex,
            explanation = listOfNotNull(item.answerLine, rule).joinToString("\n")
        )
    }

    /** La regla que explica una respuesta de «Formas», en el idioma de la interfaz (1.24.0). */
    private fun formsRuleText(rule: dev.cpsaul.noticias.learning.engine.FormsQuiz.Rule): String {
        return when (rule.kind) {
            FormsRuleKind.GENDER_SUFFIX -> appContext.getString(R.string.card_gender_hint_always, rule.suffix, rule.article)
            FormsRuleKind.GENDER_SUFFIX_MOSTLY -> appContext.getString(R.string.card_gender_hint_mostly, rule.suffix, rule.article)
            FormsRuleKind.GENDER_SUFFIX_EXCEPTION -> appContext.getString(R.string.card_gender_hint_exception, rule.suffix, rule.article)
            FormsRuleKind.PLURAL_EN -> appContext.getString(R.string.rule_plural_en, rule.suffix)
            FormsRuleKind.PLURAL_NEN -> appContext.getString(R.string.rule_plural_nen)
            FormsRuleKind.PLURAL_NONE -> appContext.getString(R.string.rule_plural_none, rule.suffix)
            FormsRuleKind.PLURAL_FEMININE_E -> appContext.getString(R.string.rule_plural_feminine_e)
            FormsRuleKind.AUX_SEIN -> appContext.getString(R.string.rule_aux_sein)
            FormsRuleKind.AUX_HABEN -> appContext.getString(R.string.rule_aux_haben)
            FormsRuleKind.CASE_TWO_WAY -> appContext.getString(R.string.rule_case_two_way)
        }
    }

    fun startFormsPractice() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.FORMS)
        val lang = preferences.state.value.learning.targetLanguage
        _uiState.update { it.copy(formsPractice = GrammarPracticeUi(isLoading = true)) }
        viewModelScope.launch {
            formsItems = runCatching { learningRepository.formsRound(lang) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    formsPractice = GrammarPracticeUi(
                        isLoading = false,
                        sentences = formsItems.map { item -> item.vocabId to item.sentence },
                        index = 0,
                        exercise = formsExercise(0)
                    )
                )
            }
        }
    }

    fun selectFormsOption(optionIndex: Int) {
        var vocabId: String? = null
        var correct = false
        _uiState.update { state ->
            val ui = state.formsPractice ?: return@update state
            val exercise = ui.exercise ?: return@update state
            if (ui.selectedIndex != null) return@update state
            correct = optionIndex == exercise.correctIndex
            vocabId = ui.sentences.getOrNull(ui.index)?.first
            state.copy(formsPractice = ui.copy(selectedIndex = optionIndex, correctCount = ui.correctCount + if (correct) 1 else 0))
        }
        val id = vocabId ?: return
        // Cuenta para el objetivo y la racha; el calendario de la tarjeta no cambia
        viewModelScope.launch {
            runCatching { learningRepository.recordPracticeResult(id, correct, affectsSchedule = false) }
            refreshLearningStats()
        }
    }

    fun nextFormsExercise() {
        _uiState.update { state ->
            val ui = state.formsPractice ?: return@update state
            val next = ui.index + 1
            state.copy(formsPractice = ui.copy(index = next, selectedIndex = null, exercise = formsExercise(next)))
        }
    }

    fun endFormsPractice() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.FORMS)
        _uiState.update { it.copy(formsPractice = null) }
    }

    // --- «Números al oído» (1.24.0): sin IA; no toca tarjetas ni cuenta para el objetivo ---

    private var numberItems: List<dev.cpsaul.noticias.learning.engine.NumberDrill.Item> = emptyList()

    private fun numberExercise(index: Int): dev.cpsaul.noticias.learning.engine.GrammarExercise? {
        val item = numberItems.getOrNull(index) ?: return null
        val label = item.optionLabels[item.correctIndex]
        return dev.cpsaul.noticias.learning.engine.GrammarExercise(
            sentence = "",
            focus = "",
            point = "",
            question = appContext.getString(R.string.numbers_question),
            options = item.optionLabels,
            correctIndex = item.correctIndex,
            explanation = "$label · ${item.spoken}"
        )
    }

    fun startNumbersPractice() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.NUMBERS)
        val lang = preferences.state.value.learning.targetLanguage
        _uiState.update { it.copy(numbersPractice = GrammarPracticeUi(isLoading = true)) }
        viewModelScope.launch {
            val fromReading = runCatching { learningRepository.numbersFromReading(lang) }.getOrDefault(emptyList())
            numberItems = dev.cpsaul.noticias.learning.engine.NumberDrill.build(fromReading, kotlin.random.Random(System.currentTimeMillis()))
            _uiState.update {
                it.copy(
                    numbersPractice = GrammarPracticeUi(
                        isLoading = false,
                        sentences = numberItems.mapIndexed { i, _ -> "num$i" to "" },
                        index = 0,
                        exercise = numberExercise(0)
                    )
                )
            }
            speakCurrentNumber()
        }
    }

    /** La cifra actual en voz alta, escrita con letras para que la voz la lea como un número alemán. */
    fun speakCurrentNumber(slow: Boolean = false) {
        val ui = _uiState.value.numbersPractice ?: return
        val item = numberItems.getOrNull(ui.index) ?: return
        audioController.speakSingleWord(
            item.spoken,
            "de",
            rateOverride = if (slow) LearningAudioController.SLOW_RATE else null
        )
    }

    fun selectNumberOption(optionIndex: Int) {
        _uiState.update { state ->
            val ui = state.numbersPractice ?: return@update state
            val exercise = ui.exercise ?: return@update state
            if (ui.selectedIndex != null) return@update state
            val correct = optionIndex == exercise.correctIndex
            state.copy(numbersPractice = ui.copy(selectedIndex = optionIndex, correctCount = ui.correctCount + if (correct) 1 else 0))
        }
    }

    fun nextNumberExercise() {
        _uiState.update { state ->
            val ui = state.numbersPractice ?: return@update state
            val next = ui.index + 1
            state.copy(numbersPractice = ui.copy(index = next, selectedIndex = null, exercise = numberExercise(next)))
        }
        speakCurrentNumber()
    }

    fun endNumbersPractice() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.NUMBERS)
        audioController.stop()
        _uiState.update { it.copy(numbersPractice = null) }
    }

    // --- «Ordena la frase» (1.24.0): sin IA; cuenta para el objetivo y la racha, sin tocar el calendario ---

    fun startWordOrderPractice() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.WORD_ORDER)
        val lang = preferences.state.value.learning.targetLanguage
        _uiState.update { it.copy(wordOrder = WordOrderUi(isLoading = true)) }
        viewModelScope.launch {
            val items = runCatching { learningRepository.wordOrderRound(lang) }.getOrDefault(emptyList())
            _uiState.update { it.copy(wordOrder = WordOrderUi(isLoading = false, items = items)) }
        }
    }

    /** Toca un trozo de abajo: pasa a la frase. Toca uno de la frase: vuelve abajo. */
    fun toggleWordOrderPiece(pieceIndex: Int) {
        _uiState.update { state ->
            val ui = state.wordOrder ?: return@update state
            val item = ui.current ?: return@update state
            if (ui.result != null || pieceIndex !in item.pieces.indices) return@update state
            val placed = if (pieceIndex in ui.placed) ui.placed - pieceIndex else ui.placed + pieceIndex
            state.copy(wordOrder = ui.copy(placed = placed))
        }
    }

    fun checkWordOrder() {
        var vocabId: String? = null
        var correct = false
        _uiState.update { state ->
            val ui = state.wordOrder ?: return@update state
            val item = ui.current ?: return@update state
            if (ui.result != null || ui.placed.size != item.pieces.size) return@update state
            correct = item.isCorrect(ui.placed)
            vocabId = item.vocabId
            state.copy(wordOrder = ui.copy(result = correct, correctCount = ui.correctCount + if (correct) 1 else 0))
        }
        val id = vocabId ?: return
        viewModelScope.launch {
            runCatching { learningRepository.recordPracticeResult(id, correct, affectsSchedule = false) }
            refreshLearningStats()
        }
    }

    fun nextWordOrder() {
        _uiState.update { state ->
            val ui = state.wordOrder ?: return@update state
            state.copy(wordOrder = ui.copy(index = ui.index + 1, placed = emptyList(), result = null))
        }
    }

    fun speakWordOrderSentence() {
        val sentence = _uiState.value.wordOrder?.current?.sentence ?: return
        audioController.speakSingleWord(sentence, preferences.state.value.learning.targetLanguage)
    }

    fun endWordOrderPractice() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.WORD_ORDER)
        _uiState.update { it.copy(wordOrder = null) }
    }

    /** «Repasa las palabras que buscaste» al terminar un artículo: una ronda solo con ellas. */
    fun startArticleReview(articleId: String) {
        _uiState.update { it.copy(reviewSession = ReviewSessionUi(isLoading = true)) }
        viewModelScope.launch {
            val items = learningRepository.articleReviewItems(articleId)
            val session = dev.cpsaul.noticias.learning.engine.ReviewSessionState.start(items.map { it.vocab.id })
            val cards = items.associateBy { it.vocab.id }
            _uiState.update {
                it.copy(
                    reviewSession = ReviewSessionUi(
                        isLoading = false,
                        session = session,
                        cards = cards,
                        previews = previewsFor(session.current?.let(cards::get)),
                        outlook = null
                    )
                )
            }
        }
    }

    fun gradeReviewCard(rating: FsrsRating) {
        // Se bloquea la tarjeta antes de escribir: un segundo toque rápido no hace nada
        var vocabId: String? = null
        var nextSession: dev.cpsaul.noticias.learning.engine.ReviewSessionState? = null
        var undo: ReviewUndo? = null
        _uiState.update { state ->
            val ui = state.reviewSession ?: return@update state
            val id = ui.session.current
            if (ui.isGrading || id == null) return@update state
            vocabId = id
            nextSession = ui.session.afterGrade(rating)
            undo = ui.cards[id]?.let { ReviewUndo(it, ui.session, java.util.UUID.randomUUID().toString()) }
            state.copy(reviewSession = ui.copy(isGrading = true))
        }
        val id = vocabId ?: return
        val next = nextSession ?: return
        viewModelScope.launch {
            val lang = preferences.state.value.learning.targetLanguage
            val retention = preferences.state.value.learning.desiredRetention
            var saved = false
            try {
                learningRepository.submitReview(
                    id,
                    rating,
                    desiredRetention = retention,
                    eventId = undo?.eventId ?: java.util.UUID.randomUUID().toString()
                )
                saved = true
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Nota del repaso", e)
            }
            // La tarjeta fallada vuelve al final de la cola con su estado FSRS ya actualizado
            val refreshed = learningRepository.getReviewCardItem(id)
            val outlook = if (next.isFinished) learningRepository.reviewOutlook(lang) else null
            _uiState.update { state ->
                val ui = state.reviewSession ?: return@update state
                val cards = if (refreshed != null) ui.cards + (id to refreshed) else ui.cards
                state.copy(
                    reviewSession = ui.copy(
                        session = next,
                        cards = cards,
                        previews = previewsFor(next.current?.let(cards::get)),
                        isGrading = false,
                        outlook = outlook,
                        undo = if (saved) undo else null
                    )
                )
            }
            refreshLearningStats()
        }
    }

    /**
     * «Apartar 2 semanas» en una palabra que se resiste: sale de la ronda sin nota y no vuelve hasta
     * dentro de 14 días. No se puede deshacer con «Deshacer» (no es una nota).
     */
    fun snoozeReviewCard() {
        var vocabId: String? = null
        var next: dev.cpsaul.noticias.learning.engine.ReviewSessionState? = null
        _uiState.update { state ->
            val ui = state.reviewSession ?: return@update state
            val id = ui.session.current
            if (ui.isGrading || id == null) return@update state
            vocabId = id
            next = ui.session.skipCurrent()
            state.copy(reviewSession = ui.copy(isGrading = true))
        }
        val id = vocabId ?: return
        val session = next ?: return
        viewModelScope.launch {
            val lang = preferences.state.value.learning.targetLanguage
            try {
                learningRepository.snoozeCard(id)
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Apartar palabra", e)
            }
            val outlook = if (session.isFinished) learningRepository.reviewOutlook(lang) else null
            _uiState.update { state ->
                val ui = state.reviewSession ?: return@update state
                state.copy(
                    reviewSession = ui.copy(
                        session = session,
                        previews = previewsFor(session.current?.let(ui.cards::get)),
                        isGrading = false,
                        outlook = outlook,
                        undo = null
                    )
                )
            }
            refreshLearningStats()
        }
    }

    /** Deshace la última nota: la tarjeta vuelve a salir como estaba y la nota no cuenta. */
    fun undoLastReview() {
        var undo: ReviewUndo? = null
        _uiState.update { state ->
            val ui = state.reviewSession ?: return@update state
            val u = ui.undo
            if (ui.isGrading || u == null) return@update state
            undo = u
            val cards = ui.cards + (u.previousItem.vocab.id to u.previousItem)
            state.copy(
                reviewSession = ui.copy(
                    session = u.previousSession,
                    cards = cards,
                    previews = previewsFor(u.previousItem),
                    isGrading = true,
                    outlook = null,
                    undo = null
                )
            )
        }
        val u = undo ?: return
        viewModelScope.launch {
            try {
                learningRepository.undoReview(u.previousItem.card, u.previousItem.vocab.state, u.eventId)
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Deshacer nota", e)
            }
            _uiState.update { state ->
                val ui = state.reviewSession ?: return@update state
                state.copy(reviewSession = ui.copy(isGrading = false))
            }
            refreshLearningStats()
        }
    }

    fun endReviewSession() {
        _uiState.update { it.copy(reviewSession = null) }
        refreshLearningStats()
    }

    private fun previewsFor(item: dev.cpsaul.noticias.learning.data.ReviewCardItem?): Map<FsrsRating, Long> {
        if (item == null) return emptyMap()
        val retention = preferences.state.value.learning.desiredRetention
        return dev.cpsaul.noticias.learning.engine.FsrsScheduler.previewNextReviewMillis(
            item.fsrsState(),
            System.currentTimeMillis(),
            retention
        )
    }

    fun setDailyReviewGoal(goal: Int) {
        updateLearningPreferences { it.copy(dailyReviewGoal = goal.coerceIn(1, 200)) }
    }

    // --- Sección Aprender: dictado con opciones ---


    private fun today(): Long = java.time.LocalDate.now().toEpochDay()

    private fun storedPause(kind: String): dev.cpsaul.noticias.learning.data.PausedPractice? =
        runCatching { resumeStore.load(kind, today(), preferences.state.value.learning.targetLanguage) }.getOrNull()

    private fun publishResume() {
        val day = today()
        val dictLeft = pausedDictation?.takeIf { it.first == day }?.second?.let { it.exercises.size - it.index }
            ?: storedPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.DICTATION)?.left ?: 0
        val gramLeft = pausedGrammar?.takeIf { it.first == day }?.second?.let { it.sentences.size - it.index }
            ?: storedPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.GRAMMAR)?.left ?: 0
        _uiState.update { it.copy(learningResume = LearningResume(dictLeft.coerceAtLeast(0), gramLeft.coerceAtLeast(0))) }
    }

    private fun savePause(kind: String, seed: Long, index: Int, size: Int) {
        runCatching {
            resumeStore.save(
                kind,
                dev.cpsaul.noticias.learning.data.PausedPractice(
                    day = today(),
                    lang = preferences.state.value.learning.targetLanguage,
                    seed = seed,
                    index = index,
                    size = size
                )
            )
        }
    }

    private fun clearPause(kind: String) {
        runCatching { resumeStore.clear(kind) }
    }

    fun startDictation() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.DICTATION)
        val lang = preferences.state.value.learning.targetLanguage
        val paused = pausedDictation?.takeIf { it.first == today() }?.second
        val stored = if (paused == null) storedPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.DICTATION) else null
        pausedDictation = null
        clearPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.DICTATION)
        publishResume()
        if (paused != null && !paused.isFinished) {
            _uiState.update { it.copy(dictation = paused.copy(selectedIndex = null)) }
            paused.current?.let { speakDictationSentence(it.fullSentence) }
            return
        }
        _uiState.update { it.copy(dictation = DictationUi(isLoading = true)) }
        viewModelScope.launch {
            // Con la semilla guardada se vuelve a montar el mismo dictado y se sigue por donde ibas
            val seed = stored?.seed ?: System.currentTimeMillis()
            dictationSeed = seed
            val exercises = learningRepository.buildDictationExercises(lang, seed = seed)
            val start = stored?.index?.takeIf { it < exercises.size } ?: 0
            _uiState.update { it.copy(dictation = DictationUi(isLoading = false, exercises = exercises, index = start)) }
            exercises.getOrNull(start)?.let { speakDictationSentence(it.fullSentence) }
        }
    }

    fun selectDictationOption(optionIndex: Int) {
        var answered: Pair<String, Boolean>? = null
        _uiState.update { state ->
            val ui = state.dictation ?: return@update state
            val exercise = ui.current ?: return@update state
            if (ui.selectedIndex != null) return@update state
            val correct = optionIndex == exercise.correctIndex
            answered = exercise.vocabId to correct
            state.copy(
                dictation = ui.copy(
                    selectedIndex = optionIndex,
                    correctCount = ui.correctCount + if (correct) 1 else 0
                )
            )
        }
        // El dictado cuenta para el objetivo y la racha, y un fallo devuelve la palabra al repaso de hoy
        val (vocabId, correct) = answered ?: return
        viewModelScope.launch {
            val retention = preferences.state.value.learning.desiredRetention
            try {
                learningRepository.recordPracticeResult(vocabId, correct, desiredRetention = retention)
            } catch (e: Exception) {
                ErrorLog.record(appContext, "Resultado del dictado", e)
            }
            refreshLearningStats()
        }
    }

    fun nextDictationExercise() {
        var nextSentence: String? = null
        _uiState.update { state ->
            val ui = state.dictation ?: return@update state
            val next = ui.copy(index = ui.index + 1, selectedIndex = null)
            nextSentence = next.current?.fullSentence
            state.copy(dictation = next)
        }
        nextSentence?.let(::speakDictationSentence)
    }

    fun speakDictationSentence(sentence: String) {
        audioController.speakSingleWord(sentence, preferences.state.value.learning.targetLanguage)
    }

    /** «Más despacio»: la frase a 0,7× solo esta vez. */
    fun speakDictationSentenceSlow(sentence: String) {
        audioController.speakSingleWord(
            sentence,
            preferences.state.value.learning.targetLanguage,
            rateOverride = LearningAudioController.SLOW_RATE
        )
    }

    /** Empieza una ronda de pronunciación con 5 frases de tus lecturas. */
    fun startPronunciation() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.PRONUNCIATION)
        val lang = preferences.state.value.learning.targetLanguage
        _uiState.update { it.copy(pronunciation = PronunciationUi(isLoading = true)) }
        viewModelScope.launch {
            val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(lang)
            val sentences = runCatching {
                learningRepository.buildDictationExercises(lang, count = 20).map { it.fullSentence }
            }.getOrDefault(emptyList())
            val picked = dev.cpsaul.noticias.learning.engine.PronunciationSentences.pick(sentences, locale)
            _uiState.update { it.copy(pronunciation = PronunciationUi(isLoading = false, sentences = picked)) }
        }
    }

    fun nextPronunciation() {
        _uiState.update { st -> st.copy(pronunciation = st.pronunciation?.let { it.copy(index = it.index + 1) }) }
    }

    fun endPronunciation() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.PRONUNCIATION)
        _uiState.update { it.copy(pronunciation = null) }
    }

    fun endDictation() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.DICTATION)
        val ui = _uiState.value.dictation
        // Si respondiste la pregunta actual, se sigue por la siguiente
        val resumeAt = ui?.let { if (it.selectedIndex != null) it.copy(index = it.index + 1, selectedIndex = null) else it }
        pausedDictation = resumeAt?.takeIf { !it.isLoading && !it.isFinished && it.index > 0 }?.let { today() to it }
        val kind = dev.cpsaul.noticias.learning.data.PracticeResumeStore.DICTATION
        pausedDictation?.second?.let { savePause(kind, dictationSeed, it.index, it.exercises.size) } ?: clearPause(kind)
        _uiState.update { it.copy(dictation = null) }
        publishResume()
    }

    // --- Sección Aprender: gramática en contexto ---

    private var practiceJob: Job? = null

    fun startGrammarPractice() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.GRAMMAR)
        val lang = preferences.state.value.learning.targetLanguage
        practiceJob?.cancel()
        val paused = pausedGrammar?.takeIf { it.first == today() }?.second
        val stored = if (paused == null) storedPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.GRAMMAR) else null
        pausedGrammar = null
        clearPause(dev.cpsaul.noticias.learning.data.PracticeResumeStore.GRAMMAR)
        publishResume()
        grammarFocusHint = dev.cpsaul.noticias.learning.engine.GrammarNotebook.promptHint(
            dev.cpsaul.noticias.learning.engine.GrammarNotebook.toPractise(grammarNotes())
        )
        if (paused != null && !paused.isFinished) {
            _uiState.update { it.copy(grammarPractice = paused.copy(isLoading = false, selectedIndex = null, exercise = null, errorMessage = null)) }
            loadGrammarExercise()
            return
        }
        _uiState.update { it.copy(grammarPractice = GrammarPracticeUi(isLoading = true)) }
        practiceJob = viewModelScope.launch {
            val seed = stored?.seed ?: System.currentTimeMillis()
            grammarSeed = seed
            val sentences = learningRepository.grammarPracticeSentences(lang, seed = seed)
            val start = stored?.index?.takeIf { it < sentences.size } ?: 0
            _uiState.update { it.copy(grammarPractice = GrammarPracticeUi(isLoading = false, sentences = sentences, index = start)) }
            if (sentences.isNotEmpty()) loadGrammarExercise()
        }
    }

    /** Pide a la IA la pregunta de la frase actual (o la reintenta tras un error). */
    fun loadGrammarExercise() {
        val ui = _uiState.value.grammarPractice ?: return
        val (_, sentence) = ui.sentences.getOrNull(ui.index) ?: return
        val prefs = preferences.state.value.learning
        _uiState.update { s -> s.copy(grammarPractice = s.grammarPractice?.copy(isLoading = true, errorMessage = null, exercise = null)) }
        practiceJob?.cancel()
        practiceJob = viewModelScope.launch {
            try {
                val level = runCatching { CefrLevel.valueOf(prefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
                val exercise = linguisticService.grammarExercise(
                    sentence = sentence,
                    sourceLang = prefs.targetLanguage,
                    explanationLang = prefs.explanationLanguage,
                    cefrLevel = level,
                    focusHint = grammarFocusHint
                )
                _uiState.update { s -> s.copy(grammarPractice = s.grammarPractice?.copy(isLoading = false, exercise = exercise)) }
                prefetchNextGrammar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = learningErrorText(e)
                _uiState.update { s -> s.copy(grammarPractice = s.grammarPractice?.copy(isLoading = false, errorMessage = message)) }
            }
        }
    }

    private var grammarPrefetchJob: Job? = null

    private val grammarNotebookStore by lazy { dev.cpsaul.noticias.learning.data.GrammarNotebookStore(appContext) }

    /** Familia de gramática que esta ronda pide a la IA (la que más te ha costado); null = sin preferencia. */
    private var grammarFocusHint: String? = null

    private fun grammarNotes(): List<dev.cpsaul.noticias.learning.engine.GrammarNote> =
        runCatching { grammarNotebookStore.load(preferences.state.value.learning.targetLanguage) }.getOrDefault(emptyList())

    private fun publishGrammarNotebook() {
        val notes = grammarNotes()
        _uiState.update {
            it.copy(
                grammarNotebook = GrammarNotebookUi(
                    toPractise = dev.cpsaul.noticias.learning.engine.GrammarNotebook.toPractise(notes),
                    mostPractised = dev.cpsaul.noticias.learning.engine.GrammarNotebook.mostPractised(notes),
                    examples = dev.cpsaul.noticias.learning.engine.GrammarNotebook.examples(notes)
                )
            )
        }
    }

    /**
     * Mientras respondes y lees la explicación, se pide ya la pregunta siguiente: queda guardada y al
     * tocar «Siguiente» sale sin esperar. Si la IA falla aquí no se dice nada; ya se verá al llegar.
     */
    private fun prefetchNextGrammar() {
        val ui = _uiState.value.grammarPractice ?: return
        val next = ui.sentences.getOrNull(ui.index + 1)?.second ?: return
        val prefs = preferences.state.value.learning
        if (grammarPrefetchJob?.isActive == true) return
        grammarPrefetchJob = viewModelScope.launch {
            try {
                linguisticService.grammarExercise(
                    sentence = next,
                    sourceLang = prefs.targetLanguage,
                    explanationLang = prefs.explanationLanguage,
                    cefrLevel = runCatching { CefrLevel.valueOf(prefs.cefrLevel) }.getOrDefault(CefrLevel.B1),
                    focusHint = grammarFocusHint
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sin aviso: la pregunta se volverá a pedir al llegar a ella
            }
        }
    }

    fun selectGrammarOption(optionIndex: Int) {
        var vocabId: String? = null
        var correct = false
        var answered: dev.cpsaul.noticias.learning.engine.GrammarExercise? = null
        _uiState.update { state ->
            val ui = state.grammarPractice ?: return@update state
            val exercise = ui.exercise ?: return@update state
            if (ui.selectedIndex != null) return@update state
            correct = optionIndex == exercise.correctIndex
            vocabId = ui.sentences.getOrNull(ui.index)?.first
            answered = exercise
            state.copy(
                grammarPractice = ui.copy(
                    selectedIndex = optionIndex,
                    correctCount = ui.correctCount + if (correct) 1 else 0
                )
            )
        }
        // Al cuaderno de gramática: el punto con tu frase (para «Tus ejemplos» y la ronda adaptativa)
        answered?.let { ex ->
            if (ex.point.isNotBlank()) {
                runCatching {
                    grammarNotebookStore.add(
                        preferences.state.value.learning.targetLanguage,
                        dev.cpsaul.noticias.learning.engine.GrammarNote(
                            point = ex.point,
                            sentence = ex.sentence,
                            focus = ex.focus,
                            correct = correct,
                            atMillis = System.currentTimeMillis()
                        )
                    )
                }
                publishGrammarNotebook()
            }
        }
        // Cuenta para el objetivo y la racha; no cambia el calendario de la palabra
        val id = vocabId ?: return
        viewModelScope.launch {
            runCatching { learningRepository.recordPracticeResult(id, correct, affectsSchedule = false) }
            refreshLearningStats()
        }
    }

    fun nextGrammarExercise() {
        var hasNext = false
        _uiState.update { state ->
            val ui = state.grammarPractice ?: return@update state
            val next = ui.copy(index = ui.index + 1, selectedIndex = null, exercise = null, errorMessage = null)
            hasNext = next.index < next.sentences.size
            state.copy(grammarPractice = next)
        }
        if (hasNext) loadGrammarExercise()
    }

    fun endGrammarPractice() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.GRAMMAR)
        practiceJob?.cancel()
        val ui = _uiState.value.grammarPractice
        val resumeAt = ui?.let { if (it.selectedIndex != null) it.copy(index = it.index + 1, selectedIndex = null) else it }
        pausedGrammar = resumeAt
            ?.takeIf { it.sentences.isNotEmpty() && !it.isFinished && it.index > 0 && it.index < it.sentences.size }
            ?.let { today() to it.copy(isLoading = false) }
        val kind = dev.cpsaul.noticias.learning.data.PracticeResumeStore.GRAMMAR
        pausedGrammar?.second?.let { savePause(kind, grammarSeed, it.index, it.sentences.size) } ?: clearPause(kind)
        _uiState.update { it.copy(grammarPractice = null) }
        publishResume()
    }

    // --- Sección Aprender: escribir y corregir ---

    fun startWritingPractice() {
        startPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.WRITING)
        val lang = preferences.state.value.learning.targetLanguage
        practiceJob?.cancel()
        _uiState.update { it.copy(writingPractice = WritingPracticeUi(isLoading = true)) }
        practiceJob = viewModelScope.launch {
            val words = learningRepository.writingTargets(lang)
            val sentences = learningRepository.contextSentences(words)
            _uiState.update { it.copy(writingPractice = WritingPracticeUi(isLoading = false, words = words, sentences = sentences)) }
        }
    }

    fun updateWritingText(text: String) {
        _uiState.update { s -> s.copy(writingPractice = s.writingPractice?.copy(text = text.take(MAX_WRITING_CHARS))) }
    }

    fun submitWriting() {
        val ui = _uiState.value.writingPractice ?: return
        if (ui.isChecking || ui.text.isBlank()) return
        val prefs = preferences.state.value.learning
        _uiState.update { s -> s.copy(writingPractice = s.writingPractice?.copy(isChecking = true, errorMessage = null)) }
        practiceJob?.cancel()
        practiceJob = viewModelScope.launch {
            try {
                val level = runCatching { CefrLevel.valueOf(prefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
                val feedback = linguisticService.correctWriting(
                    text = ui.text.trim(),
                    targetWords = ui.words.map { it.lemma.ifBlank { it.surfaceForm } },
                    sourceLang = prefs.targetLanguage,
                    explanationLang = prefs.explanationLanguage,
                    cefrLevel = level
                )
                _uiState.update { s -> s.copy(writingPractice = s.writingPractice?.copy(isChecking = false, feedback = feedback)) }
                // Cada palabra que usaste cuenta para el objetivo y la racha
                val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(prefs.targetLanguage)
                // Cuentan las palabras que escribiste tú, no las que metió la corrección
                val used = dev.cpsaul.noticias.learning.engine.PracticeParsing.usedWords(
                    ui.text,
                    ui.words.map { it.surfaceForm to it.lemma },
                    locale
                )
                used.forEach { i ->
                    runCatching {
                        learningRepository.recordPracticeResult(ui.words[i].id, correct = true, affectsSchedule = false)
                    }
                }
                refreshLearningStats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = learningErrorText(e)
                _uiState.update { s -> s.copy(writingPractice = s.writingPractice?.copy(isChecking = false, errorMessage = message)) }
            }
        }
    }

    /** Volver a escribir con las mismas palabras tras ver la corrección. */
    fun retryWriting() {
        _uiState.update { s -> s.copy(writingPractice = s.writingPractice?.copy(text = "", feedback = null, errorMessage = null)) }
    }

    fun endWritingPractice() {
        stopPracticeTimer(dev.cpsaul.noticias.learning.data.PracticeTimeStore.WRITING)
        practiceJob?.cancel()
        _uiState.update { it.copy(writingPractice = null) }
    }

    /** El botón «Aprender» del botón de IA fijo: pide al lector que abra su hoja de opciones. */
    fun openLearningOptions(article: ArticleEntity) {
        estimateCoverageForArticle(article)
        updateArticleLearning(article.id) { it.copy(optionsSheetRequested = true, errorMessage = null) }
    }

    fun consumeLearningSheetRequest(articleId: String) {
        updateArticleLearning(articleId) { it.copy(optionsSheetRequested = false) }
    }

    fun selectOriginalVersion(articleId: String) {
        stopAudioIfLoaded(articleId)
        updateArticleLearning(articleId) { it.copy(activeVersion = ArticleVersionType.ORIGINAL, errorMessage = null) }
    }

    fun requestArticleVariant(article: ArticleEntity, versionType: ArticleVersionType, cefrOverride: CefrLevel? = null) {
        if (versionType == ArticleVersionType.ORIGINAL) {
            selectOriginalVersion(article.id)
            return
        }
        stopAudioIfLoaded(article.id)
        val learnPrefs = preferences.state.value.learning
        val level = cefrOverride ?: runCatching { CefrLevel.valueOf(learnPrefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
        variantJob?.cancel()
        updateArticleLearning(article.id) { it.copy(isVariantLoading = true, errorMessage = null) }
        variantJob = viewModelScope.launch {
            try {
                val variant = linguisticService.generateVariant(
                    article = article,
                    targetLang = learnPrefs.targetLanguage,
                    cefrLevel = level,
                    versionType = versionType
                )
                // 1.25.0: la versión en tu idioma de explicación ya no se pide aquí a la IA, por si acaso: solo
                // la usa el audio bilingüe, que la pide al empezar a sonar (con DeepL si tienes clave).
                val sameLanguage = learnPrefs.explanationLanguage.equals(learnPrefs.targetLanguage, ignoreCase = true)
                updateArticleLearning(article.id) {
                    it.copy(
                        isVariantLoading = false,
                        activeVersion = versionType,
                        variant = variant,
                        l1Variant = if (sameLanguage) variant else it.l1Variant,
                        errorMessage = null
                    )
                }
            } catch (_: CancellationException) {
                updateArticleLearning(article.id) { it.copy(isVariantLoading = false) }
            } catch (e: Exception) {
                updateArticleLearning(article.id) {
                    it.copy(isVariantLoading = false, errorMessage = learningErrorText(e))
                }
            }
        }
    }

    /** Última palabra tocada, para «Buscar en esta frase» cuando la ficha salió del glosario. */
    private var lastWordLookup: (() -> Unit)? = null

    /** Pregunta a la IA por la última palabra tocada aunque esté en tu glosario (otro sentido en esta frase). */
    fun lookupLastWordWithAi() {
        lastWordLookup?.invoke()
    }

    fun lookupWordInArticle(
        article: ArticleEntity,
        selectedText: String,
        spanStart: Int,
        spanEnd: Int,
        sentence: String,
        /** true = sin mirar el glosario personal: siempre pregunta a la IA. */
        forceAi: Boolean = false
    ) {
        val learnPrefs = preferences.state.value.learning
        val sourceLang = shownTextLanguage(article, learnPrefs.targetLanguage)
        lastWordLookup = { lookupWordInArticle(article, selectedText, spanStart, spanEnd, sentence, forceAi = true) }
        activeLearningJob?.cancel()
        updateArticleLearning(article.id) {
            it.copy(
                isLookupLoading = true, activeLookup = null, errorMessage = null, lookupError = null,
                activeLookupFromGlossary = false
            )
        }
        activeLearningJob = viewModelScope.launch {
            try {
                // Glosario personal: si ya la tienes y no hay duda del sentido, al momento y sin IA
                val own = if (forceAi) null else runCatching {
                    learningRepository.glossaryEntry(sourceLang, selectedText, sentence)
                }.getOrNull()?.takeIf { it.explanationLang == learnPrefs.explanationLanguage }
                if (own != null) {
                    val grammar = runCatching {
                        val obj = org.json.JSONObject(own.grammarJson)
                        obj.keys().asSequence().associateWith { k -> obj.optString(k) }.filterValues { it.isNotBlank() }
                    }.getOrDefault(emptyMap())
                    updateArticleLearning(article.id) {
                        it.copy(
                            isLookupLoading = false,
                            activeLookup = LexicalLookupResult(
                                selectedText = selectedText,
                                spanStart = spanStart,
                                spanEnd = spanEnd,
                                lemma = own.lemma,
                                contextualTranslation = own.contextualMeaning,
                                partOfSpeech = own.partOfSpeech,
                                grammarFeatures = grammar,
                                exampleSentence = own.exampleSentence,
                                senseKey = own.senseKey
                            ),
                            activeLookupVocabId = own.id,
                            activeLookupSaved = own.isSaved,
                            activeLookupFromGlossary = true
                        )
                    }
                    return@launch
                }
                val level = runCatching { CefrLevel.valueOf(learnPrefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
                val res = linguisticService.lookupWord(
                    selectedText = selectedText,
                    spanStart = spanStart,
                    spanEnd = spanEnd,
                    sentence = sentence,
                    sourceLang = sourceLang,
                    explanationLang = learnPrefs.explanationLanguage,
                    cefrLevel = level
                )
                val recorded = learningRepository.recordLookup(
                    lookup = res,
                    sentence = sentence,
                    articleId = article.id,
                    targetLang = sourceLang,
                    explanationLang = learnPrefs.explanationLanguage
                )
                // Buscar una palabra crea su tarjeta (1.7.1): si la buscas, no la sabes. «Quitar del
                // repaso» o «Ya la conozco» la sacan; las que ya marcaste como conocidas no vuelven.
                val savedEntity = if (!recorded.isSaved && !recorded.declaredKnown) {
                    learningRepository.toggleSaveVocabulary(recorded.id, true)
                    recorded.copy(isSaved = true)
                } else recorded
                updateArticleLearning(article.id) {
                    it.copy(
                        isLookupLoading = false,
                        activeLookup = res,
                        activeLookupVocabId = savedEntity.id,
                        activeLookupSaved = savedEntity.isSaved
                    )
                }
                learningRepository.recordReadingSession(
                    dev.cpsaul.noticias.learning.data.ReadingSessionEntity(
                        id = java.util.UUID.randomUUID().toString(),
                        articleId = article.id,
                        targetLang = sourceLang,
                        activeMillis = 0L,
                        lookupsCount = 1,
                        wordsRead = 0,
                        startedAtMillis = System.currentTimeMillis()
                    )
                )
                refreshLearningStats()
            } catch (_: CancellationException) {
                updateArticleLearning(article.id) { it.copy(isLookupLoading = false) }
            } catch (e: Exception) {
                updateArticleLearning(article.id) {
                    it.copy(isLookupLoading = false, lookupError = learningErrorText(e))
                }
            }
        }
    }

    fun analyzeSentenceInArticle(article: ArticleEntity, sentence: String, surroundingContext: String) {
        val learnPrefs = preferences.state.value.learning
        val sourceLang = shownTextLanguage(article, learnPrefs.targetLanguage)
        activeLearningJob?.cancel()
        updateArticleLearning(article.id) {
            it.copy(isSentenceLoading = true, activeSentenceAnalysis = null, errorMessage = null, sentenceError = null)
        }
        activeLearningJob = viewModelScope.launch {
            try {
                val level = runCatching { CefrLevel.valueOf(learnPrefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
                val res = linguisticService.analyzeSentence(
                    sentence = sentence,
                    surroundingContext = surroundingContext,
                    sourceLang = sourceLang,
                    explanationLang = learnPrefs.explanationLanguage,
                    cefrLevel = level
                )
                updateArticleLearning(article.id) {
                    it.copy(isSentenceLoading = false, activeSentenceAnalysis = res)
                }
            } catch (_: CancellationException) {
                updateArticleLearning(article.id) { it.copy(isSentenceLoading = false) }
            } catch (e: Exception) {
                updateArticleLearning(article.id) {
                    it.copy(isSentenceLoading = false, sentenceError = learningErrorText(e))
                }
            }
        }
    }

    fun dismissLookupAndSentence(articleId: String) {
        // Cerrar la ficha cancela la consulta: si no, al terminar se volvía a abrir sola.
        activeLearningJob?.cancel()
        activeLearningJob = null
        updateArticleLearning(articleId) {
            it.copy(
                activeLookup = null, activeSentenceAnalysis = null, isLookupLoading = false, isSentenceLoading = false,
                lookupError = null, sentenceError = null
            )
        }
    }

    /**
     * Idioma del texto que se está leyendo: el de la versión Adaptada o Traducida si está a la vista
     * (antes se guardaban sus palabras con el idioma del original y no salían en el repaso).
     */
    private fun shownTextLanguage(article: ArticleEntity, fallback: String): String {
        val state = _uiState.value.articleLearningStates[article.id]
        val variant = state?.variant
        if (state != null && state.activeVersion != ArticleVersionType.ORIGINAL && variant != null &&
            variant.targetLanguage.isNotBlank()
        ) {
            return variant.targetLanguage
        }
        val detected = UnicodeTextTokenizer.detectLanguage(article.contentMarkdown)
        return if (detected != "unknown") detected else fallback
    }


    fun onLearningParagraphRead(
        article: ArticleEntity,
        paragraphIndex: Int,
        paragraphText: String,
        dwellMillis: Long,
        visibleFraction: Float = 1.0f
    ) {
        val detected = UnicodeTextTokenizer.detectLanguage(paragraphText)
        val targetLang = if (detected != "unknown") detected else preferences.state.value.learning.targetLanguage
        viewModelScope.launch {
            val recorded = learningRepository.recordPlausibleParagraphExposure(
                articleId = article.id,
                paragraphIndex = paragraphIndex,
                paragraphText = paragraphText,
                targetLang = targetLang,
                dwellMillis = dwellMillis,
                visibleFraction = visibleFraction
            )
            if (recorded) refreshLearningStats()
        }
    }

    fun toggleSaveLookupWord(articleId: String, vocabId: String, save: Boolean) {
        viewModelScope.launch {
            learningRepository.toggleSaveVocabulary(vocabId, save)
            updateArticleLearning(articleId) { it.copy(activeLookupSaved = save) }
            refreshLearningStats()
        }
    }

    fun markVocabularyKnown(vocabId: String, known: Boolean) {
        viewModelScope.launch {
            learningRepository.markDeclaredKnown(vocabId, known)
            refreshLearningStats()
        }
    }

    fun deleteVocabulary(vocabId: String) {
        viewModelScope.launch {
            learningRepository.deleteVocabulary(vocabId)
            refreshLearningStats()
        }
    }

    fun submitReview(vocabId: String, rating: FsrsRating) {
        viewModelScope.launch {
            val retention = preferences.state.value.learning.desiredRetention
            learningRepository.submitReview(vocabId, rating, desiredRetention = retention)
            refreshLearningStats()
        }
    }

    fun estimateCoverageForArticle(article: ArticleEntity) {
        val lang = preferences.state.value.learning.targetLanguage
        viewModelScope.launch {
            val stats = learningRepository.articleWordStats(article.contentMarkdown, lang)
            val lookedUp = runCatching { learningRepository.articleReviewItems(article.id).size }.getOrDefault(0)
            updateArticleLearning(article.id) { it.copy(wordStats = stats, lookedUpCount = lookedUp) }
        }
    }

    private var addWordsJob: Job? = null

    /**
     * «Añadir 5 palabras de este texto» (1.7.1): la IA propone palabras útiles a tu nivel con su frase;
     * se quitan las que ya tienes (tus datos) y cada una se busca y se guarda como si la hubieras tocado.
     */
    fun addArticleWords(article: ArticleEntity) {
        if (addWordsJob?.isActive == true) return
        val learnPrefs = preferences.state.value.learning
        val level = runCatching { CefrLevel.valueOf(learnPrefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
        val sourceLang = shownTextLanguage(article, learnPrefs.targetLanguage)
        val state = _uiState.value.articleLearningStates[article.id]
        val variant = state?.variant
        val text = if (state != null && state.activeVersion != ArticleVersionType.ORIGINAL && variant != null) {
            variant.sentences.joinToString(" ") { it.text }
        } else {
            article.contentMarkdown
        }
        updateArticleLearning(article.id) { it.copy(isAddingWords = true, errorMessage = null) }
        addWordsJob = viewModelScope.launch {
            try {
                val have = learningRepository.vocabularyForms(sourceLang)
                val picks = linguisticService.pickStudyWords(
                    text = StudyWordPicks.normalize(text),
                    sourceLang = sourceLang,
                    cefrLevel = level,
                    alreadyHave = have
                )
                var added = 0
                for (pick in picks) {
                    val res = runCatching {
                        linguisticService.lookupWord(
                            selectedText = pick.word,
                            spanStart = pick.start,
                            spanEnd = pick.end,
                            sentence = pick.sentence,
                            sourceLang = sourceLang,
                            explanationLang = learnPrefs.explanationLanguage,
                            cefrLevel = level
                        )
                    }.getOrElse { e -> if (e is CancellationException) throw e else null } ?: continue
                    val vocab = learningRepository.recordLookup(
                        lookup = res,
                        sentence = pick.sentence,
                        articleId = article.id,
                        targetLang = sourceLang,
                        explanationLang = learnPrefs.explanationLanguage
                    )
                    if (!vocab.isSaved && !vocab.declaredKnown) {
                        learningRepository.toggleSaveVocabulary(vocab.id, true)
                        added++
                    }
                }
                updateArticleLearning(article.id) { it.copy(isAddingWords = false, addedWordsCount = added) }
                estimateCoverageForArticle(article)
                refreshLearningStats()
            } catch (_: CancellationException) {
                updateArticleLearning(article.id) { it.copy(isAddingWords = false) }
            } catch (e: Exception) {
                updateArticleLearning(article.id) { it.copy(isAddingWords = false, errorMessage = learningErrorText(e)) }
            }
        }
    }

    fun loadComprehensionQuestions(article: ArticleEntity) {
        val learnPrefs = preferences.state.value.learning
        val level = runCatching { CefrLevel.valueOf(learnPrefs.cefrLevel) }.getOrDefault(CefrLevel.B1)
        updateArticleLearning(article.id) { it.copy(isQuestionsLoading = true) }
        viewModelScope.launch {
            try {
                val qs = linguisticService.generateComprehensionQuestions(article, learnPrefs.targetLanguage, level)
                updateArticleLearning(article.id) { it.copy(isQuestionsLoading = false, comprehensionQuestions = qs) }
            } catch (e: Exception) {
                updateArticleLearning(article.id) { it.copy(isQuestionsLoading = false, errorMessage = learningErrorText(e)) }
            }
        }
    }

    /**
     * Lee en voz alta lo que se ve en pantalla: la traducción si está abierta, la versión del modo
     * aprender si hay una activa o, si no, el original. Si ya estaba cargado y en pausa, reanuda.
     */
    /** Modo karaoke elegido en el modo aprender; solo se aplica al leer el artículo en el idioma que se aprende. */
    private var karaokeOverride: dev.cpsaul.noticias.learning.engine.KaraokeMode? = null

    /** El modo guardado (Normal, Repite o Huecos) o, mientras está puesto, Bucle o Sin voz. */
    private val karaokeMode: dev.cpsaul.noticias.learning.engine.KaraokeMode
        get() = karaokeOverride ?: runCatching {
            dev.cpsaul.noticias.learning.engine.KaraokeMode.valueOf(preferences.state.value.learning.karaokeMode)
        }.getOrDefault(dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF)

    fun setKaraokeMode(mode: dev.cpsaul.noticias.learning.engine.KaraokeMode) {
        // Normal, Repite y Huecos se recuerdan; Bucle y Sin voz son de este rato (desde el reproductor)
        if (mode == dev.cpsaul.noticias.learning.engine.KaraokeMode.LOOP ||
            mode == dev.cpsaul.noticias.learning.engine.KaraokeMode.SILENT_NARRATOR
        ) {
            karaokeOverride = mode
        } else {
            karaokeOverride = null
            updateLearningPreferences { it.copy(karaokeMode = mode.name) }
        }
        audioController.setKaraokeMode(mode)
    }

    /**
     * Toque en una frase con el bucle puesto: suena esa frase. Si el artículo aún no está cargado
     * en el reproductor, se carga empezando por ella.
     */
    fun playSentenceInArticle(article: ArticleEntity, sentence: String) {
        val current = audioController.state.value
        if (current.articleId == article.id && current.totalItems > 0 && audioController.playSentence(sentence)) return
        playArticleAudio(article, startSentence = sentence)
    }

    /**
     * Carga y lee el artículo. Con [podcast] (botón «Escuchar» del lector, 1.10.1) se lee el artículo
     * completo en su idioma, como un pódcast: el texto original, sin karaoke, sin subtítulos y sin la
     * traducción ni la versión adaptada de «Aprender», aunque el modo aprender esté activado.
     */
    fun playArticleAudio(article: ArticleEntity, startSentence: String? = null, podcast: Boolean = false) {
        startListenList(if (podcast) readerList else emptyList(), article.id)
        _uiState.update { it.copy(listenQueue = it.listenQueue - article.id) }
        startArticleAudio(article, startSentence, podcast)
    }

    /**
     * Reanudar desde la píldora: si es «Escuchar», sigue donde iba. Antes se volvía a cargar como lectura
     * de «Aprender» y empezaba desde el principio.
     */
    fun resumeArticleAudio(article: ArticleEntity) {
        val current = audioController.state.value
        if (current.articleId == article.id && current.sourceKey == PODCAST_SOURCE && current.totalItems > 0) {
            audioController.play()
        } else {
            playArticleAudio(article)
        }
    }

    private fun startArticleAudio(article: ArticleEntity, startSentence: String? = null, podcast: Boolean = false) {
        if (dev.cpsaul.noticias.data.local.ArticleBodies.isPartial(article)) {
            viewModelScope.launch { playArticleAudioNow(fullArticle(article), startSentence, podcast) }
        } else {
            playArticleAudioNow(article, startSentence, podcast)
        }
    }

    private fun playArticleAudioNow(article: ArticleEntity, startSentence: String?, podcast: Boolean) {
        val learnPrefs = preferences.state.value.learning
        val learning = learnPrefs.enabled && !podcast
        val st = _uiState.value.articleLearningStates[article.id]
        val ai = _uiState.value.articleAiStates[article.id]
        val translated = ai?.translatedBody?.takeIf { !podcast && ai?.showTranslation == true && it.isNotBlank() }
        audioController.setKaraokeMode(
            if (learning && translated == null) karaokeMode else dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF
        )
        val variant = st?.variant?.takeIf { learning && st?.activeVersion != ArticleVersionType.ORIGINAL }
        // La traducción al escuchar cambia lo que se carga: va en la clave para que elegir «Escrita» o
        // «Hablada» con el audio ya cargado vuelva a cargarlo con la traducción (antes no hacía nada).
        val bimodalKey = runCatching { BimodalMode.valueOf(learnPrefs.bimodalMode) }.getOrDefault(BimodalMode.OFF)
            .let { if (learning && it != BimodalMode.OFF && it != BimodalMode.M2_CAPTIONED) ":l1" else "" }
        val sourceKey = when {
            translated != null -> "translation"
            variant != null -> "variant:${variant.targetLanguage}:${variant.versionType}:${variant.estimatedCefr}$bimodalKey"
            learning -> "original:learning$bimodalKey"
            podcast -> PODCAST_SOURCE
            else -> "original"
        }
        lastAudioArticle = article
        val current = audioController.state.value
        if (current.articleId == article.id && current.sourceKey == sourceKey && current.totalItems > 0) {
            if (!current.isPlaying) audioController.play()
            return
        }

        val deviceLang = java.util.Locale.getDefault().language.ifBlank { "es" }
        val l2Sentences: List<dev.cpsaul.noticias.learning.model.AlignedSentence>
        val l2Lang: String
        when {
            translated != null -> {
                l2Lang = dev.cpsaul.noticias.learning.audio.SpeechVoices.resolveSpeechLanguage(translated, null, deviceLang)
                l2Sentences = LearningAudioController.originalSentences(
                    contentMarkdown = translated,
                    title = article.title,
                    locale = UnicodeTextTokenizer.localeForLanguage(l2Lang)
                )
            }
            variant != null -> {
                l2Lang = variant.targetLanguage
                l2Sentences = variant.sentences
            }
            else -> {
                // Idioma del artículo (voz alemana para un artículo en alemán); si no se detecta,
                // el idioma que se aprende o el del móvil.
                l2Lang = dev.cpsaul.noticias.learning.audio.SpeechVoices.resolveSpeechLanguage(
                    text = article.contentMarkdown,
                    explicit = null,
                    fallback = if (learnPrefs.enabled) learnPrefs.targetLanguage else deviceLang
                )
                // Mismos párrafos e ids que muestra el lector, para resaltar lo que suena y emparejar la versión L1.
                l2Sentences = LearningAudioController.originalSentences(
                    contentMarkdown = if (learning) {
                        article.contentMarkdown
                    } else {
                        dev.cpsaul.noticias.ui.screens.stripRepeatedTitle(article.contentMarkdown, article.title)
                    },
                    title = article.title,
                    locale = UnicodeTextTokenizer.localeForLanguage(l2Lang)
                )
            }
        }
        // Los modos bimodales solo tienen sentido en el modo aprender y sobre el idioma que se aprende.
        val mode = if (learning && translated == null) {
            runCatching { BimodalMode.valueOf(learnPrefs.bimodalMode) }.getOrDefault(BimodalMode.OFF)
        } else {
            BimodalMode.OFF
        }
        val needsL1 = mode == BimodalMode.M1_SUBTITLED ||
            mode == BimodalMode.M3_REVERSED ||
            mode == BimodalMode.M4_BOTH ||
            mode == BimodalMode.M5_ALTERNATING

        viewModelScope.launch {
            val resolvedL1Variant = st?.l1Variant ?: if (needsL1) {
                // 1.25.0: con clave de DeepL, cada frase que suena se traduce con DeepL (una petición, con
                // caché), en vez de pedir a la IA otra versión entera del artículo por tramos.
                val fromDeepL = if (deepLReady()) l1VariantWithDeepL(article, l2Sentences, learnPrefs.explanationLanguage) else null
                val fetched = fromDeepL ?: runCatching {
                    linguisticService.generateVariant(
                        article = article,
                        targetLang = learnPrefs.explanationLanguage,
                        cefrLevel = CefrLevel.B2,
                        versionType = ArticleVersionType.TRANSLATED
                    )
                }.getOrNull()
                fetched?.also { fetchedL1 ->
                    updateArticleLearning(article.id) { it.copy(l1Variant = fetchedL1) }
                }
            } else {
                null
            }

            val l1Map = LearningAudioController.buildL1SentenceMap(resolvedL1Variant, l2Sentences)
            val playlist = LearningAudioController.buildPlaylist(l2Sentences, l1Map)
            val startIndex = startSentence
                ?.let { dev.cpsaul.noticias.learning.engine.KaraokeTiming.indexOfSentence(playlist.map { it.l2Text }, it) }
                ?: 0
            audioController.loadPlaylist(
                startIndex = startIndex,
                items = playlist,
                l2Lang = l2Lang,
                l1Lang = learnPrefs.explanationLanguage,
                bimodalMode = mode,
                variantHash = LinguisticService.sha256(article.id + l2Lang),
                articleId = article.id,
                sourceKey = sourceKey
            )
            audioController.play()
        }
    }

    private fun deepLReady(): Boolean {
        val prefs = preferences.state.value
        return prefs.deepLApiKey.isNotBlank() && prefs.deepLConsentAccepted
    }

    /**
     * Las frases que suenan, traducidas con DeepL al idioma de explicación, con los mismos ids (el audio
     * bilingüe las empareja por id). null si DeepL falla: entonces se pide a la IA, como antes.
     */
    private suspend fun l1VariantWithDeepL(
        article: ArticleEntity,
        sentences: List<dev.cpsaul.noticias.learning.model.AlignedSentence>,
        explanationLanguage: String
    ): ArticleVariantContent? {
        if (sentences.isEmpty()) return null
        val res = repository.translateBlocksWithDeepL(article.id, sentences.map { it.text }, explanationLanguage)
        val texts = (res as? dev.cpsaul.noticias.ai.DeepLResult.Success)?.data?.texts ?: return null
        deepLUsageAfter(res.data.charsSent)
        return ArticleVariantContent(
            title = "",
            estimatedCefr = "",
            targetLanguage = explanationLanguage,
            versionType = ArticleVersionType.TRANSLATED,
            sentences = sentences.zip(texts).map { (s, t) ->
                dev.cpsaul.noticias.learning.model.AlignedSentence(id = s.id, text = t, sourceRefs = listOf(s.id))
            },
            paragraphs = emptyList(),
            modelId = "deepl",
            origin = dev.cpsaul.conectoria.Origin.CLOUD
        )
    }

    fun stopArticleAudio() {
        startListenList(emptyList(), null)
        audioController.stop()
    }

    /** Al cambiar entre original, traducción o versión, el audio cargado ya no coincide con la pantalla. */
    private fun stopAudioIfLoaded(articleId: String) {
        if (audioController.state.value.articleId == articleId) audioController.stop()
    }

    fun pauseArticleAudio() = audioController.pause()
    fun nextAudioSentence() = audioController.nextSentence()
    fun previousAudioSentence() = audioController.previousSentence()
    fun setBimodalMode(mode: BimodalMode) {
        updateLearningPreferences { it.copy(bimodalMode = mode.name) }
        audioController.setBimodalMode(mode)
        // Con el audio cargado, se vuelve a cargar para traer (o quitar) la traducción.
        val article = lastAudioArticle
        val current = audioController.state.value
        // En pausa no hace falta: la clave ya no coincide y el próximo «Escuchar» lo carga con la traducción.
        if (article != null && current.articleId == article.id && current.totalItems > 0 && current.isPlaying) {
            playArticleAudio(article)
        }
    }

    /** Último artículo que se cargó en el reproductor (para recargarlo al cambiar la traducción al escuchar). */
    private var lastAudioArticle: ArticleEntity? = null
    fun setAudioSpeed(rate: Float) = audioController.setSpeechRate(rate)
    fun speakWord(word: String, lang: String) = audioController.speakSingleWord(word, lang)

    /** 1.18.0: guion del resumen hablado de Portada que está cargado (para «Siguiente historia»). */
    private var portadaAudioLines: List<dev.cpsaul.noticias.domain.engine.PodcastLine> = emptyList()

    /**
     * 1.18.0: resumen hablado de Portada, tipo pódcast. Primer toque: arma el guion con las historias
     * de Portada y lo lee con la voz del lector; luego pausa y sigue. Sin IA.
     */
    fun togglePortadaAudio() {
        val playback = _uiState.value.playbackState
        if (playback.articleId == dev.cpsaul.noticias.domain.engine.PortadaPodcast.AUDIO_ID && playback.totalItems > 0) {
            if (playback.isPlaying) audioController.pause() else audioController.play()
            return
        }
        val titles = _uiState.value.feeds.associate { it.id to it.title }
        val stories = _uiState.value.briefingStories.map { story ->
            dev.cpsaul.noticias.domain.engine.PodcastStory(
                title = story.lead.title,
                text = story.lead.summary?.takeIf { it.length >= 60 } ?: story.lead.contentMarkdown.take(2_000),
                source = titles[story.lead.feedId].orEmpty()
            )
        }
        val appLang = java.util.Locale.getDefault().language.ifBlank { "es" }
        val locale = java.util.Locale.getDefault()
        val date = runCatching {
            java.time.LocalDate.now().format(
                java.time.format.DateTimeFormatter.ofPattern(appContext.getString(R.string.fecha_cabecera), locale)
            )
        }.getOrDefault("")
        val count = stories.count { it.title.isNotBlank() }.coerceAtMost(dev.cpsaul.noticias.domain.engine.PortadaPodcast.MAX_STORIES)
        val lines = dev.cpsaul.noticias.domain.engine.PortadaPodcast.build(
            stories = stories,
            appLang = appLang,
            phrases = dev.cpsaul.noticias.domain.engine.PodcastPhrases(
                intro = appContext.resources.getQuantityString(R.plurals.portada_audio_intro, count, date, count),
                storyHeader = appContext.getString(R.string.portada_audio_story),
                storyHeaderNoSource = appContext.getString(R.string.portada_audio_story_no_source),
                outro = appContext.getString(R.string.portada_audio_outro)
            ),
            detectLang = { dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.detectLanguage(it) }
        )
        if (lines.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.portada_audio_empty)) }
            return
        }
        portadaAudioLines = lines
        startListenList(emptyList(), null)
        audioController.setKaraokeMode(dev.cpsaul.noticias.learning.engine.KaraokeMode.OFF)
        audioController.loadPlaylist(
            items = lines.map { dev.cpsaul.noticias.learning.audio.BilingualPlaylistItem(sentenceId = it.id, l2Text = it.text, lang = it.lang) },
            l2Lang = appLang,
            l1Lang = appLang,
            bimodalMode = BimodalMode.OFF,
            variantHash = dev.cpsaul.noticias.domain.engine.PortadaPodcast.AUDIO_ID,
            articleId = dev.cpsaul.noticias.domain.engine.PortadaPodcast.AUDIO_ID,
            sourceKey = dev.cpsaul.noticias.domain.engine.PortadaPodcast.AUDIO_ID
        )
        audioController.play()
    }

    /** 1.18.0: salta a la historia siguiente del resumen hablado (en la última, para). */
    fun nextPortadaStory() {
        val next = dev.cpsaul.noticias.domain.engine.PortadaPodcast.nextStoryStart(
            portadaAudioLines, _uiState.value.playbackState.currentIndex
        )
        if (next == null) stopPortadaAudio() else audioController.seekTo(next)
    }

    fun stopPortadaAudio() {
        if (_uiState.value.playbackState.articleId == dev.cpsaul.noticias.domain.engine.PortadaPodcast.AUDIO_ID) {
            audioController.stop()
        }
        portadaAudioLines = emptyList()
    }

    fun exportLearningData(asJson: Boolean, onShare: (String) -> Unit) {
        viewModelScope.launch {
            val data = if (asJson) learningRepository.exportJson() else learningRepository.exportCsv()
            onShare(data)
        }
    }

    fun deleteAllLearningData() {
        viewModelScope.launch {
            learningRepository.deleteAllData()
            pausedDictation = null
            pausedGrammar = null
            runCatching { resumeStore.clearAll() }
            runCatching { practiceTimes.clearAll() }
            runCatching { pathStore.clearAll() }
            runCatching { grammarNotebookStore.clearAll() }
            publishResume()
            refreshLearningStats()
            _uiState.update { it.copy(snackbarMessage = appContext.getString(R.string.learning_data_deleted)) }
        }
    }

    /** Recupera en segundo plano unas pocas fotos antiguas; nunca dos tandas a la vez. */
    private fun recoverOldImages() {
        if (!network.isOnline()) return
        if (!oldImagesRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                repository.recoverOldImages()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ErrorLog.record(appContext, "Recuperar fotos antiguas", e)
            } finally {
                oldImagesRunning.set(false)
            }
        }
    }

    /** Baja en segundo plano los iconos de medios que falten (1.40.0); nunca dos tandas a la vez. */
    private fun refreshOutletIcons() {
        if (!network.isOnline()) return
        if (!outletIconsRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                // Lo recién sincronizado llega a la pantalla con un pequeño retraso.
                kotlinx.coroutines.delay(OUTLET_ICONS_DELAY_MS)
                val state = _uiState.value
                val urls = withContext(Dispatchers.Default) { state.articles.groupBy({ it.feedId }, { it.url }) }
                dev.cpsaul.noticias.data.local.OutletIcons.refresh(appContext, state.feeds, urls)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ErrorLog.record(appContext, "Iconos de los medios", e)
            } finally {
                outletIconsRunning.set(false)
            }
        }
    }

    override fun onCleared() {
        audioController.release()
        super.onCleared()
    }

    private companion object {
        /** Espera tras abrir la app antes de buscar fotos antiguas: primero lo que se ve. */
        const val OLD_IMAGES_START_DELAY_MS = 20_000L

        const val OUTLET_ICONS_DELAY_MS = 1_500L

        const val MAX_CLUSTERED_ARTICLES = 250
        /** Lo más que espera la sincronización al abrir a que salga lo guardado (1.26.0). */
        /** Con el inicio de sesión en ChatGPT recién hecho, lo que se espera por la lista de modelos (2.8.1). */
        const val MODELS_AFTER_SIGN_IN_MS = 8_000L
        const val FIRST_LOAD_WAIT_MS = 4_000L

        /** Intervalo mínimo entre repintados de las listas mientras se sincroniza (1.33.0). */
        const val SYNC_UI_INTERVAL_MS = 500L
        const val SYNC_SETTLE_MS = 300L
        const val FULL_BODY_CACHE = 24

        /** Más que lo que dura la animación de abrir o pasar de artículo. */
        const val MARK_READ_DELAY_MS = 900L
        const val MAX_WRITING_CHARS = 600

        /** Cada cuánto se vuelve a pedir a DeepL el uso del mes; entre medias se suma lo enviado. */
        const val DEEPL_USAGE_MAX_AGE_MS = 24 * 60 * 60 * 1_000L
    }

    /** Lo que se calcula a partir de los artículos (1.33.0: se reutiliza si no cambian). */
    private data class ArticleDerived(
        val stories: List<BriefingStory>,
        val clusters: List<StoryCluster>,
        val opinionIds: Set<String>,
        val sections: Map<String?, List<ArticleEntity>>
    )

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
