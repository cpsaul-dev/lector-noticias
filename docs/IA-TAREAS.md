# Catálogo de Tareas de IA — Lector de Noticias (`docs/IA-TAREAS.md`)

### Estándar Transversal de Integración con Núcleo AI
- **Librería Cliente Estándar Única (`dev.cpsaul.conectoria:client`):** Todas las apps del ecosistema utilizan la misma biblioteca cliente compartida. Lo único que varía entre aplicaciones es el catálogo de tareas (`TaskType`), el payload de entrada y el schema de respuesta.
- **Enrutamiento gobernado por la App (App-Driven Routing):** Cada app define y decide cuándo enrutar a local o a nube. Núcleo AI actúa como enrutador y despachador agnóstico: se encarga de ejecutar y enrutar según la orden explícita de la app (`preference`: `LOCAL_ONLY`, `CLOUD_ONLY`, `LOCAL_PREFERRED`), comprobando únicamente que existan los permisos del usuario (`grants.cloud == true`). Esto simplifica el diseño eliminando lógica de negocio redundante en el hub central.
- **Coordinación Central:** Núcleo AI se encarga de coordinar los recursos del sistema (RAM, NPU, cola de inferencia concurrente) entre todas las apps cliente conectadas.
- **Protocolo de Incidencias hacia Núcleo AI:** Si una app no consigue conectarse con Núcleo AI o detecta fallos en el conector IPC, se debe registrar la traza técnica y abrir issue en `cpsaul-dev/Aihub` (Ref: Issue #72).

---

Cada tarea declarada por el Lector de Noticias a **Núcleo IA** mediante `setRules(AppRules(...))` en `dev.cpsaul.conectoria:client:1.9.0`:

| ID de tarea (`task`) | Opción (`option`) | Privacidad (`privacy`) | Tiempo máx. (`maxWaitMillis`) | Política de Degradación Offline (§4 Manifiesto) |
|---|---|---|---|---|
| `resumen_ejecutivo` (`Summarize`, incluye «Cifras y plazos» si el artículo los trae) | `LOCAL` | `ALLOW_CLOUD` (solo si el permiso de Núcleo lo autoriza; por defecto ejecuta en local) | `45_000` | Fallback determinista al primer párrafo extraído (*lead*) sin bloquear la UI. |
| `accion_rapida_traducir` (`QuickAction: TRANSLATE`) | `LOCAL` | `LOCAL_ONLY` | `25_000` | Glosario/diccionario local determinista offline. |
| `accion_rapida_fuentes` (`QuickAction: SOURCE_AUDIT`) | `LOCAL` | `LOCAL_ONLY` | `30_000` | 1.8.0: «Puntos discutibles». JSON `{"puntos": [{"cita", "tipo", "atribuido_a", "por_que"}]}`, máximo 5; `DebatablePointsParser` comprueba la cita literal y el tipo, y el lector pone una nota bajo su párrafo. |
| `accion_rapida_contexto` (`QuickAction: BACKGROUND_CONTEXT`) | `LOCAL` | `LOCAL_ONLY` | `30_000` | 1.8.0 (P0): solo con lo que dice el propio texto, JSON `{"puntos": [{"texto", "cita"}]}`; `QuickContextBuilder` comprueba cada cita en el artículo y que la frase no traiga cifras, nombres ni etiquetas que no estén. Lo que no pasa se quita y se avisa. |
| `accion_rapida_preguntar` (`AskArticle`) | `LOCAL` | `LOCAL_ONLY` | `45_000` | 1.12.0: botón IA › Preguntar. Pregunta abierta sobre la noticia, solo con el texto del artículo; JSON `{"en_el_texto", "respuesta", "citas"}`. `ArticleQuestions` comprueba sin IA que las citas sean literales y que la respuesta no traiga cifras, nombres, etiquetas ni citas que no estén en sus párrafos; si no pasa, no se enseña. Si el texto no responde: «El artículo no lo dice». Sin caché ni memoria: solo van las 2 últimas respuestas comprobadas de la misma lectura. Casos trampa: `ArticleQuestionsTest`. |
| `matriz_cobertura` (`ContrastSources`, «Contraste de fuentes») | `COMPLEX` | `ALLOW_CLOUD` | `60_000` | Medios: los del mismo grupo en tus fuentes y hasta 3 más buscados en internet en ese momento (`WebNewsSearch`: Google News RSS, sin clave, solo se envía el titular; la página de cada resultado se baja y se usa su texto; un medio por dominio, ±4 días). Hacen falta 2 o más medios; si no, la app lo dice sin llamar a la IA. Cada cita se comprueba en el texto de su medio (`SourceContrastBuilder`) y se descarta si no aparece. El nombre de la tarea se conserva para no pedir permisos nuevos en AiHub. |
| `resumen_combinado_fuentes` (`SummarizeStory`) | `COMPLEX` | `ALLOW_CLOUD` (la app la pide como `PREFER_LOCAL`: solo titulares y entradillas) | `60_000` | La vista de historia de la Edición muestra la comparación determinista de `ClusterComparator` (términos comunes y propios de cada medio) y la lista de fuentes. |
| `aprender_palabra` / `aprender_frase` | `LOCAL` | `ALLOW_CLOUD` | `30_000` | Búsqueda en diccionario/vocabulario FSRS local; error tipado si requiere IA. |
| `aprender_traducir` / `aprender_adaptar` | `COMPLEX` | `ALLOW_CLOUD` | `120_000` | Se conserva el texto original del artículo sin bloqueo. |
| `aprender_preguntas` | `LOCAL` | `ALLOW_CLOUD` | `60_000` | Repaso FSRS determinista offline con tarjetas guardadas. |
| `aprender_gramatica` | `LOCAL` | `ALLOW_CLOUD` | `30_000` | Gramática en contexto: una pregunta sobre una frase de tus lecturas; sin IA, se ofrece repaso y dictado. |
| `aprender_escribir` | `LOCAL` | `ALLOW_CLOUD` | `45_000` | Escribir 2 o 3 frases con tus palabras y recibir la corrección; sin IA, error claro con la fuente. |
| `aprender_elegir_palabras` | `LOCAL` | `ALLOW_CLOUD` | `45_000` | «Añadir 5 palabras de este texto» al terminar un artículo: la IA propone palabras con su frase literal; lo que ya tienes se filtra en el móvil. |

---

### Aislamiento de Datos No Fiables y Proveedor Alternativo (ChatGPT OAuth 2.0 + PKCE)
- Todo contenido externo (titulares, cuerpos HTML/Markdown, fragmentos) se encapsula con `PromptData.wrapUntrusted` (delimitadores `<<<DATO-{nonce}>>> ... <<<FIN-{nonce}>>>` y truncado consciente de límites de párrafo/oración).
- Además de **AiHub (Núcleo IA)**, la aplicación admite autenticación oficial **Sign in with ChatGPT** para proyectos de código abierto (`ChatGptOAuthManager` + `ChatGptResponsesConnector`), utilizando `client_id=dynamic_agent_client` en el primer registro, PKCE S256, loopback local en `127.0.0.1` y almacenamiento cifrado en Android Keystore.
- Las inferencias se ejecutan sobre `https://api.openai.com/v1/responses` con `store: false` y `stream: true`, redactando PII (`PayloadRedactor`) y soportando cancelación inmediata mediante el botón **Detener / Stop** (§7).

### Regla P0: la IA no inventa (1.8.0)
- Todas las tareas que escriben sobre una noticia llevan `AiPromptBuilder.GROUNDING_GUARD` (solo lo que está en el texto, sin cifras, nombres ni hechos nuevos, sin etiquetar política o ideológicamente a medios ni personas). La traducción lleva «no añadas, quites ni cambies cifras, fechas ni nombres».
- La app lo comprueba sin IA con `GroundingChecker`: resumen, resumen combinado, contraste, contexto y adaptación de Aprender pierden las líneas o puntos con datos que no están en su texto de origen (se avisa al usuario); la traducción con DeepL no pasa por esta comprobación (1.13.1).
- Ningún prompt pide la orientación de un medio (lo vigila `P0PromptsTest`). Casos trampa: `app/src/test/resources/casos-trampa/casos.json`.
- 1.8.1 (prueba de plantillas): cifras con escala («2,4 Milliarden» = «2.400 millones»); entre idiomas se comprueban siglas y nombres de dos o más palabras (`strongNamesIn`); las etiquetas van por grupos en es/en/de e incluyen valoraciones de medios y veredictos; las citas entre comillas del resumen tienen que ser literales; `InjectionFilter` quita las frases que dan órdenes a una IA antes del prompt y del comprobador; `ArticleMeta` manda medio, fecha, opinión/sátira (`PieceKindDetector`) y si el texto está cortado; el contraste comprueba cada coincidencia medio a medio, el contexto contra el párrafo de su cita y `atribuido_a` en el párrafo de la frase; las preguntas de Aprender necesitan prueba para la respuesta correcta. Casos: `PlantillasTrampaTest`.

### Catálogo de Plantillas de Prompts (Issue #1)
- Plantillas vacías con placeholders: `app/src/main/assets/ai-templates/templates_empty.json`
- Plantillas rellenas de ejemplo para benchmark de tokens en AiHub: `app/src/main/assets/ai-templates/templates_examples.json`
- El campo `system` de cada plantilla es el prompt exacto que envía la app (`AiPromptBuilder` y `LinguisticService`), en inglés como en el código, con sus límites de entrada y salida. `descripcion` y `formato_salida` lo explican en español. El tier sale del `AiOption` declarado: `LOCAL` → `task-simple` y `COMPLEX` → `task-complex`.
- Cada ejemplo trae un `output_example`: una respuesta válida que los tests pasan por el mismo parser que usa la app (`SourceContrastBuilder`, `VariantChunker.parseChunk`, `ArticleTranslationBlocks.clean`).
- `AiTemplatesCatalogTest` falla si una tarea no tiene plantilla y ejemplo o si el tier no cuadra. `AiTemplatesPromptsTest` falla si una plantilla deja de coincidir con el prompt del código, si una acción rápida no tiene botón o si un ejemplo de respuesta no pasa su parser.
- Idioma de salida: todos los prompts del lector piden el idioma del móvil (`Locale`), no español fijo. Traducir no llama a la IA si el artículo ya está en ese idioma.
- **Traducir el artículo va por DeepL (1.13.0, propietario 2026-12-09)**, no por la IA elegida: es la única excepción a «una sola fuente». La clave de DeepL API Free la pega el usuario en Ajustes › Traducción (cifrada con AndroidKeyStore, nunca en el repo) y se pide un aviso de una sola vez porque el texto sale a DeepL. Sin respaldo a la IA: sin clave o si DeepL falla, error que nombra DeepL. `accion_rapida_traducir` queda declarada pero el lector ya no la usa. Se avisa al pasar el 80 % del cupo mensual (`/v2/usage`). La salida de DeepL se enseña entera, sin `GroundingChecker` (1.13.1): esa comprobación es para la IA generativa y tomaba exónimos como «Mecklemburgo-Pomerania Occidental» por nombres inventados, dejando párrafos en alemán.
- Contraste de fuentes: el prompt pide exactamente `{"coincidencias": [{"hecho", "fuentes"}], "medios": [{"fuente", "enfoque", "cita"}], "falta"}` (`AiPromptBuilder.CONTRAST_JSON_SHAPE`), que es lo que lee `SourceContrastBuilder.parse`.


### Eficiencia (1.25.0, revisión del 2026-12-19)
- **DeepL en una sola petición**: titular y cuerpo van juntos (`DeepLMarkdown.translateBlocks` + `DeepLClient.translateAll`, hasta 50 textos y ~60.000 caracteres por petición, `DeepLBatch`). Cada bloque sigue en caché por separado. El uso del mes (`/v2/usage`) se pide como mucho una vez al día; entre medias se suma lo enviado para el aviso del 80 %.
- **Aprender, versión en el idioma de explicación**: ya no se pide a la IA al generar la versión adaptada o traducida. Solo la usa el audio bilingüe, que la pide al empezar a sonar: con clave de DeepL traduce las frases que suenan (mismos ids); sin clave, la IA como antes.
- **ChatGPT**: «Sign in with ChatGPT» no admite `max_output_tokens`. Las tareas con salida corta (≤ 700 tokens: resumen, puntos discutibles, contexto, preguntar, palabra, frase, gramática, escritura, preguntas) mandan `reasoning.effort: low`. Si un modelo lo rechaza, se repite sin él y ese modelo no lo vuelve a recibir en la sesión.
