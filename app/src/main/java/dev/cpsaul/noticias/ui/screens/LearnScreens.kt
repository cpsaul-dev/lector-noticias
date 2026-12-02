package dev.cpsaul.noticias.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import dev.cpsaul.noticias.ui.components.SubScreenTopAppBar
import dev.cpsaul.noticias.ui.viewmodel.DictationUi
import dev.cpsaul.noticias.ui.viewmodel.ReviewSessionUi

private val DAILY_GOAL_OPTIONS = listOf(5, 10, 20, 30)
private const val RECENT_WORDS_SHOWN = 5

/**
 * Pestaña «Aprender» de la píldora: lo que haces fuera del artículo
 * (repasar con tarjetas, objetivo diario y racha, dictado, tus palabras y el progreso).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnHomeScreen(
    learningPrefs: LearningPreferences,
    progress: LearningProgressSummary?,
    activity: LearningDailyActivity,
    vocabulary: List<VocabularyKnowledgeEntity>,
    onStartReview: () -> Unit,
    onStartDictation: () -> Unit,
    onOpenVocabulary: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetDailyGoal: (Int) -> Unit,
    onSpeakWord: (String, String) -> Unit,
    bottomPadding: PaddingValues,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {}
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 96.dp)
    ) {
        item(key = "learn_header") { header() }

        if (!learningPrefs.enabled) {
            item(key = "learn_disabled") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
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
                    Button(onClick = onOpenSettings) { Text(stringResource(R.string.learn_open_settings)) }
                }
            }
            return@LazyColumn
        }

        val due = progress?.dueCardsCount ?: 0
        val goal = learningPrefs.dailyReviewGoal.coerceAtLeast(1)

        // Hoy: tarjetas pendientes, objetivo diario y racha
        item(key = "learn_today") {
            LearnSection(title = stringResource(R.string.learn_today)) {
                Text(
                    text = if (due > 0) {
                        pluralStringResource(R.plurals.learn_due_cards, due, due)
                    } else {
                        stringResource(R.string.learn_no_due)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Button(
                    onClick = onStartReview,
                    enabled = due > 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Text(stringResource(R.string.learn_review_button))
                }
                LinearProgressIndicator(
                    progress = { (activity.reviewsToday.toFloat() / goal).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.learn_goal_progress, activity.reviewsToday, goal),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activity.streakDays > 0) {
                        Text(
                            text = pluralStringResource(R.plurals.learn_streak_days, activity.streakDays, activity.streakDays),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item(key = "learn_goal") {
            LearnSection(title = stringResource(R.string.learn_goal_title)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAILY_GOAL_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = option == learningPrefs.dailyReviewGoal,
                            onClick = { onSetDailyGoal(option) },
                            label = { Text(option.toString()) }
                        )
                    }
                }
            }
        }

        item(key = "learn_dictation") {
            LearnSection(title = stringResource(R.string.learn_dictation_title)) {
                Text(
                    text = stringResource(R.string.learn_dictation_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onStartDictation) {
                    Text(stringResource(R.string.learn_dictation_start))
                }
            }
        }

        item(key = "learn_words") {
            val consolidated = progress?.consolidatedCount ?: 0
            LearnSection(
                title = stringResource(R.string.learn_words_title),
                action = {
                    TextButton(onClick = onOpenVocabulary) { Text(stringResource(R.string.learn_words_open)) }
                }
            ) {
                Text(
                    text = pluralStringResource(R.plurals.learn_words_summary, vocabulary.size, vocabulary.size, consolidated),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(vocabulary.take(RECENT_WORDS_SHOWN), key = { "learn_word_${it.id}" }) { word ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = word.surfaceForm,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = word.contextualMeaning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onSpeakWord(word.surfaceForm, word.targetLang) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.learning_listen_word)
                    )
                }
            }
        }

        if (progress != null) {
            item(key = "learn_progress") {
                LearnSection(title = stringResource(R.string.learning_vocab_and_progress)) {
                    Text(
                        text = stringResource(
                            R.string.learning_stats_summary,
                            progress.totalVocabulary,
                            progress.consolidatedCount,
                            progress.averageDerivedRetentionPercent
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.learn_reading_minutes, progress.totalActiveReadingMinutes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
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
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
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
    onGrade: (FsrsRating) -> Unit,
    onSpeak: (String, String) -> Unit,
    onClose: () -> Unit
) {
    Scaffold(
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.review_title),
                onBack = onClose,
                actions = {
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
                current == null -> ReviewFinished(ui = ui, onClose = onClose)
                else -> ReviewCardStep(
                    item = current,
                    // La tarjeta se vuelve a mostrar boca arriba tras cada nota, aunque se repita
                    stepKey = ui.session.reviewed,
                    previews = ui.previews,
                    onGrade = onGrade,
                    onSpeak = onSpeak
                )
            }
        }
    }
}

@Composable
private fun ReviewFinished(ui: ReviewSessionUi, onClose: () -> Unit) {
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
        } else {
            Text(
                text = stringResource(R.string.review_done_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.review_done_body, ui.session.reviewed, ui.session.failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Button(onClick = onClose) { Text(stringResource(R.string.learn_finish)) }
    }
}

@Composable
private fun ReviewCardStep(
    item: ReviewCardItem,
    stepKey: Int,
    previews: Map<FsrsRating, Long>,
    onGrade: (FsrsRating) -> Unit,
    onSpeak: (String, String) -> Unit
) {
    var flipped by remember(stepKey) { mutableStateOf(false) }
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
            onFlip = {
                val wasFlipped = flipped
                flipped = !flipped
                if (!wasFlipped) onSpeak(item.vocab.surfaceForm, item.vocab.targetLang)
            },
            onSpeak = onSpeak
        )
        if (!flipped) {
            Text(
                text = stringResource(R.string.review_tap_to_flip),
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
                Text(stringResource(R.string.review_show_answer))
            }
        } else {
            GradeButtons(previews = previews, onGrade = onGrade)
        }
    }
}

@Composable
private fun FlipCard(
    item: ReviewCardItem,
    flipped: Boolean,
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
            .clickable(role = Role.Button, onClick = onFlip)
            .semantics { contentDescription = if (showBack) backA11y else frontA11y }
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
            if (showBack) CardBack(item = item, onSpeak = onSpeak) else CardFront(item = item)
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
        val spans = UnknownWordMarker.spansToMark(sentence, forms, locale)
        buildAnnotatedString {
            append(sentence)
            spans.forEach { range ->
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight), range.first, range.last + 1)
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun CardBack(item: ReviewCardItem, onSpeak: (String, String) -> Unit) {
    val vocab = item.vocab
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = vocab.surfaceForm,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { onSpeak(vocab.surfaceForm, vocab.targetLang) }) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.review_listen))
            }
        }
        Text(
            text = vocab.contextualMeaning,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        val grammarLine = remember(vocab.id, vocab.grammarJson, vocab.partOfSpeech, vocab.lemma) {
            buildList {
                if (!vocab.lemma.equals(vocab.surfaceForm, ignoreCase = true) && vocab.lemma.isNotBlank()) add(vocab.lemma)
                if (vocab.partOfSpeech.isNotBlank()) add(vocab.partOfSpeech)
                addAll(item.grammar.values)
            }.joinToString(" · ")
        }
        if (grammarLine.isNotBlank()) {
            Text(
                text = grammarLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (item.contextSentence.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.contextSentence,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false)
                )
                IconButton(onClick = { onSpeak(item.contextSentence, vocab.targetLang) }) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.review_listen))
                }
            }
        }
    }
}

@Composable
private fun GradeButtons(previews: Map<FsrsRating, Long>, onGrade: (FsrsRating) -> Unit) {
    val grades = listOf(
        FsrsRating.AGAIN to R.string.learning_rating_again,
        FsrsRating.HARD to R.string.learning_rating_hard,
        FsrsRating.GOOD to R.string.learning_rating_good,
        FsrsRating.EASY to R.string.learning_rating_easy
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        grades.forEach { (rating, labelRes) ->
            val interval = previews[rating]?.let { formatReviewInterval(it) }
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
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) { content() }
            } else {
                OutlinedButton(
                    onClick = { onGrade(rating) },
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) { content() }
            }
        }
    }
}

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
    onSelect: (Int) -> Unit,
    onNext: () -> Unit,
    onListen: (String) -> Unit,
    onClose: () -> Unit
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
                    Button(onClick = onClose) { Text(stringResource(R.string.learn_finish)) }
                }
                exercise == null -> Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.learn_dictation_done, ui.correctCount, ui.exercises.size),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = onClose) { Text(stringResource(R.string.learn_finish)) }
                }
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
                    TextButton(
                        onClick = { onListen(exercise.fullSentence) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(stringResource(R.string.learn_dictation_listen))
                    }
                    Text(
                        text = if (ui.selectedIndex != null) exercise.fullSentence else exercise.clozeSentence,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    exercise.options.forEachIndexed { index, option ->
                        val selected = ui.selectedIndex
                        val colors = when {
                            selected == null -> ButtonDefaults.outlinedButtonColors()
                            index == exercise.correctIndex -> ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            index == selected -> ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                            else -> ButtonDefaults.outlinedButtonColors()
                        }
                        OutlinedButton(
                            onClick = { onSelect(index) },
                            enabled = selected == null || index == exercise.correctIndex || index == selected,
                            colors = colors,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            Text(option, style = MaterialTheme.typography.titleMedium)
                        }
                    }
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
                            color = if (selected == exercise.correctIndex) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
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
                            Text(stringResource(R.string.learn_dictation_next))
                        }
                    }
                }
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
fun KnownWordsChip(stats: ArticleWordStats?, showMarkedLegend: Boolean) {
    val hasStats = stats != null && !stats.isEmpty
    if (!hasStats && !showMarkedLegend) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (stats != null && hasStats) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = articleWordStatsText(stats),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        if (showMarkedLegend) {
            Text(
                text = stringResource(R.string.learn_marked_legend),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
