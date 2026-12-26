package dev.cpsaul.noticias.data.local

import android.content.Context
import dev.cpsaul.noticias.data.security.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AiSourceMode {
    AIHUB,
    CHATGPT_OAUTH,
    DISABLED
}

data class FactCheckConfig(
    val offlineCatalogEnabled: Boolean = true,
    val fullFactEnabled: Boolean = false,
    val fullFactEndpoint: String = "",
    val fullFactToken: String = "",
    val googleFactCheckEnabled: Boolean = false,
    val googleFactCheckApiKey: String = "",
    val claimReviewDumpUrl: String = ""
)

data class UserProfile(
    val displayName: String = "",
    val photoBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UserProfile) return false
        return displayName == other.displayName && photoBytes.contentEquals(other.photoBytes)
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + (photoBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class LearningPreferences(
    val enabled: Boolean = false,
    val targetLanguage: String = "de",
    val explanationLanguage: String = "es",
    val cefrLevel: String = "B1",
    val bimodalMode: String = "OFF",
    val privacyNoticeAccepted: Boolean = false,
    val learningAwareRecommendations: Boolean = false,
    val desiredRetention: Double = 0.90,
    /** Objetivo diario de tarjetas repasadas en la sección Aprender. */
    val dailyReviewGoal: Int = 10,
    /** Repaso con cuatro notas (Otra vez, Difícil, Bien, Fácil); por defecto solo Otra vez y Bien. */
    val fourGrades: Boolean = false,
    /** Último modo de escucha elegido en la hoja Aprender (Normal, Escucha y repite, Huecos…): se recuerda. */
    val karaokeMode: String = "OFF",
    /** Modo foco (TDAH): rondas de 5 tarjetas y Aprender con un solo paso a la vista. */
    val focusMode: Boolean = false,
    /** Objetivo semanal de días con práctica o lectura (3, 4, 5 o 7); 0 = sin objetivo (1.22.0). */
    val weeklyDaysGoal: Int = 0,
    /** Voz de Austria aunque necesite red, antes que una de Alemania sin red (1.22.0). */
    val preferAustrianVoice: Boolean = false
)

data class AppSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val aiSourceMode: AiSourceMode = AiSourceMode.AIHUB,
    val chatGptEnabled: Boolean = true,
    val chatGptConsentAccepted: Boolean = false,
    val chatGptModel: String = "gpt-5.3-codex",
    /** Clave de la API de DeepL que pega el usuario (se guarda cifrada); vacía = sin clave. */
    val deepLApiKey: String = "",
    /** El usuario aceptó una vez que el texto que se traduce sale a DeepL. */
    val deepLConsentAccepted: Boolean = false,
    /** DeepL respondió que el cupo del mes se agotó y aún no se ha renovado (1.38.0). */
    val deepLQuotaExhausted: Boolean = false,
    val factCheckConfig: FactCheckConfig = FactCheckConfig(),
    val saveErrorReports: Boolean = true,
    /** «Lectura continua» (1.21.0): al acabar de escuchar un artículo, sigue con el siguiente de la lista. */
    val continuousListening: Boolean = true,
    /** «Buscar también fuera» en «Preguntar» (2.3.0): se queda como lo dejó el usuario. */
    val askOutside: Boolean = false,
    /** Tamaño del texto al leer un artículo (1 = el del sistema). */
    val readerTextScale: Float = 1f,
    /** Últimas búsquedas (la más reciente primero); solo en este móvil. */
    val recentSearches: List<String> = emptyList(),
    /** Orden de las categorías en Artículos, elegido en Perfil › Fuentes. */
    val categoryOrder: List<String> = emptyList(),
    val userProfile: UserProfile = UserProfile(),
    val learning: LearningPreferences = LearningPreferences()
)

class AppPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val avatarFile = File(appContext.filesDir, AVATAR_FILE_NAME)
    private val secretStore = SecretStore(KEYSTORE_ALIAS)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun setAiSourceMode(mode: AiSourceMode) {
        prefs.edit().putString(KEY_AI_SOURCE, mode.name).apply()
        _state.value = _state.value.copy(aiSourceMode = mode)
    }

    fun setChatGptEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CHATGPT_ENABLED, enabled).apply()
        _state.value = _state.value.copy(chatGptEnabled = enabled)
    }

    fun setChatGptConsentAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_CHATGPT_CONSENT, accepted).apply()
        _state.value = _state.value.copy(chatGptConsentAccepted = accepted)
    }

    /** Guarda la clave de DeepL cifrada con AndroidKeyStore (vacía = quitarla). */
    fun setDeepLApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString(KEY_DEEPL_KEY, encryptSecret(clean)).apply()
        _state.value = _state.value.copy(deepLApiKey = clean)
    }

    /** Marca o quita «cupo de DeepL agotado»; al marcarlo empieza a contar el día hasta volver a mirarlo. */
    fun setDeepLQuotaExhausted(exhausted: Boolean) {
        prefs.edit()
            .putBoolean(KEY_DEEPL_QUOTA_EXHAUSTED, exhausted)
            .putLong(KEY_DEEPL_QUOTA_CHECKED_AT, System.currentTimeMillis())
            .apply()
        _state.value = _state.value.copy(deepLQuotaExhausted = exhausted)
    }

    /** Cuándo se miró por última vez si el cupo agotado de DeepL se ha renovado. */
    var deepLQuotaCheckedAt: Long
        get() = prefs.getLong(KEY_DEEPL_QUOTA_CHECKED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_DEEPL_QUOTA_CHECKED_AT, value).apply()

    fun setDeepLConsentAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_DEEPL_CONSENT, accepted).apply()
        _state.value = _state.value.copy(deepLConsentAccepted = accepted)
    }

    fun setChatGptModel(model: String) {
        val clean = model.trim().ifBlank { "gpt-5.3-codex" }
        prefs.edit().putString(KEY_CHATGPT_MODEL, clean).apply()
        _state.value = _state.value.copy(chatGptModel = clean)
    }

    fun setReaderTextScale(scale: Float) {
        val clean = scale.coerceIn(READER_TEXT_SCALE_MIN, READER_TEXT_SCALE_MAX)
        prefs.edit().putFloat(KEY_READER_TEXT_SCALE, clean).apply()
        _state.value = _state.value.copy(readerTextScale = clean)
    }

    fun addRecentSearch(query: String) {
        val updated = RecentSearches.add(_state.value.recentSearches, query)
        if (updated == _state.value.recentSearches) return
        prefs.edit().putString(KEY_RECENT_SEARCHES, updated.joinToString("\n")).apply()
        _state.value = _state.value.copy(recentSearches = updated)
    }

    fun setCategoryOrder(order: List<String>) {
        val clean = order.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean == _state.value.categoryOrder) return
        prefs.edit().putString(KEY_CATEGORY_ORDER, clean.joinToString("\n")).apply()
        _state.value = _state.value.copy(categoryOrder = clean)
    }

    /** Las fuentes de recetas se añaden una sola vez: si luego se quitan, no vuelven. */
    fun recipesSeeded(): Boolean = prefs.getBoolean(KEY_RECIPES_SEEDED, false)

    fun markRecipesSeeded() {
        prefs.edit().putBoolean(KEY_RECIPES_SEEDED, true).apply()
    }

    fun clearRecentSearches() {
        prefs.edit().remove(KEY_RECENT_SEARCHES).apply()
        _state.value = _state.value.copy(recentSearches = emptyList())
    }

    fun setContinuousListening(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_LISTENING, enabled).apply()
        _state.value = _state.value.copy(continuousListening = enabled)
    }

    fun setAskOutside(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ASK_OUTSIDE, enabled).apply()
        _state.value = _state.value.copy(askOutside = enabled)
    }

    fun setSaveErrorReports(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ERROR_REPORTS, enabled).apply()
        _state.value = _state.value.copy(saveErrorReports = enabled)
    }

    fun updateLearningPreferences(transform: (LearningPreferences) -> LearningPreferences) {
        val updated = transform(_state.value.learning)
        prefs.edit()
            .putBoolean(KEY_LEARN_ENABLED, updated.enabled)
            .putString(KEY_LEARN_TARGET_LANG, updated.targetLanguage)
            .putString(KEY_LEARN_EXPLAIN_LANG, updated.explanationLanguage)
            .putString(KEY_LEARN_CEFR, updated.cefrLevel)
            .putString(KEY_LEARN_BIMODAL, updated.bimodalMode)
            .putBoolean(KEY_LEARN_PRIVACY_ACCEPTED, updated.privacyNoticeAccepted)
            .putBoolean(KEY_LEARN_RECS, updated.learningAwareRecommendations)
            .putFloat(KEY_LEARN_RETENTION, updated.desiredRetention.toFloat())
            .putInt(KEY_LEARN_DAILY_GOAL, updated.dailyReviewGoal)
            .putBoolean(KEY_LEARN_FOUR_GRADES, updated.fourGrades)
            .putString(KEY_LEARN_KARAOKE, updated.karaokeMode)
            .putBoolean(KEY_LEARN_FOCUS, updated.focusMode)
            .putInt(KEY_LEARN_WEEKLY_DAYS, updated.weeklyDaysGoal)
            .putBoolean(KEY_LEARN_AUSTRIAN_VOICE, updated.preferAustrianVoice)
            .apply()
        _state.value = _state.value.copy(learning = updated)
    }

    fun updateFactCheckConfig(transform: (FactCheckConfig) -> FactCheckConfig) {
        val updated = transform(_state.value.factCheckConfig)
        prefs.edit()
            .putBoolean(KEY_FC_OFFLINE, updated.offlineCatalogEnabled)
            .putBoolean(KEY_FC_FULLFACT_ENABLED, updated.fullFactEnabled)
            .putString(KEY_FC_FULLFACT_ENDPOINT, updated.fullFactEndpoint)
            .putString(KEY_FC_FULLFACT_TOKEN, encryptSecret(updated.fullFactToken))
            .putBoolean(KEY_FC_GOOGLE_ENABLED, updated.googleFactCheckEnabled)
            .putString(KEY_FC_GOOGLE_KEY, encryptSecret(updated.googleFactCheckApiKey))
            .putString(KEY_FC_DUMP_URL, updated.claimReviewDumpUrl)
            .apply()
        _state.value = _state.value.copy(factCheckConfig = updated)
    }

    fun setDisplayName(name: String) {
        val trimmed = name.trim().take(40)
        prefs.edit().putString(KEY_PROFILE_NAME, trimmed).apply()
        _state.value = _state.value.copy(
            userProfile = _state.value.userProfile.copy(displayName = trimmed)
        )
    }

    fun setProfilePhoto(bytes: ByteArray?) {
        if (bytes == null) {
            if (avatarFile.exists()) avatarFile.delete()
        } else {
            avatarFile.writeBytes(bytes)
        }
        _state.value = _state.value.copy(
            userProfile = _state.value.userProfile.copy(photoBytes = bytes)
        )
    }

    /**
     * 1.15.0: los ajustes que viajan en la copia de seguridad y la sincronización, como texto.
     * Nunca claves, tokens ni avisos aceptados: cada móvil los acepta por su cuenta.
     */
    fun exportPortable(): Map<String, String> {
        val st = _state.value
        val l = st.learning
        val fc = st.factCheckConfig
        return mapOf(
            "theme" to st.themeMode.name,
            "ai_source" to st.aiSourceMode.name,
            "chatgpt_model" to st.chatGptModel,
            "reader_text_scale" to st.readerTextScale.toString(),
            "category_order" to st.categoryOrder.joinToString("\n"),
            "display_name" to st.userProfile.displayName,
            "learn_enabled" to l.enabled.toString(),
            "learn_target_lang" to l.targetLanguage,
            "learn_explain_lang" to l.explanationLanguage,
            "learn_cefr" to l.cefrLevel,
            "learn_bimodal" to l.bimodalMode,
            "learn_recs" to l.learningAwareRecommendations.toString(),
            "learn_retention" to l.desiredRetention.toString(),
            "learn_daily_goal" to l.dailyReviewGoal.toString(),
            "learn_four_grades" to l.fourGrades.toString(),
            "learn_karaoke" to l.karaokeMode,
            "fc_offline" to fc.offlineCatalogEnabled.toString(),
            "fc_google" to fc.googleFactCheckEnabled.toString(),
            "fc_fullfact" to fc.fullFactEnabled.toString(),
            "fc_dump_url" to fc.claimReviewDumpUrl
        )
    }

    /** Aplica los ajustes de una copia (ver [exportPortable]); lo que falte o no se entienda se deja. */
    fun importPortable(values: Map<String, String>) {
        val current = exportPortable()
        fun changed(key: String): String? = values[key]?.takeIf { it != current[key] }
        changed("theme")?.let { v -> runCatching { ThemeMode.valueOf(v) }.getOrNull()?.let(::setThemeMode) }
        changed("ai_source")?.let { v -> runCatching { AiSourceMode.valueOf(v) }.getOrNull()?.let(::setAiSourceMode) }
        changed("chatgpt_model")?.let(::setChatGptModel)
        changed("reader_text_scale")?.toFloatOrNull()?.let(::setReaderTextScale)
        changed("category_order")?.let { v -> setCategoryOrder(v.split('\n')) }
        changed("display_name")?.let(::setDisplayName)
        val learnKeys = current.keys.filter { it.startsWith("learn_") }
        if (learnKeys.any { changed(it) != null }) {
            updateLearningPreferences { l ->
                l.copy(
                    enabled = values["learn_enabled"]?.toBooleanStrictOrNull() ?: l.enabled,
                    targetLanguage = values["learn_target_lang"]?.ifBlank { null } ?: l.targetLanguage,
                    explanationLanguage = values["learn_explain_lang"]?.ifBlank { null } ?: l.explanationLanguage,
                    cefrLevel = values["learn_cefr"]?.ifBlank { null } ?: l.cefrLevel,
                    bimodalMode = values["learn_bimodal"]?.ifBlank { null } ?: l.bimodalMode,
                    learningAwareRecommendations = values["learn_recs"]?.toBooleanStrictOrNull() ?: l.learningAwareRecommendations,
                    desiredRetention = values["learn_retention"]?.toDoubleOrNull()?.coerceIn(0.75, 0.97) ?: l.desiredRetention,
                    dailyReviewGoal = values["learn_daily_goal"]?.toIntOrNull()?.coerceIn(1, 200) ?: l.dailyReviewGoal,
                    fourGrades = values["learn_four_grades"]?.toBooleanStrictOrNull() ?: l.fourGrades,
                    karaokeMode = values["learn_karaoke"]?.ifBlank { null } ?: l.karaokeMode
                )
            }
        }
        if (listOf("fc_offline", "fc_google", "fc_fullfact", "fc_dump_url").any { changed(it) != null }) {
            updateFactCheckConfig { fc ->
                fc.copy(
                    offlineCatalogEnabled = values["fc_offline"]?.toBooleanStrictOrNull() ?: fc.offlineCatalogEnabled,
                    googleFactCheckEnabled = values["fc_google"]?.toBooleanStrictOrNull() ?: fc.googleFactCheckEnabled,
                    fullFactEnabled = values["fc_fullfact"]?.toBooleanStrictOrNull() ?: fc.fullFactEnabled,
                    claimReviewDumpUrl = values["fc_dump_url"] ?: fc.claimReviewDumpUrl
                )
            }
        }
    }

    private fun loadState(): AppSettingsState {
        val theme = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val aiSource = prefs.getString(KEY_AI_SOURCE, AiSourceMode.AIHUB.name)
            ?.let { runCatching { AiSourceMode.valueOf(it) }.getOrNull() }
            ?: AiSourceMode.AIHUB
        val photo = if (avatarFile.exists()) runCatching { avatarFile.readBytes() }.getOrNull() else null
        return AppSettingsState(
            themeMode = theme,
            aiSourceMode = aiSource,
            chatGptEnabled = prefs.getBoolean(KEY_CHATGPT_ENABLED, true),
            chatGptConsentAccepted = prefs.getBoolean(KEY_CHATGPT_CONSENT, false),
            chatGptModel = prefs.getString(KEY_CHATGPT_MODEL, "gpt-5.3-codex").orEmpty().ifBlank { "gpt-5.3-codex" },
            deepLApiKey = decryptSecret(prefs.getString(KEY_DEEPL_KEY, "").orEmpty()),
            deepLConsentAccepted = prefs.getBoolean(KEY_DEEPL_CONSENT, false),
            deepLQuotaExhausted = prefs.getBoolean(KEY_DEEPL_QUOTA_EXHAUSTED, false),
            factCheckConfig = FactCheckConfig(
                offlineCatalogEnabled = prefs.getBoolean(KEY_FC_OFFLINE, true),
                fullFactEnabled = prefs.getBoolean(KEY_FC_FULLFACT_ENABLED, false),
                fullFactEndpoint = prefs.getString(KEY_FC_FULLFACT_ENDPOINT, "").orEmpty()
                    .let { if (it == LEGACY_DEAD_FULLFACT_ENDPOINT) "" else it },
                fullFactToken = decryptSecret(prefs.getString(KEY_FC_FULLFACT_TOKEN, "").orEmpty()),
                googleFactCheckEnabled = prefs.getBoolean(KEY_FC_GOOGLE_ENABLED, false),
                googleFactCheckApiKey = decryptSecret(prefs.getString(KEY_FC_GOOGLE_KEY, "").orEmpty()),
                claimReviewDumpUrl = prefs.getString(KEY_FC_DUMP_URL, "").orEmpty()
            ),
            saveErrorReports = prefs.getBoolean(KEY_ERROR_REPORTS, true),
            continuousListening = prefs.getBoolean(KEY_CONTINUOUS_LISTENING, true),
            readerTextScale = prefs.getFloat(KEY_READER_TEXT_SCALE, 1f)
                .coerceIn(READER_TEXT_SCALE_MIN, READER_TEXT_SCALE_MAX),
            recentSearches = prefs.getString(KEY_RECENT_SEARCHES, "").orEmpty()
                .split('\n').filter { it.isNotBlank() }.take(RecentSearches.MAX),
            categoryOrder = prefs.getString(KEY_CATEGORY_ORDER, "").orEmpty()
                .split('\n').filter { it.isNotBlank() },
            userProfile = UserProfile(
                displayName = prefs.getString(KEY_PROFILE_NAME, "").orEmpty(),
                photoBytes = photo
            ),
            learning = LearningPreferences(
                enabled = prefs.getBoolean(KEY_LEARN_ENABLED, false),
                targetLanguage = prefs.getString(KEY_LEARN_TARGET_LANG, "de").orEmpty().ifBlank { "de" },
                explanationLanguage = prefs.getString(KEY_LEARN_EXPLAIN_LANG, "es").orEmpty().ifBlank { "es" },
                cefrLevel = prefs.getString(KEY_LEARN_CEFR, "B1").orEmpty().ifBlank { "B1" },
                bimodalMode = prefs.getString(KEY_LEARN_BIMODAL, "OFF").orEmpty().ifBlank { "OFF" },
                privacyNoticeAccepted = prefs.getBoolean(KEY_LEARN_PRIVACY_ACCEPTED, false),
                learningAwareRecommendations = prefs.getBoolean(KEY_LEARN_RECS, false),
                desiredRetention = prefs.getFloat(KEY_LEARN_RETENTION, 0.90f).toDouble().coerceIn(0.75, 0.97),
                dailyReviewGoal = prefs.getInt(KEY_LEARN_DAILY_GOAL, 10).coerceIn(1, 200),
                fourGrades = prefs.getBoolean(KEY_LEARN_FOUR_GRADES, false),
                karaokeMode = prefs.getString(KEY_LEARN_KARAOKE, "OFF").orEmpty().ifBlank { "OFF" },
                focusMode = prefs.getBoolean(KEY_LEARN_FOCUS, false),
                weeklyDaysGoal = prefs.getInt(KEY_LEARN_WEEKLY_DAYS, 0),
                preferAustrianVoice = prefs.getBoolean(KEY_LEARN_AUSTRIAN_VOICE, false)
            )
        )
    }

    private fun encryptSecret(plain: String): String =
        secretStore.encryptString(plain, ENC_PREFIX)

    private fun decryptSecret(stored: String): String =
        secretStore.decryptString(stored, ENC_PREFIX)

    companion object {
        @Volatile
        private var shared: AppPreferences? = null

        /**
         * 1.15.0: una sola instancia para la app, así lo que cambia una copia restaurada o la
         * sincronización se ve al momento en las pantallas.
         */
        fun get(context: Context): AppPreferences {
            val app = context.applicationContext
            shared?.takeIf { it.appContext === app }?.let { return it }
            return synchronized(this) {
                // Otro contexto de aplicación (los tests crean uno nuevo cada vez): instancia nueva.
                shared?.takeIf { it.appContext === app } ?: AppPreferences(app).also { shared = it }
            }
        }

        private const val PREFS_NAME = "pulso_app_prefs"
        private const val AVATAR_FILE_NAME = "profile_avatar.jpg"
        private const val KEYSTORE_ALIAS = "pulso_app_secrets_aes"
        private const val ENC_PREFIX = SecretStore.DEFAULT_ENC_PREFIX
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ASK_OUTSIDE = "ask_outside"
        private const val KEY_AI_SOURCE = "ai_source_mode"
        private const val KEY_CHATGPT_ENABLED = "chatgpt_enabled"
        private const val KEY_CHATGPT_CONSENT = "chatgpt_consent_accepted"
        private const val KEY_CHATGPT_MODEL = "chatgpt_model"
        private const val KEY_DEEPL_KEY = "deepl_api_key"
        private const val KEY_DEEPL_CONSENT = "deepl_consent_accepted"
        private const val KEY_DEEPL_QUOTA_EXHAUSTED = "deepl_quota_exhausted"
        private const val KEY_DEEPL_QUOTA_CHECKED_AT = "deepl_quota_checked_at"
        private const val KEY_ERROR_REPORTS = "save_error_reports"
        private const val KEY_CONTINUOUS_LISTENING = "continuous_listening"
        private const val KEY_READER_TEXT_SCALE = "reader_text_scale"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val KEY_CATEGORY_ORDER = "category_order"
        private const val KEY_RECIPES_SEEDED = "recipes_seeded"
        const val READER_TEXT_SCALE_MIN = 0.9f
        const val READER_TEXT_SCALE_MAX = 1.3f

        /** Tamaños que ofrece Ajustes para leer: 90 %, 100 %, 115 % y 130 %. */
        val READER_TEXT_SCALES = listOf(0.9f, 1f, 1.15f, 1.3f)
        private const val KEY_PROFILE_NAME = "profile_display_name"
        private const val KEY_FC_OFFLINE = "fc_offline_enabled"
        private const val KEY_FC_FULLFACT_ENABLED = "fc_fullfact_enabled"
        private const val KEY_FC_FULLFACT_ENDPOINT = "fc_fullfact_endpoint"
        private const val KEY_FC_FULLFACT_TOKEN = "fc_fullfact_token"
        private const val KEY_FC_GOOGLE_ENABLED = "fc_google_enabled"
        private const val KEY_FC_GOOGLE_KEY = "fc_google_key"
        private const val KEY_FC_DUMP_URL = "fc_dump_url"
        private const val LEGACY_DEAD_FULLFACT_ENDPOINT = "https://fullfact.org/api/v1/claims/search"
        private const val KEY_LEARN_ENABLED = "learn_enabled"
        private const val KEY_LEARN_TARGET_LANG = "learn_target_lang"
        private const val KEY_LEARN_EXPLAIN_LANG = "learn_explain_lang"
        private const val KEY_LEARN_CEFR = "learn_cefr_level"
        private const val KEY_LEARN_BIMODAL = "learn_bimodal_mode"
        private const val KEY_LEARN_PRIVACY_ACCEPTED = "learn_privacy_accepted"
        private const val KEY_LEARN_RECS = "learn_aware_recs"
        private const val KEY_LEARN_RETENTION = "learn_desired_retention"
        private const val KEY_LEARN_DAILY_GOAL = "learn_daily_review_goal"
        private const val KEY_LEARN_FOUR_GRADES = "learn_four_grades"
        private const val KEY_LEARN_KARAOKE = "learn_karaoke_mode"
        private const val KEY_LEARN_FOCUS = "learn_focus_mode"
        private const val KEY_LEARN_WEEKLY_DAYS = "learn_weekly_days_goal"
        private const val KEY_LEARN_AUSTRIAN_VOICE = "learn_prefer_austrian_voice"
    }
}

/** Lista corta de búsquedas recientes: sin duplicados (da igual mayúsculas), la última arriba. */
object RecentSearches {
    const val MAX = 5
    private const val MIN_LENGTH = 2
    private const val MAX_LENGTH = 80

    fun add(current: List<String>, query: String): List<String> {
        val clean = query.trim().replace(Regex("""\s+"""), " ")
        if (clean.length < MIN_LENGTH || clean.length > MAX_LENGTH) return current
        return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX)
    }
}
