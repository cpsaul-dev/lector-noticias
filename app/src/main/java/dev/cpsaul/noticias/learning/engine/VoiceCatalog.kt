package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Las voces de Sapere que lee D'Voile, sin Android para poder probarlas. Son las mismas de
 * `VoiceCatalog.kt` de Sapere, menos las de Piper (necesitan eSpeak NG, que es GPL).
 * Direcciones con versión fija: si cambia un fichero, cambia también su suma SHA-256.
 */
private const val POCKET_ADDRESS =
    "https://huggingface.co/kyutai/pocket-tts-without-voice-cloning/resolve/0fc18535ef60b43603130f82832a2b6dbbe6b04b/languages/"

/** Pokka lee con los mismos ficheros en varios idiomas; aquí solo se usa en español. */
private const val POKKA_ADDRESS = "https://huggingface.co/bgub/pokka/resolve/1d01f1defb43f71f35869675f0dd00be3a366ed1/pokka-mini-web/"

/** Acentos del español, como regiones. */
private const val SPAIN = "ES"
private const val LATIN_AMERICA = "419"

/** Idiomas con voces de Sapere. Los demás siguen con la voz natural de siempre. */
val VOICE_LANGUAGES = listOf("es", "de", "en", "fr")

/** «de-AT» → «de». */
fun voiceLanguage(langCode: String): String = Locale.forLanguageTag(langCode).language.lowercase(Locale.ROOT)

/**
 * Un fichero que se baja: [path] desde la dirección del modelo y [checksum] en SHA-256. Si
 * [isIncluded], ya viene en la app y solo se copia.
 */
class VoiceFile(val path: String, val size: Long, val checksum: String, val isIncluded: Boolean = false) {
    val name = path.substringAfterLast('/')
}

/** Quien lee. [volume] iguala el volumen de todas; [region] es el acento, si el idioma tiene varios. */
class Voice(val id: String, val name: String, val volume: Float, val file: VoiceFile, val region: String? = null)

/** Lo que comparten varias voces. El primero de [files] es el modelo. */
class VoiceModel(
    val id: String,
    val language: String,
    val address: String,
    val files: List<VoiceFile>,
    val voices: List<Voice>,
)

private class PocketVoice(val name: String, val volume: Float, val file: VoiceFile, val region: String? = null)

private fun pocket(language: String, folder: String, model: VoiceFile, pieces: VoiceFile, vararg voices: PocketVoice) = VoiceModel(
    "pocket-$language", language, "$POCKET_ADDRESS$folder/", listOf(model, pieces),
    voices.map { Voice("pocket-$language-${it.file.name.substringBefore('.')}", it.name, it.volume, it.file, it.region) },
)

private fun pokkaVoice(language: String, name: String, volume: Float, size: Long, checksum: String, region: String?): Voice {
    val file = VoiceFile("voices/${name.lowercase()}.safetensors", size, checksum, isIncluded = true)
    return Voice("pokka-$language-${name.lowercase()}", name, volume, file, region)
}

/** Las primeras: son las que mejor entonan en español. */
private val POKKA = VoiceModel(
    "pokka", "es", POKKA_ADDRESS,
    listOf(
        VoiceFile("model.safetensors", 131_976_892, "647b5af7b272f89126df65df1a14357ea8bb700e1f035920a89a11964a8d5c4b"),
        VoiceFile("tokenizer-v5.json", 961_201, "631b948cc618319785a833f1d210b2d4c4278e7a2690cc0d559578e771036b46"),
    ),
    listOf(
        pokkaVoice("es", "Julia", 1.25f, 12_376, "1262c929de5f70c5de320d2c40bb8bc1b4b6d0968f3f6b873303276d79c6989c", SPAIN),
        pokkaVoice("es", "Teresa", 1.52f, 12_504, "e98b2f2787067f916f5c7f85c1fa31ac9107331069acda21c744c7fabef8c3d3", SPAIN),
        pokkaVoice("es", "Nuria", 1.46f, 9_048, "8bfc7818b727fcd95c5c152137ff5cca87f41c0d6e746002b288c4122b108d9e", SPAIN),
    ),
)

private val POCKET = listOf(
    pocket(
        "es", "spanish",
        VoiceFile("model.safetensors", 219_029_196, "c4988ff376692f2ab1e85b17350755b08f16e49c0b5f0de8b271efa9abd71de7"),
        VoiceFile("tokenizer.json", 246_610, "9ade09bbdc64ab2b59952b90773fa0890b780ece4fd5aef0d36a00c6ad5f0531"),
        PocketVoice("Carmen", 0.97f, VoiceFile("voices/carmen.safetensors", 1_820_464, "58933141e64ee274f38380ec31fa2f9910b298271c90b7aa0ab83ce2c4b429ba", isIncluded = true), SPAIN),
        PocketVoice("Charles", 1.93f, VoiceFile("embeddings/charles.safetensors", 6_195_000, "e3571dae96c2a1fdac148a1c474ae48f4b1fcd696dabbaa753d64514c294ef3c"), SPAIN),
        PocketVoice("Daan", 1.62f, VoiceFile("embeddings/daan.safetensors", 3_884_848, "230535e6bd094a3c13fac333642f6b9369512443fb3b8b646c8925f1ca920547"), SPAIN),
        PocketVoice("Lola", 1.49f, VoiceFile("embeddings/lola.safetensors", 5_457_720, "967b8f08639345ff5ad1a912a5542fe421518c3f80b87d52078c6726348ab1e7"), LATIN_AMERICA),
        PocketVoice("Vera", 1.41f, VoiceFile("embeddings/vera.safetensors", 6_686_520, "5c6000c09ee493cd14d84051c5e6f09ce0afd5907d9b79ff840d00636c335a56"), LATIN_AMERICA),
        PocketVoice("Marius", 1.69f, VoiceFile("embeddings/marius.safetensors", 6_244_152, "9f5efb293cb02ffe40e8ae8e54633a30c5cc00dd67081d0031d4358131c48b1e"), LATIN_AMERICA),
    ),
    pocket(
        "en", "english",
        VoiceFile("model.safetensors", 219_029_196, "4c56cbd171c63e8a26ea61f5d48b8a0cd8f3c51f4652c0ab9a19bfcced8c931d"),
        VoiceFile("tokenizer.json", 245_020, "f498428e1eafee50492f7be13dc9bfafcfc12e508cd0eb1b01c92ecd5d8c6687"),
        PocketVoice("Alba", 0.82f, VoiceFile("embeddings/alba.safetensors", 6_244_152, "5850f417028fb2bf6de31e5e395e56ee7a21ac0e52ef31aebd4a6a2847d72e9c")),
        PocketVoice("Vera", 1.09f, VoiceFile("embeddings/vera.safetensors", 6_686_520, "fe136ebb9c88b65803e73ab8fc04fcc7faaa5aa790559bdab3d2382826eea44a")),
        PocketVoice("Marius", 2.25f, VoiceFile("embeddings/marius.safetensors", 6_244_152, "05621a1fa88bfe110063dd6fd206d0262891e374a36a04edc309317e961f14c9")),
        PocketVoice("Peter", 3.07f, VoiceFile("embeddings/peter_yearsley.safetensors", 3_639_088, "f0eb3f23bb8e2ce5203a27ee4369ebeba07eda564cecebd84ccbdb4d9507cbca")),
    ),
    pocket(
        "de", "german",
        VoiceFile("model.safetensors", 219_029_196, "9fe42605604832349e3f495177bde56b77ae8fee73b2ed4b63236092ccde7621"),
        VoiceFile("tokenizer.json", 245_966, "2d77849811e3d1b6ae80e5b11b203f57e1847901104d8a0573b34f46f8dddb53"),
        PocketVoice("Jürgen", 2.76f, VoiceFile("embeddings/juergen.safetensors", 6_096_696, "65104a25b2aa797c50b2cee555cb75deb6abba10169168b95857227a054126d1")),
        PocketVoice("Alba", 0.75f, VoiceFile("embeddings/alba.safetensors", 6_244_152, "e34da39d613abe74a8a255426c816738372f085a83604c0c441845d7ae6c8192")),
        PocketVoice("Vera", 1.01f, VoiceFile("embeddings/vera.safetensors", 6_686_520, "b3e44170a5a4fa97ecdabaac23706cc06e03bd3e9c0492b2aa43582c6cdc18cc")),
        PocketVoice("Marius", 1.76f, VoiceFile("embeddings/marius.safetensors", 6_244_152, "1919d2fed89aa8f894753569fe15079f20abc4c9859ed9da889c8b282b244449")),
    ),
    pocket(
        "fr", "french",
        VoiceFile("model.safetensors", 219_029_196, "56366cfed6c25bfcd3bf4c61e66e06efaf52e78a5d06e1dcade1c588495bc699"),
        VoiceFile("tokenizer.json", 246_403, "6211acffe9cb95172f71f0051f18e26ea305b2b32ea00b331ee976551c70887f"),
        PocketVoice("Estelle", 0.86f, VoiceFile("embeddings/estelle.safetensors", 7_571_256, "d9efd55657f74ba9483caec23f9fd1d155e121b058feef86af3760d54ea8aa15")),
        PocketVoice("Vera", 0.92f, VoiceFile("embeddings/vera.safetensors", 6_686_520, "dca0db2aa7d5e63dab39a1826f7a4833b6852057eebb1ce21f4cd0945dce9870")),
        PocketVoice("Charles", 1.0f, VoiceFile("embeddings/charles.safetensors", 6_195_000, "956942f32745023f512ca99a45514648c8bbf4a4edc5bb5fdcb7c1a5dd5fbf97")),
        PocketVoice("Peter", 2.59f, VoiceFile("embeddings/peter_yearsley.safetensors", 3_639_088, "ecd54a21b65e9d94964756421b0b2d2742be3075409aeb52806da2ea15b90880")),
    ),
)

val VOICE_MODELS = listOf(POKKA) + POCKET

fun voiceModelOf(voiceId: String): VoiceModel? = VOICE_MODELS.find { model -> model.voices.any { it.id == voiceId } }
