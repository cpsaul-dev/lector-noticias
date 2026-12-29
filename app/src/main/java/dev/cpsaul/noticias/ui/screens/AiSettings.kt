package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.AiHubIssue
import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.ui.components.SettingsDivider
import dev.cpsaul.noticias.ui.components.SettingsGroup
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.viewmodel.NewsUiState

/**
 * Ajustes › IA (2.7.1): una sola tarjeta. Arriba, la fuente elegida y qué le falta; debajo, solo lo de esa fuente.
 * Antes se veían las dos a la vez y el estado decía «Sin motor activo · modo determinista», sin decir qué hacer.
 */
@Composable
internal fun AiSourceSettings(
    uiState: NewsUiState,
    onSelectSource: (AiSourceMode) -> Unit,
    onReviewConsent: () -> Unit,
    onSignIn: () -> Unit,
    onCancelSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSelectModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onConnectAiHub: () -> Unit,
    onOpenAiHub: () -> Unit
) {
    val source = uiState.settings.aiSourceMode
    SettingsGroup {
        SettingsRow(
            icon = Icons.Default.AutoAwesome,
            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            title = stringResource(R.string.settings_ai_source),
            subtitle = aiStatusText(uiState)
        )
        AiSourcePicker(source, onSelectSource)
        when (source) {
            AiSourceMode.AIHUB -> AiHubRow(uiState.aiHubIssue, onConnectAiHub, onOpenAiHub)
            AiSourceMode.CHATGPT_OAUTH -> {
                if (!uiState.settings.chatGptConsentAccepted) ConsentRow(onReviewConsent)
                ChatGptAccountRow(uiState, onSignIn, onCancelSignIn, onSignOut)
                if (uiState.chatGptSession != null) {
                    ChatGptModels(uiState.chatGptModels, uiState.settings.chatGptModel, onSelectModel, onRefreshModels)
                }
            }
            AiSourceMode.DISABLED -> Unit
        }
    }
}

/** Qué fuente se usa o qué falta para poder usarla. */
@Composable
private fun aiStatusText(uiState: NewsUiState): String {
    val session = uiState.chatGptSession
    return when (uiState.settings.aiSourceMode) {
        AiSourceMode.DISABLED -> stringResource(R.string.settings_ai_source_disabled)
        AiSourceMode.AIHUB -> if (uiState.aiHubConnected) {
            stringResource(R.string.settings_ai_status_ready, stringResource(R.string.settings_ai_source_nucleo))
        } else {
            stringResource(R.string.settings_ai_status_aihub)
        }
        AiSourceMode.CHATGPT_OAUTH -> when {
            !uiState.settings.chatGptConsentAccepted -> stringResource(R.string.settings_ai_status_consent)
            session == null -> stringResource(R.string.settings_ai_status_sign_in)
            !session.hasPlanUsagePermission -> stringResource(R.string.settings_ai_status_no_plan)
            else -> stringResource(R.string.settings_ai_status_ready, stringResource(R.string.settings_ai_source_chatgpt))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiSourcePicker(source: AiSourceMode, onSelect: (AiSourceMode) -> Unit) {
    val options = listOf(
        AiSourceMode.AIHUB to R.string.settings_ai_source_nucleo,
        AiSourceMode.CHATGPT_OAUTH to R.string.settings_ai_source_chatgpt,
        AiSourceMode.DISABLED to R.string.settings_ai_source_none_short
    )
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
    ) {
        options.forEachIndexed { idx, (mode, label) ->
            SegmentedButton(
                selected = source == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                icon = {}
            ) {
                Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AiHubRow(issue: AiHubIssue?, onConnect: () -> Unit, onOpen: () -> Unit) {
    SettingsDivider()
    SettingsRow(
        icon = Icons.Default.AutoAwesome,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.settings_aihub_title),
        subtitle = stringResource(
            when (issue) {
                null -> R.string.settings_aihub_connected
                AiHubIssue.NOT_INSTALLED -> R.string.settings_aihub_not_installed
                AiHubIssue.INCOMPATIBLE -> R.string.settings_aihub_incompatible
                AiHubIssue.NOT_PAIRED -> R.string.settings_aihub_not_paired
                AiHubIssue.CERT_CHANGED -> R.string.settings_aihub_cert_changed
                AiHubIssue.RULES_EXPANDED -> R.string.settings_aihub_rules_expanded
                AiHubIssue.NOT_RESPONDING -> R.string.settings_aihub_not_responding
            }
        ),
        trailing = when (issue) {
            AiHubIssue.NOT_INSTALLED -> null
            AiHubIssue.NOT_PAIRED, AiHubIssue.CERT_CHANGED -> {
                { RowAction(R.string.settings_aihub_connect, onConnect) }
            }
            // Lo demás se arregla dentro de AiHub.
            else -> {
                { RowAction(R.string.settings_aihub_open, onOpen) }
            }
        }
    )
}

@Composable
private fun ConsentRow(onReview: () -> Unit) {
    SettingsDivider()
    SettingsRow(
        icon = Icons.Default.AutoAwesome,
        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        title = stringResource(R.string.settings_chatgpt_consent),
        subtitle = stringResource(R.string.settings_chatgpt_consent_pending),
        trailing = { RowAction(R.string.settings_chatgpt_consent_review, onReview) }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatGptAccountRow(uiState: NewsUiState, onSignIn: () -> Unit, onCancel: () -> Unit, onSignOut: () -> Unit) {
    val session = uiState.chatGptSession
    SettingsDivider()
    SettingsRow(
        icon = Icons.Default.AccountCircle,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.settings_chatgpt_title),
        subtitle = when {
            uiState.isAuthInProgress -> stringResource(R.string.settings_chatgpt_waiting)
            session != null -> session.email ?: stringResource(R.string.chatgpt_connected_msg)
            else -> stringResource(R.string.settings_chatgpt_sub)
        },
        trailing = {
            when {
                // Como el botón de IA: gira mientras espera y, al tocarlo, se para.
                uiState.isAuthInProgress -> {
                    val cancel = stringResource(R.string.action_cancel)
                    IconButton(onClick = onCancel, modifier = Modifier.semantics { contentDescription = cancel }) {
                        LoadingIndicator(modifier = Modifier.size(24.dp))
                    }
                }
                session != null -> RowAction(R.string.settings_chatgpt_sign_out, onSignOut, MaterialTheme.colorScheme.error)
                else -> RowAction(R.string.settings_chatgpt_connect, onSignIn)
            }
        }
    )
}

/** Los modelos de la cuenta (`/v1/models`). Si no se han podido leer se dice: nunca una lista inventada. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatGptModels(models: List<String>, selected: String, onSelect: (String) -> Unit, onRefresh: () -> Unit) {
    SettingsDivider()
    if (models.isEmpty()) {
        SettingsRow(
            icon = Icons.Default.Tune,
            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = stringResource(R.string.settings_chatgpt_model),
            subtitle = stringResource(R.string.settings_chatgpt_models_unknown),
            trailing = { RowAction(R.string.settings_chatgpt_models_load, onRefresh) }
        )
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gap, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_chatgpt_model),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            models.forEach { model ->
                FilterChip(
                    selected = selected == model,
                    onClick = { onSelect(model) },
                    label = { Text(model, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

@Composable
private fun RowAction(label: Int, onClick: () -> Unit, color: Color = Color.Unspecified) {
    TextButton(onClick = onClick) {
        Text(stringResource(label), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
