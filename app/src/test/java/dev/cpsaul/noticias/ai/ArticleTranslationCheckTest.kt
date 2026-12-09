package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.12.5 (Saúl, 9 de diciembre: «la traducción solo traduce el título»). El comprobador de P0 rechazaba
 * traducciones fieles (una hora «9:00» por «9 Uhr», «También Austria» por «Auch Österreich») y un solo
 * fallo dejaba en el original todo un bloque de hasta 1.500 caracteres: en muchos artículos solo quedaba
 * traducido el titular. Estos tests fallan si vuelve a pasar, y siguen cazando lo que inventa.
 */
class ArticleTranslationCheckTest {

    private fun problems(original: String, translation: String) =
        GroundingChecker.translationProblems(original, translation, "es")

    private val article = """Die Regierung aus ÖVP, SPÖ und NEOS hat sich am Dienstag auf ein Budget für 2026 geeinigt. Finanzminister Markus Marterbauer (SPÖ) sprach im Pressefoyer nach dem Ministerrat von einem „harten, aber fairen“ Paket. Insgesamt sollen 6,4 Milliarden Euro eingespart werden.

Kritik kam umgehend von der Opposition. FPÖ-Chef Herbert Kickl warf der Regierung vor, die Bevölkerung zu belasten. Auch Österreich insgesamt sei betroffen, sagte Klubobfrau Leonore Gewessler.

Besonders betroffen sind die Pensionistinnen und Pensionisten. Die Pensionen werden 2026 um 2,25 Prozent erhöht, das liegt unter der Inflationsrate. Die Seniorenvertreter kündigten Widerstand an.

Der Nationalrat soll das Budget Mitte Dezember beschließen. Die Sitzung beginnt am 16. Dezember um 9 Uhr."""

    private val faithful = """El Gobierno de ÖVP, SPÖ y NEOS acordó el martes un presupuesto para 2026. El ministro de Finanzas, Markus Marterbauer (SPÖ), habló en la rueda de prensa tras el Consejo de Ministros de un paquete «duro, pero justo». En total se ahorrarán 6.400 millones de euros.

La oposición criticó el acuerdo de inmediato. El líder del FPÖ, Herbert Kickl, acusó al Gobierno de cargar a la población. También Austria en su conjunto se ve afectada, dijo la jefa del grupo parlamentario, Leonore Gewessler.

Los más afectados son los pensionistas. Las pensiones subirán en 2026 un 2,25 por ciento, por debajo de la tasa de inflación. Los representantes de los mayores anunciaron resistencia.

El Consejo Nacional aprobará el presupuesto a mediados de diciembre. La sesión comienza el 16 de diciembre a las 9:00 horas."""

    @Test
    fun traduccionFielDeUnArticuloEntero_pasa() {
        val blocks = ArticleTranslationBlocks.split(article)
        assertEquals(1, blocks.size)
        assertEquals(emptySet<String>(), problems(article, faithful))
        val checked = ArticleTranslationBlocks.check(article, faithful, ::problems)
        assertEquals(0, checked.keptOriginal)
        assertEquals(faithful, checked.text)
    }

    @Test
    fun horasEnOtroFormato_noSonCifrasNuevas() {
        assertTrue(GroundingChecker.sameNumbers("Die Sitzung beginnt um 9 Uhr.", "La sesión empieza a las 9:00."))
        assertTrue(GroundingChecker.sameNumbers("Die Sitzung beginnt um 14 Uhr.", "La sesión empieza a las 14 horas."))
        assertTrue(GroundingChecker.sameNumbers("Beginn um 9.30 Uhr.", "Empieza a las 9:30."))
        assertTrue(GroundingChecker.sameNumbers("Zwischen 8 und 10 Uhr.", "Entre las 8:00 y las 10:00."))
        assertTrue(GroundingChecker.sameNumbers("The meeting starts at 09:00.", "La reunión empieza a las 9 horas."))
        // Cambiar la hora sigue cazándose, y un decimal sigue siendo un decimal.
        assertFalse(GroundingChecker.sameNumbers("Die Sitzung beginnt um 14 Uhr.", "La sesión empieza a las 15:00."))
        assertFalse(GroundingChecker.sameNumbers("Beginn um 9.30 Uhr.", "Empieza a las 9:45."))
        assertTrue(GroundingChecker.sameNumbers("Das Defizit sinkt auf 4.5 Prozent.", "El déficit baja al 4,5 por ciento."))
    }

    @Test
    fun palabraQueAbreFrase_conLugarTraducido_noEsUnNombreNuevo() {
        assertEquals(emptySet<String>(), problems("Auch Österreich ist betroffen.", "También Austria se ve afectada."))
        assertEquals(emptySet<String>(), problems("Indes protestierte Wien.", "Mientras tanto, Viena protestó."))
        assertEquals(emptySet<String>(), problems("Der Schweizer Nationalrat stimmte zu.", "El Consejo Nacional Suizo aprobó."))
        // Un nombre inventado al principio de la frase sigue cazándose.
        assertTrue(problems("Der Minister sprach.", "Klaus Berger habló.").isNotEmpty())
        assertTrue(problems("Der Minister sprach.", "Ministro Klaus Berger habló.").isNotEmpty())
    }

    @Test
    fun unParrafoQueFalla_noArrastraAlBloqueEntero() {
        val source = "Erster Absatz über die Regierung.\n\nDie Sitzung beginnt um 14 Uhr.\n\nDritter Absatz."
        val translation = "Primer párrafo sobre el Gobierno.\n\nLa sesión empieza a las 15:00.\n\nTercer párrafo."
        val checked = ArticleTranslationBlocks.check(source, translation, ::problems)
        assertEquals(1, checked.keptOriginal)
        assertEquals(
            "Primer párrafo sobre el Gobierno.\n\nDie Sitzung beginnt um 14 Uhr.\n\nTercer párrafo.",
            checked.text
        )
    }

    @Test
    fun siLosParrafosNoCasan_elBloqueSeQuedaEnElOriginal() {
        val source = "Eins: 14 Uhr.\n\nZwei."
        val translation = "Uno a las 15:00 y dos, todo junto."
        val checked = ArticleTranslationBlocks.check(source, translation, ::problems)
        assertEquals(source, checked.text)
        assertEquals(2, checked.keptOriginal)
    }
}
