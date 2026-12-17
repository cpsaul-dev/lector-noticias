package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.data.local.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Tamaño del texto al leer: se guarda, se recupera y no se sale de los límites. */
@RunWith(AndroidJUnit4::class)
class ReaderTextSizeRobolectricTest {

    @Test
    fun defaultIsTheSystemSize() {
        assertEquals(1f, AppPreferences(RobolectricDb.context()).state.value.readerTextScale, 0.001f)
    }

    @Test
    fun chosenSizeSurvivesARestart() {
        AppPreferences(RobolectricDb.context()).setReaderTextScale(1.15f)
        assertEquals(1.15f, AppPreferences(RobolectricDb.context()).state.value.readerTextScale, 0.001f)
    }

    @Test
    fun sizeStaysWithinLimits() {
        val prefs = AppPreferences(RobolectricDb.context())
        prefs.setReaderTextScale(3f)
        assertEquals(AppPreferences.READER_TEXT_SCALE_MAX, prefs.state.value.readerTextScale, 0.001f)
        prefs.setReaderTextScale(0.2f)
        assertEquals(AppPreferences.READER_TEXT_SCALE_MIN, prefs.state.value.readerTextScale, 0.001f)
    }

    @Test
    fun continuousListeningIsOnByDefaultAndRemembered() {
        assertEquals(true, AppPreferences(RobolectricDb.context()).state.value.continuousListening)
        AppPreferences(RobolectricDb.context()).setContinuousListening(false)
        assertEquals(false, AppPreferences(RobolectricDb.context()).state.value.continuousListening)
    }
}
