# Verificación de noticias y análisis editorial en Pulso

Pulso separa estrictamente las **verificaciones periodísticas reales** (`Schema.org ClaimReview`, trazables a un verificador independiente) de los **análisis generativos de IA** (que no contrastan hechos con bases de datos externas).

---

## 1. Catálogo local y feeds abiertos IFCN (`ClaimReview`)

- **Qué hace:** Sincroniza verificaciones recientes desde feeds RSS públicos de verificadores independientes (**Maldita.es**, **Newtral**, **Chequeado** y **Full Fact**), extrae metadatos `ClaimReview` (JSON-LD o etiquetas HTML de veredicto) y los guarda en Room (`claim_reviews`) para cruzar artículos **100 % offline** mediante `ClaimReviewMatcher`.
- **Qué necesita para funcionar:**
  - Funciona **sin claves de API** y sin configuración adicional.
  - Solo requiere conexión puntual al sincronizar los feeds RSS/HTML; una vez guardados en Room, el cruce es completamente offline.
- **Límites:**
  - Solo puede detectar afirmaciones que ya hayan sido verificadas y publicadas por esos medios en el historial sincronizado.
  - Si una página no publica `ClaimReview` en JSON-LD ni un veredicto reconocible en sus metadatos/DOM, se indexa con la etiqueta genérica *«Verificación publicada»*.
  - El historial guardado está acotado para proteger la memoria del dispositivo.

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

## 4. Funciones de análisis con IA (no verificadas con datos)

Incluye **«Auditar fuentes»** (`SOURCE_AUDIT`), **«Titular sin clickbait»** (`REWRITE_HEADLINE`) y la **Matriz de cobertura** (`matriz_cobertura`).

- **Qué hacen:** Generan un análisis lingüístico o estructural del texto del artículo (o de los titulares agrupados en un clúster) mediante `AIHubConnector` (`dev.cpsaul.conectoria:client:1.9.0`).
- **Qué necesitan para funcionar:**
  - Tener instalado **Núcleo IA** con un modelo local activo (o proveedor configurado en Núcleo / sesión explícita de ChatGPT OAuth).
- **Límites:**
  - **Son análisis de IA, no verificados con datos:** no consultan bases de hechos ni comprueban la veracidad factual de las afirmaciones.
  - Si Núcleo IA no está disponible o no tiene un modelo cargado, la función no bloquea la lectura y muestra un aviso informativo.
  - Conforme a `AGENTS.md`, Pulso no muestra semáforos de sesgo invasivos ni etiquetas partidistas automáticas.
