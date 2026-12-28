package dev.cpsaul.noticias.ui

import android.view.KeyEvent
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.ui.components.AdaptiveLayout
import dev.cpsaul.noticias.ui.components.AppShortcut
import dev.cpsaul.noticias.ui.components.adaptiveLayoutFor
import dev.cpsaul.noticias.ui.components.appShortcutFor
import dev.cpsaul.noticias.ui.components.readerMaxWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reparto de la pantalla según el tamaño de la ventana y atajos de teclado (1.39.0). */
class AdaptiveLayoutTest {

    @Test
    fun phoneKeepsThePillAndOneColumn() {
        assertEquals(AdaptiveLayout.Phone, adaptiveLayoutFor(411, 891))
        assertEquals(AdaptiveLayout.Phone, adaptiveLayoutFor(599, 900))
    }

    @Test
    fun phoneOnItsSideKeepsTheRail() {
        val layout = adaptiveLayoutFor(891, 411)
        assertTrue(layout.useRail)
        assertFalse(layout.topTabs)
        assertEquals(2, layout.newsColumns)
    }

    @Test
    fun theArticleIsWiderOnItsSide() {
        assertEquals(820.dp, readerMaxWidth(1280, 800))
        assertEquals(820.dp, readerMaxWidth(891, 411))
        assertEquals(680.dp, readerMaxWidth(800, 1280))
    }

    @Test
    fun tabletHasItsTabsOnTop() {
        val portrait = adaptiveLayoutFor(800, 1280)
        assertTrue(portrait.topTabs)
        assertFalse(portrait.useRail)
        assertTrue("Las pestañas, bajo el logo", portrait.stackedTopBar)
        assertFalse(portrait.composedFront)
        assertEquals(2, portrait.newsColumns)

        val landscape = adaptiveLayoutFor(1280, 800)
        assertTrue(landscape.topTabs)
        assertFalse("Todo en una fila", landscape.stackedTopBar)
        assertTrue(landscape.composedFront)
        assertEquals(4, landscape.newsColumns)
    }

    @Test
    fun unfoldedPhoneIsASmallTablet() {
        assertEquals(2, adaptiveLayoutFor(673, 841).newsColumns)
        assertFalse(adaptiveLayoutFor(673, 841).learnTwoPane)
        val wide = adaptiveLayoutFor(841, 673)
        assertEquals(3, wide.newsColumns)
        assertTrue(wide.learnTwoPane)
        assertTrue(wide.stackedTopBar)
    }

    @Test
    fun shortcutsNeedTheirExactKeys() {
        assertEquals(AppShortcut.FIND, appShortcutFor(KeyEvent.KEYCODE_F, ctrl = true, shift = false))
        assertNull(appShortcutFor(KeyEvent.KEYCODE_F, ctrl = false, shift = false))
        assertEquals(AppShortcut.PAGE_UP, appShortcutFor(KeyEvent.KEYCODE_SPACE, ctrl = false, shift = true))
        assertNull(appShortcutFor(KeyEvent.KEYCODE_J, ctrl = false, shift = false, meta = true))
    }
}
