package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Capturas de la interfaz general (Portada, Artículos, lector, Perfil, Ajustes y Fuentes) en claro
 * y en oscuro, con la app entera arrancada. Se guardan en `app/build/capturas-interfaz/` y la CI
 * las sube como artefacto, para ver el antes y el después de cada cambio de diseño.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class InterfaceScreenshotsRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val leadTitle = "Österreich einigt sich auf neues Budget für 2027"

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            resetSingleton(NewsDatabase::class.java)
            resetSingleton(dev.cpsaul.noticias.learning.data.LearningDatabase::class.java)
            val config = Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            seedOutletIcon()
            val photo = samplePhoto()
            val now = System.currentTimeMillis()
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                dao.upsertFeed(RobolectricDb.feed())
                dao.upsertFeed(RobolectricDb.feed(id = "feed-2", title = "ORF News"))
                dao.upsertArticles(
                    listOf(
                        RobolectricDb.article(
                            id = "cap-1",
                            title = leadTitle,
                            body = BODY,
                            summary = "Die Regierung präsentiert ein Budget mit Entlastungen für Familien und neuen Investitionen in Bahn und Schulen.",
                            publishedAt = now
                        ).copy(imageLocalPath = photo),
                        RobolectricDb.article(
                            id = "cap-2",
                            title = "Wien baut drei neue U-Bahn-Stationen bis 2030",
                            body = BODY,
                            feedId = "feed-2",
                            publishedAt = now - HOUR
                        ).copy(imageLocalPath = photo),
                        RobolectricDb.article(
                            id = "cap-3",
                            title = "Nationalrat debattiert über die Reform der Pflege und neue Regeln für Pflegekräfte aus dem Ausland",
                            body = BODY,
                            publishedAt = now - 2 * HOUR
                        ),
                        RobolectricDb.article(
                            id = "cap-4",
                            title = "Inflation sinkt im November auf 2,1 Prozent",
                            body = BODY,
                            feedId = "feed-2",
                            publishedAt = now - 3 * HOUR,
                            bookmarked = true
                        )
                    )
                )
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun capturesLight() = walkThroughScreens("claro")

    @Test
    @Config(qualifiers = "+night")
    fun capturesDark() = walkThroughScreens("oscuro")

    private fun walkThroughScreens(mode: String) {
        compose.waitForIdle()
        capture("01-portada-$mode")

        pill(R.string.nav_feed).performClick()
        capture("02-articulos-$mode")

        compose.onAllNodesWithText(leadTitle).onFirst().performClick()
        capture("03-lector-$mode")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()

        compose.onAllNodesWithContentDescription(text(R.string.nav_profile)).onFirst().performClick()
        capture("04-perfil-$mode")

        compose.onAllNodesWithText(text(R.string.feed_manage_title)).onFirst().performClick()
        capture("05-fuentes-$mode")
        compose.activity.onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()

        compose.onAllNodesWithText(text(R.string.nav_settings)).onFirst().performClick()
        capture("06-ajustes-$mode")
    }

    private fun text(id: Int) = context.getString(id)

    private fun pill(id: Int) = compose.onAllNodesWithContentDescription(text(id)).onFirst()

    private fun capture(name: String) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        val node = if (roots.fetchSemanticsNodes().size == 1) compose.onRoot() else roots[0]
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    /** Foto de prueba: un degradado liso, para ver dónde y cómo se colocan las fotos. */
    private fun samplePhoto(): String {
        val bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(46, 90, 120))
        val paint = Paint().apply { color = Color.rgb(214, 228, 238) }
        canvas.drawCircle(480f, 120f, 70f, paint)
        paint.color = Color.rgb(28, 30, 33)
        canvas.drawRect(0f, 300f, 640f, 400f, paint)
        val file = File(context.filesDir, "captura-foto.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.absolutePath
    }

    /** Un medio con icono (ORF News) y otro sin él, que lleva su inicial (1.40.0). */
    private fun seedOutletIcon() {
        dev.cpsaul.noticias.data.local.OutletIcons.resetForTests()
        val icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        canvas.drawColor(Color.rgb(0, 70, 135))
        canvas.drawCircle(48f, 48f, 22f, Paint().apply { color = Color.WHITE })
        val dir = File(context.filesDir, "outlet_icons").apply { mkdirs() }
        File(dir, "news.orf.at.png").outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
        context.getSharedPreferences("outlet_icons", Context.MODE_PRIVATE).edit()
            .putString("feed_feed-2", "news.orf.at").commit()
        dev.cpsaul.noticias.data.local.OutletIcons.load(context)
    }

    private fun resetSingleton(type: Class<*>) {
        runCatching {
            type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
        val BODY = """
            Die Bundesregierung hat sich am Dienstag auf den Haushalt für das kommende Jahr geeinigt.

            ## Was sich ändert

            Familien sollen ab Jänner mehr Geld bekommen. Gleichzeitig steigen die Investitionen in die Bahn.

            > „Wir sparen, ohne bei der Bildung zu kürzen“, sagte der Finanzminister.

            Die Opposition kritisiert, dass die Schulden weiter steigen.
        """.trimIndent()
    }
}
