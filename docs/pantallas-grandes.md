# Pantallas grandes: tablet, plegable y móvil tumbado (1.39.0)

El reparto depende del tamaño de la ventana, no del aparato: vale también para pantalla dividida. Lo decide `adaptiveLayoutFor` ([`AdaptiveLayout.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/AdaptiveLayout.kt)) con los cortes de `WindowSizeClass`.

| Ventana | Pestañas | Portada y Artículos | Lector |
|---|---|---|---|
| Menos de 600 dp de ancho (móvil) | Píldora abajo | Una columna | Pantalla completa |
| Desde 600 dp (tablet en vertical, móvil tumbado) | Carril a la izquierda | Dos columnas si caben (una en un plegable abierto en vertical) | Pantalla completa |
| Desde 840 dp y al menos 480 de alto (tablet en horizontal) | Carril | Lista de 340–420 dp | Al lado de la lista |
| Plegable a medio abrir, pliegue vertical | Carril | Hasta el pliegue | Desde el pliegue |

## Reglas

- **Un solo lector.** `ArticleReader` (en `MainActivity.kt`) es el mismo a pantalla completa y en el panel. Lo nuevo del lector no se copia en dos sitios.
- **Un solo sitio para las pestañas.** `HomeTabScaffold` se llama una vez para todos los tamaños. Con una rama por tamaño, Compose no encuentra el estado guardado al girar.
- **Girar no pierde nada.** Lo que lees pasa del panel a la pantalla completa y al revés. La lista sigue por el mismo elemento: `NewsList` guarda su número, igual en columna y en cuadrícula.
- **La noticia de muestra no cuenta.** Antes de elegir una, el panel enseña la primera de Portada, pero no la marca como leída ni pide nada a la IA o a los verificadores hasta que la tocas.
- **Anchura de lectura.** El artículo no pasa de 680 dp (`CenteredMargins`; los lados también desplazan). Aprender, 600 dp. Perfil, Ajustes, listas y prácticas, 720 dp.
- **El móvil no cambia.** Con una columna `NewsList` es el `LazyColumn` de siempre.

## Teclado y ratón

`Ctrl+1/2/3` pestañas, `Ctrl+F` buscar (en el artículo si hay uno abierto), `J`/`K` artículo siguiente y anterior, `Espacio` y `Mayús+Espacio` una pantalla abajo o arriba, `Esc` volver. Salen en la ayuda de teclado del sistema (`Meta+/`). El botón derecho sobre una noticia abre su menú.

## Tests

`AdaptiveLayoutTest` (cortes) y `TabletRobolectricTest` (app entera a 1280×800, 800×1280, 841×673 y 891×411). Las capturas `t1`–`t6` van en el artefacto `capturas-interfaz` de la CI.
