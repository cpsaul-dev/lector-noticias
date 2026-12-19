package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** El camino de cuatro pasos de Aprender (1.36.0). */
class LearningPathTest {

    private fun inputs(
        due: Int = 12,
        german: Boolean = true,
        ai: Boolean = true,
        speech: Boolean = true,
        dictationLeft: Int = 0,
        grammarLeft: Int = 0,
        grammarNeeds: Boolean = false,
        day: Long = 0
    ) = PathInputs(due, german, ai, speech, dictationLeft, grammarLeft, grammarNeeds, day)

    @Test
    fun ningunaPracticaSeQuedaFueraNiSeRepite() {
        val all = PathStep.entries.flatMap { it.practices }
        assertEquals(LearningPractice.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun elCaminoVaEnOrdenYAvanzaAlHacerCadaPaso() {
        var progress = PathProgress()
        val order = mutableListOf<PathStep>()
        while (true) {
            val next = LearningPath.next(LearningPath.plan(inputs(), progress)) ?: break
            order += next.step
            progress = progress.withDone(next.step)
        }
        assertEquals(PathStep.entries.toList(), order)
    }

    @Test
    fun sinTarjetasEmpiezaPorEscuchar() {
        val plan = LearningPath.plan(inputs(due = 0), PathProgress())
        assertEquals(StepStatus.NOTHING_TODAY, plan.first().status)
        assertEquals(PathStep.LISTEN, LearningPath.next(plan)?.step)
    }

    @Test
    fun recordarSigueHechoAunqueQuedenTarjetas() {
        val plan = LearningPath.plan(inputs(due = 5), PathProgress().withDone(PathStep.RECALL))
        assertEquals(StepStatus.DONE, plan.first().status)
    }

    @Test
    fun todosLosEjerciciosAcabanSaliendoEnElCamino() {
        val seen = (0L until 12L).flatMap { day -> LearningPath.plan(inputs(day = day), PathProgress()).map { it.practice } }.toSet()
        assertEquals(LearningPractice.entries.toSet() - LearningPractice.DECK, seen)
    }

    @Test
    fun loQueQuedoAMediasVaPrimero() {
        assertEquals(LearningPractice.DICTATION, LearningPath.todayPractice(PathStep.LISTEN, inputs(dictationLeft = 3, day = 2)))
        assertEquals(LearningPractice.GRAMMAR, LearningPath.todayPractice(PathStep.BUILD, inputs(grammarLeft = 1, day = 3)))
    }

    @Test
    fun laGramaticaQueCuestaSaleMasPeroNoTodosLosDias() {
        val days = (0L until 6L).map { LearningPath.todayPractice(PathStep.BUILD, inputs(grammarNeeds = true, day = it)) }
        assertEquals(4, days.count { it == LearningPractice.GRAMMAR })
    }

    @Test
    fun sinIaNiVozNoSeProponeLoQueNoFunciona() {
        val seen = (0L until 12L).flatMap { day ->
            LearningPath.plan(inputs(ai = false, day = day, grammarNeeds = true), PathProgress()).map { it.practice }
        }.toSet()
        assertEquals(
            setOf(
                LearningPractice.REVIEW, LearningPractice.DICTATION, LearningPractice.NUMBERS,
                LearningPractice.FORMS, LearningPractice.WORD_ORDER, LearningPractice.PRONUNCIATION
            ),
            seen
        )
        // Sin IA ni voz, «Usar» no bloquea el camino
        assertNull(LearningPath.todayPractice(PathStep.USE, inputs(ai = false, speech = false)))
        val progress = PathProgress(done = setOf(PathStep.RECALL, PathStep.LISTEN, PathStep.BUILD))
        assertNull(LearningPath.next(LearningPath.plan(inputs(ai = false, speech = false), progress)))
    }

    @Test
    fun enOtroIdiomaNoHayFormasNiNumeros() {
        val seen = (0L until 12L).flatMap { day -> LearningPath.plan(inputs(german = false, day = day), PathProgress()).map { it.practice } }
        assertEquals(emptyList<LearningPractice>(), seen.filter { it == LearningPractice.FORMS || it == LearningPractice.NUMBERS })
    }

    @Test
    fun unPasoSinMaterialSeSaltaYNoDesplazaUnoHecho() {
        val skipped = PathProgress().withDone(PathStep.RECALL).withSkipped(PathStep.LISTEN)
        assertEquals(PathStep.BUILD, LearningPath.next(LearningPath.plan(inputs(), skipped))?.step)
        assertEquals(skipped, skipped.withSkipped(PathStep.RECALL))
        assertEquals(emptySet<PathStep>(), skipped.withDone(PathStep.LISTEN).skipped)
    }

    @Test
    fun losMinutosSonSoloLosDeLoQueQueda() {
        val minutes = { p: LearningPractice -> if (p == LearningPractice.REVIEW) 4 else 2 }
        assertEquals(10, LearningPath.minutesLeft(LearningPath.plan(inputs(), PathProgress()), minutes))
        val half = PathProgress(done = setOf(PathStep.RECALL, PathStep.LISTEN))
        assertEquals(4, LearningPath.minutesLeft(LearningPath.plan(inputs(), half), minutes))
        assertEquals(10, LearningPath.cardsInRound(12))
        assertEquals(4, LearningPath.cardMinutes(10))
    }
}
