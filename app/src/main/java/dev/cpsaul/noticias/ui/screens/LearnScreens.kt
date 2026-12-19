package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tag
import androidx.compose.ui.semantics.contentDescription
import dev.cpsaul.noticias.learning.engine.DailySession
import dev.cpsaul.noticias.learning.engine.SuggestedPractice
import dev.cpsaul.noticias.ui.theme.Fiordo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.ReviewCardItem
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.LearningDailyActivity
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.engine.UnknownWordMarker
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.engine.ArticleWordStats
import dev.cpsaul.noticias.learning.engine.CardGrammarFormatter
import dev.cpsaul.noticias.learning.engine.GrammaticalGender
import dev.cpsaul.noticias.learning.engine.ProductionStep
import dev.cpsaul.noticias.learning.engine.DiffPart
import dev.cpsaul.noticias.learning.engine.WritingDiff
import dev.cpsaul.noticias.ui.components.SubScreenTopAppBar
import dev.cpsaul.noticias.ui.viewmodel.DictationUi
import dev.cpsaul.noticias.ui.viewmodel.GrammarPracticeUi
import dev.cpsaul.noticias.ui.viewmodel.WritingPracticeUi
import dev.cpsaul.noticias.ui.viewmodel.ReviewSessionUi

/** Opciones del objetivo diario (se elige en Ajustes). */
val DAILY_GOAL_OPTIONS = listOf(5, 10, 20, 30)


/**
 * Pestaña «Aprender» de la píldora (1.28.0, opción A «Un botón y tres cajas»):
 * arriba el anillo del objetivo, los puntos de la semana y un solo botón «Empezar» que hace la
 * ronda de tarjetas y después una práctica corta; debajo, las prácticas en tres cajas
 * (Escuchar, Palabras y Frases) y «Tus palabras» en una sola fila.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnHomeScreen(
    learningPrefs: LearningPreferences,
    progress: LearningProgressSummary?,
    activity: LearningDailyActivity,
    vocabulary: List<VocabularyKnowledgeEntity>,
    onStartReview: () -> Unit,
    onStartDictation: () -> Unit,
    onStartGrammar: () -> Unit,
    onStartWriting: () -> Unit,
    onOpenVocabulary: () -> Unit,
    onOpenSettings: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onSpeakWord: (String, String) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    /** Sin palabras todavía: el único paso útil es ir a leer. */
    onOpenPortada: () -> Unit = {},
    /** Dictado o gramática a medias de hoy: la fila dice que sigues donde lo dejaste. */
    resume: dev.cpsaul.noticias.ui.viewmodel.LearningResume = dev.cpsaul.noticias.ui.viewmodel.LearningResume(),
    /** Pronunciación con el micrófono (reconocimiento solo en el móvil). */
    onStartPronunciation: () -> Unit = {},
    /** Minutos de cada práctica: la mediana de tus sesiones (1.22.0). */
    practiceMinutes: Map<String, Int> = dev.cpsaul.noticias.learning.data.PracticeTimeStore.DEFAULT_MINUTES,
    /** Familia de gramática que más te ha costado (1.23.0); solo el nombre, sin cifras. */
    grammarToPractise: dev.cpsaul.noticias.learning.engine.GrammarFamily? = null,
    /** «Formas»: der/die/das y haben/sein de tus palabras, sin IA (1.24.0). */
    onStartForms: () -> Unit = {},
    /** Mazos por tema y de austriacismos (1.24.0). */
    themeDecks: List<dev.cpsaul.noticias.learning.engine.ThemeDecks.Deck> = emptyList(),
    onStartDeck: (String) -> Unit = {},
    /** «Ordena la frase» y «Números al oído» (1.24.0). Los números son solo para alemán. */
    onStartWordOrder: () -> Unit = {},
    onStartNumbers: () -> Unit = {},
    showNumbers: Boolean = true,
    /**
     * «Empezar» (1.28.0): con tarjetas, la ronda y después [SuggestedPractice]; sin tarjetas, la práctica.
     * Sin este parámetro se abre la ronda ([onStartReview]) o la práctica directamente.
     */
    onStartSession: ((SuggestedPractice, Boolean) -> Unit)? = null
) {
    var showDecks by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var openGroup by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val PM = dev.cpsaul.noticias.learning.data.PracticeTimeStore
    val isGerman = learningPrefs.targetLanguage.lowercase().startsWith("de")

    fun startPractice(practice: SuggestedPractice) = when (practice) {
        SuggestedPractice.DICTATION -> onStartDictation()
        SuggestedPractice.GRAMMAR -> onStartGrammar()
        SuggestedPractice.FORMS -> onStartForms()
        SuggestedPractice.WORD_ORDER -> onStartWordOrder()
    }

    if (showDecks && themeDecks.isNotEmpty()) {
        ThemeDecksSheet(
            decks = themeDecks,
            onPick = { key ->
                showDecks = false
                onStartDeck(key)
            },
            onDismiss = { showDecks = false }
        )
    }

    // Las tres cajas: cada una abre una hoja con sus prácticas, todas con la misma fila
    val dictationSubtitle = if (resume.dictationLeft > 0) {
        pluralStringResource(R.plurals.learn_resume_left, resume.dictationLeft, resume.dictationLeft)
    } else {
        stringResource(R.string.learn_dictation_subtitle)
    }
    val grammarSubtitle = if (resume.grammarLeft > 0) {
        pluralStringResource(R.plurals.learn_resume_left, resume.grammarLeft, resume.grammarLeft)
    } else if (grammarToPractise != null) {
        stringResource(R.string.grammar_to_practise, stringResource(grammarFamilyLabel(grammarToPractise)))
    } else {
        stringResource(R.string.learn_grammar_subtitle)
    }
    val listen = buildList {
        add(HomePractice(stringResource(R.string.learn_dictation_title), dictationSubtitle, practiceMinutes[PM.DICTATION] ?: 2, Icons.Default.Headphones, onStartDictation))
        if (showNumbers) {
            add(HomePractice(stringResource(R.string.numbers_title), stringResource(R.string.numbers_subtitle), practiceMinutes[PM.NUMBERS] ?: 2, Icons.Default.Tag, onStartNumbers))
        }
        add(HomePractice(stringResource(R.string.pron_title), stringResource(R.string.pron_subtitle), practiceMinutes[PM.PRONUNCIATION] ?: 3, Icons.Default.Mic, onStartPronunciation))
    }
    val words = buildList {
        add(HomePractice(stringResource(R.string.forms_title), stringResource(R.string.forms_subtitle), practiceMinutes[PM.FORMS] ?: 2, Icons.Default.Spellcheck, onStartForms))
        if (themeDecks.isNotEmpty()) {
            add(
                HomePractice(
                    stringResource(R.string.decks_title),
                    pluralStringResource(R.plurals.decks_subtitle, themeDecks.size, themeDecks.size),
                    3,
                    Icons.Default.GridView
                ) {
                    openGroup = null
                    showDecks = true
                }
            )
        }
    }
    val sentences = listOf(
        HomePractice(stringResource(R.string.learn_grammar_title), grammarSubtitle, practiceMinutes[PM.GRAMMAR] ?: 3, Icons.Default.Quiz, onStartGrammar),
        HomePractice(stringResource(R.string.word_order_title), stringResource(R.string.word_order_subtitle), practiceMinutes[PM.WORD_ORDER] ?: 3, Icons.Default.Reorder, onStartWordOrder),
        HomePractice(stringResource(R.string.learn_writing_title), stringResource(R.string.learn_writing_subtitle), practiceMinutes[PM.WRITING] ?: 5, Icons.Default.Edit, onStartWriting)
    )
    val groups = listOf(
        HomeGroup(GROUP_LISTEN, stringResource(R.string.learn_group_listen), stringResource(R.string.learn_group_listen_sub), Icons.Default.Headphones, listen),
        HomeGroup(GROUP_WORDS, stringResource(R.string.learn_group_words), stringResource(R.string.learn_group_words_sub), Icons.Default.Style, words),
        HomeGroup(GROUP_SENTENCES, stringResource(R.string.learn_group_sentences), stringResource(R.string.learn_group_sentences_sub), Icons.Default.FormatQuote, sentences)
    )
    groups.firstOrNull { it.key == openGroup }?.let { group ->
        PracticeGroupSheet(
            group = group,
            onPick = { practice ->
                openGroup = null
                practice.onClick()
            },
            onDismiss = { openGroup = null }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 96.dp)
    ) {
        item(key = "learn_header") { header() }

        if (!learningPrefs.enabled) {
            item(key = "learn_disabled") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.learn_disabled_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.learn_disabled_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onOpenSettings) { Text(stringResource(R.string.learn_open_settings), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            return@LazyColumn
        }

        val due = progress?.dueCardsCount ?: 0
        val goal = learningPrefs.dailyReviewGoal.coerceAtLeast(1)

        // Primera vez, sin palabras: nada de dictados vacíos, solo el paso que funciona
        val totalWords = progress?.totalVocabulary ?: vocabulary.size
        if (progress != null && totalWords == 0 && due == 0) {
            item(key = "learn_empty") {
                LearnSection(title = stringResource(R.string.learn_today)) {
                    Text(
                        text = stringResource(R.string.learn_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.learn_empty_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenPortada,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Text(stringResource(R.string.learn_empty_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            return@LazyColumn
        }

        // Hoy: anillo del objetivo, racha, puntos de la semana y un solo botón
        item(key = "learn_today") {
            val suggestion = remember(resume, grammarToPractise, isGerman) {
                DailySession.suggest(
                    dictationLeft = resume.dictationLeft,
                    grammarLeft = resume.grammarLeft,
                    grammarNeedsPractice = grammarToPractise != null,
                    isGerman = isGerman,
                    epochDay = java.time.LocalDate.now().toEpochDay()
                )
            }
            val suggestionMinutes = practiceMinutes[practiceKey(suggestion)] ?: 2
            val cards = DailySession.cardsInRound(due)
            TodayCard(
                due = due,
                goal = goal,
                activity = activity,
                minutes = DailySession.minutes(cards, suggestionMinutes),
                planLine = if (cards > 0) {
                    pluralStringResource(R.plurals.learn_plan_cards_then, cards, cards, stringResource(suggestionPhrase(suggestion)))
                } else {
                    stringResource(R.string.learn_plan_only, stringResource(suggestionPhrase(suggestion)))
                },
                onStart = {
                    val withCards = due > 0
                    if (onStartSession != null) {
                        onStartSession(suggestion, withCards)
                    } else if (withCards) {
                        onStartReview()
                    } else {
                        startPractice(suggestion)
                    }
                }
            )
        }

        // Practicar por tu cuenta: tres cajas, siempre las mismas y en el mismo orden
        item(key = "learn_practice") {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(
                    text = stringResource(R.string.learn_practice_own).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    groups.forEach { group ->
                        PracticeGroupTile(
                            group = group,
                            onClick = { openGroup = group.key },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Tus palabras: una sola fila con la barra de las ya sabidas; el resto, en «Ver todas»
        item(key = "learn_words") {
            val total = progress?.totalVocabulary ?: vocabulary.size
            val consolidated = progress?.consolidatedCount ?: 0
            Surface(
                onClick = onOpenVocabulary,
                shape = Fiordo.cornerCard,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("learn_words_row")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.learn_words_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { if (total > 0) (consolidated.toFloat() / total).coerceIn(0f, 1f) else 0f },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            drawStopIndicator = {}
                        )
                        Text(
                            text = pluralStringResource(R.plurals.learn_words_summary, total, total, consolidated),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.learn_words_open),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
        }
    }
}

private const val GROUP_LISTEN = "listen"
private const val GROUP_WORDS = "words"
private const val GROUP_SENTENCES = "sentences"

/** Una práctica dentro de una caja. */
private class HomePractice(
    val title: String,
    val subtitle: String,
    val minutes: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val onClick: () -> Unit
)

/** Una de las tres cajas de la portada. */
private class HomeGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val practices: List<HomePractice>
)

private fun practiceKey(practice: SuggestedPractice): String = when (practice) {
    SuggestedPractice.DICTATION -> dev.cpsaul.noticias.learning.data.PracticeTimeStore.DICTATION
    SuggestedPractice.GRAMMAR -> dev.cpsaul.noticias.learning.data.PracticeTimeStore.GRAMMAR
    SuggestedPractice.FORMS -> dev.cpsaul.noticias.learning.data.PracticeTimeStore.FORMS
    SuggestedPractice.WORD_ORDER -> dev.cpsaul.noticias.learning.data.PracticeTimeStore.WORD_ORDER
}

/** «un dictado», «una pregunta de gramática»…: para la línea bajo «Empezar». */
private fun suggestionPhrase(practice: SuggestedPractice): Int = when (practice) {
    SuggestedPractice.DICTATION -> R.string.learn_suggest_dictation
    SuggestedPractice.GRAMMAR -> R.string.learn_suggest_grammar
    SuggestedPractice.FORMS -> R.string.learn_suggest_forms
    SuggestedPractice.WORD_ORDER -> R.string.learn_suggest_word_order
}

/** Nombre de la práctica para el botón «Seguir: …» al acabar la ronda. */
fun suggestedPracticeTitle(practice: SuggestedPractice): Int = when (practice) {
    SuggestedPractice.DICTATION -> R.string.learn_dictation_title
    SuggestedPractice.GRAMMAR -> R.string.learn_grammar_title
    SuggestedPractice.FORMS -> R.string.forms_title
    SuggestedPractice.WORD_ORDER -> R.string.word_order_title
}

/** La tarjeta de hoy: anillo, racha, semana, «Empezar» y qué incluye. */
@Composable
private fun TodayCard(
    due: Int,
    goal: Int,
    activity: LearningDailyActivity,
    minutes: Int,
    planLine: String,
    onStart: () -> Unit
) {
    Surface(
        shape = Fiordo.cornerSheet,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                GoalRing(done = activity.reviewsToday, goal = goal)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (due > 0) {
                            pluralStringResource(R.plurals.learn_due_cards, due, due)
                        } else {
                            stringResource(R.string.learn_no_due)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (activity.streakDays > 0) {
                        Text(
                            text = pluralStringResource(R.plurals.learn_streak_days, activity.streakDays, activity.streakDays),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else if (activity.activeDaysThisMonth > 0) {
                        // Días del mes en vez de un cero brusco cuando la racha se corta
                        Text(
                            text = pluralStringResource(
                                R.plurals.learn_active_days_month,
                                activity.activeDaysThisMonth,
                                activity.activeDaysThisMonth
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            WeekDots(activity)
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("learn_start")
            ) {
                Text(
                    text = stringResource(R.string.learn_start_session, minutes),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = planLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Anillo del objetivo diario: «6/20» y «hoy» dentro; TalkBack lee «6 de 20 prácticas hoy». */
@Composable
private fun GoalRing(done: Int, goal: Int) {
    val description = stringResource(R.string.learn_goal_progress, done, goal)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    val fraction = (done.toFloat() / goal).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .size(92.dp)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .testTag("learn_goal_ring"),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(92.dp)) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            if (fraction > 0f) {
                drawArc(
                    fill, -90f, 360f * fraction, false, topLeft, arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$done/$goal",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = stringResource(R.string.learn_ring_today),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Lunes a domingo: lleno = día con práctica o lectura; con borde = hoy, aún sin nada. */
@Composable
private fun WeekDots(activity: LearningDailyActivity) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val description = pluralStringResource(R.plurals.learn_week_days, activity.activeWeekdays.size, activity.activeWeekdays.size)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = description }
            .testTag("learn_week_dots"),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        java.time.DayOfWeek.values().forEach { day ->
            val active = day.value in activity.activeWeekdays
            val isToday = day.value == activity.todayWeekday
            val future = day.value > activity.todayWeekday
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(
                        color = when {
                            active -> MaterialTheme.colorScheme.primary
                            isToday -> Color.Transparent
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = CircleShape
                    )
                    .then(
                        if (isToday && !active) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = day.getDisplayName(java.time.format.TextStyle.NARROW, locale).uppercase(locale),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        active -> MaterialTheme.colorScheme.onPrimary
                        isToday -> MaterialTheme.colorScheme.primary
                        future -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/** Una caja: icono, nombre en una línea y cuántas prácticas lleva. */
@Composable
private fun PracticeGroupTile(group: HomeGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = 112.dp)
            .testTag("learn_group_${group.key}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Icon(group.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = pluralStringResource(R.plurals.learn_group_count, group.practices.size, group.practices.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** La hoja de una caja: título, una línea y sus prácticas como filas con icono y minutos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PracticeGroupSheet(group: HomeGroup, onPick: (HomePractice) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = group.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            group.practices.forEach { practice ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PracticeRow(
                    title = practice.title,
                    subtitle = practice.subtitle,
                    minutes = practice.minutes,
                    icon = practice.icon,
                    onClick = { onPick(practice) }
                )
            }
        }
    }
}

/** Una práctica de la lista: toda la fila se toca; a la derecha, cuánto dura más o menos. */
@Composable
private fun PracticeRow(
    title: String,
    subtitle: String,
    minutes: Int,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .padding(end = 14.dp)
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = stringResource(R.string.learn_minutes_approx, minutes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp)
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Sección Fiordo: línea fina arriba, título pequeño y contenido. */
@Composable
private fun LearnSection(
    title: String,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Todas las cabeceras miden lo mismo, tengan o no «Ver todas» a la derecha.
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                action?.invoke()
            }
            content()
        }
    }
}

/** Repaso con tarjetas que se giran: delante la palabra en su frase, detrás la traducción. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSessionScreen(
    ui: ReviewSessionUi?,
    goal: Int,
    reviewsToday: Int,
    onGrade: (FsrsRating) -> Unit,
    onSpeak: (String, String) -> Unit,
    onAnotherRound: () -> Unit,
    onClose: () -> Unit,
    /** Cuatro notas (con Difícil y Fácil) si se eligió en Ajustes; si no, Otra vez y Bien. */
    fourGrades: Boolean = false,
    /** Deshace la última nota (un toque impulsivo no estropea el calendario). */
    onUndo: () -> Unit = {},
    /** «Apartar 2 semanas» en una palabra que se resiste (1.22.0). */
    onSnooze: () -> Unit = {},
    /** Ronda abierta con «Empezar» (1.28.0): al acabar, «Seguir: …» lleva a esta práctica. */
    nextPractice: SuggestedPractice? = null,
    onNextPractice: (SuggestedPractice) -> Unit = {}
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.review_title),
                onBack = onClose,
                actions = {
                    if (ui?.undo != null && !ui.isGrading) {
                        TextButton(onClick = onUndo) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 4.dp).size(18.dp)
                            )
                            Text(stringResource(R.string.review_undo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (ui != null && !ui.isLoading && !ui.session.isFinished) {
                        Text(
                            text = stringResource(R.string.review_remaining, ui.session.remaining),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (ui == null || ui.isLoading) {
                CircularProgressIndicator()
                return@Box
            }
            val current = ui.currentCard
            when {
                current == null -> ReviewFinished(
                    ui = ui,
                    goal = goal,
                    reviewsToday = reviewsToday,
                    onAnotherRound = onAnotherRound,
                    onClose = onClose,
                    nextPractice = nextPractice,
                    onNextPractice = onNextPractice
                )
                else -> ReviewCardStep(
                    item = current,
                    // La tarjeta se vuelve a mostrar boca arriba tras cada nota, aunque se repita
                    stepKey = ui.session.step,
                    previews = ui.previews,
                    gradingEnabled = !ui.isGrading,
                    fourGrades = fourGrades,
                    onGrade = onGrade,
                    onSpeak = onSpeak,
                    onSnooze = onSnooze
                )
            }
        }
    }
}

/** Cuándo vuelve la próxima tarjeta («Próxima tarjeta en 2 h»), o que por ahora no queda nada. */
@Composable
private fun NextReviewLine(nextReviewMillis: Long?) {
    val now = remember(nextReviewMillis) { System.currentTimeMillis() }
    Text(
        text = if (nextReviewMillis != null) {
            stringResource(R.string.learn_next_review_in, formatReviewInterval(nextReviewMillis - now))
        } else {
            stringResource(R.string.review_all_done_today)
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

/** Cierre de la ronda: lo hecho, el objetivo y qué viene después. Sin contar fallos. */
@Composable
private fun ReviewFinished(
    ui: ReviewSessionUi,
    goal: Int,
    reviewsToday: Int,
    onAnotherRound: () -> Unit,
    onClose: () -> Unit,
    nextPractice: SuggestedPractice? = null,
    onNextPractice: (SuggestedPractice) -> Unit = {}
) {
    val more = ui.outlook?.availableNow ?: 0
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (ui.session.totalCards == 0) {
            Text(
                text = stringResource(R.string.review_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            NextReviewLine(nextReviewMillis = ui.outlook?.nextReviewMillis)
        } else {
            Text(
                text = stringResource(
                    if (reviewsToday >= goal) R.string.review_goal_met else R.string.review_round_done
                ),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.review_done_body, ui.session.totalCards),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.learn_goal_progress, reviewsToday, goal),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (more > 0) {
                Text(
                    text = pluralStringResource(R.plurals.review_more_today, more, more),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                NextReviewLine(nextReviewMillis = ui.outlook?.nextReviewMillis)
            }
        }
        if (nextPractice != null) {
            // Sesión de «Empezar»: después de las tarjetas, la práctica de hoy; otra ronda, desde la portada
            Button(
                onClick = { onNextPractice(nextPractice) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(
                    stringResource(R.string.review_next_practice, stringResource(suggestedPracticeTitle(nextPractice))),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else if (more > 0 && ui.session.totalCards > 0) {
            Button(
                onClick = onAnotherRound,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.review_another_round), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun ReviewCardStep(
    item: ReviewCardItem,
    stepKey: Int,
    previews: Map<FsrsRating, Long>,
    gradingEnabled: Boolean,
    fourGrades: Boolean,
    onGrade: (FsrsRating) -> Unit,
    onSpeak: (String, String) -> Unit,
    onSnooze: () -> Unit = {}
) {
    var flipped by remember(stepKey) { mutableStateOf(false) }
    // Tras girar, las notas esperan un instante: un doble toque impulsivo no puntúa una tarjeta sin verla
    var gradesReady by remember(stepKey) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(stepKey, flipped) {
        if (flipped) {
            kotlinx.coroutines.delay(GRADE_DELAY_AFTER_FLIP_MS)
            gradesReady = true
        } else {
            gradesReady = false
        }
    }
    // Paso de producción: en palabras ya dominadas, a veces se pide recordar la palabra antes de girar
    val productionCloze = remember(item.vocab.id, stepKey) {
        val epochDay = System.currentTimeMillis() / 86_400_000L
        if (ProductionStep.shouldAsk(item.vocab.id, item.card.reps, item.card.consecutiveGood, epochDay)) {
            val locale = UnicodeTextTokenizer.localeForLanguage(item.vocab.targetLang)
            ProductionStep.cloze(item.contextSentence, setOf(item.vocab.surfaceForm, item.vocab.lemma), locale)
        } else {
            null
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FlipCard(
            item = item,
            flipped = flipped,
            productionCloze = productionCloze,
            onFlip = {
                val wasFlipped = flipped
                flipped = !flipped
                if (!wasFlipped) onSpeak(item.vocab.surfaceForm, item.vocab.targetLang)
            },
            onSpeak = onSpeak
        )
        if (!flipped) {
            // La tarjeta se gira al tocarla o con «Ver respuesta»; solo el paso de producción lleva instrucción
            if (productionCloze != null) Text(
                text = stringResource(R.string.review_production_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Button(
                onClick = {
                    flipped = true
                    onSpeak(item.vocab.surfaceForm, item.vocab.targetLang)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Text(stringResource(R.string.review_show_answer), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            GradeButtons(previews = previews, fourGrades = fourGrades, enabled = gradingEnabled && gradesReady, onGrade = onGrade)
            if (item.isLeech) {
                LeechNote(item = item, enabled = gradingEnabled, onSpeak = onSpeak, onSnooze = onSnooze)
            }
        }
    }
}

/**
 * Palabra que se resiste (1.22.0): sin cifras ni rojo. Otra frase tuya para verla en otro contexto
 * y la opción de apartarla 2 semanas, que es lo que recomiendan para no frustrarse (TDAH).
 */
@Composable
private fun LeechNote(
    item: ReviewCardItem,
    enabled: Boolean,
    onSpeak: (String, String) -> Unit,
    onSnooze: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag("leech_note")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.review_leech_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            val other = item.otherSentence
            if (other != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = other,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onSpeak(other, item.vocab.targetLang) }) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.review_leech_listen)
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.review_leech_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onSnooze, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.review_leech_snooze), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FlipCard(
    item: ReviewCardItem,
    flipped: Boolean,
    productionCloze: String?,
    onFlip: () -> Unit,
    onSpeak: (String, String) -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 380),
        label = "review_card_flip"
    )
    val density = LocalDensity.current.density
    val showBack = rotation > 90f
    val frontA11y = stringResource(R.string.review_card_front_a11y)
    val backA11y = stringResource(R.string.review_card_back_a11y)
    val flipLabel = stringResource(R.string.review_flip)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 280.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            // TalkBack lee la frase de la tarjeta; el lado va como estado y el toque como «Girar»
            .clickable(role = Role.Button, onClickLabel = flipLabel, onClick = onFlip)
            .semantics { stateDescription = if (showBack) backA11y else frontA11y }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp)
                // El reverso se dibuja girado para no verse en espejo
                .graphicsLayer { rotationY = if (showBack) 180f else 0f }
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                showBack -> CardBack(item = item, onSpeak = onSpeak)
                productionCloze != null -> CardFrontProduction(item = item, cloze = productionCloze)
                else -> CardFront(item = item)
            }
        }
    }
}

@Composable
private fun CardFront(item: ReviewCardItem) {
    val locale = remember(item.vocab.targetLang) { UnicodeTextTokenizer.localeForLanguage(item.vocab.targetLang) }
    val sentence = item.contextSentence
    if (sentence.isBlank()) {
        Text(
            text = item.vocab.surfaceForm,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        return
    }
    val highlight = MaterialTheme.colorScheme.primary
    val annotated = remember(sentence, item.vocab.id, highlight) {
        val forms = setOf(item.vocab.surfaceForm.lowercase(locale), item.vocab.lemma.lowercase(locale))
        // Verbo separable partido en la frase («kündigt … an»): se marcan las dos partes
        val prefix = item.grammar.entries.firstOrNull {
            it.key.lowercase(java.util.Locale.ROOT).replace("_", "") in setOf("separableprefix", "prefix")
        }?.value
        val spans = UnknownWordMarker.spansWithSeparablePrefix(sentence, forms, prefix, locale)
        buildAnnotatedString {
            append(sentence)
            spans.forEach { range ->
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight), range.first, range.last + 1)
            }
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = annotated,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily),
            textAlign = TextAlign.Center
        )
        // Si no hay frase real de tus lecturas, se dice que es un ejemplo
        if (item.contextIsExample) {
            Text(
                text = stringResource(R.string.review_example_sentence),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Anverso de producción: la traducción y la frase con el hueco; la palabra se recuerda antes de girar. */
@Composable
private fun CardFrontProduction(item: ReviewCardItem, cloze: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = item.vocab.contextualMeaning,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Text(
            text = cloze,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily),
            textAlign = TextAlign.Center
        )
    }
}

/** Color de cada género (der, die, das), en tonos sobrios que se leen en claro y en oscuro. */
@Composable
private fun genderColor(gender: GrammaticalGender): Color {
    val dark = isSystemInDarkTheme()
    return when (gender) {
        GrammaticalGender.MASCULINE -> if (dark) Color(0xFF8DB4D2) else Color(0xFF2E5A78)
        GrammaticalGender.FEMININE -> if (dark) Color(0xFFE0928A) else Color(0xFFA3453B)
        GrammaticalGender.NEUTER -> if (dark) Color(0xFF9CC596) else Color(0xFF4F7A4A)
    }
}

/**
 * Reverso: arriba la palabra como se aprende en alemán («die Regierung, -en», con el artículo en su
 * color), debajo la traducción y la frase. El resto de la gramática, solo si se pide con «+ más».
 */
@Composable
private fun CardBack(item: ReviewCardItem, onSpeak: (String, String) -> Unit) {
    val vocab = item.vocab
    val grammar = remember(vocab.id, vocab.grammarJson, vocab.partOfSpeech, vocab.lemma) {
        CardGrammarFormatter.format(
            lemma = vocab.lemma,
            surfaceForm = vocab.surfaceForm,
            partOfSpeech = vocab.partOfSpeech,
            grammar = item.grammar,
            targetLang = vocab.targetLang
        )
    }
    var showMore by remember(vocab.id) { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val gender = grammar.gender
        val articleColor = gender?.let { genderColor(it) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (articleColor != null) {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(10.dp)
                        .background(articleColor, CircleShape)
                )
            }
            val headline = remember(grammar.headline, articleColor) {
                buildAnnotatedString {
                    append(grammar.headline)
                    if (gender != null && articleColor != null && grammar.headline.startsWith(gender.germanArticle + " ")) {
                        addStyle(SpanStyle(color = articleColor), 0, gender.germanArticle.length)
                    }
                }
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            IconButton(onClick = { onSpeak(vocab.lemma.ifBlank { vocab.surfaceForm }, vocab.targetLang) }) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.review_listen))
            }
            // Compartir la tarjeta: solo lo que se ve en el reverso (palabra, traducción y frase)
            val context = androidx.compose.ui.platform.LocalContext.current
            val footer = stringResource(R.string.review_share_footer)
            val chooserTitle = stringResource(R.string.review_share)
            val regional = grammar.regionalNote
            IconButton(onClick = {
                val text = dev.cpsaul.noticias.learning.engine.CardShareText.build(
                    headline = grammar.headline,
                    meaning = vocab.contextualMeaning,
                    sentence = item.contextSentence.takeUnless { item.contextIsExample }.orEmpty(),
                    regionalNote = regional,
                    footer = footer
                )
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                runCatching { context.startActivity(android.content.Intent.createChooser(send, chooserTitle)) }
            }) {
                Icon(Icons.Default.Share, contentDescription = chooserTitle)
            }
        }
        if (!vocab.lemma.equals(vocab.surfaceForm, ignoreCase = true) && vocab.surfaceForm.isNotBlank()) {
            Text(
                text = vocab.surfaceForm,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = vocab.contextualMeaning,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        grammar.collocation?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                ),
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }
        grammar.governs?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
        grammar.regionalNote?.let {
            Text(
                text = stringResource(R.string.review_regional_note, it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        CardInsights(item = item, gender = grammar.gender)
        if (item.contextSentence.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            // Tocar la frase la lee en voz alta
            val listenSentence = stringResource(R.string.review_listen_sentence)
            Text(
                text = item.contextSentence,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clickable(role = Role.Button, onClickLabel = listenSentence) {
                        onSpeak(item.contextSentence, vocab.targetLang)
                    }
                    .padding(vertical = 4.dp)
            )
        }
        if (grammar.more.isNotEmpty()) {
            TextButton(onClick = { showMore = !showMore }) {
                Text(stringResource(if (showMore) R.string.review_less_grammar else R.string.review_more_grammar), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (showMore) {
                grammar.moreEntries.forEach { (key, value) ->
                    Text(
                        text = "${grammarKeyLabel(key)}: $value",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * Pistas sin IA del reverso (1.24.0): la terminación que da el género, las partes de una compuesta
 * (solo con palabras tuyas), la forma en Alemania de un austriacismo y los falsos amigos del español.
 * Cada una en una línea discreta, y solo cuando hay un dato claro.
 */
@Composable
private fun CardInsights(item: ReviewCardItem, gender: dev.cpsaul.noticias.learning.engine.GrammaticalGender?) {
    val vocab = item.vocab
    if (!vocab.targetLang.lowercase().startsWith("de")) return
    val lemma = vocab.lemma.ifBlank { vocab.surfaceForm }
    val uiLanguage = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]?.language
    val lines = buildList {
        dev.cpsaul.noticias.learning.engine.GenderHints.hintFor(lemma, gender)?.let { (hint, exception) ->
            add(
                when {
                    exception -> stringResource(R.string.card_gender_hint_exception, hint.suffix, hint.gender.germanArticle)
                    hint.always -> stringResource(R.string.card_gender_hint_always, hint.suffix, hint.gender.germanArticle)
                    else -> stringResource(R.string.card_gender_hint_mostly, hint.suffix, hint.gender.germanArticle)
                }
            )
        }
        item.compoundParts?.takeIf { it.size >= 2 }?.let {
            add(stringResource(R.string.card_compound, it.joinToString(" + ")))
        }
        dev.cpsaul.noticias.learning.engine.AustrianStandard.germanyForm(lemma)?.let {
            add(stringResource(R.string.card_austrian_germany, it))
        }
        if (uiLanguage == "es") {
            dev.cpsaul.noticias.learning.engine.FalseFriends.forSpanish(lemma)?.let { (looksLike, _) ->
                add(stringResource(R.string.card_false_friend, looksLike))
            }
        }
    }
    lines.forEach { line ->
        Text(
            text = line,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun GradeButtons(
    previews: Map<FsrsRating, Long>,
    fourGrades: Boolean,
    enabled: Boolean,
    onGrade: (FsrsRating) -> Unit
) {
    // Por defecto dos notas y sin intervalos: menos decisiones por tarjeta (FSRS funciona igual)
    val grades = if (fourGrades) {
        listOf(
            FsrsRating.AGAIN to R.string.learning_rating_again,
            FsrsRating.HARD to R.string.learning_rating_hard,
            FsrsRating.GOOD to R.string.learning_rating_good,
            FsrsRating.EASY to R.string.learning_rating_easy
        )
    } else {
        listOf(
            FsrsRating.AGAIN to R.string.learning_rating_again,
            FsrsRating.GOOD to R.string.learning_rating_good
        )
    }
    // Con cuatro notas y letra grande, dos filas de dos: ninguna etiqueta se corta ni parte en dos líneas
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val rows = if (fourGrades && largeFont) grades.chunked(2) else listOf(grades)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { rows.forEach { rowGrades ->
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rowGrades.forEach { (rating, labelRes) ->
            val interval = if (fourGrades) previews[rating]?.let { formatReviewInterval(it) } else null
            val colors = if (rating == FsrsRating.GOOD) {
                ButtonDefaults.buttonColors()
            } else {
                ButtonDefaults.outlinedButtonColors()
            }
            val content: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (interval != null) {
                        Text(interval, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            if (rating == FsrsRating.GOOD) {
                Button(
                    onClick = { onGrade(rating) },
                    enabled = enabled,
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) { content() }
            } else {
                OutlinedButton(
                    onClick = { onGrade(rating) },
                    enabled = enabled,
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) { content() }
            }
        }
    }
    } }
}

/** Espera tras girar la tarjeta antes de aceptar una nota. */
private const val GRADE_DELAY_AFTER_FLIP_MS = 350L

/** A partir de esta escala de letra, las cuatro notas van en dos filas. */
private const val LARGE_FONT_SCALE = 1.3f

@Composable
private fun formatReviewInterval(millis: Long): String {
    val minutes = (millis / 60_000L).coerceAtLeast(1L)
    val hours = minutes / 60L
    val days = hours / 24L
    return when {
        minutes < 60L -> stringResource(R.string.review_interval_minutes, minutes.toInt())
        hours < 24L -> stringResource(R.string.review_interval_hours, hours.toInt())
        days < 30L -> stringResource(R.string.review_interval_days, days.toInt())
        days < 365L -> stringResource(R.string.review_interval_months, (days / 30L).toInt())
        else -> stringResource(R.string.review_interval_years, (days / 365L).toInt())
    }
}

/** Dictado con opciones: oyes una frase de tus lecturas y eliges la palabra que falta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictationScreen(
    ui: DictationUi?,
    voiceReady: Boolean,
    onSelect: (Int) -> Unit,
    onNext: () -> Unit,
    onListen: (String) -> Unit,
    onClose: () -> Unit,
    goal: Int = 0,
    reviewsToday: Int = 0,
    onAnotherRound: () -> Unit = {},
    /** «Más despacio»: la misma frase a 0,7×, sin cambiar la velocidad del reproductor. */
    onListenSlow: (String) -> Unit = {},
    /** Idioma sin voz instalada en el móvil: se avisa y se enseña la frase, para no entrenar con otra voz. */
    missingVoiceLang: String? = null
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.learn_dictation_title),
                onBack = onClose,
                actions = {
                    if (ui != null && !ui.isLoading && !ui.isFinished && ui.exercises.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.learn_dictation_progress, ui.index + 1, ui.exercises.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (ui == null || ui.isLoading) {
                CircularProgressIndicator()
                return@Box
            }
            val exercise = ui.current
            when {
                ui.exercises.isEmpty() -> Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.learn_dictation_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onClose) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                exercise == null -> PracticeFinished(
                    title = pluralStringResource(R.plurals.learn_dictation_done, ui.exercises.size, ui.exercises.size),
                    goalLine = if (goal > 0) stringResource(R.string.learn_goal_progress, reviewsToday, goal) else null,
                    onAnotherRound = onAnotherRound,
                    onClose = onClose
                )
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        IconButton(
                            onClick = { onListen(exercise.fullSentence) },
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = stringResource(R.string.learn_dictation_listen),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    // Oír primero normal y luego despacio ayuda a separar las palabras
                    TextButton(
                        onClick = { onListenSlow(exercise.fullSentence) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(stringResource(R.string.learn_dictation_slower), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (missingVoiceLang != null) {
                        MissingVoiceNotice(missingVoiceLang)
                    }
                    // Dictado de oído: la frase se ve al responder o si la pides (o si la voz no funciona)
                    var showText by remember(ui.index) { mutableStateOf(false) }
                    val textVisible = showText || ui.selectedIndex != null || !voiceReady || missingVoiceLang != null
                    if (!voiceReady) {
                        Text(
                            text = stringResource(R.string.learn_dictation_voice_not_ready),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (textVisible) {
                        Text(
                            text = if (ui.selectedIndex != null) exercise.fullSentence else exercise.clozeSentence,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                            ),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.learn_dictation_listen_prompt),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { showText = true },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(stringResource(R.string.learn_dictation_show_text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PracticeOptions(
                        options = exercise.options,
                        correctIndex = exercise.correctIndex,
                        selectedIndex = ui.selectedIndex,
                        onSelect = onSelect
                    )
                    val selected = ui.selectedIndex
                    if (selected != null) {
                        Text(
                            text = if (selected == exercise.correctIndex) {
                                stringResource(R.string.learn_dictation_correct)
                            } else {
                                stringResource(R.string.learn_dictation_wrong, exercise.answer)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = answerColor(selected == exercise.correctIndex),
                            // TalkBack dice el resultado en cuanto aparece
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                        if (exercise.translation.isNotBlank()) {
                            Text(
                                text = "${exercise.answer} · ${exercise.translation}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onNext,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            Text(stringResource(R.string.learn_dictation_next), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aviso de que falta la voz de un idioma, con el botón para instalarla. En tono neutro (sin rojo):
 * no es un error del usuario.
 */
@Composable
fun MissingVoiceNotice(lang: String, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    R.string.audio_missing_voice,
                    dev.cpsaul.noticias.learning.audio.SpeechVoices.displayLanguage(lang)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) {
                Text(stringResource(R.string.audio_install_voice), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Texto del chip con lo que sabemos de verdad: contadores y, solo con datos suficientes, «al menos X %». */
@Composable
fun articleWordStatsText(stats: ArticleWordStats): String {
    val counts = stringResource(R.string.learn_article_counts, stats.knownWords, stats.learningWords)
    val percent = stats.knownPercentAtLeast ?: return counts
    return stringResource(R.string.learn_known_percent_at_least, percent) + " · " + counts
}

/** En el artículo (modo aprender): palabras que ya conoces y que estás aprendiendo, y qué significa el subrayado. */
@Composable
fun KnownWordsChip(stats: ArticleWordStats?, showMarkedLegend: Boolean, showNewLegend: Boolean = false) {
    val hasStats = stats != null && (!stats.isEmpty || stats.estimatedLevel != null)
    if (!hasStats && !showMarkedLegend) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (stats != null && hasStats) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Nivel aproximado del texto (A2–C1), calculado en el móvil sin IA
                stats.estimatedLevel?.let { level ->
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(
                            text = stringResource(R.string.learn_article_level, level.label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                if (!stats.isEmpty) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            text = articleWordStatsText(stats),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        if (showMarkedLegend) {
            Text(
                text = stringResource(if (showNewLegend) R.string.learn_marked_legend_with_new else R.string.learn_marked_legend),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Gramática en contexto: una pregunta sobre una frase de tus lecturas, con la explicación al responder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrammarPracticeScreen(
    ui: GrammarPracticeUi?,
    onSelect: (Int) -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onAnotherRound: () -> Unit = {},
    goal: Int = 0,
    reviewsToday: Int = 0,
    /** «Formas» (1.24.0) usa esta misma pantalla con su título y su texto de vacío. */
    title: String? = null,
    emptyText: String? = null,
    /** «Números al oído» (1.24.0): no hay frase escrita; se escucha y se elige. */
    onListen: (() -> Unit)? = null,
    onListenSlow: (() -> Unit)? = null
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(
                title = title ?: stringResource(R.string.learn_grammar_title),
                onBack = onClose,
                actions = {
                    if (ui != null && !ui.isFinished && ui.sentences.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.learn_dictation_progress, ui.index + 1, ui.sentences.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (ui == null) {
                CircularProgressIndicator()
                return@Box
            }
            val exercise = ui.exercise
            when {
                ui.isLoading && ui.sentences.isEmpty() -> CircularProgressIndicator()
                ui.sentences.isEmpty() -> PracticeMessage(
                    text = emptyText ?: stringResource(R.string.learn_grammar_empty),
                    onClose = onClose
                )
                ui.isFinished -> PracticeFinished(
                    title = pluralStringResource(R.plurals.learn_grammar_done, ui.sentences.size, ui.sentences.size),
                    goalLine = if (goal > 0) stringResource(R.string.learn_goal_progress, reviewsToday, goal) else null,
                    onAnotherRound = onAnotherRound,
                    onClose = onClose
                )
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val sentence = ui.sentences[ui.index].second
                    val highlight = MaterialTheme.colorScheme.primary
                    val annotated = remember(sentence, exercise?.focus, highlight) {
                        buildAnnotatedString {
                            append(sentence)
                            // Solo si el foco aparece una vez: marcar el «die» que no es confundiría
                            dev.cpsaul.noticias.learning.engine.PracticeParsing.uniqueFocusRange(sentence, exercise?.focus)?.let { range ->
                                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight), range.first, range.last + 1)
                            }
                        }
                    }
                    if (onListen != null) {
                        // Sin botón relleno aquí: el único relleno es «Siguiente», tras responder
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(onClick = onListen, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.learn_dictation_listen), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (onListenSlow != null) {
                                TextButton(onClick = onListenSlow, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(stringResource(R.string.learn_dictation_slower), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (sentence.isNotBlank()) Text(
                        text = annotated,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    when {
                        ui.isLoading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        ui.errorMessage != null -> {
                            Text(
                                text = ui.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = onRetry,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) { Text(stringResource(R.string.learn_retry), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        exercise != null -> {
                            // La etiqueta («DATIV») daría la respuesta: se muestra al responder
                            if (exercise.point.isNotBlank() && ui.selectedIndex != null) {
                                Text(
                                    text = exercise.point.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center
                                )
                            }
                            Text(
                                text = exercise.question,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            PracticeOptions(
                                options = exercise.options,
                                correctIndex = exercise.correctIndex,
                                selectedIndex = ui.selectedIndex,
                                onSelect = onSelect
                            )
                            val selected = ui.selectedIndex
                            if (selected != null) {
                                Text(
                                    text = stringResource(
                                        if (selected == exercise.correctIndex) R.string.learn_dictation_correct else R.string.learn_grammar_wrong
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = answerColor(selected == exercise.correctIndex),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                                )
                                Text(
                                    text = exercise.explanation,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = onNext,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                ) { Text(stringResource(R.string.learn_dictation_next), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * «Ordena la frase» (1.24.0): una frase real de tus lecturas en 4 a 6 trozos. Cada trozo es un botón
 * en su propia fila (nada que salte de línea); al tocarlo pasa a la frase, y «Quitar el último» lo
 * devuelve. Sin rojo: si no acierta, se enseña la frase buena y se puede escuchar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordOrderScreen(
    ui: dev.cpsaul.noticias.ui.viewmodel.WordOrderUi?,
    onTogglePiece: (Int) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    onListen: () -> Unit,
    onClose: () -> Unit,
    onAnotherRound: () -> Unit,
    goal: Int = 0,
    reviewsToday: Int = 0
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.word_order_title),
                onBack = onClose,
                actions = {
                    if (ui != null && !ui.isFinished && ui.items.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.learn_dictation_progress, ui.index + 1, ui.items.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val item = ui?.current
            when {
                ui == null || ui.isLoading -> CircularProgressIndicator()
                ui.items.isEmpty() -> PracticeMessage(text = stringResource(R.string.word_order_empty), onClose = onClose)
                ui.isFinished -> PracticeFinished(
                    title = pluralStringResource(R.plurals.learn_grammar_done, ui.items.size, ui.items.size),
                    goalLine = if (goal > 0) stringResource(R.string.learn_goal_progress, reviewsToday, goal) else null,
                    onAnotherRound = onAnotherRound,
                    onClose = onClose
                )
                item != null -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.word_order_prompt),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // La frase que vas formando (o un hueco)
                    val built = ui.placed.joinToString(" ") { item.pieces[it] }
                    Text(
                        text = if (built.isBlank()) "…" else built + if (ui.placed.size == item.pieces.size) item.endPunctuation else "",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    val result = ui.result
                    if (result == null) {
                        if (ui.placed.isNotEmpty()) {
                            TextButton(
                                onClick = { onTogglePiece(ui.placed.last()) },
                                modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.word_order_undo), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        item.shuffled.forEach { pieceIndex ->
                            val used = pieceIndex in ui.placed
                            OutlinedButton(
                                onClick = { onTogglePiece(pieceIndex) },
                                enabled = !used,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) {
                                Text(
                                    text = item.pieces[pieceIndex],
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                                    )
                                )
                            }
                        }
                        if (ui.placed.size == item.pieces.size) {
                            Button(
                                onClick = onCheck,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) { Text(stringResource(R.string.learn_writing_check), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    } else {
                        Text(
                            text = stringResource(if (result) R.string.learn_dictation_correct else R.string.word_order_wrong),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = answerColor(result),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                        )
                        if (!result) {
                            Text(
                                text = item.sentence,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedButton(
                            onClick = onListen,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.review_listen_sentence), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = onNext,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Text(stringResource(R.string.learn_dictation_next), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

/** Escribir y corregir: 2 o 3 frases con las palabras de hoy; la IA corrige y dice qué hiciste bien. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WritingPracticeScreen(
    ui: WritingPracticeUi?,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    /** Escuchar cada palabra (texto, idioma). */
    onSpeak: (String, String) -> Unit = { _, _ -> },
    goal: Int = 0,
    reviewsToday: Int = 0
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(title = stringResource(R.string.learn_writing_title), onBack = onClose)
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (ui == null || ui.isLoading) {
                CircularProgressIndicator()
                return@Box
            }
            when {
                ui.words.isEmpty() -> PracticeMessage(
                    text = stringResource(R.string.learn_writing_empty),
                    onClose = onClose
                )
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.learn_writing_prompt),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    // Cada palabra con su audio y la frase de tus lecturas: así se ve cómo se usa
                    ui.words.forEach { word ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${word.lemma.ifBlank { word.surfaceForm }} · ${word.contextualMeaning}",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                ui.sentences[word.id]?.let { sentence ->
                                    Text(
                                        text = sentence,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = { onSpeak(word.lemma.ifBlank { word.surfaceForm }, word.targetLang) }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.learning_listen_word)
                                )
                            }
                        }
                    }
                    val feedback = ui.feedback
                    if (feedback == null) {
                        OutlinedTextField(
                            value = ui.text,
                            onValueChange = onTextChange,
                            enabled = !ui.isChecking,
                            minLines = 4,
                            placeholder = { Text(stringResource(R.string.learn_writing_placeholder)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        ui.errorMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        // La IA trabajando se ve solo como el spinner dentro del botón
                        Button(
                            onClick = onSubmit,
                            enabled = ui.text.isNotBlank() && !ui.isChecking,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            if (ui.isChecking) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(R.string.learn_writing_check), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        if (feedback.praise.isNotBlank()) {
                            Text(
                                text = feedback.praise,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        // Lo que escribiste con los cambios marcados: tachado lo que sobra, en azul lo nuevo
                        val removedColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val addedColor = MaterialTheme.colorScheme.primary
                        val diff = remember(ui.text, feedback.corrected, removedColor, addedColor) {
                            buildAnnotatedString {
                                WritingDiff.words(ui.text, feedback.corrected).forEach { part ->
                                    when (part.kind) {
                                        DiffPart.Kind.SAME -> append(part.text)
                                        DiffPart.Kind.REMOVED -> {
                                            val start = length
                                            append(part.text.trimEnd())
                                            addStyle(
                                                SpanStyle(color = removedColor, textDecoration = TextDecoration.LineThrough),
                                                start,
                                                length
                                            )
                                            append(" ")
                                        }
                                        DiffPart.Kind.ADDED -> {
                                            val start = length
                                            append(part.text.trimEnd())
                                            addStyle(SpanStyle(color = addedColor, fontWeight = FontWeight.SemiBold), start, length)
                                            append(part.text.substring(part.text.trimEnd().length))
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = diff,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                            )
                        )
                        if (feedback.corrections.isEmpty()) {
                            Text(
                                text = stringResource(R.string.learn_writing_no_errors),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        feedback.corrections.forEach { c ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${c.original} → ${c.corrected}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (c.explanation.isNotBlank()) {
                                    Text(
                                        text = c.explanation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        // El mismo cierre que las otras prácticas: el objetivo y dos salidas
                        if (goal > 0) {
                            Text(
                                text = stringResource(R.string.learn_goal_progress, reviewsToday, goal),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onClose,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Text(stringResource(R.string.learn_writing_again), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

/** Opciones de una pregunta: resaltada la correcta y en gris la elegida si falla (dictado y gramática). */
@Composable
private fun PracticeOptions(
    options: List<String>,
    correctIndex: Int,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit
) {
    options.forEachIndexed { index, option ->
        val colors = when {
            selectedIndex == null -> ButtonDefaults.outlinedButtonColors()
            index == correctIndex -> ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            // La elegida por error queda en gris, sin rojo: el rojo es solo el género femenino
            index == selectedIndex -> ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> ButtonDefaults.outlinedButtonColors()
        }
        val state = when {
            selectedIndex == null -> null
            index == correctIndex -> stringResource(R.string.learn_option_correct)
            index == selectedIndex -> stringResource(R.string.learn_option_chosen)
            else -> null
        }
        OutlinedButton(
            onClick = { onSelect(index) },
            enabled = selectedIndex == null || index == correctIndex || index == selectedIndex,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics { if (state != null) stateDescription = state }
        ) {
            Text(
                option,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PracticeMessage(text: String, onClose: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onClose) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** Cierre de una práctica, igual que el del repaso: lo hecho, el objetivo y qué hacer. Sin aciertos ni fallos. */
@Composable
private fun PracticeFinished(
    title: String,
    goalLine: String?,
    onAnotherRound: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        goalLine?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Button(
            onClick = onAnotherRound,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(stringResource(R.string.review_another_round), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        OutlinedButton(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** Acierto en azul; un fallo en el color normal del texto, nunca en rojo. */
@Composable
private fun answerColor(correct: Boolean): Color =
    if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

/** Nombre en el idioma de la app de cada clave gramatical que puede llegar de la IA en «+ más». */
@Composable
private fun grammarKeyLabel(key: String): String {
    val res = when (key) {
        "gender", "genus", "genero", "género" -> R.string.grammar_key_gender
        "genitive", "genitiv", "genitivo" -> R.string.grammar_key_genitive
        "dative", "dativ", "dativo" -> R.string.grammar_key_dative
        "tense", "tempus", "tiempo" -> R.string.grammar_key_tense
        "praeteritum", "präteritum", "preterite", "simplepast", "past" -> R.string.grammar_key_preterite
        "comparative", "komparativ", "comparativo" -> R.string.grammar_key_comparative
        "superlative", "superlativ", "superlativo" -> R.string.grammar_key_superlative
        "register", "registro" -> R.string.grammar_key_register
        "mood", "modus", "modo" -> R.string.grammar_key_mood
        "person", "persona" -> R.string.grammar_key_person
        "number", "numerus", "numero", "número" -> R.string.grammar_key_number
        "declension", "deklination", "declinacion", "declinación" -> R.string.grammar_key_declension
        "reflexive", "reflexiv", "reflexivo" -> R.string.grammar_key_reflexive
        "synonym", "synonyms", "synonym(s)", "sinonimo", "sinónimo" -> R.string.grammar_key_synonym
        "opposite", "antonym", "antonyms", "antonimo", "antónimo" -> R.string.grammar_key_antonym
        else -> null
    }
    return if (res != null) stringResource(res) else key.replaceFirstChar { it.titlecase() }
}

/** Nombre de cada familia de gramática en el idioma de la app. */
internal fun grammarFamilyLabel(family: dev.cpsaul.noticias.learning.engine.GrammarFamily): Int = when (family) {
    dev.cpsaul.noticias.learning.engine.GrammarFamily.CASES -> R.string.grammar_family_cases
    dev.cpsaul.noticias.learning.engine.GrammarFamily.VERBS -> R.string.grammar_family_verbs
    dev.cpsaul.noticias.learning.engine.GrammarFamily.WORD_ORDER -> R.string.grammar_family_word_order
    dev.cpsaul.noticias.learning.engine.GrammarFamily.ENDINGS -> R.string.grammar_family_endings
    dev.cpsaul.noticias.learning.engine.GrammarFamily.ARTICLES -> R.string.grammar_family_articles
    dev.cpsaul.noticias.learning.engine.GrammarFamily.OTHER -> R.string.grammar_family_other
}

/**
 * Mazos por tema (1.24.0): una hoja, una decisión. Una fila por mazo; tocarla empieza la ronda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeDecksSheet(
    decks: List<dev.cpsaul.noticias.learning.engine.ThemeDecks.Deck>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.decks_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            decks.forEach { deck ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { onPick(deck.key) }
                        .testTag("deck_${deck.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (deck.isAustrian) stringResource(R.string.decks_austrian) else deck.label,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = pluralStringResource(R.plurals.decks_words, deck.vocabIds.size, deck.vocabIds.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
