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

- **Dónde:** botón de IA › Contrastar, lo primero de la tarjeta. Solo a demanda y sin IA.
- **Qué hace:** vuelve a leer ahora los feeds de Maldita.es, Newtral, Chequeado y Full Fact (30 piezas y 6 páginas por verificador), busca el tema en las webs de los verificadores del idioma del artículo (`VerifierWebSearch`: Google News con `site:`, hasta 6 páginas; español, inglés y alemán) y, si hay clave, Google Fact Check (la clave va en la cabecera `X-Goog-Api-Key`, no en la URL). Cruza el artículo entero con `ClaimReviewMatcher`.
- **Qué enseña:** por cada coincidencia, el verificador, el veredicto (solo si viene en ClaimReview) o «Verificación relacionada», la afirmación verificada, la fecha, el enlace y la frase del artículo con la que se emparejó (`ClaimReviewMatcher.bestMatchingSentence`). Sin coincidencias: «No encontré ninguna verificación sobre esto» y a quién se consultó. Sin red, lo dice y usa lo ya guardado.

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

La IA nunca decide sola lo que ve el lector: propone y la app comprueba sin IA (regla P0, ver `METODOLOGIA.md` §3). Lo que no pasa se quita y se avisa.

- **Notas de verificadores:** salen solas, sin IA, de las coincidencias de `ClaimReviewMatcher`, ancladas a la frase emparejada (`ArticleNotesBuilder`). «Puntos discutibles» se quitó en la 2.9.0.
- **Contrastar** (`matriz_cobertura`, 2.9.0): verificadores primero; después, artículos reales de otros medios de tres ámbitos. La IA solo elige citas (`contrapone` con la frase del artículo abierto, o `amplia`); no redacta nada. `SourceContrastBuilder.parse` exige que estén literales, enseña la frase entera y deja a los medios sin cita con su titular (`headlines`), que también es lo que queda si la IA falla.
- **Contexto** (`accion_rapida_contexto`, 2.9.0): `WebNewsSearch.findTopicHistory` y la cronología local dan las noticias; `TopicTimelineBuilder` las ordena por fecha y comprueba la frase y la cita de cada una. Si la IA falla, quedan los titulares.
- **Resumen, resumen combinado, traducción y adaptación:** `GroundingChecker` quita las líneas con cifras, nombres o etiquetas que no estén en el original.
- **Ficha del medio:** datos de `assets/medios/perfiles.json`, cada uno con fuente y año, o «Sin dato». La IA no interviene.
- **Idioma:** los verificadores consultados publican en español, inglés y alemán. Con un artículo en otro idioma, la tarjeta lo avisa (`VerifierCoverage`).

Sigue siendo análisis, no verificación: estas funciones no consultan bases de hechos. D'Voile no muestra semáforos de sesgo ni etiquetas partidistas, y la orientación de un medio nunca la pone la IA.

## Pruebas con respuestas simuladas (2.9.0)

`RespuestasSimuladasTest` pasa por las cuatro funciones respuestas de IA fieles y con trampa (citas no literales, medios o páginas inventados, cifras, meses y días cambiados, sentido contrario, citas reales para otra cosa, noticias de otro tema). Salieron de ahí: `CalendarWords` (un mes o un día de la semana que no está en el origen cuenta como fecha inventada, también en Resumen), `EvidenceCheck.answers` (Preguntar) y `sharesSpecificTerm` (Contexto).

Lo que las reglas no atrapan está en `knownGaps`: un dicho atribuido a otra persona del mismo párrafo, lo contrario dicho sin negación («volverán» por «dejarán») y, entre idiomas distintos, una frase sin cifras ni nombres que no tiene que ver con su cita. Afecta a Preguntar y Contexto; en Contrastar la IA no escribe frases. En los tres casos la cita literal queda a la vista.
