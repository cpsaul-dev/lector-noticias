package dev.cpsaul.noticias.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Reglas fijas de la interfaz que pidió Saúl, comprobadas sobre el código:
 * - el texto de un botón o de una opción de menú nunca ocupa dos líneas (`maxLines = 1`);
 * - el trabajo de la IA solo se ve en el botón de IA que gira (sin barras ni textos de «procesando»);
 * - los márgenes y esquinas salen de `Fiordo` (sin `RoundedCornerShape(n.dp)` sueltos);
 * - los botones de icono no encogen su zona táctil por debajo de 48 dp.
 *
 * Aprender (`LearnScreens.kt`, `LearningScreens.kt`) se revisa en su propio hilo y queda fuera.
 */
class InterfaceRulesTest {

    private val uiDir = listOf(
        File("src/main/java/dev/cpsaul/noticias/ui"),
        File("app/src/main/java/dev/cpsaul/noticias/ui")
    ).first { it.isDirectory }

    private val excluded = setOf("LearnScreens.kt", "LearningScreens.kt")

    private val files: List<File> = uiDir.walkTopDown()
        .filter { it.isFile && it.extension == "kt" && it.name !in excluded }
        .toList() + File(uiDir.parentFile, "MainActivity.kt")

    @Test
    fun buttonAndMenuLabelsStayOnOneLine() {
        val offenders = mutableListOf<String>()
        val button = Regex("""(?<!\w)(Button|TextButton|OutlinedButton|FilledTonalButton|ElevatedButton)\(""")
        val menuItemText = Regex("""DropdownMenuItem\(\s*text = \{""")
        files.forEach { file ->
            val src = file.readText()
            button.findAll(src).forEach { match ->
                val argsEnd = closingParen(src, match.range.last)
                if (argsEnd < 0) return@forEach
                val braceAt = src.indexOfFirstNonSpace(argsEnd + 1)
                if (braceAt < 0 || src[braceAt] != '{') return@forEach
                val body = src.substring(braceAt, closingBrace(src, braceAt) + 1)
                offenders += textCallsWithoutOneLine(body).map { "${file.name}:${lineOf(src, braceAt + it)}" }
            }
            menuItemText.findAll(src).forEach { match ->
                val braceAt = match.range.last
                val body = src.substring(braceAt, closingBrace(src, braceAt) + 1)
                offenders += textCallsWithoutOneLine(body).map { "${file.name}:${lineOf(src, braceAt + it)}" }
            }
        }
        assertTrue("Botones u opciones de menú sin maxLines = 1: $offenders", offenders.isEmpty())
    }

    /** 1.21.1: las etiquetas de los chips (categorías, idiomas, modelos) tampoco ocupan dos líneas. */
    @Test
    fun chipLabelsStayOnOneLine() {
        val offenders = mutableListOf<String>()
        val chip = Regex("""(?<!\w)(FilterChip|AssistChip|SuggestionChip|InputChip)\(""")
        files.forEach { file ->
            val src = file.readText()
            chip.findAll(src).forEach { match ->
                val argsEnd = closingParen(src, match.range.last)
                if (argsEnd < 0) return@forEach
                val args = src.substring(match.range.last, argsEnd + 1)
                val labelAt = args.indexOf("label = {")
                if (labelAt < 0) return@forEach
                val braceAt = match.range.last + labelAt + "label = ".length
                val body = src.substring(braceAt, closingBrace(src, braceAt) + 1)
                offenders += textCallsWithoutOneLine(body).map { "${file.name}:${lineOf(src, braceAt + it)}" }
            }
        }
        assertTrue("Chips sin maxLines = 1: $offenders", offenders.isEmpty())
    }

    /** 1.32.1 (Saúl): el texto por defecto de un campo (p. ej. el del buscador) nunca ocupa dos líneas. */
    @Test
    fun fieldPlaceholdersStayOnOneLine() {
        val offenders = mutableListOf<String>()
        val placeholder = Regex("""placeholder = \{""")
        files.forEach { file ->
            val src = file.readText()
            placeholder.findAll(src).forEach { match ->
                val braceAt = match.range.last
                val body = src.substring(braceAt, closingBrace(src, braceAt) + 1)
                offenders += textCallsWithoutOneLine(body).map { "${file.name}:${lineOf(src, braceAt + it)}" }
            }
        }
        assertTrue("Textos por defecto de campos sin maxLines = 1: $offenders", offenders.isEmpty())
    }

    @Test
    fun navigationRowTitlesStayOnOneLine() {
        val src = files.first { it.name == "SettingsComponents.kt" }.readText()
        val row = src.substring(src.indexOf("fun SettingsRow("))
        assertTrue(
            "El título de una fila con flecha o valor debe ir en una línea",
            row.contains("maxLines = if (value != null || showChevron) 1 else 2")
        )
        val profile = files.first { it.name == "ProfileAndSettingsScreens.kt" }.readText()
        assertTrue(
            "En Perfil, «Fuentes y categorías» lleva solo el número de fuentes",
            profile.contains("value = feedsCount.toString()")
        )
    }

    @Test
    fun profileCameraBadgeIsNotClippedByTheAvatarCircle() {
        val src = files.first { it.name == "ProfileAndSettingsScreens.kt" }.readText()
        val start = src.indexOf("val avatarInteraction")
        val inner = src.indexOf("Box(modifier = Modifier.size(96.dp).clip(CircleShape))", start)
        assertTrue("Falta el avatar recortado aparte", start > 0 && inner > start)
        // El círculo recorta solo la foto; la caja exterior, que lleva la insignia, no lleva clip.
        assertTrue("La insignia de cámara no puede quedar dentro del recorte circular", !src.substring(start, inner).contains(".clip("))
        val badge = src.substring(inner, src.indexOf("Icons.Default.PhotoCamera", inner))
        assertTrue("La insignia va fuera del recorte", badge.indexOf("Surface(") > badge.indexOf("Avatar(photo"))
    }

    @Test
    fun aiWorkShowsOnlyOnTheAiButton() {
        val strings = listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml"))
            .first { it.isFile }
            .readText()
        assertTrue("No debe volver «Procesando con IA…»", !strings.contains("Procesando con IA"))
        // Las únicas barras son de lectura: lo leído de Portada y la línea fina del lector.
        val reader = files.first { it.name == "NewsScreens.kt" }.readText()
        val bars = Regex("""LinearProgressIndicator\(""").findAll(reader).count()
        assertTrue("Solo las barras de lectura pueden ser barras (hay $bars)", bars <= 2)
    }

    @Test
    fun headerUsesThinIconsAndReaderUsesWords() {
        // 1.32.0 (Saúl): la cabecera lleva iconos de trazo fino y Perfil con la foto en círculo; sigue sin
        // filetes ni serif de periódico. La barra del lector sigue con palabras (1.29).
        val header = files.first { it.name == "ExpressiveNavigation.kt" }.readText()
        val mainHeader = header.substring(header.indexOf("fun MainHeader("), header.indexOf("fun PillNavigationBar("))
        assertTrue("Perfil es la foto en círculo", mainHeader.contains("HeaderProfileAction(") && !mainHeader.contains("text = profileLabel"))
        assertTrue("Sin filetes de periódico en la cabecera", !mainHeader.contains("HorizontalDivider("))
        assertTrue("Sin serif de diario en la cabecera", !mainHeader.contains("Serif") && !mainHeader.contains("mastheadEditorial"))
        val action = files.first { it.name == "EditorialTextAction.kt" }.readText()
        assertTrue("Las acciones escritas no van en versalitas", action.contains("uppercase: Boolean = false"))
        val reader = files.first { it.name == "NewsScreens.kt" }.readText()
        val bar = reader.substring(reader.indexOf("private fun ReaderTopBar("), reader.indexOf("const val READER_LISTEN_TAG"))
        assertTrue("La barra del lector no lleva iconos", !bar.contains("Icon(") && !bar.contains("Icons."))
        val listen = files.first { it.name == "PortadaAudioStrip.kt" }.readText()
        val listenButton = listen.substring(listen.indexOf("fun PortadaListenButton("), listen.indexOf("fun PortadaAudioStrip("))
        assertTrue("«Escuchar» de Portada es un icono", listenButton.contains("HeaderIconAction(") && listenButton.contains("Icons.Outlined.Headphones"))
        val actions = files.first { it.name == "EditorialTextAction.kt" }.readText()
        assertTrue("Los iconos de la cabecera tocan en 48 dp", actions.substringAfter("fun HeaderIconAction(").contains(".size(Fiordo.minTouch)"))
    }

    @Test
    fun playerIsAPillBesideTheAiButton() {
        // 1.14.0 (Saúl: «una píldora sin el botón de más»): la píldora va en la fila del botón de IA,
        // no flota sobre el texto, y no repite los ajustes de la hoja de «Aprender».
        val reader = files.first { it.name == "NewsScreens.kt" }.readText()
        assertTrue("La píldora deja sitio al botón de IA en su fila", reader.contains("endSpace = Fiordo.gutter + PLAYER_AI_BUTTON"))
        assertTrue("El reproductor ya no flota a 84 dp sobre el texto", !reader.contains(".padding(bottom = 84.dp)"))
        val learning = File(uiDir, "screens/LearningScreens.kt").readText()
        val player = learning.substring(learning.indexOf("fun BimodalMiniPlayerStrip("), learning.indexOf("val PLAYER_PILL_HEIGHT"))
        assertTrue("Sin menú de opciones en el reproductor", !player.contains("Icons.Default.Tune") && !player.contains("audio_tool"))
        // 1.14.1: pausa al final, en el sitio del botón de auriculares, y la velocidad justo antes
        val speedAt = player.indexOf("PlayerSpeedSelector(speechRate")
        val playAt = player.indexOf("onClick = onTogglePlayPause")
        assertTrue("Pausa va la última, tras la velocidad", speedAt in 0 until playAt)
        assertTrue("Pausa centrada sobre el botón de auriculares", reader.contains("Fiordo.gap - PLAYER_PILL_END_INSET"))
    }

    @Test
    fun cornersComeFromFiordo() {
        val loose = files.filter { it.parentFile?.name != "theme" }.flatMap { file ->
            val src = file.readText()
            Regex("""RoundedCornerShape\(\d+\.dp\)""").findAll(src).map { "${file.name}:${lineOf(src, it.range.first)}" }.toList()
        }
        assertTrue("Esquinas sueltas; usa Fiordo.cornerSmall/cornerCard/cornerSheet: $loose", loose.isEmpty())
    }

    @Test
    fun iconButtonsKeepTheirFortyEightDpTouchArea() {
        val small = files.flatMap { file ->
            val src = file.readText()
            Regex("""IconButton\(""").findAll(src).mapNotNull { m ->
                val end = closingParen(src, m.range.last)
                val args = src.substring(m.range.first, end + 1)
                val size = Regex("""\.size\((\d+)\.dp\)""").find(args)?.groupValues?.get(1)?.toInt()
                if (size != null && size < 48) "${file.name}:${lineOf(src, m.range.first)}" else null
            }.toList()
        }
        assertTrue("IconButton con zona táctil menor de 48 dp: $small", small.isEmpty())
    }

    /** Posiciones (dentro de [body]) de las llamadas a `Text(` que no fijan una sola línea. */
    private fun textCallsWithoutOneLine(body: String): List<Int> =
        Regex("""(?<![\w.])Text\(""").findAll(body).mapNotNull { m ->
            val end = closingParen(body, m.range.last)
            val call = if (end > 0) body.substring(m.range.first, end + 1) else body.substring(m.range.first)
            if (call.contains("maxLines = 1")) null else m.range.first
        }.toList()

    private fun closingParen(src: String, openAt: Int): Int = closing(src, openAt, '(', ')')

    private fun closingBrace(src: String, openAt: Int): Int = closing(src, openAt, '{', '}')

    private fun closing(src: String, openAt: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in openAt until src.length) {
            when (src[i]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return src.length - 1
    }

    private fun String.indexOfFirstNonSpace(from: Int): Int {
        for (i in from until length) if (!this[i].isWhitespace()) return i
        return -1
    }

    private fun lineOf(src: String, index: Int): Int = src.substring(0, index).count { it == '\n' } + 1
}
