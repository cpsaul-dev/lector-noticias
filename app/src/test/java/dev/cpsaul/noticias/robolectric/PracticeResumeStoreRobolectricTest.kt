package dev.cpsaul.noticias.robolectric

import androidx.test.core.app.ApplicationProvider
import dev.cpsaul.noticias.learning.data.PausedPractice
import dev.cpsaul.noticias.learning.data.PracticeResumeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** «Seguir donde lo dejaste» guardado en disco: sobrevive a que el sistema cierre la app. */
@RunWith(RobolectricTestRunner::class)
class PracticeResumeStoreRobolectricTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun sameDayAndLanguage_isResumed_evenWithANewStore() {
        PracticeResumeStore(context).save(PracticeResumeStore.DICTATION, PausedPractice(day = 100, lang = "de", seed = 42, index = 3, size = 10))
        // Otra instancia = la app vuelta a abrir
        val loaded = PracticeResumeStore(context).load(PracticeResumeStore.DICTATION, day = 100, lang = "de")
        assertEquals(42L, loaded!!.seed)
        assertEquals(3, loaded.index)
        assertEquals(7, loaded.left)
    }

    @Test
    fun anotherDay_otherLanguage_orFinished_isNotResumed() {
        val store = PracticeResumeStore(context)
        store.save(PracticeResumeStore.GRAMMAR, PausedPractice(day = 100, lang = "de", seed = 1, index = 2, size = 5))
        assertNull(store.load(PracticeResumeStore.GRAMMAR, day = 101, lang = "de"))
        assertNull(store.load(PracticeResumeStore.GRAMMAR, day = 100, lang = "fr"))
        store.save(PracticeResumeStore.GRAMMAR, PausedPractice(day = 100, lang = "de", seed = 1, index = 5, size = 5))
        assertNull(store.load(PracticeResumeStore.GRAMMAR, day = 100, lang = "de"))
    }

    @Test
    fun clear_forgetsIt_andKindsAreSeparate() {
        val store = PracticeResumeStore(context)
        store.save(PracticeResumeStore.DICTATION, PausedPractice(day = 100, lang = "de", seed = 1, index = 1, size = 5))
        store.save(PracticeResumeStore.GRAMMAR, PausedPractice(day = 100, lang = "de", seed = 2, index = 1, size = 5))
        store.clear(PracticeResumeStore.DICTATION)
        assertNull(store.load(PracticeResumeStore.DICTATION, day = 100, lang = "de"))
        assertEquals(2L, store.load(PracticeResumeStore.GRAMMAR, day = 100, lang = "de")!!.seed)
    }
}
