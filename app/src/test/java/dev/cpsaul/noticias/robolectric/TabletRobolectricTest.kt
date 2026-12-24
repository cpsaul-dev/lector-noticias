package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.READER_PANE_TAG
import dev.cpsaul.noticias.data.local.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Pulse en tablet (1.39.0): carril, columnas, lista y artículo a la vez, giro, teclado y ratón, con la
 * app entera arrancada. Las capturas van a `app/build/capturas-interfaz/` con las del móvil.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = LANDSCAPE)
class TabletRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun title(i: Int) = TITLES.getOrNull(i) ?: "Noticia de Austria número $i"

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            resetViewModelFactory()
            resetSingleton(NewsDatabase::class.java)
            resetSingleton(dev.cpsaul.noticias.learning.data.LearningDatabase::class.java)
            val config = Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            val photo = samplePhoto()
            val now = System.currentTimeMillis()
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                dao.upsertFeed(RobolectricDb.feed().copy(lastSyncedAt = now))
                dao.upsertFeed(RobolectricDb.feed(id = "feed-2", title = "ORF News").copy(lastSyncedAt = now))
                dao.upsertArticles(
                    (0 until ARTICLES).map { i ->
                        val article = RobolectricDb.article(
                            id = "tab-$i",
                            title = title(i),
                            body = body(i),
                            feedId = if (i % 2 == 0) "feed-1" else "feed-2",
                            publishedAt = now - i * 60_000L
                        )
                        if (i % 3 != 2) article.copy(imageLocalPath = photo) else article
                    }
                )
            }
        }

        override fun after() = resetViewModelFactory()
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = context.getString(id)

    private fun tab(id: Int): SemanticsNodeInteraction {
        val matcher = hasContentDescription(text(id)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        await(matcher)
        return compose.onAllNodes(matcher).onFirst()
    }

    private fun await(matcher: SemanticsMatcher) {
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private val inPane = hasAnyAncestor(hasTestTag(READER_PANE_TAG))

    private fun displayed(matcher: SemanticsMatcher): List<SemanticsNodeInteraction> {
        val nodes = compose.onAllNodes(matcher)
        return nodes.fetchSemanticsNodes().indices.map { nodes[it] }.filter { it.isDisplayed() }
    }

    private fun openArticles() {
        tab(R.string.nav_feed).performClick()
        await(hasText(title(1)) and !inPane)
    }

    private fun listRow(i: Int) = displayed(hasText(title(i)) and !inPane).first()

    private fun paneShows(i: Int) = displayed(hasText(title(i)) and inPane).isNotEmpty()

    private fun key(code: Int, meta: Int = 0) {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
            compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
        }
        compose.waitForIdle()
    }

    private fun rotate(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test
    fun landscapeShowsTheListAndTheArticleTogether() {
        openArticles()
        listRow(3).performClick()
        compose.waitForIdle()
        assertTrue("El artículo se abre al lado", paneShows(3))
        assertTrue("La lista sigue a la vista", displayed(hasText(title(1)) and !inPane).isNotEmpty())
        // La abierta queda marcada en la lista, y el panel tiene la barra del lector sin «Volver».
        displayed(hasText(title(3)) and !inPane).first().assertIsSelected()
        assertTrue(displayed(hasContentDescription(text(R.string.reader_display)) and inPane).isNotEmpty())
        assertTrue(displayed(hasContentDescription(text(R.string.action_back))).isEmpty())
    }

    @Test
    fun theSampleArticleIsNotReadUntilTouched() {
        await(hasTestTag(READER_PANE_TAG))
        compose.waitUntil(timeoutMillis = 10_000) { displayed(hasText(BODY_START, substring = true) and inPane).isNotEmpty() }
        val dao = NewsDatabase.getInstance(context).newsDao()
        letTimePass()
        assertEquals(0, runBlocking { dao.getAllArticlesOnce().count { it.isRead } })
        compose.onNode(hasTestTag(READER_PANE_TAG)).performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 10_000) {
            letTimePass()
            runBlocking { dao.getAllArticlesOnce().count { it.isRead } } == 1
        }
    }

    /** «Leído» se escribe casi un segundo después de abrir, con el reloj del sistema y no el de Compose. */
    private fun letTimePass() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        compose.waitForIdle()
    }

    @Test
    fun learnUsesTheWholeWidth() {
        await(hasTestTag(READER_PANE_TAG))
        tab(R.string.nav_learn).performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasTestTag(READER_PANE_TAG)).fetchSemanticsNodes().isEmpty())
        tab(R.string.nav_learn).assertIsSelected()
        tab(R.string.nav_feed).performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(hasTestTag(READER_PANE_TAG)).fetchSemanticsNodes().isNotEmpty())
        tab(R.string.nav_feed).assertIsSelected()
    }

    @Test
    fun turningTheTabletKeepsTheArticleAndTheList() {
        openArticles()
        listRow(2).performClick()
        compose.waitForIdle()
        // Se pasa al siguiente: al girar manda el que lees, no el que abriste.
        key(KeyEvent.KEYCODE_J)
        assertTrue(paneShows(3))

        rotate(PORTRAIT)
        assertTrue("En vertical, a pantalla completa", compose.onAllNodes(hasTestTag(READER_PANE_TAG)).fetchSemanticsNodes().isEmpty())
        assertTrue(displayed(hasContentDescription(text(R.string.action_back))).isNotEmpty())
        assertTrue(displayed(hasText(title(3))).isNotEmpty())

        rotate(LANDSCAPE)
        compose.waitUntil(timeoutMillis = 10_000) { paneShows(3) }
        tab(R.string.nav_feed).assertIsSelected()
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun turningTheTabletKeepsTheListPlace() {
        openArticles()
        val list = displayed(hasScrollToIndexAction() and hasAnyDescendant(hasText(title(1)))).last()
        list.performScrollToIndex(FAR)
        compose.waitForIdle()
        assertTrue(displayed(hasText(title(FAR))).isNotEmpty())
        rotate(LANDSCAPE)
        compose.waitUntil(timeoutMillis = 10_000) { displayed(hasText(title(FAR)) and !inPane).isNotEmpty() }
        rotate(PORTRAIT)
        compose.waitUntil(timeoutMillis = 10_000) { displayed(hasText(title(FAR))).isNotEmpty() }
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitShowsNewsInTwoColumns() {
        openArticles()
        val first = listRow(0).getUnclippedBoundsInRoot()
        val second = listRow(1).getUnclippedBoundsInRoot()
        assertEquals("Misma fila", first.top.value, second.top.value, 1f)
        assertTrue("La segunda, a la derecha", second.left > first.left + 200.dp)
        assertTrue("Filas de lectura cómodas", first.width < 420.dp)
    }

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE)
    fun phoneOnItsSideReadsInOnePane() {
        openArticles()
        assertTrue(compose.onAllNodes(hasTestTag(READER_PANE_TAG)).fetchSemanticsNodes().isEmpty())
        listRow(0).performClick()
        compose.waitForIdle()
        assertTrue(displayed(hasContentDescription(text(R.string.action_back))).isNotEmpty())
    }

    @Test
    fun keyboardMovesAroundTheApp() {
        await(hasTestTag(READER_PANE_TAG))
        key(KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        tab(R.string.nav_feed).assertIsSelected()
        await(hasText(title(1)) and !inPane)
        listRow(0).performClick()
        compose.waitForIdle()
        key(KeyEvent.KEYCODE_J)
        assertTrue(paneShows(1))
        key(KeyEvent.KEYCODE_K)
        assertTrue(paneShows(0))
        key(KeyEvent.KEYCODE_SPACE)
        assertFalse("Espacio baja el artículo", paneShows(0))
        // Con un artículo abierto, Ctrl+F busca en él.
        key(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertTrue(displayed(hasSetTextAction() and inPane).isNotEmpty())
        key(KeyEvent.KEYCODE_ESCAPE)
        assertTrue(displayed(hasSetTextAction() and inPane).isEmpty())
        // Sin nada que cerrar, Escape no cierra la app.
        key(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun rightClickOpensTheArticleMenu() {
        openArticles()
        listRow(1).performMouseInput { rightClick() }
        compose.waitForIdle()
        assertTrue(displayed(hasText(text(R.string.article_mark_read))).isNotEmpty())
        assertFalse("El clic derecho no abre el artículo", paneShows(1))
    }

    @Test
    fun capturesLandscape() = walk("tablet-horizontal-claro")

    @Test
    @Config(qualifiers = "+night")
    fun capturesLandscapeDark() = walk("tablet-horizontal-oscuro")

    @Test
    @Config(qualifiers = PORTRAIT)
    fun capturesPortrait() = walk("tablet-vertical-claro")

    @Test
    @Config(qualifiers = FOLDABLE)
    fun capturesFoldable() = walk("plegable-claro")

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE)
    fun capturesPhoneLandscape() = walk("movil-tumbado-claro")

    private fun walk(mode: String) {
        tab(R.string.nav_briefing)
        // Una noticia cualquiera: Portada decide el orden.
        compose.waitUntil(timeoutMillis = 10_000) { (TITLES + "Noticia de Austria").any { displayed(hasText(it, substring = true)).isNotEmpty() } }
        capture("t1-portada-$mode")
        openArticles()
        listRow(1).performClick()
        capture("t2-articulo-$mode")
        if (compose.onAllNodes(hasTestTag(READER_PANE_TAG)).fetchSemanticsNodes().isEmpty()) {
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            capture("t3-articulos-$mode")
        }
        tab(R.string.nav_learn).performClick()
        capture("t4-aprender-$mode")
        displayed(hasContentDescription(text(R.string.nav_profile))).first().performClick()
        capture("t5-perfil-$mode")
        if (displayed(hasText(text(R.string.nav_settings))).isEmpty()) return // Bajo y sin sitio: hay que bajar.
        displayed(hasText(text(R.string.nav_settings))).first().performClick()
        capture("t6-ajustes-$mode")
    }

    private fun capture(name: String) {
        // Las fotos se leen en otro hilo.
        repeat(3) {
            Thread.sleep(100)
            compose.waitForIdle()
        }
        val bitmap = compose.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        val file = File(File("build/capturas-interfaz").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private fun samplePhoto(): String {
        val bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(46, 90, 120))
        val paint = Paint().apply { color = Color.rgb(214, 228, 238) }
        canvas.drawCircle(480f, 120f, 70f, paint)
        paint.color = Color.rgb(28, 30, 33)
        canvas.drawRect(0f, 300f, 640f, 400f, paint)
        val file = File(context.filesDir, "captura-tablet.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // La primera lectura de una foto prepara la parte nativa de Robolectric. Con lista y artículo a la vez
        // podían hacerla dos hilos a la vez y la máquina de tests se cerraba (JniConstants) en 4 de 9 pasadas.
        checkNotNull(android.graphics.BitmapFactory.decodeFile(file.absolutePath))
        return file.absolutePath
    }

    private fun resetSingleton(type: Class<*>) {
        runCatching { type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }
    }

    /** La fábrica estática guarda la aplicación del primer test (ver CaminoAprenderRobolectricTest). */
    private fun resetViewModelFactory() {
        runCatching {
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java
                .getDeclaredField("_instance").apply { isAccessible = true }.set(null, null)
        }
    }

    private companion object {
        const val ARTICLES = 80
        const val FAR = 40
        const val BODY_START = "Die Meldung im Überblick:"

        /** Entradillas distintas: con la misma, Portada las juntaba todas como un solo suceso. */
        val LEADS = listOf(
            "Regierung, Finanzminister und Koalition präsentieren Entlastungen, Defizit und Schuldenbremse.",
            "Linie U5, Tunnel und Bagger: Wiener Linien starten Arbeiten am Matzleinsdorfer Platz.",
            "Pflegekräfte, Heime und Gewerkschaft fordern höhere Löhne sowie schnellere Anerkennung von Diplomen.",
            "Statistik Austria meldet billigere Energie, während Lebensmittel und Mieten teurer bleiben.",
            "Steirische Hauptstadt lockt samstags mit Gratistickets für Straßenbahn und Autobus.",
            "Glaziologen vermessen Schmelzwasser am Großglockner und warnen vor Felsstürzen."
        )
        val TITLES = listOf(
            "Österreich einigt sich auf neues Budget für 2027",
            "Wien baut drei neue U-Bahn-Stationen bis 2030",
            "Nationalrat debattiert über die Reform der Pflege und neue Regeln für Pflegekräfte aus dem Ausland",
            "Inflation sinkt im November auf 2,1 Prozent",
            "Graz testet kostenlosen Nahverkehr am Wochenende",
            "Forscher finden neue Gletscherseen in den Alpen"
        )
        fun body(i: Int) = buildString {
            val lead = LEADS.getOrNull(i) ?: "Region$i, Ort$i, Bezirk$i und Gemeinde$i melden Neues."
            append("$BODY_START $lead\n\n## Was sich ändert\n\n")
            repeat(12) {
                append("Familien sollen ab Jänner mehr Geld bekommen. Gleichzeitig steigen die Investitionen in die Bahn, ")
                append("und die Länder bekommen mehr Spielraum bei den Schulen, sagte die Ministerin am Abend in Wien.\n\n")
            }
            append("> „Wir sparen, ohne bei der Bildung zu kürzen“, sagte der Finanzminister.\n\n")
            append("Die Opposition kritisiert, dass die Schulden weiter steigen.")
        }
    }
}

private const val LANDSCAPE = "w1280dp-h800dp-land-xhdpi"
private const val PORTRAIT = "w800dp-h1280dp-port-xhdpi"
private const val FOLDABLE = "w841dp-h673dp-land-xhdpi"
private const val PHONE_LANDSCAPE = "w891dp-h411dp-land-xhdpi"
