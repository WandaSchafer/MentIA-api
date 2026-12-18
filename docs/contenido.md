# Gestión de contenido: categorías, ejercicios, niveles y variantes

En el MVP no hay panel de administración. El contenido se gestiona con **migraciones Flyway** en `src/main/resources/db/migration`. Sumar contenido es agregar filas, sin tocar código Java, salvo que se trate de una **mecánica nueva** (ver al final).

Reglas que valen para todo:

- **Una migración aplicada no se edita.** Cada cambio (alta, corrección, activación) es una migración nueva `V{n}__descripcion.sql`, con `n` mayor que la última.
- **Todo entra inactivo** (`active = false`) y se activa en una migración aparte, después de revisarlo (ver "Revisión antes de activar").
- **Nada de lenguaje clínico** en nombres, descripciones, instrucciones ni contenido: nada de "diagnóstico", "capacidad de memoria", "mejora cognitiva" ni "déficit". `ForbiddenTermsTest` lo controla en cada build.
- Los textos para el usuario van en español rioplatense: "Mirá", "tocá", "elegí".

## Modelo

| Tabla | Qué es | Clave para referenciarla en SQL |
|---|---|---|
| `categories` | Lo que se entrena (atención, memoria visual…). `mvp` marca las del MVP. | `code` (ej. `MEMORIA_TRABAJO`) |
| `exercises` | Una mecánica concreta dentro de una categoría. | `code` (ej. `N_BACK`) |
| `exercise_levels` | Parámetros de dificultad por nivel, del 1 al 10. | (`exercise_id`, `level`) |
| `exercise_variants` | Conjunto de estímulos: tema de imágenes, alfabeto, paleta. | (`exercise_id`, `variant_key`) |

Los ids son UUID generados con `gen_random_uuid()`. Entre tablas, en las migraciones, siempre se referencia por `code` o `variant_key`, nunca por un UUID copiado de otra base.

## Agregar una categoría

```sql
-- V12__categoria_memoria_secuencial.sql
INSERT INTO categories (id, code, name, description, mvp, active)
VALUES (gen_random_uuid(), 'MEMORIA_SECUENCIAL', 'Memoria secuencial',
        'Actividades para recordar el orden en que aparecen las cosas.', FALSE, FALSE);
```

- `code` en mayúsculas con guiones bajos. No se cambia nunca: lo usan los objetivos del perfil y el historial.
- Una categoría activa sin ejercicios activos aparece en `GET /categories`, pero no se puede entrenar. Activala recién cuando tenga ejercicios.

## Agregar un ejercicio de una mecánica existente

```sql
-- V13__ejercicio_secuencia_inversa_colores.sql
INSERT INTO exercises (id, code, name, type, category_id, modality, instructions, active, post_mvp)
SELECT gen_random_uuid(), 'REVERSE_COLORS', 'Colores al revés', 'REVERSE_SEQUENCE', c.id, 'VISUAL',
       'Vas a ver una secuencia de colores. Repetila en el orden inverso.', FALSE, FALSE
FROM categories c WHERE c.code = 'MEMORIA_TRABAJO';
```

- `type` es una de las mecánicas que el front sabe ejecutar: `VISUAL_RECOGNITION`, `SPATIAL_GRID`, `ODD_ONE_OUT`, `STROOP`, `REVERSE_SEQUENCE`, `N_BACK`, `AUDITORY_SEQUENCE`.
- `modality`: `VISUAL` o `AUDITORY`.
- Un ejercicio activo dentro de una categoría inactiva no se usa. Al arrancar, la API lo avisa con un WARN.

## Agregar los niveles

Cada ejercicio necesita los niveles **1 a 10**. La forma de `params` depende del `type`:

| `type` | `params` |
|---|---|
| `VISUAL_RECOGNITION` | `itemsToMemorize`, `distractors`, `exposureMsPerItem` |
| `SPATIAL_GRID` | `gridSize`, `cellsToRemember`, `exposureMs` |
| `ODD_ONE_OUT` | `items`, `similarity` (0 a 1), `timeLimitMs` |
| `STROOP` | `trials`, `incongruentRatio`, `responseLimitMs` |
| `REVERSE_SEQUENCE` | `sequenceLength`, `itemDisplayMs` |
| `N_BACK` | `n`, `trials`, `matchRatio`, `stimulusMs`, `matchBy` (`item` o `category`), `help` (botón de ayuda) |
| `AUDITORY_SEQUENCE` | `sequenceLength`, `itemIntervalMs` |

Además de `params`, cada nivel lleva:

- `estimated_seconds`: duración aproximada del ítem. Se usa para llenar el tiempo de una sesión.
- `target_response_ms`: solo en las mecánicas donde la velocidad cuenta (hoy `ODD_ONE_OUT`, `STROOP` y `N_BACK`). Si es `NULL`, el motor no mira el tiempo para subir de nivel.

Lo más simple es generar los 10 niveles con `generate_series`, como en `V3__catalog_exercises.sql`:

```sql
INSERT INTO exercise_levels (exercise_id, level, params, estimated_seconds, target_response_ms)
SELECT e.id, g.l,
       jsonb_build_object('sequenceLength', 2 + g.l, 'itemDisplayMs', 1000 - 40 * g.l),
       40 + 6 * g.l,
       NULL
FROM exercises e CROSS JOIN generate_series(1, 10) AS g(l)
WHERE e.code = 'REVERSE_COLORS';
```

Para corregir los parámetros de un nivel, la migración nueva usa `UPDATE exercise_levels SET params = ... WHERE ...`. Las sesiones ya generadas no cambian, porque cada ítem guarda una copia de sus `params`.

## Agregar variantes

Cada ejercicio activo necesita **al menos 3 variantes activas**, para que la rotación tenga de dónde elegir. La forma de `content` depende del `type`:

| `type` | `content` |
|---|---|
| `VISUAL_RECOGNITION` | `theme`, `items`: al menos `itemsToMemorize + distractors` del nivel 10, sin repetidos (hoy, 24) |
| `SPATIAL_GRID` | `highlightColor` (hex), `cellShape` (`square`, `rounded`, `circle`) |
| `ODD_ONE_OUT` | `kind`, `pairs`: lista de `[base, distinto]`, de más fácil a más difícil |
| `STROOP` | `colors`: lista de `{name, hex}`. El `name` es la palabra que se muestra. |
| `REVERSE_SEQUENCE` | `symbols` |
| `N_BACK` | `symbols` |

```sql
-- V14__variantes_reverse_colors.sql
INSERT INTO exercise_variants (id, exercise_id, variant_key, content, active)
SELECT gen_random_uuid(), e.id, v.variant_key, v.content::jsonb, FALSE
FROM (VALUES
    ('calidos', '{"symbols": ["🟥","🟧","🟨","🟫"]}'),
    ('frios',   '{"symbols": ["🟦","🟩","🟪","⬛"]}'),
    ('mixtos',  '{"symbols": ["🟥","🟦","🟨","🟩","🟪"]}')
) AS v(variant_key, content)
JOIN exercises e ON e.code = 'REVERSE_COLORS';
```

- `variant_key` en minúsculas con guiones, única dentro del ejercicio. No se cambia: el historial de rotación se apoya en ella.
- Para retirar una variante se la desactiva (`active = false`). No se borra, porque hay sesiones e intentos que la referencian.

## Revisión antes de activar

1. **Correr la migración localmente** (`docker compose up -d db` y `./mvnw spring-boot:run`) y revisar lo cargado:

   ```sql
   SELECT e.code, e.type, c.code AS categoria, e.active,
          (SELECT count(*) FROM exercise_levels l WHERE l.exercise_id = e.id) AS niveles,
          (SELECT count(*) FROM exercise_variants v WHERE v.exercise_id = e.id) AS variantes
   FROM exercises e JOIN categories c ON c.id = e.category_id
   ORDER BY c.code, e.code;
   ```

2. **Checklist de contenido**:
   - [ ] Instrucciones claras, en segunda persona y sin lenguaje clínico.
   - [ ] Niveles 1 a 10, con la dificultad creciendo de forma pareja.
   - [ ] `estimated_seconds` razonable (probalo en el front).
   - [ ] `target_response_ms` solo si la velocidad es parte de la mecánica.
   - [ ] Al menos 3 variantes, con estímulos suficientes para el nivel 10 y fáciles de distinguir entre sí.
   - [ ] Probado en el front al menos en los niveles 1, 5 y 10.

3. **Activar** en una migración aparte:

   ```sql
   -- V15__activar_reverse_colors.sql
   UPDATE exercise_variants SET active = TRUE
   WHERE exercise_id = (SELECT id FROM exercises WHERE code = 'REVERSE_COLORS');
   UPDATE exercises SET active = TRUE WHERE code = 'REVERSE_COLORS';
   ```

4. `./mvnw verify` tiene que pasar. Estos tests controlan el contenido:
   - `ForbiddenTermsTest`: no hay términos clínicos en código, migraciones ni contrato.
   - `CatalogContractTest`: los tipos coinciden con `openapi.yaml` y cada mecánica activa tiene al menos 3 variantes en el seed.
   - `CatalogSeedIntegrationTest` y `VariantSeedIntegrationTest`, contra PostgreSQL:
     - cada ejercicio tiene niveles 1 a 10 con parámetros;
     - cada ejercicio activo tiene al menos 3 variantes con contenido;
     - ningún ejercicio activo queda en una categoría inactiva;
     - reconocimiento visual tiene estímulos suficientes para el nivel 10.

## Puntaje parcial: qué tan cerca estuvo la respuesta (E2-12)

`accuracy` (0 a 1) no es solo "bien o mal": mide qué tan cerca estuvo la respuesta. Lo calcula el front, que es el que genera la secuencia con el `seed`, y el back controla que cierre con las métricas del intento.

**Secuencias (`REVERSE_SEQUENCE`, `AUDITORY_SEQUENCE`).** Se usa la distancia de Damerau-Levenshtein restringida (OSA): cada sustitución, omisión, inserción o transposición de dos elementos vecinos vale 1.

`accuracy = max(0, 1 − distancia / largo esperado)`

| Esperada | Respuesta | Errores | `accuracy` |
|---|---|---|---|
| 123456 | 123856 | 1 sustitución | 0,83 |
| 123456 | 123546 | 1 transposición | 0,83 |
| 123456 | 123567 | 1 omisión y 1 inserción | 0,67 |
| 123456 | 231987 | 5 | 0,17 |

En `metrics` van `length` (largo esperado) y `substitutions`, `omissions`, `insertions` y `transpositions`, todos enteros ≥ 0, con `distancia = substitutions + omissions + insertions + transpositions`. El back rechaza el intento (400 `VALIDATION_ERROR`) si falta alguna, si hay una clave desconocida o si `accuracy` se aleja más de `mentia.attempt.accuracy-tolerance` (0,01) de la fórmula. `correctPositions` se sigue aceptando, y un intento con solo `length` y `correctPositions` (front anterior) se acepta sin controlar.

**Los demás juegos** siguen como antes: `accuracy` la define cada mecánica y `metrics` es libre. Cuando se sume la cercanía de otro juego, se documenta acá y se agrega al validador (`attempt/PartialScoreValidator`).

El motor ya usa `accuracy` para subir o bajar de nivel, así que con el puntaje parcial un error chico pesa menos que uno grande. Los tipos de error quedan guardados en el intento para que el agente (E2-07) distinga "se confundió un número" de "perdió el orden".

## Modificadores de nivel (E2-11)

Un modificador cambia cómo se juega una ronda sin tocar los parámetros de dificultad. Cada uno es una fila de `modifiers`: código, nombre, desde qué nivel del área se puede usar, en qué juegos (`exercise_codes`) y sus parámetros. El motor elige como máximo uno por sesión (`mentia.modifiers.session-chance`) y nunca para el supervisado. El ítem lo recibe en `params`:

| Modificador | Desde nivel | Juegos | Qué recibe el front |
| --- | --- | --- | --- |
| `MIRROR` (Espejo) | 10 | Secuencia inversa, secuencia auditiva, grilla espacial | `modifier: "MIRROR"`: la secuencia se responde en el orden contrario al normal del juego y la grilla se responde reflejada de izquierda a derecha |
| `COUNTDOWN` (Contrarreloj) | 15 | Reconocimiento visual, grilla espacial, las dos secuencias | `modifier: "COUNTDOWN"` y `roundLimitMs`: tiempo para responder toda la ronda, el 60% de la duración estimada con un mínimo de 8 segundos |

Odd one out, Stroop y N-back no llevan contrarreloj porque ya tienen tiempo propio desde el nivel 1. Sumar un modificador nuevo es una fila más su componente en el front; si el front no lo conoce, conviene dejarlo con `active = false`.

### Desafío de etapa

El último nivel de cada etapa (10, 20, 30...) no se pasa sumando puntos: el progreso queda en 100 y la próxima sesión trae el desafío. Todos los ítems de esa área en la sesión vienen un nivel más arriba (el primero de la etapa siguiente) y con `stageChallenge: {"stage": n}` en `params`, donde `n` es la etapa que se intenta cerrar. Si la precisión promedio llega a 0.80, el área cambia de etapa y gana la insignia de la etapa `n`; si no, sigue en el mismo nivel y lo reintenta cuando el progreso vuelva a 100. Una sesión con desafío no lleva otro modificador, y el supervisado no tiene desafíos.

## Una mecánica nueva sí requiere código

Agregar un `type` nuevo (por ejemplo, un juego de memoria asociativa) no es solo contenido: el front tiene que saber ejecutarlo. Hace falta:

1. Implementar la mecánica en el front.
2. Agregar el valor al enum `ExerciseType` en `openapi.yaml` y en `com.mentia.catalog.domain.ExerciseType`. `CatalogContractTest` falla si no coinciden.
3. Documentar sus `params` y su `content` en este archivo.
4. Recién ahí, cargar el ejercicio, los niveles y las variantes como se explica arriba.

## Juegos sumados en E2-20

Acordados con el front el 15/12/2026. Se desbloquean en el nivel 6 de su área y sus niveles salen solo de la curva (no tienen filas en `exercise_levels`). Quedaron con `active = false` hasta que el front tuvo las tres mecánicas y se encendieron con `V37__activate_new_games.sql` (16/12/2026).

| Juego | Área | `params` | `content` | `metrics` y `accuracy` |
| --- | --- | --- | --- | --- |
| `MEMORY_PAIRS` (Pares) | Memoria visual | `pairs` (3, +1 cada 2 niveles, máx. 12), `flipMs` (1200, −50, mín. 500). Sin tiempo para responder: cuenta el tiempo típico de la persona (E2-19) | `symbols`, al menos 12 | `{pairs, turns, mismatches}`; `accuracy = pairs / turns` |
| `SYMBOL_SEARCH` (Buscar el símbolo) | Atención | `gridSize` (4, +1 cada 3, máx. 8), `targets` (3, +1, máx. 15), `timeLimitMs` (20000, −500, mín. 8000). Tiempo objetivo 12000 ms, −300, mín. 5000 | `target` (el objetivo) y `symbols` (solo distractores) | `{hits, misses, falseAlarms}`; `accuracy = max(0, (hits − falseAlarms) / targets)` |
| `SPEED_MATCH` (¿Igual al anterior?) | Memoria de trabajo | `trials` (20, +1, máx. 40; solo los comparables, el front muestra `trials + 1`), `stimulusMs` (2000, −75, mín. 700), `matchRatio` 0.4. Tiempo objetivo 1300 ms, −40, mín. 600 | `symbols`, 4 a 6 | `{hits, misses, falseAlarms, correctRejections}`; `accuracy = (hits + correctRejections) / trials` |

## Escala por público y tramos (E2-23, E2-24)

Un juego puede tener dos curvas en `exercise_level_curves`: `GENERAL` (todos) y `SUPERVISED` (solo el supervisado). Sin curva `SUPERVISED`, el supervisado usa la general. Las variantes con `audience` son propias de ese público: si un juego las tiene, ese público juega solo con esas; si no, con las que tienen `audience` nulo.

Cualquier valor de la curva puede ir por tramos de niveles:

```json
"matchBy":    {"tiers": [{"from": 1, "value": "item"}, {"from": 6, "value": "category"}]},
"stimulusMs": {"tiers": [{"from": 1, "value": {"base": 2500, "step": -175, "min": 1800}},
                         {"from": 6, "value": {"base": 2500, "step": -120, "min": 1800}}]}
```

El primer tramo empieza en el nivel 1. Un `value` constante puede ser número, texto o booleano; un `value` con `base` se calcula contando los niveles desde el primero del tramo.

