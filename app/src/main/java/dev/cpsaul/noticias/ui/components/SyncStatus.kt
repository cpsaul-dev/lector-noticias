package dev.cpsaul.noticias.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo
import kotlinx.coroutines.delay

/** Lo que se ve el icono al tirar de la lista: solo confirma el gesto. */
private const val PULL_CONFIRM_MS = 600L

/**
 * Tirar para actualizar sin tapar las noticias (1.34.0). El icono flotante confirma el gesto y se va;
 * no espera a que acabe la sincronización, que se ve en la cabecera ([SyncRing]). Antes se quedaba encima de la
 * lista todo el rato, y sin red (todo falla en un instante) podía no irse.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToSync(
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable BoxScope.() -> Unit
) {
    var confirming by remember { mutableStateOf(false) }
    LaunchedEffect(confirming) {
        if (confirming) {
            delay(PULL_CONFIRM_MS)
            confirming = false
        }
    }
    PullToRefreshBox(
        isRefreshing = confirming,
        onRefresh = {
            confirming = true
            onSync()
        },
        state = state,
        modifier = modifier.fillMaxSize(),
        content = content
    )
}

internal const val SYNC_RING_TAG = "sync_ring"

/**
 * Círculo a la derecha del nombre mientras se actualiza (1.43.1, lo eligió Saúl). Reserva siempre su
 * sitio: al empezar y al acabar de cargar no se mueve nada, ni las noticias ni las pestañas de tablet.
 */
@Composable
fun SyncRing(isSyncing: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.sync_in_progress)
    Box(modifier = modifier.size(18.dp)) {
        if (isSyncing) {
            CircularProgressIndicator(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(SYNC_RING_TAG)
                    .semantics { contentDescription = label },
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                strokeWidth = 2.5.dp
            )
        }
    }
}

/** Aviso discreto, en una línea y dentro de la página (no flota): se ve lo guardado. */
@Composable
fun OfflineNotice(modifier: Modifier = Modifier, sideMargin: androidx.compose.ui.unit.Dp = Fiordo.gutter) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = sideMargin, vertical = Fiordo.gapSmall)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Fiordo.gapSmall)
    ) {
        Icon(
            imageVector = Icons.Outlined.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(R.string.offline_notice),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
