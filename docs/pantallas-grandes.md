# Pantallas grandes: tablet, plegable y móvil tumbado (1.41.0)

Diseño «Una sola fila arriba», elegido por Saúl el 24 de diciembre de 2026; sustituye al carril con lista y artículo a la vez de 1.39.0.

El reparto depende del tamaño de la ventana, no del aparato: vale también para pantalla dividida. Lo decide `adaptiveLayoutFor` ([`AdaptiveLayout.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/AdaptiveLayout.kt)) con los cortes de `WindowSizeClass`.

| Ventana | Pestañas | Portada | Todas y categorías | Aprender |
|---|---|---|---|---|
| Menos de 600 dp de ancho (móvil) | Píldora abajo | Una columna | Una columna | Una columna |
| Móvil tumbado (menos de 480 dp de alto) | Carril a la izquierda | Una o dos columnas | Una o dos columnas | Una columna |
| 600–839 dp (tablet en vertical) | Arriba, bajo el logo | Principal a lo ancho y tarjetas a dos columnas | Dos columnas | Dos partes desde 720 dp |
| Desde 840 dp (tablet en horizontal) | Arriba; en la misma fila que el logo desde 1000 dp | Principal en el centro, dos noticias a cada lado y el resto en tres columnas | Tres columnas, cuatro desde 1100 dp | Dos partes |

## Reglas

- **Cada categoría es una pestaña.** En tablet no hay «Artículos»: la fila (`TopTabsBar`) lleva Portada, Todas, las categorías, Opinión si hay y Aprender. Mueve los mismos pagers que en el móvil (`HomeTabScaffold`); no hay otro estado.
- **La fila de arriba no se mueve al cambiar de pestaña (2.5.1).** «Escuchar» solo se ve en Portada, pero guarda su hueco (`PortadaListenSlot`), y cada pestaña reserva el ancho de su negrita.
- **Ninguna pestaña se ve cortada (2.5.3).** Con muchas categorías la fila se desliza; la palabra que no cabe entera se desvanece antes de tocar el borde (`wholeWordAlpha`), también mientras se mueve.
- **Al llegar noticias, cada hueco de la cuadrícula se funde con la nueva (2.5.3).** La clave de la tarjeta lleva su sitio (`GridNews`); si se movieran, se cruzarían unas sobre otras.
- **El lector, siempre a pantalla completa** y sin botones a los lados. Se pasa de artículo deslizando. `ArticleReader` (en `MainActivity.kt`) es uno solo.
- **Un solo sitio para las pestañas.** `HomeTabScaffold` se llama una vez para todos los tamaños. Con una rama por tamaño, Compose no encuentra el estado guardado al girar.
- **Girar no pierde el sitio.** `NewsList` guarda el número del primer elemento, igual en columna y en cuadrícula.
- **Tarjetas.** Los estilos de tablet están en `TabletNews.kt` y pasan por `ArticleListItem`, con el mismo menú que en el móvil. Una noticia sin foto enseña su entradilla.
- **El progreso de Portada** («3 de 12 leídas», solo no leídas y actualizar) va al final en tablet.
- **Anchura de lectura.** El artículo no pasa de 680 dp en vertical ni de 820 dp en horizontal, también en el móvil tumbado (`readerMaxWidth` y `CenteredMargins`; los lados también desplazan). Perfil, Ajustes, listas y prácticas, 720 dp.
- **El móvil no cambia.** Con una columna `NewsList` es el `LazyColumn` de siempre.

## Teclado y ratón

`Ctrl+1/2/3` pestañas, `Ctrl+F` buscar (en el artículo si hay uno abierto), `J`/`K` artículo siguiente y anterior, `Espacio` y `Mayús+Espacio` una pantalla abajo o arriba, `Esc` volver. Salen en la ayuda de teclado del sistema (`Meta+/`). El botón derecho sobre una noticia abre su menú.

## Tests

`AdaptiveLayoutTest` (cortes) y `TabletRobolectricTest` (app entera a 1280×800, 800×1280, 841×673 y 891×411). Las capturas `t1`–`t7` van en el artefacto `capturas-interfaz` de la CI.
