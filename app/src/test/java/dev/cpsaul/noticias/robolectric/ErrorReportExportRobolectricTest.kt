package dev.cpsaul.noticias.robolectric

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.BuildConfig
import dev.cpsaul.noticias.diagnostics.ErrorLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 1.13.3: «Exportar informe» en Ajustes junta los informes de errores en un .txt que se comparte
 * con el FileProvider, con versión, móvil y fecha, y sin la clave de DeepL ni tokens.
 */
@RunWith(AndroidJUnit4::class)
class ErrorReportExportRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val deepLKey = "1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d:fx"
    private val jwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1c2VyIn0.c2lnbmF0dXJh"
    private val userCustomSecret = "mi-clave-rara"

    @Before
    fun setUp() {
        ErrorLog.isEnabled = true
        ErrorLog.clearReports(context)
    }

    @After
    fun tearDown() {
        ErrorLog.clearReports(context)
    }

    @Test
    fun exportJoinsReportsWithDeviceInfoAndNoSecrets() {
        ErrorLog.record(
            context,
            "Traducción con DeepL",
            IllegalStateException("DeepL: BAD_KEY (HTTP 403) DeepL-Auth-Key $deepLKey Authorization: Bearer $jwt")
        )
        ErrorLog.record(context, "Tarea de IA", RuntimeException("falló con $userCustomSecret y la clave $deepLKey"))

        val file = ErrorLog.exportFile(context, secrets = listOf(userCustomSecret))
        val text = file.readText()

        assertTrue(file.name.startsWith("the-voile-informe-${BuildConfig.VERSION_NAME}-"))
        assertTrue(text.contains("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"))
        assertTrue(text.contains("Device: "))
        assertTrue(text.contains("Android: "))
        assertTrue(text.contains(Regex("""Generado: \d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")))
        assertTrue(text.contains("Traducción con DeepL"))
        assertTrue(text.contains("Tarea de IA"))
        assertTrue(text.contains("HTTP 403"))

        assertFalse("la clave de DeepL no puede salir", text.contains(deepLKey))
        assertFalse(text.contains("5e6f-7a8b"))
        assertFalse("el token de ChatGPT no puede salir", text.contains(jwt))
        assertFalse(text.contains(userCustomSecret))
    }

    @Test
    fun exportWithoutReportsSaysSoAndStillHasDeviceInfo() {
        val text = ErrorLog.exportFile(context).readText()
        assertTrue(text.contains("Informes: 0"))
        assertTrue(text.contains("No hay errores guardados."))
        assertTrue(text.contains("Version: ${BuildConfig.VERSION_NAME}"))
    }

    @Test
    fun exportedFileIsSharedThroughTheFileProvider() {
        val file = ErrorLog.exportFile(context)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        val shared = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        assertEquals(file.readText(), shared)
    }

    @Test
    fun onlyTheLatestExportIsKept() {
        val first = ErrorLog.exportFile(context)
        Thread.sleep(1_100)
        val second = ErrorLog.exportFile(context)
        assertFalse(first.exists())
        assertTrue(second.exists())
    }

    @Test
    fun redactKeepsStackTracesReadable() {
        val line = "at dev.cpsaul.noticias.ui.viewmodel.NewsViewModel\$translateArticle\$1.invokeSuspend(NewsViewModel.kt:985)"
        assertEquals(line, ErrorLog.redact(line))
        assertEquals("DeepL-Auth-Key ***", ErrorLog.redact("DeepL-Auth-Key $deepLKey"))
        assertFalse(ErrorLog.redact("token sk-proj-abcDEF1234567890").contains("abcDEF1234567890"))
    }
}
