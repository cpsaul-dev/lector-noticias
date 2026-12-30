# Verificación de noticias y análisis editorial en Pulso

Pulso separa estrictamente las **verificaciones periodísticas reales** (`Schema.org ClaimReview`, trazables a un verificador independiente) de los **análisis generativos de IA** (que no contrastan hechos con bases de datos externas).

---

## 1. Catálogo local y feeds abiertos IFCN (`ClaimReview`)

- **Qué hace:** Sincroniza verificaciones recientes desde feeds RSS públicos de verificadores independientes (**Maldita.es**, **Newtral**, **Chequeado** y **Full Fact**), extrae metadatos `ClaimReview` (JSON-LD) y los guarda en Room (`claim_reviews`) para cruzar artículos **100 % offline** mediante `ClaimReviewMatcher`.
- **Qué necesita para funcionar:**
  - Funciona **sin claves de API** y sin configuración adicional.
  - Solo requiere conexión puntual al sincronizar los feeds RSS/HTML; una vez guardados en Room, el cruce es completamente offline.
- **Límites:**
  - Solo puede detectar afirmaciones que ya hayan sido verificadas y publicadas por esos medios en el historial sincronizado.
  - Si una página no publica `ClaimReview` en JSON-LD, se indexa como *«Verificación publicada»* y la app la enseña como «Verificación relacionada», sin veredicto. Desde la 1.6.0 el veredicto nunca se deduce de etiquetas, palabras clave ni clases CSS, y un `ratingValue` numérico no cuenta como veredicto.
  - El historial guardado está acotado para proteger la memoria del dispositivo.

---

## 1b. Verificadores en «Contrastar» (1.6.0; en su sitio actual desde la 2.9.0)

- **Dónde:** botón de IA › Contrastar, al final de la tarjeta. Solo a demanda.
- **Qué hace:** junta lo ya guardado y lo publicado ahora por los verificadores, busca el tema en sus webs (`VerifierWebSearch`: Google News con `site:`; español, inglés y alemán) y, si hay clave, en Google Fact Check (la clave va en la cabecera `X-Goog-Api-Key`, no en la URL). `FactCheckRepository.candidatesFor` ordena por cercanía y manda hasta 12 a la IA, sin exigir palabras en común (2.10.0).
- **Qué enseña:** las que la IA dice que tratan algo del artículo, con su frase rotulada, la cita o el titular del verificador, el veredicto (solo si viene en ClaimReview), la fecha y el enlace. Si ninguna lo trata, si no se pudo preguntar o si no hay verificadores en ese idioma (`VerifierCoverage`), lo dice.

---

## 2. Dumps de Data Commons / ClaimReview (`ClaimReviewDumpClient`)

- **Qué hace:** Descarga un lote externo en formato JSON-LD `Schema.org ClaimReview` e incorpora sus entradas al catálogo local en Room para ampliar la cobertura offline.
- **Qué necesita para funcionar:**
  - Una **URL de Data Commons / dump JSON-LD** válida introducida por el usuario en *Ajustes → Verificación → Configurar fuentes*.
- **Límites:**
  - No incluye ningún dump preconfigurado por defecto ni inventado.
  - El archivo remoto debe respetar la estructura JSON-LD de `ClaimReview` (`@graph`, `dataFeedElement`, `items` o lista de objetos).

---

## 3. Google Fact Check Tools API (`GoogleFactCheckApiClient`)

- **Qué hace:** Cuando está activada, consulta en tiempo real la API pública de Google Fact Check (`claims:search`) usando el titular del artículo y guarda en Room las verificaciones devueltas.
- **Qué necesita para funcionar:**
  - Activar el interruptor **Google Fact Check API** en Ajustes.
  - Introducir una **clave personal de Google Fact Check Tools API** (se guarda cifrada en el dispositivo mediante `SecretStore` / Android KeyStore; la app no incluye claves de nube embebidas, conforme a `AGENTS.md`).
- **Límites:**
  - Requiere conexión a internet y está sujeta a los límites de cuota de la clave del usuario.
  - Envía el titular del artículo consultado a Google al ejecutar una verificación manual.

---

## 4. Funciones con IA, comprobadas por la app (1.8.0)

La IA propone y la app comprueba sin IA (regla P0, ver `METODOLOGIA.md` §3); lo que no pasa se quita y se avisa. **Contrastar y Contexto son la excepción desde la 2.10.0 (propietario): la app no filtra ni comprueba lo que dicen.**

- **Notas de verificadores:** salen solas, sin IA, de las coincidencias de `ClaimReviewMatcher`, ancladas a la frase emparejada (`ArticleNotesBuilder`). «Puntos discutibles» se quitó en la 2.9.0.
- **Contrastar** (`matriz_cobertura`, 2.10.1): `PlanSearch` da las búsquedas; la app baja los textos y los manda numerados, con enlace. La IA plantea una pregunta de sí o no y pone quién contesta cada cosa, con su argumento y la cita; `WebNewsSearch.findViews` busca en dos años y no solo en los días de la noticia. `SourceContrastBuilder.parse` solo pone a cada número su medio y su enlace: una cita inventada no se detecta. En pantalla lo de la IA va rotulado y la cita, aparte.
- **Contexto** (`accion_rapida_contexto`, 2.10.0): igual, con noticias relacionadas y antecedentes. `RelatedNewsBuilder` enseña la línea temporal solo con tres sucesos de días distintos.
- **Resumen, resumen combinado, traducción y adaptación:** `GroundingChecker` quita las líneas con cifras, nombres o etiquetas que no estén en el original.
- **Ficha del medio:** datos de `assets/medios/perfiles.json`, cada uno con fuente y año, o «Sin dato». La IA no interviene.
- **Idioma:** los verificadores consultados publican en español, inglés y alemán. Con un artículo en otro idioma, la tarjeta lo avisa (`VerifierCoverage`).

Sigue siendo análisis, no verificación: estas funciones no consultan bases de hechos. D'Voile no muestra semáforos de sesgo ni etiquetas partidistas, y la orientación de un medio nunca la pone la IA.

## Pruebas con respuestas simuladas (2.9.0)

`RespuestasSimuladasTest` pasa por Resumen y Preguntar (hasta la 2.9.0, también por Contrastar y Contexto) respuestas de IA fieles y con trampa (citas no literales, medios o páginas inventados, cifras, meses y días cambiados, sentido contrario, citas reales para otra cosa, noticias de otro tema). Salieron de ahí: `CalendarWords` (un mes o un día de la semana que no está en el origen cuenta como fecha inventada, también en Resumen) y `EvidenceCheck.answers` (Preguntar).

Lo que las reglas no atrapan está en `knownGaps`: un dicho atribuido a otra persona del mismo párrafo, lo contrario dicho sin negación («volverán» por «dejarán») y, entre idiomas distintos, una frase sin cifras ni nombres que no tiene que ver con su cita. Afecta a Preguntar. En los tres casos la cita literal queda a la vista.
