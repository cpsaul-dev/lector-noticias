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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.learning.data.DueReviewItem
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.KaraokeCloze
import dev.cpsaul.noticias.learning.engine.KaraokeMode
import dev.cpsaul.noticias.learning.engine.ReadAlong
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.BimodalMode
import dev.cpsaul.noticias.learning.model.CefrLevel
import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import dev.cpsaul.noticias.learning.model.FsrsRating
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
    markedWords: Set<String> = emptySet(),
    isActiveAudioSentence: Boolean = false,
    spokenSentence: String? = null,
    spokenWordStart: Int = -1,
    spokenWordEnd: Int = -1,
    onTapWord: (word: String, spanStart: Int, spanEnd: Int, sentence: String) -> Unit,
    onLongPressSentence: (sentence: String, surrounding: String) -> Unit,
    modifier: Modifier = Modifier,
    /** Karaoke «Huecos»: oculta una palabra por frase, salvo en las frases de [clozeRevealed]. */
    clozeActive: Boolean = false,
    clozeRevealed: Set<String> = emptySet(),
    /** Karaoke «Bucle»: si no es null, tocar pone en bucle la frase en vez de buscar la palabra. */
    onTapSentence: ((sentence: String) -> Unit)? = null
) {
    val (displayText, textStyle) = remember(text) { ReadAlong.displayForm(text) }
    val locale = remember(targetLang) { UnicodeTextTokenizer.localeForLanguage(targetLang) }
    val hiddenRanges = remember(displayText, clozeActive, clozeRevealed, markedWords, locale) {
        if (clozeActive) KaraokeCloze.hiddenSpans(displayText, markedWords, locale, clozeRevealed) else emptyList()
    }
    // Lectura sincronizada: frase que suena con fondo suave y palabra actual subrayada.
    val highlight = remember(displayText, spokenSentence, spokenWordStart, spokenWordEnd) {
        spokenSentence?.let { ReadAlong.locate(displayText, it, spokenWordStart, spokenWordEnd) }
    }
    val annotatedText = rememberReadAlongText(
        displayText, spokenSentence, spokenWordStart, spokenWordEnd,
        markedWords = markedWords, locale = locale, hidden = hiddenRanges
    )
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(isActiveAudioSentence) {
        if (isActiveAudioSentence) bringIntoViewRequester.bringIntoView()
    }
    var layoutResult by remember(displayText) { mutableStateOf<TextLayoutResult?>(null) }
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
                .pointerInput(displayText, targetLang, onTapSentence) {
                    detectTapGestures(
                        onTap = { pos ->
                            val layout = layoutResult ?: return@detectTapGestures
                            val offset = layout.getOffsetForPosition(pos).coerceIn(0, (displayText.length - 1).coerceAtLeast(0))
                            if (onTapSentence != null) {
                                val sentence = UnicodeTextTokenizer.sentenceAtOffset(displayText, offset, locale)?.text ?: displayText
                                onTapSentence(sentence)
                                return@detectTapGestures
                            }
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
    onDismiss: () -> Unit,
    /** «Ya la conozco»: no entra en el repaso y cuenta como conocida. */
    onMarkKnown: ((String) -> Unit)? = null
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
                }
            }

            // Guardar con un toque y con texto visible, en cuanto la palabra existe (no hace falta esperar a la IA)
            if (vocabId != null) {
                val saveLabel = stringResource(
                    if (isSaved) R.string.learning_saved_for_review else R.string.learning_save_for_review
                )
                if (isSaved) {
                    OutlinedButton(
                        onClick = { onToggleSave(vocabId, false) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(saveLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Button(
                        onClick = { onToggleSave(vocabId, true) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(saveLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (onMarkKnown != null) {
                    TextButton(
                        onClick = { onMarkKnown(vocabId) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.learning_word_known), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    // Solo el spinner, sin texto: así se muestra la IA en toda la app
                    LoadingIndicator(modifier = Modifier.size(22.dp))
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
                        Text(if (showMore) "−" else "+", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (onExplainSentence != null) {
                        TextButton(onClick = onExplainSentence) {
                            Text(stringResource(R.string.learning_explain_sentence), maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/**
 * Hoja «Aprender idiomas» del lector (1.6.0, comité UX + profesores): antes eran 11 chips en tres
 * filas sueltas. Ahora, de arriba abajo: Escuchar (la acción principal), el texto (Original,
 * Adaptado o Traducido) y el modo de escucha con las tres opciones de uso diario. Bucle, Sin voz y
 * la traducción al escuchar van en «Más opciones», plegado. Lo que no tiene sentido junto, desactivado.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LearningOptionsBottomSheet(
    learningState: ArticleLearningState,
    cefrLevel: CefrLevel,
    bimodalMode: BimodalMode,
    playbackState: PlaybackUiState,
    wordStats: dev.cpsaul.noticias.learning.engine.ArticleWordStats?,
    onSelectVersion: (ArticleVersionType, CefrLevel?) -> Unit,
    onSelectBimodal: (BimodalMode) -> Unit,
    onPlayAudio: () -> Unit,
    onPauseAudio: () -> Unit,
    onDismiss: () -> Unit,
    onSelectKaraoke: (KaraokeMode) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedTranslation = when (bimodalMode) {
        BimodalMode.OFF, BimodalMode.M2_CAPTIONED -> BimodalMode.OFF
        BimodalMode.M1_SUBTITLED, BimodalMode.M4_BOTH -> BimodalMode.M1_SUBTITLED
        BimodalMode.M3_REVERSED, BimodalMode.M5_ALTERNATING -> BimodalMode.M5_ALTERNATING
    }
    val karaoke = playbackState.karaokeMode
    var showMore by remember {
        mutableStateOf(karaoke in ADVANCED_KARAOKE || selectedTranslation != BimodalMode.OFF)
    }
    val isTranslatedText = learningState.activeVersion == ArticleVersionType.TRANSLATED
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.learning_section_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            if (wordStats != null && !wordStats.isEmpty) {
                Text(
                    text = articleWordStatsText(wordStats),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Button(
                onClick = { if (playbackState.isPlaying) onPauseAudio() else onPlayAudio() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 8.dp)
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (playbackState.isPlaying) R.string.learning_pause_audio else R.string.learning_listen_article
                    ), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }

            SheetGroupTitle(stringResource(R.string.learning_text_title))
            val versions = listOf(
                ArticleVersionType.ORIGINAL to R.string.learning_version_original,
                ArticleVersionType.ADAPTED to R.string.learning_version_adapted_short,
                ArticleVersionType.TRANSLATED to R.string.learning_version_translated
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                versions.forEachIndexed { index, (version, label) ->
                    SegmentedButton(
                        selected = learningState.activeVersion == version,
                        onClick = {
                            onSelectVersion(version, if (version == ArticleVersionType.ADAPTED) cefrLevel else null)
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, versions.size),
                        icon = {}
                    ) {
                        Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (learningState.activeVersion == ArticleVersionType.ADAPTED) {
                SheetHint(stringResource(R.string.learning_adapted_level, cefrLevel.label))
            }
            if (learningState.isVariantLoading) {
                val loadingLabel = stringResource(R.string.learning_variant_loading)
                LoadingIndicator(
                    modifier = Modifier
                        .size(22.dp)
                        .semantics {
                            contentDescription = loadingLabel
                            liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
                        }
                )
            }

            SheetGroupTitle(stringResource(R.string.karaoke_title), topPadding = 16.dp)
            Column(Modifier.selectableGroup()) {
                (BASIC_KARAOKE + if (showMore) ADVANCED_KARAOKE else emptyList()).forEach { mode ->
                    // «Huecos» necesita el texto en el idioma que aprendes.
                    val enabled = !(mode == KaraokeMode.CLOZE && isTranslatedText)
                    ListeningModeRow(
                        label = stringResource(karaokeLabel(mode)),
                        hint = stringResource(karaokeHint(mode)),
                        selected = karaoke == mode,
                        enabled = enabled,
                        onClick = { onSelectKaraoke(mode) }
                    )
                }
            }
            if (karaoke in ADVANCED_KARAOKE && !showMore) {
                SheetHint(stringResource(karaokeHint(karaoke)))
            }

            TextButton(
                onClick = { showMore = !showMore },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 0.dp)
            ) {
                Text(
                    stringResource(if (showMore) R.string.learning_fewer_options else R.string.learning_more_options),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showMore) {
                SheetGroupTitle(stringResource(R.string.learning_bimodal_mode))
                val translations = listOf(
                    BimodalMode.OFF to R.string.learning_translation_off,
                    BimodalMode.M1_SUBTITLED to R.string.learning_translation_written,
                    BimodalMode.M5_ALTERNATING to R.string.learning_translation_spoken
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    translations.forEachIndexed { index, (mode, label) ->
                        // Con el texto ya traducido no hace falta; con «Sin voz» no se oye la traducción hablada.
                        val enabled = !isTranslatedText &&
                            !(mode == BimodalMode.M5_ALTERNATING && karaoke == KaraokeMode.SILENT_NARRATOR)
                        SegmentedButton(
                            selected = selectedTranslation == mode,
                            onClick = { onSelectBimodal(mode) },
                            enabled = enabled || mode == BimodalMode.OFF,
                            shape = SegmentedButtonDefaults.itemShape(index, translations.size),
                            icon = {}
                        ) {
                            Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (isTranslatedText) {
                    SheetHint(stringResource(R.string.learning_translation_not_needed))
                }
            }
        }
    }
}

/** Uso diario a la vista; Bucle y Sin voz (práctica de pronunciación puntual) en «Más opciones». */
private val BASIC_KARAOKE = listOf(KaraokeMode.OFF, KaraokeMode.LISTEN_REPEAT, KaraokeMode.CLOZE)
private val ADVANCED_KARAOKE = listOf(KaraokeMode.LOOP, KaraokeMode.SILENT_NARRATOR)

@Composable
private fun SheetGroupTitle(text: String, topPadding: androidx.compose.ui.unit.Dp = 12.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = topPadding).semantics { heading() }
    )
}

@Composable
private fun SheetHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Una opción de escucha: fila de 48 dp con radio; la pista, solo bajo la elegida. */
@Composable
private fun ListeningModeRow(label: String, hint: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 36.dp, bottom = 8.dp)
            )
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
    onCycleSpeed: () -> Unit = {},
    /** Estado del karaoke y, en «Huecos», las opciones; se pinta encima del reproductor. */
    karaokeContent: (@Composable () -> Unit)? = null
) {
    var hideSubtitle by remember(playback.currentSentenceId) { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val missingVoice = playback.missingVoiceLang
        if (missingVoice != null) {
            MissingVoiceNotice(missingVoice)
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
                    IconButton(onClick = { hideSubtitle = true }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        karaokeContent?.invoke()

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
                // Posición y acento de la voz («3/12 · AT»): así se sabe si suena austriaca o alemana
                val accent = dev.cpsaul.noticias.learning.audio.SpeechVoices.accentCode(playback.speakingLang, playback.voiceCountry)
                val accentA11y = accent?.let {
                    stringResource(
                        R.string.audio_voice_accent,
                        dev.cpsaul.noticias.learning.audio.SpeechVoices.accentDescription(playback.speakingLang, it)
                    )
                }
                Text(
                    text = "${playback.currentIndex + 1}/${playback.totalItems.coerceAtLeast(1)}" +
                        (accent?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).semantics { if (accentA11y != null) stateDescription = accentA11y }
                )
                val speedLabel = formatSpeechRate(playback.speechRate)
                val speedDescription = stringResource(R.string.audio_speed, speedLabel)
                TextButton(
                    onClick = onCycleSpeed,
                    modifier = Modifier.semantics { contentDescription = speedDescription }
                ) {
                    Text(speedLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 *
 * [paragraphIndex] es la posición del párrafo en el cuerpo: la frase activa se reconoce por su id
 * (`s_<párrafo>_<frase>`), no solo por el texto, así una frase repetida no se ilumina dos veces.
 * [onActiveSentenceTop] avisa de a qué altura (px dentro del párrafo) empieza la frase que suena,
 * para que la pantalla la siga con el scroll.
 */
@Composable
fun ReadAlongParagraph(
    text: String,
    playback: PlaybackUiState,
    modifier: Modifier = Modifier,
    paragraphIndex: Int = -1,
    onActiveSentenceTop: (sentenceId: String, topPx: Int) -> Unit = { _, _ -> }
) {
    val (displayText, style) = remember(text) { ReadAlong.displayForm(text) }
    val activeParagraph = ReadAlong.paragraphIndexOf(playback.currentSentenceId)
    val loaded = playback.totalItems > 0 && playback.activeL2Text.isNotBlank()
    val isActive = loaded && if (activeParagraph != null && paragraphIndex >= 0) {
        activeParagraph == paragraphIndex
    } else {
        displayText.contains(playback.activeL2Text.trim())
    }
    // En pausa se mantiene la frase marcada para saber por dónde iba; la palabra solo mientras suena.
    val spoken = playback.activeL2Text.takeIf { isActive }
    val wordStart = if (playback.isPlaying && playback.isSpeakingL2) playback.spokenWordStart else -1
    val wordEnd = if (playback.isPlaying && playback.isSpeakingL2) playback.spokenWordEnd else -1
    val annotated = rememberReadAlongText(displayText, spoken, wordStart, wordEnd)
    var layout by remember(displayText) { mutableStateOf<TextLayoutResult?>(null) }
    val sentenceStart = remember(displayText, spoken) {
        spoken?.let { ReadAlong.locate(displayText, it, -1, -1)?.sentence?.first }
    }
    val sentenceId = playback.currentSentenceId
    LaunchedEffect(sentenceId, sentenceStart, layout) {
        val l = layout ?: return@LaunchedEffect
        if (sentenceId == null || sentenceStart == null) return@LaunchedEffect
        val top = l.getLineTop(l.getLineForOffset(sentenceStart.coerceIn(0, displayText.length))).toInt()
        onActiveSentenceTop(sentenceId, top)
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
        // Lo que ya no suena queda algo más apagado, para que la frase activa destaque.
        color = if (loaded && !isActive) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        onTextLayout = { layout = it },
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    )
}

/** Texto con la frase que suena resaltada y la palabra actual en el azul de la app. */
@Composable
internal fun rememberReadAlongText(
    displayText: String,
    spokenSentence: String?,
    spokenWordStart: Int,
    spokenWordEnd: Int,
    markedWords: Set<String> = emptySet(),
    locale: java.util.Locale = java.util.Locale.ROOT,
    /** Palabras ocultas del karaoke «Huecos»: se ven como una caja vacía del mismo ancho. */
    hidden: List<IntRange> = emptyList()
): androidx.compose.ui.text.AnnotatedString {
    val highlight = remember(displayText, spokenSentence, spokenWordStart, spokenWordEnd) {
        spokenSentence?.let { ReadAlong.locate(displayText, it, spokenWordStart, spokenWordEnd) }
    }
    // Colores opacos y de pareja M3 (fondo + texto), para que se vean bien en claro y en oscuro.
    val sentenceBackground = MaterialTheme.colorScheme.primaryContainer
    val sentenceText = MaterialTheme.colorScheme.onPrimaryContainer
    val wordBackground = MaterialTheme.colorScheme.primary
    val wordText = MaterialTheme.colorScheme.onPrimary
    // Palabras que aún no dominas: subrayado discreto en el azul de la app
    val markColor = MaterialTheme.colorScheme.primary
    val hiddenBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(
        displayText, highlight, sentenceBackground, sentenceText, wordBackground, wordText, markedWords, locale, markColor,
        hidden, hiddenBackground
    ) {
        buildAnnotatedString {
            append(displayText)
            dev.cpsaul.noticias.learning.engine.UnknownWordMarker.spansToMark(displayText, markedWords, locale).forEach { range ->
                addStyle(
                    SpanStyle(color = markColor, textDecoration = TextDecoration.Underline),
                    range.first,
                    range.last + 1
                )
            }
            if (highlight != null) {
                addStyle(
                    SpanStyle(background = sentenceBackground, color = sentenceText),
                    highlight.sentence.first,
                    highlight.sentence.last + 1
                )
                highlight.word?.let { w ->
                    addStyle(
                        SpanStyle(
                            background = wordBackground,
                            color = wordText,
                            fontWeight = FontWeight.SemiBold
                        ),
                        w.first,
                        w.last + 1
                    )
                }
            }
            // Al final, para que ni el resaltado de la voz deje ver la palabra oculta.
            hidden.forEach { r ->
                if (r.first >= 0 && r.last < displayText.length) {
                    addStyle(
                        SpanStyle(
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            background = hiddenBackground,
                            textDecoration = TextDecoration.None
                        ),
                        r.first,
                        r.last + 1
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
        shape = dev.cpsaul.noticias.ui.theme.Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(dev.cpsaul.noticias.ui.theme.Fiordo.inset),
            verticalArrangement = Arrangement.spacedBy(dev.cpsaul.noticias.ui.theme.Fiordo.gap)
        ) {
            // Título arriba y acción debajo a todo el ancho: ni el título ni el botón se parten
            // en dos líneas en móviles estrechos o con letra grande (Saúl, 8 de diciembre).
            Text(
                text = stringResource(R.string.learning_comprehension_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (questions.isEmpty()) {
                androidx.compose.material3.FilledTonalButton(
                    onClick = onGenerate,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = dev.cpsaul.noticias.ui.theme.Fiordo.minTouch)
                        .testTag("comprehension_generate")
                ) {
                    if (isLoading) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.width(dev.cpsaul.noticias.ui.theme.Fiordo.gapSmall))
                    }
                    Text(
                        text = stringResource(
                            if (isLoading) R.string.learning_comprehension_loading else R.string.learning_comprehension_generate
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
    onSubmitReview: (String, FsrsRating) -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var query by remember { mutableStateOf("") }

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
                            // Repasar se empieza en Aprender; aquí solo el progreso
                            Text(
                                text = stringResource(R.string.learn_reading_minutes, progress.totalActiveReadingMinutes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.learning_vocab_search_hint)) },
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
                                // La forma del texto solo si es distinta del lema («ankommen (kommt an)»)
                                Text(
                                    text = if (item.surfaceForm.isBlank() || item.surfaceForm.equals(item.lemma, ignoreCase = true)) {
                                        item.lemma
                                    } else {
                                        "${item.lemma} (${item.surfaceForm})"
                                    },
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
                                    text = stateLabel,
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
                                    contentDescription = stringResource(R.string.learning_word_known),
                                    tint = if (item.declaredKnown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteWord(item.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.learning_word_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Selector de karaoke en las opciones de aprender: cinco modos y una línea que explica el elegido. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeModePicker(selected: KaraokeMode, onSelect: (KaraokeMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.karaoke_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KaraokeMode.entries.forEach { mode ->
                FilterChip(
                    selected = selected == mode,
                    onClick = { onSelect(mode) },
                    label = { Text(stringResource(karaokeLabel(mode)), maxLines = 1) }
                )
            }
        }
        Text(
            text = stringResource(karaokeHint(selected)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun karaokeLabel(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.OFF -> R.string.karaoke_off
    KaraokeMode.LOOP -> R.string.karaoke_loop
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat
    KaraokeMode.SILENT_NARRATOR -> R.string.karaoke_silent
    KaraokeMode.CLOZE -> R.string.karaoke_cloze
}

internal fun karaokeHint(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.OFF -> R.string.karaoke_off_hint
    KaraokeMode.LOOP -> R.string.karaoke_loop_hint
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat_hint
    KaraokeMode.SILENT_NARRATOR -> R.string.karaoke_silent_hint
    KaraokeMode.CLOZE -> R.string.karaoke_cloze_hint
}

/**
 * Lo que el karaoke enseña encima del reproductor: tu turno en «Escucha y repite», el bucle, la voz
 * silenciada o, en «Huecos», la pregunta y tres opciones. Una opción equivocada solo se apaga:
 * sin rojo ni contadores.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeStatusCard(
    playback: PlaybackUiState,
    clozeOptions: List<String>,
    clozeWrong: Set<String>,
    onPickCloze: (String) -> Unit
) {
    val status = when {
        playback.karaokeMode == KaraokeMode.LISTEN_REPEAT && playback.isRepeatGap -> R.string.karaoke_your_turn
        playback.karaokeMode == KaraokeMode.LOOP -> R.string.karaoke_loop_status
        playback.karaokeMode == KaraokeMode.SILENT_NARRATOR && playback.isPlaying -> R.string.karaoke_silent_status
        playback.karaokeMode == KaraokeMode.CLOZE && clozeOptions.isNotEmpty() -> R.string.karaoke_cloze_question
        else -> null
    } ?: return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(status),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
            )
            if (playback.karaokeMode == KaraokeMode.CLOZE && clozeOptions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    clozeOptions.forEach { option ->
                        val wrong = option in clozeWrong
                        androidx.compose.material3.AssistChip(
                            onClick = { if (!wrong) onPickCloze(option) },
                            enabled = !wrong,
                            label = { Text(option, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }
    }
}
