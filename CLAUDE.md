# MentIA — Backend

MentIA es una plataforma gamificada de entrenamiento cognitivo (memoria, atención y memoria de trabajo). El público principal son estudiantes universitarios y jóvenes profesionales de 18 a 30 años, y además hay un modo acompañante: un supervisor sigue, con permiso, a una o más personas supervisadas. Este repositorio contiene **solo el backend**.

El MVP (BACK-01 a BACK-21, IA-01 y NOTIF-01) está terminado. Ahora estamos en la **etapa 2, la nueva app** (tickets `E2-xx` de `docs/plan-backend.md`, sección 11): cuatro tipos de usuario, niveles sin tope con etapas, desbloqueo de juegos, ritmo de juego separado del nivel y un agente de IA que propone las sesiones con el motor de reglas como respaldo.

Documentos que mandan, en este orden:

1. Este archivo: reglas y convenciones.
2. `docs/plan-backend.md`: orden de implementación, modelo de datos y detalle por ticket.
3. `openapi.yaml`: contrato de la API. Si el código y el contrato difieren, se corrige uno de los dos en el mismo PR. Nunca se deja la diferencia.

## Stack

- Java 21, Spring Boot 3.x, Maven (`./mvnw`)
- Spring Web, Spring Data JPA, Bean Validation, Spring Security
- PostgreSQL 16 + Flyway (migraciones en `src/main/resources/db/migration`)
- Auth: JWT (jjwt) + BCrypt
- Tests: JUnit 5, Mockito, MockMvc, Testcontainers (PostgreSQL)
- Paquete base: `com.mentia`

## Estructura de paquetes

Organizado por funcionalidad, no por capa técnica.

```
com.mentia
├── common/        # manejo de errores (ProblemDetail), config, Clock, utilidades
├── security/      # JWT, filtro, SecurityConfig
├── auth/          # registro, login, logout, recuperación, roles (BACK-01, 03, 03B, E2-02)
├── supervision/   # vínculo supervisor y supervisado        (E2-03)
├── profile/       # perfil de entrenamiento                 (BACK-02)
├── catalog/       # categorías, ejercicios, variantes       (BACK-04, 05, 06, 20)
├── performance/   # evaluación inicial y perfil desempeño   (BACK-07, 08)
├── engine/        # motor adaptativo, rotación, ritmo y validación de propuestas (BACK-10, 11, E2-05, E2-07)
├── session/       # generación y ciclo de vida de sesiones  (BACK-09, 13)
├── attempt/       # registro de intentos                    (BACK-12)
├── progress/      # historial y progreso                    (BACK-14)
├── gamification/  # XP, niveles, logros, desbloqueos, metas (BACK-18, 19, E2-06, E2-08)
├── metrics/       # eventos y vistas de métricas del MVP    (BACK-21)
├── ai/            # cliente de IA, límites de costo, circuit breaker, agente (IA-01, E2-07)
├── notification/  # recordatorios de racha por web push (NOTIF-01)
└── episodic/      # Post-MVP, no implementar todavía        (BACK-15, 16, 17)
```

Cada módulo tiene `XController`, `XService`, `XRepository`, `domain/` (entidades JPA) y `dto/` (records). Los módulos se comunican por servicios o por eventos de Spring (`ApplicationEventPublisher`), nunca accediendo a los repositorios de otro módulo.

## Reglas de negocio no negociables

1. **Seudonimización.** Solo se guardan: username, hash de contraseña, UUID interno aleatorio, rango etario y datos de configuración del entrenamiento. Nunca se pide ni se guarda nombre real, apellido, DNI, teléfono, email, dirección, ubicación, fecha exacta de nacimiento ni información médica. Las preferencias de accesibilidad (por ejemplo, la paleta de colores) se guardan como preferencias de juego, nunca como un dato de salud. Esto vale también para el supervisado y el supervisor: el vínculo entre los dos no habilita a pedir más datos. Si hace falta un nombre visible del supervisado para su supervisor, se decide con Wanda antes de agregarlo. Jackson debe rechazar propiedades desconocidas (`spring.jackson.deserialization.fail-on-unknown-properties=true`).
2. **Nada clínico.** Los scores representan desempeño dentro de MentIA, no mediciones de capacidades cognitivas. Está prohibido en código, nombres de campos, mensajes y seeds usar términos como "diagnóstico", "capacidad de memoria", "mejora cognitiva" o "déficit". Nombres como `performance_score` y `training_level` están bien.
3. **El agente propone, el motor decide.** El agente de IA (paquete `ai/`) puede proponer la próxima sesión de una persona: qué juegos, cuánto sube o baja la dificultad, el ritmo, el modificador y el contenido nuevo. El motor de reglas (paquete `engine/`) valida cada propuesta antes de usarla: salto máximo de dificultad, rango de ritmo, juegos desbloqueados, límites del rol y lo que fijó el supervisor. Si la propuesta no pasa la validación, o el agente falla, tarda o se pasa del tope de gasto, el motor arma la sesión con sus propias reglas, como en el MVP. Además:
   - La IA se llama solo **entre** sesiones, nunca en medio de una sesión de entrenamiento.
   - Toda decisión es trazable: el `rationale` de la sesión dice si salió del agente o del motor, y por qué.
   - El motor tiene que poder funcionar solo, con la IA apagada (`mentia.ai.enabled=false`).
   - Los umbrales y pesos del motor viven en `application.yml` bajo `mentia.engine.*` y los límites de la IA bajo `mentia.ai.*`. Nunca se hardcodean y están documentados en `docs/plan-backend.md`.
   - La IA también puede generar contenido por lotes y feedback en lenguaje natural (IA-01), siempre con fallback.
4. **Extensible por datos.** Agregar categorías, ejercicios, variantes, etapas, modificadores o reglas de desbloqueo se hace con filas (migración o seed), sin cambiar la arquitectura. Los niveles no tienen tope: los parámetros de un juego se calculan a partir de la dificultad, en vez de salir de una tabla con un número fijo de filas.
5. **Nada de comparar desempeño entre personas.** Los scores y niveles por área se comparan solo con la misma persona. La única comparación permitida es el ranking semanal de usuarios comunes (E2-10 y E2-18): mide constancia y XP de la semana, nunca nivel ni score, y es opcional. No se muestran percentiles ni puntajes comparados con otras personas. El usuario supervisado nunca entra en un ranking ni en una comparación. El admin ve solo agregados, sin poder identificar a una persona.
6. **Roles y permisos.** Hay cuatro tipos de usuario: `ADMIN`, `USER` (usuario común), `SUPERVISOR` y `SUPERVISED`. El supervisor no es una cuenta aparte: es un perfil que una cuenta `USER` activa, y la persona cambia entre "entrenar" y "supervisar". El token lleva el perfil activo y cada perfil usa solo sus funciones. Un supervisor solo ve datos de un supervisado mientras el vínculo entre los dos esté activo, y solo lo que ese vínculo permite. El vínculo lo inicia el supervisado (o quien lo acompaña) con un código de invitación, y cualquiera de los dos lo puede cortar. Sin vínculo activo, un supervisor no ve nada de esa persona. Los permisos se chequean en la capa de servicio, no solo en `SecurityConfig`.
7. **Secretos.** Contraseñas, códigos de recuperación y códigos de vínculo se guardan siempre hasheados. Nunca van a logs ni a respuestas, salvo el código de recuperación y el de vínculo, que se muestran una sola vez a quien los genera. El secreto del JWT viene de la variable de entorno `MENTIA_JWT_SECRET` y la key del proveedor de IA de `MENTIA_AI_API_KEY` y la clave privada de push de `MENTIA_PUSH_PRIVATE_KEY`; ninguna se commitea, se loguea ni se incluye en un `toString`. Al proveedor de IA solo se le mandan parámetros del ejercicio, nunca IDs ni datos de usuario, y no se loguean prompts completos.

## Convenciones

- Código e identificadores en inglés. Mensajes al usuario, documentación y commits en español (es-AR).
- API bajo `/api/v1`. IDs UUID. Fechas en UTC (`Instant`).
- Errores con `ProblemDetail` (RFC 7807) y un campo `code` estable (ver `openapi.yaml`).
- Los controllers solo usan DTOs (records), nunca entidades. Las transacciones van en la capa de servicio.
- Validación con Jakarta Validation en los DTOs de entrada.
- Migraciones Flyway `V{n}__descripcion.sql`. Una migración ya aplicada no se edita: se crea otra.
- Todo ticket incluye tests. La lógica pura (motor, rotación, XP) se testea con tests unitarios. Los endpoints se testean con MockMvc + Testcontainers.

## Flujo de trabajo por ticket

Todo cambio pasa por la revisión de Wanda. Va en un PR chico contra `dev` y nadie lo mergea sin su aprobación explícita. Un PR toca un solo ticket, y si el ticket es grande se parte en varios PR.

1. Leer el ticket (clave `SCRUM-xx`, o el ID `E2-xx` del plan si todavía no tiene clave en Jira) y la sección correspondiente de `docs/plan-backend.md`. Respetar el orden y las dependencias del plan.
2. Crear la rama `feature/SCRUM-xx-descripcion-corta` (o `feature/E2-xx-descripcion-corta`) desde `dev`.
3. Implementar: migración, entidades, servicio, controller, tests. Los endpoints deben coincidir con `openapi.yaml`.
4. Correr `./mvnw verify`. Tiene que pasar completo.
5. Commits con formato `feat(auth): registro de usuario [SCRUM-14]`.
6. Abrir el PR contra `dev` y esperar la revisión.
7. Pasar el ticket a "En curso" al empezar y a "Listo" al terminar, solo cuando hay trabajo real. No se cambian estados para aparentar avance.

## Comandos

```bash
docker compose up -d db      # PostgreSQL local
./mvnw spring-boot:run       # levantar la API en localhost:8080
./mvnw test                  # tests
./mvnw verify                # tests + chequeos
```

## Qué no hacer

- No agregar endpoints que no estén en `openapi.yaml` sin actualizarlo.
- No pedir ni guardar datos personales extra "por las dudas".
- No implementar nada de `episodic/` (Post-MVP) hasta que el alcance se confirme.
- No adelantar el detalle fino de cada tipo de usuario (pantallas, ritmos y ayudas propias del supervisado, permisos granulares del supervisor): por ahora va solo la base general. Se define con Wanda más adelante.
- No implementar ranking, ligas, grupos ni misiones antes de su ticket.
- No dejar que la IA asigne una sesión sin pasar por la validación del motor.
- No commitear a `main` ni a `dev` directamente, ni mergear sin la aprobación de Wanda.
- No hardcodear umbrales del motor ni secretos.
