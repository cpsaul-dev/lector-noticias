package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.noticias.learning.engine.SpeechPart
import dev.cpsaul.noticias.learning.engine.VOICE_MODELS
import dev.cpsaul.noticias.learning.engine.Voice
import dev.cpsaul.noticias.learning.engine.VoiceModel
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 2.12.0: la lectura con las voces de Sapere, con un motor y un altavoz de mentira. */
class VoiceReaderTest {
    private val model = VOICE_MODELS.first()
    private val voice = model.voices.first()

    /** 1000 muestras por segundo; cada texto da 4 partes de 100. */
    private inner class FakeEngine(val name: String = "") : Synthesizer {
        override val sampleRate = 1000
        override fun speak(text: String, language: String, voice: Voice, sink: (ShortArray) -> Boolean) {
            made += text
            repeat(4) {
                gate?.await(5, TimeUnit.SECONDS)
                if (text == failing) throw IOException("roto")
                if (!sink(ShortArray(100))) { unwanted += text; return }
            }
        }
        override fun close() { closed += name }
    }

    private inner class FakeOutput : SoundOutput {
        @Volatile override var played = 0L
        override fun setSpeed(speed: Float) { speeds += speed }
        override fun setVolume(volume: Float) = Unit
        override suspend fun write(sound: ShortArray, from: Int, count: Int) {
            delay(2)
            played += count
            total += count
        }
        override fun silence() { silenced = true }
        override fun close() = Unit
    }

    private inner class Recorder : NaturalVoice.Listener {
        val events = CopyOnWriteArrayList<String>()
        val end = CountDownLatch(1)
        override fun onStart(utteranceId: String) { events += "start $utteranceId" }
        override fun onRange(utteranceId: String, start: Int, end: Int) { events += "word $utteranceId $start" }
        override fun onDone(utteranceId: String) { events += "done $utteranceId"; end.countDown() }
        override fun onError(utteranceId: String) { events += "error $utteranceId"; end.countDown() }
        fun await() = assertTrue("no acabó: $events", end.await(10, TimeUnit.SECONDS))
    }

    private val made = CopyOnWriteArrayList<String>()
    private val unwanted = CopyOnWriteArrayList<String>()
    private val closed = CopyOnWriteArrayList<String>()
    private val speeds = CopyOnWriteArrayList<Float>()
    private val broken = CopyOnWriteArrayList<VoiceModel>()
    @Volatile private var total = 0
    @Volatile private var silenced = false
    @Volatile private var failing: String? = null
    @Volatile private var gate: CountDownLatch? = null

    private val reader = VoiceReader(open = { FakeEngine(it.id) }, newOutput = { FakeOutput() }, onBroken = { broken += it })

    @After
    fun tearDown() {
        gate?.countDown()
        reader.stop()
    }

    private fun part(text: String, pause: Long = 0) =
        SpeechPart(text, IntArray(text.length) { it }, IntArray(text.length) { it + 1 }, pause)

    private fun speak(base: String, vararg parts: SpeechPart, next: List<SpeechPart> = emptyList()) = Recorder().also {
        reader.speak(base, parts.toList(), model, voice, 1f, 1f, it, next)
    }

    @Test
    fun leeTodosLosTrozosConSuPausaYAvisaComoLaVozNatural() {
        val heard = speak("a", part("Hola mundo", pause = 200), part("Adiós"))
        heard.await()
        assertEquals("start a#p0", heard.events.first())
        assertEquals("done a#p1", heard.events.last())
        assertTrue(heard.events.any { it == "word a#p0 5" })
        assertTrue(heard.events.any { it == "word a#p1 0" })
        assertEquals(400 + 200 + 400, total)
    }

    @Test
    fun laFraseSiguienteYaEstaHecha() {
        speak("a", part("Una"), next = listOf(part("Dos"))).await()
        speak("b", part("Dos"), next = listOf(part("Tres"))).await()
        assertEquals(1, made.count { it == "Dos" })
    }

    @Test
    fun alSaltarDejaDeHacerLoQueYaNoHaceFalta() {
        gate = CountDownLatch(1)
        val first = speak("a", part("Larga"))
        while ("Larga" !in made) Thread.sleep(5)
        val second = speak("b", part("Otra"))
        gate!!.countDown()
        second.await()
        assertEquals(listOf("Larga"), unwanted.toList())
        assertFalse(first.events.any { it.startsWith("done") || it.startsWith("error") })
    }

    @Test
    fun siFallaAvisaYMarcaElModelo() {
        failing = "Mal"
        val heard = speak("a", part("Mal"))
        heard.await()
        assertEquals(listOf("error a#p0"), heard.events.toList())
        assertEquals(listOf(model), broken.toList())
    }

    @Test
    fun laVelocidadCambiaSinCortarYPararCallaAlMomento() {
        gate = CountDownLatch(1)
        val heard = speak("a", *Array(30) { part("Trozo $it") })
        gate!!.countDown()
        while (heard.events.isEmpty()) Thread.sleep(2)
        reader.setSpeed(1.5f)
        assertTrue(1.5f in speeds)
        assertFalse(silenced)
        reader.stop()
        assertTrue(silenced)
        Thread.sleep(100)
        assertFalse(heard.events.any { it.startsWith("done") })
    }
}
