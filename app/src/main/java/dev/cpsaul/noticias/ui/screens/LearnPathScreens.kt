package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.Dp
import dev.cpsaul.noticias.ui.components.LocalAdaptiveLayout
import dev.cpsaul.noticias.ui.components.LocalHomeOnScreen
import dev.cpsaul.noticias.ui.components.LEARN_MAX_WIDTH
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.PracticeTimeStore
import dev.cpsaul.noticias.learning.engine.GrammarFamily
import dev.cpsaul.noticias.learning.engine.LearningPath
import dev.cpsaul.noticias.learning.engine.LearningPractice
import dev.cpsaul.noticias.learning.engine.PathStep
import dev.cpsaul.noticias.learning.engine.PathStepPlan
import dev.cpsaul.noticias.learning.engine.StepStatus
import dev.cpsaul.noticias.learning.engine.ThemeDecks
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.viewmodel.LearningResume

private val STEP_CIRCLE = 52.dp
private val STEP_ROW = 88.dp
private val LEARN_BUTTON_MAX_WIDTH = 400.dp

/**
 * Portada de Aprender (1.36.0): el camino de hoy en cuatro pasos (Recordar, Escuchar, Construir y
 * Usar), un solo botón que lo recorre y «Tus palabras». Tocar un paso enseña todos sus ejercicios.
 */
@Composable
fun LearnHomeScreen(
    learningPrefs: LearningPreferences,
    progress: LearningProgressSummary?,
    path: List<PathStepPlan>,
    /** El ejercicio y si forma parte del camino: con «Empezar», al acabar se sigue por el paso siguiente. */
    onStartPractice: (LearningPractice, Boolean) -> Unit,
    onStartDeck: (String) -> Unit,
    onOpenVocabulary: () -> Unit,
    onOpenSettings: () -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    /** Sin palabras todavía: el único paso útil es ir a leer. */
    onOpenPortada: () -> Unit = {},
    resume: LearningResume = LearningResume(),
    practiceMinutes: Map<String, Int> = PracticeTimeStore.DEFAULT_MINUTES,
    grammarToPractise: GrammarFamily? = null,
    themeDecks: List<ThemeDecks.Deck> = emptyList()
) {
    var openStep by rememberSaveable { mutableStateOf<PathStep?>(null) }
    val due = progress?.dueCardsCount ?: 0
    val isGerman = learningPrefs.targetLanguage.lowercase().startsWith("de")

    // En tablet, el paso elegido va al lado; sin camino que enseñar (apagado o sin palabras), una sola columna.
    if (LocalAdaptiveLayout.current.learnTwoPane && learningPrefs.enabled && progress != null && (progress.totalVocabulary > 0 || due > 0)) {
        LearnTwoPane(
            path = path,
            due = due,
            resume = resume,
            practiceMinutes = practiceMinutes,
            grammarToPractise = grammarToPractise,
            themeDecks = themeDecks,
            isGerman = isGerman,
            nextReviewMillis = progress.nextReviewMillis,
            onStartPractice = onStartPractice,
            onStartDeck = onStartDeck,
            onOpenVocabulary = onOpenVocabulary,
            bottomInset = bottomPadding.calculateBottomPadding(),
            modifier = modifier
        )
        return
    }

    val onScreen = LocalHomeOnScreen.current
    path.firstOrNull { it.step == openStep }?.takeIf { onScreen }?.let { plan ->
        StepSheet(
            plan = plan,
            dueCards = due,
            resume = resume,
            grammarToPractise = grammarToPractise,
            themeDecks = themeDecks,
            isGerman = isGerman,
            onPick = { practice ->
                openStep = null
                onStartPractice(practice, false)
            },
            onPickDeck = { key ->
                openStep = null
                onStartDeck(key)
            },
            onDismiss = { openStep = null }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 96.dp)
    ) {
        item(key = "learn_header") { header() }

        if (!learningPrefs.enabled) {
            item(key = "learn_disabled") {
                OneStep(
                    title = stringResource(R.string.learn_disabled_title),
                    body = stringResource(R.string.learn_disabled_body),
                    button = stringResource(R.string.learn_open_settings),
                    onClick = onOpenSettings
                )
            }
            return@LazyColumn
        }

        // Sin contar todavía las tarjetas (un instante al abrir), «Empezar» se las saltaría
        if (progress == null) return@LazyColumn

        // Primera vez, sin palabras: nada de prácticas vacías, solo el paso que funciona
        if (progress.totalVocabulary == 0 && due == 0) {
            item(key = "learn_empty") {
                OneStep(
                    title = stringResource(R.string.learn_empty_title),
                    body = stringResource(R.string.learn_empty_body),
                    button = stringResource(R.string.learn_empty_button),
                    onClick = onOpenPortada
                )
            }
            return@LazyColumn
        }

        val next = LearningPath.next(path)
        item(key = "learn_path") {
            Column(modifier = Modifier.widthIn(max = LEARN_MAX_WIDTH).padding(horizontal = Fiordo.gutter, vertical = Fiordo.gapSmall)) {
                path.forEachIndexed { index, plan ->
                    PathStepRow(
                        plan = plan,
                        isNext = plan.step == next?.step,
                        line = stepLine(plan, due, practiceMinutes, resume),
                        first = index == 0,
                        last = index == path.lastIndex,
                        // El tramo de arriba se colorea cuando el paso anterior ya está hecho
                        previousDone = index > 0 && path[index - 1].status == StepStatus.DONE,
                        onClick = { openStep = plan.step }
                    )
                }
            }
        }

        item(key = "learn_action") {
            Column(
                modifier = Modifier.widthIn(max = LEARN_MAX_WIDTH).fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = Fiordo.gapSmall),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
            ) {
                if (next != null) {
                    val minutes = LearningPath.minutesLeft(path) { minutesOf(it, due, practiceMinutes) }
                    val label = if (path.any { it.status == StepStatus.DONE }) R.string.path_continue else R.string.path_start
                    PathButton(
                        text = stringResource(label, minutes),
                        onClick = { onStartPractice(next.practice, true) },
                        modifier = Modifier.testTag("learn_start")
                    )
                } else {
                    Text(
                        text = stringResource(R.string.path_complete),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("learn_path_complete")
                    )
                    if (due > 0) {
                        PathButton(
                            text = stringResource(R.string.path_more_cards),
                            onClick = { onStartPractice(LearningPractice.REVIEW, false) }
                        )
                    } else {
                        NextReviewLine(nextReviewMillis = progress.nextReviewMillis)
                    }
                }
            }
        }

        item(key = "learn_words") {
            Column(modifier = Modifier.widthIn(max = LEARN_MAX_WIDTH).padding(horizontal = Fiordo.gutter, vertical = Fiordo.gapSmall)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PracticeRow(
                    icon = Icons.Default.Style,
                    title = stringResource(R.string.learn_words_title),
                    onClick = onOpenVocabulary,
                    modifier = Modifier.testTag("learn_words_row")
                )
            }
        }
    }
}

/**
 * Entre paso y paso: qué acabas de hacer, qué toca ahora y tres salidas (seguir, cambiar de ejercicio
 * o dejarlo por hoy). Con el camino completo, solo el cierre.
 */
@Composable
fun PathNextScreen(
    path: List<PathStepPlan>,
    justDone: PathStep?,
    dueCards: Int,
    goal: Int,
    reviewsToday: Int,
    nextReviewMillis: Long?,
    practiceMinutes: Map<String, Int>,
    resume: LearningResume,
    grammarToPractise: GrammarFamily?,
    themeDecks: List<ThemeDecks.Deck>,
    isGerman: Boolean,
    onStartPractice: (LearningPractice) -> Unit,
    onStartDeck: (String) -> Unit,
    onLeave: () -> Unit,
    /** Deshacer la última nota del repaso recién acabado; null si no hay. */
    onUndo: (() -> Unit)? = null
) {
    val next = LearningPath.next(path)
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing && next != null) {
        StepSheet(
            plan = next,
            dueCards = dueCards,
            resume = resume,
            grammarToPractise = grammarToPractise,
            themeDecks = themeDecks,
            isGerman = isGerman,
            onPick = {
                choosing = false
                onStartPractice(it)
            },
            onPickDeck = {
                choosing = false
                onStartDeck(it)
            },
            onDismiss = { choosing = false }
        )
    }
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Fiordo.gutter, vertical = Fiordo.gapLarge)
        ) {
            PathDots(path = path, next = next?.step)
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
                ) {
                    Icon(
                        if (next == null) Icons.Default.Check else stepIcon(next.step),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = Fiordo.gap).size(88.dp)
                    )
                    if (next == null) {
                        PathTitle(stringResource(R.string.path_complete))
                        PathNote(stringResource(R.string.learn_goal_progress, reviewsToday, goal))
                        if (dueCards <= 0) NextReviewLine(nextReviewMillis = nextReviewMillis)
                    } else {
                        val doneNow = path.firstOrNull { it.step == justDone && it.status == StepStatus.DONE }
                        PathNote(
                            if (doneNow != null) {
                                stringResource(R.string.path_step_then, stringResource(stepTitle(doneNow.step)))
                            } else {
                                stringResource(R.string.path_now)
                            }
                        )
                        PathTitle(stringResource(stepTitle(next.step)))
                        PathNote(stepLine(next, dueCards, practiceMinutes, resume))
                    }
                    onUndo?.let {
                        TextButton(onClick = it) {
                            Text(stringResource(R.string.review_undo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
            ) {
                if (next == null) {
                    PathButton(text = stringResource(R.string.learn_finish), onClick = onLeave)
                } else {
                    PathButton(text = stringResource(R.string.path_next), onClick = { onStartPractice(next.practice) })
                    OutlinedButton(
                        onClick = { choosing = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) { Text(stringResource(R.string.path_change), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    TextButton(onClick = onLeave, modifier = Modifier.heightIn(min = Fiordo.minTouch)) {
                        Text(stringResource(R.string.path_leave), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Un único paso posible (modo apagado o sin palabras): qué pasa, qué hacer y un botón. */
@Composable
private fun OneStep(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = LEARN_MAX_WIDTH).padding(horizontal = Fiordo.gutter, vertical = Fiordo.inset),
        verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(text = body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PathButton(text = button, onClick = onClick)
    }
}

@Composable
private fun PathButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PathTitle(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center
)

@Composable
private fun PathNote(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center
)

/** Un paso del camino: círculo unido al anterior y al siguiente, nombre y ejercicio de hoy. */
@Composable
private fun PathStepRow(
    plan: PathStepPlan,
    isNext: Boolean,
    line: String,
    first: Boolean,
    last: Boolean,
    previousDone: Boolean,
    onClick: () -> Unit
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val doneColor = MaterialTheme.colorScheme.primary
    val nextLabel = stringResource(R.string.path_up_next)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = STEP_ROW)
            .drawBehind {
                val x = STEP_CIRCLE.toPx() / 2
                val radius = STEP_CIRCLE.toPx() / 2
                val stroke = 2.dp.toPx()
                if (!first) {
                    drawLine(if (previousDone) doneColor else lineColor, Offset(x, 0f), Offset(x, center.y - radius), stroke)
                }
                if (!last) {
                    val color = if (plan.status == StepStatus.DONE) doneColor else lineColor
                    drawLine(color, Offset(x, center.y + radius), Offset(x, size.height), stroke)
                }
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (isNext) stateDescription = nextLabel }
            .testTag("learn_step_${plan.step.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepCircle(plan = plan, isNext = isNext)
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = stringResource(stepTitle(plan.step)),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        RowArrow()
    }
}

@Composable
private fun StepCircle(plan: PathStepPlan, isNext: Boolean) {
    val done = plan.status == StepStatus.DONE
    val colors = MaterialTheme.colorScheme
    val fill = when {
        done -> colors.primaryContainer
        isNext -> colors.primary
        else -> colors.surface
    }
    val content = when {
        done -> colors.onPrimaryContainer
        isNext -> colors.onPrimary
        else -> colors.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(STEP_CIRCLE)
            .background(fill, CircleShape)
            .border(2.dp, if (done || isNext) fill else colors.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (done) Icons.Default.Check else stepIcon(plan.step),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(26.dp)
        )
    }
}

/** Los cuatro pasos en una línea, arriba de la pantalla de paso siguiente. */
@Composable
private fun PathDots(path: List<PathStepPlan>, next: PathStep?) {
    val description = stringResource(R.string.path_steps_a11y, path.count { it.status == StepStatus.DONE }, path.size)
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically
    ) {
        path.forEachIndexed { index, plan ->
            StepCircle(plan = plan, isNext = plan.step == next)
            if (index < path.lastIndex) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(2.dp)
                        .background(
                            if (plan.status == StepStatus.DONE) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                )
            }
        }
    }
}

/** Todos los ejercicios de un paso; el de hoy va marcado. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepSheet(
    plan: PathStepPlan,
    dueCards: Int,
    resume: LearningResume,
    grammarToPractise: GrammarFamily?,
    themeDecks: List<ThemeDecks.Deck>,
    isGerman: Boolean,
    onPick: (LearningPractice) -> Unit,
    onPickDeck: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showDecks by rememberSaveable { mutableStateOf(false) }
    if (showDecks) {
        ThemeDecksSheet(decks = themeDecks, onPick = onPickDeck, onDismiss = { showDecks = false })
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = Fiordo.gutter, end = Fiordo.gutter, bottom = Fiordo.gapLarge)
        ) {
            Text(
                text = stringResource(stepTitle(plan.step)),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = Fiordo.gapSmall)
            )
            StepPractices(plan, dueCards, resume, grammarToPractise, themeDecks, isGerman, onPick, onShowDecks = { showDecks = true })
        }
    }
}

/** Las filas de ejercicios de un paso, en la hoja del móvil y en la tarjeta de la tablet. */
@Composable
private fun StepPractices(
    plan: PathStepPlan,
    dueCards: Int,
    resume: LearningResume,
    grammarToPractise: GrammarFamily?,
    themeDecks: List<ThemeDecks.Deck>,
    isGerman: Boolean,
    onPick: (LearningPractice) -> Unit,
    onShowDecks: () -> Unit
) {
    val practices = plan.step.practices.filter {
        when (it) {
            LearningPractice.DECK -> themeDecks.isNotEmpty()
            LearningPractice.NUMBERS -> isGerman
            else -> true
        }
    }
    practices.forEach { practice ->
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        PracticeRow(
            icon = practiceIcon(practice),
            title = stringResource(practiceTitle(practice)),
            subtitle = practiceSubtitle(practice, dueCards, resume, grammarToPractise, themeDecks),
            isToday = practice == plan.practice && plan.status == StepStatus.PENDING,
            onClick = { if (practice == LearningPractice.DECK) onShowDecks() else onPick(practice) },
            modifier = Modifier.testTag("practice_${practice.name}")
        )
    }
}

/**
 * Aprender en tablet (1.41.0): a la izquierda, el camino de hoy; a la derecha, en una tarjeta grande, el
 * paso elegido con su botón y todos sus ejercicios. En el móvil eso mismo es una hoja que sube.
 */
@Composable
private fun LearnTwoPane(
    path: List<PathStepPlan>,
    due: Int,
    resume: LearningResume,
    practiceMinutes: Map<String, Int>,
    grammarToPractise: GrammarFamily?,
    themeDecks: List<ThemeDecks.Deck>,
    isGerman: Boolean,
    nextReviewMillis: Long?,
    onStartPractice: (LearningPractice, Boolean) -> Unit,
    onStartDeck: (String) -> Unit,
    onOpenVocabulary: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier
) {
    val layout = LocalAdaptiveLayout.current
    val next = LearningPath.next(path)
    var picked by rememberSaveable { mutableStateOf<PathStep?>(null) }
    var showDecks by rememberSaveable { mutableStateOf(false) }
    val plan = path.firstOrNull { it.step == picked } ?: next ?: path.firstOrNull() ?: return
    if (showDecks && LocalHomeOnScreen.current) {
        ThemeDecksSheet(
            decks = themeDecks,
            onPick = {
                showDecks = false
                onStartDeck(it)
            },
            onDismiss = { showDecks = false }
        )
    }
    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(start = layout.pageMargin, end = layout.pageMargin, top = Fiordo.gapLarge, bottom = bottomInset + Fiordo.gapLarge),
        horizontalArrangement = Arrangement.spacedBy(if (layout.stackedTopBar) Fiordo.gapLarge else 40.dp)
    ) {
        Column(
            modifier = Modifier.width(if (layout.stackedTopBar) 260.dp else 340.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
        ) {
            Text(
                text = stringResource(R.string.learn_path_today),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = Fiordo.gapSmall).semantics { heading() }
            )
            Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)) {
                path.forEach { step ->
                    StepTab(
                        plan = step,
                        isNext = step.step == next?.step,
                        line = stepLine(step, due, practiceMinutes, resume),
                        selected = step.step == plan.step,
                        onClick = { picked = step.step }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = Fiordo.gapSmall))
            PracticeRow(
                icon = Icons.Default.Style,
                title = stringResource(R.string.learn_words_title),
                onClick = onOpenVocabulary,
                modifier = Modifier.testTag("learn_words_row").padding(horizontal = Fiordo.gap)
            )
        }
        Surface(
            shape = Fiordo.cornerSheet,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            // En vertical la tarjeta mide lo que su contenido: a toda la altura quedaba casi vacía.
            modifier = Modifier.weight(1f).then(if (layout.stackedTopBar) Modifier else Modifier.fillMaxHeight())
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(if (layout.stackedTopBar) Fiordo.gapLarge else 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Fiordo.gapSmall, Alignment.CenterVertically)
            ) {
                Icon(
                    if (plan.status == StepStatus.DONE) Icons.Default.Check else stepIcon(plan.step),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = Fiordo.gapSmall).size(64.dp)
                )
                PathTitle(stringResource(stepTitle(plan.step)))
                PathNote(if (next == null) stringResource(R.string.path_complete) else stepLine(plan, due, practiceMinutes, resume))
                val buttonModifier = Modifier.padding(vertical = Fiordo.gap).widthIn(max = LEARN_BUTTON_MAX_WIDTH).testTag("learn_start")
                when {
                    // El que toca: el mismo «Empezar» del móvil, que recorre el camino entero.
                    plan.step == next?.step -> PathButton(
                        text = stringResource(
                            if (path.any { it.status == StepStatus.DONE }) R.string.path_continue else R.string.path_start,
                            LearningPath.minutesLeft(path) { minutesOf(it, due, practiceMinutes) }
                        ),
                        onClick = { onStartPractice(plan.practice, true) },
                        modifier = buttonModifier
                    )
                    plan.status == StepStatus.PENDING -> PathButton(
                        text = stringResource(R.string.path_start, minutesOf(plan.practice, due, practiceMinutes)),
                        onClick = { onStartPractice(plan.practice, false) },
                        modifier = buttonModifier
                    )
                    next == null && due > 0 -> PathButton(
                        text = stringResource(R.string.path_more_cards),
                        onClick = { onStartPractice(LearningPractice.REVIEW, false) },
                        modifier = buttonModifier
                    )
                    next == null -> NextReviewLine(nextReviewMillis = nextReviewMillis)
                }
                Column(modifier = Modifier.widthIn(max = LEARN_MAX_WIDTH)) {
                    StepPractices(
                        plan = plan,
                        dueCards = due,
                        resume = resume,
                        grammarToPractise = grammarToPractise,
                        themeDecks = themeDecks,
                        isGerman = isGerman,
                        onPick = { onStartPractice(it, false) },
                        onShowDecks = { showDecks = true }
                    )
                }
            }
        }
    }
}

/** Un paso en la columna de la izquierda; el elegido, sobre fondo azul claro. */
@Composable
private fun StepTab(plan: PathStepPlan, isNext: Boolean, line: String, selected: Boolean, onClick: () -> Unit) {
    val nextLabel = stringResource(R.string.path_up_next)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(Fiordo.cornerCard)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { if (isNext) stateDescription = nextLabel }
            .testTag("learn_step_${plan.step.name}")
            .padding(horizontal = Fiordo.inset, vertical = Fiordo.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Fiordo.inset)
    ) {
        StepCircle(plan = plan, isNext = isNext)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(stepTitle(plan.step)),
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Una fila que se toca entera: icono, nombre, una línea y la flecha. */
@Composable
private fun PracticeRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isToday: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (subtitle == null) 60.dp else 76.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Fiordo.gapSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isToday) {
            Surface(shape = Fiordo.cornerSmall, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    text = stringResource(R.string.path_today_chip),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        RowArrow()
    }
}

@Composable
private fun RowArrow() = Icon(
    Icons.AutoMirrored.Filled.KeyboardArrowRight,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant
)

/** La línea bajo el nombre del paso: hecho, sin nada hoy, o el ejercicio y sus minutos. */
@Composable
private fun stepLine(plan: PathStepPlan, due: Int, minutes: Map<String, Int>, resume: LearningResume): String = when (plan.status) {
    StepStatus.DONE -> stringResource(R.string.path_done)
    StepStatus.NOTHING_TODAY -> stringResource(
        if (plan.step == PathStep.RECALL) R.string.path_up_to_date else R.string.path_not_today
    )
    StepStatus.PENDING -> {
        val cards = LearningPath.cardsInRound(due)
        val name = if (plan.practice == LearningPractice.REVIEW) {
            pluralStringResource(R.plurals.path_cards_count, cards, cards)
        } else {
            stringResource(practiceTitle(plan.practice))
        }
        resumeText(plan.practice, resume) ?: stringResource(R.string.path_line, name, minutesOf(plan.practice, due, minutes))
    }
}

/** «Sigue donde lo dejaste», si ese ejercicio se quedó hoy a medias. */
@Composable
private fun resumeText(practice: LearningPractice, resume: LearningResume): String? {
    val left = when (practice) {
        LearningPractice.DICTATION -> resume.dictationLeft
        LearningPractice.GRAMMAR -> resume.grammarLeft
        else -> 0
    }
    return if (left > 0) pluralStringResource(R.plurals.learn_resume_left, left, left) else null
}

@Composable
private fun practiceSubtitle(
    practice: LearningPractice,
    due: Int,
    resume: LearningResume,
    grammarToPractise: GrammarFamily?,
    themeDecks: List<ThemeDecks.Deck>
): String = resumeText(practice, resume) ?: when (practice) {
    LearningPractice.REVIEW ->
        if (due > 0) pluralStringResource(R.plurals.learn_due_cards, due, due) else stringResource(R.string.learn_no_due)
    LearningPractice.DECK -> pluralStringResource(R.plurals.decks_subtitle, themeDecks.size, themeDecks.size)
    LearningPractice.DICTATION -> stringResource(R.string.learn_dictation_subtitle)
    LearningPractice.NUMBERS -> stringResource(R.string.numbers_subtitle)
    LearningPractice.FORMS -> stringResource(R.string.forms_subtitle)
    LearningPractice.GRAMMAR ->
        if (grammarToPractise != null) {
            stringResource(R.string.grammar_to_practise, stringResource(grammarFamilyLabel(grammarToPractise)))
        } else {
            stringResource(R.string.learn_grammar_subtitle)
        }
    LearningPractice.WORD_ORDER -> stringResource(R.string.word_order_subtitle)
    LearningPractice.PRONUNCIATION -> stringResource(R.string.pron_subtitle)
    LearningPractice.WRITING -> stringResource(R.string.learn_writing_subtitle)
}

private fun minutesOf(practice: LearningPractice, due: Int, minutes: Map<String, Int>): Int {
    val key = when (practice) {
        LearningPractice.REVIEW, LearningPractice.DECK -> return LearningPath.cardMinutes(LearningPath.cardsInRound(due))
        LearningPractice.DICTATION -> PracticeTimeStore.DICTATION
        LearningPractice.NUMBERS -> PracticeTimeStore.NUMBERS
        LearningPractice.FORMS -> PracticeTimeStore.FORMS
        LearningPractice.GRAMMAR -> PracticeTimeStore.GRAMMAR
        LearningPractice.WORD_ORDER -> PracticeTimeStore.WORD_ORDER
        LearningPractice.PRONUNCIATION -> PracticeTimeStore.PRONUNCIATION
        LearningPractice.WRITING -> PracticeTimeStore.WRITING
    }
    return minutes[key] ?: PracticeTimeStore.DEFAULT_MINUTES.getValue(key)
}

private fun stepTitle(step: PathStep): Int = when (step) {
    PathStep.RECALL -> R.string.path_step_recall
    PathStep.LISTEN -> R.string.path_step_listen
    PathStep.BUILD -> R.string.path_step_build
    PathStep.USE -> R.string.path_step_use
}

private fun stepIcon(step: PathStep): ImageVector = when (step) {
    PathStep.RECALL -> Icons.Default.Style
    PathStep.LISTEN -> Icons.Default.Headphones
    PathStep.BUILD -> Icons.Default.Widgets
    PathStep.USE -> Icons.Default.Edit
}

private fun practiceTitle(practice: LearningPractice): Int = when (practice) {
    LearningPractice.REVIEW -> R.string.path_cards
    LearningPractice.DECK -> R.string.decks_title
    LearningPractice.DICTATION -> R.string.learn_dictation_title
    LearningPractice.NUMBERS -> R.string.numbers_title
    LearningPractice.FORMS -> R.string.forms_title
    LearningPractice.GRAMMAR -> R.string.learn_grammar_title
    LearningPractice.WORD_ORDER -> R.string.word_order_title
    LearningPractice.PRONUNCIATION -> R.string.pron_title
    LearningPractice.WRITING -> R.string.learn_writing_title
}

private fun practiceIcon(practice: LearningPractice): ImageVector = when (practice) {
    LearningPractice.REVIEW -> Icons.Default.Style
    LearningPractice.DECK -> Icons.Default.GridView
    LearningPractice.DICTATION -> Icons.Default.Headphones
    LearningPractice.NUMBERS -> Icons.Default.Tag
    LearningPractice.FORMS -> Icons.Default.Spellcheck
    LearningPractice.GRAMMAR -> Icons.Default.Quiz
    LearningPractice.WORD_ORDER -> Icons.Default.Reorder
    LearningPractice.PRONUNCIATION -> Icons.Default.Mic
    LearningPractice.WRITING -> Icons.Default.Edit
}
