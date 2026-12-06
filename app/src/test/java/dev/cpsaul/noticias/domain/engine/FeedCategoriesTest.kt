package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedCategoriesTest {

    @Test
    fun resolve_limpiaYReusaLaExistenteSinMirarMayusculas() {
        val existing = listOf("Austria", "Tecnología")
        assertEquals("Austria", FeedCategories.resolve("  austria ", existing))
        assertEquals("Ciencia y salud", FeedCategories.resolve(" Ciencia   y salud", existing))
        assertEquals(FeedCategories.DEFAULT, FeedCategories.resolve("   ", existing))
    }

    @Test
    fun ordered_siguePrimeroElOrdenGuardadoYLuegoElAlfabetico() {
        val cats = listOf("Tecnología", "Actualidad", "Austria", "Ciencia", "Austria")
        assertEquals(
            listOf("Austria", "Tecnología", "Actualidad", "Ciencia"),
            FeedCategories.ordered(cats, listOf("Austria", "Borrada", "Tecnología"))
        )
    }

    @Test
    fun moved_subeYBajaSinSalirseDeLosBordes() {
        val visible = listOf("A", "B", "C")
        assertEquals(listOf("B", "A", "C"), FeedCategories.moved(visible, "B", -1))
        assertEquals(listOf("A", "C", "B"), FeedCategories.moved(visible, "B", 1))
        assertEquals(visible, FeedCategories.moved(visible, "A", -1))
        assertEquals(visible, FeedCategories.moved(visible, "C", 1))
        assertEquals(visible, FeedCategories.moved(visible, "X", 1))
    }

    @Test
    fun renamed_conservaElSitioOJuntaConLaExistente() {
        assertEquals(listOf("A", "Nuevo", "C"), FeedCategories.renamed(listOf("A", "B", "C"), "B", "Nuevo"))
        assertEquals(listOf("A", "C"), FeedCategories.renamed(listOf("A", "B", "C"), "B", "C"))
    }
}
