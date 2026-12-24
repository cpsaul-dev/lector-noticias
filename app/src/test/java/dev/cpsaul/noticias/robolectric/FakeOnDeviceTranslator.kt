package dev.cpsaul.noticias.robolectric

import dev.cpsaul.noticias.ai.OnDeviceTranslator

/** ML Kit simulado: «traduce» poniendo «[idioma] » delante de cada línea. */
internal class FakeOnDeviceTranslator(vararg downloaded: String) : OnDeviceTranslator {
    val languages = downloaded.toMutableSet()
    val translated = mutableListOf<String>()
    val downloads = mutableListOf<Pair<String, Boolean>>()
    var failDownload = false
    var onTranslate: suspend (String) -> Unit = {}

    override suspend fun downloadedLanguages(): Set<String> = languages + "en"

    override suspend fun download(language: String, allowMobileData: Boolean) {
        downloads += language to allowMobileData
        check(!failDownload) { "descarga fallida" }
        languages += language
    }

    override suspend fun delete(language: String) {
        languages -= language
    }

    override suspend fun translate(texts: List<String>, source: String, target: String): List<String> = texts.map {
        onTranslate(it)
        translated += it
        "[$target] $it"
    }
}
