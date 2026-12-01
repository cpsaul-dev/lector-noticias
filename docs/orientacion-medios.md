# Orientación editorial de medios: método y licencias

Este documento acompaña a [`orientacion-medios.csv`](orientacion-medios.csv) y describe el criterio estricto de recopilación utilizado para evitar valores inventados o etiquetas subjetivas.

> **Cumplimiento de `AGENTS.md`:** Pulso prohíbe los «semáforos de sesgo invasivos» en la interfaz (`5.B`). Este catálogo es únicamente un conjunto de datos de referencia documentado y citable.

## 1. Fuentes citables admitidas
1. **Wikidata — propiedad `P1387` (*political alignment*):**
   - Consultada mediante SPARQL sobre `query.wikidata.org`.
   - **Licencia:** **CC0 1.0 Universal (Dominio Público)**.
2. **Pew Research Center (encuesta otoño de 2017, publicada en mayo de 2018):**
   - Estudio *"Ideological placement of news outlets in Western Europe"* / *"In Western Europe, Public Attitudes Toward News Media More Divided by Populist Views Than Left-Right Ideology"* (escala `0` a `6`, donde `0` = extrema izquierda, `3` = centro, `6` = extrema derecha).
   - **Licencia / uso:** datos de investigación de Pew Research Center con atribución académica; solo se han incluido las puntuaciones numéricas publicadas explícitamente en el texto de los informes (p. ej., audiencia de TVE `3.2/6`, The Times `3.2/6`, TF1 `3.3/6`, Aftonbladet `3.3/6`).

## 2. Regla de mapeo a la escala `-2` a `+2`
- **Desde Wikidata `P1387`:**
  - `-2`: `izquierda` / `extrema izquierda`
  - `-1`: `centroizquierda`
  - `0`: `centrismo`
  - `+1`: `centroderecha`
  - `+2`: `derecha` / `extrema derecha`
  - **Vacío:** si Wikidata solo indica una corriente o partido sin eje izquierda-derecha explícito (p. ej., `conservadurismo` en *El Mundo* o `Partido Laborista` en *Daily Mirror*) o no tiene propiedad `P1387`.
- **Desde Pew Research Center 2017 (escala `0–6` de audiencia autodeclarada):**
  - `0.0 – 1.2` → `-2`
  - `1.3 – 2.4` → `-1`
  - `2.5 – 3.5` → `0`
  - `3.6 – 4.7` → `+1`
  - `4.8 – 6.0` → `+2`
  - Nota: Pew destaca que en la mayoría de medios europeos la audiencia real se sitúa cerca del centro (`~3`), mientras que la percepción pública de quienes conocen el medio suele ser más polarizada (p. ej., en RTVE/TVE la audiencia está en `3.2/6`, pero la percepción general se sitúa en `4.4/6`).

## 3. Criterio ante ausencia de datos
- **Cero extrapolación:** si un medio de `docs/fuentes.md` o de la prensa española/europea no dispone de valor en Wikidata `P1387` ni de puntuación numérica publicada en el texto de Pew 2017, la columna `nivel` se deja **vacía**.
- No se han utilizado clasificaciones comerciales de pago (como Ad Fontes o NewsGuard) ni estimaciones propias.
