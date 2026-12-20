package dev.cpsaul.noticias.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

data class NavDestination(
    val index: Int,
    val labelRes: Int,
    val icon: ImageVector
)

/**
 * §1 y §2 Cabecera principal, en texto (1.29, opción A «Texto, como un periódico»): sin iconos de Material.
 * Con [showBrand] (Portada y Artículos) es la mancheta de un diario: arriba las acciones escritas
 * ([leadingActions] a la izquierda, [actions] a la derecha), «Pulse» centrado en serif con su logo,
 * un filete, la fecha en versalitas con «Perfil» enfrente y un filete grueso que cierra la cabecera.
 * Sin él (Aprender), el título de la sección con la fecha encima y las acciones escritas a la derecha.
 */
@Composable
fun MainHeader(
    title: String,
    onProfileClick: () -> Unit,
    applyStatusBarsPadding: Boolean = true,
    showBrand: Boolean = false,
    leadingActions: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val datePattern = stringResource(R.string.fecha_cabecera)
    val formattedDate = remember(locale, datePattern) {
        runCatching {
            LocalDate.now()
                .format(DateTimeFormatter.ofPattern(datePattern, locale))
                .replaceFirstChar { it.titlecase(locale) }
        }.getOrDefault("")
    }
    val profileLabel = stringResource(R.string.nav_profile)
    val ink = MaterialTheme.colorScheme.onSurface

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (applyStatusBarsPadding) it.statusBarsPadding() else it }
    ) {
        if (showBrand) {
            // Fila de acciones escritas: «Escuchar» a la izquierda, «Buscar» a la derecha
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leadingActions()
                Spacer(modifier = Modifier.weight(1f))
                actions()
            }
            // Mancheta: logo y «Pulse» centrados
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Fiordo.gutter)
                    .testTag(HEADER_BRAND_TAG),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PulseMark()
                Text(
                    text = title,
                    style = FiordoText.mastheadEditorial,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = Fiordo.gutter),
                thickness = 1.dp,
                color = ink
            )
            // Fecha en versalitas y «Perfil» enfrente, como la línea de fecha de un diario
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Fiordo.gutter, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formattedDate.uppercase(locale),
                    style = FiordoText.eyebrow,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(HEADER_DATE_TAG)
                )
                EditorialTextAction(
                    text = profileLabel,
                    onClick = onProfileClick,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(HEADER_PROFILE_TAG)
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = Fiordo.gutter),
                thickness = 2.dp,
                color = ink
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(start = Fiordo.gutter, end = 12.dp),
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
                EditorialTextAction(
                    text = profileLabel,
                    onClick = onProfileClick,
                    modifier = Modifier.testTag(HEADER_PROFILE_TAG)
                )
            }
        }
    }
}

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

/**
 * Renderizador limpio de Markdown local (encabezados H1–H3, citas, listas, párrafos e imagen local).
 */
@Composable
fun MarkdownArticleBody(
    markdown: String,
    imageLocalPath: String?,
    modifier: Modifier = Modifier,
    imageContentDescription: String? = null,
    /** Lo que va debajo de cada bloque (p. ej. las notas de «Puntos discutibles»), por su índice. */
    afterBlock: (@Composable (Int) -> Unit)? = null,
    /** «Buscar en el artículo» (1.21.0): lo buscado se resalta en todo el texto. */
    findQuery: String = "",
    /** La coincidencia en la que estás, resaltada con más fuerza. */
    activeFindHit: dev.cpsaul.noticias.domain.engine.ReaderFind.Hit? = null,
    /** Altura en pantalla (px, desde arriba) de la coincidencia activa, para llevarla a la vista. */
    onActiveFindTop: ((Float) -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!imageLocalPath.isNullOrBlank()) {
            val bitmap = rememberScaledFileBitmap(imageLocalPath, maxDimensionPx = 1080)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = imageContentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(Fiordo.cornerCard)
                )
            }
        }

        val blocks = remember(markdown) { dev.cpsaul.noticias.ai.ArticleNotesBuilder.blocks(markdown) }
        val bodyStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = androidx.compose.ui.unit.TextUnit(26f, androidx.compose.ui.unit.TextUnitType.Sp))
        val linkColor = MaterialTheme.colorScheme.primary
        val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
        val orderedListRegex = Regex("""^\d+\.\s+""")
        val findAll = androidx.compose.ui.text.SpanStyle(
            background = MaterialTheme.colorScheme.tertiaryContainer,
            color = MaterialTheme.colorScheme.onTertiaryContainer
        )
        val findActive = androidx.compose.ui.text.SpanStyle(
            background = MaterialTheme.colorScheme.primary,
            color = MaterialTheme.colorScheme.onPrimary
        )
        blocks.forEachIndexed { blockIndex, block ->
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
                    inline = parseInlineMarkdown(block.removePrefix("### "), linkColor, codeBg),
                    style = FiordoText.bodyHeading3,
                    modifier = Modifier.semantics { heading() }
                )
                block.startsWith("## ") -> Findable(
                    segment = 0,
                    inline = parseInlineMarkdown(block.removePrefix("## "), linkColor, codeBg),
                    style = FiordoText.bodyHeading2,
                    modifier = Modifier.semantics { heading() }
                )
                block.startsWith("# ") -> Findable(
                    segment = 0,
                    inline = parseInlineMarkdown(block.removePrefix("# "), linkColor, codeBg),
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
                        inline = parseInlineMarkdown(block.removePrefix("> "), linkColor, codeBg),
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
                                inline = parseInlineMarkdown(line, linkColor, codeBg),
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
                                inline = parseInlineMarkdown(clean, linkColor, codeBg),
                                prefix = "${idx + 1}. ",
                                style = bodyStyle,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
                else -> Findable(
                    segment = 0,
                    inline = parseInlineMarkdown(block, linkColor, codeBg),
                    style = bodyStyle
                )
            }
            afterBlock?.invoke(blockIndex)
        }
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
    val pattern = Regex("""\*\*(.+?)\*\*|\*(.+?)\*|`([^`]+)`|\[([^\]]+)]\(([^)]+)\)""")
    return androidx.compose.ui.text.buildAnnotatedString {
        var cursor = 0
        for (match in pattern.findAll(text)) {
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
private fun PulseMark() {
    Box(modifier = Modifier.size(width = 26.dp, height = 25.dp)) {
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
