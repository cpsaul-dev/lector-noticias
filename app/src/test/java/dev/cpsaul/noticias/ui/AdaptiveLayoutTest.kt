package dev.cpsaul.noticias.ui

import android.view.KeyEvent
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.ui.components.AdaptiveLayout
import dev.cpsaul.noticias.ui.components.AppShortcut
import dev.cpsaul.noticias.ui.components.adaptiveLayoutFor
import dev.cpsaul.noticias.ui.components.appShortcutFor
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
    fun phoneOnItsSideHasRailButNotTwoPanes() {
        val layout = adaptiveLayoutFor(891, 411)
        assertTrue(layout.useRail)
        assertFalse(layout.twoPane)
        assertEquals(2, layout.newsColumns)
    }

    @Test
    fun tabletPortraitHasTwoColumnsAndLandscapeTwoPanes() {
        val portrait = adaptiveLayoutFor(800, 1280)
        assertTrue(portrait.useRail)
        assertFalse(portrait.twoPane)
        assertEquals(2, portrait.newsColumns)

        val landscape = adaptiveLayoutFor(1280, 800)
        assertTrue(landscape.twoPane)
        assertEquals(1, landscape.newsColumns)
        assertEquals(420.dp, landscape.listPaneWidth)
    }

    @Test
    fun theReaderAlwaysGetsMoreRoomThanTheList() {
        for (width in 840..2000 step 10) {
            val layout = adaptiveLayoutFor(width, 800)
            assertTrue("$width", width.dp - 80.dp - layout.listPaneWidth > layout.listPaneWidth)
        }
    }

    @Test
    fun unfoldedPhoneIsOneColumnAndHalfOpenSplitsAtTheFold() {
        assertEquals(1, adaptiveLayoutFor(673, 841).newsColumns)
        assertFalse(adaptiveLayoutFor(673, 841).twoPane)
        val book = adaptiveLayoutFor(673, 841, foldDp = 336.5f)
        assertTrue(book.twoPane)
        assertEquals(256.5f, book.listPaneWidth.value, 0.01f)
    }

    @Test
    fun shortcutsNeedTheirExactKeys() {
        assertEquals(AppShortcut.FIND, appShortcutFor(KeyEvent.KEYCODE_F, ctrl = true, shift = false))
        assertNull(appShortcutFor(KeyEvent.KEYCODE_F, ctrl = false, shift = false))
        assertEquals(AppShortcut.PAGE_UP, appShortcutFor(KeyEvent.KEYCODE_SPACE, ctrl = false, shift = true))
        assertNull(appShortcutFor(KeyEvent.KEYCODE_J, ctrl = false, shift = false, meta = true))
    }
}
