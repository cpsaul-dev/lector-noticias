package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.OutletIcons
import dev.cpsaul.noticias.data.local.SavedArchiveFeed
import dev.cpsaul.noticias.domain.engine.ArticleAge
import dev.cpsaul.noticias.domain.engine.OutletSites
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText
import kotlinx.coroutines.delay

/**
 * La hora para «3 h» y «2 d». Avanza cada minuto con la app en pantalla; cada tarjeta solo se repinta
 * si cambia lo que pone.
 */
object NewsClock {
    private val nowState = mutableLongStateOf(System.currentTimeMillis())
    val now: Long get() = nowState.longValue

    suspend fun run() {
        while (true) {
            nowState.longValue = System.currentTimeMillis()
            delay(60_000L)
        }
    }
}

/** Icono redondo del medio, o su inicial si no tiene. El nombre va siempre al lado: TalkBack no lo lee dos veces. */
@Composable
internal fun OutletIcon(article: ArticleEntity, name: String, size: Dp, modifier: Modifier = Modifier) {
    val state = remember(article.feedId, article.url) {
        // La fuente de un guardado pudo borrarse: queda el icono de su web.
        if (article.feedId == SavedArchiveFeed.ID) OutletIcons.ofHost(OutletSites.hostKey(article.url).orEmpty())
        else OutletIcons.ofFeed(article.feedId)
    }
    val icon by state
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        val bitmap = icon
        if (bitmap != null) {
            Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (OutletIcons.loaded.value) {
            // La letra sigue al círculo, no al tamaño de letra del sistema: no puede salirse.
            val fontSize = with(LocalDensity.current) { (size * 0.52f).toSp() }
            Text(
                text = remember(name) { OutletSites.initial(name) },
                style = FiordoText.sourceName.copy(fontSize = fontSize, lineHeight = fontSize),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Lo que se ve («3 h») y lo que lee TalkBack («hace 3 horas»). */
private data class AgeText(val shown: String, val spoken: String)

@Composable
private fun articleAge(publishedAt: Long): AgeText {
    val age by remember(publishedAt) { derivedStateOf { ArticleAge.of(publishedAt, NewsClock.now) } }
    return when (val a = age) {
        ArticleAge.Unknown -> AgeText("", "")
        ArticleAge.Now -> stringResource(R.string.age_now).let { AgeText(it, it) }
        is ArticleAge.Minutes -> AgeText(
            stringResource(R.string.age_minutes, a.value),
            pluralStringResource(R.plurals.age_minutes_spoken, a.value, a.value)
        )
        is ArticleAge.Hours -> AgeText(
            stringResource(R.string.age_hours, a.value),
            pluralStringResource(R.plurals.age_hours_spoken, a.value, a.value)
        )
        is ArticleAge.Days -> AgeText(
            stringResource(R.string.age_days, a.value),
            pluralStringResource(R.plurals.age_days_spoken, a.value, a.value)
        )
        ArticleAge.Older -> {
            val locale = LocalConfiguration.current.locales[0]
            val date = remember(publishedAt, locale) {
                val zone = java.time.ZoneId.systemDefault()
                val day = java.time.Instant.ofEpochMilli(publishedAt).atZone(zone)
                val sameYear = day.year == java.time.LocalDate.now(zone).year
                java.time.format.DateTimeFormatter.ofPattern(if (sameYear) "d MMM" else "d MMM yyyy", locale).format(day)
            }
            AgeText(date, date)
        }
    }
}

/** Bajo el titular, en todas las listas: icono, medio y antigüedad («Xataka · 1 d»). Siempre en una línea. */
@Composable
internal fun ArticleSourceRow(
    article: ArticleEntity,
    sourceName: String,
    modifier: Modifier = Modifier,
    /** «Opinión» o «Sátira», para no leerla como noticia. */
    kindLabel: String? = null
) {
    val age = articleAge(article.publishedAt)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutletIcon(article = article, name = sourceName, size = 22.dp)
        NameAndDetail(
            name = sourceName.trim(),
            detail = listOfNotNull(kindLabel, age.shown),
            spokenDetail = listOfNotNull(kindLabel, age.spoken),
            style = FiordoText.sourceName
        )
    }
}

/**
 * El detalle se ve entero y el nombre se corta si no cabe; con letra muy grande, el nombre conserva al
 * menos la mitad de la línea y se corta el detalle.
 */
@Composable
private fun NameAndDetail(name: String, detail: List<String>, spokenDetail: List<String>, style: TextStyle) {
    val shown = detail.filter { it.isNotBlank() }.joinToString("") { " · $it" }
    val spoken = spokenDetail.filter { it.isNotBlank() }.joinToString(", ")
    Layout(
        content = {
            Text(
                text = name,
                style = style,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = shown,
                style = style,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { if (spoken.isNotBlank()) contentDescription = spoken }
            )
        }
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val nameWidth = minOf(measurables[0].maxIntrinsicWidth(constraints.maxHeight), constraints.maxWidth / 2)
        val detailPlaceable = measurables[1].measure(loose.copy(maxWidth = constraints.maxWidth - nameWidth))
        val namePlaceable = measurables[0].measure(loose.copy(maxWidth = constraints.maxWidth - detailPlaceable.width))
        layout(namePlaceable.width + detailPlaceable.width, maxOf(namePlaceable.height, detailPlaceable.height)) {
            namePlaceable.placeRelative(0, 0)
            detailPlaceable.placeRelative(namePlaceable.width, 0)
        }
    }
}

/** En el lector, sobre el titular: icono, medio y debajo la antigüedad y el tiempo de lectura. Tocarlo abre la ficha del medio. */
@Composable
internal fun ReaderSourceHeader(
    article: ArticleEntity,
    sourceName: String,
    readingMinutes: Int,
    kindLabel: String?,
    onOpenOutlet: () -> Unit
) {
    val age = articleAge(article.publishedAt)
    val reading = stringResource(R.string.reading_time_long, readingMinutes)
    val spoken = listOfNotNull(kindLabel, age.spoken, reading).filter { it.isNotBlank() }.joinToString(", ")
    Row(
        modifier = Modifier
            .heightIn(min = Fiordo.minTouch)
            .clip(Fiordo.cornerSmall)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.outlet_open_profile, sourceName), onClick = onOpenOutlet),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutletIcon(article = article, name = sourceName, size = 32.dp)
        Column {
            Text(
                text = sourceName.trim(),
                style = FiordoText.sourceName,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(kindLabel, age.shown, reading).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = spoken }
            )
        }
    }
}
