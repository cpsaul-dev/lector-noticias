package dev.cpsaul.noticias.diagnostics

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.cpsaul.noticias.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * §5 de ESTANDAR_DISENO.md — Registro local de errores técnicos sin datos personales.
 * Guarda hasta 20 ficheros redactados (sin correos, URLs con parámetros, tokens ni números largos).
 */
object ErrorLog {
    private const val MAX_REPORTS = 20
    private const val REPORTS_SUBDIR = "error_reports"

    /** Carpeta de la caché que comparte el FileProvider (ver `res/xml/file_paths.xml`). */
    internal const val EXPORT_SUBDIR = "error_export"
    private val humanTimestampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val fileTimestampFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    private val handlerInstalled = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    var isEnabled: Boolean = true

    fun installUncaughtHandler(context: Context) {
        if (!handlerInstalled.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(appContext, "Cierre inesperado (${thread.name})", throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(context: Context, action: String, error: Throwable) {
        if (!isEnabled || !isReportable(error)) return
        val timestamp = LocalDateTime.now().format(fileTimestampFormat)
        val body = formatReport(action, error)

        val dir = reportsDir(context)
        // 1.13.3: dos errores en el mismo segundo ya no se pisan (el segundo borraba el primero).
        val fileName = uniqueName(dir, "the-voile-${BuildConfig.VERSION_NAME}-$timestamp")
        runCatching {
            File(dir, fileName).writeText(body)
            pruneOldReports(dir)
        }

        runCatching { writeToSharedDocuments(context, fileName, body) }
    }

    /**
     * 1.13.5: una cancelación de corrutina («Job was cancelled») no es un error: la app o
     * WorkManager pararon un trabajo a propósito. No se guarda, para que el informe solo tenga
     * errores de verdad.
     */
    fun isReportable(error: Throwable): Boolean = error !is kotlin.coroutines.cancellation.CancellationException

    fun reportCount(context: Context): Int =
        reportsDir(context).listFiles()?.count { it.isFile && it.name.endsWith(".txt") } ?: 0

    fun clearReports(context: Context) {
        reportsDir(context).listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
    }

    /**
     * Redacta cualquier dato potencialmente sensible antes de persistir el informe (§5.2).
     */
    fun redact(text: String): String {
        if (text.isBlank()) return text
        var result = text
        // Correos electrónicos
        result = result.replace(Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}"""), "***@***")
        // URLs con credenciales o parámetros: dejar solo esquema y host
        result = result.replace(Regex("""(https?://)(?:[^/@\s]+@)?([a-zA-Z0-9.-]+(?::\d+)?)[^\s"'<>]*""")) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}"
        }
        // Tokens, claves, contraseñas y Bearer
        result = result.replace(Regex("""(?i)Bearer\s+[a-zA-Z0-9._\-]+"""), "Bearer ***")
        result = result.replace(Regex("""(?i)(key|token|password|secret)\s*=\s*[^\s&,;]+""")) { m ->
            "${m.groupValues[1]}=***"
        }
        result = result.replace(Regex("""x'[0-9a-fA-F]+'"""), "***")
        // 1.13.3: cabecera de DeepL, claves de DeepL (UUID con «:fx»), JWT de ChatGPT y claves «sk-…»
        result = result.replace(Regex("""(?i)DeepL-Auth-Key\s+[^\s"',;]+"""), "DeepL-Auth-Key ***")
        result = result.replace(
            Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(?::fx)?"""),
            "***"
        )
        result = result.replace(Regex("""eyJ[A-Za-z0-9_\-]+\.[A-Za-z0-9_\-]+\.[A-Za-z0-9_\-]*"""), "***")
        result = result.replace(Regex("""\bsk-[A-Za-z0-9_\-]{8,}"""), "***")
        // Cualquier otra ristra larga con cifras y sin espacios (tokens, claves en base64)
        result = result.replace(
            Regex("""(?<![A-Za-z0-9_\-])(?=[A-Za-z_\-]*\d)[A-Za-z0-9_\-]{32,}(?![A-Za-z0-9_\-])"""),
            "***"
        )
        // Números de 6 cifras o más
        result = result.replace(Regex("""\b\d{6,}\b"""), "#")
        return result
    }

    /**
     * 1.13.3: junta los informes guardados (el más reciente primero) en un solo .txt de la caché,
     * listo para el menú Compartir. Vuelve a redactar cada informe y quita además los [secrets]
     * exactos que guarda la app (la clave de DeepL), por si alguno se hubiera colado.
     */
    fun exportFile(context: Context, secrets: Collection<String> = emptyList()): File {
        val reports = reportsDir(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?.take(MAX_REPORTS)
            ?.map { it.name to runCatching { it.readText() }.getOrDefault("") }
            .orEmpty()
        val now = LocalDateTime.now()
        val text = composeExport(deviceHeader(now.format(humanTimestampFormat)), reports, secrets)
        val dir = File(context.applicationContext.cacheDir, EXPORT_SUBDIR).apply {
            if (!exists()) mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        return File(dir, "the-voile-informe-${BuildConfig.VERSION_NAME}-${now.format(fileTimestampFormat)}.txt")
            .apply { writeText(text) }
    }

    internal fun deviceHeader(generatedAt: String): String = buildString {
        appendLine("Informe de errores de The Voile")
        appendLine("Generado: $generatedAt")
        appendLine("App: The Voile (${BuildConfig.APPLICATION_ID})")
        appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Build: ${if (BuildConfig.DEBUG) "debug" else "release"}")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        append("Guardar informes: ${if (isEnabled) "activado" else "desactivado"}")
    }

    /** Une la cabecera y los informes (nombre, contenido) sin dejar datos sensibles. */
    internal fun composeExport(header: String, reports: List<Pair<String, String>>, secrets: Collection<String>): String {
        val exact = secrets.map { it.trim() }.filter { it.length >= 4 }.distinct()
        fun clean(text: String): String = exact.fold(redact(text)) { acc, secret -> acc.replace(secret, "***") }
        return buildString {
            appendLine(header)
            appendLine("Informes: ${reports.size}")
            appendLine()
            if (reports.isEmpty()) {
                appendLine("No hay errores guardados.")
            }
            reports.forEach { (name, body) ->
                appendLine("===== $name =====")
                appendLine(clean(body).trimEnd())
                appendLine()
            }
        }
    }

    internal fun formatReport(action: String, error: Throwable): String {
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val stack = redact(sw.toString())
        val safeAction = redact(action)
        return buildString {
            appendLine("App: The Voile (${BuildConfig.APPLICATION_ID})")
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Build: ${if (BuildConfig.DEBUG) "debug" else "release"}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Action: $safeAction")
            appendLine("---")
            appendLine(stack)
        }
    }

    private fun uniqueName(dir: File, base: String): String {
        var name = "$base.txt"
        var n = 2
        while (File(dir, name).exists()) name = "$base-${n++}.txt"
        return name
    }

    private fun reportsDir(context: Context): File =
        File(context.applicationContext.filesDir, REPORTS_SUBDIR).apply { if (!exists()) mkdirs() }

    private fun pruneOldReports(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return
        if (files.size > MAX_REPORTS) {
            files.drop(MAX_REPORTS).forEach { it.delete() }
        }
    }

    private fun writeToSharedDocuments(context: Context, fileName: String, content: String) {
        val resolver = context.applicationContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/Errores/The Voile")
        }
        val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }
}
