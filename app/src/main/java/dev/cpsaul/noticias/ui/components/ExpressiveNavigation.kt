package dev.cpsaul.noticias.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** false mientras las pestañas están montadas debajo de otra pantalla: sus hojas y diálogos no salen. */
val LocalHomeOnScreen = androidx.compose.runtime.compositionLocalOf { true }

data class NavDestination(
    val index: Int,
    val labelRes: Int,
    val icon: ImageVector
)

/**
 * §1 y §2 Cabecera principal, Fiordo sobrio con botones escritos (sin iconos de Material).
 * Con [showBrand] (Portada y Artículos): logo y «D'Voile» solos en la primera línea; debajo, la fecha a la
 * izquierda y [leadingActions], [actions] y «Perfil» a la derecha. «D'Voile» queda por encima de los botones. Sin filetes ni tipografía de diario
 * (1.29.1: a Saúl no le gustó la mancheta de periódico de 1.29.0).
 * Sin él (Aprender), el título de la sección con la fecha encima y las acciones escritas a la derecha.
 */
@Composable
fun MainHeader(
    title: String,
    onProfileClick: () -> Unit,
    applyStatusBarsPadding: Boolean = true,
    showBrand: Boolean = false,
    profilePhoto: ByteArray? = null,
    profileName: String = "",
    /** Con [showBrand], un muelle sale del nombre ([SyncWave], 2.6.0) y crece con [syncProgress], de 0 a 1. */
    isSyncing: Boolean = false,
    syncProgress: () -> Float = { 0f },
    leadingActions: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    val formattedDate = rememberHeaderDate()
    val profileLabel = stringResource(R.string.nav_profile)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (applyStatusBarsPadding) it.statusBarsPadding() else it }
    ) {
        if (showBrand) {
            // 1.32.0 (Saúl, opción B): iconos de trazo fino en la línea de «D'Voile», centrados con su
            // texto, y Perfil con tu foto en círculo. Debajo, solo la fecha, empezando bajo la «D».
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Fiordo.gutter, end = HEADER_END_PADDING, top = Fiordo.gapSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .testTag(HEADER_BRAND_TAG),
                    horizontalArrangement = Arrangement.spacedBy(HEADER_MARK_GAP),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PulseMark()
                    Text(
                        text = title,
                        modifier = Modifier.alignByBaseline().leaveRoomForSyncWave(HEADER_MARK_GAP),
                        style = FiordoText.masthead,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Con letra grande el nombre se reduce un poco antes que cortarse.
                        autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = FiordoText.masthead.fontSize)
                    )
                    SyncWave(isSyncing, syncProgress, Modifier.weight(1f).alignBy { it.measuredHeight }.padding(end = SYNC_WAVE_END_GAP))
                }
                leadingActions()
                actions()
                HeaderProfileAction(
                    photo = profilePhoto,
                    name = profileName,
                    contentDescription = profileLabel,
                    onClick = onProfileClick,
                    modifier = Modifier.testTag(HEADER_PROFILE_TAG)
                )
            }
            if (formattedDate.isNotBlank()) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = Fiordo.gutter + HEADER_MARK_WIDTH + HEADER_MARK_GAP, end = Fiordo.gutter)
                        .testTag(HEADER_DATE_TAG)
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(start = Fiordo.gutter, end = HEADER_END_PADDING),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Fiordo: fecha discreta encima y titular en negrita
                Column(modifier = Modifier.weight(1f)) {
                    if (formattedDate.isNotBlank()) {
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(HEADER_DATE_TAG)
                        )
                    }
                    Text(
                        text = title,
                        style = FiordoText.masthead,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                leadingActions()
                actions()
                HeaderProfileAction(
                    photo = profilePhoto,
                    name = profileName,
                    contentDescription = profileLabel,
                    onClick = onProfileClick,
                    modifier = Modifier.testTag(HEADER_PROFILE_TAG)
                )
            }
        }
    }
}

/** La fecha de hoy, como sale en la cabecera («Jueves 24 de diciembre»). */
@Composable
internal fun rememberHeaderDate(): String {
    val locale = LocalConfiguration.current.locales[0]
    val datePattern = stringResource(R.string.fecha_cabecera)
    return remember(locale, datePattern) {
        runCatching {
            LocalDate.now()
                .format(DateTimeFormatter.ofPattern(datePattern, locale))
                .replaceFirstChar { it.titlecase(locale) }
        }.getOrDefault("")
    }
}

/** Ancho del logo de Pulse y hueco hasta el nombre: la fecha empieza justo bajo la «D». */
internal val HEADER_MARK_WIDTH = 26.dp
internal val HEADER_MARK_GAP = 8.dp

/** Aire entre el muelle y el primer icono. */
private val SYNC_WAVE_END_GAP = 12.dp

/** Los iconos tocan en 48 dp: con 8 dp al borde, el dibujo queda a la par del margen de 20 dp. */
private val HEADER_END_PADDING = 8.dp

/**
 * §6.2 Píldora flotante Material 3 Expressive (`CircleShape`, `tonalElevation = 3.dp`, `shadowElevation = 8.dp`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PillNavigationBar(
    destinations: List<NavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.animateContentSize(
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
            )
        )
    ) {
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        Row(
            modifier = Modifier
                .padding(6.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                val selected = dest.index == selectedIndex
                val label = stringResource(dest.labelRes)
                val containerColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "pill_bg"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "pill_fg"
                )
                val iconScale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (selected) 1.05f else 1.0f,
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                    ),
                    label = "pill_icon_scale"
                )

                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = label }
                        .clip(CircleShape)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = {
                                if (!selected) {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onSelect(dest.index)
                                }
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer(
                                    scaleX = iconScale,
                                    scaleY = iconScale
                                )
                        )
                        AnimatedVisibility(
                            visible = selected,
                            enter = fadeIn(tween(durationMillis = 160, delayMillis = 40)) +
                                androidx.compose.animation.expandHorizontally(
                                    animationSpec = androidx.compose.animation.core.spring(
                                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                                    ),
                                    expandFrom = Alignment.Start
                                ),
                            exit = fadeOut(tween(durationMillis = 90)) +
                                androidx.compose.animation.shrinkHorizontally(
                                    animationSpec = androidx.compose.animation.core.spring(
                                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                                    ),
                                    shrinkTowards = Alignment.Start
                                )
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Las tres pestañas en un carril a la izquierda, con el móvil tumbado (en tablet, [TopTabsBar]). */
@Composable
fun HomeNavigationRail(
    destinations: List<NavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.material3.NavigationRail(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Spacer(modifier = Modifier.weight(1f))
        destinations.forEach { dest ->
            val label = stringResource(dest.labelRes)
            androidx.compose.material3.NavigationRailItem(
                selected = dest.index == selectedIndex,
                onClick = { onSelect(dest.index) },
                icon = { Icon(dest.icon, contentDescription = null) },
                label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.semantics { contentDescription = label }
            )
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}

/**
 * Cuerpo en Markdown (encabezados H1–H3, citas, listas, párrafos y foto local) como elementos de la lista del lector, un párrafo por elemento (1.37.0). Antes el texto
 * entero era un solo elemento: abrir o pasar a un artículo medía todos sus párrafos en un fotograma.
 * Así solo se preparan los que se ven. La clave de cada párrafo es la misma leyendo y buscando, para
 * que la lista no pierda el sitio al cambiar.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.markdownBodyItems(
    blocks: List<String>,
    imageLocalPath: String?,
    afterBlock: (@Composable (Int) -> Unit)? = null,
    findQuery: String = "",
    activeFindHit: dev.cpsaul.noticias.domain.engine.ReaderFind.Hit? = null,
    onActiveFindTop: ((Float) -> Unit)? = null
) {
    articlePhotoItem(imageLocalPath)
    val hasPhoto = !imageLocalPath.isNullOrBlank()
    items(
        count = blocks.size,
        key = { markdownBlockKey(it) },
        contentType = { "md" }
    ) { index ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (index > 0 || hasPhoto) TightParagraph else Modifier),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MarkdownBlock(
                block = blocks[index],
                blockIndex = index,
                findQuery = findQuery,
                activeFindHit = activeFindHit,
                onActiveFindTop = onActiveFindTop
            )
            afterBlock?.invoke(index)
        }
    }
}

/** Foto del artículo como elemento propio de la lista; sin foto no ocupa sitio. */
internal fun androidx.compose.foundation.lazy.LazyListScope.articlePhotoItem(imageLocalPath: String?) {
    if (imageLocalPath.isNullOrBlank()) return
    item(key = "article_photo", contentType = "photo") { ArticlePhoto(imageLocalPath) }
}

/** Clave del párrafo [index] en la lista del lector. */
internal fun markdownBlockKey(index: Int): String = "md_$index"

/** La lista del lector separa sus elementos 16 dp; entre párrafos seguidos son 10 dp. */
private val TightParagraph = Modifier.layout { measurable, constraints ->
    val tight = 6.dp.roundToPx()
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - tight).coerceAtLeast(0)) { placeable.place(0, -tight) }
}

/** Alto de la foto del artículo en un móvil. */
private val PHOTO_HEIGHT = 210.dp

/**
 * Foto del artículo. Guarda su sitio mientras se lee del disco, para que el texto no dé un salto
 * cuando aparece; si no hay forma de enseñarla, no deja hueco.
 */
@Composable
internal fun ArticlePhoto(imageLocalPath: String?, contentDescription: String? = null) {
    if (imageLocalPath.isNullOrBlank()) return
    val photo = rememberFilePhoto(imageLocalPath, maxDimensionPx = 1080)
    // En una columna ancha la foto crece con ella (si no, era una franja), sin pasar de media pantalla.
    val tallest = maxOf(PHOTO_HEIGHT, (LocalConfiguration.current.screenHeightDp * 0.45f).dp)
    val shape = Modifier
        .layout { measurable, constraints ->
            val height = (constraints.maxWidth / 2).coerceIn(PHOTO_HEIGHT.roundToPx(), tallest.roundToPx())
            val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth, minHeight = height, maxHeight = height))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        .clip(Fiordo.cornerCard)
    val bitmap = photo.bitmap
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = shape
        )
    } else if (photo.isLoading) {
        Box(modifier = shape.background(MaterialTheme.colorScheme.surfaceContainer))
    }
}

private val orderedListRegex = Regex("""^\d+\.\s+""")
private val inlineMarkdownRegex = Regex("""\*\*(.+?)\*\*|\*(.+?)\*|`([^`]+)`|\[([^\]]+)]\(([^)]+)\)""")

@Composable
private fun rememberInlineMarkdown(
    text: String,
    linkColor: androidx.compose.ui.graphics.Color,
    codeBg: androidx.compose.ui.graphics.Color
): androidx.compose.ui.text.AnnotatedString =
    remember(text, linkColor, codeBg) { parseInlineMarkdown(text, linkColor, codeBg) }

/** Un bloque del cuerpo: encabezado, cita, lista, código, separador o párrafo. */
@Composable
private fun MarkdownBlock(
    block: String,
    blockIndex: Int,
    findQuery: String,
    activeFindHit: dev.cpsaul.noticias.domain.engine.ReaderFind.Hit?,
    onActiveFindTop: ((Float) -> Unit)?
) {
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = androidx.compose.ui.unit.TextUnit(26f, androidx.compose.ui.unit.TextUnitType.Sp))
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val findAll = androidx.compose.ui.text.SpanStyle(
        background = MaterialTheme.colorScheme.tertiaryContainer,
        color = MaterialTheme.colorScheme.onTertiaryContainer
    )
    val findActive = androidx.compose.ui.text.SpanStyle(
        background = MaterialTheme.colorScheme.primary,
        color = MaterialTheme.colorScheme.onPrimary
    )
    // Trozo visible dentro del bloque (las listas tienen uno por línea), como en ReaderFind.segments.
    @Composable
    fun Findable(
        segment: Int,
        inline: androidx.compose.ui.text.AnnotatedString,
        style: androidx.compose.ui.text.TextStyle,
        modifier: Modifier = Modifier,
        color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
        prefix: String = ""
    ) {
        val active = activeFindHit?.takeIf { it.block == blockIndex && it.segment == segment }
        FindableText(
            text = withFindHighlights(inline, prefix, findQuery, active, findAll, findActive),
            activeOffset = active?.let { it.start + prefix.length },
            onActiveTop = onActiveFindTop,
            style = style,
            color = color,
            modifier = modifier
        )
    }
    when {
        block == "---" || block == "***" -> androidx.compose.material3.HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
        block.startsWith("```") && block.endsWith("```") && block.length >= 6 -> {
            val codeContent = block.removePrefix("```").removeSuffix("```").trimStart('\n').let {
                val firstLine = it.substringBefore('\n')
                if (firstLine.all { ch -> ch.isLetterOrDigit() || ch == '-' } && it.contains('\n')) {
                    it.substringAfter('\n')
                } else it
            }.trim()
            Surface(
                color = codeBg,
                shape = Fiordo.cornerSmall,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = codeContent,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    ),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        block.startsWith("### ") -> Findable(
            segment = 0,
            inline = rememberInlineMarkdown(block.removePrefix("### "), linkColor, codeBg),
            style = FiordoText.bodyHeading3,
            modifier = Modifier.semantics { heading() }
        )
        block.startsWith("## ") -> Findable(
            segment = 0,
            inline = rememberInlineMarkdown(block.removePrefix("## "), linkColor, codeBg),
            style = FiordoText.bodyHeading2,
            modifier = Modifier.semantics { heading() }
        )
        block.startsWith("# ") -> Findable(
            segment = 0,
            inline = rememberInlineMarkdown(block.removePrefix("# "), linkColor, codeBg),
            style = FiordoText.bodyHeading1,
            modifier = Modifier.semantics { heading() }
        )
        block.startsWith("> ") -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier
                    .width(3.dp)
                    .heightIn(min = 36.dp)
            ) {}
            Findable(
                segment = 0,
                inline = rememberInlineMarkdown(block.removePrefix("> "), linkColor, codeBg),
                style = bodyStyle.copy(
                    fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily,
                    fontStyle = FontStyle.Italic
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        block.startsWith("- ") -> {
            val lines = block.lines().map { it.trim().removePrefix("- ").trim() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEachIndexed { idx, line ->
                    Findable(
                        segment = idx,
                        inline = rememberInlineMarkdown(line, linkColor, codeBg),
                        prefix = "• ",
                        style = bodyStyle,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
        orderedListRegex.containsMatchIn(block) -> {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEachIndexed { idx, line ->
                    val clean = line.replaceFirst(orderedListRegex, "")
                    Findable(
                        segment = idx,
                        inline = rememberInlineMarkdown(clean, linkColor, codeBg),
                        prefix = "${idx + 1}. ",
                        style = bodyStyle,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
        else -> Findable(
            segment = 0,
            inline = rememberInlineMarkdown(block, linkColor, codeBg),
            style = bodyStyle
        )
    }
}

/** Añade [prefix] (viñeta o número) y resalta cada coincidencia de [query]; la activa, más fuerte. */
private fun withFindHighlights(
    inline: androidx.compose.ui.text.AnnotatedString,
    prefix: String,
    query: String,
    active: dev.cpsaul.noticias.domain.engine.ReaderFind.Hit?,
    all: androidx.compose.ui.text.SpanStyle,
    strong: androidx.compose.ui.text.SpanStyle
): androidx.compose.ui.text.AnnotatedString {
    val ranges = dev.cpsaul.noticias.domain.engine.ReaderFind.rangesIn(inline.text, query)
    if (prefix.isEmpty() && ranges.isEmpty()) return inline
    return androidx.compose.ui.text.buildAnnotatedString {
        append(prefix)
        append(inline)
        ranges.forEach { r ->
            val isActive = active != null && active.start == r.first && active.end == r.last + 1
            addStyle(if (isActive) strong else all, prefix.length + r.first, prefix.length + r.last + 1)
        }
    }
}

/** Texto del cuerpo que, si lleva la coincidencia activa, dice a qué altura de la pantalla está. */
@Composable
private fun FindableText(
    text: androidx.compose.ui.text.AnnotatedString,
    activeOffset: Int?,
    onActiveTop: ((Float) -> Unit)?,
    style: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier
) {
    var layout by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val reports = activeOffset != null && onActiveTop != null
    Text(
        text = text,
        style = style,
        color = color,
        onTextLayout = { layout = it },
        modifier = modifier.then(
            if (reports) {
                Modifier.onGloballyPositioned { coords ->
                    val l = layout ?: return@onGloballyPositioned
                    val length = l.layoutInput.text.length
                    if (length == 0) return@onGloballyPositioned
                    val top = l.getBoundingBox(activeOffset!!.coerceIn(0, length - 1)).top
                    onActiveTop!!(coords.localToRoot(androidx.compose.ui.geometry.Offset(0f, top)).y)
                }
            } else Modifier
        )
    )
}

private fun parseInlineMarkdown(
    text: String,
    linkColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    codeBg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified
): androidx.compose.ui.text.AnnotatedString {
    return androidx.compose.ui.text.buildAnnotatedString {
        var cursor = 0
        for (match in inlineMarkdownRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val bold = match.groupValues[1]
            val italic = match.groupValues[2]
            val code = match.groupValues[3]
            val linkText = match.groupValues[4]
            val linkUrl = match.groupValues[5]
            when {
                bold.isNotEmpty() -> {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(bold)
                    pop()
                }
                italic.isNotEmpty() -> {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontStyle = FontStyle.Italic))
                    append(italic)
                    pop()
                }
                code.isNotEmpty() -> {
                    pushStyle(
                        androidx.compose.ui.text.SpanStyle(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            background = codeBg
                        )
                    )
                    append(code)
                    pop()
                }
                linkText.isNotEmpty() -> {
                    if (linkUrl.startsWith("http://") || linkUrl.startsWith("https://")) {
                        pushLink(androidx.compose.ui.text.LinkAnnotation.Url(linkUrl))
                    }
                    pushStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = linkColor,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        )
                    )
                    append(linkText)
                    pop()
                    if (linkUrl.startsWith("http://") || linkUrl.startsWith("https://")) {
                        pop()
                    }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

const val HEADER_BRAND_TAG = "header_brand"
const val HEADER_DATE_TAG = "header_date"
const val HEADER_PROFILE_TAG = "header_profile"

/** Logo de Pulse (las líneas de titular del icono): cuerpo del color del texto, para que se vea en claro y oscuro, y el acento terracota. */
@Composable
internal fun PulseMark() {
    Box(modifier = Modifier.size(width = HEADER_MARK_WIDTH, height = 25.dp)) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_pulse_mark_body),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface
        )
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_pulse_mark_accent),
            contentDescription = null,
            tint = androidx.compose.ui.graphics.Color(0xFFB86B4B)
        )
    }
}
