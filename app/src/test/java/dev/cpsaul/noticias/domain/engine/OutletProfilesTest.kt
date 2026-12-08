package dev.cpsaul.noticias.domain.engine

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0.a de la guía de verificación: la orientación de un medio solo sale de fuentes externas,
 * citables y fechadas (V9.1, V9.4, V6.1, V6.4, V6.7).
 */
class OutletProfilesTest {

    private val asset = File("src/main/assets/${OutletProfiles.ASSET_PATH}")
    private val profiles = OutletProfiles.parse(asset.readText())

    /** V9.4: cada medición del archivo tiene fuente, año, método y enlace; si no, rompe el build. */
    @Test
    fun everyMeasurementHasSourceYearMethodAndLink() {
        val raw = JSONObject(asset.readText()).getJSONArray("medios")
        var count = 0
        for (i in 0 until raw.length()) {
            val list = raw.getJSONObject(i).optJSONArray("mediciones") ?: continue
            for (j in 0 until list.length()) {
                val m = list.getJSONObject(j)
                listOf("es", "en", "metodo_es", "metodo_en", "fuente_nombre", "fuente", "consultado").forEach { key ->
                    assertTrue("medición $i/$j sin $key", m.optString(key).isNotBlank())
                }
                assertTrue(m.getString("fuente").startsWith("https://"))
                assertTrue(m.getInt("anio") in 1990..2100)
                count++
            }
        }
        assertEquals("todas las mediciones del archivo se leen", count, profiles.sumOf { it.measurements.size })
    }

    @Test
    fun everyFactAndDeclaredLineHasALink() {
        profiles.forEach { p ->
            p.facts.forEach { assertTrue("${p.name}: hecho sin enlace", it.sourceUrl.startsWith("https://")) }
            p.declaredLine?.let { assertTrue("${p.name}: línea sin enlace", it.sourceUrl.startsWith("https://")) }
        }
    }

    /** V9.1: la ficha de medios no depende de la IA. */
    @Test
    fun profilesDoNotDependOnTheAi() {
        listOf(
            "src/main/java/dev/cpsaul/noticias/domain/engine/OutletProfiles.kt",
            "src/main/java/dev/cpsaul/noticias/ui/components/OutletProfileCard.kt"
        ).forEach { path ->
            val source = File(path).readText()
            assertFalse("$path usa la IA", source.contains("dev.cpsaul.noticias.ai."))
            assertFalse("$path usa la IA", source.contains("AIHubConnector"))
        }
    }

    /** La hoja para periodistas no se queda vieja: cada medio con ficha sale en ella, en los dos idiomas. */
    @Test
    fun methodologySheetListsEveryProfiledOutlet() {
        listOf("../METODOLOGIA.md", "../METHODOLOGY.md").forEach { path ->
            val sheet = File(path).readText()
            profiles.forEach { p -> assertTrue("$path no menciona ${p.name}", sheet.contains(p.name)) }
            assertTrue("$path sin licencia", sheet.contains("CC BY 4.0"))
        }
    }

    @Test
    fun measurementWithoutSourceIsIgnored() {
        val json = """{"medios": [{"dominios": ["x.es"], "nombre": "X", "mediciones": [
            {"es": "Centro-izquierda", "metodo_es": "IA", "fuente_nombre": "", "anio": 2026, "fuente": "https://x"},
            {"es": "Centro", "metodo_es": "Encuesta", "fuente_nombre": "Pew", "anio": 2017, "fuente": ""}
        ]}]}"""
        val p = OutletProfiles.parse(json).single()
        assertTrue(p.measurements.isEmpty())
        assertTrue(p.isEmpty)
    }

    @Test
    fun lookupByUrlAndSubdomain() {
        assertNotNull(OutletProfiles.forUrl(profiles, "https://orf.at/stories/123"))
        assertNotNull(OutletProfiles.forUrl(profiles, "https://www.rtve.es/noticias/x"))
        assertNotNull(OutletProfiles.forUrl(profiles, "https://api2.rtve.es/x"))
        assertNull(OutletProfiles.forUrl(profiles, "https://ejemplo.com/a"))
    }

    @Test
    fun oldMeasurementsAreFlagged() {
        val m = profiles.flatMap { it.measurements }.first()
        assertTrue(OutletProfiles.isOld(m, m.year + OutletProfiles.OLD_AFTER_YEARS + 1))
        assertFalse(OutletProfiles.isOld(m, m.year))
    }
}
