package dev.cpsaul.noticias.ui.screens

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.RecordVoiceOver
import dev.cpsaul.noticias.ui.theme.Fiordo
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.foundation.selection.toggleable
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
    /** Vocabulario nuevo (guardado y aún sin repasar): subrayado en otro color. */
    newWords: Set<String> = emptySet(),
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
        markedWords = markedWords, locale = locale, hidden = hiddenRanges, newWords = newWords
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
    onMarkKnown: ((String) -> Unit)? = null,
    /** La ficha salió de tu glosario personal (sin IA). */
    fromGlossary: Boolean = false,
    /** «Buscar en esta frase»: pregunta a la IA aunque la palabra esté en tu glosario. */
    onLookupWithAi: (() -> Unit)? = null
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

            // Buscar ya guarda la palabra (1.7.1): si está guardada, el botón la quita del repaso
            if (vocabId != null) {
                val saveLabel = stringResource(
                    if (isSaved) R.string.learning_remove_from_review else R.string.learning_save_for_review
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
                    // Sin rojo (regla de Aprender): el aviso de la IA va en el color secundario del texto
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        if (fromGlossary) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.learning_from_glossary),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (onLookupWithAi != null) {
                                    TextButton(onClick = onLookupWithAi) {
                                        Text(stringResource(R.string.learning_lookup_in_sentence), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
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
                Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
 * Hoja «Aprender idiomas» del lector (1.7.0): una sola decisión, cómo leer este artículo, en dos filas
 * y un botón. Texto (Original, Adaptado o Traducido) y Escucha (Normal, Repite o Huecos), cada una en
 * un segmentado de una fila; debajo, la pista del modo elegido y «Escuchar». Lo que se usa mientras
 * suena (bucle, sin voz y subtítulos) va en el reproductor; la traducción hablada, en Ajustes. Lo que no
 * tiene sentido junto no se muestra (con «Traducido» no hay Huecos). La elección se recuerda.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LearningOptionsBottomSheet(
    learningState: ArticleLearningState,
    cefrLevel: CefrLevel,
    playbackState: PlaybackUiState,
    wordStats: dev.cpsaul.noticias.learning.engine.ArticleWordStats?,
    onSelectVersion: (ArticleVersionType, CefrLevel?) -> Unit,
    onPlayAudio: () -> Unit,
    onPauseAudio: () -> Unit,
    onDismiss: () -> Unit,
    onSelectKaraoke: (KaraokeMode) -> Unit = {},
    /** El modo de escucha guardado (el último que elegiste). */
    selectedKaraoke: KaraokeMode = KaraokeMode.OFF,
    /** Subtítulos traducidos bajo la frase que suena (antes en el reproductor). */
    subtitlesOn: Boolean = false,
    onToggleSubtitles: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isTranslatedText = learningState.activeVersion == ArticleVersionType.TRANSLATED
    val modes = if (isTranslatedText) SHEET_KARAOKE - KaraokeMode.CLOZE else SHEET_KARAOKE
    val karaoke = selectedKaraoke.takeIf { it in modes } ?: KaraokeMode.OFF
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SheetGroupTitle(stringResource(R.string.learning_text_title), topPadding = 16.dp)
            val versions = listOf(
                ArticleVersionType.ORIGINAL to R.string.learning_version_original,
                ArticleVersionType.ADAPTED to R.string.learning_version_adapted_short,
                ArticleVersionType.TRANSLATED to R.string.learning_version_translated
            )
            FiordoSegmentedTrack(
                options = versions.map { (version, label) -> stringResource(label) to (learningState.activeVersion == version) },
                onSelect = { index ->
                    val version = versions[index].first
                    onSelectVersion(version, if (version == ArticleVersionType.ADAPTED) cefrLevel else null)
                }
            )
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

            // Cada modo en su fila, con lo que hace: no hay que recordar qué es «Repite» o «Huecos» (1.9.0)
            SheetGroupTitle(stringResource(R.string.learning_listen_how), topPadding = 16.dp)
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { mode ->
                    ListeningModeRow(
                        mode = mode,
                        selected = karaoke == mode,
                        onClick = { onSelectKaraoke(mode) }
                    )
                }
            }

            // Subtítulos: aquí y no en el reproductor (la velocidad está en la píldora, 1.14.1)
            if (!isTranslatedText) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(top = 8.dp)
                        .toggleable(value = subtitlesOn, role = Role.Switch, onValueChange = { onToggleSubtitles() })
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.audio_tool_subtitles),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.audio_subtitles_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.Switch(checked = subtitlesOn, onCheckedChange = null)
                }
            }

            // La acción principal, abajo y al alcance del pulgar
            Button(
                onClick = {
                    if (playbackState.isPlaying) {
                        onPauseAudio()
                    } else {
                        onPlayAudio()
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 12.dp)
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (playbackState.isPlaying) R.string.learning_pause_audio else R.string.audio_listen
                    ), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Los modos de la hoja: todos (1.14.0); el reproductor ya no lleva menú de opciones. */
private val SHEET_KARAOKE = listOf(
    KaraokeMode.OFF,
    KaraokeMode.LISTEN_REPEAT,
    KaraokeMode.CHUNKS,
    KaraokeMode.LOOP,
    KaraokeMode.SILENT_NARRATOR,
    KaraokeMode.CLOZE
)

/** Etiqueta corta del segmentado (cabe en un tercio de 360 dp con la letra grande). */
internal fun karaokeShortLabel(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat_short
    else -> karaokeLabel(mode)
}

@Composable
private fun SheetGroupTitle(text: String, topPadding: androidx.compose.ui.unit.Dp = 12.dp) {
    // Etiqueta pequeña en mayúsculas (Fiordo), para que no compita con el título de la hoja
    Text(
        text = text.uppercase(),
        style = dev.cpsaul.noticias.ui.theme.FiordoText.eyebrow,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.padding(top = topPadding).semantics { heading() }
    )
}

/**
 * Segmentado Fiordo: una pista gris con la opción elegida en azul fiordo, sin bordes dobles. Cada
 * opción es un botón de radio para TalkBack y el texto nunca pasa a dos líneas.
 */
@Composable
private fun FiordoSegmentedTrack(options: List<Pair<String, Boolean>>, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, (label, selected) ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = Fiordo.minTouch)
                    .clip(MaterialTheme.shapes.small)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(index) })
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Un modo de escucha: icono, nombre, qué hace en una línea y el radio a la derecha. */
@Composable
private fun ListeningModeRow(mode: KaraokeMode, selected: Boolean, onClick: () -> Unit) {
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val muted = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (selected) {
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                } else {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                }
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(imageVector = karaokeIcon(mode), contentDescription = null, tint = content)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(karaokeLabel(mode)),
                style = MaterialTheme.typography.titleSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(karaokeDescription(mode)),
                style = MaterialTheme.typography.bodySmall,
                color = muted
            )
        }
        androidx.compose.material3.RadioButton(selected = selected, onClick = null)
    }
}

private fun karaokeIcon(mode: KaraokeMode): androidx.compose.ui.graphics.vector.ImageVector = when (mode) {
    KaraokeMode.LISTEN_REPEAT -> Icons.Default.RecordVoiceOver
    KaraokeMode.LOOP -> Icons.Default.Repeat
    KaraokeMode.SILENT_NARRATOR -> Icons.AutoMirrored.Filled.VolumeOff
    KaraokeMode.CLOZE -> Icons.Default.SpaceBar
    KaraokeMode.CHUNKS -> Icons.Default.ViewWeek
    else -> Icons.Default.GraphicEq
}

/** Una línea corta de lo que hace cada modo de la hoja. */
internal fun karaokeDescription(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat_desc
    KaraokeMode.CLOZE -> R.string.karaoke_cloze_desc
    KaraokeMode.CHUNKS -> R.string.karaoke_chunks_desc
    KaraokeMode.LOOP -> R.string.karaoke_loop_desc
    KaraokeMode.SILENT_NARRATOR -> R.string.karaoke_silent_desc
    else -> R.string.karaoke_off_desc
}


@Composable
private fun SheetHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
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
    /** Estado del karaoke y, en «Huecos», las opciones; se pinta encima del reproductor. */
    karaokeContent: (@Composable () -> Unit)? = null,
    /** Hueco a la derecha de la píldora para el botón de IA, que va en la misma fila. */
    endSpace: androidx.compose.ui.unit.Dp = 0.dp,
    /** Velocidad elegida en el selector «1×». */
    onSetSpeed: (Float) -> Unit = {}
) {
    var hideSubtitle by remember(playback.currentSentenceId) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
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
        }
        // Píldora (1.14.0, Saúl: «una píldora sin el botón de más»), sin menú de opciones. En la 1.14.1
        // (Saúl): pausa/reanudar queda justo donde estaba el botón de auriculares que se desvanece, a la
        // izquierda del de IA, y donde se numeraban las frases va el selector de velocidad. La posición
        // sigue en el anillo de progreso y TalkBack la dice entera.
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = endSpace),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                val total = playback.totalItems.coerceAtLeast(1)
                val position = (playback.currentIndex + 1).coerceIn(1, total)
                // TalkBack: «Frase 3 de 12, Voz: alemán de Austria»; así se sabe qué acento suena
                val accent = dev.cpsaul.noticias.learning.audio.SpeechVoices.accentCode(playback.speakingLang, playback.voiceCountry)
                val accentText = accent?.let {
                    stringResource(
                        R.string.audio_voice_accent,
                        dev.cpsaul.noticias.learning.audio.SpeechVoices.accentDescription(playback.speakingLang, it)
                    )
                }
                val positionText = stringResource(R.string.audio_position, position, total) +
                    (accentText?.let { ", $it" } ?: "")
                Row(
                    modifier = Modifier.height(PLAYER_PILL_HEIGHT).padding(start = 4.dp, end = PLAYER_PILL_END_INSET),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.audio_stop),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onPrev) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.audio_prev))
                    }
                    IconButton(onClick = onNext) {
                        Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.audio_next))
                    }
                    PlayerSpeedSelector(speechRate = playback.speechRate, onSetSpeed = onSetSpeed)
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.semantics { stateDescription = positionText }) {
                        CircularProgressIndicator(
                            progress = { position.toFloat() / total },
                            modifier = Modifier.size(44.dp).clearAndSetSemantics {},
                            strokeWidth = 3.dp,
                            trackColor = MaterialTheme.colorScheme.outlineVariant
                        )
                        IconButton(onClick = onTogglePlayPause) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = stringResource(
                                    if (playback.isPlaying) R.string.audio_pause else R.string.audio_play
                                ),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Selector de velocidad de la píldora: «1×» y, al tocarlo, la lista de velocidades. Solo velocidad:
 * bucle, sin voz y subtítulos siguen en la hoja de «Aprender».
 */
@Composable
private fun PlayerSpeedSelector(speechRate: Float, onSetSpeed: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = formatSpeechRate(speechRate)
    val description = stringResource(R.string.audio_speed_change, label)
    Box {
        TextButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.semantics { contentDescription = description }
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            dev.cpsaul.noticias.learning.audio.LearningAudioController.SPEECH_RATES.forEach { rate ->
                val selected = kotlin.math.abs(rate - speechRate) < 0.01f
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(formatSpeechRate(rate), maxLines = 1) },
                    leadingIcon = { RadioButton(selected = selected, onClick = null) },
                    onClick = {
                        open = false
                        onSetSpeed(rate)
                    },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        this.selected = selected
                    }
                )
            }
        }
    }
}

/** Margen derecho dentro de la píldora: con él, pausa queda centrada donde estaba el botón de auriculares. */
val PLAYER_PILL_END_INSET = 4.dp

/** Alto de la píldora del reproductor: el mismo que el botón de IA, que va en su fila. */
val PLAYER_PILL_HEIGHT = 56.dp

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
    hidden: List<IntRange> = emptyList(),
    /** Vocabulario nuevo (aún sin repasar): subrayado en el color terciario, distinto del que ya repasas. */
    newWords: Set<String> = emptySet()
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
    val newMarkColor = MaterialTheme.colorScheme.tertiary
    return remember(
        displayText, highlight, sentenceBackground, sentenceText, wordBackground, wordText, markedWords, locale, markColor,
        hidden, hiddenBackground, newWords, newMarkColor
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
            dev.cpsaul.noticias.learning.engine.UnknownWordMarker.spansToMark(displayText, newWords, locale).forEach { range ->
                addStyle(
                    SpanStyle(color = newMarkColor, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium),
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

/**
 * Cierre de la lectura en el modo aprender (1.7.0): «Has terminado» con dos filas, como Practicar.
 * «Comprueba tu lectura» pide 2 preguntas (el giro va en su botón) y cada respuesta queda fijada, con
 * la frase del artículo que la justifica y sin rojo. «Repasa las palabras que buscaste» abre una ronda
 * solo con ellas.
 */
@Composable
fun ComprehensionSectionCard(
    questions: List<ComprehensionQuestion>,
    isLoading: Boolean,
    onGenerate: () -> Unit,
    /** Palabras guardadas que buscaste en este artículo (0 = no se ofrece repasarlas). */
    lookedUpCount: Int = 0,
    onReviewLookedUp: () -> Unit = {},
    /** «Añadir 5 palabras de este texto»: nulo = no se ofrece. */
    onAddWords: (() -> Unit)? = null,
    isAddingWords: Boolean = false,
    /** Cuántas se añadieron (null = aún no se ha pedido). */
    addedWordsCount: Int? = null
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
            Text(
                text = stringResource(R.string.learn_article_done_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            // Fila 1: comprobar la lectura. Título arriba y acción debajo a todo el ancho: ni el título
            // ni el botón se parten en dos líneas en móviles estrechos o con letra grande.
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
                    // La IA trabajando: solo el giro dentro del botón
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.learning_comprehension_generate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            questions.forEach { q -> ComprehensionQuestionBlock(q) }
            // Fila 2: añadir palabras de este texto al repaso (la IA las elige; las que tienes no se repiten)
            if (onAddWords != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (addedWordsCount == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("add_article_words")
                            .clickable(role = Role.Button, enabled = !isAddingWords, onClick = onAddWords),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.learn_add_article_words),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // La IA trabajando: solo el giro en lugar del icono
                        if (isAddingWords) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Text(
                        text = if (addedWordsCount > 0) {
                            pluralStringResource(R.plurals.learn_added_article_words, addedWordsCount, addedWordsCount)
                        } else {
                            stringResource(R.string.learn_added_none)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                    )
                }
            }
            // Fila 3: repasar las palabras de este texto
            if (lookedUpCount > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onReviewLookedUp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.learn_review_looked_up, lookedUpCount, lookedUpCount),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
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

/** Una pregunta: al elegir, se fija la respuesta, se marca la correcta (sin rojo) y se ve la frase. */
@Composable
private fun ComprehensionQuestionBlock(q: ComprehensionQuestion) {
    var selectedIdx by remember(q.question) { mutableIntStateOf(-1) }
    val answered = selectedIdx >= 0
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(q.question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        q.options.forEachIndexed { idx, opt ->
            val isCorrect = idx == q.correctIndex
            val chosen = selectedIdx == idx
            val colors = when {
                !answered -> ButtonDefaults.outlinedButtonColors()
                isCorrect -> ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                // La elegida por error, en gris: el rojo es solo el femenino
                chosen -> ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> ButtonDefaults.outlinedButtonColors()
            }
            val state = when {
                !answered -> null
                isCorrect -> stringResource(R.string.learn_option_correct)
                chosen -> stringResource(R.string.learn_option_chosen)
                else -> null
            }
            OutlinedButton(
                // Una vez respondida, la respuesta no se cambia
                onClick = { if (!answered) selectedIdx = idx },
                enabled = !answered || isCorrect || chosen,
                colors = colors,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { if (state != null) stateDescription = state }
            ) {
                Text(text = opt, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        if (answered) {
            Text(
                text = "«${q.evidenceSpan}»",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
            )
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
    /** Racha, mejor racha, palabras dominadas y carga de los próximos 7 días. */
    stats: dev.cpsaul.noticias.learning.engine.LearningStatsSummary? = null,
    /** Cuaderno de gramática (1.23.0). */
    grammarNotebook: dev.cpsaul.noticias.ui.viewmodel.GrammarNotebookUi = dev.cpsaul.noticias.ui.viewmodel.GrammarNotebookUi(),
    onSpeakSentence: (String, String) -> Unit = onSpeakWord,
    targetLang: String = "de"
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

            if (stats != null && stats.hasData) {
                item(key = "learn_stats") { LearningStatsCard(stats = stats) }
            }

            if (grammarNotebook.examples.isNotEmpty()) {
                item(key = "grammar_notebook") {
                    GrammarNotebookCard(
                        notebook = grammarNotebook,
                        onSpeak = { onSpeakSentence(it, targetLang) }
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.learning_vocab_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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


internal fun karaokeLabel(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.OFF -> R.string.karaoke_off
    KaraokeMode.LOOP -> R.string.karaoke_loop
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat
    KaraokeMode.SILENT_NARRATOR -> R.string.karaoke_silent
    KaraokeMode.CLOZE -> R.string.karaoke_cloze
    KaraokeMode.CHUNKS -> R.string.karaoke_chunks
}

internal fun karaokeHint(mode: KaraokeMode): Int = when (mode) {
    KaraokeMode.OFF -> R.string.karaoke_off_hint
    KaraokeMode.LOOP -> R.string.karaoke_loop_hint
    KaraokeMode.LISTEN_REPEAT -> R.string.karaoke_listen_repeat_hint
    KaraokeMode.SILENT_NARRATOR -> R.string.karaoke_silent_hint
    KaraokeMode.CLOZE -> R.string.karaoke_cloze_hint
    KaraokeMode.CHUNKS -> R.string.karaoke_chunks_hint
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
        (playback.karaokeMode == KaraokeMode.LISTEN_REPEAT || playback.karaokeMode == KaraokeMode.CHUNKS) &&
            playback.isRepeatGap -> R.string.karaoke_your_turn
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

/**
 * Cuaderno de gramática (1.23.0): lo que más practicas y, por cada punto, tus frases con el trozo
 * marcado. Sin aciertos, fallos ni porcentajes.
 */
@Composable
private fun GrammarNotebookCard(
    notebook: dev.cpsaul.noticias.ui.viewmodel.GrammarNotebookUi,
    onSpeak: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag("grammar_notebook")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.grammar_notebook_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (notebook.mostPractised.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.grammar_notebook_most, notebook.mostPractised.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            notebook.toPractise?.let { family ->
                Text(
                    text = stringResource(R.string.grammar_to_practise, stringResource(grammarFamilyLabel(family))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            notebook.examples.forEach { (point, notes) ->
                Text(
                    text = point,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                notes.forEach { note ->
                    val range = dev.cpsaul.noticias.learning.engine.PracticeParsing.uniqueFocusRange(note.sentence, note.focus)
                    val text = androidx.compose.ui.text.buildAnnotatedString {
                        if (range == null) {
                            append(note.sentence)
                        } else {
                            append(note.sentence.substring(0, range.first))
                            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                            append(note.sentence.substring(range.first, range.last + 1))
                            pop()
                            append(note.sentence.substring(range.last + 1))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onSpeak(note.sentence) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = stringResource(R.string.grammar_notebook_listen)
                            )
                        }
                    }
                }
            }
        }
    }
}
