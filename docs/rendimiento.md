# Auditoría de Memoria y Rendimiento

Revisión estática del código fuente sobre `main` (sin modificar código). Los riesgos están agrupados por categoría e incluyen archivo y línea exacta.

---

## 1. Consultas de Room pesadas y listas sin paginar

1. **`NewsDao.observeArticles()` carga toda la tabla `articles` incluyendo `content_markdown`**
   - **Archivo:** [`NewsDatabase.kt`](../app/src/main/java/dev/cpsaul/noticias/data/local/NewsDatabase.kt#L222-L223) (líneas `222–223`).
   - **Código:** `SELECT * FROM articles ORDER BY published_at DESC`
   - **Riesgo:** Aunque la UI recorta en memoria con `visibleFeedLimit = 80` ([`NewsViewModel.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt#L134)), Room materializa **todos** los `ArticleEntity` y el texto completo `content_markdown` de cada artículo en el heap de la JVM cada vez que cambia una sola fila (p. ej. al marcar como leído). Con cientos/miles de artículos, genera presión de memoria y picos de GC.
   - **Mitigación sugerida:** Usar una proyección ligera (sin `content_markdown`) para las listas del feed y paginar con `Paging 3` o `LIMIT`/`OFFSET` en SQLite.

2. **Búsqueda SQL con `LIKE '%...%'` sin índice cuando no se usa FTS4**
   - **Archivo:** [`NewsDatabase.kt`](../app/src/main/java/dev/cpsaul/noticias/data/local/NewsDatabase.kt#L234-L243) (líneas `234–243`).
   - **Riesgo:** `searchArticles` ejecuta un *full table scan* sobre `title`, `content_markdown` y `summary`. Aunque `searchArticleIdsFts` (líneas `349–358`) ya usa `articles_fts`, la consulta `LIKE` sigue expuesta en `NewsRepository.searchArticles` ([`NewsRepository.kt`](../app/src/main/java/dev/cpsaul/noticias/data/repository/NewsRepository.kt#L53)).

3. **Recorte de lista solo en memoria (`visibleFeedLimit`) y filtrado completo en `NewsUiState`**
   - **Archivo:** [`NewsViewModel.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt#L134-L172) (líneas `134`, `139–172`).
   - **Riesgo:** `filteredArticles()` y `articlesMatchingSearch()` recorren toda la lista `articles` en memoria en cada consulta/recomputación; cuando `ftsMatchedIds == null`, aplican `.lowercase().contains(q)` sobre `contentMarkdown` completo de cada artículo.

---

## 2. Memoria de imágenes y caché de bitmaps

4. **Decodificación repetida desde disco sin `LruCache` compartido en memoria**
   - **Archivo:** [`AsyncImages.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/AsyncImages.kt#L14-L36) (líneas `14–36`).
   - **Nota positiva:** `rememberScaledFileBitmap` ya escala con `inSampleSize` en `Dispatchers.IO` (evitando decodificar a resolución nativa completa).
   - **Riesgo:** Al salir un ítem del `LazyColumn` y volver a entrar al hacer scroll, `produceState` vuelve a leer y decodificar el archivo desde disco cada vez (no existe un `LruCache<String, ImageBitmap>` acotado en MB), generando asignaciones frecuentes de bitmaps y GC.

5. **Decodificación de imagen de lector hasta `1080 px` sin límite de caché en memoria**
   - **Archivo:** [`ExpressiveNavigation.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/ExpressiveNavigation.kt#L278) (línea `278`).
   - **Riesgo:** `rememberScaledFileBitmap(imageLocalPath, maxDimensionPx = 1080)` puede retener bitmaps de varios megabytes por tarjeta en el pager si no se limita el número de páginas mantenidas fuera de pantalla (`beyondViewportPageCount`).

6. **Foto de perfil con `ImageDecoder.ALLOCATOR_SOFTWARE`**
   - **Archivo:** [`NewsViewModel.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt#L722-L735) (líneas `722–735`).
   - **Riesgo:** La decodificación por software mantiene el bitmap en heap de la app/Dalvik en lugar de memoria gráfica hardware, aunque el escalado previo acota el tamaño.

---

## 3. Recomposiciones y trabajo en `combine` / UI

7. **Recálculo de `DailyBriefingSelector` y asignación de `clusterKey` en cada emisión de `combine`**
   - **Archivo:** [`NewsViewModel.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt#L259-L289) (líneas `259–289`).
   - **Riesgo:** Cualquier cambio en `preferences.state`, `chatGptOAuthManager.session` o `isRead` de un artículo dispara todo el `collect`, reconstruye `articles.map { it.id }` y vuelve a ejecutar `DailyBriefingSelector.selectBriefing(articles)` sobre la lista completa (aunque esté en `Dispatchers.Default` y `VisualStoryClusterer` sí cachee por `clusterKey`).

8. **Filtrado por categoría por página dentro del `HorizontalPager`**
   - **Archivo:** [`NewsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt#L178-L180) (líneas `178–180`) y [`NewsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt#L678-L680) (líneas `678–680`).
   - **Riesgo:** `remember(articles, pageCategory, feedCategoriesById)` se ejecuta independientemente por cada página instanciada del `HorizontalPager`, duplicando pasadas sobre `articles` cuando el usuario desliza entre secciones.

9. **Emisión de nuevo `StateFlow` completo (`NewsUiState`) en cada actualización parcial**
   - **Archivo:** [`NewsViewModel.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt#L108-L135) (líneas `108–135`).
   - **Riesgo:** Un único `NewsUiState` agrupa `articles`, `settings`, `playbackState`, `articleAiStates` y `searchQuery`. Al actualizar el progreso de audio o el estado de carga de IA de un solo artículo, toda pantalla que observe `uiState` recibe una nueva instancia y debe comprobar igualdad de parámetros para saltar recomposiciones.

---

## 4. Carga de noticias sin tirones (1.33.0)

Lo que causaba tirones al cargar y actualizar, y cómo queda:

- **Una escritura por fuente.** Al sincronizar, cada fuente hacía hasta cuatro escrituras sueltas (estado, dirección, nombre, artículos) y cada una hacía que Room releyera la lista entera. Ahora `NewsDao.saveFeedSync` las junta en una transacción.
- **Fotos recuperadas de una vez.** `recoverOldImages` guardaba cada foto por separado (hasta 15 relecturas seguidas justo al acabar de actualizar). Ahora las guarda juntas con `NewsDao.setArticleImages`.
- **La Portada solo se rehace si cambian los artículos.** El `combine` del ViewModel reutiliza historias, grupos, opinión y secciones si los artículos (misma instancia), las fuentes de recetas, lo destacado y las categorías no cambian. Antes la hora de sincronización de cada fuente rehacía la Portada entera.
- **Fuera del hilo principal.** El `combine` corre con `flowOn(Dispatchers.Default)`: pasar las 1.500 filas de Room a artículos ya no ocurre en el hilo principal.
- **Secciones de Artículos hechas en el ViewModel** (`buildArticleSections`, una pasada). Antes cada página del pager filtraba los 1.500 artículos al pintarse y comparaba listas enteras en `remember`.
- **Mapas de fuentes estables.** `feedTitlesById` y `feedCategoriesById` viven en el estado y conservan la misma instancia si no cambian; antes cada sincronización de una fuente creaba mapas nuevos y repintaba todas las tarjetas.
- **Repintado acotado al sincronizar.** Mientras dura la sincronización, las listas se repintan como mucho cada 500 ms (`SYNC_UI_INTERVAL_MS`); lo que llega entretanto se junta.
- **Tarjetas.** La entradilla se calcula una vez por artículo (`remember`) y las filas llevan `contentType` para reutilizarse al desplazar.

## 5. Sin conexión (1.34.0)

- **Causa del icono que tapaba la lista.** El icono flotante de «tirar para actualizar» estaba atado a toda la sincronización, también a la automática, y nadie miraba si había red: con wifi sin internet se esperaba el tiempo límite de cada fuente, de dos en dos.
- **El icono flotante solo confirma el gesto** (`PullToSync`, 600 ms). El progreso se ve en la cabecera: el indicador pequeño de Portada y una línea de 2 dp en Artículos.
- **`NetworkMonitor`** dice si hay red. Sin ella no empiezan la sincronización, la recuperación de fotos, ChatGPT ni DeepL. AiHub sigue con el modelo del móvil; el contraste, que va por la nube, no.
- **Si la red se va a mitad**, se cortan las descargas y se quita el progreso al momento. Al volver, se hace la actualización pendiente.
- **Wifi sin internet:** si las 4 primeras fuentes no contestan y ninguna lo ha hecho, no se piden las demás.
- **Aviso:** una línea dentro de la página («Sin conexión. Ves lo guardado.»), nunca encima de las noticias.

---

## 6. Lector sin tirones (1.37.0)

Qué causaba los tirones al entrar en un artículo, pasar al siguiente y volver, y cómo queda:

- **El texto va por párrafos.** El cuerpo entero era un solo elemento de la lista: abrir un artículo medía todos sus párrafos en un fotograma. Ahora cada párrafo es un elemento (`markdownBodyItems`) y solo se preparan los que se ven.
- **Limpiar el texto, una vez y fuera del hilo principal** (`ReaderBodies`). Quitar menús de la web y el titular repetido recorría el artículo entero en cada repintado, también con cada palabra leída en voz alta.
- **Los vecinos, listos antes de deslizar.** Al pararte en un artículo se leen, se limpian y se montan el siguiente y el anterior, de uno en uno y con la pantalla quieta (`ScrollWatch`). No piden verificaciones, resúmenes ni se marcan como leídos hasta que los lees (`isActive`).
- **Portada, Artículos y Aprender no se desmontan al leer.** Se rehacían enteras en el primer fotograma de la vuelta. Se quedan debajo, sin dibujarse, tocarse ni leerse con TalkBack (`homeLayer`), y solo se ponen al día si cambian las noticias (`HomeStateHolder`). Sus hojas y diálogos deben mirar `LocalHomeOnScreen`, o taparían el lector.
- **Se esconden solo con la animación acabada (2.2.2).** `Transition.isRunning` sigue en falso el fotograma en que cambia la pantalla: mirar solo eso las escondía un fotograma antes de moverse y se veía un parpadeo al abrir. Hay que exigir también `currentState == currentRoute` (`routeSettled`).
- **«Leído» se escribe 0,9 s después.** La escritura hace releer la lista de artículos y caía en plena animación.
- **La lista que recorres se fija al abrir.** Antes se filtraba en el hilo principal con cada cambio de estado, y al marcar uno como leído la Portada se reordenaba y cambiaba el «siguiente».
- **La foto guarda su sitio** mientras se lee del disco, y se sube a la gráfica antes de enseñarla.

Medido con la app entera en la JVM (Robolectric, 1.200 artículos de 60 párrafos, mediana). Sirve para comparar, no son los milisegundos del móvil:

| Peor fotograma | 1.33.0 | 1.37.0 |
|---|---|---|
| Abrir un artículo | 103 ms | 31 ms (antes de que empiece a moverse) |
| Pasar al siguiente, durante el gesto | 103 ms | 8 ms |
| Volver a la lista | 35 ms | 7 ms |

Preparar cada vecino cuesta un fotograma de unos 28 ms, con la pantalla quieta. Lo comprueban `LectorFluidoRobolectricTest` y `LectorNavegacionRobolectricTest`.

## 7. Bajar sin que la pantalla se vaya de lado (1.37.1)

Todo `HorizontalPager` va dentro de `PagerGestureSlop` ([`PagerGestures.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/PagerGestures.kt)) y el contenido de cada página dentro de `PageContentSlop`:

- **Dirección antes que distancia.** El pager solo se mueve si el dedo va a 30° o menos de la horizontal y recorre 24 dp. Si el gesto pasa a ser vertical, queda bloqueado hasta levantar el dedo, también en la cabecera, donde no hay lista que compita.
- **Mientras la página se coloca.** Compose da al pager cualquier toque durante esa animación. En su tramo final `userScrollEnabled` es `false`, así que el dedo mueve la lista. `quickPagerFling` acorta la animación para que dos deslizamientos seguidos cuenten.
- **Filas horizontales dentro de una página** (categorías): dentro de `RowGestureLock`, para que no se muevan al bajar ni arrastren la pestaña al llegar al tope.
- **De Artículos a otra pestaña, solo desde los extremos (2.0.0).** `NestedPagerGate` mira, al apoyar el dedo, si la categoría está quieta en la primera (deja pasar a Portada) o en la última (deja pasar a Aprender). En otro caso el gesto solo cambia de categoría, también sobre la cabecera y con deslizamientos seguidos. Se decide una vez por gesto.
- **Ningún pager se queda entre dos páginas (2.2.1).** Al levantar el dedo, `NestedPagerGate` cierra `userScrollEnabled`, y un pager desactivado ignora la inercia que le pasa el de dentro: si se soltaba antes de la mitad, la pantalla quedaba partida entre Artículos y Aprender y ya no atendía al dedo. Ahora la puerta coloca ella misma las pestañas al soltar (`settleOuter`). Además, `PagerGestureSlop` vigila todos los pagers y asienta el que quede quieto a medias sin dedo encima. Esa animación nunca va dentro de un `collectLatest` que observe el mismo pager: se cancelaba sola en el primer fotograma.
- **Tests:** `PagerGesturesRobolectricTest`. Usa el umbral de un móvil (8 dp); Robolectric trae 16 dp y con él no se veía el fallo.

## 8. Icono y nombre del medio (1.40.0)

- **Un estado por medio** (`OutletIcons.ofFeed`). Al llegar un icono solo se repintan las tarjetas de ese medio; no pasa por `NewsUiState`, que repintaría la lista entera.
- **En memoria y pequeños.** Un PNG de 96 px por web, leído una vez al abrir y fuera del hilo principal. Al desplazar no se lee ni se decodifica nada.
- **Fuera de la caché de fotos** (`files/outlet_icons`): hacer sitio o vaciar la caché no los borra, así que salen sin conexión y en los guardados.
- **Se piden a la web del medio**, nunca a un servicio de terceros, de cuatro en cuatro y después de sincronizar. Con icono se revisa a los 90 días; sin icono, a la semana; sin respuesta, a la hora.
- **La antigüedad («3 h») avanza cada minuto** con `NewsClock`; con `derivedStateOf`, la tarjeta solo se repinta si cambia el texto.

## 9. Barra de lo que suena y cola (2.1.0)

- **La barra vive fuera del lector y de las pestañas**, encima de todo ([`NowPlayingBar.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/NowPlayingBar.kt)). Recibe solo título, pausa, frase y número en cola: se repinta con cada frase, no con cada palabra.
- **El hueco de abajo no cambia al deslizar.** `LocalNowPlayingInset` depende de que haya algo cargado o en cola, no de si la barra se ve, para no rehacer la lista del lector a mitad de gesto.
- **Las tarjetas no leen la cola.** El menú la consulta al abrirse (`LocalListenQueue`), así que añadir una noticia no repinta la lista.
- **La lista de «Lectura continua» se fija al pulsar «Escuchar».** La página del lector solo pasa sola si estaba en el artículo que acaba (`ListenAdvance`).

## 10. Noticias nuevas sin saltos (2.5.3)

- **Entran juntas.** Mientras se sincroniza, Portada y las categorías conservan las noticias que había, al día en lo leído, guardado, borrado y las fotos. Las nuevas entran al acabar o, si se alarga, cada 8 s ([`SyncListHold`](../app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/SyncListHold.kt)). Antes las listas se recolocaban hasta dos veces por segundo. La primera carga no espera.
- **Con animación.** En una columna las nuevas aparecen y empujan a las demás; en la cuadrícula y en la Portada compuesta, cada hueco se funde.
- **Arriba del todo, la lista sigue arriba**; más abajo, en la noticia que se veía (`order` en `NewsList`).
- **Las fotos guardan su sitio** en todas las tarjetas y aparecen con un fundido corto (`PhotoInPlace`). En el móvil el titular se estrechaba de golpe al cargar la miniatura.
- **Tests:** `SyncListHoldTest` y `NewsListArrivalRobolectricTest`.

## 11. Muelle de carga en la cabecera (2.6.0)

- **El avance no pasa por `NewsUiState`.** `NewsViewModel.syncProgress` cambia con cada fuente que termina; la cabecera lo recibe como lambda y solo lo lee [`SyncWave`](../app/src/main/java/dev/cpsaul/noticias/ui/components/SyncWave.kt), así que no se repinta nada más.
- **No mueve nada**: ocupa siempre su sitio, a la derecha del nombre y apoyado en su base.
- **Tests:** `SyncWaveRobolectricTest`.
