package dev.cpsaul.noticias.ui.screens

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.BorderStroke
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Bookmark
import androidx.core.os.LocaleListCompat
import dev.cpsaul.noticias.BuildConfig
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ui.theme.Fiordo
import dev.cpsaul.noticias.ui.theme.FiordoText
import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.data.local.FactCheckConfig
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.data.local.UserProfile
import dev.cpsaul.noticias.ui.components.Avatar
import dev.cpsaul.noticias.ui.components.SettingsDivider
import dev.cpsaul.noticias.ui.components.SettingsGroup
import dev.cpsaul.noticias.ui.components.SettingsIconTile
import dev.cpsaul.noticias.ui.components.SettingsRow
import dev.cpsaul.noticias.ui.components.SettingsSectionLabel
import dev.cpsaul.noticias.ui.components.SubScreenTopAppBar
import dev.cpsaul.noticias.ui.viewmodel.NewsUiState

/**
 * §4.1 Pantalla de Perfil con avatar editable (`PickVisualMedia`), nombre editable y entrada a Ajustes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    profile: UserProfile,
    feedsCount: Int,
    onBack: () -> Unit,
    onOpenFeedsManage: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetName: (String) -> Unit,
    onSetPhoto: (Uri) -> Unit,
    onRemovePhoto: () -> Unit,
    savedArticles: List<dev.cpsaul.noticias.data.local.ArticleEntity> = emptyList(),
    feedTitlesById: Map<String, String> = emptyMap(),
    onOpenSavedArticle: (dev.cpsaul.noticias.data.local.ArticleEntity) -> Unit = {},
    onOpenAllSaved: () -> Unit = {},
    /** Listas de lectura (1.16.0): «Leer luego» y las listas por tema, con cuántos artículos tienen. */
    readingLists: List<dev.cpsaul.noticias.data.local.ReadingListEntity> = emptyList(),
    readingListCounts: Map<String, Int> = emptyMap(),
    onOpenReadingList: (listId: String) -> Unit = {},
    onCreateReadingList: (name: String) -> Unit = {}
) {
    var showNameDialog by remember { mutableStateOf(false) }
    var showNewList by remember { mutableStateOf(false) }
    var showPhotoDialog by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onSetPhoto(uri)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.nav_profile),
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Spacer(modifier = Modifier.height(16.dp))
                // El círculo solo recorta la foto: la insignia de cámara va encima y se ve entera.
                val avatarInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clickable(
                            interactionSource = avatarInteraction,
                            indication = ripple(bounded = false, radius = 52.dp),
                            role = Role.Button
                        ) {
                            if (profile.photoBytes != null) {
                                showPhotoDialog = true
                            } else {
                                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        }
                ) {
                    Box(modifier = Modifier.size(96.dp).clip(CircleShape)) {
                        Avatar(photo = profile.photoBytes, name = profile.displayName, size = 96.dp)
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        border = BorderStroke(3.dp, MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .size(34.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = 2.dp, y = 2.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = stringResource(R.string.profile_photo_dialog_title),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = profile.displayName.ifBlank { stringResource(R.string.profile_default_title) },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal)
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Fiordo: los Guardados viven en el Perfil (la píldora de navegación muestra Buscar)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Fiordo.gutter + Fiordo.gap, end = Fiordo.gutter, top = Fiordo.gap, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.nav_saved).uppercase(),
                        style = FiordoText.sectionLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (savedArticles.isNotEmpty()) {
                        TextButton(onClick = onOpenAllSaved) {
                            Text(stringResource(R.string.profile_saved_see_all_count, savedArticles.size), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                SettingsGroup {
                    if (savedArticles.isEmpty()) {
                        Text(
                            text = stringResource(R.string.saved_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        savedArticles.take(3).forEachIndexed { index, article ->
                            if (index > 0) SettingsDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onOpenSavedArticle(article) }
                                    .padding(horizontal = Fiordo.gap, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (!article.imageLocalPath.isNullOrBlank()) {
                                    LocalThumbnail(
                                        imageLocalPath = article.imageLocalPath,
                                        cornerRadius = 8.dp,
                                        modifier = Modifier.size(48.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(Fiordo.cornerSmall)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    val source = feedTitlesById[article.feedId] ?: article.author.orEmpty()
                                    if (source.isNotBlank()) {
                                        Text(
                                            text = source.uppercase(),
                                            style = FiordoText.eyebrow,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = article.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Listas de lectura (1.16.0)
            item {
                SettingsSectionLabel(stringResource(R.string.reading_lists_title))
                SettingsGroup {
                    readingLists.forEach { list ->
                        SettingsRow(
                            icon = if (list.id == dev.cpsaul.noticias.data.local.ReadingLists.READ_LATER) {
                                Icons.Default.Schedule
                            } else {
                                Icons.AutoMirrored.Filled.List
                            },
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = dev.cpsaul.noticias.ui.components.readingListName(list),
                            value = (readingListCounts[list.id] ?: 0).toString(),
                            showChevron = true,
                            onClick = { onOpenReadingList(list.id) }
                        )
                        SettingsDivider()
                    }
                    SettingsRow(
                        icon = Icons.Default.Add,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.reading_list_new),
                        onClick = { showNewList = true }
                    )
                }
            }

            item {
                SettingsSectionLabel(stringResource(R.string.profile_section_reading))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Person,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = stringResource(R.string.profile_name_row),
                        value = profile.displayName.ifBlank { stringResource(R.string.profile_name_optional) },
                        showChevron = true,
                        onClick = { showNameDialog = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.RssFeed,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        title = stringResource(R.string.feed_manage_title),
                        // Solo el número: «18 fuentes» empujaba el título a dos líneas.
                        value = feedsCount.toString(),
                        showChevron = true,
                        onClick = onOpenFeedsManage
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Settings,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.nav_settings),
                        showChevron = true,
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }

    if (showNewList) {
        dev.cpsaul.noticias.ui.components.ReadingListNameDialog(
            title = stringResource(R.string.reading_list_new),
            initial = "",
            onConfirm = { name ->
                onCreateReadingList(name)
                showNewList = false
            },
            onDismiss = { showNewList = false }
        )
    }

    if (showNameDialog) {
        var draft by remember(profile.displayName) { mutableStateOf(profile.displayName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(R.string.profile_name_row)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 40) draft = it },
                    label = { Text(stringResource(R.string.profile_name_prompt)) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSetName(draft)
                    showNameDialog = false
                }) {
                    Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showPhotoDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoDialog = false },
            title = { Text(stringResource(R.string.profile_photo_dialog_title)) },
            text = { Text(stringResource(R.string.profile_photo_dialog_body)) },
            confirmButton = {
                Button(onClick = {
                    showPhotoDialog = false
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Text(stringResource(R.string.profile_photo_change), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPhotoDialog = false
                    onRemovePhoto()
                }) {
                    Text(stringResource(R.string.profile_photo_remove), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

/**
 * §3 Pantalla de Ajustes según ESTANDAR_DISENO.md:
 * Cuenta/ChatGPT OAuth → Fuentes/OPML → IA → Verificación → Apariencia (Tema + Idioma) → Privacidad → Datos → Acerca de.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: NewsUiState,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onStartChatGptSignIn: () -> Unit,
    onSignOutChatGpt: () -> Unit,
    onSelectAiSource: (AiSourceMode) -> Unit,
    onUpdateFactCheckConfig: ((FactCheckConfig) -> FactCheckConfig) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectReaderTextScale: (Float) -> Unit = {},
    onSetSaveErrorReports: (Boolean) -> Unit,
    onSetContinuousListening: (Boolean) -> Unit = {},
    onClearErrorReports: () -> Unit,
    onExportErrorReports: () -> Unit = {},
    onClearCaches: () -> Unit,
    onSyncNow: () -> Unit,
    onUpdateLearning: ((dev.cpsaul.noticias.data.local.LearningPreferences) -> dev.cpsaul.noticias.data.local.LearningPreferences) -> Unit = {},
    onDeleteLearningData: () -> Unit = {},
    onExportLearningJson: () -> Unit = {},
    onExportLearningCsv: () -> Unit = {},
    onSetChatGptEnabled: (Boolean) -> Unit = {},
    onSetChatGptConsent: (Boolean) -> Unit = {},
    onSelectChatGptModel: (String) -> Unit = {},
    onConnectAiHub: () -> Unit = {},
    onOpenAiHub: () -> Unit = {},
    /** Guarda la clave de DeepL (vacía = quitarla); true si se acaba de aceptar el aviso. */
    onSaveDeepLKey: (key: String, consentAccepted: Boolean) -> Unit = { _, _ -> },
    onRefreshDeepLUsage: () -> Unit = {},
    /** Idiomas para traducir en el móvil (1.38.0). */
    onRefreshTranslationLanguages: () -> Unit = {},
    onDownloadTranslationLanguage: (language: String, allowMobileData: Boolean) -> Unit = { _, _ -> },
    onDeleteTranslationLanguage: (language: String) -> Unit = {},
    isNetworkMetered: () -> Boolean = { true }
) {
    var showFactCheckDialog by remember { mutableStateOf(false) }
    // 1.13.0: clave de DeepL para traducir y aviso de una sola vez (el texto sale a DeepL).
    var showDeepLDialog by remember { mutableStateOf(false) }
    var pendingDeepLKey by remember { mutableStateOf<String?>(null) }
    val hasDeepLKey = uiState.settings.deepLApiKey.isNotBlank()
    androidx.compose.runtime.LaunchedEffect(hasDeepLKey) { if (hasDeepLKey) onRefreshDeepLUsage() }
    var showLearningPrivacyDialog by remember { mutableStateOf(false) }
    // Aviso de una sola vez antes de usar ChatGPT: lo que se manda a OpenAI.
    var showChatGptConsentDialog by remember { mutableStateOf(false) }
    var showDeleteLearningDialog by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val currentLocaleTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()

    val reportsValue = if (uiState.savedErrorReportsCount == 0) {
        stringResource(R.string.reports_none)
    } else {
        pluralStringResource(R.plurals.reports_count, uiState.savedErrorReportsCount, uiState.savedErrorReportsCount)
    }

    val activeLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val cacheMb = String.format(activeLocale, "%.1f MB", uiState.cacheSizeBytes / (1024.0 * 1024.0))

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.nav_settings),
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // 1. CUENTA Y CONEXIONES (Sign in with ChatGPT Open Source OAuth)
            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_ai))
                SettingsGroup {
                    val session = uiState.chatGptSession
                    SettingsRow(
                        icon = Icons.Default.AccountCircle,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = stringResource(R.string.settings_chatgpt_title),
                        subtitle = session?.email ?: stringResource(R.string.settings_chatgpt_sub),
                        trailing = {
                            when {
                                uiState.isAuthInProgress -> LoadingIndicator(modifier = Modifier.size(24.dp))
                                session != null -> TextButton(onClick = onSignOutChatGpt) {
                                    Text(stringResource(R.string.settings_chatgpt_sign_out), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                else -> TextButton(onClick = onStartChatGptSignIn) {
                                    Text(stringResource(R.string.settings_chatgpt_connect), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    )
                }
            }

            // 2. INTELIGENCIA ARTIFICIAL (control segmentado 1-toque §3.4)
            item {
                Spacer(modifier = Modifier.height(10.dp))
                SettingsGroup {
                    val aiStatusSubtitle = if (uiState.settings.aiSourceMode == AiSourceMode.DISABLED) {
                        stringResource(R.string.settings_ai_source_disabled)
                    } else if (uiState.isAiReady) {
                        stringResource(R.string.settings_ai_status_ready)
                    } else {
                        stringResource(R.string.settings_ai_status_fallback)
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsRow(
                            icon = Icons.Default.AutoAwesome,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = stringResource(R.string.settings_ai_source),
                            subtitle = aiStatusSubtitle
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            val aiOptions = listOf(
                                AiSourceMode.AIHUB to R.string.settings_ai_source_nucleo,
                                AiSourceMode.CHATGPT_OAUTH to R.string.settings_ai_source_chatgpt,
                                AiSourceMode.DISABLED to R.string.settings_ai_source_none_short
                            )
                            aiOptions.forEachIndexed { idx, (mode, labelRes) ->
                                SegmentedButton(
                                    selected = uiState.settings.aiSourceMode == mode,
                                    onClick = {
                                        if (mode == AiSourceMode.CHATGPT_OAUTH && !uiState.settings.chatGptConsentAccepted) {
                                            showChatGptConsentDialog = true
                                        } else {
                                            onSelectAiSource(mode)
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, aiOptions.size),
                                    icon = {}
                                ) {
                                    Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        // AiHub: estado del emparejamiento y botón para conectar o abrir AiHub (INTEGRACION, paso 5)
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Default.AutoAwesome,
                            iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            title = stringResource(R.string.settings_aihub_title),
                            subtitle = uiState.aiHubStatus ?: stringResource(R.string.settings_aihub_connected),
                            trailing = {
                                when {
                                    !uiState.aiHubInstalled -> Unit
                                    !uiState.aiHubConnected -> TextButton(onClick = onConnectAiHub) {
                                        Text(stringResource(R.string.settings_aihub_connect), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    else -> TextButton(onClick = onOpenAiHub) {
                                        Text(stringResource(R.string.settings_aihub_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        )
                        // ChatGPT elegido: sin interruptores. Si aún no se aceptó el envío a OpenAI, se pide una vez;
                        // con la sesión iniciada, el modelo.
                        val chatGptSelected = uiState.settings.aiSourceMode == AiSourceMode.CHATGPT_OAUTH
                        if (chatGptSelected && !uiState.settings.chatGptConsentAccepted) {
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Default.AutoAwesome,
                                iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_chatgpt_consent),
                                subtitle = stringResource(R.string.settings_chatgpt_consent_pending),
                                trailing = {
                                    TextButton(onClick = { showChatGptConsentDialog = true }) {
                                        Text(stringResource(R.string.settings_chatgpt_consent_review), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            )
                        }
                        if (chatGptSelected && uiState.chatGptSession != null) {
                            SettingsDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Fiordo.gap, vertical = 10.dp),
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
                                    // Los modelos de la cuenta (/v1/models); si aún no se saben, los de siempre.
                                    uiState.chatGptModels.ifEmpty {
                                        listOf("gpt-5.3-codex", "gpt-5.2-codex", "gpt-5.1-codex", "gpt-5-codex")
                                    }.forEach { modelId ->
                                        FilterChip(
                                            selected = uiState.settings.chatGptModel == modelId,
                                            onClick = { onSelectChatGptModel(modelId) },
                                            label = { Text(modelId, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2b. TRADUCCIÓN (DeepL con la clave del usuario; la única tarea que no usa la IA elegida)
            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_translation))
                SettingsGroup {
                    val usage = uiState.deepLUsage
                    val nf = java.text.NumberFormat.getIntegerInstance(activeLocale)
                    SettingsRow(
                        icon = Icons.Default.Translate,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = stringResource(R.string.settings_deepl_title),
                        subtitle = when {
                            !hasDeepLKey -> stringResource(R.string.settings_deepl_no_key)
                            usage != null -> stringResource(
                                R.string.settings_deepl_usage,
                                nf.format(usage.characterCount),
                                nf.format(usage.limit)
                            )
                            else -> stringResource(R.string.settings_deepl_key_saved)
                        },
                        showChevron = true,
                        onClick = { showDeepLDialog = true }
                    )
                    // 1.15.0: cuánto queda del cupo gratis de este mes, a la vista.
                    if (hasDeepLKey && usage != null) DeepLUsageBar(usage)
                    SettingsDivider()
                    OnDeviceTranslationRow(
                        languages = uiState.translationLanguages,
                        onRefresh = onRefreshTranslationLanguages,
                        onDownload = onDownloadTranslationLanguage,
                        onDelete = onDeleteTranslationLanguage,
                        isMetered = isNetworkMetered
                    )
                }
            }

            // 3. VERIFICACIÓN DE NOTICIAS (ClaimReview / Data Commons + Full Fact + Google Fact Check)
            item {
                val fc = uiState.settings.factCheckConfig
                SettingsSectionLabel(stringResource(R.string.settings_section_reading))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.FactCheck,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = stringResource(R.string.settings_fc_offline),
                        subtitle = stringResource(R.string.settings_fc_offline_sub),
                        trailing = {
                            Switch(
                                checked = fc.offlineCatalogEnabled,
                                onCheckedChange = { checked -> onUpdateFactCheckConfig { it.copy(offlineCatalogEnabled = checked) } }
                            )
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.FactCheck,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        title = stringResource(R.string.settings_fc_google),
                        subtitle = stringResource(R.string.settings_fc_google_sub),
                        trailing = {
                            Switch(
                                checked = fc.googleFactCheckEnabled,
                                onCheckedChange = { checked -> onUpdateFactCheckConfig { it.copy(googleFactCheckEnabled = checked) } }
                            )
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Tune,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.settings_fc_config_dialog),
                        showChevron = true,
                        onClick = { showFactCheckDialog = true }
                    )
                }
            }

            // 6b. APRENDER IDIOMAS (§2, §19): sección propia desde 1.7.0, antes iba dentro de «Lectura»
            item {
                val lp = uiState.settings.learning
                var showMoreLearning by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                SettingsSectionLabel(stringResource(R.string.learn_settings_section))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.School,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        title = stringResource(R.string.learning_enable_title),
                        subtitle = stringResource(R.string.learning_enable_sub),
                        trailing = {
                            Switch(
                                checked = lp.enabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable && !lp.privacyNoticeAccepted) {
                                        showLearningPrivacyDialog = true
                                    } else {
                                        onUpdateLearning { it.copy(enabled = wantEnable) }
                                    }
                                }
                            )
                        }
                    )
                    if (lp.enabled) {
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Fiordo.gap, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.learning_target_lang),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("de" to "Deutsch", "en" to "English", "es" to "Español", "fr" to "Français").forEach { (code, name) ->
                                    FilterChip(
                                        selected = lp.targetLanguage == code,
                                        onClick = { onUpdateLearning { it.copy(targetLanguage = code) } },
                                        label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.learning_cefr_level),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("A1", "A2", "B1", "B2", "C1", "C2").forEach { level ->
                                    FilterChip(
                                        selected = lp.cefrLevel == level,
                                        onClick = { onUpdateLearning { it.copy(cefrLevel = level) } },
                                        label = { Text(level, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.learn_goal_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = stringResource(R.string.learn_goal_setting_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DAILY_GOAL_OPTIONS.forEach { goal ->
                                    FilterChip(
                                        selected = lp.dailyReviewGoal == goal,
                                        onClick = { onUpdateLearning { it.copy(dailyReviewGoal = goal) } },
                                        label = { Text(goal.toString(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }
                        SettingsDivider()
                        // Voz de Austria aunque pida red (1.22.0): por defecto gana una voz sin red de Alemania
                        SettingsRow(
                            icon = Icons.Default.School,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = stringResource(R.string.learn_austrian_voice_title),
                            subtitle = stringResource(R.string.learn_austrian_voice_sub),
                            trailing = {
                                Switch(
                                    checked = lp.preferAustrianVoice,
                                    onCheckedChange = { on -> onUpdateLearning { it.copy(preferAustrianVoice = on) } }
                                )
                            }
                        )
                        SettingsDivider()
                        // «Más ajustes» (1.28.0): a la vista solo idioma, nivel, objetivo y voz; el resto, plegado
                        SettingsRow(
                            icon = Icons.Default.Tune,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(R.string.learn_more_settings),
                            subtitle = stringResource(R.string.learn_more_settings_sub),
                            onClick = { showMoreLearning = !showMoreLearning },
                            trailing = {
                                Icon(
                                    if (showMoreLearning) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                        if (showMoreLearning) {
                        SettingsDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Fiordo.gap, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.learning_explain_lang),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("es" to "Español", "en" to "English", "de" to "Deutsch", "fr" to "Français").forEach { (code, name) ->
                                    FilterChip(
                                        selected = lp.explanationLanguage == code,
                                        onClick = { onUpdateLearning { it.copy(explanationLanguage = code) } },
                                        label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                            // Cuántos repasos (1.24.0): la retención deseada de FSRS con palabras, sin porcentajes
                            Text(
                                text = stringResource(R.string.learn_retention_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = stringResource(R.string.learn_retention_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    0.85 to R.string.learn_retention_fewer,
                                    0.90 to R.string.learn_retention_normal,
                                    0.95 to R.string.learn_retention_more
                                ).forEach { (value, label) ->
                                    FilterChip(
                                        selected = kotlin.math.abs(lp.desiredRetention - value) < 0.02,
                                        onClick = { onUpdateLearning { it.copy(desiredRetention = value) } },
                                        label = { Text(stringResource(label), maxLines = 1) }
                                    )
                                }
                            }
                        }
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Default.School,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = stringResource(R.string.learn_four_grades_title),
                            subtitle = stringResource(R.string.learn_four_grades_sub),
                            trailing = {
                                Switch(
                                    checked = lp.fourGrades,
                                    onCheckedChange = { four -> onUpdateLearning { it.copy(fourGrades = four) } }
                                )
                            }
                        )
                        SettingsDivider()
                        // La traducción hablada al escuchar (uso raro) vive aquí; los subtítulos, en el reproductor
                        val spoken = lp.bimodalMode == dev.cpsaul.noticias.learning.model.BimodalMode.M5_ALTERNATING.name
                        SettingsRow(
                            icon = Icons.Default.School,
                            iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            title = stringResource(R.string.learning_spoken_translation_title),
                            subtitle = stringResource(R.string.learning_spoken_translation_sub),
                            trailing = {
                                Switch(
                                    checked = spoken,
                                    onCheckedChange = { on ->
                                        val mode = if (on) dev.cpsaul.noticias.learning.model.BimodalMode.M5_ALTERNATING else dev.cpsaul.noticias.learning.model.BimodalMode.OFF
                                        onUpdateLearning { it.copy(bimodalMode = mode.name) }
                                    }
                                )
                            }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Default.Language,
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            title = stringResource(R.string.learning_recs_title),
                            subtitle = stringResource(R.string.learning_recs_sub),
                            trailing = {
                                Switch(
                                    checked = lp.learningAwareRecommendations,
                                    onCheckedChange = { enabled ->
                                        onUpdateLearning { it.copy(learningAwareRecommendations = enabled) }
                                    }
                                )
                            }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Default.Share,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(R.string.learning_export_title),
                            trailing = {
                                Row {
                                    TextButton(onClick = onExportLearningJson) {
                                        Text(stringResource(R.string.learning_export_json_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = onExportLearningCsv) {
                                        Text(stringResource(R.string.learning_export_csv_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Default.Delete,
                            iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                            iconContentColor = MaterialTheme.colorScheme.onErrorContainer,
                            title = stringResource(R.string.learning_delete_data),
                            // Borra palabras, tarjetas y progreso: se pregunta antes (antes era un solo toque).
                            onClick = { showDeleteLearningDialog = true }
                        )
                        }
                    }
                }
            }

            // 3c. VOZ DE LECTURA: voz natural dentro de la app (Supertonic, sin red)
            naturalVoiceSettingsItem(
                continuousListening = uiState.settings.continuousListening,
                onSetContinuousListening = onSetContinuousListening
            )

            // 4. APARIENCIA (Tema segmentado a ancho completo + Idioma ES/EN)
            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_appearance))
                SettingsGroup {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsRow(
                            icon = Icons.Default.Palette,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(R.string.settings_theme)
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            val options = listOf(
                                ThemeMode.SYSTEM to R.string.settings_theme_system,
                                ThemeMode.LIGHT to R.string.settings_theme_light,
                                ThemeMode.DARK to R.string.settings_theme_dark
                            )
                            options.forEachIndexed { idx, (mode, labelRes) ->
                                SegmentedButton(
                                    selected = uiState.settings.themeMode == mode,
                                    onClick = { onSelectTheme(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                                    icon = {}
                                ) {
                                    Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    SettingsDivider()
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsRow(
                            icon = Icons.Default.FormatSize,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(R.string.settings_reader_text_size),
                            subtitle = stringResource(R.string.settings_reader_text_size_desc)
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            val scales = dev.cpsaul.noticias.data.local.AppPreferences.READER_TEXT_SCALES
                            scales.forEachIndexed { idx, scale ->
                                SegmentedButton(
                                    selected = kotlin.math.abs(uiState.settings.readerTextScale - scale) < 0.01f,
                                    onClick = { onSelectReaderTextScale(scale) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, scales.size),
                                    icon = {}
                                ) {
                                    Text(stringResource(R.string.settings_reader_text_size_percent, (scale * 100).toInt()), maxLines = 1)
                                }
                            }
                        }
                    }
                    SettingsDivider()
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsRow(
                            icon = Icons.Default.Language,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = stringResource(R.string.settings_language)
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        ) {
                            val langOptions = listOf(
                                null to stringResource(R.string.settings_language_system),
                                "es" to "Español",
                                "en" to "English"
                            )
                            langOptions.forEachIndexed { idx, (tag, label) ->
                                val isSelected = when (tag) {
                                    null -> currentLocaleTag.isBlank()
                                    else -> currentLocaleTag.startsWith(tag)
                                }
                                SegmentedButton(
                                    selected = isSelected,
                                    onClick = {
                                        val locales = if (tag == null) {
                                            LocaleListCompat.getEmptyLocaleList()
                                        } else {
                                            LocaleListCompat.forLanguageTags(tag)
                                        }
                                        AppCompatDelegate.setApplicationLocales(locales)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, langOptions.size),
                                    icon = {}
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // 5. PRIVACIDAD (Fila Nube de solo lectura + Informes de errores)
            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_privacy_data))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Cloud,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        title = stringResource(R.string.settings_ai_cloud_row),
                        subtitle = stringResource(R.string.settings_ai_cloud_configure),
                        value = if (uiState.cloudAllowedInAiHub) {
                            stringResource(R.string.settings_ai_cloud_allowed)
                        } else {
                            stringResource(R.string.settings_ai_cloud_disallowed)
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.BugReport,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.settings_error_reports),
                        subtitle = stringResource(R.string.settings_error_reports_sub),
                        trailing = {
                            Switch(
                                checked = uiState.settings.saveErrorReports,
                                onCheckedChange = onSetSaveErrorReports
                            )
                        }
                    )
                }
            }

            // 5a. RESÚMENES (1.17.0): diario, semanal y «Ver mi semana»
            item { DigestSettingsSection() }

            // 5b. COPIA Y SINCRONIZACIÓN (1.15.0)
            item { BackupAndSyncSection() }

            // 6. DATOS
            item {
                Spacer(modifier = Modifier.height(10.dp))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Sync,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = stringResource(R.string.settings_sync_title),
                        subtitle = stringResource(R.string.settings_sync_sub),
                        trailing = {
                            TextButton(onClick = onSyncNow) {
                                Text(stringResource(R.string.action_sync_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Storage,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.settings_cache_title),
                        subtitle = "${stringResource(R.string.settings_cache_sub)} · $cacheMb",
                        trailing = {
                            TextButton(onClick = onClearCaches) {
                                Text(stringResource(R.string.settings_clear_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Folder,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.settings_saved_reports),
                        subtitle = reportsValue,
                        trailing = {
                            TextButton(onClick = onClearErrorReports) {
                                Text(stringResource(R.string.settings_clear_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                    SettingsDivider()
                    // 1.13.3: el informe de errores, en un .txt para el menú Compartir (sin claves ni tokens).
                    SettingsRow(
                        icon = Icons.Default.Share,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.settings_export_reports),
                        subtitle = stringResource(R.string.settings_export_reports_sub),
                        trailing = {
                            TextButton(onClick = onExportErrorReports) {
                                Text(stringResource(R.string.settings_export_reports_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    )
                    SettingsDivider()
                    // 1.16.0: arranque y cierres recientes (bloqueos y cierres nativos incluidos).
                    StabilityRow()
                }
            }

            // 7. ACERCA DE (siempre última §3.2 y §3.6)
            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_about))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Info,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.app_name),
                        subtitle = stringResource(R.string.about_subtitle),
                        showChevron = true,
                        onClick = onOpenAbout
                    )
                }
            }
        }
    }

    if (showDeleteLearningDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteLearningDialog = false },
            title = { Text(stringResource(R.string.learning_delete_confirm_title)) },
            text = { Text(stringResource(R.string.learning_delete_confirm_body)) },
            confirmButton = {
                Button(onClick = {
                    showDeleteLearningDialog = false
                    onDeleteLearningData()
                }) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteLearningDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showDeepLDialog) {
        var key by remember { mutableStateOf(uiState.settings.deepLApiKey) }
        val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
        AlertDialog(
            onDismissRequest = { showDeepLDialog = false },
            title = { Text(stringResource(R.string.settings_deepl_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_deepl_dialog_body), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { runCatching { uriHandler.openUri(dev.cpsaul.noticias.ai.DeepLClient.KEYS_PAGE) } }) {
                        Text(stringResource(R.string.settings_deepl_open_keys), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text(stringResource(R.string.settings_deepl_key_label)) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (hasDeepLKey) {
                        TextButton(onClick = {
                            showDeepLDialog = false
                            onSaveDeepLKey("", false)
                        }) {
                            Text(stringResource(R.string.settings_deepl_remove), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = key.isNotBlank(),
                    onClick = {
                        showDeepLDialog = false
                        if (uiState.settings.deepLConsentAccepted) {
                            onSaveDeepLKey(key.trim(), false)
                        } else {
                            pendingDeepLKey = key.trim()
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeepLDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    pendingDeepLKey?.let { pendingKey ->
        AlertDialog(
            onDismissRequest = { pendingDeepLKey = null },
            title = { Text(stringResource(R.string.settings_deepl_consent_title)) },
            text = { Text(stringResource(R.string.settings_deepl_consent_body)) },
            confirmButton = {
                Button(onClick = {
                    pendingDeepLKey = null
                    onSaveDeepLKey(pendingKey, true)
                }) {
                    Text(stringResource(R.string.settings_deepl_consent_accept), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeepLKey = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showChatGptConsentDialog) {
        AlertDialog(
            onDismissRequest = { showChatGptConsentDialog = false },
            title = { Text(stringResource(R.string.settings_chatgpt_consent)) },
            text = { Text(stringResource(R.string.settings_chatgpt_consent_body)) },
            confirmButton = {
                Button(onClick = {
                    showChatGptConsentDialog = false
                    onSetChatGptConsent(true)
                    onSelectAiSource(AiSourceMode.CHATGPT_OAUTH)
                }) {
                    Text(stringResource(R.string.settings_chatgpt_consent_accept), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showChatGptConsentDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showLearningPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showLearningPrivacyDialog = false },
            title = { Text(stringResource(R.string.learning_privacy_title)) },
            text = { Text(stringResource(R.string.learning_privacy_body)) },
            confirmButton = {
                Button(onClick = {
                    showLearningPrivacyDialog = false
                    onUpdateLearning { it.copy(enabled = true, privacyNoticeAccepted = true) }
                }) {
                    Text(stringResource(R.string.learning_privacy_accept), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLearningPrivacyDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    if (showFactCheckDialog) {
        val current = uiState.settings.factCheckConfig
        var googleKey by remember(current) { mutableStateOf(current.googleFactCheckApiKey) }
        var dumpUrl by remember(current) { mutableStateOf(current.claimReviewDumpUrl) }

        AlertDialog(
            onDismissRequest = { showFactCheckDialog = false },
            title = { Text(stringResource(R.string.settings_fc_config_dialog)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = googleKey,
                        onValueChange = { googleKey = it },
                        label = { Text(stringResource(R.string.settings_fc_google_key)) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = dumpUrl,
                        onValueChange = { dumpUrl = it },
                        label = { Text(stringResource(R.string.settings_fc_dump_url)) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateFactCheckConfig {
                        it.copy(
                            googleFactCheckApiKey = googleKey.trim(),
                            claimReviewDumpUrl = dumpUrl.trim()
                        )
                    }
                    showFactCheckDialog = false
                }) {
                    Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFactCheckDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FeedsManageScreen(
    feeds: List<FeedEntity>,
    isAddingFeed: Boolean,
    onBack: () -> Unit,
    onAddFeed: (title: String, url: String, category: String, onDone: (Boolean) -> Unit) -> Unit,
    onSyncFeed: (String) -> Unit,
    onDeleteFeed: (String) -> Unit,
    onImportOpml: (String) -> Unit,
    onImportOpmlUri: (Uri) -> Unit,
    onExportOpml: () -> Unit,
    categories: List<String> = feeds.map { it.category }.distinct().sorted(),
    onUpdateFeed: (feedId: String, title: String, url: String, category: String) -> Unit = { _, _, _, _ -> },
    onSaveCategory: (original: String?, name: String, feedIds: Set<String>) -> Unit = { _, _, _ -> },
    onDeleteCategory: (name: String, deleteFeeds: Boolean) -> Unit = { _, _ -> },
    onMoveCategory: (name: String, delta: Int) -> Unit = { _, _ -> },
    /** Paquete de medios de un país (1.15.0): añade de un toque las fuentes que faltan. */
    onAddFeedPack: (packId: String) -> Unit = {}
) {
    var showImportDialog by remember { mutableStateOf(false) }
    var quickUrl by remember { mutableStateOf("") }
    var feedPendingDelete by remember { mutableStateOf<FeedEntity?>(null) }
    var feedEditing by remember { mutableStateOf<FeedEntity?>(null) }
    // null = sin diálogo; "" = categoría nueva; otro = la categoría que se edita
    var categoryEditing by remember { mutableStateOf<String?>(null) }
    var categoryPendingDelete by remember { mutableStateOf<String?>(null) }
    val feedsByCategory = remember(feeds) { feeds.groupBy { it.category } }
    val existingUrls = remember(feeds) { feeds.map { it.url }.toSet() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val openOpmlFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportOpmlUri(uri)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.feed_manage_title),
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Campo superior en píldora con autodetección + botón Añadir
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = quickUrl,
                            onValueChange = { quickUrl = it },
                            placeholder = { Text(stringResource(R.string.feed_url_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            enabled = !isAddingFeed,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Done
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onDone = {
                                    if (quickUrl.trim().length >= 4 && !isAddingFeed) {
                                        val target = quickUrl
                                        onAddFeed("", target, "") { ok -> if (ok) quickUrl = "" }
                                    }
                                }
                            ),
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val target = quickUrl
                                onAddFeed("", target, "") { ok -> if (ok) quickUrl = "" }
                            },
                            enabled = quickUrl.trim().length >= 4 && !isAddingFeed,
                            shape = CircleShape
                        ) {
                            if (isAddingFeed) {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                            } else {
                                Text(stringResource(R.string.action_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.feed_autodiscover_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Fiordo.gap)
                    )
                }
            }

            // CATEGORÍAS: orden de la fila de Artículos, nombre y fuentes de cada una
            item {
                SettingsSectionLabel(stringResource(R.string.category_section))
                SettingsGroup {
                    categories.forEachIndexed { idx, cat ->
                        if (idx > 0) SettingsDivider()
                        val count = feedsByCategory[cat]?.size ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { categoryEditing = cat }
                                .padding(start = Fiordo.gap, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    pluralStringResource(R.plurals.sources_plural, count, count),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onMoveCategory(cat, -1) }, enabled = idx > 0) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.category_move_up, cat)
                                )
                            }
                            IconButton(onClick = { onMoveCategory(cat, 1) }, enabled = idx < categories.lastIndex) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.category_move_down, cat)
                                )
                            }
                        }
                    }
                    if (categories.isNotEmpty()) SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = feeds.isNotEmpty(), role = Role.Button) { categoryEditing = "" }
                            .padding(horizontal = Fiordo.gap, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.category_new),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.category_section_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Fiordo.gutter + Fiordo.gap, vertical = 6.dp)
                )
            }

            // TUS FUENTES (N), agrupadas por categoría. Tocar una fuente la edita.
            item {
                SettingsSectionLabel(stringResource(R.string.feed_your_sources, feeds.size))
            }
            categories.forEach { cat ->
                val catFeeds = feedsByCategory[cat].orEmpty()
                if (catFeeds.isEmpty()) return@forEach
                item(key = "cat-$cat") {
                    Column {
                        Text(
                            text = cat,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = Fiordo.gutter + Fiordo.gap, top = 8.dp, bottom = 4.dp)
                        )
                        SettingsGroup {
                            catFeeds.forEachIndexed { idx, feed ->
                                if (idx > 0) SettingsDivider()
                                val editLabel = stringResource(R.string.feed_edit_open, feed.title)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button, onClickLabel = editLabel) { feedEditing = feed }
                                        .padding(start = Fiordo.gap, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(feed.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            feed.url.removePrefix("https://").removePrefix("http://"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { feedEditing = feed }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = editLabel,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onSyncFeed(feed.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.Sync,
                                            contentDescription = stringResource(R.string.feed_sync_one),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { feedPendingDelete = feed }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.feed_delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // PAQUETES POR PAÍS (1.15.0): varios medios de un país, en su propia categoría
            item {
                SettingsSectionLabel(stringResource(R.string.feed_packs_title))
                SettingsGroup {
                    dev.cpsaul.noticias.data.remote.FeedPacks.all.forEachIndexed { idx, pack ->
                        if (idx > 0) SettingsDivider()
                        val missing = dev.cpsaul.noticias.data.remote.FeedPacks.missing(pack, existingUrls).size
                        val complete = missing == 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !complete && !isAddingFeed, role = Role.Button) {
                                    onAddFeedPack(pack.id)
                                }
                                .padding(horizontal = Fiordo.gap, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(feedPackTitle(pack.id)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = pack.sources.map { it.title.substringBefore(" · ") }.distinct().joinToString(", "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (complete) stringResource(R.string.feed_already_added)
                                else stringResource(R.string.feed_pack_add, missing),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (complete) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // RECOMENDADAS (1 toque en toda la fila)
            item {
                SettingsSectionLabel(stringResource(R.string.feed_curated_title))
                SettingsGroup {
                    dev.cpsaul.noticias.data.remote.FeedCatalog.curatedSources.forEachIndexed { idx, src ->
                        if (idx > 0) SettingsDivider()
                        val added = src.url in existingUrls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !added && !isAddingFeed, role = Role.Button) {
                                    onAddFeed(src.title, src.url, src.category) {}
                                }
                                .padding(horizontal = Fiordo.gap, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${src.title} · ${src.category}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (added) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.feed_already_added),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.action_add),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Botones OPML en píldora abajo
            item {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { openOpmlFile.launch(arrayOf("text/xml", "application/xml", "text/x-opml", "*/*")) },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.feed_import_opml_file), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onExportOpml,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.feed_export_opml), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(onClick = { showImportDialog = true }) {
                        Text(stringResource(R.string.feed_import_opml), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var opmlText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(stringResource(R.string.feed_import_opml)) },
            text = {
                OutlinedTextField(
                    value = opmlText,
                    onValueChange = { opmlText = it },
                    minLines = 5,
                    maxLines = 8,
                    label = { Text("OPML XML") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportOpml(opmlText)
                        showImportDialog = false
                    },
                    enabled = opmlText.contains("<outline", ignoreCase = true)
                ) {
                    Text(stringResource(R.string.action_save), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    feedEditing?.let { target ->
        EditFeedDialog(
            feed = target,
            categories = categories,
            onDismiss = { feedEditing = null },
            onSave = { title, url, category ->
                onUpdateFeed(target.id, title, url, category)
                feedEditing = null
            },
            onDelete = {
                feedEditing = null
                feedPendingDelete = target
            }
        )
    }

    categoryEditing?.let { editing ->
        val original = editing.ifEmpty { null }
        EditCategoryDialog(
            original = original,
            feeds = feeds,
            onDismiss = { categoryEditing = null },
            onSave = { name, ids ->
                onSaveCategory(original, name, ids)
                categoryEditing = null
            },
            onDelete = original?.let { cat ->
                {
                    categoryEditing = null
                    if (feedsByCategory[cat].isNullOrEmpty()) onDeleteCategory(cat, false) else categoryPendingDelete = cat
                }
            }
        )
    }

    categoryPendingDelete?.let { cat ->
        DeleteCategoryDialog(
            name = cat,
            feedCount = feedsByCategory[cat]?.size ?: 0,
            onDismiss = { categoryPendingDelete = null },
            onConfirm = { deleteFeeds ->
                onDeleteCategory(cat, deleteFeeds)
                categoryPendingDelete = null
            }
        )
    }

    feedPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { feedPendingDelete = null },
            title = { Text(stringResource(R.string.feed_delete_confirm_title)) },
            text = { Text(stringResource(R.string.feed_delete_confirm_body, target.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFeed(target.id)
                        feedPendingDelete = null
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                TextButton(onClick = { feedPendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }
}

/** Hoja de la verificación para periodistas y lectores (METODOLOGIA.md en el repositorio público). */
private const val METHODOLOGY_URL = "https://github.com/cpsaul-dev/lector-noticias/blob/main/METODOLOGIA.md"

/**
 * §3.6 Subpantalla Acerca de (cabecera, descripción, ACERCA DE, REFERENCIAS y COMPONENTES DE TERCEROS).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SubScreenTopAppBar(
                title = stringResource(R.string.settings_section_about),
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Surface(
                    shape = Fiordo.cornerCard,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Fiordo.gutter, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconTile(
                            icon = Icons.Default.Info,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 44.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.about_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Fiordo.gutter + Fiordo.gap, vertical = 8.dp)
                )
            }

            item {
                SettingsSectionLabel(stringResource(R.string.settings_section_about))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Info,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.about_version),
                        value = BuildConfig.VERSION_NAME
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Info,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.about_platform),
                        value = stringResource(R.string.about_platform_android)
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Info,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.about_license),
                        subtitle = stringResource(R.string.settings_license_value)
                    )
                }
            }

            item {
                SettingsSectionLabel(stringResource(R.string.about_section_references))
                SettingsGroup {
                    // Hoja pública y auditable de la verificación (1.8.0), pensada para periodistas.
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.FactCheck,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.about_methodology),
                        subtitle = stringResource(R.string.about_methodology_sub),
                        showChevron = true,
                        onClick = { runCatching { uriHandler.openUri(METHODOLOGY_URL) } }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.FactCheck,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "BABE: Bias Annotations By Experts",
                        subtitle = "Spinde et al., EMNLP 2021"
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.FactCheck,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Full Fact & ClaimReview / Data Commons",
                        subtitle = "Schema.org Open Fact-Checking Standards"
                    )
                }
            }

            item {
                SettingsSectionLabel(stringResource(R.string.about_section_third_party))
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Default.Build,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "AndroidX (Compose, Material 3, Room, WorkManager)",
                        subtitle = "Apache 2.0"
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Build,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "OkHttp & Jsoup",
                        subtitle = "Apache 2.0 / MIT"
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Build,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "ML Kit Translation (Google Translate)",
                        subtitle = stringResource(R.string.about_mlkit)
                    )
                }
            }
        }
    }
}

/** Nombre visible de cada paquete de medios (el id no se traduce). */
internal fun feedPackTitle(packId: String): Int = when (packId) {
    dev.cpsaul.noticias.data.remote.FeedPacks.AUSTRIA -> R.string.feed_pack_austria
    dev.cpsaul.noticias.data.remote.FeedPacks.GERMANY -> R.string.feed_pack_germany
    else -> R.string.feed_pack_spain
}
