package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import java.util.Locale

/** Datos de una voz TTS instalada, sin depender de `android.speech.tts.Voice` (testeable). */
data class VoiceCandidate(
    val name: String,
    val language: String,
    val country: String,
    val quality: Int,
    val needsNetwork: Boolean,
    val notInstalled: Boolean
)

object SpeechVoices {

    /**
     * Elige la mejor voz para [langCode]: del mismo idioma e instalada; sin red si es posible (la
     * lectura no depende de la conexión ni manda el texto fuera); de calidad alta antes que normal;
     * dentro de la misma calidad, la del país preferido; y no una voz «heredada» si hay otra.
     * Null si no hay ninguna del idioma.
     */
    fun chooseVoice(
        candidates: List<VoiceCandidate>,
        langCode: String,
        preferredCountry: String? = null
    ): VoiceCandidate? {
        val lang = Locale.forLanguageTag(langCode).language.lowercase(Locale.ROOT)
        if (lang.isBlank()) return null
        return candidates
            .filter { it.language.lowercase(Locale.ROOT) == lang && !it.notInstalled }
            .sortedWith(
                compareBy<VoiceCandidate> { it.needsNetwork }
                    .thenBy { qualityTier(it.quality) }
                    .thenBy { if (preferredCountry != null && it.country.equals(preferredCountry, ignoreCase = true)) 0 else 1 }
                    .thenByDescending { it.quality }
                    .thenBy { if (isLegacyName(it.name)) 1 else 0 }
                    .thenBy { it.name }
            )
            .firstOrNull()
    }

    /** 0 = alta o muy alta (voces neuronales), 1 = normal, 2 = baja. Valores de `Voice.QUALITY_*`. */
    internal fun qualityTier(quality: Int): Int = when {
        quality >= QUALITY_HIGH -> 0
        quality >= QUALITY_NORMAL -> 1
        else -> 2
    }

    /** Voces de compatibilidad («de-DE-language») que algunos motores exponen junto a las de verdad. */
    private fun isLegacyName(name: String): Boolean = name.endsWith("-language", ignoreCase = true)

    private const val QUALITY_NORMAL = 300
    private const val QUALITY_HIGH = 400

    const val GOOGLE_TTS = "com.google.android.tts"

    /** Motores que suenan claramente peor que las voces de Google (robóticos o sin voces neuronales). */
    private val LOW_QUALITY_ENGINE_PREFIXES = listOf("com.svox.pico", "com.huawei.", "com.hihonor.", "com.iflytek.")

    /**
     * Motor de voz con el que arrancar: el que tenga puesto el móvil, salvo que sea uno de baja
     * calidad (o no haya ninguno) y esté instalado el de Google, que tiene voces neuronales sin red
     * en alemán y en español. null = el motor por defecto del sistema.
     */
    fun preferredEngine(installed: List<String>, default: String?): String? {
        val googleInstalled = GOOGLE_TTS in installed
        val defaultIsWeak = default.isNullOrBlank() || LOW_QUALITY_ENGINE_PREFIXES.any { default.startsWith(it) }
        return if (googleInstalled && defaultIsWeak && default != GOOGLE_TTS) GOOGLE_TTS else null
    }

    /**
     * País habitual para cada idioma cuando el del móvil no coincide. El alemán prefiere la voz de
     * Austria, porque se lee prensa austriaca; si no está instalada, se usa la de otro país.
     */
    fun defaultCountryFor(langCode: String, deviceLocale: Locale = Locale.getDefault()): String? {
        val lang = Locale.forLanguageTag(langCode).language
        if (deviceLocale.language == lang && deviceLocale.country.isNotBlank()) return deviceLocale.country
        return when (lang) {
            "de" -> "AT"
            "es" -> "ES"
            "fr" -> "FR"
            "en" -> "US"
            "it" -> "IT"
            "pt" -> "PT"
            else -> null
        }
    }

    /**
     * Idioma en el que hay que leer un texto: el indicado si lo hay, si no el detectado
     * en el propio texto y, como último recurso, [fallback] (idioma que se aprende o el del móvil).
     */
    fun resolveSpeechLanguage(text: String, explicit: String?, fallback: String): String {
        if (!explicit.isNullOrBlank()) return explicit
        val detected = UnicodeTextTokenizer.detectLanguage(text)
        return if (detected != "unknown") detected else fallback
    }

    /** Nombre del idioma para mostrarlo al usuario, en el idioma de la app. */
    /**
     * Acento de la voz en dos letras («AT», «DE», «CH») para idiomas con variantes que se notan al oído;
     * null si no se sabe el país o el idioma no tiene variantes que importen aquí.
     */
    fun accentCode(langCode: String, country: String?): String? {
        val c = country?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 } ?: return null
        val lang = Locale.forLanguageTag(langCode).language
        return if (lang in setOf("de", "en", "es", "fr", "pt")) c else null
    }

    /** «alemán de Austria», para TalkBack. */
    fun accentDescription(langCode: String, country: String, uiLocale: Locale = Locale.getDefault()): String =
        Locale.Builder().setLanguage(Locale.forLanguageTag(langCode).language).setRegion(country).build()
            .getDisplayName(uiLocale)

    fun displayLanguage(langCode: String, uiLocale: Locale = Locale.getDefault()): String =
        Locale.forLanguageTag(langCode).getDisplayLanguage(uiLocale).ifBlank { langCode }
}
