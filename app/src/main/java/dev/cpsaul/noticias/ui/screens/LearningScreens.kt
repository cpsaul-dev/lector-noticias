package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.learning.data.DueReviewItem
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.ReadAlong
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.engine.VariantValidator
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.BimodalMode
import dev.cpsaul.noticias.learning.model.CefrLevel
import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.model.LexicalCoverageEstimate
import dev.cpsaul.noticias.learning.model.LexicalLookupResult
import dev.cpsaul.noticias.learning.model.SentenceAnalysisResult
import dev.cpsaul.noticias.learning.model.VocabState
import dev.cpsaul.noticias.ui.components.SubScreenTopAppBar
import dev.cpsaul.noticias.ui.viewmodel.ArticleLearningState

/**
 * Bloque de párrafo interactivo para el lector cuando el modo aprender idiomas está activado (§5).
 * Usa `TextLayoutResult.getOffsetForPosition` sobre un único `Text` por párrafo (sin `SelectionContainer`
 * ni un composable por palabra) y expone acciones personalizadas de TalkBack.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun InteractiveLearningParagraph(
    text: String,
    targetLang: String,
    isActiveAudioSentence: Boolean = false,
    spokenSentence: String? = null,
    spokenWordStart: Int = -1,
    spokenWordEnd: Int = -1,
    onTapWord: (word: String, spanStart: Int, spanEnd: Int, sentence: String) -> Unit,
    onLongPressSentence: (sentence: String, surrounding: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (displayText, textStyle) = remember(text) { ReadAlong.displayForm(text) }
    // Lectura sincronizada: frase que suena con fondo suave y palabra actual subrayada.
    val highlight = remember(displayText, spokenSentence, spokenWordStart, spokenWordEnd) {
        spokenSentence?.let { ReadAlong.locate(displayText, it, spokenWordStart, spokenWordEnd) }
    }
    val annotatedText = rememberReadAlongText(displayText, spokenSentence, spokenWordStart, spokenWordEnd)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(isActiveAudioSentence) {
        if (isActiveAudioSentence) bringIntoViewRequester.bringIntoView()
    }
    var layoutResult by remember(displayText) { mutableStateOf<TextLayoutResult?>(null) }
    val locale = remember(targetLang) { UnicodeTextTokenizer.localeForLanguage(targetLang) }
    val a11yActionLabel = stringResource(R.string.learning_lookup_a11y)
    val resolvedStyle = when (textStyle) {
        ReadAlong.ParagraphStyle.H1 -> MaterialTheme.typography.headlineSmall.copy(
            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily,
            fontWeight = FontWeight.Bold
        )
        ReadAlong.ParagraphStyle.H2 -> MaterialTheme.typography.titleLarge.copy(
            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily,
            fontWeight = FontWeight.SemiBold
        )
        ReadAlong.ParagraphStyle.H3 -> MaterialTheme.typography.titleMedium.copy(
            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily,
            fontWeight = FontWeight.SemiBold
        )
        ReadAlong.ParagraphStyle.QUOTE -> MaterialTheme.typography.bodyLarge.copy(
            fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
        )
        else -> MaterialTheme.typography.bodyLarge
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActiveAudioSentence && highlight == null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
    ) {
        Text(
            text = annotatedText,
            style = resolvedStyle,
            color = MaterialTheme.colorScheme.onSurface,
            onTextLayout = { layoutResult = it },
            modifier = Modifier
                .padding(vertical = 2.dp)
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(a11yActionLabel) {
                            val firstSentence = UnicodeTextTokenizer.splitSentences(displayText, locale).firstOrNull()?.text ?: displayText
                            onLongPressSentence(firstSentence, displayText)
                            true
                        }
                    )
                }
                .pointerInput(displayText, targetLang) {
                    detectTapGestures(
                        onTap = { pos ->
                            val layout = layoutResult ?: return@detectTapGestures
                            val offset = layout.getOffsetForPosition(pos).coerceIn(0, (displayText.length - 1).coerceAtLeast(0))
                            val wordSpan = UnicodeTextTokenizer.wordAtOffset(displayText, offset, locale) ?: return@detectTapGestures
                            val sentenceSpan = UnicodeTextTokenizer.sentenceAtOffset(displayText, offset, locale)
                            onTapWord(
                                wordSpan.text,
                                wordSpan.start,
                                wordSpan.end,
                                sentenceSpan?.text ?: displayText
                            )
                        },
                        onLongPress = { pos ->
                            val layout = layoutResult ?: return@detectTapGestures
                            val offset = layout.getOffsetForPosition(pos).coerceIn(0, (displayText.length - 1).coerceAtLeast(0))
                            val sentenceSpan = UnicodeTextTokenizer.sentenceAtOffset(displayText, offset, locale)
                            onLongPressSentence(sentenceSpan?.text ?: displayText, displayText)
                        }
                    )
                }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WordLookupBottomSheet(
    wordLabel: String,
    isLoading: Boolean,
    result: LexicalLookupResult?,
    isSaved: Boolean,
    vocabId: String?,
    errorMessage: String?,
    onSpeakWord: (String) -> Unit,
    onToggleSave: (String, Boolean) -> Unit,
    onExplainSentence: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showMore by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result?.selectedText ?: wordLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (result != null && result.lemma.isNotBlank() && result.lemma != result.selectedText) {
                        Text(
                            text = "${result.lemma} · ${result.partOfSpeech}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (result != null && result.partOfSpeech.isNotBlank()) {
                        Text(
                            text = result.partOfSpeech,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { onSpeakWord(result?.selectedText ?: wordLabel) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learning_listen_word))
                    }
                    if (vocabId != null) {
                        IconButton(onClick = { onToggleSave(vocabId, !isSaved) }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = stringResource(
                                    if (isSaved) R.string.learning_saved_word else R.string.learning_save_word
                                ),
                                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(
                        text = stringResource(R.string.ai_generating),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (result != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = result.contextualTranslation,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (result.grammarFeatures.isNotEmpty()) {
                            Text(
                                text = result.grammarFeatures.entries.joinToString(" · ") { "${it.key}: ${it.value}" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (showMore) {
                    if (result.exampleSentence.isNotBlank()) {
                        Text(
                            text = result.exampleSentence,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (result.alternatives.isNotEmpty()) {
                        Text(
                            text = result.alternatives.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!result.ambiguityNote.isNullOrBlank()) {
                        Text(
                            text = result.ambiguityNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { showMore = !showMore }) {
                        Text(if (showMore) "−" else "+")
                    }
                    if (onExplainSentence != null) {
                        TextButton(onClick = onExplainSentence) {
                            Text(stringResource(R.string.learning_explain_sentence))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SentenceAnalysisBottomSheet(
    isLoading: Boolean,
    result: SentenceAnalysisResult?,
    errorMessage: String?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.learning_explain_sentence),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.ai_generating), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (result != null) {
                Text(
                    text = result.originalSentence,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(result.translation, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (result.grammarExplanation.isNotBlank()) {
                            Text(result.grammarExplanation, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (!result.idiomNote.isNullOrBlank()) {
                            Text(result.idiomNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LearningOptionsBottomSheet(
    learningState: ArticleLearningState,
    cefrLevel: CefrLevel,
    bimodalMode: BimodalMode,
    playbackState: PlaybackUiState,
    coverageEstimate: LexicalCoverageEstimate?,
    onSelectVersion: (ArticleVersionType, CefrLevel?) -> Unit,
    onSelectBimodal: (BimodalMode) -> Unit,
    onPlayAudio: () -> Unit,
    onPauseAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.learning_section_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (coverageEstimate != null && coverageEstimate.totalRunningWords > 0) {
                Text(
                    text = stringResource(
                        R.string.learning_coverage_estimate,
                        coverageEstimate.coveragePercentLow,
                        coverageEstimate.coveragePercentHigh
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = learningState.activeVersion == ArticleVersionType.ORIGINAL,
                    onClick = { onSelectVersion(ArticleVersionType.ORIGINAL, null) },
                    label = { Text(stringResource(R.string.learning_version_original)) }
                )
                FilterChip(
                    selected = learningState.activeVersion == ArticleVersionType.TRANSLATED,
                    onClick = { onSelectVersion(ArticleVersionType.TRANSLATED, null) },
                    label = { Text(stringResource(R.string.learning_version_translated)) }
                )
                FilterChip(
                    selected = learningState.activeVersion == ArticleVersionType.ADAPTED,
                    onClick = { onSelectVersion(ArticleVersionType.ADAPTED, cefrLevel) },
                    label = { Text(stringResource(R.string.learning_version_adapted, cefrLevel.label)) }
                )
            }

            if (learningState.isVariantLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LoadingIndicator(modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.ai_generating), style = MaterialTheme.typography.bodyMedium)
                }
            }

            Text(
                text = stringResource(R.string.learning_bimodal_mode),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val labels = mapOf(
                    BimodalMode.OFF to "Off",
                    BimodalMode.M1_SUBTITLED to "M1 · Sub",
                    BimodalMode.M2_CAPTIONED to "M2 · L2",
                    BimodalMode.M3_REVERSED to "M3 · Inv",
                    BimodalMode.M4_BOTH to "M4 · L2+L1",
                    BimodalMode.M5_ALTERNATING to "M5 · Alt"
                )
                BimodalMode.entries.forEach { mode ->
                    FilterChip(
                        selected = bimodalMode == mode,
                        onClick = { onSelectBimodal(mode) },
                        label = { Text(labels[mode] ?: mode.name) }
                    )
                }
            }

            Button(
                onClick = {
                    if (playbackState.isPlaying) onPauseAudio() else onPlayAudio()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (playbackState.isPlaying) R.string.learning_pause_audio else R.string.learning_listen_article
                    )
                )
            }
        }
    }
}

/**
 * Tira compacta de subtítulo L1 + minireproductor encima de la pastilla inferior durante reproducción bimodal (§13b).
 * Oculta para TalkBack (`clearAndSetSemantics`) para evitar doble locución.
 */
@Composable
fun BimodalMiniPlayerStrip(
    playback: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onCycleSpeed: () -> Unit = {}
) {
    var hideSubtitle by remember(playback.currentSentenceId) { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val missingVoice = playback.missingVoiceLang
        if (missingVoice != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.audio_missing_voice,
                            dev.cpsaul.noticias.learning.audio.SpeechVoices.displayLanguage(missingVoice)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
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
                        Text(stringResource(R.string.audio_install_voice))
                    }
                }
            }
        }

        val subtitle = playback.activeL1Subtitle
        if (!subtitle.isNullOrBlank() && !hideSubtitle) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {}
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { hideSubtitle = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrev) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.audio_prev))
                }
                IconButton(onClick = onTogglePlayPause) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.audio_pause else R.string.audio_play
                        )
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.audio_next))
                }
                Text(
                    text = "${playback.currentIndex + 1}/${playback.totalItems.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                val speedLabel = formatSpeechRate(playback.speechRate)
                val speedDescription = stringResource(R.string.audio_speed, speedLabel)
                TextButton(
                    onClick = onCycleSpeed,
                    modifier = Modifier.semantics { contentDescription = speedDescription }
                ) {
                    Text(speedLabel, style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.audio_stop))
                }
            }
        }
    }
}

/** «1×», «1,25×»… para el botón de velocidad. */
internal fun formatSpeechRate(rate: Float): String {
    val rounded = kotlin.math.round(rate * 100f) / 100f
    val text = if (rounded % 1f == 0f) rounded.toInt().toString() else rounded.toString().trimEnd('0')
    return text + "×"
}

/**
 * Párrafo de solo lectura que resalta la frase y la palabra que suenan.
 * Se usa fuera del modo aprender mientras se escucha el artículo o su traducción.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ReadAlongParagraph(
    text: String,
    playback: PlaybackUiState,
    modifier: Modifier = Modifier
) {
    val (displayText, style) = remember(text) { ReadAlong.displayForm(text) }
    val spoken = playback.activeL2Text.takeIf { playback.isPlaying }
    val annotated = rememberReadAlongText(displayText, spoken, playback.spokenWordStart, playback.spokenWordEnd)
    val isActive = spoken != null && spoken.isNotBlank() && displayText.contains(spoken.trim())
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(isActive) {
        if (isActive) bringIntoViewRequester.bringIntoView()
    }
    Text(
        text = annotated,
        style = when (style) {
            ReadAlong.ParagraphStyle.H1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            ReadAlong.ParagraphStyle.H2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            ReadAlong.ParagraphStyle.H3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            ReadAlong.ParagraphStyle.QUOTE -> MaterialTheme.typography.bodyLarge.copy(
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
            )
            ReadAlong.ParagraphStyle.BODY -> MaterialTheme.typography.bodyLarge
        },
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .bringIntoViewRequester(bringIntoViewRequester)
    )
}

/** Texto con la frase que suena resaltada y la palabra actual subrayada. */
@Composable
internal fun rememberReadAlongText(
    displayText: String,
    spokenSentence: String?,
    spokenWordStart: Int,
    spokenWordEnd: Int
): androidx.compose.ui.text.AnnotatedString {
    val highlight = remember(displayText, spokenSentence, spokenWordStart, spokenWordEnd) {
        spokenSentence?.let { ReadAlong.locate(displayText, it, spokenWordStart, spokenWordEnd) }
    }
    val sentenceHighlightColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val wordHighlightColor = MaterialTheme.colorScheme.tertiaryContainer
    return remember(displayText, highlight, sentenceHighlightColor, wordHighlightColor) {
        buildAnnotatedString {
            append(displayText)
            if (highlight != null) {
                addStyle(
                    SpanStyle(background = sentenceHighlightColor),
                    highlight.sentence.first,
                    highlight.sentence.last + 1
                )
                highlight.word?.let { w ->
                    addStyle(
                        SpanStyle(
                            background = wordHighlightColor,
                            textDecoration = TextDecoration.Underline,
                            fontWeight = FontWeight.SemiBold
                        ),
                        w.first,
                        w.last + 1
                    )
                }
            }
        }
    }
}

@Composable
fun ComprehensionSectionCard(
    questions: List<ComprehensionQuestion>,
    isLoading: Boolean,
    onGenerate: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.learning_comprehension_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (questions.isEmpty() && !isLoading) {
                    TextButton(onClick = onGenerate) {
                        Text(stringResource(R.string.learning_comprehension_generate))
                    }
                }
            }
            questions.forEach { q ->
                var selectedIdx by remember(q.question) { mutableIntStateOf(-1) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(q.question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    q.options.forEachIndexed { idx, opt ->
                        val chosen = selectedIdx == idx
                        OutlinedButton(
                            onClick = { selectedIdx = idx },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = opt,
                                color = when {
                                    selectedIdx < 0 -> MaterialTheme.colorScheme.onSurface
                                    idx == q.correctIndex -> MaterialTheme.colorScheme.primary
                                    chosen -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    if (selectedIdx >= 0) {
                        Text(
                            text = "«${q.evidenceSpan}»",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyAndProgressScreen(
    vocabulary: List<VocabularyKnowledgeEntity>,
    progress: LearningProgressSummary?,
    dueItems: List<DueReviewItem>,
    onBack: () -> Unit,
    onSpeakWord: (String, String) -> Unit,
    onToggleKnown: (String, Boolean) -> Unit,
    onDeleteWord: (String) -> Unit,
    onSubmitReview: (String, FsrsRating) -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var query by remember { mutableStateOf("") }
    var inReviewSession by remember { mutableStateOf(false) }

    val filtered = remember(vocabulary, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) vocabulary
        else vocabulary.filter {
            it.lemma.lowercase().contains(q) ||
                it.surfaceForm.lowercase().contains(q) ||
                it.contextualMeaning.lowercase().contains(q)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.learning_vocab_and_progress),
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (progress != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.learning_stats_summary,
                                    progress.totalVocabulary,
                                    progress.consolidatedCount,
                                    progress.averageDerivedRetentionPercent
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Button(
                                onClick = { inReviewSession = !inReviewSession },
                                enabled = dueItems.isNotEmpty()
                            ) {
                                Text(
                                    if (dueItems.isEmpty()) stringResource(R.string.learning_review_empty)
                                    else stringResource(R.string.learning_review_start, dueItems.size)
                                )
                            }
                        }
                    }
                }
            }

            if (inReviewSession && dueItems.isNotEmpty()) {
                val current = dueItems.first()
                item {
                    var revealed by remember(current.vocab.id) { mutableStateOf(false) }
                    val cloze = remember(current.vocab.id) {
                        VariantValidator.generateDeterministicCloze(current.vocab.exampleSentence, current.vocab.surfaceForm)
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(current.vocab.surfaceForm, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            if (cloze.isNotBlank()) {
                                Text(cloze, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!revealed) {
                                Button(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.learning_review_reveal))
                                }
                            } else {
                                Text(
                                    text = current.vocab.contextualMeaning,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(onClick = { onSubmitReview(current.vocab.id, FsrsRating.AGAIN); revealed = false }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.learning_rating_again), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(onClick = { onSubmitReview(current.vocab.id, FsrsRating.HARD); revealed = false }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.learning_rating_hard), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Button(onClick = { onSubmitReview(current.vocab.id, FsrsRating.GOOD); revealed = false }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.learning_rating_good), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(onClick = { onSubmitReview(current.vocab.id, FsrsRating.EASY); revealed = false }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.learning_rating_easy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.feed_search_hint)) },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (filtered.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.learning_vocab_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${item.lemma} (${item.surfaceForm})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = item.contextualMeaning,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                val stateLabel = when (item.state) {
                                    VocabState.CONSOLIDATED.name -> stringResource(R.string.learning_state_consolidated)
                                    VocabState.LEARNING.name -> stringResource(R.string.learning_state_learning)
                                    else -> stringResource(R.string.learning_state_encountered)
                                }
                                Text(
                                    text = "$stateLabel · ${item.partOfSpeech}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onSpeakWord(item.surfaceForm, item.targetLang) }) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learning_listen_word))
                            }
                            IconButton(onClick = { onToggleKnown(item.id, !item.declaredKnown) }) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (item.declaredKnown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteWord(item.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = null)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.learning_export_json), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.learning_export_csv), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
