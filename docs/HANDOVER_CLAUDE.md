# Documento de Traspaso (Handover): Pulso — Lector de Noticias

**Fecha:** 1 de diciembre de 2026  
**Repositorio:** `cpsaul-dev/lector-noticias` (paquete `dev.cpsaul.noticias`)  
**Versión actual:** `0.5.4` (`versionCode = 17`)  
**Rama base:** `main` (`3080a07`)  
**Estándar IA:** `dev.cpsaul.conectoria:client:1.9.0`  

---

## 1. Arquitectura y Estado Actual (v0.5.4)

**Pulso** es un lector de noticias Android **100 % Local-First** en Kotlin + Jetpack Compose (Material 3 Expressive) con enriquecimiento de IA desacoplado:

1. **Base de datos Room v5 (`NewsDatabase.kt`)**:
   - Migraciones incrementales verificadas (`MIGRATION_1_2` → `MIGRATION_4_5`, `exportSchema = true`).
   - Índice de texto completo `@Fts4(contentEntity = ArticleEntity::class)` (`articles_fts`) con triggers de sincronización.
   - Caché HTTP condicional en `feeds` (`etag`, `last_modified`, `consecutive_failures`, `backoff_until`) y detección de artículos truncados/paywall (`is_truncated`).
   - Purga configurable con vista previa que preserva guardados (`is_bookmarked = 1`) e historial (`is_read = 1`).
2. **Ingesta y Motores Deterministas (`data/remote/`, `domain/engine/`)**:
   - Parser RSS 2.0 / Atom 1.0 / JSON Feed 1.1 + autodetección HTML + OPML 2.0.
   - `FeedNetworkFetcher` con `If-None-Match` / `If-Modified-Since` (`304 Not Modified`), backoff exponencial ante `429`/`5xx` y límite de 2 MB en HTML.
   - `ReadabilityMarkdownExtractor`, `VisualStoryClusterer` (TF-IDF + coseno), `DailyBriefingSelector` (5–7 artículos), `ClaimReviewMatcher`, `MarkdownExporter` (`N8`), `ClusterComparator` (`N3`), `VerifiedCitationMatcher` (`N4`) y `DiagnosticReportBuilder` por *allowlist*.
3. **Capa de IA y Seguridad (`ai/`, `data/security/`)**:
   - **AiHub / Núcleo IA (`conectoria:client:1.9.0`):** Contrato `AIHubConnector` / `DefaultAiHubConnector` con resolución dinámica de `NucleoTarget`, `PromptData.wrapUntrusted` con *nonce* aleatorio, degradación determinista al *lead* en `Summarize` y errores tipados.
   - **Sign in with ChatGPT (OAuth 2.0 + PKCE):** Proveedor opcional que también hace de respaldo de AiHub (y al revés) solo si está activado y con el consentimiento de envío aceptado, con interruptor local, consentimiento explícito, selector de modelo configurable, `PayloadRedactor` y API Responses (`input` como lista JSON).
   - **Botón Detener (`Stop`):** Ya implementado (`NewsViewModel.cancelActiveAiTask` + indicador de carga con botón `Stop` en `FloatingAiActionHub`).
   - **Cero claves de nube en la app (`AGENTS.md`):** No se almacena ni solicita ninguna API key de Gemini ni de otros proveedores comerciales en el código ni en Ajustes; todo almacenamiento cifrado usa `SecretStore` (`AndroidKeyStore` AES-256-GCM).
4. **Modo Aprendizaje de Idiomas (`learning/`)**:
   - Base de datos `LearningDatabase` v1 + planificador **FSRS** offline.
   - Lectura interactiva por palabra/oración (`WordLookupBottomSheet`, `SentenceAnalysisBottomSheet`), adaptación CEFR, audio bimodal TTS (`LearningAudioPlayer`), preguntas de comprensión y cobertura léxica por frecuencias.
5. **Interfaz Material 3 Expressive (`ui/`)**:
   - **Cuadrícula del Hub de IA (`FloatingAiActionHub`):** Botón `✨` fijo fuera del `HorizontalPager` de artículos que despliega hacia arriba una cuadrícula 3×N con icono y texto legible debajo.
   - **Acciones con pulsación larga:** `SwipeableArticleWrapper` (`combinedClickable`) para *Marcar como leído/no leído*, *Eliminar noticia*, *Guardar*, *Compartir* y *Abrir original*.
   - **Paginador de secciones:** `FeedScreen` con títulos editoriales y `HorizontalPager` para cambiar entre secciones (*Todas*, *España*, *Austria*, *Tecnología*, etc.) deslizando izquierda/derecha.
   - **Búsqueda inferior:** Botón redondo de búsqueda junto a `PillNavigationBar` que abre una barra `imePadding()` por encima del teclado respaldada por `FTS4`.

---

## 2. Reglas de Gobierno y Próximos Pasos

- **Regla innegociable (`AGENTS.md`):** Prohibido añadir clientes con API keys de nube (como Gemini API key) en la aplicación; toda inferencia pasa por `AIHubConnector` (`conectoria:client:1.9.0`) o ChatGPT OAuth explícito con `store: false`.
- **Puerta de verificación:** Ejecutar `./scripts/factory-check.sh --compact` (escaneo de secretos, paridad i18n ES/EN, `:app:lintDebug` y `testDebugUnitTest`) antes de cualquier fusión.
- **Pendiente para siguientes iteraciones:**
  - Completar cobertura de `ai/` al ≥ 80 % tras aislar dependencias Android de `ChatGptOAuthManager`.
  - Segundo corte editorial (`N1` asistente conversacional, `N9` puente directo de selección a flashcards FSRS).
  - Refactorización modular de `NewsScreens.kt` cuando el equipo de UI cierre el rediseño actual.

---

## 3. En curso

- **Arreglo de memoria (PR #21):** diagnóstico y reducción de retención de memoria en UI/caché sin romper el flujo de lectura.
- **Rediseño Fiordo (PR #22):** evolución visual de la interfaz (`NewsScreens.kt`, navegación, temas y estilos) en rama paralela; no modificar UI ni estilos hasta su cierre.
- **Agrupación de noticias similares:** evolución de `VisualStoryClusterer` y comparación multi-fuente (resumen combinado y diferencias de enfoque entre medios).
- **Orientación de medios:** recopilación citable y transparente (`docs/orientacion-medios.csv` y `docs/orientacion-medios.md`, basada en Pew Research 2017 y Wikidata `P1387` CC0) respetando `AGENTS.md` (sin semáforos de sesgo invasivos).

---

## 4. Archivos Clave
- `app/src/main/java/dev/cpsaul/noticias/MainActivity.kt`
- `app/src/main/java/dev/cpsaul/noticias/ai/AIHubConnector.kt` · `AiPromptBuilder.kt` · `ChatGptResponsesConnector.kt`
- `app/src/main/java/dev/cpsaul/noticias/data/local/NewsDatabase.kt` · `AppPreferences.kt`
- `app/src/main/java/dev/cpsaul/noticias/data/security/SecretStore.kt`
- `app/src/main/java/dev/cpsaul/noticias/data/remote/FeedNetworkFetcher.kt`
- `app/src/main/java/dev/cpsaul/noticias/domain/engine/NewsEngines.kt` · `EditorialFeatures.kt` · `DiagnosticReportBuilder.kt`
- `app/src/main/java/dev/cpsaul/noticias/learning/` · `ui/screens/LearningScreens.kt`
- `app/src/main/java/dev/cpsaul/noticias/ui/viewmodel/NewsViewModel.kt`
