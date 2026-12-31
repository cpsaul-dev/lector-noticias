# Pódcast de noticias (2.11.0)

- **Entrada:** los auriculares de Portada y de Artículos. «Titulares» (titular y comienzo de cada noticia) o «Noticias completas» (enteras, seguidas).
- **Qué entra:** [`PodcastPicker`](../app/src/main/java/dev/cpsaul/noticias/domain/engine/PodcastPicker.kt): solo noticias en el idioma del móvil, hasta 10, primero las no leídas. Sin IA y sin traducir. Lo que se oye entero queda como leído.
- **Quién manda:** [`ListeningSession`](../app/src/main/java/dev/cpsaul/noticias/learning/audio/ListeningSession.kt) lleva la cola, la lista y el paso de una noticia a otra. Vive con la app, no con la pantalla: no mover esto al ViewModel, o el pódcast se para al cerrar la app.
- **Fuera de la app:** [`LearningPlaybackService`](../app/src/main/java/dev/cpsaul/noticias/learning/audio/LearningPlaybackService.kt) (notificación, pantalla de bloqueo y auriculares). En pausa se queda 30 minutos. Nunca pararlo con `stopService`: si aún no ha enseñado su notificación, Android cierra la app.
- **Tests:** `PodcastPickerTest`, `PortadaPodcastTest` y `PodcastRobolectricTest`.
