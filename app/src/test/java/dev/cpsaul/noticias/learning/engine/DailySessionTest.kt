package dev.cpsaul.noticias.learning.engine

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Empezar» de la portada de Aprender (1.28.0) y los puntos de la semana. */
class DailySessionTest {

    @Test
    fun loQueQuedoAMediasVaPrimero() {
        assertEquals(SuggestedPractice.DICTATION, DailySession.suggest(3, 2, true, true, 1))
        assertEquals(SuggestedPractice.GRAMMAR, DailySession.suggest(0, 2, false, true, 1))
    }

    @Test
    fun unaFamiliaQueCuestaPideGramatica() {
        assertEquals(SuggestedPractice.GRAMMAR, DailySession.suggest(0, 0, true, true, 7))
    }

    @Test
    fun sinNadaPendienteRotaPorDias() {
        val week = (0L until 3L).map { DailySession.suggest(0, 0, false, true, it) }
        assertEquals(
            listOf(SuggestedPractice.DICTATION, SuggestedPractice.FORMS, SuggestedPractice.WORD_ORDER),
            week
        )
        // Formas es de alemán: en otro idioma solo dictado y ordena la frase
        val other = (0L until 4L).map { DailySession.suggest(0, 0, false, false, it) }.toSet()
        assertEquals(setOf(SuggestedPractice.DICTATION, SuggestedPractice.WORD_ORDER), other)
    }

    @Test
    fun minutosDeTarjetasMasPractica() {
        assertEquals(10, DailySession.cardsInRound(12))
        assertEquals(0, DailySession.cardsInRound(-1))
        // 10 tarjetas ≈ 4 min (20 s cada una) + 2 de dictado
        assertEquals(6, DailySession.minutes(10, 2))
        assertEquals(2, DailySession.minutes(0, 2))
        assertEquals(1, DailySession.minutes(0, 0))
    }

    @Test
    fun puntosDeLaSemana_soloDeLunesAHoy() {
        val zone = ZoneId.of("Europe/Vienna")
        // Jueves 17 de diciembre de 2026
        val now = LocalDate.of(2026, 12, 17).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        fun at(day: Int) = LocalDate.of(2026, 12, day).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val days = WeeklyGoal.activeWeekdays(listOf(at(13), at(14), at(14), at(16)), now, zone)
        // El domingo 13 es de la semana pasada; lunes 14 y miércoles 16 cuentan
        assertEquals(setOf(1, 3), days)
        val activity = LearningStreak.compute(listOf(at(14), at(16)), now, zone)
        assertEquals(4, activity.todayWeekday)
        assertEquals(setOf(1, 3), activity.activeWeekdays)
    }
}
