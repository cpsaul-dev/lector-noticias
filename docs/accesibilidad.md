# Auditoría de Accesibilidad (UI)

Revisión estática del código de interfaz en `app/src/main/java/dev/cpsaul/noticias/ui/` sobre `main` (sin modificar código fuente). Los hallazgos están ordenados por gravedad.

---

## Gravedad Crítica (Bloquea uso con TalkBack / lectores de pantalla)

1. **Controles del reproductor de audio sin `contentDescription`**
   - **Archivo:** [`LearningScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/LearningScreens.kt#L585-L622) (líneas `585–587`, `603–614`, `620–622`).
   - **Problema:** Los cinco botones interactivos del reproductor (`IconButton` para cerrar subtítulo, anterior, reproducir/pausar, siguiente y cerrar reproductor) tienen `Icon(..., contentDescription = null)`.
   - **Impacto TalkBack:** El lector de pantalla anuncia únicamente *"Botón"* sin indicar la acción.
   - **Recomendación:** Asignar recursos `stringResource(...)` descriptivos a cada `Icon` (p. ej. *"Anterior"*, *"Reproducir"* / *"Pausar"*, *"Siguiente"*, *"Cerrar reproductor"*).

2. **Acciones de vocabulario (marcar conocida / eliminar) sin `contentDescription`**
   - **Archivo:** [`LearningScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/LearningScreens.kt#L880-L889) (líneas `880–889`).
   - **Problema:** Los `IconButton` de `Icons.Default.Check` (`onToggleKnown`) y `Icons.Default.Delete` (`onDeleteWord`) usan `contentDescription = null`.
   - **Impacto TalkBack:** El usuario no puede distinguir qué botón marca la palabra como conocida y cuál la elimina permanentemente.

---

## Gravedad Alta (Tamaños táctiles < 48 dp y semántica incompleta)

3. **Áreas táctiles por debajo del mínimo recomendado de Material / WCAG (`48.dp`)**
   - **Archivos:**
     - [`LearningScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/LearningScreens.kt#L585) (línea `585`): `IconButton(..., modifier = Modifier.size(28.dp))` para ocultar subtítulo.
     - [`NewsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt#L231-L234) (líneas `231–234`): `IconButton(..., modifier = Modifier.size(32.dp))` para sincronizar ahora.
     - [`ProfileAndSettingsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/ProfileAndSettingsScreens.kt#L160) (línea `160`): elemento de acción reducido a `30.dp`.
   - **Impacto:** Dificulta la pulsación precisa para personas con movilidad reducida o temblor motor.
   - **Recomendación:** Mantener el contenedor interactivo en `48.dp` (`minimumInteractiveComponentSize()`) aunque el icono interno sea de `16.dp`–`20.dp`.

4. **Acciones de pulsación larga sin `onLongClickLabel` para TalkBack**
   - **Archivo:** [`NewsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt#L357-L363) (líneas `357–363`).
   - **Problema:** `SwipeableArticleWrapper` usa `combinedClickable(onClick = onSelect, onLongClick = ...)` sin especificar `onClickLabel` ni `onLongClickLabel`.
   - **Impacto TalkBack:** TalkBack no informa al usuario de que existe un menú contextual (marcar leído, borrar, guardar, compartir) mediante pulsación larga / doble toque sostenido.

5. **Botón de perfil sin etiqueta semántica explícita**
   - **Archivo:** [`ExpressiveNavigation.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/ExpressiveNavigation.kt#L119-L127) (líneas `119–127`).
   - **Problema:** El `Box` de `48.dp` con `.clickable(role = Role.Button, onClick = onProfileClick)` envuelve `Avatar(...)` sin `Modifier.semantics { contentDescription = ... }`. Si el usuario tiene foto o iniciales, TalkBack puede anunciar solo dos letras o nada.

---

## Gravedad Media (Contraste y diferenciación no solo por color)

6. **Contraste potencialmente bajo en resaltado de palabras de aprendizaje**
   - **Archivo:** [`LearningScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/LearningScreens.kt#L140) (línea `140`).
   - **Problema:** Se aplica `MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)` como fondo/resaltado. Con `alpha = 0.35f` sobre temas claros o de alto brillo, la diferencia visual frente a `surface` puede quedar por debajo de `3:1` para componentes gráficos/estados.

7. **Estado "palabra conocida" diferenciado solo por color de tint**
   - **Archivo:** [`LearningScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/LearningScreens.kt#L884) (línea `884`).
   - **Problema:** El icono `Check` cambia únicamente entre `primary` y `onSurfaceVariant` según `item.declaredKnown`, sin cambio de icono ni `stateDescription` semántica.

---

## Gravedad Baja (Anuncios redundantes o mejoras de ergonomía)

8. **Iconos decorativos correctamente marcados pero revisables en `DropdownMenuItem`**
   - **Archivos:** [`NewsScreens.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/screens/NewsScreens.kt#L381-L427) (`381`, `400`, `410`, `418`, `427`), [`SettingsComponents.kt`](../app/src/main/java/dev/cpsaul/noticias/ui/components/SettingsComponents.kt#L185-L263) (`185`, `263`).
   - **Nota:** En estos casos `contentDescription = null` es **correcto** porque van acompañados de un `Text` descriptivo dentro del mismo ítem, evitando doble lectura en TalkBack. Conviene únicamente verificar que el contenedor padre agrupe la semántica (`mergeDescendants` implícito en `DropdownMenuItem`/`ListItem`).
