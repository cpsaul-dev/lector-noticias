package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.data.local.ImageDiskCache
import dev.cpsaul.noticias.data.local.OutletIcons
import dev.cpsaul.noticias.data.local.SavedArchiveFeed
import dev.cpsaul.noticias.data.remote.OutletIconFetcher
import dev.cpsaul.noticias.ui.components.ArticleSourceRow
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Collections

/** 1.40.0: icono y nombre del medio en las tarjetas; se baja de su web y sirve sin conexión. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
class IconosMediosRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RobolectricDb.context()
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var online = true
    private var pages: Map<String, ByteArray> = emptyMap()

    private val fetcher = OutletIconFetcher(
        OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            requests += url
            if (!online) throw IOException("sin red")
            val body = pages[url]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 404 else 200).message("-")
                .body((body ?: ByteArray(0)).toResponseBody("application/octet-stream".toMediaType())).build()
        }.build()
    )

    private val feed = RobolectricDb.feed(id = "orf", title = "ORF")
    private val urls = mapOf("orf" to listOf("https://news.orf.example/1", "https://news.orf.example/2"))

    @Before
    fun setUp() = OutletIcons.resetForTests()

    @After
    fun tearDown() = OutletIcons.resetForTests()

    private fun png(w: Int, h: Int, draw: (Canvas) -> Unit): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(b))
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun solid(color: Int, side: Int = 180) = png(side, side) { it.drawColor(color) }

    private fun refresh(now: Long = 1_000L) = runBlocking { OutletIcons.refresh(context, listOf(feed), urls, fetcher, now) }

    @Test
    fun elIconoSeGuardaEnDiscoYSaleSinRedAlVolverAAbrir() {
        pages = mapOf(
            "https://news.orf.example/" to """<link rel="apple-touch-icon" href="/t.png">""".toByteArray(),
            "https://news.orf.example/t.png" to solid(Color.RED)
        )
        refresh()
        assertNotNull(OutletIcons.ofFeed("orf").value)
        val before = requests.size
        refresh(now = 2_000L)
        assertEquals("ya guardado: no se vuelve a pedir", before, requests.size)

        // Vaciar la caché de fotos no toca los iconos.
        ImageDiskCache(File(context.filesDir, "article_images")).clear()
        OutletIcons.resetForTests()
        online = false
        assertNull(OutletIcons.ofFeed("orf").value)
        OutletIcons.load(context)
        val icon = OutletIcons.ofFeed("orf").value!!.asAndroidBitmap()
        assertEquals(OutletIcons.SIDE_PX, icon.width)
        assertEquals(Color.RED, icon.getPixel(48, 48))
        // Un guardado cuya fuente se borró lo encuentra por su web.
        assertNotNull(OutletIcons.ofHost("news.orf.example").value)
    }

    @Test
    fun siSoloEstaEnElManifiestoTambienSeEncuentra() {
        pages = mapOf(
            "https://news.orf.example/" to """<link rel="manifest" href="/manifest.json">""".toByteArray(),
            "https://news.orf.example/manifest.json" to
                """{"icons":[{"src":"/s.svg","sizes":"any"},{"src":"/48.png","sizes":"48x48"},{"src":"/i/192.png","sizes":"192x192"}]}""".toByteArray(),
            "https://news.orf.example/i/192.png" to solid(Color.GREEN)
        )
        refresh()
        assertEquals(Color.GREEN, OutletIcons.ofFeed("orf").value!!.asAndroidBitmap().getPixel(48, 48))
    }

    @Test
    fun sinRedSeReintentaProntoYSinIconoAlaSemana() {
        online = false
        refresh(now = 0L)
        val first = requests.size
        refresh(now = 60_000L)
        assertEquals(first, requests.size)
        online = true
        refresh(now = 2 * 3_600_000L)
        val second = requests.size
        assertTrue(second > first)
        refresh(now = 3 * 24 * 3_600_000L)
        assertEquals(second, requests.size)
        refresh(now = 9 * 24 * 3_600_000L)
        assertTrue(requests.size > second)
        assertNull(OutletIcons.ofFeed("orf").value)
    }

    @Test
    fun unLogoSueltoVaSobreFondoQueContraste() {
        fun dot(color: Int) = png(180, 180) { it.drawCircle(90f, 90f, 60f, Paint().apply { this.color = color }) }
        val black = OutletIcons.normalize(dot(Color.BLACK))!!
        assertEquals(Color.WHITE, black.getPixel(2, 2))
        assertEquals(Color.BLACK, black.getPixel(48, 48))
        val white = OutletIcons.normalize(dot(Color.WHITE))!!
        assertTrue(Color.luminance(white.getPixel(2, 2)) < 0.05f)
        assertEquals(Color.WHITE, white.getPixel(48, 48))
        // Un logotipo alargado, uno diminuto o algo que no es imagen no sirven de icono.
        assertNull(OutletIcons.sideOf(png(300, 60) { it.drawColor(Color.RED) }))
        assertNull(OutletIcons.sideOf(solid(Color.RED, side = 16)))
        assertNull(OutletIcons.sideOf("<html>".toByteArray()))
    }

    @Test
    fun unIconoNuevoSoloRepintaLasTarjetasDeSuMedio() {
        OutletIcons.load(context)
        var orf = 0
        var other = 0
        compose.setContent {
            PulsoTheme {
                Column {
                    val a = OutletIcons.ofFeed("orf")
                    val b = OutletIcons.ofFeed("otro")
                    Reader { a.value; SideEffect { orf++ } }
                    Reader { b.value; SideEffect { other++ } }
                }
            }
        }
        compose.waitForIdle()
        pages = mapOf("https://news.orf.example/favicon.ico" to solid(Color.BLUE))
        refresh()
        compose.waitForIdle()
        assertEquals(2, orf)
        assertEquals(1, other)
    }

    @androidx.compose.runtime.Composable
    private fun Reader(content: @androidx.compose.runtime.Composable () -> Unit) = content()

    @Test
    fun siempreUnaLineaTambienConLetraMuyGrande() {
        OutletIcons.load(context)
        val now = System.currentTimeMillis()
        val article = RobolectricDb.article(id = "a", title = "t", body = "b", feedId = "x", publishedAt = now - 3 * 3_600_000L)
        val longName = "MeinBezirk Österreich Politik und Gemeinden aus allen Bundesländern"
        compose.setContent {
            PulsoTheme {
                val d = LocalDensity.current
                Column(Modifier.width(230.dp)) {
                    ArticleSourceRow(article, longName, Modifier.fillMaxWidth(), kindLabel = "Opinion")
                    CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                        ArticleSourceRow(article, "Falter", Modifier.fillMaxWidth(), kindLabel = "Opinion")
                    }
                    ArticleSourceRow(article.copy(feedId = SavedArchiveFeed.ID), "Kurier")
                }
            }
        }
        // El nombre largo se corta; la antigüedad se ve entera y en la misma línea.
        val name = compose.onNodeWithText(longName).getUnclippedBoundsInRoot()
        assertTrue(name.height < 24.dp)
        assertTrue(name.width > 100.dp)
        val bigName = compose.onNodeWithText("Falter").getUnclippedBoundsInRoot()
        assertTrue("una línea a tamaño doble", bigName.height < 48.dp)
        assertTrue("el nombre no desaparece", bigName.width > 60.dp)
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "07-fila-medio.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
