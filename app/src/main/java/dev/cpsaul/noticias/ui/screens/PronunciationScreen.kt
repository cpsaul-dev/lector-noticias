package dev.cpsaul.noticias.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.OnDeviceSpeech
import dev.cpsaul.noticias.learning.engine.PronunciationCheck
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.ui.components.SubScreenTopAppBar
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.viewmodel.PronunciationUi

/** Qué pasa con el micrófono en la frase de ahora. */
private sealed interface MicState {
    data object Idle : MicState
    data object Listening : MicState
    data class Done(val result: PronunciationCheck.Result, val languageTag: String) : MicState
    data class Failed(val reason: OnDeviceSpeech.Failure) : MicState
}

/**
 * Pronunciación (karaoke fase 3, 1.18.0): oyes una frase de tus lecturas, la dices y el reconocimiento
 * de voz del propio móvil marca cada palabra: verde si la entendió, ámbar si no. No mide el acento ni
 * pone nota; el audio no sale del móvil. Para alemán pide primero el modelo de Austria (de-AT).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PronunciationScreen(
    ui: PronunciationUi?,
    targetLang: String,
    onListen: (String) -> Unit,
    onNext: () -> Unit,
    onAnotherRound: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val speech = remember { OnDeviceSpeech(context) }
    DisposableEffect(Unit) { onDispose { speech.cancel() } }
    val available = remember { speech.isAvailable }
    val locale = remember(targetLang) { UnicodeTextTokenizer.localeForLanguage(targetLang) }
    val (primaryTag, fallbackTag) = remember(targetLang) {
        if (targetLang.equals("de", ignoreCase = true)) "de-AT" to "de-DE" else targetLang to null
    }
    var mic by remember(ui?.index) { mutableStateOf<MicState>(MicState.Idle) }
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var permissionDenied by remember { mutableStateOf(false) }

    fun listen(sentence: String) {
        mic = MicState.Listening
        speech.start(primaryTag, fallbackTag, object : OnDeviceSpeech.Listener {
            override fun onReady() = Unit
            override fun onLevel(rms: Float) = Unit
            override fun onResults(alternatives: List<String>, languageTag: String) {
                mic = MicState.Done(PronunciationCheck.compare(sentence, alternatives, locale), languageTag)
            }
            override fun onError(reason: OnDeviceSpeech.Failure) {
                mic = MicState.Failed(reason)
            }
        })
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionDenied = !granted
        if (granted) ui?.current?.let(::listen)
    }

    Scaffold(
        topBar = {
            SubScreenTopAppBar(title = stringResource(R.string.pron_title), onBack = {
                speech.cancel()
                onClose()
            })
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (ui == null || ui.isLoading) {
                CircularProgressIndicator()
                return@Box
            }
            val sentence = ui.current
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Fiordo.gutter, vertical = Fiordo.inset),
                verticalArrangement = Arrangement.spacedBy(Fiordo.gap)
            ) {
                when {
                    ui.sentences.isEmpty() -> {
                        PronMessage(stringResource(R.string.pron_empty))
                        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    sentence == null -> {
                        Text(
                            text = stringResource(R.string.pron_round_done),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        PronMessage(stringResource(R.string.pron_round_done_body))
                        Button(onClick = onAnotherRound, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.review_another_round), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    !available -> {
                        PronMessage(stringResource(R.string.pron_unavailable))
                        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.learn_finish), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.pron_progress, ui.index + 1, ui.sentences.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SentenceWithMarks(sentence = sentence, result = (mic as? MicState.Done)?.result)
                        OutlinedButton(
                            onClick = { onListen(sentence) },
                            enabled = mic != MicState.Listening,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.pron_listen), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        when (val state = mic) {
                            MicState.Listening -> Button(
                                onClick = { speech.stopListening() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.pron_stop), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            is MicState.Done -> {
                                ResultLine(state)
                                Button(onClick = onNext, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                    Text(stringResource(R.string.pron_next), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { listen(sentence) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.pron_again), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            else -> {
                                if (state is MicState.Failed) {
                                    PronMessage(stringResource(failureText(state.reason)))
                                    if (state.reason == OnDeviceSpeech.Failure.LANGUAGE) {
                                        TextButton(onClick = { speech.downloadModel(primaryTag) }) {
                                            Text(stringResource(R.string.pron_download_model), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (permissionDenied) PronMessage(stringResource(R.string.pron_permission_denied))
                                Button(
                                    onClick = {
                                        if (hasPermission) listen(sentence)
                                        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.pron_speak), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.pron_skip), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.pron_privacy),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** La frase en grande; tras hablar, cada palabra en verde (entendida) o ámbar y subrayada (no entendida). */
@Composable
private fun SentenceWithMarks(sentence: String, result: PronunciationCheck.Result?) {
    val dark = isSystemInDarkTheme()
    val green = if (dark) Color(0xFF9CC596) else Color(0xFF3F6E3A)
    val amber = if (dark) Color(0xFFE6BE6A) else Color(0xFF8A5A00)
    val text = remember(sentence, result, green, amber) {
        buildAnnotatedString {
            append(sentence)
            result?.words?.forEach { w ->
                val style = if (w.understood) {
                    SpanStyle(color = green)
                } else {
                    SpanStyle(color = amber, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.SemiBold)
                }
                addStyle(style, w.range.first, w.range.last + 1)
            }
        }
    }
    Surface(
        shape = Fiordo.cornerCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(Fiordo.gapLarge)
        )
    }
}

@Composable
private fun ResultLine(state: MicState.Done) {
    val r = state.result
    val line = if (r.allUnderstood) {
        stringResource(R.string.pron_all_understood)
    } else {
        stringResource(R.string.pron_understood, r.understoodCount, r.total)
    }
    val accent = stringResource(if (state.languageTag.endsWith("-AT", ignoreCase = true)) R.string.pron_model_at else R.string.pron_model_other)
    Column(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = line, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(text = accent, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PronMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun failureText(reason: OnDeviceSpeech.Failure): Int = when (reason) {
    OnDeviceSpeech.Failure.UNAVAILABLE -> R.string.pron_unavailable
    OnDeviceSpeech.Failure.NO_MATCH -> R.string.pron_no_match
    OnDeviceSpeech.Failure.LANGUAGE -> R.string.pron_language_missing
    OnDeviceSpeech.Failure.OTHER -> R.string.pron_other_error
}
