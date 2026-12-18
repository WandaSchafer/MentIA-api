# MentIA — Plan de implementación del backend

Las secciones 1 a 10 son el plan del MVP, ya implementado, y quedan como referencia de cómo funciona hoy. La **sección 11 es el plan de la etapa 2 (nueva app)** y manda donde las dos difieran.

Este plan traduce el backlog BACK-01 a BACK-21 en un orden de trabajo, un modelo de datos y criterios técnicos por ticket. Las dependencias son las cargadas en Jira (proyecto SCRUM). Si el Jira se migra al del grupo (MSDIP), actualizar la tabla de claves de la sección 4.

## 1. Decisiones técnicas

| Tema | Decisión | Estado |
|---|---|---|
| Lenguaje y framework | Java 21 + Spring Boot 3 | Fijada |
| Build | Maven | Propuesta (igual que el TPO de Coyote) |
| Base de datos | PostgreSQL 16 + Flyway. `jsonb` para parámetros y contenido de ejercicios | Propuesta |
| Autenticación | JWT HS256, vigencia 24 h configurable. Logout con denylist por `jti` | Propuesta |
| Hash | BCrypt para contraseñas y códigos de recuperación | Propuesta |
| Errores | `ProblemDetail` con `code` estable | Propuesta |
| Resultado de los ejercicios | El cliente reporta el resultado de cada ejercicio (`isCorrect`, `accuracy`, `metrics`). El servidor no lo recalcula. No hay competencia entre usuarios, así que no se justifica validarlo | Propuesta |
| Generación de estímulos | El servidor envía `params` (según nivel), `content` (conjunto de estímulos de la variante) y un `seed`. El cliente genera los estímulos concretos a partir de eso | Propuesta, **acordar con el front** |
| Día de la racha | Zona horaria fija `America/Argentina/Buenos_Aires` (no se guarda ubicación del usuario) | Propuesta |
| Rango etario | `ageRange` en vez de edad exacta, por minimización de datos | Propuesta, **coordinar con FRONT-14** |

## 2. Estructura y flujo de una sesión

Estados de una sesión: `GENERATED` → `IN_PROGRESS` → `COMPLETED` o `ABANDONED`.

1. `POST /sessions` (o `POST /assessment/start`) genera la sesión con sus ítems.
2. `POST /sessions/{id}/start` pasa a `IN_PROGRESS`.
3. `POST /sessions/{id}/attempts` registra un intento por ítem (idempotente por `clientAttemptId`).
4. `POST /sessions/{id}/complete` consolida resultados, actualiza perfil de desempeño y niveles, y publica `SessionCompletedEvent`. También existe `POST /sessions/{id}/abandon`.
5. Gamificación y métricas escuchan `SessionCompletedEvent` y los eventos de ciclo de vida. El módulo `session` no las conoce.

Una sesión `GENERATED` o `IN_PROGRESS` con más de 12 h (`mentia.session.stale-after`) se marca `ABANDONED` al pedir una nueva. Una sesión abandonada no actualiza el perfil de desempeño, pero sus intentos quedan en el historial.

## 3. Modelo de datos

Todas las PK son UUID salvo indicación. Timestamps en UTC.

| Tabla | Columnas clave | Ticket |
|---|---|---|
| `users` | `id`, `username` (único, minúsculas), `password_hash`, `recovery_code_hash` (nullable), `created_at` | BACK-01, 03B |
| `revoked_tokens` | `jti` (PK), `expires_at` | BACK-03 |
| `training_profiles` | `user_id` (PK/FK), `age_range`, `education_level` (nullable), `session_minutes`, `goals` (jsonb, códigos de categoría), `onboarding_completed`, `updated_at` | BACK-02 |
| `categories` | `id`, `code` (único), `name`, `description`, `mvp` (bool), `active` | BACK-04, 06 |
| `exercises` | `id`, `code` (único), `name`, `type`, `category_id`, `modality` (VISUAL/AUDITORY), `instructions`, `active`, `post_mvp` | BACK-04 |
| `exercise_levels` | `exercise_id`, `level` (1 a 10), `params` (jsonb), `estimated_seconds`, `target_response_ms` (nullable). PK (`exercise_id`, `level`) | BACK-04 |
| `exercise_variants` | `id`, `exercise_id`, `variant_key`, `content` (jsonb), `active` | BACK-05 |
| `training_sessions` | `id`, `user_id`, `type` (INITIAL_ASSESSMENT/TRAINING), `status`, `planned_minutes`, `rationale` (jsonb), `created_at`, `started_at`, `finished_at`, `result` (jsonb, snapshot) | BACK-12 |
| `session_items` | `id`, `session_id`, `position`, `exercise_id`, `variant_id`, `category_id`, `difficulty_level`, `seed` (bigint), `params` (jsonb, snapshot) | BACK-12 |
| `attempts` | `id`, `client_attempt_id`, `session_item_id` (único), `session_id`, `user_id`, `exercise_id`, `variant_id`, `category_id`, `difficulty_level`, `response` (jsonb), `is_correct`, `accuracy`, `response_time_ms`, `metrics` (jsonb), `created_at`. Único (`user_id`, `client_attempt_id`). Índices (`user_id`, `created_at`) y (`user_id`, `variant_id`, `created_at`) | BACK-12 |
| `performance_profiles` | `user_id`, `category_id`, `score` (0 a 100), `level` (1 a 10), `samples`, `updated_at`. PK (`user_id`, `category_id`) | BACK-08 |
| `user_progress` | `user_id` (PK), `xp`, `level`, `updated_at` | BACK-18 |
| `achievements` | `code` (PK), `name`, `description`, `condition` (jsonb) | BACK-19 |
| `user_achievements` | `user_id`, `achievement_code`, `unlocked_at` | BACK-19 |
| `events` | `id`, `user_id`, `type`, `payload` (jsonb), `occurred_at` | BACK-21 |

La racha y el objetivo diario no tienen tabla: se calculan desde las sesiones completadas.

## 4. Orden de implementación

Cada ola se puede paralelizar internamente. No arrancar una ola sin cerrar las anteriores.

| Ola | Tickets |
|---|---|
| 0 | Bootstrap del repo (sin ticket) |
| 1 | BACK-01, BACK-04 |
| 2 | BACK-03, BACK-02, BACK-03B, BACK-05, BACK-06 |
| 3 | BACK-12, BACK-20 |
| 4 | BACK-07, BACK-11 |
| 5 | BACK-08 |
| 6 | BACK-10 |
| 7 | BACK-09, BACK-13 |
| 8 | BACK-14, BACK-18, BACK-21 |
| 9 | BACK-19 |
| Post-MVP | BACK-15, BACK-16, BACK-17 (no implementar hasta confirmar alcance) |

| Ticket | Jira | Bloqueado por |
|---|---|---|
| BACK-01 Registro | SCRUM-14 | — |
| BACK-02 Perfil de entrenamiento | SCRUM-15 | BACK-01 |
| BACK-03 Autenticación | SCRUM-16 | BACK-01 |
| BACK-03B Recuperación de cuenta | SCRUM-17 | BACK-01 |
| BACK-04 Modelo de ejercicios | SCRUM-18 | — |
| BACK-05 Banco de variantes | SCRUM-19 | BACK-04 |
| BACK-06 Clasificación | SCRUM-20 | BACK-04 |
| BACK-12 Registro de intento | SCRUM-26 | BACK-05 |
| BACK-07 Evaluación inicial | SCRUM-21 | BACK-12 |
| BACK-11 Motor de rotación | SCRUM-25 | BACK-05, BACK-12 |
| BACK-08 Perfil de desempeño | SCRUM-22 | BACK-07 |
| BACK-10 Motor adaptativo | SCRUM-24 | BACK-08, BACK-12 |
| BACK-09 Generación de sesión | SCRUM-23 | BACK-08, BACK-11 |
| BACK-13 Resultado de sesión | SCRUM-27 | BACK-12 (ver ajuste 5) |
| BACK-14 Historial y progreso | SCRUM-28 | BACK-13 |
| BACK-18 Gamificación básica | SCRUM-29 | BACK-13 |
| BACK-19 Logros | SCRUM-30 | BACK-18 |
| BACK-20 Gestión de ejercicios | SCRUM-32 | BACK-05 |
| BACK-21 Métricas internas | SCRUM-31 | BACK-09 |
| BACK-15 Episodios simulados | SCRUM-33 | BACK-04 |
| BACK-16 Recuerdo diferido | SCRUM-34 | BACK-09 |
| BACK-17 Adaptación episódica | SCRUM-35 | BACK-15, BACK-10 |

## 5. Ola 0 — Bootstrap

- Proyecto Spring Boot 3 / Java 21 con paquete `com.mentia` y la estructura de `CLAUDE.md`.
- `docker-compose.yml` con PostgreSQL 16 (servicio `db`).
- `application.yml` con perfiles `dev` y `test`, datasource por variables de entorno, `mentia.security.jwt-secret` desde `MENTIA_JWT_SECRET` y el bloque `mentia.engine` de la sección 6.
- Manejo global de errores con `ProblemDetail` y los códigos del contrato.
- Migración `V1__init.sql` vacía para validar Flyway. Test de arranque con Testcontainers.
- `README.md` con cómo levantar todo.

## 6. Detalle por ticket

### BACK-01 Registro (SCRUM-14)
- `POST /auth/register`. Username de 3 a 30 caracteres `[a-z0-9_.]`, normalizado a minúsculas, único. Contraseña de 10 a 72 caracteres (72 es el límite de BCrypt).
- El servidor genera el UUID. Crea el `training_profile` con el `ageRange` recibido.
- `409 USERNAME_TAKEN` si ya existe. La respuesta incluye `recoveryCode` solo si BACK-03B está implementado (si no, `null`).
- Tests: duplicado sin distinguir mayúsculas, contraseña débil, propiedad desconocida rechazada, el hash nunca es igual a la contraseña.

### BACK-02 Perfil de entrenamiento (SCRUM-15)
- `GET /profile` y `PUT /profile`: `ageRange`, `educationLevel` (opcional), `sessionMinutes` (5 a 30, default 10), `goals` (códigos de categoría, máximo 4), `onboardingCompleted`.
- `assessmentCompleted` es de solo lectura (se deriva de BACK-07).
- `educationLevel` se guarda pero **el motor no lo usa** hasta que la investigación justifique su uso.
- Al pasar `onboardingCompleted` a `true` por primera vez, se registra el evento `onboarding_completed`.

### BACK-03 Autenticación (SCRUM-16)
- `POST /auth/login` y `POST /auth/logout`. JWT con `sub` = userId, `jti` y `exp`.
- Logout inserta el `jti` en `revoked_tokens`. Un job programado limpia los vencidos.
- Credenciales inválidas: siempre `401 INVALID_CREDENTIALS` con el mismo mensaje, exista o no el username.
- Todos los endpoints requieren auth salvo `register`, `login` y `recovery/reset`.

### BACK-03B Recuperación de cuenta (SCRUM-17)
- Código de 20 caracteres de un alfabeto de 32 símbolos (sin ambiguos), formateado en grupos de 5. Se guarda hasheado.
- Se muestra una sola vez: al registrarse y al regenerarlo (`POST /auth/recovery/regenerate`, pide la contraseña actual).
- `POST /auth/recovery/reset`: valida username + código, cambia la contraseña, **rota el código** (devuelve uno nuevo) y revoca los tokens activos.
- Error siempre genérico `400 INVALID_RECOVERY`, exista o no el usuario. Limitar intentos por username.

### BACK-04 Modelo de ejercicios (SCRUM-18)
- Entidades `Category`, `Exercise`, `ExerciseLevel`. Migración y seed de categorías:
  - `ATENCION`, `MEMORIA_VISUAL`, `MEMORIA_TRABAJO` con `mvp = true`.
  - `MEMORIA_AUDITIVA` con `mvp = false` (SHOULD).
  - Memoria asociativa, secuencial y episódica **no se siembran**: se agregan por migración cuando se definan.
- Seed de ejercicios (uno por mecánica del front):

| Mecánica | `type` | Categoría |
|---|---|---|
| Memoria visual (reconocimiento) | `VISUAL_RECOGNITION` | `MEMORIA_VISUAL` |
| Cuadrícula visuoespacial | `SPATIAL_GRID` | `MEMORIA_VISUAL` |
| Elemento diferente | `ODD_ONE_OUT` | `ATENCION` |
| Stroop simplificado | `STROOP` | `ATENCION` |
| Secuencia inversa | `REVERSE_SEQUENCE` | `MEMORIA_TRABAJO` |
| N-back | `N_BACK` | `MEMORIA_TRABAJO` |
| Memoria auditiva | `AUDITORY_SEQUENCE` | `MEMORIA_AUDITIVA` (`active = false` por ahora) |

- `exercise_levels`: niveles 1 a 10 por ejercicio con `params` (ej. longitud de secuencia, tiempo de exposición, distractores). Arrancar con una progresión lineal simple (ej. longitud = 2 + nivel) y ajustar con el equipo.
- Sumar una categoría o ejercicio nuevo no debe requerir tocar código.

### BACK-05 Banco de variantes (SCRUM-19)
- Tabla `exercise_variants` con `content` jsonb (conjunto de estímulos: tema de imágenes, alfabeto, paleta de colores, etc.). Seed de al menos 3 variantes activas por ejercicio activo.
- Interfaz `VariantSelector.pick(userId, exerciseId, level)` que BACK-11 implementa con rotación. En este ticket alcanza con una implementación aleatoria.
- El historial de uso se deriva de `session_items`/`attempts`. No hay tabla extra.

### BACK-06 Clasificación de ejercicios (SCRUM-20)
- `GET /categories` (solo `active`). Filtro por categoría en los servicios internos del catálogo y validación de que un ejercicio activo tenga categoría activa.

### BACK-12 Registro de intento (SCRUM-26)
- Este ticket crea **también** las tablas `training_sessions` y `session_items` y una `SessionFactory` interna mínima, porque BACK-07 y BACK-09 las necesitan. La lógica de generación llega después.
- `POST /sessions/{id}/attempts`: valida que la sesión sea del usuario y esté `IN_PROGRESS`, y que el ítem pertenezca a la sesión. Un intento por ítem.
- Idempotente por `clientAttemptId`: si se repite, responde `200` con el intento original. El primero responde `201`.
- Tests: reintento duplicado, ítem ajeno, sesión en estado inválido, sesión de otro usuario (404).

### BACK-20 Gestión de ejercicios (SCRUM-32)
- Sin endpoints de administración. Documentar en `docs/contenido.md` cómo agregar ejercicios, niveles y variantes con migraciones o seeds Flyway, y cómo revisarlos antes de activarlos (`active = false` hasta revisar).

### BACK-07 Evaluación inicial (SCRUM-21)
- `POST /assessment/start?restart=false`: crea una sesión `INITIAL_ASSESSMENT` con 2 ejercicios por categoría MVP activa, nivel inicial 3, sin rotación ni `rationale`.
- Si ya hay una evaluación `GENERATED` o `IN_PROGRESS`, la devuelve (`200`) para poder retomar. Con `restart=true` abandona la anterior y crea una nueva.
- El cierre usa `SessionService.complete` con una implementación mínima: calcula el nivel inicial por categoría según `accuracy` (tabla de la sección 7) y publica `assessment_completed`. BACK-13 completa el cierre general.
- Sin interpretación médica en ningún texto de respuesta.
- Decisiones tomadas al implementarlo:
  - La tabla `performance_profiles` se crea en este ticket con el nivel inicial. BACK-08 suma la actualización por sesión y `GET /profile/performance`.
  - Este ticket incluye `POST /sessions/{id}/start` y un `POST /sessions/{id}/complete` mínimo, para que la evaluación se pueda usar de punta a punta. BACK-09 y BACK-13 los completan para sesiones de entrenamiento.
  - Cada ítem de la evaluación usa la primera variante activa del ejercicio, así la evaluación es comparable entre usuarios.
  - Una categoría sin intentos al cerrar cuenta como precisión 0, es decir, nivel 1.
  - **Saltear la evaluación es solo para admins (debug):** `POST /assessment/skip` deja `level-min` en todas las categorías del MVP. No marca la evaluación como completada. El rol `ADMIN` se asigna a mano en la base.

### BACK-11 Motor de rotación (SCRUM-25)
- `RotationPolicy` aplicado a ejercicios y variantes. Reglas en la sección 7. Implementa `VariantSelector` de BACK-05.
- Inyectar un `Random` para poder testear de forma determinística.

### BACK-08 Perfil de desempeño (SCRUM-22)
- `PerformanceService.updateAfterSession(...)` con la fórmula de la sección 7.
- `GET /profile/performance`: score (0 a 100) y nivel (1 a 10) por categoría. La descripción del schema aclara que es desempeño dentro de MentIA.

### BACK-10 Motor adaptativo (SCRUM-24)
- `DifficultyEngine.next(currentLevel, currentProgress, activities)` como función pura con reglas de la sección 7. Todo parametrizado en `mentia.engine`.
- Tests unitarios dirigidos por tabla (casos de borde: nivel mínimo y máximo, pocas muestras, respuesta lenta).
- **Los umbrales de la sección 7 son una propuesta. El ticket pide definirlos y documentarlos antes de implementar: validarlos con el equipo primero.**
- Implementado con los valores propuestos (`mentia.engine.accuracy-up`, `accuracy-down`, `response-time-tolerance` y `level-progress.*`). **Siguen pendientes de validación con el equipo.** Cambiarlos es solo editar `application.yml`.
- Progreso dentro del nivel (decisión posterior, reemplaza el mínimo de 2 ítems por categoría): con ese mínimo, en una sesión combinada las categorías con un solo ítem nunca se ajustaban. Ahora cada actividad suma o resta puntos y el progreso se acumula entre sesiones (`performance_profiles.level_progress`, V15). Se expone en `GET /profile/performance` (`progress`) y en el resultado de la sesión (`levelProgressBefore` y `levelProgressAfter`).
- El tiempo se compara por actividad: `respuesta / objetivo` de cada intento que tiene objetivo.
- El refuerzo de una categoría con precisión baja se da a través del score: baja, y en la próxima sesión la categoría pesa más en la selección.

### BACK-09 Generación de sesión (SCRUM-23)
- `POST /sessions {durationMinutes, category}`. Si no hay evaluación inicial completada: `409 ASSESSMENT_REQUIRED`.
- `category` es opcional: si se indica (código de una categoría activa del MVP), la sesión solo trae ejercicios de esa categoría y solo ajusta su nivel. Desde la pantalla de Juegos se entrena un área por vez.
- Si ya hay una sesión de entrenamiento `GENERATED` o `IN_PROGRESS` no vencida, la devuelve (`200`). Excepción: si se pide una `category` y la abierta tiene ejercicios de otras, la abierta se abandona y se genera una nueva.
- Cantidad de ítems: se llena el presupuesto de tiempo sumando `estimated_seconds` del nivel correspondiente.
- Selección de categorías y rotación según sección 7. Nivel de cada ítem = nivel actual del usuario en la categoría.
- Devuelve `rationale`: lista estructurada de motivos con texto en es-AR no clínico (lo necesita FRONT-22).
- `POST /sessions/{id}/start` pasa a `IN_PROGRESS`.
- Decisiones tomadas al implementarlo:
  - El punto de partida exigido es tener perfil de desempeño: evaluación completada, o salteada por un admin.
  - Dentro de una sesión nunca se repite un ejercicio. Si se acaban los ejercicios disponibles, la sesión dura menos que lo pedido (hoy hay 2 por categoría: hasta 2 ítems en una sesión de una categoría y hasta 6 en una combinada).
  - Tope de ítems por sesión: `mentia.engine.selection.max-items`, 12 por defecto.
  - `rationale` incluye:
    - `FOCUS_LOWER_PERFORMANCE` solo si la categoría de menor score recibió más ítems que las demás;
    - `LEVEL_UP` y `LEVEL_DOWN` según la última sesión completada;
    - `VARIETY_ROTATION` siempre.

### BACK-13 Resultado de sesión (SCRUM-27)
- `POST /sessions/{id}/complete` consolida: ítems, aciertos, errores, tiempo total, resultados por categoría, nivel alcanzado, adaptaciones (usa `DifficultyEngine`), comparación con la sesión anterior del mismo usuario. Guarda el snapshot en `training_sessions.result`.
- Actualiza `performance_profiles` y publica `SessionCompletedEvent`.
- `POST /sessions/{id}/abandon` y `GET /sessions/{id}/result`.
- La comparación se limita al propio usuario y a desempeño dentro de MentIA.
- Implementado así:
  - La comparación se hace contra la última sesión completada **del mismo tipo**.
  - Las recompensas entran al resultado a través de `SessionRewardsQuery`, que implementa gamificación; `session` no la conoce.

### BACK-14 Historial y progreso (SCRUM-28)
- `GET /sessions` (paginado), `GET /progress/summary`, `GET /progress/categories?granularity=week|month`.
- Agregaciones en SQL, no en memoria. Revisar índices.
- Implementado así:
  - Modelo de lectura en el módulo `progress`, con consultas SQL de solo lectura e índices en `V11`.
  - La racha está habilitada (`mentia.progress.streaks-enabled`). El objetivo diario queda en `null` (`daily-goal-sessions: 0`) hasta que se confirme el ajuste 4.

### BACK-18 Gamificación básica (SCRUM-29)
- Escucha `SessionCompletedEvent`. XP, nivel general y, si se confirma, racha y objetivo diario (ver ajuste 4).
- `GET /gamification/me`. Fórmulas en sección 7. Nada de lenguaje clínico.
- Implementado así:
  - Toda sesión completada suma XP, también la evaluación inicial. Saltearla como admin no suma.
  - El XP se otorga una sola vez por sesión (`session_rewards`).
  - El umbral del bonus de precisión es configurable (`accuracy-bonus-threshold`).

### BACK-19 Logros (SCRUM-30)
- Catálogo `achievements` sembrado (ej. completar 1, 5 y 10 sesiones, alcanzar nivel 3, completar ejercicios de las 3 categorías). Evaluador que escucha `SessionCompletedEvent`.
- `GET /achievements` con estado de cada uno.
- Implementado así:
  - Tipos de condición: `sessions_completed`, `level_reached` y `categories_practiced`.
  - Un logro nuevo de esos tipos es solo una fila. Un tipo nuevo requiere código en `AchievementRules`.

### BACK-21 Métricas internas (SCRUM-31)
- Todos los eventos se registran **del lado servidor** en `events`: `user_registered`, `onboarding_completed`, `assessment_completed`, `session_generated`, `session_started`, `session_completed`, `session_abandoned`, `difficulty_adapted`.
- Migración con vistas SQL (`v_mvp_metrics_*`) para consultar: usuarios registrados, % que completa la evaluación, sesiones iniciadas, completadas y abandonadas, frecuencia de uso, ejercicios completados y adaptaciones. Sin dashboard.
- No hay endpoint de eventos para el cliente (ver ajuste 3).
- Panel admin (agregado después): `GET /api/v1/admin/metrics/consistency`, solo ADMIN. Agrupa a los usuarios por constancia (días con al menos una sesión de entrenamiento completada, en `mentia.metrics.time-zone`; cortes en `mentia.metrics.consistency-groups`) y devuelve por grupo: usuarios, sesiones completadas y abandonadas, precisión de la primera y la última sesión (usuarios con 2 o más) y cambio de nivel por área desde la primera sesión. Solo agregados: no expone alias, UUID ni datos de un usuario, y no se muestra a usuarios comunes (regla 5). Excluye las cuentas ADMIN salvo `include-admins: true`. Con grupos chicos los promedios son poco representativos.
- Panel de uso (`GET /api/v1/admin/metrics`, página `/admin` del front), solo ADMIN y solo agregados. Además de actividad, cohortes y desempeño por ejercicio (ahora con jugadores y nivel medio), devuelve: **resumen de cuentas** (registradas, altas del período, con evaluación inicial, con algún entrenamiento, con recordatorio activado y mediana de duración de un entrenamiento), **altas por día**, **uso por hora del día**, **cuentas activas por rango etario**, **personas por nivel y categoría** y **retención** (de quienes completaron su primer entrenamiento en el período, cuántos volvieron al día siguiente y dentro de los 7 días; solo se cuenta a quien ya tuvo tiempo de volver). Todo excluye las cuentas ADMIN salvo `include-admins: true`. La retención y el resumen de cuentas ignoran los filtros de categoría y ejercicio; los niveles respetan el de categoría. No hay comparaciones entre personas (regla 5): con un rango etario o un nivel con pocas cuentas, las cifras son poco representativas.

### NOTIF-01 Recordatorios de racha por push
**Alcance.** Para que vuelvan a entrenar sin guardar email ni teléfono (regla 1), el aviso va por **web push**: el navegador entrega una URL de suscripción y el servidor la usa para mandar un aviso.
- **Datos.** Tabla `push_subscriptions` (`user_id`, `endpoint`, `last_reminded_on`). Solo se guarda la URL de suscripción: el aviso va **sin contenido**, así que no se guardan claves de cifrado. El texto lo pone el service worker del front. La URL identifica un dispositivo: no se loguea ni sale en ninguna respuesta.
- **Endpoints** (en `openapi.yaml`): `GET /notifications/push-config` (si está habilitado y la clave pública VAPID), `PUT` y `DELETE /notifications/push-subscription`. Con el servidor sin claves, `PUT` responde 503 `PUSH_DISABLED`. Hasta `max-subscriptions-per-user` por usuario; al pasarse se descartan las más viejas. Un mismo navegador que cambia de cuenta pasa a la última que lo registró.
- **Seguridad.** El servidor hace un POST a la URL que manda el cliente, así que solo se aceptan URLs `https` de los servicios de push conocidos (`allowed-host-suffixes`), sin credenciales ni puertos raros, y el POST no sigue redirecciones. La identidad ante el servicio de push es VAPID (JWT ES256, RFC 8292). La clave privada viene de `MENTIA_PUSH_PRIVATE_KEY`: no se commitea, no se loguea ni entra en un `toString`.
- **Regla del aviso.** Un job diario (`mentia.notification.reminder-cron`, en `mentia.progress.time-zone`) avisa a quien tiene una racha de al menos `min-streak` días y **todavía no entrenó hoy**. Como mucho un aviso por suscripción por día. Si el servicio de push responde 404/410 se borra la suscripción; ante otra falla se reintenta en la próxima corrida. No es una decisión del motor: la IA no interviene.
- **Configuración.** `mentia.notification.*` en `application.yml`: `enabled` (apagado por defecto), `vapid-public-key`, `vapid-private-key`, `subject`, `reminder-cron`, `min-streak`, `max-subscriptions-per-user`, `ttl`, timeouts y `allowed-host-suffixes`. Prendido con una clave mal cargada, la API no arranca.
- **Prueba de admin (debug).** `POST /api/v1/admin/notifications/test` con el alias de una cuenta: manda ahora el aviso a sus dispositivos sin mirar la racha ni el límite diario y sin consumir el recordatorio del día. Solo ADMIN. Devuelve conteos (dispositivos, enviados, eliminados, fallidos), nunca las URLs. Alias inexistente: 404 `USER_NOT_FOUND`; recordatorios apagados: 503 `PUSH_DISABLED`. El alias se escribe a mano: no hay listado de usuarios.
- **Límites.** El usuario elige activarlo en su navegador y puede apagarlo cuando quiera. Los avisos no comparan al usuario con otros (regla 5).

### BACK-15, 16, 17 Post-MVP
- No implementar. Solo se mantiene el paquete `episodic/` vacío.

### IA-01 Infraestructura de IA con límites de costo
**Alcance.** Deja lista la capa para llamar a un modelo de lenguaje de forma segura y barata. Sirve a dos usos futuros, ambos **fuera del motor**: (a) generación de contenido por lotes (por ejemplo listas de palabras), antes de que el usuario lo necesite, validada y guardada como filas; (b) feedback en lenguaje natural sobre el progreso. En el MVP la IA no decidía dificultad, nivel ni qué ejercicios se asignan; desde la etapa 2 puede proponer la sesión y el motor la valida (E2-07, regla 3 de `CLAUDE.md`). Nunca se llama en medio de una sesión. En esta etapa ningún flujo de usuario la usa. No agrega endpoints, por lo que `openapi.yaml` no cambia.

**Piezas** (paquete `com.mentia.ai`):
- `AiClient` (puerto) con `OpenAiClient` (Chat Completions) y `AnthropicAiClient` (Messages), ambos con RestClient, timeout corto y reintentos con backoff solo ante fallas transitorias; y `DisabledAiClient` (cuando `mentia.ai.enabled=false` o falta `MENTIA_AI_API_KEY`). El proveedor se elige con `mentia.ai.provider`.
- `AiBudgetGuard`: verifica los límites antes de cada llamada y registra el uso real después. Los límites son blandos (se compara el gasto ya registrado); la barrera dura es el tope de gasto mensual en la consola del proveedor, que se configura aparte.
- `GuardedAiService`: único punto de entrada (límites → circuit breaker → proveedor → registro). Toda falla sale como `AiUnavailableException` con un motivo (`DISABLED`, `LIMIT_EXCEEDED`, `CIRCUIT_OPEN`, `PROVIDER_ERROR`); el consumidor debe tener fallback.
- Circuit breaker con Resilience4j (`resilience4j-circuitbreaker`, solo el núcleo): se abre tras N fallas transitorias seguidas. Las no transitorias (key inválida, pedido rechazado) no cuentan.

**Datos** (migración `V13__ai_usage.sql`):
- `ai_usage`: un registro por intento (día UTC, propósito, modelo, tokens, costo en micro-USD, resultado `OK`/`ERROR`/`BLOCKED`). Sin `user_id` ni contenido de prompts.
- `ai_user_quota`: contadores por usuario y día (llamadas, costo) solo para los usos disparados por una persona. `ON DELETE CASCADE`; sin contenido.
- Los costos son enteros en micro-USD (1 USD = 1.000.000). Se calculan con los tokens reales que devuelve la API y se redondean hacia arriba.

**Configuración** (`mentia.ai.*` en `application.yml`; nada hardcodeado):

| Propiedad | Valor inicial | Uso |
|---|---|---|
| `enabled` | `false` | Interruptor general. Para activar: `MENTIA_AI_ENABLED=true` y `MENTIA_AI_API_KEY` en el entorno |
| `provider` | `openai` | `openai` o `anthropic` (`MENTIA_AI_PROVIDER`); la key tiene que ser de ese proveedor |
| `openai.model` / `anthropic.model` | `gpt-4o-mini` / `claude-haiku-5-5` | Modelo de cada proveedor |
| `openai.effort` / `anthropic.effort` | vacío / `low` | Razonamiento. `gpt-4o-mini` no razona y rechaza el parámetro; Haiku piensa por defecto y esos tokens se cobran como salida |
| `connect-timeout` / `read-timeout` | `3s` / `20s` | Timeouts |
| `max-retries` / `retry-backoff` | `2` / `500ms` | Reintentos con backoff exponencial |
| `openai.pricing` (entrada / salida, USD por millón) | `0.15` / `0.60` | Tarifa estándar de `gpt-4o-mini` (nov 2026) |
| `anthropic.pricing` (entrada / salida, USD por millón) | `0.10` / `0.50` | Precio de Haiku 5.5 hasta 100.000 tokens de prompt (arriba de eso sube) |
| `limits.global-daily-usd` / `global-monthly-usd` | `2.00` / `20.00` | Presupuesto global |
| `limits.user-monthly-usd` / `user-daily-calls` | `0.10` / `5` | Por usuario; solo usos disparados por una persona |
| `limits.max-tokens-per-call` / `max-prompt-chars` | `1024` / `8000` | Tamaño por llamada |
| `circuit-breaker.failure-threshold` / `open-duration` / `half-open-calls` | `5` / `60s` / `1` | Corte tras fallas seguidas |

Un límite en `0` actúa como interruptor: bloquea todo uso de ese tipo.

**Privacidad.** Al proveedor solo se le mandan parámetros del ejercicio (categoría, nivel, cantidad), nunca IDs, emails ni datos de usuario. No se loguean la key ni prompts completos: `AiProperties`, `AiRequest` y `AiResponse` redactan su `toString`, y los mensajes de error llevan solo el código HTTP. La generación por lotes es costo global y no cuenta contra la cuota de ningún usuario.

**Fuera de alcance de esta etapa:** el ejercicio que usa palabras, el generador por lotes con su validación y biblioteca de respaldo, el feedback en lenguaje natural y un endpoint de administración para disparar lotes.

## 7. Reglas del motor (propuesta inicial, validar antes de BACK-10)

> Así funciona el motor hoy. En la etapa 2, E2-04 saca el tope de `level-max` y E2-05 suma el ritmo aparte (ver sección 11).

Configuración en `application.yml`:

```yaml
mentia:
  session:
    stale-after: 12h
  engine:
    initial-level: 3
    level-min: 1
    level-max: 10
    ema-alpha: 0.3              # peso de la sesión nueva en el score
    accuracy-up: 0.85           # subir nivel si accuracy >= este valor
    accuracy-down: 0.60         # bajar nivel si accuracy < este valor
    response-time-tolerance: 1.25   # tiempo <= target * tolerancia para sumar todos los puntos
    level-progress:
      start: 50                 # progreso (0 a 100) al entrar a un nivel
      points-up: 25             # actividad con accuracy >= accuracy-up y a tiempo
      points-up-slow: 10        # actividad con accuracy >= accuracy-up pero lenta
      points-down: 25           # lo que resta una actividad con accuracy < accuracy-down
    selection:
      weak-category-boost: 1.0  # peso = 1 + boost * (100 - score) / 100
      max-items: 12             # tope de ítems por sesión
    rotation:
      lookback-sessions: 5
      avoid-last-session: true
      recency-weights: [0.0, 0.25, 0.5, 0.75, 1.0]   # sesión anterior ... 5 sesiones atrás
  gamification:
    xp-per-session: 10
    xp-per-item: 2
    xp-accuracy-bonus: 5        # si accuracy de la sesión >= accuracy-bonus-threshold
    accuracy-bonus-threshold: 0.8
    xp-per-level-factor: 100    # pasar del nivel n al n+1 requiere 100 * n XP
  progress:
    time-zone: America/Argentina/Buenos_Aires
    streaks-enabled: true
    daily-goal-sessions: 0      # 0 = sin objetivo diario
```

**Nivel inicial desde la evaluación** (`accuracy` promedio por categoría): `>= 0.90` → 5, `>= 0.75` → 4, `>= 0.60` → 3, `>= 0.40` → 2, resto → 1. El score inicial se calcula como `100 × accuracy`.

**Score de desempeño por categoría:** `scoreSesión = 100 × promedio(accuracy)` de los ítems de esa categoría. `score = score × (1 − α) + scoreSesión × α`.

**Ajuste de nivel por categoría al completar una sesión (progreso dentro del nivel):**
- Cada categoría tiene un progreso de 0 (piso) a 100 (techo) dentro de su nivel. Arranca en `level-progress.start` (50) al fijar el punto de partida y cada vez que cambia de nivel.
- Cada actividad de la categoría en la sesión suma o resta:
  - `accuracy >= accuracy-up` y (el ejercicio no tiene `target_response_ms` o `tiempo <= target × tolerancia`) → `+points-up` (25).
  - `accuracy >= accuracy-up` pero más lenta → `+points-up-slow` (10).
  - `accuracy < accuracy-down` → `−points-down` (25).
  - En cualquier otro caso → 0.
- Si el progreso llega a 100 → subir 1 y volver a 50; si llega a 0 → bajar 1 y volver a 50. Una sesión mueve como mucho un nivel. En `level-max` el progreso queda en 100 y en `level-min` en 0.
- Con los valores propuestos: desde el medio del nivel hacen falta 2 actividades altas para subir (o 2 bajas para bajar); desde cerca del piso (≤ 25) alcanza con una sola actividad baja para bajar, y lo mismo cerca del techo (≥ 75) para subir.
- Una categoría con precisión baja también baja su score, y en la próxima sesión pesa más en la selección.

**Selección de categorías para una sesión:** primero 1 ítem por categoría MVP activa si caben en el tiempo; el resto por sorteo ponderado con `peso = 1 + boost × (100 − score) / 100`. Las categorías de menor desempeño pesan más, pero ninguna queda excluida.

**Rotación** (aplica a ejercicios dentro de la categoría y a variantes dentro del ejercicio): para cada candidato, ver hace cuántas sesiones se usó por última vez dentro de `lookback-sessions`. Peso = `recency-weights[r − 1]`, o 1.0 si no se usó. Si `avoid-last-session` y hay alternativas, lo usado en la sesión anterior queda en peso 0. Elegir por sorteo ponderado.

**XP:** por sesión completada = `xp-per-session + xp-per-item × ítems + bonus` (si `accuracy >= 0.8`). Subir de nivel requiere `100 × n` XP del nivel n al n+1.

## 8. Ajustes detectados al backlog del MVP (confirmar)

1. **`rationale` en la sesión.** FRONT-22 muestra por qué la sesión es así. BACK-09 y BACK-10 deben devolver motivos estructurados con texto no clínico.
2. **Ciclo de vida de sesión.** El front necesita `start` y `abandon` explícitos (FRONT-21). El backlog no los menciona. Quedan incluidos en BACK-09 y BACK-13.
3. **Métricas del lado servidor.** Todo lo que pide BACK-21 se puede registrar en el backend, por lo que FRONT-29 (tracking desde el cliente) puede reducirse o eliminarse.
4. **Racha y objetivo diario.** BACK-18 los menciona como opcionales y FRONT-27 los pide (SHOULD). Confirmar si entran en el MVP.
5. **Vínculo faltante en Jira.** BACK-13 usa el motor de BACK-10, pero Jira solo lo bloquea con BACK-12. El orden de este plan ya lo respeta. Conviene agregar BACK-10 bloquea BACK-13.
6. **Edad.** `ageRange` en el backend frente a "edad" en FRONT-14. Coordinar.
7. **Generación de estímulos con `seed`.** Requiere que el front genere los estímulos de forma determinística. Coordinar antes de BACK-09.

## 9. Testing y definición de terminado

- **Unit:** motor adaptativo, rotación, XP, score. Sin Spring ni base.
- **Integración:** cada endpoint con MockMvc + Testcontainers (PostgreSQL real). Cubrir camino feliz, validaciones, 401/404/409.
- **Contrato:** validar request y response contra `openapi.yaml` (por ejemplo con `swagger-request-validator-mockmvc`).
- **Terminado** significa: migración incluida, endpoint igual al contrato, tests en verde con `./mvnw verify`, sin datos personales ni lenguaje clínico, y README actualizado si se agregó una variable de entorno.

## 10. Cómo trabajar con Claude Code

Un ticket por vez, en el orden de las olas. Prompt sugerido:

```
Implementá SCRUM-14 (BACK-01). Leé CLAUDE.md, la sección BACK-01 de docs/plan-backend.md y openapi.yaml.
Creá la rama feature/SCRUM-14-registro-usuario, incluí migración Flyway y tests, corré ./mvnw verify
y mostrame un resumen de lo hecho antes de commitear.
```

Si conectan el conector de Atlassian en Claude Code, puede leer el ticket directo por su clave y pasarlo a "En curso" / "Listo".

## 11. Etapa 2: nueva app

La etapa 2 se construye sobre el MVP, sin rehacerlo. Suma cuatro tipos de usuario, niveles sin tope con etapas, desbloqueo de juegos, ritmo de juego separado del nivel y un agente de IA que propone sesiones con el motor actual como respaldo. La propuesta completa, con juegos, mecánicas y diferencias por tipo de usuario, está en el documento de paneo del proyecto (12/12/2026).

Cómo se trabaja: un ticket por vez, en PR chicos contra `dev`, y nada se mergea sin la aprobación de Wanda. Por ahora va solo la **base general** de cada tipo de usuario. El detalle fino (ritmo de base del supervisado, pantallas, permisos granulares) se define más adelante.

### 11.1 Cambios de reglas respecto del MVP

| Tema | MVP | Etapa 2 |
|---|---|---|
| IA y dificultad | La IA nunca decide dificultad, nivel ni ejercicios | El agente propone la próxima sesión y el motor la valida; si falla, el motor la arma solo (regla 3) |
| Comparaciones | Sin rankings ni comparaciones | Ranking semanal opcional, solo para usuarios comunes, por constancia y XP de la semana, nunca por nivel ni score. El supervisado nunca se compara (regla 5) |
| Roles | `USER` y `ADMIN` | `ADMIN`, `USER`, `SUPERVISOR` y `SUPERVISED`. El supervisor es un perfil que activa una cuenta común, con cambio de perfil. El supervisado invita a su supervisor con un código (regla 6) |
| Niveles | 1 a 10 por área, en una tabla de 10 filas por juego | Sin tope, agrupados en etapas de 10 niveles con nombre; los parámetros se calculan a partir de la dificultad |
| Velocidad | Un solo nivel mezcla dificultad y tiempo | Ritmo aparte: un multiplicador de tiempo por persona y área, que no cambia el nivel |
| Juegos disponibles | Todos los activos | Se arranca con 1 juego por área y el resto se desbloquea subiendo de nivel en el área |

Se mantienen sin cambios la seudonimización (regla 1), el lenguaje no clínico (regla 2) y el manejo de secretos.

### 11.2 Tickets y orden

| ID | Ticket | Depende de |
|---|---|---|
| E2-01 | Reglas y plan de la etapa 2 (este cambio de `CLAUDE.md` y de este plan) | — |
| E2-02 | Cuatro roles | E2-01 |
| E2-03 | Vínculo supervisor y supervisado | E2-02 |
| E2-04 | Escala de dificultad sin tope y etapas | E2-01 |
| E2-05 | Perfil de ritmo | E2-04 |
| E2-06 | Desbloqueo de juegos por nivel | E2-04 |
| E2-13 | Accesibilidad de colores | E2-06 |
| E2-12 | Puntaje parcial según qué tan cerca estuvo la respuesta | E2-01 |
| E2-08 | Meta diaria a elección, comodín y reparación de racha | E2-01 |
| E2-14 | Recordatorio a la hora en que cada persona suele jugar | E2-08 |
| E2-15 | Resumen de la semana contra la semana anterior | E2-01 |
| E2-16 | Logros por escalones | E2-08 |
| E2-17 | Feedback de una línea al terminar la sesión | E2-12 |
| E2-07 | Agente que propone sesiones, validado por el motor | E2-04, E2-05, E2-06, E2-12 |
| E2-09 | Misiones semanales, primero con reglas | E2-08 |
| E2-10 | Ranking semanal por ligas, opcional | E2-02, E2-08 |
| E2-18 | Grupos con meta común | E2-10 |
| E2-11 | Modificadores y formatos de nivel (espejo, contrarreloj, desafío de etapa) | E2-04 |
| E2-19 | Tiempo de respuesta con margen en los juegos sin tiempo para responder | E2-05, E2-12 |
| E2-21 | Biblioteca de juegos: jugar un juego puntual | E2-06 |
| E2-20 | Tres juegos nuevos: pares, buscar el símbolo, ¿igual al anterior? | E2-04, E2-06 |
| E2-22 | Nivel real por juego: cada juego sube y baja con sus rondas, el área toma el más bajo | E2-04, E2-11, E2-21 |
| E2-23 | Escala y contenido por perfil: curva y variantes propias del supervisado | E2-04, E2-02 |
| E2-24 | N-Back del catálogo con escala por perfil y curvas por tramos | E2-23 |

Orden propuesto, de arriba hacia abajo en la tabla: E2-01 → E2-02 → E2-03 → E2-04 → E2-05 → E2-06 → E2-13 → E2-12 → E2-08 → E2-14 → E2-15 → E2-16 → E2-17 → E2-07 → E2-09 → E2-10 → E2-18 → E2-11. La meta diaria, la racha y los recordatorios van antes del agente porque son lo que más hace volver a la gente en apps de este tipo (Duolingo, Elevate, Peak) y no dependen de la IA. E2-04 no depende de los roles, así que se puede adelantar si conviene.

**Fuera de alcance por ahora** (decidido con Wanda, 13/12/2026): puntajes comparados con otras personas, como percentiles; moneda virtual, tienda, cofres y accesorios de la mascota. La mascota se queda con las reacciones que ya tiene. Los juegos nuevos entran como filas de catálogo (regla 4) cuando el front tenga su componente.

### 11.3 Detalle por ticket

#### E2-02 Cuatro roles
Decidido con Wanda (12/12/2026): el supervisado no se arma la cuenta solo, siempre hay alguien detrás; y quien supervisa también entrena, con un cambio de perfil para separar bien las dos funciones.
- **Tipo de cuenta** (`users.role`): `ADMIN`, `USER` o `SUPERVISED`. Migración que amplía `ck_users_role` y la columna a `VARCHAR(20)`. Los usuarios existentes quedan como `USER`. `ADMIN` se sigue asignando a mano en la base.
- **Perfil supervisor.** Una cuenta `USER` (o `ADMIN`, para poder probarlo) puede activar el perfil supervisor (`users.supervisor_enabled`, con `POST /auth/profiles/supervisor`). No es una cuenta aparte: la misma persona entrena con su perfil común y acompaña con el perfil supervisor.
- **Perfil activo en el token.** El JWT lleva el perfil activo (`USER`, `SUPERVISOR`, `SUPERVISED` o `ADMIN`). `POST /auth/switch-profile` emite un token nuevo con el otro perfil y revoca el anterior, y el login devuelve los perfiles disponibles (`profiles`) para que el front muestre el selector. Las rutas de entrenamiento (todo salvo `/auth/**` y `/admin/**`) piden perfil `USER`, `SUPERVISED` o `ADMIN`; las de supervisión, perfil `SUPERVISOR` (llegan con E2-03). Renovar el token conserva el perfil activo.
- Implementado así: migración `V18__account_roles.sql`, error nuevo `403 PROFILE_NOT_AVAILABLE` al pedir un perfil que la cuenta no tiene.
- **Registro.** Acepta un `accountType` opcional: `USER` (por defecto) o `SUPERVISED`. Una cuenta supervisada la crea la persona con ayuda de quien la acompaña, en el mismo registro, y desde ahí invita a su supervisor (E2-03).
- `SecurityConfig` agrupa las rutas por perfil y los servicios vuelven a chequear el permiso (regla 6).
- `openapi.yaml`: el enum de perfil en `TokenResponse`, los perfiles disponibles, el campo nuevo del registro, activar el perfil supervisor y el cambio de perfil.
- Tests: cada perfil solo entra a sus rutas, cambio a un perfil no habilitado (403), token viejo después del cambio, usuarios existentes siguen igual.

#### E2-03 Vínculo supervisor y supervisado
- Tabla `supervision_links`: `id`, `supervisor_id`, `supervised_id`, `status` (`PENDING`, `ACTIVE`, `REVOKED`), `created_at`, `accepted_at`, `revoked_at`, `revoked_by`. Único activo por par.
- Flujo con código, "con permiso": el **supervisado** genera un código de invitación de un solo uso, con vencimiento (`mentia.supervision.invite-ttl`), que se guarda hasheado y se muestra una sola vez. Se lo pasa a quien lo va a supervisar, que lo ingresa desde su perfil supervisor. Como la invitación sale del supervisado, el código es su consentimiento. Cualquiera de los dos puede cortar el vínculo.
- Más adelante se puede sumar el camino inverso: que el supervisor cree la cuenta supervisada desde su panel. Se define en el detalle por tipo de usuario.
- Tope de supervisados por supervisor en `mentia.supervision.max-supervised` (3 por defecto, como el plan Premium de la web).
- Base de permisos: con el vínculo activo, el supervisor puede leer el resumen de progreso, la racha y los logros del supervisado. Nada más por ahora. Ajustes del supervisor sobre el supervisado (ritmo, duración, juegos) quedan para el detalle por tipo de usuario.
- Endpoints nuevos bajo `/api/v1/supervision`, primero en `openapi.yaml`.
- Tests: sin vínculo no se ve nada (404, no 403, para no revelar que la cuenta existe), código vencido o usado, tope alcanzado, corte de cualquiera de los dos lados.
- Se parte en dos PR: primero el vínculo (invitar, aceptar, listar y cortar) y después lo que el supervisor puede leer de cada supervisado.
- Implementado así (primer PR, migración `V19__supervision.sql`):
  - Las invitaciones van en una tabla aparte, `supervision_invites`, y `supervision_links` queda con `ACTIVE` y `REVOKED` (no hace falta `PENDING`). Un par tiene como mucho un vínculo activo (índice único parcial).
  - El código tiene 10 caracteres en dos grupos (`7KQ2M-X9PTD`), vence a las 48 h (`mentia.supervision.invite-ttl`) y se guarda con SHA-256: es aleatorio y hay que buscarlo por valor, así que no hace falta BCrypt. Generar uno nuevo anula el anterior.
  - Endpoints: `POST /supervision/invites` (supervisado), `POST /supervision/links` con el código (supervisor), `GET /supervision/supervised` (supervisor), `GET /supervision/supervisors` (supervisado) y `DELETE /supervision/links/{linkId}` (cualquiera de los dos). Cada lado ve el alias de la otra persona.
  - Errores nuevos: `400 INVALID_INVITE` (siempre el mismo mensaje), `409 LINK_EXISTS`, `409 SUPERVISION_LIMIT` y `404 LINK_NOT_FOUND`.
  - `SupervisionService.isActiveSupervisor(supervisorId, supervisedId)` es el punto que van a usar los módulos que muestren datos de un supervisado.
- Implementado así (segundo PR): `GET /supervision/supervised/{linkId}/summary`, solo perfil supervisor y con un vínculo activo propio (si no, `404 LINK_NOT_FOUND`). Devuelve el resumen de progreso (sesiones, días activos, racha y XP) y los logros del supervisado, usando `ProgressService` y `AchievementService`. El historial de sesiones y el detalle por área quedan para el detalle por tipo de usuario.

#### E2-04 Escala de dificultad sin tope y etapas
- Se saca el tope de `mentia.engine.level-max` (o pasa a un valor de seguridad alto y configurable). La base ya acepta niveles mayores a 10 (los `CHECK` de nivel solo piden `>= 1`), así que el tope está solo en la configuración y en las filas de `exercise_levels`.
- Los parámetros de cada juego se calculan a partir del nivel con una curva por ejercicio guardada como datos (por ejemplo, una columna `params_curve` jsonb con valor base, incremento y mínimo o máximo por parámetro). Las filas actuales de `exercise_levels` se mantienen para los niveles 1 a 10 mientras se migra, así nada cambia para quien ya juega.
- Tabla `stages`: número de etapa, nivel desde y hasta, nombre y clave visual. Cada 10 niveles cambia la etapa. Es solo de datos: sumar una etapa es una fila.
- El nivel visible es el nivel por área; el nivel de cuenta por XP sigue igual.
- Tests unitarios de la curva: niveles altos (por ejemplo 60), límites de cada parámetro y que los niveles 1 a 10 den lo mismo que hoy.
- Se parte en dos PR: primero la curva y los niveles sin tope, después las etapas con nombre y clave visual.
- Implementado así (primer PR, migración `V20__exercise_level_curves.sql`):
  - Tabla `exercise_level_curves` con una curva jsonb por ejercicio. Cada valor es `acotar(base + step × piso((nivel − 1) / every), min, max)`, con decimales opcionales. El formato está en la migración.
  - `CatalogService.level` usa la fila de `exercise_levels` si existe (sirve para ajustar un nivel a mano) y, si no, la curva. Las curvas reproducen exactamente los niveles 1 a 10 de V3 (hay un test que lo compara) y siguen de ahí en adelante.
  - Los límites de cada parámetro (por ejemplo, secuencias de hasta 14 o exposición mínima de 400 ms) son una **propuesta inicial a validar**. Cuando un parámetro llega a su límite, la dificultad sigue por los demás y, más adelante, por modificadores (E2-11).
  - `mentia.engine.level-max` pasa a 999, solo como límite de seguridad, y se suma `mentia.engine.stage-size: 10`. `GET /profile/performance` devuelve también la `stage` de cada área.
  - La tabla `stages` con nombre y clave visual queda para el segundo PR, cuando estén definidos los nombres.
- Implementado así (segundo PR, migración `V26__stages.sql`): Wanda pidió que las etapas tengan nombre (13/12/2026).
  - Tabla `stages` con número, nombre y clave visual. Los niveles de cada etapa salen de `mentia.engine.stage-size`, así no hay dos lugares que puedan contradecirse.
  - Propuesta de nombres, a aprobar: un viaje del pulpito desde la orilla hasta el fondo del mar. Orilla (1 a 10), Bahía, Arrecife, Mar abierto, Corriente, Profundidad, Fosa y Abismo (71 a 80). Después sigue "Abismo 2", "Abismo 3", etc., con la misma clave visual.
  - `GET /stages` lista las etapas con sus niveles y `GET /profile/performance` suma `stageName` y `stageKey` por área.

#### E2-05 Perfil de ritmo
- Tabla `pace_profiles`: `user_id`, `category_id`, `multiplier` (1,0 = ritmo de referencia), `updated_at`.
- Todos los tiempos del juego (exposición, tiempo límite, velocidad) se multiplican por el ritmo antes de mandarse en los `params` de la sesión.
- La evaluación inicial fija el ritmo de partida a partir del tiempo de respuesta. Después lo ajusta el motor (y, con E2-07, el agente) dentro de un rango.
- Rango por rol en `mentia.pace.*` (por ejemplo `min`, `max` y `step`), con valores por defecto para `USER` y `SUPERVISED`. Los valores finos del supervisado se definen en el detalle por tipo de usuario.
- Nivel y ritmo se mueven por separado: la regla de subir de nivel mira el tiempo contra el objetivo ya ajustado por el ritmo.
- Se parte en dos PR: primero guardar y aplicar el ritmo, después calibrarlo en la evaluación inicial y ajustarlo sesión a sesión con rangos por tipo de usuario.
- Implementado así (primer PR, migración `V21__pace_profiles.sql`):
  - `pace_profiles` vive en el módulo `performance` (`PaceService`) y la cuenta pura en `engine/PaceScaler`.
  - Convención: se escalan los parámetros cuyo nombre termina en `Ms`, la duración estimada y el tiempo objetivo. Cantidades y proporciones no cambian, así el ritmo no toca la dificultad del nivel. Un juego nuevo tiene que nombrar sus tiempos con `Ms` al final.
  - Se aplica en la generación de sesiones de entrenamiento. La evaluación inicial sigue en el ritmo de referencia, porque es la que lo va a calibrar.
  - `mentia.pace.*`: `default-multiplier: 1.0`, `min: 0.5` y `max: 3.0` como límites de seguridad. `GET /profile/performance` devuelve el `pace` de cada área.
- Implementado así (segundo PR, sin migración): calibración y ajuste.
  - Cada intento da un cociente `tiempo de respuesta / tiempo objetivo` (1 es justo el objetivo). Se usa la mediana por área, así un intento suelto no mueve el ritmo. La cuenta pura está en `engine/PaceCalibrator`; el motor de niveles usa los mismos cocientes.
  - Evaluación inicial: el ritmo del área es la mediana, con piso `initial-min` (1,0: nunca se arranca con menos tiempo que el de referencia) y acotado a `[min, max]`.
  - Después de cada sesión de entrenamiento: como los tiempos ya venían escalados, el ritmo observado es `ritmo actual × mediana`. El ritmo se acerca a ese valor en una fracción `rate` (0,5), con tope `max-step` (0,2) por sesión. No cambia si hay menos de `min-samples` (2) intentos con tiempo objetivo, si la mediana está a menos de `tolerance` (10 %) del objetivo, o si habría que acortar los tiempos y la precisión del área no llega a `speed-up-min-accuracy` (0,8).
  - El resultado de la sesión muestra `paceBefore` y `paceAfter` por área, para que el cambio sea trazable.
  - Límite actual: solo se calibra en juegos con tiempo objetivo (hoy Stroop, Odd one out y N-back). En las áreas sin ellos el ritmo queda en 1,0 hasta que esos juegos tengan tiempo objetivo o hasta E2-12, que mide cómo se responde y no solo cuánto se tarda.
  - Los rangos por tipo de usuario (`USER`, `SUPERVISED`) quedan para el detalle por tipo de usuario: por ahora todos usan el mismo rango.

#### E2-06 Desbloqueo de juegos por nivel
- Cada persona arranca con 1 juego por área. En el nivel 3 del área elige 1 de 2 juegos nuevos; en el 6 se le habilita el que no eligió y se le ofrecen 2 más; después, cada 5 niveles, otro juego, modificador o tema.
- Datos: `unlock_rules` (área, nivel, tipo de desbloqueo, grupo de elección, ejercicios candidatos) y `user_unlocks` (`user_id`, `exercise_id`, `unlocked_at`, `source`: `START`, `LEVEL`, `CHOICE`, `MANUAL`). El orden y los umbrales se cambian con filas.
- La generación de sesión solo elige entre juegos desbloqueados. Un juego recién desbloqueado se marca como nuevo y tiene más peso en las sesiones siguientes.
- Usuarios existentes: al migrar se les desbloquean los juegos que ya jugaron, para no quitarles nada.
- El supervisado desbloquea por sesiones completadas y no por desempeño, y el supervisor puede desbloquear a mano (`MANUAL`). Eso se implementa con el detalle por tipo de usuario; la tabla ya lo contempla.
- **Probar una vez.** Cada juego bloqueado se puede jugar una vez antes de desbloquearlo, para dar ganas de llegar a él. Esa partida no mueve el nivel ni suma al desbloqueo. Se registra en `user_unlocks` con `source = TRIAL` o en una tabla aparte, a definir al implementarlo.
- Endpoints para ver los desbloqueos, elegir entre 2 y pedir la prueba, primero en `openapi.yaml`.
- Implementado así (primer PR, migración `V22__game_unlocks.sql`):
  - `unlock_rules`: una fila por juego con `min_level` del área (y `choice_group`, que se usa en la segunda parte). Un juego sin fila está abierto para todos, así un juego nuevo no queda trabado por olvidarse la regla.
  - Reglas sembradas, con los 6 juegos activos de hoy: un juego de arranque por área (Elemento diferente, Reconocimiento visual, Secuencia inversa) y el otro en el nivel 3 (Color y palabra, Cuadrícula, N-back). Color y palabra no va de arranque porque depende del color (E2-13).
  - `user_unlocks` con `source` `START`, `LEVEL`, `CHOICE`, `MANUAL` o `HISTORY` (los juegos que alguien ya había jugado antes de la migración, para no quitarle nada).
  - Los desbloqueos se ponen al día cada vez que se generan sesiones o se consulta `GET /unlocks`, en `gamification/UnlockService`. La sesión los pide por la interfaz `session/PlayableExercisesQuery`, sin depender de gamificación.
  - La evaluación inicial no cambia: usa los mismos juegos para todos, para que sea comparable.
  - Como al arrancar hay un solo juego por área, el armado de sesión ahora permite repetir un juego (con otra semilla y otro contenido), solo después de usar todos los de su área y hasta `mentia.engine.selection.max-per-exercise` (3) veces por sesión. Antes nunca se repetía.
  - Quedan para después: elegir 1 de 2 (`choice_group`) y marcar el juego nuevo con más peso. Elegir entre dos necesita más juegos por área que los de hoy.
- Implementado así (segundo PR, migración `V23__trial_sessions.sql`): probar una vez.
  - Nuevo tipo de sesión `TRIAL`: un solo ítem del juego bloqueado, en el nivel en el que se desbloquea y con el ritmo del área. Se juega con los endpoints de sesiones de siempre. `POST /unlocks/{exerciseCode}/trial` la crea (o retoma la abierta del mismo juego).
  - Al completarla no cambian nivel, progreso ni ritmo, y no suma XP, logros ni racha (gamificación y progreso ignoran `TRIAL`). No hace falta tabla nueva: la prueba se gasta al completar una sesión `TRIAL` con ese juego. Abandonarla no la gasta.
  - `GET /unlocks` suma `trialAvailable` por juego. Errores: `GAME_NOT_FOUND` (404), `GAME_ALREADY_UNLOCKED` y `TRIAL_USED` (409).

#### E2-13 Accesibilidad de colores
Pedido de Wanda (13/12/2026): quien no distingue bien algunos colores tiene que poder jugar en igualdad de condiciones.
- En el perfil de entrenamiento, una preferencia de colores: `colorPalette` (`DEFAULT`, `RED_GREEN_SAFE`, `BLUE_YELLOW_SAFE` o `HIGH_CONTRAST`) y `hideColorGames` (sí o no). Se guarda como una preferencia de juego, sin ningún dato de salud ni la palabra "daltonismo" en el modelo (regla 1).
- Cada ejercicio y cada variante indican si dependen del color (`color_dependent`) y, si es así, para qué paletas sirven. Es solo de datos (regla 4).
- Con `hideColorGames`, la sesión, los desbloqueos y la evaluación inicial no incluyen juegos que dependen del color, y se reemplazan por otro del área para que nadie quede trabado.
- Con una paleta elegida, se usan solo las variantes aptas para esa paleta. Hay que sembrar variantes con colores que se distingan bien en cada paleta (por ejemplo, para Color y palabra).
- El ranking no se ve afectado, porque mide constancia y XP y no qué juegos se jugaron.
- Implementado así (migración `V24__color_accessibility.sql`):
  - Perfil: `colorPalette` (`DEFAULT` por defecto) y `hideColorGames` en `GET` y `PUT /profile`. `ProfileService.colorPreferences` los da a los demás módulos.
  - `exercises.color_dependent`: hoy solo Color y palabra. `exercise_variants.palettes`: lista de paletas para las que sirve la variante; `NULL` es "no depende del color" y sirve para todas.
  - Variantes nuevas de Color y palabra, una por paleta (`colores-sin-rojo-verde`, `colores-sin-azul-amarillo`, `colores-alto-contraste`), basadas en la paleta Okabe-Ito. Son una propuesta: hay que validarlas con un simulador de visión de colores y con el front antes de publicarlas. Las 3 variantes de antes quedan para `DEFAULT`.
  - La selección de variantes (`VariantSelector`) filtra por paleta; si ninguna sirve, usa todas para no dejar a la persona sin juego. La evaluación usa la primera variante apta.
  - Con `hideColorGames`: la sesión, los desbloqueos (`GET /unlocks` ni lo lista) y la prueba no incluyen juegos de colores. En la evaluación inicial se repite otro juego del área para que todas tengan los mismos ítems.

#### E2-12 Puntaje parcial según qué tan cerca estuvo la respuesta
Pedido de Wanda (12/12/2026): el ajuste de nivel no tiene que mirar solo si la respuesta fue correcta o incorrecta, sino qué tan cerca estuvo. Con la secuencia `123456`, contestar `123856` (un solo elemento cambiado) está mucho más cerca que `231987`, y `123567` (se saltó un elemento) también está cerca, aunque casi todas las posiciones queden corridas.
- Hoy el cliente ya manda `accuracy` de 0 a 1, pero en Secuencia inversa se calcula por posición exacta: `123567` contra `123456` da 3/6, igual que errar la mitad. Eso castiga de más una sola omisión.
- Se define, por tipo de juego, una medida de cercanía documentada en `docs/contenido.md`. Para secuencias, distancia de edición (Levenshtein): `accuracy = 1 − distancia / largo`. Así `123856` da 0,83, `123567` da 0,67 y `231987` da 0,17.
- Además de la cercanía, el intento informa en `metrics` el tipo de error (por ejemplo `substitutions`, `omissions`, `insertions`, `transpositions`), para que el motor y el agente distingan "se confundió un número" de "perdió el orden".
- Lo calcula el front, que es quien genera los estímulos con el `seed` (sección 1). El back valida rangos y forma de `metrics` por tipo de juego y los usa en el motor (umbrales en `mentia.engine.*`) y, con E2-07, en el resumen que recibe el agente.
- `openapi.yaml`: documentar las claves de `metrics` por tipo de juego. Coordinar con el front antes de implementarlo.
- Implementado así (acordado con el front el 13/12/2026): distancia de Damerau-Levenshtein restringida (OSA), así un par de vecinos invertido cuenta 1, y `accuracy = max(0, 1 − distancia / largo esperado)`. El back no conoce la secuencia esperada (la genera el front con el `seed`), así que no la recalcula: controla que `accuracy` esté a ±`mentia.attempt.accuracy-tolerance` (0,01) de lo que dan las métricas. `length` y `correctPositions` siguen siendo válidas para no rechazar intentos del front anterior. Detalle y ejemplos en `docs/contenido.md`. El motor no cambia: ya usa `accuracy`, que ahora es parcial.

#### E2-07 Agente que propone sesiones
- Al completar una sesión, un listener arma un resumen sin datos personales (precisión, cercanía de las respuestas y tipo de error de E2-12, tiempos, nivel y ritmo por área, juegos desbloqueados, racha) y le pide al agente la próxima sesión. Corre fuera del request, nunca durante una sesión.
- La propuesta es un JSON con forma fija: juegos, cambio de nivel por área, ritmo, modificador y contenido. Se guarda como pendiente para la próxima sesión.
- `ProposalValidator` (en `engine/`) la revisa con límites en `mentia.engine.agent.*`: salto máximo de nivel por sesión, rango de ritmo del rol, solo juegos desbloqueados, duración pedida y lo que fije el supervisor. Lo que no pasa se descarta entero, no se corrige a medias.
- `POST /sessions` usa la propuesta válida si existe y no está vencida. Si no, el motor arma la sesión como hoy. El `rationale` dice si la sesión salió del agente o del motor.
- Nuevo propósito en `ai_usage` (por ejemplo `SESSION_PROPOSAL`). Usa los límites y el circuit breaker de IA-01. Con la IA apagada, todo funciona igual que en el MVP.
- Tests: propuesta válida usada, propuesta inválida descartada, IA apagada, IA caída o lenta, tope de gasto alcanzado.
- Decidido con Wanda (13/12/2026, doc de propuesta): un agente con dos perfiles (usuario común y supervisado, más cuidadoso), modo prueba de 1 día, salto máximo de 1 nivel por área, la sesión se ve igual que hoy (el agente solo aparece en el `rationale`), el supervisado también recibe sesiones del agente y las llamadas de IA por persona por día siguen en 5, compartidas con el feedback. Modificadores afuera por ahora: los sigue eligiendo el motor. Se parte en dos PR.
- **Parte 1 (motor).** Migración `V34__agent_proposals.sql`: una propuesta pendiente por persona, con el perfil, el nivel de cada área cuando se hizo y, al decidir, el estado (`USED`, `REJECTED`, `EXPIRED`, `TRIAL`) y el porqué. `ai/AgentProposalService` las guarda. `engine/ProposalValidator` las revisa con `mentia.engine.agent.*`: juegos permitidos hoy, hasta `max-per-exercise` repeticiones y `max-items`, salto de nivel de hasta `max-level-step` sin pasar la puerta del desafío de etapa; con el perfil `supervised`, subir pide 2 sesiones seguidas bien jugadas en el área y bajar 2 flojas, el ritmo cambia hasta 0,1 y nunca más rápido que `min-pace` (1,0) y trae como mucho 1 juego nuevo. Juegos o nivel inválidos descartan toda la propuesta; un ritmo inválido se ignora y un motivo inválido se reemplaza por un texto fijo. `session/AgentSessionPlanner` la usa al pedir la sesión: en modo prueba (primer día desde la primera propuesta), vieja (`max-age` 24 h), con otro perfil o con niveles cambiados, arma el motor. Si se usa, los ítems van en el orden propuesto y se cortan al tiempo pedido, y el ritmo aceptado queda como ritmo del área. El `rationale` suma `AGENT` (con el motivo) o `ENGINE` (había propuesta pero armó el motor). Al cerrar la sesión, un área jugada en otro nivel arranca con el progreso de entrada.
- **Parte 2 (IA).** `session/AgentProposalTrigger` escucha el cierre confirmado de cada sesión de entrenamiento (`AFTER_COMMIT`) y, en segundo plano, arma el resumen (`ai/AgentSummary`): por área nivel, progreso, ritmo, si está en la puerta del desafío y la precisión de sus últimas sesiones; por juego que se puede jugar hoy, si ya lo conoce, intentos, precisión y tiempo promedio de las últimas 5 sesiones, tiempo de referencia (objetivo del juego o tiempo típico de E2-19) y errores por tipo de E2-12; y los juegos de la última sesión. Sin IDs ni datos de la persona. `ai/SessionAgent` le pide la propuesta a la IA con el prompt del perfil (común: desafío y variedad; supervisado: calma, poco cambio, que salga bien) y un formato JSON fijo, con el propósito `SESSION_PROPOSAL` en `ai_usage`: cuenta en las 5 llamadas por persona por día, compartidas con el feedback. Si la IA está apagada, falla, se pasa del tope o responde algo ilegible, no hay propuesta y arma el motor. `mentia.engine.agent.ai-max-tokens` (600) limita la respuesta.

#### E2-08 y E2-09, E2-10, E2-11 y E2-14 a E2-18
Se detallan antes de empezar cada uno, a partir del paneo y de la comparación con apps parecidas (13/12/2026):
- **E2-08 Meta diaria y racha.** La persona elige la meta (suave, normal o intenso) y la racha cuenta si la cumple. Comodín de racha: se gana con 7 días seguidos, salva un día sin entrenar y se guardan hasta 2. Reparar la racha: si se cortó, se puede recuperar dentro de las 24 h siguientes entrenando el doble de la meta. Valores en `mentia.progress.*`.
  - Implementado así (migración `V25__daily_goals.sql`): metas `SOFT`, `NORMAL` e `INTENSE` = 1, 2 y 3 sesiones completadas por día (`mentia.progress.daily-goals`), `SOFT` por defecto. `PUT /progress/daily-goal` la cambia desde hoy; `daily_goals` guarda desde qué fecha rige cada una, así cambiar la meta no cambia los días ya contados.
  - La racha se calcula con la historia del último año en `progress/StreakCalculator` (función pura), sin estado guardado: un día cuenta si cumplió la meta de ese día; cada 7 días cumplidos se gana un comodín (hasta 2) que se usa solo cuando un día no se cumple; sin comodín, la racha se repara al día siguiente con el doble de la meta. Las "24 h" se cuentan como el día siguiente, en `mentia.progress.time-zone`.
  - `GET /progress/summary` suma `dailyGoal` (siempre), `streakFreezes` y `streakRepair` (racha que se puede recuperar hoy y cuántas sesiones faltan). Las sesiones de prueba (`TRIAL`) no cuentan.
  - El recordatorio de racha (NOTIF-01) ahora mira si se cumplió la meta de hoy, no solo si hubo una sesión.
  - Se reemplazó `mentia.progress.daily-goal-sessions`, que estaba en 0 (sin meta).
- **E2-14 Recordatorio a tu hora.** El aviso de racha (NOTIF-01) sale a la hora en que la persona suele entrenar, calculada con sus eventos de las últimas semanas. Sin historial, se usa la hora fija de hoy.
  - Implementado así (sin migración): el job corre cada hora (`reminder-cron: "0 0 * * * *"`) y avisa en la primera corrida a partir de la hora habitual de cada persona: la mediana de la hora local en que terminó sus sesiones de los últimos 28 días, si tiene al menos 3 (`mentia.notification.reminder.*`). Sin historia suficiente, a las 19 como antes. Sigue habiendo un aviso por suscripción por día como máximo, y solo si no cumplió la meta de hoy.
- **E2-15 Resumen semanal.** Compara la semana de la persona con su semana anterior (sesiones, minutos, precisión y nivel por área). Nunca con otras personas (regla 5). Implementado así: `GET /progress/weekly?week=` (cualquier día de la semana pedida; sin parámetro, la actual; no acepta semanas futuras). Semana de lunes a domingo en `mentia.progress.time-zone`, contando las sesiones completadas (sin `TRIAL`) por el día en que terminaron. Por semana: sesiones, minutos jugados (suma de tiempos de respuesta), días activos, días con la meta cumplida y precisión promedio. Por área: sesiones, precisión y nivel del último intento de la semana. Sin migración ni configuración nueva.
- **E2-16 Logros por escalones.** Bronce, plata y oro para racha, sesiones perfectas, juegos desbloqueados y metas cumplidas. Todo como filas en `achievements`, con un tipo de condición nuevo solo si hace falta. Implementado así: migración `V27__achievement_tiers.sql` con las columnas `family` y `tier` (`BRONZE`, `SILVER`, `GOLD`; null en los logros del MVP) y doce filas. Tipos de condición nuevos: `streak_days` (racha vigente; 3, 7 y 30), `perfect_sessions` (sesiones de entrenamiento con todos los intentos en precisión 1; 1, 5 y 20), `games_unlocked` (juegos con regla desbloqueados; 5, 6 y 7) y `goal_days_met` (días con la meta cumplida, seguidos o no, en el último año; 7, 30 y 100). La racha, las metas y las sesiones perfectas las da progreso a través de `gamification/TrainingRecordQuery`, para no leer tablas de otro módulo. `GET /achievements` suma `family` y `tier`.
- **E2-17 Feedback al terminar la sesión.** Una línea en lenguaje natural sobre la sesión, comparada solo con la propia persona (por ejemplo, "hoy respondiste más rápido en atención"). Usa la capa de IA de IA-01 con textos fijos de respaldo. No decide nada del entrenamiento. Implementado así: `session/FeedbackComposer` elige con reglas el dato más destacado (subió de nivel, respondió más rápido porque bajó el ritmo, acertó más que en su sesión anterior, sesión sin errores, un área se ajustó a un nivel más cómodo o un cierre genérico; la evaluación y la prueba de un juego tienen su texto) y lo dice con un texto fijo. `session/SessionFeedbackService` le pide a la IA (`AiPurpose.USER_FEEDBACK`, con la cuota de la persona) que lo diga con otras palabras, mandando solo ese texto. Si la IA está apagada, falla, tarda más de `ai-timeout` o devuelve algo que no pasa los chequeos (una sola línea, hasta `max-chars`, sin términos clínicos ni de comparación y sin números que no estén en el texto de las reglas), queda el texto de las reglas. El resultado de la sesión suma `feedback` con `text`, `kind` y `source` (`RULES` o `AI`). Configuración en `mentia.session.feedback.*`: `use-ai` (true), `ai-timeout` (3s), `max-chars` (140), `max-tokens` (120) y `accuracy-delta-min` (0.05).
- **E2-09 Misiones semanales.** Tres misiones cortas por semana, como "jugá 2 juegos de atención sin errores". Primero salen de un catálogo con reglas, como filas de datos. Más adelante el agente puede elegirlas, con validación del motor. Implementado así: migración `V28__weekly_missions.sql` con `mission_templates` (catálogo con condición JSON) y `user_missions` (asignadas por persona y semana, con `completed_at`). Tipos de condición: `sessions_completed`, `active_days`, `perfect_sessions` y `category_items` (juegos de un área con una precisión mínima). Siete misiones de arranque. Cada lunes, la primera vez que se piden o al completar una sesión, se eligen `mentia.missions.per-week` (3) con un orden que sale de un hash de la persona, la semana y el código, como máximo una por tipo. El progreso lo da progreso a través de `gamification/MissionActivityQuery`. `GET /missions` devuelve la semana con el avance de cada una. Por ahora no dan XP.
- **E2-10 Ranking semanal por ligas.** Ligas de unas 30 personas que suben o bajan cada semana, por constancia y XP de la semana. Es **opcional**: la persona puede no participar u ocultarlo cuando quiera. Solo para usuarios comunes. Decidido con Wanda (13/12/2026): hay tres rankings, por ligas, mundial y por grupo (E2-18). El de ligas y el mundial son opcionales; el de grupo siempre se ve para quien está en un grupo. Se parte en dos PR. Parte 1 implementada así: migración `V29__ranking_preferences.sql` (`global_visible`, `leagues_visible`), `GET` y `PUT /rankings/preferences` y `GET /rankings/global`, que ordena por XP de la semana (de `session_rewards`) con los días con actividad, muestra las primeras `mentia.leagues.global-top` (50) posiciones y la propia. Sin elección vale `mentia.leagues.default-visible` (true). Solo perfil `USER`; los supervisados y los admins no aparecen. Parte 2: ligas. Parte 2 implementada así: migración `V30__leagues.sql` con `leagues` (seis ligas como filas, con nombres del mar: Caracol, Estrella de mar, Caballito de mar, Tortuga, Delfín y Ballena), `user_leagues`, `league_groups` y `league_members`. Quien participa entra en un grupo de hasta `mentia.leagues.group-size` (30) personas de su liga la primera vez que suma XP en la semana o que mira su liga (se llena primero el grupo con más gente). Al empezar una semana nueva se aplica el resultado de la última: sube el `promote-share` (0.2) de arriba que sumó XP y baja el `demote-share` (0.2) de abajo; en la primera liga nadie baja y en la última nadie sube. `GET /rankings/league` muestra el grupo con la zona de cada posición (sube, se queda o baja) y el resultado de la semana anterior.
- **E2-18 Grupos con meta común.** Grupos de amigos con una meta colectiva ("entre todos, 50 sesiones esta semana") y su propio ranking dentro del grupo. Decidido con Wanda (13/12/2026): el ranking del grupo siempre se ve, porque si te sumaste a un grupo es para competir. Implementado así: migración `V31__friend_groups.sql` (`friend_groups` con nombre, meta semanal y código guardado con SHA-256; `friend_group_members` con quién lo creó). Se entra con un código que cualquiera del grupo puede renovar (el anterior deja de servir) y que se muestra una sola vez. La meta cuenta las sesiones con XP de todos en la semana; el ranking ordena por XP de la semana y muestra las sesiones. Quien no es del grupo recibe 404. Si sale quien lo creó, el grupo pasa a quien está hace más tiempo; si queda vacío, se borra. Topes en `mentia.groups.max-members` (20) y `max-groups-per-user` (3). Solo perfil `USER`. Endpoints bajo `/groups`.
- **E2-11 Modificadores y formatos de nivel.** Decidido con Wanda (13/12/2026): espejo desde el nivel 10; contrarreloj desde el 15, solo en los juegos de memoria que hoy no tienen tiempo para responder; desafío de etapa al llegar al último nivel de cada etapa; nada de modificadores para el supervisado; como máximo uno por sesión. Se parte en dos PR. Parte 1 implementada así: migración `V32__modifiers.sql` con la tabla `modifiers` (dos filas), `catalog/ModifierCatalog`, `engine/ModifierPicker` (con probabilidad `mentia.modifiers.session-chance`, 0.3, elige un par ítem y modificador posible) y el ítem recibe `modifier` y, con contrarreloj, `roundLimitMs` en `params`. El motivo de la sesión suma la entrada `MODIFIER`. Detalle para el front en `docs/contenido.md`. Parte 2, desafío de etapa: el último nivel de cada etapa (10, 20, 30...) no se pasa por puntos; el progreso queda en 100 (`engine/StageChallengeRules.gate`). Con el progreso en 100, la próxima sesión trae los juegos de esa área un nivel más arriba, marcados con `params.stageChallenge` (como mucho un área por sesión y sin otro modificador). Si la precisión promedio de esos ítems llega a `mentia.modifiers.stage-challenge.pass-accuracy` (0.80), el área pasa al primer nivel de la etapa siguiente y gana la insignia de la etapa que cerró (tabla `stage_badges`, migración `V33`); si no, sigue en el mismo nivel con `retry-progress` (75) y lo reintenta al volver a 100. El perfil de desempeño suma `challengeReady` y `stageBadges` por área, el resultado de la sesión suma `stageChallenge` por área y el feedback de una línea suma `STAGE_PASSED`. El supervisado nunca tiene desafío: sube de etapa como siempre. Se apaga con `mentia.modifiers.stage-challenge.enabled`.
- **E2-19 Tiempo en los juegos sin tiempo para responder.** Pedido de Wanda (15/12/2026) al probar la app: en reconocimiento visual, cuadrícula y las secuencias sin contrarreloj el tiempo se sigue midiendo (el front manda `responseTimeMs`: tiempo activo de la fase de respuesta, sin pausas) y se evalúa con margen. Como esos juegos no tienen tiempo objetivo, se compara con el tiempo típico de la misma persona: la mediana de sus últimos `mentia.engine.untimed.lookback` (20) intentos en ese juego y nivel, si tiene al menos `min-samples` (3). Si tarda más que ese tiempo × `tolerance` (1,5), una respuesta precisa suma `points-up-slow` en vez de `points-up`; la precisión baja resta igual que siempre. Los ítems con contrarreloj no entran (ya tienen su límite). El ritmo (E2-05) sigue saliendo solo de los juegos con tiempo objetivo. Se apaga con `mentia.engine.untimed.enabled`. El resumen que recibe el agente (E2-07 parte 2) incluye estos tiempos.
- **E2-21 Biblioteca de juegos.** Pedido de Wanda (15/12/2026): una biblioteca con cada juego, su área, su nivel y un botón para jugarlo. `GET /unlocks` suma `exerciseType` y `description` (la consigna) por juego; el nivel es el del área. `POST /sessions` acepta `exerciseCode`: la sesión trae solo ese juego (hasta `max-per-exercise` rondas), en el nivel del área y con su ritmo, y cuenta para XP, nivel y racha como cualquier sesión. Un juego bloqueado (o de color, si la persona los ocultó) responde 409 `GAME_LOCKED`; uno que no existe, 404 `GAME_NOT_FOUND`. Con un juego elegido no se usa la propuesta del agente (queda para la próxima).
- **E2-20 Juegos nuevos.** Pedido de Wanda (15/12/2026): más variedad. Primeros tres, de bajo riesgo porque reusan piezas visuales del front: `MEMORY_PAIRS`, `SYMBOL_SEARCH` y `SPEED_MATCH` (migración `V35__new_games.sql`, detalle en `docs/contenido.md`). Se desbloquean en el nivel 6 y quedaron apagados hasta que el front los tuvo; se encendieron el 16/12/2026 con `V37__activate_new_games.sql`. Los demás juegos del paneo siguen pendientes.
- **E2-22 Nivel real por juego.** Decidido por Wanda (16/12/2026) al ver la biblioteca: el nivel es de cada juego, no del área. Tabla `game_levels` (`V36`): nivel, progreso y rondas por persona y juego; la migración copia el nivel y el progreso del área a los juegos ya jugados, así nadie cambia de nivel. Un juego que todavía no se jugó arranca en el nivel de su área. Al cerrar una sesión el motor ajusta cada juego con sus propias rondas (mismas reglas, tiempos y puerta de etapa que antes por área) y el área toma el nivel **más bajo** de sus juegos activos ya jugados, con el progreso de ese juego: ese nivel es el que usan los desbloqueos (E2-06) y las etapas (E2-04). El score del área sigue siendo su media móvil y el ritmo (E2-05) sigue siendo por área. El desafío de etapa (E2-11) pasa a ser por juego (como mucho uno por sesión): el juego que pasa sube de etapa, y el área gana la insignia cuando pasa todos sus juegos. El paso de nivel que propone el agente (E2-07) es por área y se aplica al nivel de cada juego, sin pasar la puerta de etapa. `SessionResult.games` trae el antes y el después de cada juego; `GET /unlocks` suma `level` y `plays` por juego. La evaluación inicial pone todos los juegos jugados en el nivel de su área.
- **E2-23 Escala y contenido por perfil.** Pedido de Wanda (18/12/2026) con el catálogo de 9 juegos nuevos: el usuario común crece en velocidad, carga y abstracción; el supervisado, en precisión, reglas sin apuro y estímulos cotidianos. Es la base de esos juegos y no agrega ninguno. `exercise_level_curves` pasa a tener una curva por público (`audience` `GENERAL` o `SUPERVISED`, `V38`); las que ya existían quedan como `GENERAL`. El supervisado usa su curva si el juego la tiene, y si no la general, como hasta ahora (incluidas las filas de `exercise_levels`, que son del público general). `exercise_variants.audience` marca variantes propias de un público: si un juego las tiene, ese público juega solo con esas; si no, con las comunes (`audience` nulo). Lo usan la sesión del motor, la del agente, la de la biblioteca, la prueba de un juego bloqueado y la evaluación inicial. El ritmo (E2-05) se sigue aplicando encima de la curva. El nivel sigue siendo uno por juego: lo que cambia por público es qué significa cada nivel.
- **E2-24 N-Back del catálogo.** Primer juego del catálogo de Wanda (18/12/2026). Las curvas aceptan valores por tramos (`{"tiers": [{"from": 1, "value": …}]}`): un tramo puede ser una constante (número, texto o booleano, para reglas que se encienden en un nivel) o un valor con `base`/`step` contado desde el inicio del tramo. Tramos del catálogo: Inicial 1 a 5, Intermedio 6 a 12, Avanzado 13 en adelante. Usuario común: 2-Back (2,5 s a 1,8 s), 3-Back (2,5 s a 1,8 s) y 4-Back (2,2 s hacia 1,2 s); el 1-Back lo cubre «¿Igual al anterior?» y el Dual N-Back queda para después. Supervisado: 1-Back con objetos cotidianos a 4 s, 1-Back por categoría a 3,5 s y 2-Back con botón de ayuda a 3,5 s, sin tiempo objetivo. Parámetros nuevos `matchBy` (`item` o `category`) y `help`. Variantes del supervisado con `categories` y `names` (para la voz). Se borran las filas 1 a 10 del N-Back en `exercise_levels` (`V39`).

### 11.4 Configuración nueva

Todo valor nuevo va en `application.yml` con un default razonable y se documenta en el ticket que lo agrega. Bloques previstos: `mentia.supervision.*` (E2-03), `mentia.pace.*` (E2-05), `mentia.unlocks.*` si hace falta algo que no sea dato (E2-06), `mentia.engine.agent.*` (E2-07), `mentia.progress.*` para metas, comodines y reparación de racha (E2-08) y `mentia.leagues.*` (E2-10).

### 11.5 Preguntas abiertas

Se resuelven con Wanda antes del ticket que las necesita.

1. ¿Quién es el supervisado típico (adulto mayor, chico, alguien en rehabilitación)? Define el ritmo de base y el tono. Afecta a E2-05.
2. ¿El supervisado necesita un nombre visible para su supervisor? Hoy no se guarda ningún nombre (regla 1). Afecta a E2-03.
3. ¿Las áreas quedan como en la web (memoria, atención y foco, memoria de trabajo) o como en la base (memoria visual, atención, memoria de trabajo)?
4. ¿El ranking es por ligas, solo dentro de grupos o mundial? Afecta a E2-10.
5. ¿Qué juegos nuevos entran en la primera tanda?
