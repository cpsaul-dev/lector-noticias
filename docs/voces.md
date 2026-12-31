# Voces de Sapere (2.12.0)

- **Qué son:** las voces de la app Sapere (Pokka y Pocket TTS), sin internet, en español, alemán, inglés y francés. En los demás idiomas, y si no se elige ninguna, lee la voz natural de siempre (Supertonic) o la del móvil.
- **Motor:** [`rust/voces`](../rust/voces) une la app con `sapere_speech`, de [Sapere](https://github.com/cpsauldev/sapere-android), en una versión fija (`rev`). Va **sin Piper**: necesita eSpeak NG, que es GPL. Lo compila la tarea `:app:cargoBuild` al hacer el APK, no en los tests. Hace falta Rust con `rustup target add aarch64-linux-android` y el NDK de `app/build.gradle.kts`. Solo ARM de 64 bits: en el emulador lee la voz de siempre.
- **Catálogo:** [`VoiceCatalog.kt`](../app/src/main/java/dev/cpsaul/noticias/learning/engine/VoiceCatalog.kt), igual que el de Sapere. Direcciones con versión fija y suma SHA-256. Las muestras y las voces pequeñas van en `assets/voices`.
- **Bajar, elegir y borrar:** [`SapereVoices.kt`](../app/src/main/java/dev/cpsaul/noticias/learning/audio/SapereVoices.kt). El modelo se baja una vez para todas sus voces, y si se corta sigue por donde iba.
- **Leer:** [`VoiceReader.kt`](../app/src/main/java/dev/cpsaul/noticias/learning/audio/VoiceReader.kt). Empieza antes de tener la frase entera y hace la siguiente mientras suena esta. Si el móvil no da abasto, espera a tener más. A los 5 minutos de parar suelta la memoria.
- **Quién lee:** [`AppVoice.kt`](../app/src/main/java/dev/cpsaul/noticias/learning/audio/AppVoice.kt). El reproductor solo habla con ella. Si una voz falla, la frase se repite con la siguiente opción.
- **Atribuciones:** en Acerca de. Si se añade una voz, se añade también ahí.
- **Tests:** `VoiceCatalogTest`, `VoiceReaderTest` y `VocesSapereRobolectricTest`. El sonido de verdad no lo cubre ningún test.
