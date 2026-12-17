# Catálogo de fuentes RSS por defecto

Fuente en código: [`FeedCatalog.kt`](../app/src/main/java/dev/cpsaul/noticias/data/remote/FeedCatalog.kt).
- **`defaultInitialSources`** (3 fuentes activadas en el primer arranque): **BBC News Mundo**, **El País** y **Xataka**.
- **`curatedSources`** (16 fuentes disponibles en el directorio curado de 1 toque).

> Verificación en vivo realizada el `2026-12-01` mediante petición HTTP `GET` (`User-Agent: PulsoNewsReader/0.5.4`).

| Nombre | País | Idioma | Categoría | URL del feed | ¿Funciona hoy? | Contenido en el feed |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **BBC News Mundo** ★ | Reino Unido (Latinoamérica / Global) | `es` | Actualidad | `https://feeds.bbci.co.uk/mundo/rss.xml` | ✅ Sí (HTTP 200, 34 entradas) | **Solo resumen** (`description` ~158 car.) |
| **El País** ★ | España | `es` | Actualidad | `https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada` | ✅ Sí (HTTP 200, 160 entradas) | **Resumen / extracto** (`content:encoded` ~785 car., `description` ~167 car.) |
| **elDiario.es** | España | `es` | Actualidad | `https://www.eldiario.es/rss/` | ✅ Sí (HTTP 200, 113 entradas) | **Texto completo** (`description` ~6331 car.) |
| **RTVE Noticias** | España | `es` | Actualidad | `https://api2.rtve.es/rss/temas_noticias.xml` | ✅ Sí (HTTP 200, 40 entradas) | **Solo resumen** (`description` ~243 car.) |
| **Xataka** ★ | España | `es` | Tecnología | `https://www.xataka.com/feedburner.xml` | ✅ Sí (HTTP 200, 30 entradas) | **Texto completo** (`description` ~4948 car.) |
| **Genbeta** | España | `es` | Tecnología | `https://www.genbeta.com/feedburner.xml` | ✅ Sí (HTTP 200, 16 entradas) | **Texto completo** (`description` ~3332 car.) |
| **Agencia SINC** | España | `es` | Ciencia | `https://www.agenciasinc.es/feed/Noticias` | ✅ OK (150 entradas, CI 2026-12-17) | La dirección vieja `/rss/noticias` da 404; la app la cambia sola (1.21.1) |
| **Maldita.es** | España | `es` | Verificación | `https://maldita.es/feed/` | ✅ Sí (HTTP 200, 50 entradas) | **Texto completo** (`description` ~10268 car.) |
| **Full Fact** | Reino Unido | `en` | Verificación | `https://fullfact.org/feed/all/` | ✅ Sí (HTTP 200, 10 entradas) | **Solo resumen** (`description` ~156 car.) |
| **Ars Technica** | Estados Unidos | `en` | Tecnología | `https://feeds.arstechnica.com/arstechnica/index` | ✅ Sí (HTTP 200, 20 entradas) | **Resumen / extracto** (`content:encoded` ~1013 car., `description` ~75 car.) |
| **The Verge** | Estados Unidos | `en` | Tecnología | `https://www.theverge.com/rss/index.xml` | ✅ Sí (HTTP 200, 10 entradas, Atom) | **Resumen / extracto** (`content` ~982 car., `summary` ~336 car.) |
| **Hacker News** | Estados Unidos | `en` | Tecnología | `https://hnrss.org/frontpage` | ✅ Sí (HTTP 200, 20 entradas) | **Solo resumen / enlaces** (`description` ~166 car.) |
| **ORF.at News** | Austria | `de` | Austria | `https://rss.orf.at/news.xml` | ✅ Sí (HTTP 200, 27 entradas, RSS 1.0 / RDF) | **Solo resumen** (`description` ~355 car.) |
| **Der Standard · Inland** | Austria | `de` | Austria | `https://www.derstandard.at/rss/inland` | ✅ Sí (2026-12-05) | **Solo resumen**. Sustituye al general `/rss`, que mezclaba deporte |
| **Die Presse · Innenpolitik** | Austria | `de` | Austria | `https://www.diepresse.com/rss/innenpolitik` | ✅ Sí (2026-12-05) | **Solo resumen**, muchos con muro de pago. Sustituye al general `/rss/` |
| **Kurier · Politik** | Austria | `de` | Austria | `https://kurier.at/politik/xml/rss` | ✅ Sí (2026-12-05, Inland y Ausland) | **Solo resumen**. Sustituye al general `/xml/rss` |
| **Bon Viveur** ★R | España | `es` | Recetas | `https://bonviveur.com/es/rss` | ✅ Sí (2026-12-06) | **Texto completo** (`content:encoded`), casi todo recetas |
| **Directo al Paladar** ★R | España | `es` | Recetas | `https://www.directoalpaladar.com/feedburner.xml` | ✅ Sí (2026-12-06) | **Texto completo**. Mezcla viajes, salud y decoración: solo entran artículos con receta (`onlyRecipes`) |
| **Recetas de Rechupete** | España | `es` | Recetas | `https://www.recetasderechupete.com/feed/` | ✅ Sí (2026-12-06; XML con comillas dobles en `media:content`, Jsoup lo tolera) | **Solo resumen**. Solo entran artículos con receta |
| **ichkoche.at** ★R | Austria | `de` | Recetas | `https://www.ichkoche.at/rss/rezepte/1` | ✅ Sí (2026-12-06, «Was koche ich heute?») | Resumen y pasos |
| **Cooking Catrin** | Austria | `de` | Recetas | `https://cookingcatrin.at/feed/` | ✅ Sí (2026-12-06) | **Solo resumen** |

★ = Incluida en `FeedCatalog.defaultInitialSources` (arranque inicial). ★R = se añade una vez, también a quien ya tenía la app (1.3.0, `FeedCatalog.defaultRecipeSources`).

**Recetas** (Saúl, 2026-12-06): categoría propia en Artículos, estanca y editable como las demás, que no entra en la Edición de noticias. Al sincronizar una fuente de recetas (categoría «Recetas» o del catálogo) se baja la página de cada artículo y, si trae datos schema.org `Recipe` (JSON-LD), arriba del texto va una ficha: raciones y tiempo, ingredientes y pasos numerados (`RecipeExtractor`). Las fuentes `.at` de recetas no pasan por el filtro de deporte de Austria.

**Austria = política y actualidad, sin deportes** (Saúl, 2026-12-05): las fuentes austriacas (categoría Austria o dominio `.at`) descartan las noticias de deporte por la sección del feed (`<category>`, `dc:subject`) o por la URL (`/sport/`, `/c-sport/`, `sport.orf.at`). Las fuentes ya guardadas con la URL general se pasan solas a la sección de política al abrir la app (`AustriaFeedPolicy`).

**Categorías estancas y editables** (Saúl, 2026-12-06): una categoría es el nombre guardado en cada fuente y solo enseña los artículos de sus fuentes. Cada artículo pertenece a una sola fuente: si dos fuentes traen la misma noticia (mismo guid o enlace), la segunda la guarda con el id `<feedId>~<id>` (`ArticleOwnership`) en vez de quitársela a la primera, y la sincronización ya no reescribe nombre ni categoría de la fuente. En Perfil › Fuentes y categorías se edita cada fuente (nombre, dirección, categoría) y cada categoría (nombre, fuentes, orden de la fila de Artículos, borrar). Las fuentes que se quitan de una categoría pasan a «General».

**Medios por país** (Saúl, 2026-12-17, 1.15.0): en Perfil › Fuentes y categorías, «Medios por país» añade de un toque un paquete de medios en su propia categoría (`FeedPacks`). Solo entran los que faltan; los que ya tenías siguen en su categoría. Varias redacciones con líneas editoriales distintas, para que una misma noticia llegue contada por más de un medio.
- **Austria · política y actualidad** (categoría Austria): ORF.at News, Der Standard · Inland, Die Presse · Innenpolitik, Kurier · Politik, Falter. Sigue el filtro de deporte.
- **Alemania · política** (categoría Alemania): tagesschau Inland y Ausland, DER SPIEGEL · Politik, ZEIT · Politik, FAZ · Politik, taz.
- **España · actualidad** (categoría España): El País, El Mundo, ABC, La Vanguardia · Política, El Confidencial · España, elDiario.es, RTVE Noticias.
Las direcciones nuevas salen de los directorios FeedSpot y Feeder (diciembre de 2026); el contenedor de desarrollo no puede abrir esos medios, así que se comprueban en el móvil. Una que falle entra en espera como cualquier fuente.

**Opinión aparte** (1.15.0): las columnas, tribunas, editoriales y comentarios (por la sección de la dirección o el titular, sin IA: `PieceKindDetector`) no salen en la Portada ni entre las noticias de su categoría, sino en la sección «Opinión» al final de la fila de Artículos. Llevan «Opinión» delante del medio, en la lista y en el lector.

## Incidencias detectadas y sustituto propuesto
- **Agencia SINC**: `/rss/noticias` dejó de existir (404). Desde la 1.21.1 se usa `https://www.agenciasinc.es/feed/Noticias`, comprobado con el workflow «Validar feeds».
  - **Sustituto propuesto (verificado hoy HTTP 200):** **The Conversation España** (`https://theconversation.com/es/articles.atom`, Atom, 50 entradas, divulgación científica y académica en español) o, como alternativa en el mismo idioma y categoría Ciencia, **Materia / El País Ciencia** (`https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/ciencia/portada`, HTTP 200, 40 entradas).
- **ORF.at News** (`https://rss.orf.at/news.xml`): responde en formato **RSS 1.0 (`rdf:RDF`)** en lugar de RSS 2.0 o Atom, lo cual conviene tener en cuenta en el parser de feeds.
