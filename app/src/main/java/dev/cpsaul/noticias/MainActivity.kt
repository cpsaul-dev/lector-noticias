package dev.cpsaul.noticias

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import dev.cpsaul.noticias.ui.components.AppShortcut
import dev.cpsaul.noticias.ui.components.AppShortcutEffect
import dev.cpsaul.noticias.ui.components.appShortcutFor
import dev.cpsaul.noticias.data.local.AiSourceMode
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.cpsaul.conectoria.NucleoPairContract
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import dev.cpsaul.noticias.ui.components.PageContentSlop
import dev.cpsaul.noticias.ui.components.PagerGestureSlop
import dev.cpsaul.noticias.ui.components.quickPagerFling
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import dev.cpsaul.noticias.diagnostics.ErrorLog
import dev.cpsaul.noticias.sync.PeriodicSyncWorker
import dev.cpsaul.noticias.ui.components.MainHeader
import dev.cpsaul.noticias.ui.components.NavDestination
import dev.cpsaul.noticias.ui.components.PillNavigationBar
import dev.cpsaul.noticias.ui.components.isPortadaAudio
import dev.cpsaul.noticias.ui.screens.AboutScreen
import dev.cpsaul.noticias.ui.screens.ArticleDetailScreen
import dev.cpsaul.noticias.ui.screens.BriefingScreen
import dev.cpsaul.noticias.ui.screens.FeedScreen
import dev.cpsaul.noticias.ui.screens.FeedsManageScreen
import dev.cpsaul.noticias.ui.screens.LearnHomeScreen
import dev.cpsaul.noticias.ui.screens.ProfileScreen
import dev.cpsaul.noticias.ui.screens.SavedScreen
import dev.cpsaul.noticias.ui.screens.SearchScreen
import dev.cpsaul.noticias.ui.screens.SettingsScreen
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.ArticleFactCheckState
import dev.cpsaul.noticias.learning.engine.LearningPractice
import dev.cpsaul.noticias.ui.viewmodel.NewsViewModel
import dev.cpsaul.noticias.ui.viewmodel.learningPathPlan

private sealed interface AppRoute {
    fun depth(): Int = when (this) {
        Home -> 0
        Profile, Search -> 1
        Saved, FeedsManage, LearningVocab, Settings, Dictation, Grammar, Writing, Pronunciation, Forms, Numbers, WordOrder, is ReadingList -> 2
        Review, PathNext, About, is ArticleDetail -> 3
    }

    data object Home : AppRoute
    data class ArticleDetail(val articleId: String) : AppRoute
    data object Profile : AppRoute
    data object Saved : AppRoute
    /** Una lista de lectura del Perfil (1.16.0). */
    data class ReadingList(val listId: String) : AppRoute
    data object Settings : AppRoute
    data object FeedsManage : AppRoute
    data object LearningVocab : AppRoute
    data object Search : AppRoute
    data object Review : AppRoute
    data object Dictation : AppRoute
    data object Grammar : AppRoute
    data object Writing : AppRoute
    data object Pronunciation : AppRoute
    /** «Formas»: der/die/das y haben/sein, sin IA (1.24.0). */
    data object Forms : AppRoute
    /** «Números al oído» y «Ordena la frase», sin IA (1.24.0). */
    data object Numbers : AppRoute
    data object WordOrder : AppRoute
    /** Entre paso y paso del camino de Aprender (1.36.0). */
    data object PathNext : AppRoute
    data object About : AppRoute
}

class MainActivity : AppCompatActivity() {

    private val viewModel: NewsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ErrorLog.installUncaughtHandler(applicationContext)
        PeriodicSyncWorker.schedule(applicationContext)
        // 1.16.0: bloqueos y cierres nativos de la vez anterior, arranque y bases de datos.
        dev.cpsaul.noticias.diagnostics.StabilityMonitor.onLaunch(applicationContext)
        // 1.17.0: resumen diario e informe semanal, si están activados.
        dev.cpsaul.noticias.digest.DigestCenter.schedule(applicationContext)
        // 1.34.0: con la app en pantalla se mira la red, para pasar a «sin conexión» y volver solo.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { viewModel.watchNetwork() }
        }
        // 1.40.0: la antigüedad de las noticias («3 h») avanza con la app en pantalla.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { dev.cpsaul.noticias.ui.components.NewsClock.run() }
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos { }
                dev.cpsaul.noticias.diagnostics.StabilityMonitor.onFirstFrame(applicationContext)
            }
            PulsoTheme(themeMode = uiState.settings.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        dev.cpsaul.noticias.ui.components.LocalAppShortcuts provides shortcuts
                    ) { PulsoAppShell(viewModel = viewModel) }
                }
            }
        }
    }

    /** Atajos de teclado (1.39.0). Llega aquí solo lo que no ha usado nadie: ni un campo de texto ni un botón. */
    private val shortcuts = kotlinx.coroutines.flow.MutableSharedFlow<AppShortcut>(extraBufferCapacity = 8)

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val shortcut = appShortcutFor(keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed)
            ?: return super.onKeyDown(keyCode, event)
        // En las pestañas Escape no hace nada: no debe cerrar la app.
        if (shortcut == AppShortcut.BACK) {
            if (onBackPressedDispatcher.hasEnabledCallbacks()) onBackPressedDispatcher.onBackPressed()
        } else {
            shortcuts.tryEmit(shortcut)
        }
        return true
    }

    /** Los atajos, en la ayuda de teclado del sistema (Meta + /). */
    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val ctrl = android.view.KeyEvent.META_CTRL_ON
        fun item(label: Int, key: Int, modifiers: Int = 0) = android.view.KeyboardShortcutInfo(getString(label), key, modifiers)
        data += android.view.KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                item(R.string.nav_briefing, android.view.KeyEvent.KEYCODE_1, ctrl),
                item(R.string.nav_feed, android.view.KeyEvent.KEYCODE_2, ctrl),
                item(R.string.nav_learn, android.view.KeyEvent.KEYCODE_3, ctrl),
                item(R.string.shortcut_find, android.view.KeyEvent.KEYCODE_F, ctrl),
                item(R.string.reader_next_article, android.view.KeyEvent.KEYCODE_J),
                item(R.string.reader_previous_article, android.view.KeyEvent.KEYCODE_K),
                item(R.string.shortcut_page_down, android.view.KeyEvent.KEYCODE_SPACE),
                item(R.string.action_back, android.view.KeyEvent.KEYCODE_ESCAPE)
            )
        )
    }

    override fun onStart() {
        super.onStart()
        // Al abrir o volver a la app: noticias al día si llevan más de 30 minutos sin actualizarse.
        viewModel.syncIfStale()
        // 1.15.0: trae lo que hiciste en otro móvil (si la sincronización está activada).
        dev.cpsaul.noticias.backup.BackupManager.onAppForeground(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        // 1.15.0: sube lo que hiciste aquí, para el otro móvil.
        if (!isChangingConfigurations) dev.cpsaul.noticias.backup.BackupManager.onAppBackground(applicationContext)
    }
}

/** Clave del estado guardado de las pestañas de inicio (ver SaveableStateProvider en PulsoAppShell). */
private const val HOME_STATE_KEY = "home_tabs"

/**
 * El artículo con el cuerpo entero (1.26.0): las listas lo traen recortado para abrir rápido.
 * Mientras llega (una lectura por id) se enseña el de la lista; nunca el de otro artículo.
 */
@Composable
private fun rememberFullArticle(
    viewModel: NewsViewModel,
    article: dev.cpsaul.noticias.data.local.ArticleEntity?
): dev.cpsaul.noticias.data.local.ArticleEntity? {
    if (article == null) return null
    // Si ya se preparó (vecino del que lees, o abierto antes), sale entero desde el primer fotograma.
    val initial = remember(article.id) { viewModel.cachedFullArticle(article) ?: article }
    val full by androidx.compose.runtime.produceState(initial, article) {
        value = try {
            viewModel.readerArticle(article)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            article
        }
    }
    return full.takeIf { it.id == article.id } ?: article
}

/**
 * Cronología y «cómo lo cuentan» del artículo (1.15.0). Se calcula fuera del hilo de la interfaz
 * y se rehace cuando cambian los artículos guardados.
 */
@Composable
private fun rememberStoryContext(
    viewModel: NewsViewModel,
    article: dev.cpsaul.noticias.data.local.ArticleEntity,
    articles: List<dev.cpsaul.noticias.data.local.ArticleEntity>
): dev.cpsaul.noticias.domain.engine.StoryContext {
    val context by androidx.compose.runtime.produceState(
        dev.cpsaul.noticias.domain.engine.StoryContext.EMPTY,
        article.id,
        articles
    ) {
        value = runCatching { viewModel.storyContextFor(article) }
            .getOrDefault(dev.cpsaul.noticias.domain.engine.StoryContext.EMPTY)
    }
    return context
}

/** Tiempo sin desplazamiento (ni inercia) para dar la pantalla por quieta. */
private const val STILL_MS = 250L

/** Cuenta los desplazamientos del lector, sin consumirlos, para saber cuándo está quieto. */
private class ScrollWatch : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    private var scrolls = 0

    override fun onPreScroll(
        available: androidx.compose.ui.geometry.Offset,
        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
    ): androidx.compose.ui.geometry.Offset {
        scrolls++
        return androidx.compose.ui.geometry.Offset.Zero
    }

    suspend fun awaitStill() {
        do {
            val before = scrolls
            kotlinx.coroutines.delay(STILL_MS)
        } while (scrolls != before)
    }
}

/** El último píxel de la animación de las pestañas (en fracción del ancho). */
private const val HOME_SHIFT_THRESHOLD = 0.001f

/**
 * Qué estado enseñan las pestañas mientras se lee otra cosa: el de cuando se dejaron, puesto al día solo
 * si cambian las noticias y con la animación ya quieta. Así la palabra que suena o la IA trabajando en el
 * lector no repintan unas listas que no se ven.
 */
private class HomeStateHolder(private var held: dev.cpsaul.noticias.ui.viewmodel.NewsUiState) {
    fun pick(
        live: dev.cpsaul.noticias.ui.viewmodel.NewsUiState,
        onScreen: Boolean,
        hidden: Boolean
    ): dev.cpsaul.noticias.ui.viewmodel.NewsUiState {
        when {
            onScreen -> held = live
            // Sin el indicador de actualizar: su animación seguiría girando sin que nadie la vea.
            hidden && (live.articles !== held.articles || live.briefingStories !== held.briefingStories || held.isSyncing) ->
                held = live.copy(isSyncing = false, playbackState = held.playbackState)
        }
        return held
    }
}

/** Mueve las pestañas con el empuje lateral y, escondidas, no las dibuja ni las deja tocar o leer. */
private fun Modifier.homeLayer(hidden: Boolean, shift: androidx.compose.runtime.State<Float>): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (!hidden) placeable.placeWithLayer(0, 0) { translationX = shift.value * placeable.width }
        }
    }
    .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)

/** Un solo estado vacío para todos: uno nuevo en cada repintado hacía repintar el lector entero. */
private val NoAiState = ArticleAiState()
private val NoFactCheckState = ArticleFactCheckState()
private val NoLearningState = dev.cpsaul.noticias.ui.viewmodel.ArticleLearningState()

/** Pestaña de Aprender. */
private const val LEARN_TAB = 2

/** El panel del artículo en pantallas anchas (pruebas). */

/** Perfil, Ajustes, listas y prácticas: en pantallas anchas, una columna centrada en vez de filas kilométricas. */
@Composable
private fun RouteColumn(limited: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val wide = limited && LocalConfiguration.current.screenWidthDp.dp > dev.cpsaul.noticias.ui.components.SINGLE_COLUMN_MAX_WIDTH
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (wide) Modifier.background(androidx.compose.material3.MaterialTheme.colorScheme.background) else Modifier),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = (if (wide) Modifier.widthIn(max = dev.cpsaul.noticias.ui.components.SINGLE_COLUMN_MAX_WIDTH) else Modifier)
                .fillMaxSize()
        ) { content() }
    }
}

@Composable
private fun PulsoAppShell(viewModel: NewsViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val layout = dev.cpsaul.noticias.ui.components.rememberAdaptiveLayout()

    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    // Aprender (1.36.0): la práctica abierta desde su portada y si forma parte del camino («Empezar»)
    var activePractice by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<LearningPractice?>(null) }
    var pathSession by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var currentRoute by androidx.compose.runtime.saveable.rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver(
            save = { route ->
                when (route) {
                    AppRoute.Home -> "home"
                    is AppRoute.ArticleDetail -> "detail:${route.articleId}"
                    AppRoute.Profile -> "profile"
                    AppRoute.Saved -> "saved"
                    is AppRoute.ReadingList -> "list:${route.listId}"
                    AppRoute.Settings -> "settings"
                    AppRoute.FeedsManage -> "feeds"
                    AppRoute.LearningVocab -> "learning_vocab"
                    AppRoute.Search -> "search"
                    AppRoute.Review -> "review"
                    AppRoute.Dictation -> "dictation"
                    AppRoute.Grammar -> "grammar"
                    AppRoute.Writing -> "writing"
                    AppRoute.Pronunciation -> "pronunciation"
                    AppRoute.Forms -> "forms"
                    AppRoute.Numbers -> "numbers"
                    AppRoute.WordOrder -> "word_order"
                    AppRoute.PathNext -> "path_next"
                    AppRoute.About -> "about"
                }
            },
            restore = { saved ->
                when {
                    saved.startsWith("detail:") -> AppRoute.ArticleDetail(saved.removePrefix("detail:"))
                    saved == "profile" -> AppRoute.Profile
                    saved == "saved" -> AppRoute.Saved
                    saved.startsWith("list:") -> AppRoute.ReadingList(saved.removePrefix("list:"))
                    saved == "settings" -> AppRoute.Settings
                    saved == "feeds" -> AppRoute.FeedsManage
                    saved == "learning_vocab" -> AppRoute.LearningVocab
                    saved == "search" -> AppRoute.Search
                    saved == "review" -> AppRoute.Review
                    saved == "dictation" -> AppRoute.Dictation
                    saved == "grammar" -> AppRoute.Grammar
                    saved == "writing" -> AppRoute.Writing
                    saved == "pronunciation" -> AppRoute.Pronunciation
                    saved == "forms" -> AppRoute.Forms
                    saved == "numbers" -> AppRoute.Numbers
                    saved == "word_order" -> AppRoute.WordOrder
                    saved == "path_next" -> AppRoute.PathNext
                    saved == "about" -> AppRoute.About
                    else -> AppRoute.Home
                }
            }
        )
    ) { mutableStateOf<AppRoute>(AppRoute.Home) }
    val homeStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    // Desde dónde se abrió el artículo: "home", "profile" o "saved" (los Guardados viven en el Perfil)
    var detailOrigin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("home") }
    val detailReturnRoute: AppRoute = when {
        detailOrigin == "profile" -> AppRoute.Profile
        detailOrigin == "saved" -> AppRoute.Saved
        detailOrigin == "search" -> AppRoute.Search
        detailOrigin.startsWith("list:") -> AppRoute.ReadingList(detailOrigin.removePrefix("list:"))
        else -> AppRoute.Home
    }
    // Vocabulario se abre desde Aprender o desde el Perfil y vuelve a donde estabas
    // Lo que suena, visible fuera de su artículo (2.1.0)
    var readerShownId by remember { mutableStateOf<String?>(null) }
    var readerCovered by remember { mutableStateOf(false) }
    var readerJumpTo by remember { mutableStateOf<String?>(null) }
    var showListenQueue by remember { mutableStateOf(false) }
    val listenQueueActions = remember {
        dev.cpsaul.noticias.ui.components.ListenQueueActions(
            isQueued = { it in viewModel.uiState.value.listenQueue },
            canQueue = { id -> viewModel.uiState.value.playbackState.let { it.articleId != id || it.totalItems == 0 } },
            toggle = viewModel::toggleInListenQueue,
            size = { viewModel.uiState.value.listenQueue.size },
            open = { showListenQueue = true }
        )
    }

    fun openDetail(id: String, origin: String) {
        detailOrigin = origin
        currentRoute = AppRoute.ArticleDetail(id)
    }

    val photoErrorText = stringResource(R.string.profile_photo_error)

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.Home) {
            activePractice = null
            pathSession = false
        }
    }

    fun startPractice(practice: LearningPractice, inPath: Boolean) {
        activePractice = practice
        pathSession = inPath
        currentRoute = when (practice) {
            LearningPractice.REVIEW, LearningPractice.DECK -> {
                viewModel.startReviewSession()
                AppRoute.Review
            }
            LearningPractice.DICTATION -> {
                viewModel.startDictation()
                AppRoute.Dictation
            }
            LearningPractice.NUMBERS -> {
                viewModel.startNumbersPractice()
                AppRoute.Numbers
            }
            LearningPractice.FORMS -> {
                viewModel.startFormsPractice()
                AppRoute.Forms
            }
            LearningPractice.GRAMMAR -> {
                viewModel.startGrammarPractice()
                AppRoute.Grammar
            }
            LearningPractice.WORD_ORDER -> {
                viewModel.startWordOrderPractice()
                AppRoute.WordOrder
            }
            LearningPractice.PRONUNCIATION -> {
                viewModel.startPronunciation()
                AppRoute.Pronunciation
            }
            LearningPractice.WRITING -> {
                viewModel.startWritingPractice()
                AppRoute.Writing
            }
        }
    }

    fun startDeck(key: String, inPath: Boolean) {
        activePractice = LearningPractice.DECK
        pathSession = inPath
        viewModel.startDeckReview(key)
        currentRoute = AppRoute.Review
    }

    /**
     * Salir de una práctica: a la portada de Aprender o, en el camino, al paso siguiente si esta ya
     * está hecha ([done]) o no tenía material ([empty]).
     */
    fun closePractice(done: Boolean, empty: Boolean, end: () -> Unit) {
        val practice = activePractice
        val goOn = pathSession && practice != null && (done || empty)
        if (goOn && empty && practice != null) viewModel.skipPracticeStep(practice)
        end()
        currentRoute = if (goOn) AppRoute.PathNext else AppRoute.Home
    }

    fun openUrl(url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        runCatching {
            androidx.browser.customtabs.CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, uri)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
    }

    fun shareArticle(article: dev.cpsaul.noticias.data.local.ArticleEntity) {
        runCatching {
            val text = if (article.url.startsWith("http")) "${article.title}\n${article.url}" else article.title
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, article.title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }
    }

    /** Exporta el aprendizaje con su nombre y tipo (antes salía como «pulso-feeds.opml»). */
    fun shareText(text: String, subject: String, mime: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }
    }

    /** 1.13.3: comparte el .txt del informe de errores como archivo (FileProvider). */
    fun shareErrorReport(file: java.io.File) {
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }
    }

    fun shareOpml(opmlXml: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/xml"
                putExtra(Intent.EXTRA_SUBJECT, "devoile-feeds.opml")
                putExtra(Intent.EXTRA_TEXT, opmlXml)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }
    }

    // 1.16.0: si Pulse se cerró por un error la última vez, se ofrece mandar el informe una vez.
    val crashNotice by dev.cpsaul.noticias.diagnostics.StabilityMonitor.crashNotice.collectAsStateWithLifecycle()
    val crashRes = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(crashNotice) {
        if (!crashNotice) return@LaunchedEffect
        dev.cpsaul.noticias.diagnostics.StabilityMonitor.dismissCrashNotice()
        val result = snackbarHostState.showSnackbar(
            message = crashRes.getString(R.string.estabilidad_crash_notice),
            actionLabel = crashRes.getString(R.string.estabilidad_crash_action),
            withDismissAction = true,
            duration = androidx.compose.material3.SnackbarDuration.Long
        )
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
            viewModel.exportErrorReports(::shareErrorReport)
        }
    }

    BackHandler(enabled = currentRoute != AppRoute.Home) {
        currentRoute = when (currentRoute) {
            AppRoute.About -> AppRoute.Settings
            AppRoute.LearningVocab -> AppRoute.Home
            AppRoute.Settings, AppRoute.FeedsManage, AppRoute.Saved, is AppRoute.ReadingList -> AppRoute.Profile
            AppRoute.Review -> {
                viewModel.endReviewSession()
                AppRoute.Home
            }
            AppRoute.Dictation -> {
                viewModel.endDictation()
                AppRoute.Home
            }
            AppRoute.Grammar -> {
                viewModel.endGrammarPractice()
                AppRoute.Home
            }
            AppRoute.Forms -> {
                viewModel.endFormsPractice()
                AppRoute.Home
            }
            AppRoute.Numbers -> {
                viewModel.endNumbersPractice()
                AppRoute.Home
            }
            AppRoute.WordOrder -> {
                viewModel.endWordOrderPractice()
                AppRoute.Home
            }
            AppRoute.Writing -> {
                viewModel.endWritingPractice()
                AppRoute.Home
            }
            AppRoute.Pronunciation -> {
                viewModel.endPronunciation()
                AppRoute.Home
            }
            AppRoute.PathNext -> {
                viewModel.endReviewSession()
                AppRoute.Home
            }
            is AppRoute.ArticleDetail -> detailReturnRoute
            else -> AppRoute.Home
        }
    }

    val destinations = remember {
        listOf(
            NavDestination(0, R.string.nav_briefing, Icons.Default.Newspaper),
            NavDestination(1, R.string.nav_feed, Icons.Default.DynamicFeed),
            NavDestination(2, R.string.nav_learn, Icons.Default.School)
        )
    }

    // §6.2 Empuje lateral sin rebote (nunca superposición ni scale/fade)
    val pushSpec = remember {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
            visibilityThreshold = IntOffset.VisibilityThreshold
        )
    }

    AppShortcutEffect { shortcut ->
        val atHome = currentRoute == AppRoute.Home
        when (shortcut) {
            AppShortcut.TAB_PORTADA -> if (atHome) selectedTab = 0
            AppShortcut.TAB_ARTICLES -> if (atHome) selectedTab = 1
            AppShortcut.TAB_LEARN -> if (atHome) selectedTab = LEARN_TAB
            // Con un artículo abierto, busca dentro de él (lo atiende el lector).
            AppShortcut.FIND -> if (atHome) currentRoute = AppRoute.Search
            else -> Unit
        }
    }

    /**
     * El lector con su paso de un artículo a otro y su botón de IA, siempre a pantalla completa.
     * [entered]: ya no se está moviendo la pantalla.
     */
    @Composable
    fun ArticleReader(
        uiState: dev.cpsaul.noticias.ui.viewmodel.NewsUiState,
        openId: String,
        origin: String,
        entered: Boolean,
        onOpenRelated: (String) -> Unit,
        onBack: () -> Unit,
        onMissing: () -> Unit
    ) {
        var shownId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(openId) }
        // La lista que recorres se fija al abrir (1.37.0): antes se volvía a filtrar entera en el
        // hilo de la interfaz con cada cambio de estado, y al marcar el artículo como leído la
        // Portada se reordenaba y cambiaba el «siguiente» a mitad de lectura.
        val listIds = remember(uiState.hasLoadedArticles) {
            val opened = when {
                origin == "search" -> uiState.articlesMatchingSearch()
                origin.startsWith("list:") -> uiState.readingListArticles(origin.removePrefix("list:"))
                origin != "home" -> uiState.bookmarkedArticles
                selectedTab == 0 -> uiState.briefingArticles
                else -> uiState.filteredArticles()
            }
            (if (opened.any { it.id == shownId }) opened else uiState.articles).map { it.id }
        }
        val pagerArticles = remember(listIds, uiState.articles) {
            val byId = uiState.articles.associateBy { it.id }
            listIds.mapNotNull { byId[it] }
        }
        val initialIndex = pagerArticles.indexOfFirst { it.id == shownId }
        if (initialIndex >= 0 && pagerArticles.isNotEmpty()) {
            val feedTitlesById = uiState.feedTitlesById
            // Sin guardar el número de página (1.39.0): al girar la pantalla la Portada puede venir en
            // otro orden y ese número sería otro artículo. Se vuelve por [shownId].
            val pageCount by androidx.compose.runtime.rememberUpdatedState(pagerArticles.size)
            val articlePagerState = remember {
                androidx.compose.foundation.pager.PagerState(currentPage = initialIndex) { pageCount }
            }
            // Página en la que se está leyendo: ni a mitad de gesto ni durante la entrada.
            val activePage = if (entered) articlePagerState.settledPage else -1
            val currentArticle = rememberFullArticle(viewModel, pagerArticles.getOrNull(articlePagerState.currentPage))
            var showFixedAiMenu by remember { mutableStateOf(false) }
            val cancelledText = stringResource(R.string.ai_operation_cancelled)
            val appLocaleLang = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language.ifBlank { "es" }

            LaunchedEffect(articlePagerState.settledPage, listIds) {
                pagerArticles.getOrNull(articlePagerState.settledPage)?.let {
                    shownId = it.id
                    viewModel.markArticleRead(it)
                    viewModel.completeOpenedArticle(it)
                }
            }
            AppShortcutEffect(enabled = activePage >= 0) { shortcut ->
                val step = when (shortcut) {
                    AppShortcut.NEXT_ARTICLE -> 1
                    AppShortcut.PREVIOUS_ARTICLE -> -1
                    else -> 0
                }
                val target = articlePagerState.currentPage + step
                if (step != 0 && target in pagerArticles.indices) articlePagerState.animateScrollToPage(target)
            }
            // Los artículos vecinos se dejan listos (leídos, limpios y montados fuera de la vista) en
            // cuanto te paras en uno, de uno en uno: al deslizar solo hay que moverlos. Montar uno
            // cuesta un fotograma largo, así que se espera a que la pantalla esté quieta.
            val scrollWatch = remember { ScrollWatch() }
            val readyPages = remember { androidx.compose.runtime.mutableStateSetOf<Int>() }
            LaunchedEffect(activePage, listIds) {
                if (activePage < 0) return@LaunchedEffect
                readyPages.removeAll { kotlin.math.abs(it - activePage) > 1 }
                readyPages.add(activePage)
                for (near in listOf(activePage + 1, activePage - 1)) {
                    val article = pagerArticles.getOrNull(near) ?: continue
                    runCatching { viewModel.readerArticle(article) }
                    scrollWatch.awaitStill()
                    readyPages.add(near)
                }
            }
            // «Lectura continua» (1.21.0): al escuchar, el siguiente artículo es el de esta lista
            // y, cuando el audio pasa a él, la página pasa también.
            LaunchedEffect(listIds) { viewModel.setReaderList(listIds) }
            val staleListenAdvance = remember { uiState.listenAdvance }
            LaunchedEffect(uiState.listenAdvance) {
                val advance = uiState.listenAdvance ?: return@LaunchedEffect
                // Si mientras tanto lees otro artículo, la página no se mueve (2.1.0).
                val following = pagerArticles.getOrNull(articlePagerState.currentPage)?.id == advance.from
                if (advance !== staleListenAdvance && following) {
                    val idx = pagerArticles.indexOfFirst { it.id == advance.to }
                    if (idx >= 0 && idx != articlePagerState.currentPage) {
                        articlePagerState.animateScrollToPage(idx)
                    }
                }
                viewModel.consumeListenAdvance()
            }
            // Tocar la barra de lo que suena: a su página si está en esta lista; si no, se abre aparte.
            LaunchedEffect(readerJumpTo) {
                val target = readerJumpTo ?: return@LaunchedEffect
                val idx = pagerArticles.indexOfFirst { it.id == target }
                if (idx >= 0) articlePagerState.scrollToPage(idx) else onOpenRelated(target)
                readerJumpTo = null
            }
            var findOpen by remember { mutableStateOf(false) }
            val covered = showFixedAiMenu || findOpen ||
                uiState.articleAiStates[currentArticle?.id]?.askPanelOpen == true
            // Al abrir un artículo desde otro hay dos lectores un momento: manda el que entra.
            val onTop = (currentRoute as? AppRoute.ArticleDetail)?.articleId == openId
            if (onTop) androidx.compose.runtime.SideEffect {
                readerShownId = currentArticle?.id
                readerCovered = covered
            }
            Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollWatch)) {
                PagerGestureSlop(articlePagerState) { userScrollEnabled ->
                    HorizontalPager(
                        state = articlePagerState,
                        beyondViewportPageCount = 1,
                        userScrollEnabled = userScrollEnabled,
                        flingBehavior = quickPagerFling(articlePagerState),
                        key = { idx -> pagerArticles.getOrNull(idx)?.id ?: "empty_$idx" },
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        // Una vecina aún sin preparar no se monta a mitad de gesto: solo si ya asoma.
                        val shown by remember(page) {
                            androidx.compose.runtime.derivedStateOf {
                                val position = articlePagerState.currentPage + articlePagerState.currentPageOffsetFraction
                                page in readyPages || kotlin.math.abs(page - position) < 1f
                            }
                        }
                        if (!shown) {
                            Box(modifier = Modifier.fillMaxSize())
                            return@HorizontalPager
                        }
                        val article = rememberFullArticle(viewModel, pagerArticles.getOrNull(page))
                            ?: return@HorizontalPager
                        // TalkBack (1.21.0): deslizar entre artículos también como acciones del lector.
                        val nextArticleLabel = stringResource(R.string.reader_next_article)
                        val prevArticleLabel = stringResource(R.string.reader_previous_article)
                        val readerPagerScope = androidx.compose.runtime.rememberCoroutineScope()
                        val pageActions = remember(page, pagerArticles.lastIndex, nextArticleLabel, prevArticleLabel) {
                            buildList {
                                if (page < pagerArticles.lastIndex) add(
                                    androidx.compose.ui.semantics.CustomAccessibilityAction(nextArticleLabel) {
                                        readerPagerScope.launch { articlePagerState.animateScrollToPage(page + 1) }
                                        true
                                    }
                                )
                                if (page > 0) add(
                                    androidx.compose.ui.semantics.CustomAccessibilityAction(prevArticleLabel) {
                                        readerPagerScope.launch { articlePagerState.animateScrollToPage(page - 1) }
                                        true
                                    }
                                )
                            }
                        }
                        PageContentSlop {
                            val story = rememberStoryContext(viewModel, article, uiState.articles)
                            ArticleDetailScreen(
                                modifier = Modifier.semantics { customActions = pageActions },
                                article = article,
                                sourceName = feedTitlesById[article.feedId] ?: article.author.orEmpty(),
                                textScale = uiState.settings.readerTextScale,
                                onSetTextScale = viewModel::setReaderTextScale,
                                themeMode = uiState.settings.themeMode,
                                onSetThemeMode = viewModel::setThemeMode,
                                timelineArticles = story.chronology,
                                coverageArticles = story.coverage,
                                feedTitlesById = feedTitlesById,
                                readingLists = uiState.readingLists,
                                listsWithArticle = remember(uiState.readingListItems, article.id) { uiState.listsContaining(article.id) },
                                onToggleInReadingList = { viewModel.toggleInReadingList(it, article) },
                                onCreateReadingList = { viewModel.createReadingList(it, article) },
                                aiState = uiState.articleAiStates[article.id] ?: NoAiState,
                                factCheckState = uiState.articleFactCheckStates[article.id] ?: NoFactCheckState,
                                onFactCheckSheetShown = { viewModel.consumeFactCheckSheetRequest(article.id) },
                                onTextReportShown = { viewModel.consumeTextReportRequest(article.id) },
                                onCheckOriginalPage = { viewModel.checkOriginalPage(article) },
                                cloudAllowed = uiState.cloudAllowedInAiHub || uiState.chatGptSession?.hasPlanUsagePermission == true,
                                showBackButton = true,
                                showTopBar = true,
                                onBack = onBack,
                                onToggleBookmark = { viewModel.toggleBookmark(article) },
                                onSummarize = { viewModel.summarizeArticle(article) },
                                onQuickAction = { viewModel.runQuickAction(article, it) },
                                onAskQuestion = { viewModel.askArticle(article, it) },
                                onAskPanelRequestHandled = { viewModel.consumeAskPanelRequest(article.id) },
                                onAskPanelVisibilityChanged = { viewModel.setAskPanelOpen(article.id, it) },
                                onAnalyzeContrast = { viewModel.analyzeContrast(article) },
                                onStopAi = { viewModel.cancelActiveAiTask(article.id, it) },
                                onVerifyClaims = { viewModel.verifyArticle(article, it) },
                                onRecheckFactCheckers = { viewModel.recheckWithFactCheckers(article, it) },
                                onOpenUrl = ::openUrl,
                                onShareArticle = ::shareArticle,
                                onSelectRelatedArticle = { onOpenRelated(it.id) },
                                learningPrefs = uiState.settings.learning,
                                learningState = uiState.articleLearningStates[article.id] ?: NoLearningState,
                                playbackState = uiState.playbackState.forReader(article.id),
                                isActive = page == activePage,
                                onSelectVersion = { v, c -> viewModel.requestArticleVariant(article, v, c) },
                                onTapWord = { w, s, e, sent -> viewModel.lookupWordInArticle(article, w, s, e, sent) },
                                onLongPressSentence = { sent, ctx -> viewModel.analyzeSentenceInArticle(article, sent, ctx) },
                                onDismissLookup = { viewModel.dismissLookupAndSentence(article.id) },
                                onToggleSaveWord = { vocabId, save -> viewModel.toggleSaveLookupWord(article.id, vocabId, save) },
                                onMarkWordKnown = { vocabId -> viewModel.markVocabularyKnown(vocabId, true) },
                                onSpeakWord = viewModel::speakWord,
                                onPlayAudio = { viewModel.playArticleAudio(article) },
                                onListenArticle = { viewModel.playArticleAudio(article, podcast = true) },
                                onPauseAudio = viewModel::pauseArticleAudio,
                                onResumeAudio = { viewModel.resumeArticleAudio(article) },
                                onFindVisibilityChanged = { findOpen = it },
                                onNextSentence = viewModel::nextAudioSentence,
                                onStopAudio = viewModel::stopArticleAudio,
                                onSetAudioSpeed = viewModel::setAudioSpeed,
                                onPrevSentence = viewModel::previousAudioSentence,
                                onSelectBimodal = viewModel::setBimodalMode,
                                onGenerateComprehension = { viewModel.loadComprehensionQuestions(article) },
                                onReviewArticleWords = {
                                    viewModel.startArticleReview(article.id)
                                    currentRoute = AppRoute.Review
                                },
                                onAddArticleWords = { viewModel.addArticleWords(article) },
                                onEstimateCoverage = { viewModel.estimateCoverageForArticle(article) },
                                onShowOriginal = { viewModel.showOriginalText(article.id) },
                                onShowTranslation = { viewModel.translateArticle(article) },
                                translator = uiState.defaultTranslator,
                                deepLAvailable = uiState.deepLAvailable,
                                onTranslationOffer = { viewModel.acceptTranslationOffer(article) },
                                onTranslateWithDeepL = { viewModel.translateArticle(article, dev.cpsaul.noticias.ai.ArticleTranslator.DEEPL) },
                                onLearningSheetShown = { viewModel.consumeLearningSheetRequest(article.id) },
                                learningMarkedWords = uiState.learningMarkedWords,
                                learningNewWords = uiState.learningNewWords,
                                onLookupWithAi = viewModel::lookupLastWordWithAi,
                                onSelectKaraoke = viewModel::setKaraokeMode,
                                onPlaySentence = { viewModel.playSentenceInArticle(article, it) },
                                showFloatingAiButton = false
                            )
                        }
                    }
                }
                // Con el menú de IA abierto, el artículo se oscurece y tocar fuera lo cierra (G12)
                if (showFixedAiMenu) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(androidx.compose.material3.MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = { showFixedAiMenu = false }
                            )
                    )
                }
                if (currentArticle != null) {
                    dev.cpsaul.noticias.ui.screens.FloatingAiActionHub(
                        aiState = uiState.articleAiStates[currentArticle.id] ?: NoAiState,
                        isWorking = uiState.articleAiStates[currentArticle.id]?.isLoading == true ||
                            uiState.articleLearningStates[currentArticle.id]?.isVariantLoading == true,
                        cancelledText = cancelledText,
                        expanded = showFixedAiMenu,
                        onToggleExpanded = {
                            showFixedAiMenu = !showFixedAiMenu
                            // Con el menú abierto, «Preguntar» se cierra para no quedar debajo.
                            if (showFixedAiMenu) viewModel.requestAskPanel(currentArticle.id, open = false)
                        },
                        onDismiss = { showFixedAiMenu = false },
                        onSummarize = { viewModel.summarizeArticle(currentArticle) },
                        onQuickAction = { viewModel.runQuickAction(currentArticle, it) },
                        onAnalyzeContrast = { viewModel.analyzeContrast(currentArticle) },
                        onCheckFactCheckers = {
                            viewModel.openFactCheckers(currentArticle, appLocaleLang)
                        },
                        onOpenTextReport = { viewModel.openTextReport(currentArticle.id) },
                        onStopAi = { viewModel.cancelActiveAiTask(currentArticle.id, cancelledText) },
                        translator = uiState.defaultTranslator,
                        onAsk = { viewModel.requestAskPanel(currentArticle.id, open = true) },
                        onOpenLearning = if (uiState.settings.learning.enabled) {
                            { viewModel.openLearningOptions(currentArticle) }
                        } else null,
                        // «Escuchar» a la izquierda del botón de IA; mientras suena, el minirreproductor ocupa su sitio
                        // y con «Preguntar» abierto se oculta para no tapar el cuadro.
                        onListen = if ((uiState.playbackState.articleId == currentArticle.id && uiState.playbackState.totalItems > 0) ||
                            uiState.articleAiStates[currentArticle.id]?.askPanelOpen == true
                        ) {
                            null
                        } else {
                            { viewModel.playArticleAudio(currentArticle, podcast = true) }
                        },
                        onToggleQueued = if (uiState.playbackState.totalItems > 0 || uiState.listenQueue.isNotEmpty()) {
                            { viewModel.toggleInListenQueue(currentArticle.id) }
                        } else {
                            null
                        },
                        isQueued = currentArticle.id in uiState.listenQueue,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            // Con «Preguntar» abierto sube con el teclado, justo debajo del cuadro (1.12.5).
                            .then(
                                if (uiState.articleAiStates[currentArticle.id]?.askPanelOpen == true) Modifier.imePadding() else Modifier
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        } else {
            // Sin las noticias cargadas aún (la app se recupera tras cerrarla el sistema), se espera.
            LaunchedEffect(openId, uiState.hasLoadedArticles) {
                if (uiState.hasLoadedArticles) onMissing()
            }
        }
    }

    val playback = uiState.playbackState
    val audioLoaded = playback.totalItems > 0
    val articlesById = remember(uiState.articles) { uiState.articles.associateBy { it.id } }
    val queuedArticles = remember(uiState.listenQueue, articlesById) { uiState.listenQueue.mapNotNull { articlesById[it] } }
    // Con algo cargado o en cola hay barra, salvo donde ya están sus controles: en el propio artículo
    // (la píldora) y, si es el resumen de Portada, en Portada (su tira).
    val hasListening = audioLoaded || queuedArticles.isNotEmpty()
    val portadaAudio = playback.isPortadaAudio()
    val showNowPlaying = hasListening && when {
        currentRoute is AppRoute.ArticleDetail -> !readerCovered && !(audioLoaded && readerShownId == playback.articleId)
        currentRoute == AppRoute.Home -> !(portadaAudio && selectedTab == 0)
        else -> true
    }
    val nowPlayingInset = if (hasListening) dev.cpsaul.noticias.ui.components.NOW_PLAYING_HEIGHT + 8.dp else 0.dp
    // Encima de la píldora de pestañas o de la fila del botón de IA; donde no hay nada, abajo del todo.
    val overBottomRow = currentRoute is AppRoute.ArticleDetail ||
        (currentRoute == AppRoute.Home && !layout.useRail && !layout.topTabs)
    val nowPlayingBottom by androidx.compose.animation.core.animateDpAsState(
        if (overBottomRow) 82.dp else 8.dp,
        label = "now_playing_bottom"
    )
    val snackbarBottomOffset = (if (currentRoute == AppRoute.Home || currentRoute is AppRoute.ArticleDetail) 76.dp else 0.dp) +
        (if (showNowPlaying) nowPlayingInset else 0.dp)

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = snackbarBottomOffset)
            )
        }
    ) { outerPadding ->
        val routeTransition = androidx.compose.animation.core.updateTransition(currentRoute, label = "pulso_route_push")
        // Portada, Artículos y Aprender se quedan montadas debajo mientras lees (1.37.0). Antes se
        // desmontaban al entrar en un artículo y al volver se rehacían enteras en el primer fotograma de la
        // animación: ese era el tirón al salir. Se mueven con el mismo empuje lateral que la otra pantalla.
        val homeOnScreen = currentRoute == AppRoute.Home
        // `isRunning` no basta: al cambiar de pantalla sigue en falso hasta el fotograma siguiente, y las
        // pestañas desaparecían ese fotograma antes de empezar a moverse (el parpadeo al abrir, 2.2.2).
        val routeSettled = !routeTransition.isRunning && routeTransition.currentState == currentRoute
        val homeHidden = !homeOnScreen && routeSettled
        val homeShift = routeTransition.animateFloat(
            transitionSpec = {
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                    visibilityThreshold = HOME_SHIFT_THRESHOLD
                )
            },
            label = "home_push"
        ) { route -> if (route == AppRoute.Home) 0f else -1f }
        var homeOpened by remember { mutableStateOf(homeOnScreen) }
        if (homeOnScreen) homeOpened = true
        val homeState = remember { HomeStateHolder(uiState) }.pick(uiState, homeOnScreen, homeHidden)

        val homeContent: @Composable (dev.cpsaul.noticias.ui.viewmodel.NewsUiState) -> Unit = { uiState ->
            // La portada, Artículos y Aprender guardan su estado (posición de cada lista, página y
            // categoría) mientras se lee un artículo u otra pantalla: sin esto, al volver se recreaban
            // desde cero y la lista arrancaba arriba (Saúl, 1.12).
            homeStateHolder.SaveableStateProvider(HOME_STATE_KEY) {
                val onSelectArticle: (String) -> Unit = { id ->
                    uiState.articles.firstOrNull { it.id == id }?.let { viewModel.markArticleRead(it) }
                    openDetail(id, "home")
                }

                val feedTitlesById = uiState.feedTitlesById
                val learnNav = LearnNavigation(
                    onSearch = { currentRoute = AppRoute.Search },
                    onOpenSettings = {
                        viewModel.refreshDiagnosticsAndCloudState()
                        currentRoute = AppRoute.Settings
                    },
                    onOpenVocabulary = {
                        viewModel.refreshLearningStats()
                        currentRoute = AppRoute.LearningVocab
                    },
                    onStartPractice = ::startPractice,
                    onStartDeck = { key -> startDeck(key, inPath = false) }
                )

                // Un solo sitio para las pestañas en todos los tamaños: al girar la pantalla recuperan su
                // posición (con una rama para cada tamaño, Compose no encontraba el estado guardado).
                Row(modifier = Modifier.fillMaxSize()) {
                    if (layout.useRail) {
                        dev.cpsaul.noticias.ui.components.HomeNavigationRail(
                            destinations = destinations,
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it }
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        HomeTabScaffold(
                            selectedTab = selectedTab,
                            onTabChange = { selectedTab = it },
                            uiState = uiState,
                            feedTitlesById = feedTitlesById,
                            viewModel = viewModel,
                            onSelectArticle = onSelectArticle,
                            onShareArticle = ::shareArticle,
                            onOpenUrl = ::openUrl,
                            onProfileClick = { currentRoute = AppRoute.Profile },
                            learnNav = learnNav,
                            bottomPadding = PaddingValues(bottom = outerPadding.calculateBottomPadding() + nowPlayingInset)
                        )
                        if (!layout.useRail && !layout.topTabs) {
                            // Fiordo: píldora flotante con Edición, Artículos y Aprender; Buscar está en la cabecera
                            PillNavigationBar(
                                destinations = destinations,
                                selectedIndex = selectedTab,
                                onSelect = { selectedTab = it },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            }
        }

        if (homeOpened) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .homeLayer(hidden = homeHidden, shift = homeShift)
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    dev.cpsaul.noticias.ui.components.LocalHomeOnScreen provides homeOnScreen,
                    dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout provides layout,
                    dev.cpsaul.noticias.ui.components.LocalListenQueue provides listenQueueActions
                ) { homeContent(homeState) }
            }
        }

        routeTransition.AnimatedContent(
            transitionSpec = {
                val forward = targetState.depth() > initialState.depth() ||
                    (targetState is AppRoute.ArticleDetail && initialState is AppRoute.ArticleDetail)
                if (forward) {
                    slideInHorizontally(pushSpec) { it } togetherWith slideOutHorizontally(pushSpec) { -it }
                } else {
                    slideInHorizontally(pushSpec) { -it } togetherWith slideOutHorizontally(pushSpec) { it }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) { route ->
            androidx.compose.runtime.CompositionLocalProvider(
                dev.cpsaul.noticias.ui.components.LocalListenQueue provides listenQueueActions,
                dev.cpsaul.noticias.ui.components.LocalNowPlayingInset provides nowPlayingInset
            ) {
            // El resto de pantallas acaban donde empieza la barra: así no tapa botones ni la última fila.
            val barSpace = if (hasListening && route != AppRoute.Home && route !is AppRoute.ArticleDetail) {
                nowPlayingInset + 8.dp +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            } else {
                0.dp
            }
            RouteColumn(
                limited = route != AppRoute.Home && route !is AppRoute.ArticleDetail,
                modifier = Modifier.padding(bottom = barSpace).consumeWindowInsets(PaddingValues(bottom = barSpace))
            ) {
            when (route) {
                // Su sitio en la animación; lo que se ve es la capa de debajo.
                AppRoute.Home -> Box(modifier = Modifier.fillMaxSize())

                is AppRoute.ArticleDetail -> ArticleReader(
                    uiState = uiState,
                    openId = route.articleId,
                    origin = detailOrigin,
                    entered = routeSettled,
                    onOpenRelated = { openDetail(it, detailOrigin) },
                    onBack = { currentRoute = detailReturnRoute },
                    onMissing = { currentRoute = detailReturnRoute }
                )

                AppRoute.Profile -> ProfileScreen(
                    profile = uiState.settings.userProfile,
                    feedsCount = uiState.feeds.size,
                    onBack = { currentRoute = AppRoute.Home },
                    onOpenFeedsManage = { currentRoute = AppRoute.FeedsManage },
                    onOpenSettings = {
                        viewModel.refreshDiagnosticsAndCloudState()
                        currentRoute = AppRoute.Settings
                    },
                    onSetName = viewModel::setDisplayName,
                    onSetPhoto = { uri -> viewModel.setProfilePhotoFromUri(uri, photoErrorText) },
                    onRemovePhoto = viewModel::removeProfilePhoto,
                    savedArticles = uiState.bookmarkedArticles,
                    feedTitlesById = uiState.feedTitlesById,
                    onOpenSavedArticle = { article ->
                        viewModel.markArticleRead(article)
                        openDetail(article.id, "profile")
                    },
                    onOpenAllSaved = { currentRoute = AppRoute.Saved },
                    readingLists = uiState.readingLists,
                    readingListCounts = remember(uiState.readingListItems, uiState.articles) {
                        uiState.readingLists.associate { it.id to uiState.readingListArticles(it.id).size }
                    },
                    onOpenReadingList = { currentRoute = AppRoute.ReadingList(it) },
                    onCreateReadingList = { viewModel.createReadingList(it) }
                )

                is AppRoute.ReadingList -> {
                    val listId = route.listId
                    val list = uiState.readingLists.firstOrNull { it.id == listId }
                    val listTitles = uiState.feedTitlesById
                    val isReadLater = listId == dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER
                    var showRename by remember(listId) { mutableStateOf(false) }
                    var showDelete by remember(listId) { mutableStateOf(false) }
                    Scaffold { innerPadding ->
                        SavedScreen(
                            articles = uiState.readingListArticles(listId),
                            feedTitlesById = listTitles,
                            onSelectArticle = { article ->
                                viewModel.markArticleRead(article)
                                openDetail(article.id, "list:$listId")
                            },
                            onToggleBookmark = viewModel::toggleBookmark,
                            onToggleRead = viewModel::toggleArticleRead,
                            onShareArticle = ::shareArticle,
                            onOpenUrl = ::openUrl,
                            bottomPadding = innerPadding,
                            header = {
                                dev.cpsaul.noticias.ui.components.SubScreenTopAppBar(
                                    title = list?.let { dev.cpsaul.noticias.ui.components.readingListName(it) }.orEmpty(),
                                    onBack = { currentRoute = AppRoute.Profile },
                                    actions = {
                                        if (!isReadLater && list != null) {
                                            IconButton(onClick = { showRename = true }) {
                                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.reading_list_rename))
                                            }
                                            IconButton(onClick = { showDelete = true }) {
                                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.reading_list_delete))
                                            }
                                        }
                                    }
                                )
                            },
                            onDeleteArticle = { viewModel.toggleInReadingList(listId, it) },
                            emptyText = if (isReadLater) R.string.reading_list_read_later_empty else R.string.reading_list_empty,
                            deleteLabel = R.string.reading_list_remove
                        )
                    }
                    if (showRename && list != null) {
                        dev.cpsaul.noticias.ui.components.ReadingListNameDialog(
                            title = stringResource(R.string.reading_list_rename),
                            initial = list.name,
                            onConfirm = { name ->
                                viewModel.renameReadingList(listId, name)
                                showRename = false
                            },
                            onDismiss = { showRename = false }
                        )
                    }
                    if (showDelete && list != null) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showDelete = false },
                            title = { Text(stringResource(R.string.reading_list_delete)) },
                            text = { Text(stringResource(R.string.reading_list_delete_body, list.name)) },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    showDelete = false
                                    viewModel.deleteReadingList(listId)
                                    currentRoute = AppRoute.Profile
                                }) {
                                    Text(stringResource(R.string.reading_list_delete), maxLines = 1)
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { showDelete = false }) {
                                    Text(stringResource(R.string.action_cancel), maxLines = 1)
                                }
                            }
                        )
                    }
                }

                AppRoute.Saved -> {
                    val savedTitles = uiState.feedTitlesById
                    Scaffold { innerPadding ->
                        SavedScreen(
                            articles = uiState.bookmarkedArticles,
                            feedTitlesById = savedTitles,
                            onSelectArticle = { article ->
                                viewModel.markArticleRead(article)
                                openDetail(article.id, "saved")
                            },
                            onToggleBookmark = viewModel::toggleBookmark,
                            onToggleRead = viewModel::toggleArticleRead,
                            onShareArticle = ::shareArticle,
                            onOpenUrl = ::openUrl,
                            bottomPadding = innerPadding,
                            header = {
                                dev.cpsaul.noticias.ui.components.SubScreenTopAppBar(
                                    title = stringResource(R.string.nav_saved),
                                    onBack = { currentRoute = AppRoute.Profile }
                                )
                            },
                            onDeleteArticle = viewModel::deleteArticle
                        )
                    }
                }

                AppRoute.Settings -> {
                val aiHubPairLauncher = rememberLauncherForActivityResult(NucleoPairContract()) { accepted ->
                    viewModel.onAiHubPairResult(accepted)
                }
                SettingsScreen(
                    uiState = uiState,
                    onBack = { currentRoute = AppRoute.Profile },
                    onOpenAbout = { currentRoute = AppRoute.About },
                    onStartChatGptSignIn = { viewModel.startChatGptSignIn(::openUrl) },
                    onSignOutChatGpt = viewModel::signOutChatGpt,
                    onSelectAiSource = { mode ->
                        viewModel.setAiSourceMode(mode)
                        // Elegir AiHub sin estar emparejada abre directamente el «¿Añadir DeVoile?» de AiHub.
                        if (mode == AiSourceMode.AIHUB && uiState.aiHubInstalled && !uiState.aiHubConnected) {
                            viewModel.aiHubPairIntent()?.let { intent ->
                                runCatching { aiHubPairLauncher.launch(intent) }
                            }
                        }
                    },
                    onUpdateFactCheckConfig = viewModel::updateFactCheckConfig,
                    onSelectTheme = viewModel::setThemeMode,
                    onSelectReaderTextScale = viewModel::setReaderTextScale,
                    onSetSaveErrorReports = viewModel::setSaveErrorReports,
                    onSetContinuousListening = viewModel::setContinuousListening,
                    onClearErrorReports = viewModel::clearErrorReports,
                    onExportErrorReports = { viewModel.exportErrorReports(::shareErrorReport) },
                    onClearCaches = viewModel::clearCaches,
                    onSyncNow = viewModel::syncNow,
                    onUpdateLearning = viewModel::updateLearningPreferences,
                    onDeleteLearningData = viewModel::deleteAllLearningData,
                    onExportLearningJson = { viewModel.exportLearningData(asJson = true) { shareText(it, "devoile-aprender.json", "application/json") } },
                    onExportLearningCsv = { viewModel.exportLearningData(asJson = false) { shareText(it, "devoile-aprender.csv", "text/csv") } },
                    onSetChatGptEnabled = viewModel::setChatGptEnabled,
                    onSetChatGptConsent = viewModel::setChatGptConsentAccepted,
                    onSelectChatGptModel = viewModel::setChatGptModel,
                    onSaveDeepLKey = viewModel::setDeepLApiKey,
                    onRefreshDeepLUsage = viewModel::refreshDeepLUsage,
                    onRefreshTranslationLanguages = viewModel::refreshTranslationLanguages,
                    onDownloadTranslationLanguage = viewModel::downloadTranslationLanguage,
                    onDeleteTranslationLanguage = viewModel::deleteTranslationLanguage,
                    isNetworkMetered = viewModel::isNetworkMetered,
                    onConnectAiHub = {
                        val intent = viewModel.aiHubPairIntent()
                        if (intent != null) {
                            runCatching { aiHubPairLauncher.launch(intent) }
                                .onFailure { viewModel.onAiHubPairResult(false) }
                        } else {
                            viewModel.onAiHubPairResult(false)
                        }
                    },
                    onOpenAiHub = {
                        viewModel.aiHubSettingsIntent()?.let { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    }
                )
                }

                AppRoute.LearningVocab -> dev.cpsaul.noticias.ui.screens.VocabularyAndProgressScreen(
                    vocabulary = uiState.learningVocabulary,
                    progress = uiState.learningProgress,
                    dueItems = uiState.dueReviewItems,
                    onBack = { currentRoute = AppRoute.Home },
                    onSpeakWord = viewModel::speakWord,
                    onToggleKnown = viewModel::markVocabularyKnown,
                    onDeleteWord = viewModel::deleteVocabulary,
                    onSubmitReview = viewModel::submitReview,
                    stats = uiState.learningStats,
                    grammarNotebook = uiState.grammarNotebook,
                    targetLang = uiState.settings.learning.targetLanguage
                )

                AppRoute.Search -> {
                    val searchTitles = uiState.feedTitlesById
                    val searchResults = remember(
                        uiState.articles,
                        uiState.searchQuery,
                        uiState.ftsMatchedIds
                    ) { uiState.articlesMatchingSearch() }
                    Scaffold(
                        topBar = {
                            dev.cpsaul.noticias.ui.components.SubScreenTopAppBar(
                                title = stringResource(R.string.nav_search),
                                onBack = { currentRoute = AppRoute.Home }
                            )
                        }
                    ) { innerPadding ->
                        SearchScreen(
                            query = uiState.searchQuery,
                            results = searchResults,
                            feedTitlesById = searchTitles,
                            isActive = true,
                            onQueryChange = viewModel::setSearchQuery,
                            recentSearches = uiState.settings.recentSearches,
                            onCommitSearch = viewModel::rememberSearch,
                            onClearRecentSearches = viewModel::clearRecentSearches,
                            onSelectArticle = { article ->
                                viewModel.rememberSearch(uiState.searchQuery)
                                viewModel.markArticleRead(article)
                                openDetail(article.id, "search")
                            },
                            onToggleBookmark = viewModel::toggleBookmark,
                            onToggleRead = viewModel::toggleArticleRead,
                            onShareArticle = ::shareArticle,
                            onOpenUrl = ::openUrl,
                            bottomPadding = PaddingValues(0.dp),
                            modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                            onDeleteArticle = viewModel::deleteArticle
                        )
                    }
                }

                AppRoute.Review -> {
                    // Tras recrear la actividad, la sesión se vuelve a cargar
                    LaunchedEffect(Unit) {
                        if (uiState.reviewSession == null) viewModel.startReviewSession()
                    }
                    val practiceDone = uiState.reviewSession?.let { !it.isLoading && it.session.totalCards > 0 && it.session.isFinished } == true
                    val practiceEmpty = uiState.reviewSession?.let { !it.isLoading && it.session.totalCards == 0 } == true
                    LaunchedEffect(practiceDone) {
                        // Se mira el estado actual: al volver con «Deshacer», la ronda ya no está terminada
                        val finished = viewModel.uiState.value.reviewSession?.session?.isFinished == true
                        if (practiceDone && finished) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            // La ronda sigue abierta en el paso siguiente para poder deshacer la última nota
                            if (pathSession) closePractice(done = true, empty = false) {}
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.ReviewSessionScreen(
                        ui = uiState.reviewSession,
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday,
                        onGrade = viewModel::gradeReviewCard,
                        onSpeak = viewModel::speakWord,
                        onAnotherRound = viewModel::startReviewSession,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endReviewSession) },
                        fourGrades = uiState.settings.learning.fourGrades,
                        onUndo = viewModel::undoLastReview,
                        onSnooze = viewModel::snoozeReviewCard
                    )
                }

                AppRoute.Dictation -> {
                    LaunchedEffect(Unit) {
                        if (uiState.dictation == null) viewModel.startDictation()
                    }
                    val practiceDone = uiState.dictation?.let { it.isFinished && it.exercises.isNotEmpty() } == true
                    val practiceEmpty = uiState.dictation?.let { !it.isLoading && it.exercises.isEmpty() } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endDictation() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.DictationScreen(
                        ui = uiState.dictation,
                        voiceReady = uiState.playbackState.isTtsReady,
                        onSelect = viewModel::selectDictationOption,
                        onNext = viewModel::nextDictationExercise,
                        onListen = viewModel::speakDictationSentence,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endDictation) },
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday,
                        onAnotherRound = viewModel::startDictation,
                        onListenSlow = viewModel::speakDictationSentenceSlow,
                        missingVoiceLang = uiState.playbackState.missingVoiceLang
                            ?.takeIf { it == uiState.settings.learning.targetLanguage }
                    )
                }

                AppRoute.Grammar -> {
                    LaunchedEffect(Unit) {
                        if (uiState.grammarPractice == null) viewModel.startGrammarPractice()
                    }
                    val practiceDone = uiState.grammarPractice?.isFinished == true
                    val practiceEmpty = uiState.grammarPractice?.let { !it.isLoading && it.sentences.isEmpty() && it.errorMessage == null } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endGrammarPractice() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.GrammarPracticeScreen(
                        ui = uiState.grammarPractice,
                        onSelect = viewModel::selectGrammarOption,
                        onNext = viewModel::nextGrammarExercise,
                        onRetry = viewModel::loadGrammarExercise,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endGrammarPractice) },
                        onAnotherRound = viewModel::startGrammarPractice,
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday
                    )
                }

                AppRoute.Forms -> {
                    LaunchedEffect(Unit) {
                        if (uiState.formsPractice == null) viewModel.startFormsPractice()
                    }
                    val practiceDone = uiState.formsPractice?.isFinished == true
                    val practiceEmpty = uiState.formsPractice?.let { !it.isLoading && it.sentences.isEmpty() && it.errorMessage == null } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endFormsPractice() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.GrammarPracticeScreen(
                        ui = uiState.formsPractice,
                        onSelect = viewModel::selectFormsOption,
                        onNext = viewModel::nextFormsExercise,
                        onRetry = viewModel::startFormsPractice,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endFormsPractice) },
                        onAnotherRound = viewModel::startFormsPractice,
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday,
                        title = stringResource(R.string.forms_title),
                        emptyText = stringResource(R.string.forms_empty)
                    )
                }

                AppRoute.Numbers -> {
                    LaunchedEffect(Unit) {
                        if (uiState.numbersPractice == null) viewModel.startNumbersPractice()
                    }
                    val practiceDone = uiState.numbersPractice?.isFinished == true
                    val practiceEmpty = uiState.numbersPractice?.let { !it.isLoading && it.sentences.isEmpty() && it.errorMessage == null } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endNumbersPractice() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.GrammarPracticeScreen(
                        ui = uiState.numbersPractice,
                        onSelect = viewModel::selectNumberOption,
                        onNext = viewModel::nextNumberExercise,
                        onRetry = viewModel::startNumbersPractice,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endNumbersPractice) },
                        onAnotherRound = viewModel::startNumbersPractice,
                        // No cuenta para el objetivo: no hay palabra ni tarjeta detrás
                        goal = 0,
                        title = stringResource(R.string.numbers_title),
                        onListen = { viewModel.speakCurrentNumber() },
                        onListenSlow = { viewModel.speakCurrentNumber(slow = true) }
                    )
                }

                AppRoute.WordOrder -> {
                    LaunchedEffect(Unit) {
                        if (uiState.wordOrder == null) viewModel.startWordOrderPractice()
                    }
                    val practiceDone = uiState.wordOrder?.isFinished == true
                    val practiceEmpty = uiState.wordOrder?.let { !it.isLoading && it.items.isEmpty() } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endWordOrderPractice() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.WordOrderScreen(
                        ui = uiState.wordOrder,
                        onTogglePiece = viewModel::toggleWordOrderPiece,
                        onCheck = viewModel::checkWordOrder,
                        onNext = viewModel::nextWordOrder,
                        onListen = viewModel::speakWordOrderSentence,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endWordOrderPractice) },
                        onAnotherRound = viewModel::startWordOrderPractice,
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday
                    )
                }

                AppRoute.Writing -> {
                    LaunchedEffect(Unit) {
                        if (uiState.writingPractice == null) viewModel.startWritingPractice()
                    }
                    val practiceDone = uiState.writingPractice?.feedback != null
                    val practiceEmpty = uiState.writingPractice?.let { !it.isLoading && it.words.isEmpty() } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.WritingPracticeScreen(
                        ui = uiState.writingPractice,
                        onTextChange = viewModel::updateWritingText,
                        onSubmit = viewModel::submitWriting,
                        onRetry = viewModel::retryWriting,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endWritingPractice) },
                        onSpeak = viewModel::speakWord,
                        goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                        reviewsToday = uiState.learningActivity.reviewsToday
                    )
                }

                AppRoute.Pronunciation -> {
                    LaunchedEffect(Unit) {
                        if (uiState.pronunciation == null) viewModel.startPronunciation()
                    }
                    val practiceDone = uiState.pronunciation?.let { it.isFinished && it.sentences.isNotEmpty() } == true
                    val practiceEmpty = uiState.pronunciation?.let { !it.isLoading && it.sentences.isEmpty() } == true
                    LaunchedEffect(practiceDone) {
                        if (practiceDone) activePractice?.let {
                            viewModel.markPracticeDone(it)
                            if (pathSession) closePractice(done = true, empty = false) { viewModel.endPronunciation() }
                        }
                    }
                    dev.cpsaul.noticias.ui.screens.PronunciationScreen(
                        ui = uiState.pronunciation,
                        targetLang = uiState.settings.learning.targetLanguage,
                        onListen = { viewModel.speakWord(it, uiState.settings.learning.targetLanguage) },
                        onNext = viewModel::nextPronunciation,
                        onAnotherRound = viewModel::startPronunciation,
                        onClose = { closePractice(practiceDone, practiceEmpty, viewModel::endPronunciation) }
                    )
                }

                AppRoute.PathNext -> dev.cpsaul.noticias.ui.screens.PathNextScreen(
                    path = uiState.learningPathPlan(),
                    justDone = activePractice?.let { dev.cpsaul.noticias.learning.engine.PathStep.of(it) },
                    dueCards = uiState.learningProgress?.dueCardsCount ?: 0,
                    goal = uiState.settings.learning.dailyReviewGoal.coerceAtLeast(1),
                    reviewsToday = uiState.learningActivity.reviewsToday,
                    nextReviewMillis = uiState.learningProgress?.nextReviewMillis,
                    practiceMinutes = uiState.practiceMinutes,
                    resume = uiState.learningResume,
                    grammarToPractise = uiState.grammarNotebook.toPractise,
                    themeDecks = uiState.themeDecks,
                    isGerman = uiState.settings.learning.targetLanguage.lowercase().startsWith("de"),
                    onStartPractice = { practice ->
                        viewModel.endReviewSession()
                        startPractice(practice, inPath = true)
                    },
                    onStartDeck = { key -> startDeck(key, inPath = true) },
                    onLeave = {
                        viewModel.endReviewSession()
                        currentRoute = AppRoute.Home
                    },
                    onUndo = uiState.reviewSession?.takeIf { it.undo != null && !it.isGrading }?.let {
                        {
                            viewModel.undoLastReview()
                            currentRoute = AppRoute.Review
                        }
                    }
                )

                AppRoute.FeedsManage -> FeedsManageScreen(
                    feeds = uiState.feeds,
                    categories = uiState.categories,
                    onUpdateFeed = viewModel::updateFeed,
                    onSaveCategory = viewModel::saveCategory,
                    onDeleteCategory = viewModel::deleteCategory,
                    onMoveCategory = viewModel::moveCategory,
                    onAddFeedPack = viewModel::addFeedPack,
                    isAddingFeed = uiState.isAddingFeed,
                    onBack = { currentRoute = AppRoute.Profile },
                    onAddFeed = viewModel::addFeed,
                    onSyncFeed = viewModel::syncSingleFeed,
                    onDeleteFeed = viewModel::deleteFeed,
                    onImportOpml = viewModel::importOpml,
                    onImportOpmlUri = viewModel::importOpmlFromUri,
                    onExportOpml = { viewModel.exportOpml(::shareOpml) }
                )

                AppRoute.About -> AboutScreen(
                    onBack = { currentRoute = AppRoute.Settings }
                )
            }
            }
            }
        }

        val listeningTitle = when {
            portadaAudio -> stringResource(R.string.portada_audio_title)
            audioLoaded -> articlesById[playback.articleId]?.title.orEmpty()
            else -> null
        }
        Box(modifier = Modifier.fillMaxSize()) {
            // Mientras se va, sigue enseñando lo último que sonaba.
            val now = dev.cpsaul.noticias.ui.components.NowPlaying(
                title = listeningTitle ?: queuedArticles.firstOrNull()?.title.orEmpty(),
                isPlaying = playback.isPlaying,
                sentence = playback.currentIndex,
                sentences = playback.totalItems,
                queued = queuedArticles.size
            )
            var lastShown by remember { mutableStateOf(now) }
            if (showNowPlaying && lastShown != now) lastShown = now
            androidx.compose.animation.AnimatedVisibility(
                visible = showNowPlaying,
                enter = androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .offset { IntOffset(0, -nowPlayingBottom.roundToPx()) }
                    .padding(horizontal = 16.dp)
            ) {
                dev.cpsaul.noticias.ui.components.NowPlayingBar(
                    now = lastShown,
                    onToggle = viewModel::toggleListening,
                    onOpen = {
                        val id = if (audioLoaded) playback.articleId else queuedArticles.firstOrNull()?.id
                        when {
                            portadaAudio -> {
                                selectedTab = 0
                                currentRoute = AppRoute.Home
                            }
                            id == null || id !in articlesById -> Unit
                            currentRoute is AppRoute.ArticleDetail -> readerJumpTo = id
                            else -> openDetail(
                                id,
                                // «Atrás» devuelve a la pantalla en la que estabas.
                                when (val from = currentRoute) {
                                    AppRoute.Profile -> "profile"
                                    AppRoute.Saved -> "saved"
                                    AppRoute.Search -> "search"
                                    is AppRoute.ReadingList -> "list:${from.listId}"
                                    else -> "home"
                                }
                            )
                        }
                    },
                    onOpenQueue = { showListenQueue = true },
                    onNext = viewModel::playNextInListenQueue,
                    onClose = viewModel::closeListening
                )
            }
        }
        if (showListenQueue) {
            dev.cpsaul.noticias.ui.components.ListenQueueSheet(
                current = listeningTitle,
                isPlaying = playback.isPlaying,
                queue = queuedArticles.map {
                    dev.cpsaul.noticias.ui.components.QueuedArticle(it.id, it.title, uiState.feedTitlesById[it.feedId].orEmpty())
                },
                onToggle = viewModel::toggleListening,
                onPlay = viewModel::playFromListenQueue,
                onMoveUp = viewModel::moveUpInListenQueue,
                onRemove = viewModel::toggleInListenQueue,
                onClear = viewModel::clearListenQueue,
                onDismiss = { showListenQueue = false }
            )
        }
    }
}

/** Acciones de la cabecera (Buscar) y de la pestaña Aprender. */
private class LearnNavigation(
    val onSearch: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenVocabulary: () -> Unit,
    val onStartPractice: (LearningPractice, Boolean) -> Unit,
    val onStartDeck: (String) -> Unit
)

@Composable
private fun HomeTabScaffold(
    selectedTab: Int,
    onTabChange: (Int) -> Unit,
    uiState: dev.cpsaul.noticias.ui.viewmodel.NewsUiState,
    feedTitlesById: Map<String, String>,
    viewModel: NewsViewModel,
    onSelectArticle: (String) -> Unit,
    onShareArticle: (dev.cpsaul.noticias.data.local.ArticleEntity) -> Unit,
    onOpenUrl: (String) -> Unit,
    onProfileClick: () -> Unit,
    learnNav: LearnNavigation,
    bottomPadding: PaddingValues
) {
    val existingFeedUrls = remember(uiState.feeds) { uiState.feeds.map { it.url }.toSet() }
    val topTabs = dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout.current.topTabs
    val pagerState = rememberPagerState(initialPage = selectedTab, pageCount = { 3 })
    // El pager de categorías vive aquí para que la fila de arriba de la tablet mueva el mismo que Artículos.
    val hasOpinion = uiState.opinionArticleIds.isNotEmpty()
    val sections = remember(uiState.categories, hasOpinion) {
        dev.cpsaul.noticias.ui.screens.articleSectionKeys(uiState.categories, hasOpinion)
    }
    val sectionPagerState = rememberPagerState(
        initialPage = remember { sections.indexOf(uiState.selectedCategory).coerceAtLeast(0) },
        pageCount = { sections.size }
    )

    val sectionGate = remember(pagerState, sectionPagerState) {
        dev.cpsaul.noticias.ui.components.NestedPagerGate(outer = pagerState, hostPage = 1, inner = sectionPagerState)
    }

    val currentSelectedTab by androidx.compose.runtime.rememberUpdatedState(selectedTab)
    val pagerScope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(selectedTab) {
        if (pagerState.currentPage != selectedTab || pagerState.currentPageOffsetFraction != 0f) {
            pagerState.animateScrollToPage(selectedTab)
        }
    }
    // La pestaña se sincroniza solo cuando el pager se asienta: reaccionar a currentPage
    // cambiaba la pestaña a mitad de animación y la cortaba, dejando dos páginas a medias.
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != currentSelectedTab) {
            onTabChange(pagerState.settledPage)
        }
    }
    // Red de seguridad: si una animación o un gesto se interrumpe (p. ej. al pasar a segundo
    // plano) y el pager queda quieto entre dos páginas, se asienta en la que más se ve.
    // Se espera un momento antes de asentarlo: cuando el pager de categorías de Artículos le pasa
    // el gesto (al salir de «Todas» o de la última categoría), este pager se mueve por desplazamiento
    // anidado sin marcar isScrollInProgress, y recolocarlo al instante deshacía el gesto.
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow {
            pagerState.isScrollInProgress to pagerState.currentPageOffsetFraction
        }.collectLatest { (scrolling, fraction) ->
            if (!scrolling && fraction != 0f) {
                kotlinx.coroutines.delay(300)
                if (!pagerState.isScrollInProgress && pagerState.currentPageOffsetFraction != 0f) {
                    // A la página que más se ve: si el gesto pasó de la mitad, se cambia de pestaña.
                    pagerState.animateScrollToPage(pagerState.currentPage)
                }
            }
        }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (pagerState.currentPage != currentSelectedTab || pagerState.currentPageOffsetFraction != 0f) {
            pagerScope.launch { pagerState.scrollToPage(currentSelectedTab) }
        }
    }

    @Composable
    fun pageHeader(title: String, showBrand: Boolean = false, listenPortada: Boolean = false) {
        MainHeader(
            title = title,
            showBrand = showBrand,
            onProfileClick = onProfileClick,
            applyStatusBarsPadding = false,
            profilePhoto = uiState.settings.userProfile.photoBytes,
            profileName = uiState.settings.userProfile.displayName,
            isSyncing = uiState.isSyncing,
            // 1.32.0: iconos de trazo fino (auriculares, lupa) y Perfil con tu foto en círculo.
            // 1.18.0: en Portada, «Escuchar» el resumen hablado (tipo pódcast), a la izquierda.
            leadingActions = {
                if (listenPortada) {
                    dev.cpsaul.noticias.ui.components.PortadaListenButton(
                        playback = uiState.playbackState,
                        onToggle = viewModel::togglePortadaAudio
                    )
                }
            },
            // Buscar: discreto junto al perfil (se usa poco, no ocupa la píldora)
            actions = {
                dev.cpsaul.noticias.ui.components.HeaderIconAction(
                    icon = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.search_open),
                    onClick = learnNav.onSearch
                )
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        val contentModifier = if (topTabs) Modifier else Modifier.padding(top = innerPadding.calculateTopPadding())
        androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxSize()) {
            if (topTabs) {
                dev.cpsaul.noticias.ui.components.TopTabsBar(
                    title = stringResource(R.string.app_name),
                    tabs = listOf(stringResource(R.string.nav_briefing)) +
                        sections.map { dev.cpsaul.noticias.ui.screens.articleSectionLabel(it) } +
                        stringResource(R.string.nav_learn),
                    selectedIndex = when (pagerState.targetPage) {
                        0 -> 0
                        LEARN_TAB -> sections.size + 1
                        else -> 1 + sectionPagerState.targetPage.coerceIn(0, sections.lastIndex)
                    },
                    onSelect = { index ->
                        when (index) {
                            0 -> onTabChange(0)
                            sections.size + 1 -> onTabChange(LEARN_TAB)
                            else -> if (pagerState.settledPage == 1 && !pagerState.isScrollInProgress) {
                                pagerScope.launch { sectionPagerState.animateScrollToPage(index - 1) }
                            } else {
                                // Desde Portada o Aprender se entra ya en esa categoría, sin pasar por las demás.
                                viewModel.selectCategory(sections[index - 1])
                                sectionPagerState.requestScrollToPage(index - 1)
                                onTabChange(1)
                            }
                        }
                    },
                    onProfileClick = onProfileClick,
                    profilePhoto = uiState.settings.userProfile.photoBytes,
                    profileName = uiState.settings.userProfile.displayName,
                    isSyncing = uiState.isSyncing,
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                    actions = {
                        if (pagerState.targetPage == 0) {
                            dev.cpsaul.noticias.ui.components.PortadaListenButton(
                                playback = uiState.playbackState,
                                onToggle = viewModel::togglePortadaAudio
                            )
                        }
                        dev.cpsaul.noticias.ui.components.HeaderIconAction(
                            icon = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.search_open),
                            onClick = learnNav.onSearch
                        )
                    }
                )
            }
            // En Artículos se desliza entre categorías; a Portada solo se pasa desde la primera
            // («Todas») y a Aprender solo desde la última (ver NestedPagerGate).
            PagerGestureSlop(pagerState, sectionGate) { userScrollEnabled ->
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = userScrollEnabled,
                    flingBehavior = quickPagerFling(pagerState),
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    PageContentSlop {
                        when (page) {
                            0 -> {
                                val title = stringResource(R.string.app_name)
                                BriefingScreen(
                                    articles = uiState.briefingArticles,
                                    feedTitlesById = feedTitlesById,
                                    existingFeedUrls = existingFeedUrls,
                                    isSyncing = uiState.isSyncing,
                                    isOffline = uiState.isOffline,
                                    isAddingFeed = uiState.isAddingFeed,
                                    onSelectArticle = { onSelectArticle(it.id) },
                                    onToggleBookmark = viewModel::toggleBookmark,
                                    onToggleRead = viewModel::toggleArticleRead,
                                    onShareArticle = onShareArticle,
                                    onOpenUrl = onOpenUrl,
                                    onSyncNow = viewModel::syncNow,
                                    onAddFeed = viewModel::addFeed,
                                    bottomPadding = bottomPadding,
                                    modifier = contentModifier,
                                    header = {
                                        androidx.compose.foundation.layout.Column {
                                            if (!topTabs) pageHeader(title, showBrand = true, listenPortada = true)
                                            dev.cpsaul.noticias.ui.components.PortadaAudioStrip(
                                                playback = uiState.playbackState,
                                                onToggle = viewModel::togglePortadaAudio,
                                                onNext = viewModel::nextPortadaStory,
                                                onStop = viewModel::stopPortadaAudio
                                            )
                                        }
                                    },
                                    onDeleteArticle = viewModel::deleteArticle,
                                    stories = uiState.briefingStories,
                                    storySummaries = uiState.storySummaries,
                                    onSummarizeStory = viewModel::summarizeStory,
                                    compareStory = viewModel::compareStory,
                                    isLoading = !uiState.hasLoadedArticles
                                )
                            }
                            1 -> {
                                // Artículos lleva la misma mancheta que Portada: logo, «DeVoile» y la fecha
                                val title = stringResource(R.string.app_name)
                                val feedCategoriesById = uiState.feedCategoriesById
                                FeedScreen(
                                    articles = uiState.articles,
                                    feedTitlesById = feedTitlesById,
                                    existingFeedUrls = existingFeedUrls,
                                    categories = uiState.categories,
                                    selectedCategory = uiState.selectedCategory,
                                    searchQuery = "",
                                    isOffline = uiState.isOffline,
                                    isAddingFeed = uiState.isAddingFeed,
                                    onSearchChange = viewModel::setSearchQuery,
                                    onSelectCategory = viewModel::selectCategory,
                                    onSelectArticle = { onSelectArticle(it.id) },
                                    onToggleBookmark = viewModel::toggleBookmark,
                                    onToggleRead = viewModel::toggleArticleRead,
                                    onShareArticle = onShareArticle,
                                    onOpenUrl = onOpenUrl,
                                    onSyncNow = viewModel::syncNow,
                                    onAddFeed = viewModel::addFeed,
                                    bottomPadding = bottomPadding,
                                    modifier = contentModifier.nestedScroll(sectionGate.connection),
                                    header = { if (!topTabs) pageHeader(title, showBrand = true) },
                                    pagerState = sectionPagerState,
                                    feedCategoriesById = feedCategoriesById,
                                    articleSections = uiState.articleSections,
                                    onDeleteArticle = viewModel::deleteArticle,
                                    opinionIds = uiState.opinionArticleIds,
                                    readLaterIds = remember(uiState.readingListItems) {
                                        uiState.readingListItems[dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER].orEmpty().toSet()
                                    },
                                    onToggleReadLater = { viewModel.toggleInReadingList(dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER, it) }
                                )
                            }
                            else -> {
                                val title = stringResource(R.string.nav_learn)
                                LearnHomeScreen(
                                    learningPrefs = uiState.settings.learning,
                                    progress = uiState.learningProgress,
                                    path = uiState.learningPathPlan(),
                                    onStartPractice = learnNav.onStartPractice,
                                    onStartDeck = learnNav.onStartDeck,
                                    onOpenVocabulary = learnNav.onOpenVocabulary,
                                    onOpenSettings = learnNav.onOpenSettings,
                                    bottomPadding = bottomPadding,
                                    modifier = contentModifier,
                                    header = { if (!topTabs) pageHeader(title) },
                                    onOpenPortada = { onTabChange(0) },
                                    resume = uiState.learningResume,
                                    practiceMinutes = uiState.practiceMinutes,
                                    grammarToPractise = uiState.grammarNotebook.toPractise,
                                    themeDecks = uiState.themeDecks
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
