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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.UserProfile
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class NavDestination(
    val index: Int,
    val labelRes: Int,
    val icon: ImageVector
)

/**
 * §1 y §2 Cabecera principal: fila de 72 dp bajo barra de estado y avatar redondo de 40 dp a 12 dp del borde derecho.
 * Con [showBrand] (Portada y Artículos) es la mancheta del periódico: logo y «Pulse» a la izquierda y la fecha
 * debajo. Sin él (Aprender), el título de la sección con la fecha encima.
 */
@Composable
fun MainHeader(
    title: String,
    profile: UserProfile,
    onProfileClick: () -> Unit,
    applyStatusBarsPadding: Boolean = true,
    showBrand: Boolean = false,
    actions: @Composable () -> Unit = {}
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (applyStatusBarsPadding) it.statusBarsPadding() else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val dateText: @Composable () -> Unit = {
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
                }
                val titleText: @Composable () -> Unit = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 28.sp,
                            letterSpacing = (-0.5).sp
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showBrand) {
                    // Mancheta: logo a la izquierda del nombre y la fecha debajo
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag(HEADER_BRAND_TAG)
                    ) {
                        PulseMark()
                        titleText()
                    }
                    dateText()
                } else {
                    // Fiordo: fecha discreta encima y titular en negrita
                    dateText()
                    titleText()
                }
            }
            actions()
            Spacer(modifier = Modifier.width(4.dp))
            val profileLabel = stringResource(R.string.nav_profile)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onProfileClick)
                    // TalkBack dice «Perfil» en vez de las iniciales del avatar.
                    .clearAndSetSemantics {
                        contentDescription = profileLabel
                        role = Role.Button
                        onClick { onProfileClick(); true }
                    },
                contentAlignment = Alignment.Center
            ) {
                Avatar(photo = profile.photoBytes, name = profile.displayName, size = 40.dp)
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
    imageContentDescription: String? = null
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
                        .clip(RoundedCornerShape(16.dp))
                )
            }
        }

        val blocks = remember(markdown) {
            markdown.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        }
        val bodyStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = androidx.compose.ui.unit.TextUnit(26f, androidx.compose.ui.unit.TextUnitType.Sp))
        val linkColor = MaterialTheme.colorScheme.primary
        val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
        val orderedListRegex = Regex("""^\d+\.\s+""")
        blocks.forEach { block ->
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
                        shape = RoundedCornerShape(10.dp),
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
                block.startsWith("### ") -> Text(
                    text = parseInlineMarkdown(block.removePrefix("### "), linkColor, codeBg),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                block.startsWith("## ") -> Text(
                    text = parseInlineMarkdown(block.removePrefix("## "), linkColor, codeBg),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                block.startsWith("# ") -> Text(
                    text = parseInlineMarkdown(block.removePrefix("# "), linkColor, codeBg),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = dev.cpsaul.noticias.ui.theme.EditorialSerifFamily
                    ),
                    fontWeight = FontWeight.Bold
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
                    Text(
                        text = parseInlineMarkdown(block.removePrefix("> "), linkColor, codeBg),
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
                        lines.forEach { line ->
                            Text(
                                text = androidx.compose.ui.text.buildAnnotatedString {
                                    append("• ")
                                    append(parseInlineMarkdown(line, linkColor, codeBg))
                                },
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
                            Text(
                                text = androidx.compose.ui.text.buildAnnotatedString {
                                    append("${idx + 1}. ")
                                    append(parseInlineMarkdown(clean, linkColor, codeBg))
                                },
                                style = bodyStyle,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
                else -> Text(
                    text = parseInlineMarkdown(block, linkColor, codeBg),
                    style = bodyStyle
                )
            }
        }
    }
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

/** Logo de Pulse (el periódico del icono): cuerpo del color del texto, para que se vea en claro y oscuro, y el acento terracota. */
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
