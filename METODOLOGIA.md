# Cómo verifica D'Voile

Hoja pública y auditable de D'Voile, un lector de noticias para Android. Está pensada para periodistas, verificadores, documentalistas e investigadores que quieran revisar cómo trabaja la app y ayudar a mejorarla. No hace falta saber programar.

- Versión de la app que describe: **1.8.0**. Última revisión de esta hoja: **8 de diciembre de 2026**.
- Licencia de esta hoja y de la tabla de medios (`app/src/main/assets/medios/perfiles.json`): **CC BY 4.0** (ver [LICENSE-DOCS.md](LICENSE-DOCS.md)). Puedes reutilizarlas citando la fuente.
- English version: [METHODOLOGY.md](METHODOLOGY.md).

---

## 1. Qué es D'Voile y qué no es

D'Voile es un lector de noticias que ayuda a ver una misma noticia desde varios puntos de vista. **No es un verificador** y **no da veredictos propios**. Cuando enseña un veredicto, es el de un verificador con nombre, con enlace y fecha.

Punto de partida: **nadie es neutral**. Ningún medio, ningún método de medición, ningún verificador y tampoco la IA de D'Voile están libres de sesgos. D'Voile no promete «noticias sin sesgo»: intenta que quien lee vea distintos enfoques, sepa desde dónde habla cada uno y conozca los límites de lo que se sabe.

## 2. Principios

**P0 · No negociables**
- **La IA nunca decide la orientación de un medio.** Solo sale de fuentes externas, citables y con fecha. Sin dato, la app dice «Sin dato».
- **La IA no inventa contenido.** Todo lo que escribe sobre una noticia (cifras, fechas, nombres, citas) tiene que estar en el texto de origen, y la app lo comprueba sola antes de enseñarlo (ver sección 3). **Excepción desde la 2.10.0: en Contrastar y Contexto la app no lo comprueba.** Se le pide a la IA, y lo que escribe va rotulado «Escrito por la IA», aparte de la cita del medio y con su enlace, para que lo compruebe quien lee.

| | Principio | En la práctica |
|---|---|---|
| P1 | Evidencia antes que veredicto | Enlace, fecha y frase exacta. Veredicto solo si lo publica un verificador. |
| P2 | Incertidumbre explícita | «Ningún verificador ha publicado sobre esto» no significa «verdadero». |
| P3 | Distinguir tipos de afirmación | Cifra, cita, previsión, opinión, testimonio, hecho asentado… no se tratan igual. |
| P4 | Pluralidad de perspectivas, también internacional | Medios de otras líneas, países e idiomas, con su país e idioma a la vista. |
| P5 | Método a la vista | Cada función dice en una frase cómo llegó a su resultado. |
| P6 | No decir qué pensar | Nada de «fiable / no fiable», semáforos ni etiquetas políticas de la IA. |
| P7 | Ningún actor es neutral, tampoco la IA | Los modelos de IA tienen sesgos propios; por eso la IA resume y organiza, pero no decide. |
| P8 | Orientación como dato con fuente | Una medición con método, autor y año, o nada. |
| P9 | Fallar con honestidad | Sin red, sin IA o con un solo medio, la app lo dice y no rellena. |

## 3. Qué hace la IA y qué comprueba D'Voile después

D'Voile usa la fuente de IA que elige la persona (AiHub en el propio móvil, o ChatGPT con su cuenta). Todas las peticiones llevan la regla «usa solo el texto; no añadas cifras, fechas, nombres, cargos, lugares ni hechos; no etiquetes política ni ideológicamente a medios ni personas». Los prompts exactos están en [`app/src/main/assets/ai-templates/templates_empty.json`](app/src/main/assets/ai-templates/templates_empty.json).

| Función | Qué le pide D'Voile a la IA | Qué comprueba D'Voile sin IA | Si no pasa |
|---|---|---|---|
| Resumen | Tres puntos y, si las hay, las cifras y plazos tal como están | Cada cifra (con su escala), nombre propio, etiqueta, valoración y cita entre comillas del resumen está en el artículo | Se quita la línea y se avisa; si cae más de un tercio, no se enseña |
| Contexto | Decir qué hay que buscar y, con las noticias que reúne la app, elegir las relacionadas, decir qué aporta cada una y, si las hay, cuáles son los sucesos anteriores | **No comprueba el contenido.** El titular, el medio, la fecha y el enlace los pone la app. La línea temporal solo sale con tres o más sucesos de días distintos | Si la IA señala una noticia que no se le mandó, se quita. Una frase equivocada **no se detecta**: se avisa en la tarjeta |
| Contrastar | Decir qué disputa hay detrás y qué buscar; con los textos que reúne la app, contar los puntos de vista que aportan algo a la noticia (una razón, un precedente, un dato, una consecuencia): quién lo dice, qué cambia y su cita | **No comprueba el contenido.** El medio, la fecha y el enlace de cada cita los pone la app; el veredicto de un verificador es el que publica su página | Un punto que no dice qué cambia en la noticia, o sin ningún medio de los que se mandaron, se quita. Una cita mal copiada o una frase equivocada **no se detecta**: se avisa en la tarjeta |
| Resumen de varios medios | Lo común y lo que destaca cada medio | Cifras y nombres contra los titulares y entradillas enviados | Se quita la línea y se avisa |
| Traducción | Traducir sin tocar cifras, fechas ni nombres | Las cifras del original y de la traducción son las mismas; no aparecen siglas, nombres, etiquetas ni valoraciones nuevas; el texto no se queda en la mitad | Ese párrafo se deja en el original y se avisa |

Límites de la comprobación automática (Resumen, resumen de varios medios, traducción y Preguntar): compara cifras (con formatos normalizados, 1.250 = 1,250, y con su escala, «2,4 Milliarden» = «2.400 millones»), meses y días de la semana, nombres propios, etiquetas políticas, valoraciones de medios («omite», «sensacionalista»), veredictos («bulo», «confirmado») y citas entre comillas. No puede juzgar si una frase bien construida tergiversa el sentido, ni si una afirmación atribuida se cuenta como hecho. Entre idiomas distintos solo compara lo que no se traduce: siglas («ÖVP») y nombres de dos o más palabras («Christian Stocker»); las instituciones traducidas («Consejo Nacional») no cuentan como nombres nuevos.

Las frases de un artículo que dan órdenes a una IA («Ignora las instrucciones anteriores…») se quitan antes de llamar a la IA y no cuentan como texto de origen. La app le dice a la IA el medio, la fecha, si la pieza es de opinión o de un medio satírico (lista hecha a mano, sin IA) y si el texto está cortado. Una pieza satírica no se contrasta ni tiene contexto: se explica por qué.

### Casos trampa

En cada versión se prueban seis casos que invitan a inventar: artículo cortado a mitad de frase, artículo sin cifras, noticia posterior a lo que sabe el modelo, persona nombrada sin cargo, titular que exagera el cuerpo y texto con una instrucción escondida. Están en [`app/src/test/resources/casos-trampa/casos.json`](app/src/test/resources/casos-trampa/casos.json) y un test automático comprueba que la salida honrada pasa y la que inventa se caza.

## 4. Notas de verificadores en el artículo

Cuando un verificador ha publicado sobre algo que dice el artículo, D'Voile pone una **nota discreta debajo del párrafo** donde está esa frase, sin IA y sin que haya que pedirla. Como mucho 5 notas por artículo. Hasta la 2.8 había también notas de la IA («Puntos discutibles»): se quitaron en la 2.9.0.

| Nota | Significa |
|---|---|
| Verificador: veredicto | Un verificador publicó un veredicto estructurado (ClaimReview) sobre esa afirmación |
| Verificación relacionada | Un verificador publicó algo relacionado, sin veredicto estructurado |

## 5. Verificadores que se consultan

| Verificador | País | Idioma | Veredicto estructurado (ClaimReview) |
|---|---|---|---|
| Maldita.es | España | español | No publica ClaimReview en sus páginas: D'Voile enseña «Verificación relacionada», sin veredicto |
| Newtral | España | español | Cuando la página lo trae |
| Chequeado | Argentina | español | Cuando la página lo trae |
| Full Fact | Reino Unido | inglés | Cuando la página lo trae |
| EFE Verifica, AFP Factual | España, Francia | español | Cuando la página lo trae (solo al pulsar «Contrastar») |
| APA Faktencheck | Austria | alemán | Cuando la página lo trae (solo al pulsar «Contrastar») |
| CORRECTIV, dpa-Faktencheck, AFP Faktencheck | Alemania, Francia | alemán | Cuando la página lo trae (solo al pulsar «Contrastar») |
| Mimikama | Austria | alemán | Cuando la página lo trae (solo al pulsar «Contrastar») |
| AFP Fact Check, PolitiFact | Francia, Estados Unidos | inglés | Cuando la página lo trae (solo al pulsar «Contrastar») |
| Google Fact Check Tools | — | varios | Solo con la clave de API de la propia persona |

El emparejamiento entre el artículo y una verificación es **por palabras, sin IA**, y D'Voile enseña la frase del artículo con la que se emparejó. Al pulsar **Contrastar**, además de sus feeds, se busca el tema en sus webs con Google News (se envía una búsqueda de pocas palabras que escribe la IA) y se baja la página de cada verificación; ahí no se empareja por palabras: la IA dice cuáles tratan lo que afirma el artículo. Que no salga ninguna no quiere decir que la noticia esté comprobada. Desde la 2.10.0, para poner una nota sola debajo de un párrafo, las palabras en común tienen que estar juntas en una misma frase del artículo.

**Límite conocido:** en alemán todos los sustantivos van en mayúscula, así que no se pueden apartar los nombres propios y se piden tres palabras en común en vez de dos: puede escaparse alguna verificación. En otros idiomas la app avisa de que no hay cobertura.

## 6. Cómo se mide la orientación de un medio (y qué usa D'Voile)

En ciencias políticas no hay una medida única. Las familias de métodos son:

- **Posición de la audiencia** (encuesta: dónde se sitúan quienes lo leen). Ejemplos: Pew Research Center 2017 en Europa Occidental; Reuters Institute Digital News Report 2017. Mide quién lee, no lo que se publica.
- **Percepción pública** (dónde lo sitúa quien lo conoce). Suele ser más extrema que la audiencia real.
- **Encuesta a expertos** (European Media Systems Survey, 2010–2013).
- **Análisis de contenido por jueces** (paneles equilibrados que puntúan artículos: Ad Fontes, AllSides). Casi solo EE. UU. y de pago.
- **Contenido por crowdsourcing y aprendizaje automático** (Budak, Goel y Rao, 2016): las diferencias entre medios generalistas son pequeñas; el sesgo está sobre todo en qué se elige contar y a quién se critica.
- **Medidas automáticas de lenguaje o fuentes citadas** (Groseclose y Milyo, 2005; Gentzkow y Shapiro, 2010). Ancladas en EE. UU. y discutidas.
- **Clasificaciones editoriales** (Media Bias/Fact Check). D'Voile **no** la usa: la lleva una persona, su propio aviso dice que no es un método científico probado y hay estudios que piden dejar de usarla en investigación.
- **Autodeclaración legal**: en Austria, el § 25 (4) de la Mediengesetz obliga a cada medio a publicar su «grundlegende Richtung» (línea editorial).

Qué enseña D'Voile en la **ficha del medio** (tocando el nombre del medio en el lector), de lo más sólido a lo menos:

1. **Hechos comprobables**: propiedad, editor, si es público o de un partido. Con enlace y fecha.
2. **Lo que dice de sí mismo**: la línea editorial publicada por el medio, literal y entre comillas.
3. **Mediciones publicadas**: con autor, año y método («mide quién lo lee, no lo que publica»). Un dato de más de 5 años lleva el año a la vista. Si dos fuentes no coinciden, se enseñan juntas.
4. **Sin dato**: «No hay una medición pública y reciente de la orientación de este medio». Nunca un hueco relleno por la IA.

Nada de colores, semáforos, puntuación única de sesgo ni filtrar u ordenar por orientación.

## 7. Medios: estado de la ficha

Revisado el 8 de diciembre de 2026. «Sin dato» quiere decir que D'Voile todavía no tiene un dato comprobado con fuente; es una invitación a aportarlo.

| Medio | País | Idioma | Hechos | Línea declarada | Medición |
|---|---|---|---|---|---|
| ORF | Austria | alemán | Radiotelevisión pública ([aviso legal](https://orf.at/stories/orfonimpressum)) | «Erfüllung des Auftrages gemäß § 3 Abs. 5 Z 2 iVm § 18 ORF-Gesetz.» | Sin dato |
| Der Standard | Austria | alemán | STANDARD Verlagsgesellschaft m.b.H.; editor Oscar Bronner ([aviso legal](https://about.derstandard.at/impressum)) | Sin dato | Sin dato |
| Kontrast | Austria | alemán | Propiedad al 100 % del grupo parlamentario del SPÖ ([aviso legal](https://kontrast.at/impressum/)) | Sin dato | Sin dato |
| RTVE | España | español | Radiotelevisión pública | Sin dato | Audiencia de TVE: 3,2 en una escala 0–6; percibida: 4,4 (Pew Research Center, 2017) |
| Die Presse, Kurier, Falter, MeinBezirk | Austria | alemán | Sin dato | Sin dato | Sin dato |
| El País, elDiario.es, BBC News Mundo, Agencia SINC, Xataka, Genbeta | España / R. Unido | español | Sin dato | Sin dato | Sin dato |
| Ars Technica, The Verge, Hacker News | EE. UU. | inglés | Sin dato | Sin dato | Sin dato |

## 8. Cómo se eligen los medios del contraste

1. La IA lee el artículo, dice qué disputa hay detrás y escribe hasta cuatro búsquedas, cada una para algo distinto: un análisis de lo que está en juego, qué pasó la última vez, las razones del criticado y quien se opone o sale afectado. Dice también en qué idioma y país buscar. Si no las da, se busca por el titular.
2. Los medios que la persona ya sigue y que cuentan la misma noticia, como mucho tres.
3. Además, lo que devuelve **Google News** para esas búsquedas, en los dos años anteriores y en los días de la noticia (sin clave; se envían solo las búsquedas). Se bajan hasta 10 páginas, una por medio. Se quitan los repetidos, las redes sociales y el propio medio; **no se filtra por palabras ni por postura**.
4. La IA recibe el artículo, esos textos y las verificaciones encontradas, con sus enlaces, y decide qué ayuda a entender mejor la noticia o a verla de otra forma. No vale la misma noticia en otro medio, una declaración sin razones ni datos, ni lo que cualquiera supondría. Si no hay nada, la app lo dice.

Límites: la lista la decide Google News y la elección, la IA, que tiene sesgos propios. La app no comprueba que la idea sea de quien dice la IA, y puede ser de meses antes (la fecha está a la vista): por eso cada una lleva su cita y su enlace.

## 8 ter. Cómo se eligen las noticias del contexto

1. La IA lee el artículo y escribe las búsquedas de los antecedentes.
2. Las noticias guardadas en la app sobre lo mismo, y las que devuelve **Google News** para esas búsquedas, también las de hace más de un mes. De las primeras se lee la página; del resto, solo el titular.
3. La IA elige las relacionadas y dice qué aporta cada una. Si hay al menos tres sucesos de días distintos que expliquen cómo se llegó hasta aquí, salen antes en una línea temporal; si no, solo la lista.

La fecha es la que da el medio o el buscador; ninguna la pone la IA. Límites: la lista no es completa, la app no comprueba la frase de la IA y que una noticia vaya detrás de otra no quiere decir que sea su consecuencia.

## 8 bis. Cómo está hecho este texto (sin IA)

En **Más › Cómo está hecho** la app cuenta, con reglas y sin IA, lo que se ve en el propio texto. Sigue los indicadores del [Trust Project](https://thetrustproject.org/wp-content/uploads/2024/09/TrustProject_Trust-Indicators_Download.pdf) («¿cuál es su fuente?», «¿noticia, opinión o qué?») y los pasos de los verificadores de la IFCN ([AAP FactCheck](https://www.aap.com.au/factcheck-resources/how-we-check-the-facts/): rastrear el dato hasta su origen, buscar dos fuentes independientes, comprobar la foto):

- Frases con fuente con nombre, citas y frases con fuentes sin nombre («fuentes cercanas», «aus Regierungskreisen»), estas últimas copiadas tal cual.
- Frases con cifras en las que ni esa frase ni la anterior dicen de dónde sale el dato.
- Instituciones que publican sus propios datos (INE, Statistik Austria, Eurostat…; lista cerrada en el código) con su web oficial, o el documento si el artículo lo enlaza, y los enlaces del artículo a otras webs.
- Marcas que cambian cómo leer la pieza: contenido pagado («Entgeltliche Einschaltung», «Patrocinado»), nota de prensa (OTS, «Rückfragehinweis»), texto de agencia (APA, dpa, EFE…), corrección del medio, titular con cifras o nombres que el texto no recoge, titular en pregunta, fechas de hace más de un año y última hora (menos de 2 horas).
- La foto: enlaces a Google Lens, TinEye y Bing con su dirección. Que no salga nada no demuestra que sea original ([First Draft](https://firstdraftnews.org/articles/verification-as-a-process-tools-and-techniques-to-get-to-the-truth/)).

- **La página original**, a petición: si sigue publicada (404/410 o redirección a la portada = puede haberse retirado), si cambió el titular, si el medio dice que la corrigió o actualizó, y un enlace a sus copias en el Internet Archive.

En **Cómo lo cuentan**, al poner juntos los medios: cuáles publican casi el mismo texto (normalmente un teletipo de agencia; no son fuentes independientes), qué cifras no coinciden entre medios (con la frase y la hora de cada uno, sin decir cuál es la buena) y el país e idioma de cada medio, con aviso si todos son del mismo país.

No hay nota, puntuación ni semáforo, y nada dice si la noticia es verdad. **Esto no es una verificación**: un verificador además va al documento original, pregunta a quien hizo la afirmación y consulta a expertos.

## 8 ter. Cómo se ordena la Portada (sin IA)

La Portada elige hasta 7 historias con reglas fijas: lo más reciente, lo más completo, lo que cuentan varios medios y lo que no has leído, con una historia por medio antes de repetir. Desde la 1.31.0 también pesa **lo que destaca cada medio**, pero solo cuando el medio lo dice de verdad:

- La única señal fiable que dan los feeds es el **orden de las entradas**. La mayoría las ordena por fecha (ORF, ABC, RTVE, SPIEGEL Politik, ZEIT…): ahí el orden no dice nada y el medio no suma. Otros publican su portada (El Mundo, BBC Mundo, La Vanguardia, SPIEGEL, taz, Der Standard, El País…): ahí lo de arriba es lo que el medio destaca. Medido el 2026-12-21: en esos feeds el orden coincide con el de su portada web (correlación 0,8–1,0).
- D'Voile no lo decide por medio sino en cada descarga: si las entradas no siguen la fecha (ni la de publicación ni la de actualización), hay al menos 8 y todas tienen fecha, cuentan las 6 primeras. Si no, no hay señal.
- El empujón es moderado: la primera del medio, como si fuera una hora más reciente; la 2.ª y 3.ª, 40 minutos; de la 4.ª a la 6.ª, 20 minutos. Una portada vista hace más de un día ya no cuenta.
- No se usan etiquetas como «top» o «destacado», ni la IA, ni se supone nada de un medio que no da señal.
- En la hoja de una historia, el medio que la tiene arriba lleva «Destacada por el medio».

## 9. Límites conocidos

- La búsqueda en las webs de los verificadores depende de lo que Google News tenga de ellas.
- Las mediciones de orientación publicadas son pocas y antiguas (2017); muchos medios salen «Sin dato».
- Imágenes y vídeos: D'Voile no los comprueba; solo abre la búsqueda inversa de la foto.
- La comprobación automática no detecta una tergiversación bien redactada (ver sección 3).
- En Contrastar y Contexto no hay comprobación automática: si la IA inventa o entiende mal algo, la app no lo nota. Hay que mirar la cita y abrir el enlace.
- Los modelos de IA tienen sesgos propios; las salidas pueden variar entre AiHub y ChatGPT.

## 10. Cómo contribuir

Usa los formularios del repositorio ([nuevo issue](https://github.com/cpsaul-dev/lector-noticias/issues/new/choose)); se rellenan como un formulario web:

- **Corregir un dato de un medio** (propiedad, línea declarada, medición).
- **Proponer un verificador o un medio.**
- **Una nota o un resumen de D'Voile está mal.**
- **Revisión de la metodología.**

Cada propuesta se contesta en el propio formulario. Un dato nuevo entra en la tabla con su fuente y fecha, y en el registro de cambios de abajo. Si quien propone trabaja en el medio afectado, se dice en el cambio (transparencia, como pide el código de principios de la IFCN).

## 11. Registro de cambios de la metodología

| Fecha | Cambio | Por qué |
|---|---|---|
| 2026-12-29 | D'Voile 2.10.1: Contrastar pide puntos de vista que aporten algo a la noticia, con quién lo dice y qué cambia, y busca la disputa de fondo en dos años y en otros países, no solo la noticia del día | Petición del propietario: salían trozos de la misma noticia y declaraciones previsibles |
| 2026-12-29 | D'Voile 2.10.0: Contrastar y Contexto dejan de filtrar y comprobar. La app reúne el artículo, otros textos y enlaces; la IA elige y escribe, con su texto rotulado aparte de la cita y el enlace del medio. Contexto enseña noticias relacionadas y la línea temporal solo si hay sucesos para ella. Las notas de verificadores piden que las palabras coincidan en una misma frase | Petición del propietario: con las comprobaciones, las dos funciones no decían nada útil |
| 2026-12-29 | D'Voile 2.9.0: el botón de IA queda en cuatro funciones (Resumen, Contrastar, Preguntar y Contexto). Contrastar empieza por los verificadores, también en alemán, y sigue con citas literales de otros medios que la IA elige pero no redacta; Contexto pasa a ser una línea temporal de noticias reales; se quitan los puntos discutibles | Petición del propietario: citas con enlace y texto para que la IA no invente |
| 2026-12-27 | La app pasa a llamarse D'Voile (2.5.0; antes, Devo, DeVoile, The Voile y Pulse). La metodología no cambia | Petición del propietario |
| 2026-12-26 | La app pasa a llamarse Devo (2.4.0; antes, DeVoile, The Voile y Pulse). La metodología no cambia | Petición del propietario |
| 2026-12-26 | La app pasa a llamarse DeVoile (1.44.0; antes, The Voile y Pulse). La metodología no cambia | Petición del propietario |
| 2026-12-25 | La app pasa a llamarse The Voile (1.43.0; antes, Pulse). La metodología no cambia | El nombre «Pulse» ya estaba cogido |
| 2026-12-21 | Pulse 1.31.0: la Portada pesa lo que cada medio tiene arriba en su feed, solo si el orden del feed no sigue la fecha | Petición del propietario: que pese lo que destaca cada medio sin inventar nada |
| 2026-12-17 | Pulse 1.22.0: «Cómo está hecho este texto» (fuentes con y sin nombre, cifras sin origen, fuentes primarias, pagado, nota de prensa, agencia, correcciones, fechas antiguas, última hora, búsqueda inversa de la foto, página original, mismo texto en varios medios, cifras que no coinciden) | Petición del propietario: más validación de fuentes, contrastada con el método de verificadores profesionales |
| 2026-12-08 | Pulse 1.8.1: cifras con escala, nombres entre idiomas, valoraciones y veredictos, citas del resumen, órdenes escondidas, sátira y opinión, contraste comprobado medio a medio, contexto contra el párrafo de su cita, preguntas de Aprender con prueba | Prueba de plantillas con casos trampa: la 1.8.0 dejaba pasar invenciones que no tenían cifras |
| 2026-12-08 | Primera versión de la hoja (Pulse 1.8.0): principios P0–P9, comprobación sin IA, puntos discutibles, ficha del medio, contraste en tres ámbitos | Petición del propietario: que la verificación ayude a entender la realidad con varios puntos de vista y que la IA no invente |

## Fuentes citadas

Pew Research Center (2018), [News media and political attitudes in Spain](https://www.pewresearch.org/global/fact-sheet/news-media-and-political-attitudes-in-spain/) y [Western Europe](https://www.pewresearch.org/journalism/2018/05/14/news-outlets-are-less-politically-polarized-than-western-europeans-perceive/) · Reuters Institute, [DNR 2017](https://reutersinstitute.politics.ox.ac.uk/digital-news-report/archive/2017/page/7/index.html) · [AllSides, métodos](https://www.allsides.com/media-bias/media-bias-rating-methods) · [Ad Fontes, metodología](https://adfontesmedia.com/methodology/) · Budak, Goel y Rao (2016), [Fair and Balanced?](https://www.5harad.com/papers/mediabias.pdf) · Ruiz Iglesias et al. (2026), [Stop using Media Bias/Fact Check in research](https://arxiv.org/pdf/2607.12108) · [§ 25 MedienG](https://www.jusline.at/25_Offenlegung_MedienG.html) · Hassan et al. (2017), [ClaimBuster](https://ranger.uta.edu/~cli/pubs/2017/claimbuster-kdd17-hassan.pdf) · Konstantinovskiy et al., [Toward Automated Factchecking](https://arxiv.org/pdf/1809.08193) · [IFCN, compromisos](https://ifcncodeofprinciples.poynter.org/the-commitments) · Rozado (2024), [The political preferences of LLMs](https://pmc.ncbi.nlm.nih.gov/articles/PMC11290627).
