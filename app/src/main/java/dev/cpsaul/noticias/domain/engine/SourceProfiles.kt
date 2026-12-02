package dev.cpsaul.noticias.domain.engine

import androidx.annotation.StringRes
import dev.cpsaul.noticias.R
import java.net.URI

/**
 * Quién está detrás de un medio, solo cuando es un hecho comprobable (titularidad pública o
 * editor de partido según su propio aviso legal). No es una etiqueta de sesgo.
 *
 * La orientación izquierda-derecha queda fuera a propósito hasta tener datos con fuente y año
 * (Pew 2017, Wikidata P1387; ver investigacion/orientacion-politica-medios.md). Un medio que no
 * está aquí no lleva ninguna etiqueta.
 */
data class SourceProfile(
    val hosts: List<String>,
    @StringRes val label: Int
)

object SourceProfiles {

    val all: List<SourceProfile> = listOf(
        SourceProfile(listOf("rtve.es"), R.string.source_profile_public_es),
        SourceProfile(listOf("orf.at"), R.string.source_profile_public_at),
        SourceProfile(listOf("bbc.co.uk", "bbc.com"), R.string.source_profile_public_uk),
        // Pie de imprenta de kontrast.at: lo edita el club parlamentario del SPÖ (comprobado el 2026-12-02).
        SourceProfile(listOf("kontrast.at"), R.string.source_profile_party_spo)
    )

    fun forUrl(url: String): SourceProfile? {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return null
        return all.firstOrNull { profile -> profile.hosts.any { host == it || host.endsWith(".$it") } }
    }
}
