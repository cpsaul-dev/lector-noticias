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
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.ui.components.HEADER_BRAND_TAG
import dev.cpsaul.noticias.ui.components.HEADER_PROFILE_TAG
import dev.cpsaul.noticias.ui.components.TOP_TABS_TAG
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
 * Pulse en tablet (1.41.0): fila de pestañas arriba, tarjetas con foto, giro, teclado y ratón, con la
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
                dao.upsertFeed(RobolectricDb.feed().copy(lastSyncedAt = now, category = POLITICS))
                dao.upsertFeed(RobolectricDb.feed(id = "feed-2", title = "ORF News").copy(lastSyncedAt = now, category = ECONOMY))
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
        // El carril del móvil tumbado se busca por su descripción; la fila de la tablet, por su texto.
        val matcher = (hasContentDescription(text(id)) or hasText(text(id))) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        await(matcher)
        return compose.onAllNodes(matcher).onFirst()
    }

    /** Una pestaña de la fila de arriba. */
    private fun topTab(label: String): SemanticsNodeInteraction {
        val matcher = hasText(label) and hasAnyAncestor(hasTestTag(TOP_TABS_TAG))
        await(matcher)
        return compose.onNode(matcher)
    }

    private fun await(matcher: SemanticsMatcher) {
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun displayed(matcher: SemanticsMatcher): List<SemanticsNodeInteraction> {
        val nodes = compose.onAllNodes(matcher)
        return nodes.fetchSemanticsNodes().indices.map { nodes[it] }.filter { it.isDisplayed() }
    }

    private val hasTopTabs get() = compose.onAllNodes(hasTestTag(TOP_TABS_TAG)).fetchSemanticsNodes().isNotEmpty()

    private fun openArticles() {
        if (hasTopTabs) topTab(text(R.string.feed_all_categories)).performClick() else tab(R.string.nav_feed).performClick()
        compose.waitUntil(timeoutMillis = 10_000) { shows(1) }
        compose.waitForIdle()
    }

    private fun row(i: Int) = displayed(hasText(title(i))).first()

    private fun shows(i: Int) = displayed(hasText(title(i))).isNotEmpty()

    private val inReader get() = displayed(hasContentDescription(text(R.string.action_back))).isNotEmpty()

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
    fun theTopRowHasEveryCategoryAndNoArticlesTab() {
        topTab(text(R.string.nav_briefing)).assertIsSelected()
        topTab(text(R.string.feed_all_categories))
        topTab(POLITICS)
        topTab(ECONOMY)
        topTab(text(R.string.nav_learn))
        assertTrue(displayed(hasText(text(R.string.nav_feed))).isEmpty())
        val brand = compose.onNode(hasTestTag(HEADER_BRAND_TAG)).getUnclippedBoundsInRoot()
        val tabs = compose.onNode(hasTestTag(TOP_TABS_TAG)).getUnclippedBoundsInRoot()
        assertTrue("Al lado del logo", tabs.left > brand.right && tabs.top < brand.bottom)
        val profile = compose.onAllNodes(hasTestTag(HEADER_PROFILE_TAG))[0].getUnclippedBoundsInRoot()
        assertTrue("Perfil, pegado al margen derecho", profile.right > 1230.dp)
    }

    @Test
    fun theTopRowStaysStillWhenChangingTabs() {
        val labels = listOf(
            text(R.string.nav_briefing), text(R.string.feed_all_categories), POLITICS, ECONOMY, text(R.string.nav_learn)
        )
        val listen = hasContentDescription(text(R.string.podcast_listen))
        fun positions() = labels.map { topTab(it).getUnclippedBoundsInRoot() } +
            compose.onNode(hasTestTag(HEADER_BRAND_TAG)).getUnclippedBoundsInRoot()
        labels.forEach { topTab(it) }
        assertTrue("En Portada se puede escuchar", displayed(listen).isNotEmpty())
        val before = positions()
        (labels.drop(1) + labels.first()).forEach { label ->
            topTab(label).performClick()
            compose.waitForIdle()
            topTab(label).assertIsSelected()
            assertEquals("Nada se mueve al pasar a $label", before, positions())
            assertEquals("Escuchar, menos en Aprender", label != text(R.string.nav_learn), displayed(listen).isNotEmpty())
        }
    }

    @Test
    fun aCategoryOpensFromAnyTabWithOnlyItsNews() {
        topTab(ECONOMY).performClick()
        compose.waitUntil(timeoutMillis = 10_000) { shows(1) }
        compose.waitForIdle()
        topTab(ECONOMY).assertIsSelected()
        assertFalse("La 0 es de Política", shows(0))

        topTab(POLITICS).performClick()
        compose.waitUntil(timeoutMillis = 10_000) { shows(0) }
        compose.waitForIdle()
        topTab(POLITICS).assertIsSelected()

        // Desde Aprender, con otra categoría recordada, se entra directamente en la que tocas.
        topTab(text(R.string.nav_learn)).performClick()
        compose.waitForIdle()
        topTab(text(R.string.nav_learn)).assertIsSelected()
        topTab(ECONOMY).performClick()
        compose.waitUntil(timeoutMillis = 10_000) { shows(1) }
        compose.waitForIdle()
        topTab(ECONOMY).assertIsSelected()
        assertFalse(shows(0))
    }

    @Test
    fun theArticleOpensFullScreenWithTheTextCentred() {
        openArticles()
        row(3).performClick()
        compose.waitForIdle()
        assertTrue(inReader)
        assertFalse("La lista no queda al lado", shows(1))
        val title = row(3).getUnclippedBoundsInRoot()
        // Columna de 820 dp en el centro de 1280, con 20 dp de margen dentro.
        assertEquals(230f + 20f, title.left.value, 1f)
        assertTrue(title.right <= 1030.dp)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(shows(1))
        topTab(text(R.string.feed_all_categories)).assertIsSelected()
    }

    @Test
    fun turningTheTabletKeepsTheArticleAndTheTab() {
        openArticles()
        row(2).performClick()
        compose.waitForIdle()
        // Se pasa al siguiente: al girar manda el que lees, no el que abriste.
        key(KeyEvent.KEYCODE_J)
        assertTrue(shows(3))
        rotate(PORTRAIT)
        compose.waitUntil(timeoutMillis = 10_000) { shows(3) }
        assertTrue(inReader)
        rotate(LANDSCAPE)
        compose.waitUntil(timeoutMillis = 10_000) { shows(3) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        topTab(text(R.string.feed_all_categories)).assertIsSelected()
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun turningTheTabletKeepsTheListPlace() {
        openArticles()
        val list = displayed(hasScrollToIndexAction() and hasAnyDescendant(hasText(title(1)))).last()
        list.performScrollToIndex(FAR)
        compose.waitForIdle()
        assertTrue(shows(FAR))
        rotate(LANDSCAPE)
        compose.waitUntil(timeoutMillis = 10_000) { shows(FAR) }
        rotate(PORTRAIT)
        compose.waitUntil(timeoutMillis = 10_000) { shows(FAR) }
    }

    @Test
    fun allNewsOpensWithOneStoryOnTwoColumns() {
        openArticles()
        val first = row(0).getUnclippedBoundsInRoot()
        val second = row(1).getUnclippedBoundsInRoot()
        assertEquals("Misma fila", first.top.value, second.top.value, 1f)
        assertTrue("La primera ocupa el doble", first.width > second.width * 1.9f)
    }

    @Test
    @Config(qualifiers = PORTRAIT)
    fun portraitShowsTheLeadAloneAndTwoColumnsBelow() {
        val tabs = compose.onNode(hasTestTag(TOP_TABS_TAG)).getUnclippedBoundsInRoot()
        assertTrue("Bajo el logo", tabs.top >= compose.onNode(hasTestTag(HEADER_BRAND_TAG)).getUnclippedBoundsInRoot().bottom)
        openArticles()
        assertTrue(row(0).getUnclippedBoundsInRoot().width > 700.dp)
        val second = row(1).getUnclippedBoundsInRoot()
        val third = row(2).getUnclippedBoundsInRoot()
        assertEquals("Misma fila", second.top.value, third.top.value, 1f)
        assertTrue("A la derecha", third.left > second.left + 300.dp)
    }

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE)
    fun phoneOnItsSideKeepsTheRail() {
        openArticles()
        assertFalse(hasTopTabs)
        row(0).performClick()
        compose.waitForIdle()
        assertTrue(inReader)
    }

    @Test
    fun keyboardMovesAroundTheApp() {
        topTab(text(R.string.nav_briefing))
        key(KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        compose.waitUntil(timeoutMillis = 10_000) { shows(1) }
        compose.waitForIdle()
        topTab(text(R.string.feed_all_categories)).assertIsSelected()
        row(0).performClick()
        compose.waitForIdle()
        key(KeyEvent.KEYCODE_J)
        assertTrue(shows(1))
        key(KeyEvent.KEYCODE_K)
        assertTrue(shows(0))
        key(KeyEvent.KEYCODE_SPACE)
        assertFalse("Espacio baja el artículo", shows(0))
        // Con un artículo abierto, Ctrl+F busca en él.
        key(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        assertTrue(displayed(hasSetTextAction()).isNotEmpty())
        key(KeyEvent.KEYCODE_ESCAPE)
        assertTrue(displayed(hasSetTextAction()).isEmpty())
        assertTrue(inReader)
        key(KeyEvent.KEYCODE_ESCAPE)
        assertFalse("Escape vuelve a la lista", inReader)
        // Sin nada que cerrar, Escape no cierra la app.
        key(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun rightClickOpensTheArticleMenu() {
        openArticles()
        row(1).performMouseInput { rightClick() }
        compose.waitForIdle()
        assertTrue(displayed(hasText(text(R.string.article_mark_read))).isNotEmpty())
        assertFalse("El clic derecho no abre el artículo", inReader)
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
        capture("t2-todas-$mode")
        if (hasTopTabs) {
            topTab(POLITICS).performClick()
            compose.waitUntil(timeoutMillis = 10_000) { shows(0) }
            capture("t3-categoria-$mode")
        }
        row(0).performClick()
        capture("t4-articulo-$mode")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        tab(R.string.nav_learn).performClick()
        capture("t5-aprender-$mode")
        displayed(hasContentDescription(text(R.string.nav_profile))).first().performClick()
        capture("t6-perfil-$mode")
        if (displayed(hasText(text(R.string.nav_settings))).isEmpty()) return // Bajo y sin sitio: hay que bajar.
        displayed(hasText(text(R.string.nav_settings))).first().performClick()
        capture("t7-ajustes-$mode")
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
        const val POLITICS = "Política"
        const val ECONOMY = "Economía"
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
