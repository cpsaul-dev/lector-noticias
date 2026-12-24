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

## 6. Bajar sin que la pantalla se vaya de lado (1.34.1)

Todo `HorizontalPager` va dentro de `PagerGestureSlop` ([`PagerGestures.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/PagerGestures.kt)) y el contenido de cada página dentro de `PageContentSlop`:

- **Dirección antes que distancia.** El pager solo se mueve si el dedo va a 30° o menos de la horizontal y recorre 24 dp. Si el gesto pasa a ser vertical, queda bloqueado hasta levantar el dedo, también en la cabecera, donde no hay lista que compita.
- **Mientras la página se coloca.** Compose da al pager cualquier toque durante esa animación. En su tramo final `userScrollEnabled` es `false`, así que el dedo mueve la lista. `quickPagerFling` acorta la animación para que dos deslizamientos seguidos cuenten.
- **Filas horizontales dentro de una página** (categorías): dentro de `RowGestureLock`, para que no se muevan al bajar ni arrastren la pestaña al llegar al tope.
- **Tests:** `PagerGesturesRobolectricTest`. Usa el umbral de un móvil (8 dp); Robolectric trae 16 dp y con él no se veía el fallo.
