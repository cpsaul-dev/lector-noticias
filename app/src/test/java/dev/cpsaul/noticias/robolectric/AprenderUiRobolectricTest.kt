package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import dev.cpsaul.noticias.data.local.LearningPreferences
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.learning.data.LearningProgressSummary
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.ReviewCardItem
import dev.cpsaul.noticias.learning.data.ReviewOutlook
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.DictationExercise
import dev.cpsaul.noticias.learning.engine.GrammarExercise
import dev.cpsaul.noticias.learning.engine.LearningDailyActivity
import dev.cpsaul.noticias.learning.engine.ReviewSessionState
import dev.cpsaul.noticias.learning.engine.WritingCorrection
import dev.cpsaul.noticias.learning.engine.WritingFeedback
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.ui.screens.DictationScreen
import dev.cpsaul.noticias.ui.screens.GrammarPracticeScreen
import dev.cpsaul.noticias.ui.screens.LearnHomeScreen
import dev.cpsaul.noticias.ui.screens.ReviewSessionScreen
import dev.cpsaul.noticias.ui.screens.VocabularyAndProgressScreen
import dev.cpsaul.noticias.ui.screens.LearningOptionsBottomSheet
import dev.cpsaul.noticias.ui.viewmodel.ArticleLearningState
import dev.cpsaul.noticias.learning.audio.PlaybackUiState
import dev.cpsaul.noticias.learning.model.BimodalMode
import dev.cpsaul.noticias.learning.model.CefrLevel
import dev.cpsaul.noticias.ui.screens.WritingPracticeScreen
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.DictationUi
import dev.cpsaul.noticias.ui.viewmodel.GrammarPracticeUi
import dev.cpsaul.noticias.ui.viewmodel.ReviewSessionUi
import dev.cpsaul.noticias.ui.viewmodel.WritingPracticeUi
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La sección Aprender en la JVM: cada pantalla con datos de ejemplo, en español y con el tema Fiordo.
 * Comprueba lo que se ve y qué hace cada botón, y guarda una captura de cada estado en
 * `app/build/capturas-aprender/` (la CI la sube como artefacto para revisar la interfaz).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class AprenderUiRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    // ---------- Inicio de Aprender ----------

    @Test
    fun inicio_conTarjetasPendientes_repasarEsLaAccionPrincipal() {
        var review = 0
        showHome(due = 7, onStartReview = { review++ })
        capture("01-inicio-con-pendientes")

        compose.onNodeWithText("7 tarjetas para repasar").assertIsDisplayed()
        // 1.28.0: un solo botón «Empezar · N min» con la ronda y después una práctica
        compose.onNodeWithText("Empezar", substring = true).assertIsDisplayed()
        compose.onNodeWithText("7 tarjetas y después", substring = true).assertExists()
        compose.onNodeWithTag("learn_start").performClick()
        assertEquals(1, review)
        // El objetivo es un anillo «4/10» que TalkBack lee entero
        compose.onNodeWithContentDescription("4 de 10 prácticas hoy").assertExists()
        compose.onNodeWithText("4/10").assertExists()
        compose.onNodeWithTag("learn_week_dots").assertExists()
    }

    @Test
    fun inicio_sinPendientes_proponeUnDictado() {
        val started = mutableListOf<Boolean>()
        showHome(due = 0, onStartSession = { _, withCards -> started += withCards })
        capture("02-inicio-sin-pendientes")

        compose.onNodeWithText("No tienes tarjetas pendientes").assertIsDisplayed()
        // Sin tarjetas, «Empezar» va directo a la práctica de hoy
        compose.onNodeWithText("Hoy toca", substring = true).assertExists()
        compose.onNodeWithTag("learn_start").performClick()
        assertEquals(listOf(false), started)
        // Las tres cajas están siempre, en el mismo orden
        compose.onNodeWithText("Escuchar").assertExists()
        compose.onNodeWithText("Palabras").assertExists()
        compose.onNodeWithText("Frases").assertExists()
    }

    @Test
    fun inicio_cadaPracticaSeAbreTocandoSuFila() {
        var dictation = 0
        var grammar = 0
        var writing = 0
        showHome(
            due = 3,
            onStartDictation = { dictation++ },
            onStartGrammar = { grammar++ },
            onStartWriting = { writing++ }
        )
        // 1.28.0: las prácticas viven en tres cajas; cada caja abre una hoja con sus filas
        compose.onNodeWithTag("learn_group_listen").performClick()
        capture("02b-caja-escuchar", root = -1)
        compose.onNodeWithText("Números al oído").assertExists()
        compose.onNodeWithText("Pronunciar").assertExists()
        compose.onAllNodesWithText("≈ ", substring = true).assertCountEquals(3)
        compose.onNodeWithText("Dictado").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("learn_group_sentences").performClick()
        compose.onNodeWithText("Ordena la frase").assertExists()
        compose.onNodeWithText("Gramática en contexto").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("learn_group_sentences").performClick()
        compose.onNodeWithText("Escribir").performClick()
        compose.waitForIdle()
        assertEquals(listOf(1, 1, 1), listOf(dictation, grammar, writing))

        compose.onNodeWithTag("learn_group_words").performClick()
        compose.onNodeWithText("Formas").assertExists()
    }

    @Test
    fun inicio_palabrasRecientesYProgreso() {
        var vocab = 0
        showHome(due = 2, onOpenVocabulary = { vocab++ })
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag("learn_words_row"))
        capture("03-inicio-palabras")
        // 1.28.0: «Tus palabras» es una sola fila con su barra; toda la fila abre «Ver todas»
        compose.onNodeWithText("42 palabras · 12 consolidadas").assertExists()
        compose.onNodeWithTag("learn_words_row").performClick()
        assertEquals(1, vocab)
        compose.onAllNodesWithText("retención", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("VOCABULARIO Y PROGRESO").assertCountEquals(0)
        // Ya no hay lista de palabras recientes en la portada
        compose.onAllNodesWithText("Regierung").assertCountEquals(0)
    }

    @Test
    fun inicio_conRacha_seVeLaRachaYNoLosDiasDelMes() {
        showHome(due = 2, activity = LearningDailyActivity(reviewsToday = 12, streakDays = 5, activeDaysThisMonth = 9))
        compose.onNodeWithText("Racha de 5 días").assertExists()
        compose.onAllNodesWithText("este mes", substring = true).assertCountEquals(0)
    }

    @Test
    fun inicio_rachaCortada_muestraLosDiasDelMesSinCero() {
        showHome(due = 2, activity = LearningDailyActivity(reviewsToday = 0, streakDays = 0, activeDaysThisMonth = 6))
        capture("05-inicio-racha-cortada")
        compose.onAllNodesWithText("0 días", substring = true).assertCountEquals(0)
        compose.onNodeWithText("6 días practicados este mes").assertExists()
    }

    @Test
    fun inicio_modoApagado_soloLlevaAAjustes() {
        var settings = 0
        showHome(due = 0, enabled = false, onOpenSettings = { settings++ })
        capture("06-inicio-apagado")
        compose.onNodeWithText("Activa el modo aprender").assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        compose.onNodeWithText("Abrir Ajustes").performClick()
        assertEquals(1, settings)
    }

    @Test
    fun vocabulario_soloProgresoYPalabras_sinRepasarNiExportar() {
        setContent {
            VocabularyAndProgressScreen(
                vocabulary = VOCAB,
                progress = progress(due = 5),
                dueItems = emptyList(),
                onBack = {},
                onSpeakWord = { _, _ -> },
                onToggleKnown = { _, _ -> },
                onDeleteWord = {},
                onSubmitReview = { _, _ -> }
            )
        }
        capture("07-vocabulario")
        compose.onNodeWithText("42 palabras · 12 consolidadas · 87% retención").assertIsDisplayed()
        compose.onNodeWithText("135 min de lectura").assertIsDisplayed()
        compose.onAllNodesWithText("Repasar", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Exportar", substring = true).assertCountEquals(0)
        // Sin repetir la palabra cuando la forma es igual al lema, y sin la categoría en inglés
        compose.onAllNodesWithText("Regierung (Regierung)").assertCountEquals(0)
        compose.onNodeWithText("ankommen (kommt an)").assertExists()
        compose.onAllNodesWithText("noun", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Buscar en tus palabras").assertExists()
    }

    @Test
    fun hojaDelArticulo_dosFilasYUnBoton() {
        val picked = mutableListOf<dev.cpsaul.noticias.learning.engine.KaraokeMode>()
        var subtitles = 0
        setContent {
            LearningOptionsBottomSheet(
                learningState = ArticleLearningState(),
                cefrLevel = CefrLevel.B1,
                playbackState = PlaybackUiState(),
                wordStats = null,
                onSelectVersion = { _, _ -> },
                onPlayAudio = {},
                onPauseAudio = {},
                onDismiss = {},
                onSelectKaraoke = { picked += it },
                selectedKaraoke = dev.cpsaul.noticias.learning.engine.KaraokeMode.LISTEN_REPEAT,
                onToggleSubtitles = { subtitles++ }
            )
        }
        // La hoja vive en su propia ventana: la captura es de la última raíz y, si Robolectric no puede, se omite
        runCatching { capture("08-hoja-articulo", root = -1) }
        // Una decisión: Texto y Cómo escuchar (cada modo con lo que hace), y Escuchar (G1, variante B de 1.9.0)
        listOf("TEXTO", "CÓMO ESCUCHAR").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("Original", "Adaptado", "Traducido", "Normal", "Escucha y repite", "Repite por bloques", "Huecos").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("La voz lee frase a frase.", "Pausa tras cada frase para repetirla.", "Elige la palabra que falta mientras suena.")
            .forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Escuchar").assertExists()
        // Los modos son botones de radio: el guardado está marcado
        compose.onNode(hasText("Escucha y repite").and(isSelected())).assertExists()
        // 1.14.0: el reproductor es una píldora sin menú; bucle, sin voz y subtítulos viven aquí
        listOf("Bucle", "Sin voz", "Subtítulos traducidos").forEach { compose.onNodeWithText(it).assertExists() }
        // 1.14.1: la velocidad está en la píldora del reproductor, no aquí
        compose.onAllNodesWithText("1.25×").assertCountEquals(0)
        compose.onNodeWithText("Subtítulos traducidos").performScrollTo().performClick()
        assertEquals(1, subtitles)
        // Lo raro ya no está aquí (G5)
        listOf("Más opciones", "Escrita", "Hablada", "Traducción al escuchar").forEach {
            compose.onAllNodesWithText(it).assertCountEquals(0)
        }
        compose.onNodeWithText("Huecos").performScrollTo().performClick()
        assertEquals(listOf(dev.cpsaul.noticias.learning.engine.KaraokeMode.CLOZE), picked)
    }

    @Test
    fun hojaDelArticulo_conTextoTraducido_noHayHuecos() {
        setContent {
            LearningOptionsBottomSheet(
                learningState = ArticleLearningState(activeVersion = dev.cpsaul.noticias.learning.model.ArticleVersionType.TRANSLATED),
                cefrLevel = CefrLevel.B1,
                playbackState = PlaybackUiState(),
                wordStats = null,
                onSelectVersion = { _, _ -> },
                onPlayAudio = {},
                onPauseAudio = {},
                onDismiss = {}
            )
        }
        compose.onAllNodesWithText("Huecos").assertCountEquals(0)
        compose.onNodeWithText("Escucha y repite").assertExists()
    }

    // ---------- Repaso con tarjetas ----------

    @Test
    fun repaso_anverso_fraseYVerRespuesta() {
        showReview()
        capture("10-repaso-anverso")
        compose.onNodeWithText("Die Regierung", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Ver respuesta").assertIsDisplayed()
        compose.onNodeWithText("Quedan 3").assertIsDisplayed()
        compose.onAllNodesWithText("Bien").assertCountEquals(0)
        compose.onAllNodesWithText("Toca la tarjeta", substring = true).assertCountEquals(0)
    }

    @Test
    fun repaso_girar_leeLaPalabraYMuestraLasNotas() {
        val spoken = mutableListOf<String>()
        val grades = mutableListOf<FsrsRating>()
        showReview(onSpeak = { t, _ -> spoken += t }, onGrade = { grades += it })
        compose.onNodeWithText("Ver respuesta").performClick()
        compose.waitForIdle()
        capture("11-repaso-reverso")

        assertEquals(listOf("Regierung"), spoken)
        compose.onNodeWithText("Regierung, -en", substring = true).assertIsDisplayed()
        compose.onNodeWithText("gobierno").assertIsDisplayed()
        // Por defecto dos notas y sin intervalos
        listOf("Otra vez", "Bien").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        listOf("Difícil", "Fácil", "3 d").forEach { compose.onAllNodesWithText(it).assertCountEquals(0) }
        compose.onNodeWithText("Bien").performClick()
        compose.onNodeWithText("Otra vez").performClick()
        assertEquals(listOf(FsrsRating.GOOD, FsrsRating.AGAIN), grades)
    }

    @Test
    fun repaso_cuatroNotas_siSeEligeEnAjustes() {
        val grades = mutableListOf<FsrsRating>()
        showReview(fourGrades = true, onGrade = { grades += it })
        compose.onNodeWithText("Ver respuesta").performClick()
        compose.waitForIdle()
        capture("11b-repaso-cuatro-notas")
        listOf("Otra vez", "Difícil", "Bien", "Fácil", "3 d").forEach { compose.onNodeWithText(it, substring = true).assertExists() }
        compose.onNodeWithText("Fácil").performClick()
        assertEquals(listOf(FsrsRating.EASY), grades)
    }

    @Test
    fun repaso_tocarLaTarjeta_tambienLaGira() {
        showReview()
        // El lado va como estado (TalkBack lee la frase) y el toque se anuncia como «Girar la tarjeta»
        fun side(name: String) = androidx.compose.ui.test.SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
            name
        )
        compose.onNode(side("Anverso de la tarjeta")).performClick()
        compose.waitForIdle()
        compose.onNode(side("Reverso de la tarjeta")).assertExists()
        compose.onAllNodesWithText("Ver respuesta").assertCountEquals(0)
    }

    @Test
    fun repaso_masGramatica_seDespliegaSoloSiSePide() {
        showReview()
        compose.onNodeWithText("Ver respuesta").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Genitivo: der Regierung", substring = true).assertCountEquals(0)
        compose.onNodeWithText("+ más").performClick()
        compose.onNodeWithText("− menos").assertExists()
        // La clave de la IA sale con su nombre en español
        compose.onNodeWithText("Genitivo: der Regierung", substring = true).assertExists()
        compose.onAllNodesWithText("Genitive", substring = true).assertCountEquals(0)
        capture("12-repaso-mas-gramatica")
    }

    @Test
    fun repaso_rondaHecha_sinContarFallos() {
        var another = 0
        showReview(finished = true, availableNow = 4, onAnotherRound = { another++ })
        capture("13-repaso-ronda-hecha")
        compose.onNodeWithText("Ronda hecha ✓").assertIsDisplayed()
        compose.onAllNodesWithText("fall", substring = true, ignoreCase = true).assertCountEquals(0)
        compose.onAllNodesWithText("error", substring = true, ignoreCase = true).assertCountEquals(0)
        compose.onNodeWithText("Otra ronda").performClick()
        assertEquals(1, another)
        compose.onNodeWithText("Terminar").assertIsDisplayed()
    }

    @Test
    fun repaso_objetivoCumplido_cuandoSeLlegaAlObjetivo() {
        showReview(finished = true, availableNow = 0, reviewsToday = 10)
        capture("14-repaso-objetivo-cumplido")
        compose.onNodeWithText("Objetivo cumplido ✓").assertIsDisplayed()
        compose.onAllNodesWithText("Otra ronda").assertCountEquals(0)
    }

    // ---------- TDAH y accesibilidad (iteración 4) ----------

    @Test
    fun repaso_desdeEmpezar_alAcabarSigueConLaPracticaDeHoy() {
        val next = mutableListOf<dev.cpsaul.noticias.learning.engine.SuggestedPractice>()
        showReview(
            finished = true,
            availableNow = 4,
            nextPractice = dev.cpsaul.noticias.learning.engine.SuggestedPractice.FORMS,
            onNextPractice = { next += it }
        )
        capture("07b-repaso-seguir")
        // En la sesión de «Empezar» no se ofrece otra ronda: el paso siguiente es la práctica
        compose.onAllNodesWithText("Otra ronda").assertCountEquals(0)
        compose.onNodeWithText("Seguir: Formas").performClick()
        assertEquals(listOf(dev.cpsaul.noticias.learning.engine.SuggestedPractice.FORMS), next)
    }

    @Test
    fun inicio_sinPalabras_unSoloPasoQueFunciona() {
        var portada = 0
        showHome(due = 0, totalWords = 0, onOpenPortada = { portada++ })
        capture("03b-inicio-vacio")
        compose.onNodeWithText("Empieza leyendo").assertIsDisplayed()
        compose.onAllNodesWithText("Haz un dictado").assertCountEquals(0)
        compose.onNodeWithText("Ir a la portada").performClick()
        assertEquals(1, portada)
    }

    @Test
    fun inicio_practicaAMedias_diceQueSiguesDondeLoDejaste() {
        var dictation = 0
        showHome(
            due = 0,
            resume = dev.cpsaul.noticias.ui.viewmodel.LearningResume(dictationLeft = 3, grammarLeft = 1),
            onStartDictation = { dictation++ }
        )
        // «Empezar» propone seguir el dictado a medias
        compose.onNodeWithText("Hoy toca un dictado").assertExists()
        compose.onNodeWithTag("learn_group_listen").performClick()
        compose.onNodeWithText("Sigue donde lo dejaste: quedan 3").performClick()
        compose.waitForIdle()
        assertEquals(1, dictation)
        compose.onNodeWithTag("learn_group_sentences").performClick()
        compose.onNodeWithText("Sigue donde lo dejaste: queda 1").assertExists()
    }

    @Test
    fun repaso_dobleToqueImpulsivo_noPuntuaSinVerLaTarjeta() {
        val grades = mutableListOf<FsrsRating>()
        showReview(onGrade = { grades += it })
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Ver respuesta").performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Bien").assertIsNotEnabled()
        compose.mainClock.advanceTimeBy(600)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("Bien").performClick()
        assertEquals(listOf(FsrsRating.GOOD), grades)
    }

    @Test
    fun repaso_deshacerLaUltimaNota() {
        var undo = 0
        showReview(withUndo = true, onUndo = { undo++ })
        compose.onNodeWithText("Deshacer").performClick()
        assertEquals(1, undo)
    }

    @Test
    fun repaso_sinNotaPrevia_noHayDeshacer() {
        showReview()
        compose.onAllNodesWithText("Deshacer").assertCountEquals(0)
    }

    @Test
    fun dictado_opciones_dicenCualEsLaCorrectaATalkBack() {
        showDictation(selected = 0)
        compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.StateDescription,
                "Respuesta correcta"
            )
        ).assertExists()
        compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion)
        ).assertExists()
    }

    // ---------- Dictado ----------

    @Test
    fun dictado_deOido_laFraseNoSeVeHastaPedirla() {
        val heard = mutableListOf<String>()
        showDictation(onListen = { heard += it })
        capture("20-dictado-oido")
        compose.onAllNodesWithText(DICT_FULL).assertCountEquals(0)
        compose.onAllNodesWithText(DICT_CLOZE).assertCountEquals(0)
        compose.onNodeWithText("Ver la frase").performClick()
        compose.onNodeWithText(DICT_CLOZE).assertIsDisplayed()
        // Un solo botón para volver a escuchar
        compose.onAllNodesWithText("Escuchar otra vez").assertCountEquals(0)
        compose.onNodeWithContentDescription("Escuchar otra vez").performClick()
        assertEquals(listOf(DICT_FULL), heard)
    }

    @Test
    fun dictado_masDespacio_repiteLaFraseLenta() {
        val slow = mutableListOf<String>()
        showDictation(onListenSlow = { slow += it })
        compose.onNodeWithText("Más despacio").performClick()
        assertEquals(listOf(DICT_FULL), slow)
        // La frase sigue oculta: es un dictado de oído
        compose.onAllNodesWithText(DICT_CLOZE).assertCountEquals(0)
    }

    @Test
    fun dictado_sinVozAlemana_avisaSinRojoYEnseñaLaFrase() {
        showDictation(missingVoiceLang = "de")
        capture("21b-dictado-falta-voz")
        compose.onNodeWithText("No hay voz de", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Instalar voz", substring = true).assertExists()
        compose.onNodeWithText(DICT_CLOZE).assertIsDisplayed()
    }

    @Test
    fun dictado_vozNoLista_muestraLaFraseConHueco() {
        showDictation(voiceReady = false)
        capture("21-dictado-sin-voz")
        compose.onNodeWithText("La voz aún no está lista", substring = true).assertIsDisplayed()
        compose.onNodeWithText(DICT_CLOZE).assertIsDisplayed()
    }

    @Test
    fun dictado_fallo_daLaRespuestaYDejaSeguir() {
        var next = 0
        showDictation(selected = 0, onNext = { next++ })
        capture("22-dictado-fallo")
        compose.onNodeWithText("Era «Regierung»").assertIsDisplayed()
        compose.onNodeWithText(DICT_FULL).assertIsDisplayed()
        compose.onNodeWithText("Regierung · gobierno").assertIsDisplayed()
        // Las opciones que no son ni la elegida ni la correcta quedan apagadas
        compose.onNodeWithText("Richtung").assertIsNotEnabled()
        compose.onNodeWithText("Siguiente").performClick()
        assertEquals(1, next)
    }

    @Test
    fun dictado_final_cierraComoElRepasoSinAciertos() {
        var another = 0
        var close = 0
        showDictation(finished = true, onAnotherRound = { another++ }, onClose = { close++ })
        capture("23-dictado-final")
        compose.onNodeWithText("5 frases practicadas ✓").assertIsDisplayed()
        compose.onNodeWithText("4 de 10 prácticas hoy").assertIsDisplayed()
        compose.onAllNodesWithText("acertado", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("3 de 5", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Otra ronda").performClick()
        compose.onNodeWithText("Terminar").performClick()
        assertEquals(listOf(1, 1), listOf(another, close))
    }

    // ---------- Gramática en contexto ----------

    @Test
    fun gramatica_pregunta_yExplicacionAlResponder() {
        var picked = -1
        showGrammar(onSelect = { picked = it })
        capture("30-gramatica-pregunta")
        compose.onNodeWithText("¿Por qué «der»?").assertIsDisplayed()
        // La etiqueta «DATIV» daría la respuesta: no se ve hasta responder
        compose.onAllNodesWithText("DATIV").assertCountEquals(0)
        compose.onNodeWithText("Dativo tras «mit»").performClick()
        assertEquals(1, picked)
    }

    @Test
    fun gramatica_respondida_explicaYSigue() {
        showGrammar(selected = 1)
        capture("31-gramatica-respondida")
        compose.onNodeWithText("¡Bien!").assertIsDisplayed()
        compose.onNodeWithText("DATIV").assertIsDisplayed()
        compose.onNodeWithText("«mit» siempre pide dativo", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Siguiente").assertIsDisplayed()
    }

    @Test
    fun gramatica_fallo_sinRojoYConExplicacion() {
        showGrammar(selected = 0)
        capture("31b-gramatica-fallo")
        compose.onNodeWithText("Casi").assertIsDisplayed()
        compose.onNodeWithText("«mit» siempre pide dativo", substring = true).assertIsDisplayed()
    }

    // ---------- 1.24.0: Ordena la frase y Números al oído ----------

    private val ORDER_ITEM = dev.cpsaul.noticias.learning.engine.WordOrder.itemFor(
        "v1", "Die Regierung hat am Montag ein neues Gesetz beschlossen.", kotlin.random.Random(2)
    )!!

    @Test
    fun ordenar_trozosUnoPorFila_yCorregirAlFinal() {
        val toggled = mutableListOf<Int>()
        setContent {
            dev.cpsaul.noticias.ui.screens.WordOrderScreen(
                ui = dev.cpsaul.noticias.ui.viewmodel.WordOrderUi(isLoading = false, items = listOf(ORDER_ITEM), placed = listOf(0)),
                onTogglePiece = { toggled += it },
                onCheck = {},
                onNext = {},
                onListen = {},
                onClose = {},
                onAnotherRound = {}
            )
        }
        capture("60-ordenar-pregunta")
        compose.onNodeWithText("Toca los trozos en orden").assertIsDisplayed()
        // Sin todos los trozos colocados no hay «Corregir»
        compose.onAllNodesWithText("Corregir").assertCountEquals(0)
        compose.onNodeWithText("Gesetz").performClick()
        assertEquals(listOf(ORDER_ITEM.pieces.indexOf("Gesetz")), toggled)
        compose.onNodeWithText("Quitar el último").performClick()
        assertEquals(0, toggled.last())
    }

    @Test
    fun ordenar_fallo_sinRojoYConLaFraseBuena() {
        setContent {
            dev.cpsaul.noticias.ui.screens.WordOrderScreen(
                ui = dev.cpsaul.noticias.ui.viewmodel.WordOrderUi(
                    isLoading = false,
                    items = listOf(ORDER_ITEM),
                    placed = ORDER_ITEM.shuffled,
                    result = false
                ),
                onTogglePiece = {},
                onCheck = {},
                onNext = {},
                onListen = {},
                onClose = {},
                onAnotherRound = {}
            )
        }
        capture("61-ordenar-fallo")
        compose.onNodeWithText("Casi. Así es la frase:").assertIsDisplayed()
        compose.onNodeWithText("Die Regierung hat am Montag ein neues Gesetz beschlossen.").assertIsDisplayed()
        compose.onNodeWithText("Siguiente").assertIsDisplayed()
    }

    @Test
    fun numeros_soloDeOido_yLaCifraConLetrasAlResponder() {
        var listened = 0
        val ui = GrammarPracticeUi(
            isLoading = false,
            sentences = listOf("num0" to ""),
            index = 0,
            exercise = GrammarExercise(
                sentence = "",
                focus = "",
                point = "",
                question = "¿Qué número has oído?",
                options = listOf("32", "23", "33", "13"),
                correctIndex = 1,
                explanation = "23 · dreiundzwanzig"
            ),
            selectedIndex = 1
        )
        setContent {
            GrammarPracticeScreen(
                ui = ui,
                onSelect = {},
                onNext = {},
                onRetry = {},
                onClose = {},
                title = "Números al oído",
                onListen = { listened++ },
                onListenSlow = {}
            )
        }
        capture("62-numeros-respondido")
        compose.onNodeWithText("Escuchar otra vez").performClick()
        assertEquals(1, listened)
        compose.onNodeWithText("23 · dreiundzwanzig").assertIsDisplayed()
        compose.onNodeWithText("Más despacio").assertIsDisplayed()
    }

    @Test
    fun gramatica_final_cierraComoElRepaso() {
        var another = 0
        showGrammar(finished = true, onAnotherRound = { another++ })
        capture("33-gramatica-final")
        compose.onNodeWithText("3 preguntas respondidas ✓").assertIsDisplayed()
        // El mismo cierre que el dictado: también dice cómo va el objetivo del día
        compose.onNodeWithText("4 de 10 prácticas hoy").assertIsDisplayed()
        compose.onNodeWithText("Otra ronda").performClick()
        assertEquals(1, another)
    }

    @Test
    fun gramatica_errorDeIa_permiteReintentar() {
        var retry = 0
        showGrammar(error = "AiHub no respondió.", onRetry = { retry++ })
        capture("32-gramatica-error")
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(1, retry)
    }

    // ---------- Escribir ----------

    @Test
    fun escribir_corregirApagadoSinTexto() {
        showWriting(text = "")
        capture("40-escribir-vacio")
        compose.onNodeWithText("Corregir").assertIsNotEnabled()
    }

    @Test
    fun escribir_corrigiendo_soloElSpinnerDelBoton() {
        showWriting(text = "Die Regierung hat ein Gesetz beschlossen.", checking = true)
        capture("41-escribir-corrigiendo")
        compose.onAllNodesWithText("Corregir").assertCountEquals(0)
        compose.onAllNodesWithText("Corrigiendo", substring = true).assertCountEquals(0)
    }

    @Test
    fun escribir_correccion_elogioCambiosYDosSalidas() {
        var close = 0
        var again = 0
        showWriting(text = "Die Regierung hat das Gesetz beschliesst.", feedback = true, onClose = { close++ }, onRetry = { again++ })
        capture("42-escribir-correccion")
        compose.onNodeWithText("Buen uso del perfecto", substring = true).assertIsDisplayed()
        // Tu texto con el cambio marcado: lo quitado y lo nuevo, uno junto al otro
        compose.onNodeWithText("Gesetz beschliesst. beschlossen.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("hat beschliesst → hat beschlossen").assertIsDisplayed()
        compose.onNodeWithText("Terminar").performClick()
        compose.onNodeWithText("Escribir otra vez").performClick()
        assertEquals(listOf(1, 1), listOf(close, again))
    }

    @Test
    fun escribir_cadaPalabraConSuFraseYSuAudio() {
        val spoken = mutableListOf<String>()
        showWriting(text = "", onSpeak = { text, _ -> spoken += text })
        capture("43-escribir-palabras")
        compose.onNodeWithText("Die Regierung hat am Montag ein neues Gesetz vorgelegt.").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Pronunciar").assertCountEquals(3)
        compose.onAllNodesWithContentDescription("Pronunciar")[0].performClick()
        assertEquals(listOf("Regierung"), spoken)
    }

    @Test
    fun escribir_correccion_diceElObjetivo() {
        showWriting(text = "Die Regierung hat das Gesetz beschliesst.", feedback = true)
        compose.onNodeWithText("4 de 10 prácticas hoy").assertIsDisplayed()
    }

    // ---------- Montaje ----------

    private fun showHome(
        due: Int,
        enabled: Boolean = true,
        activity: LearningDailyActivity = LearningDailyActivity(reviewsToday = 4, streakDays = 3, activeDaysThisMonth = 8),
        onStartReview: () -> Unit = {},
        onStartDictation: () -> Unit = {},
        onStartGrammar: () -> Unit = {},
        onStartWriting: () -> Unit = {},
        onOpenVocabulary: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
        onSpeakWord: (String, String) -> Unit = { _, _ -> },
        totalWords: Int = 42,
        onOpenPortada: () -> Unit = {},
        resume: dev.cpsaul.noticias.ui.viewmodel.LearningResume = dev.cpsaul.noticias.ui.viewmodel.LearningResume(),
        onStartSession: ((dev.cpsaul.noticias.learning.engine.SuggestedPractice, Boolean) -> Unit)? = null
    ) = setContent {
        LearnHomeScreen(
            learningPrefs = LearningPreferences(enabled = enabled, targetLanguage = "de", dailyReviewGoal = 10),
            progress = progress(due).copy(totalVocabulary = totalWords),
            activity = activity,
            vocabulary = VOCAB,
            onStartReview = onStartReview,
            onStartDictation = onStartDictation,
            onStartGrammar = onStartGrammar,
            onStartWriting = onStartWriting,
            onOpenVocabulary = onOpenVocabulary,
            onOpenSettings = onOpenSettings,
            onSpeakWord = onSpeakWord,
            bottomPadding = PaddingValues(),
            onOpenPortada = onOpenPortada,
            resume = resume,
            onStartSession = onStartSession
        )
    }

    private fun showReview(
        finished: Boolean = false,
        availableNow: Int = 0,
        reviewsToday: Int = 4,
        fourGrades: Boolean = false,
        onGrade: (FsrsRating) -> Unit = {},
        onSpeak: (String, String) -> Unit = { _, _ -> },
        onAnotherRound: () -> Unit = {},
        withUndo: Boolean = false,
        onUndo: () -> Unit = {},
        nextPractice: dev.cpsaul.noticias.learning.engine.SuggestedPractice? = null,
        onNextPractice: (dev.cpsaul.noticias.learning.engine.SuggestedPractice) -> Unit = {}
    ) {
        val card = reviewCard(VOCAB[0], "Die Regierung hat am Montag ein neues Klimagesetz vorgelegt.")
        val ui = ReviewSessionUi(
            isLoading = false,
            session = if (finished) {
                ReviewSessionState(queue = emptyList(), totalCards = 8, reviewed = 8)
            } else {
                ReviewSessionState(queue = listOf(card.vocab.id, "v2", "v3"), totalCards = 3)
            },
            cards = mapOf(card.vocab.id to card),
            previews = mapOf(
                FsrsRating.AGAIN to 10 * MINUTE,
                FsrsRating.HARD to 6 * HOUR,
                FsrsRating.GOOD to 3 * DAY,
                FsrsRating.EASY to 9 * DAY
            ),
            outlook = if (finished) ReviewOutlook(availableNow = availableNow, nextReviewMillis = null) else null,
            undo = if (withUndo) {
                dev.cpsaul.noticias.ui.viewmodel.ReviewUndo(card, ReviewSessionState(queue = listOf(card.vocab.id), totalCards = 1), "e1")
            } else {
                null
            }
        )
        setContent {
            ReviewSessionScreen(
                ui = ui,
                goal = 10,
                reviewsToday = reviewsToday,
                onGrade = onGrade,
                onSpeak = onSpeak,
                onAnotherRound = onAnotherRound,
                onClose = {},
                fourGrades = fourGrades,
                onUndo = onUndo,
                nextPractice = nextPractice,
                onNextPractice = onNextPractice
            )
        }
    }

    private fun showDictation(
        voiceReady: Boolean = true,
        selected: Int? = null,
        finished: Boolean = false,
        onListen: (String) -> Unit = {},
        onListenSlow: (String) -> Unit = {},
        missingVoiceLang: String? = null,
        onNext: () -> Unit = {},
        onAnotherRound: () -> Unit = {},
        onClose: () -> Unit = {}
    ) {
        val exercise = DictationExercise(
            vocabId = "v1",
            fullSentence = DICT_FULL,
            clozeSentence = DICT_CLOZE,
            answer = "Regierung",
            options = listOf("Zeitung", "Regierung", "Richtung", "Rechnung"),
            correctIndex = 1,
            translation = "gobierno"
        )
        val ui = DictationUi(
            isLoading = false,
            exercises = List(5) { exercise },
            index = if (finished) 5 else 0,
            selectedIndex = selected,
            correctCount = 3
        )
        setContent {
            DictationScreen(
                ui = ui,
                voiceReady = voiceReady,
                onSelect = {},
                onNext = onNext,
                onListen = onListen,
                onClose = onClose,
                goal = 10,
                reviewsToday = 4,
                onAnotherRound = onAnotherRound,
                onListenSlow = onListenSlow,
                missingVoiceLang = missingVoiceLang
            )
        }
    }

    private fun showGrammar(
        selected: Int? = null,
        error: String? = null,
        finished: Boolean = false,
        onSelect: (Int) -> Unit = {},
        onRetry: () -> Unit = {},
        onAnotherRound: () -> Unit = {}
    ) {
        val sentence = "Der Kanzler sprach mit der Ministerin über das Budget."
        val ui = GrammarPracticeUi(
            isLoading = false,
            sentences = listOf("v1" to sentence, "v2" to sentence, "v3" to sentence),
            index = if (finished) 3 else 0,
            exercise = if (error != null) null else GrammarExercise(
                sentence = sentence,
                focus = "der Ministerin",
                point = "Dativ",
                question = "¿Por qué «der»?",
                options = listOf("Nominativo femenino", "Dativo tras «mit»", "Genitivo", "Plural"),
                correctIndex = 1,
                explanation = "«mit» siempre pide dativo: die Ministerin → der Ministerin."
            ),
            selectedIndex = selected,
            errorMessage = error
        )
        setContent {
            GrammarPracticeScreen(
                ui = ui,
                onSelect = onSelect,
                onNext = {},
                onRetry = onRetry,
                onClose = {},
                onAnotherRound = onAnotherRound,
                goal = 10,
                reviewsToday = 4
            )
        }
    }

    private fun showWriting(
        text: String,
        checking: Boolean = false,
        feedback: Boolean = false,
        onClose: () -> Unit = {},
        onRetry: () -> Unit = {},
        onSpeak: (String, String) -> Unit = { _, _ -> }
    ) {
        val ui = WritingPracticeUi(
            isLoading = false,
            words = VOCAB.take(3),
            text = text,
            isChecking = checking,
            feedback = if (!feedback) null else WritingFeedback(
                corrected = "Die Regierung hat das Gesetz beschlossen.",
                corrections = listOf(
                    WritingCorrection("hat beschliesst", "hat beschlossen", "El perfecto usa el participio: beschlossen.")
                ),
                praise = "Buen uso del perfecto con «haben»."
            ),
            sentences = mapOf("v1" to "Die Regierung hat am Montag ein neues Gesetz vorgelegt.")
        )
        setContent {
            WritingPracticeScreen(
                ui = ui,
                onTextChange = {},
                onSubmit = {},
                onRetry = onRetry,
                onClose = onClose,
                onSpeak = onSpeak,
                goal = 10,
                reviewsToday = 4
            )
        }
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent { PulsoTheme(themeMode = ThemeMode.LIGHT) { content() } }
        compose.waitForIdle()
    }

    /** Guarda lo que se ve ahora en `build/capturas-aprender/<nombre>.png`. */
    private fun capture(name: String, root: Int = 0) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        val node = if (root < 0) roots[count - 1] else if (count == 1) compose.onRoot() else roots[root]
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File("build/capturas-aprender").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(dir, "$name.png").length() > 0)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        const val DICT_FULL = "Die Regierung will die Steuern im Herbst senken."
        const val DICT_CLOZE = "Die ____ will die Steuern im Herbst senken."

        val VOCAB = listOf(
            word("v1", "Regierung", "Regierung", "gobierno", "noun", """{"article":"die","plural":"-en","genitive":"der Regierung"}"""),
            word("v2", "ankommen", "kommt an", "llegar", "verb", """{"separablePrefix":"an","auxiliary":"sein","partizipII":"angekommen"}"""),
            word("v3", "Jänner", "Jänner", "enero", "noun", """{"article":"der","plural":"-","austrian":"Jänner (AT) = Januar (DE)"}"""),
            word("v4", "beschließen", "beschlossen", "decidir, aprobar", "verb", """{"auxiliary":"haben","partizipII":"beschlossen"}"""),
            word("v5", "Gesetz", "Gesetz", "ley", "noun", """{"article":"das","plural":"-e"}"""),
            word("v6", "Wahl", "Wahl", "elección", "noun", """{"article":"die","plural":"-en"}""")
        )

        fun word(id: String, lemma: String, surface: String, meaning: String, pos: String, grammar: String) =
            VocabularyKnowledgeEntity(
                id = id,
                targetLang = "de",
                explanationLang = "es",
                lemma = lemma,
                surfaceForm = surface,
                senseKey = "$lemma#1",
                contextualMeaning = meaning,
                partOfSpeech = pos,
                grammarJson = grammar,
                state = "LEARNING",
                isSaved = true,
                updatedAt = 0L
            )

        fun reviewCard(vocab: VocabularyKnowledgeEntity, sentence: String) = ReviewCardItem(
            vocab = vocab,
            card = ReviewCardEntity(
                vocabId = vocab.id,
                targetLang = "de",
                stabilityDays = 2.0,
                difficulty = 5.0,
                reps = 1,
                lapses = 0,
                consecutiveGood = 0,
                lastReviewMillis = 0L,
                nextReviewMillis = 0L,
                fsrsVersion = "fsrs-6"
            ),
            contextSentence = sentence
        )

        fun progress(due: Int) = LearningProgressSummary(
            targetLang = "de",
            totalVocabulary = 42,
            learningCount = 30,
            consolidatedCount = 12,
            dueCardsCount = due,
            averageDerivedRetentionPercent = 87,
            totalActiveReadingMinutes = 135,
            totalAudioOnlyMinutes = 20,
            totalReadAndHeardMinutes = 40,
            lookupsPer100Words = 3.5,
            nextReviewMillis = if (due == 0) System.currentTimeMillis() + 2 * HOUR else null
        )
    }
}
