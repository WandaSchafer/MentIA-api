# MentIA-api

Backend del MVP de MentIA (Java 21, Spring Boot 3, PostgreSQL 16). Las reglas están en [CLAUDE.md](CLAUDE.md), el plan en [docs/plan-backend.md](docs/plan-backend.md) y el contrato en [openapi.yaml](openapi.yaml).

## Requisitos

- JDK 21
- Docker (base local y tests con Testcontainers)

## Variables de entorno

Copiar `.env.example` a `.env` y completar. `docker compose` lee `.env` solo; para la API exportar las mismas variables en la terminal o en la configuración de ejecución del IDE.

| Variable | Uso | Default |
|---|---|---|
| `MENTIA_DB_PASSWORD` | Contraseña de PostgreSQL | obligatoria |
| `MENTIA_DB_USER` | Usuario de PostgreSQL | `mentia` |
| `MENTIA_DB_NAME` | Nombre de la base (docker compose) | `mentia` |
| `MENTIA_DB_URL` | URL JDBC | `jdbc:postgresql://localhost:5432/mentia` |
| `MENTIA_JWT_SECRET` | Secreto HS256 del JWT (mínimo 32 caracteres) | obligatoria |
| `MENTIA_JWT_TTL` | Vigencia de cada token; el front renueva sesiones vigentes al usar la app | `30d` |
| `MENTIA_AI_ENABLED` | Activa la capa de IA | `false` |
| `MENTIA_AI_PROVIDER` | `openai` o `anthropic` | `openai` |
| `MENTIA_AI_API_KEY` | Key del proveedor elegido (OpenAI empieza con `sk-proj-` o `sk-`, Anthropic con `sk-ant-`). Solo la lee el backend | opcional (vacía = IA deshabilitada) |

Las variables de IA tienen que estar en el entorno de la terminal (o en la run configuration del IDE) desde donde corrés `./mvnw`: docker compose solo levanta la base y `./mvnw` no lee `.env`. Sin key, la IA queda apagada y la API funciona igual. La key nunca se commitea; usá keys distintas para dev y prod, con tope de gasto en la consola del proveedor.

Para probar la key con una llamada real (cuesta una fracción de centavo), con Docker abierto:

```powershell
$env:MENTIA_AI_API_KEY = "tu-key"
$env:MENTIA_AI_SMOKE = "true"
./mvnw test "-Dtest=AiProviderSmokeTest"
```

## Cómo levantar

```bash
docker compose up -d db      # PostgreSQL local
./mvnw spring-boot:run       # API en localhost:8080 (perfil dev)
./mvnw test                  # tests
./mvnw verify                # tests + chequeos
```

Los tests de integración usan Testcontainers, así que necesitan Docker corriendo. No necesitan `.env`.
**Sin Docker se saltean** (aparecen como `Skipped`) en lugar de fallar: un `verify` en verde sin Docker no valida
la integración con la base, así que antes de mergear hay que correrlo en una máquina con Docker.

Los tests que validan contra el contrato usan `Contract.matchesContract()`, que chequea request y response contra `openapi.yaml`.

## Publicar

La API se publica en Railway con el `Dockerfile` del repo (perfil `prod`, puerto de `PORT`) y la UI en Vercel. Pasos, variables y cómo crear la primera cuenta admin: [docs/despliegue.md](docs/despliegue.md).

## Tipos de cuenta y perfiles

Al registrarse se elige el tipo de cuenta: `USER` (por defecto) o `SUPERVISED`. Una cuenta `USER` (o `ADMIN`) puede sumar el perfil supervisor con `POST /api/v1/auth/profiles/supervisor` y cambiar entre entrenar y supervisar con `POST /api/v1/auth/switch-profile`, que emite un token con el perfil nuevo y revoca el anterior. Con el perfil `SUPERVISOR` no se entrena: los endpoints de entrenamiento responden 403.

## Usuarios admin (debug)

El rol `ADMIN` habilita herramientas de debug, como `POST /api/v1/assessment/skip` (saltear la evaluación inicial). Se asigna a mano en la base:

```sql
UPDATE users SET role = 'ADMIN' WHERE username = 'mi_usuario';
```

El perfil activo viaja en el JWT. Cada login arranca con el tipo de cuenta, y renovar el acceso conserva el perfil activo. `POST /auth/login` y `POST /auth/refresh` devuelven el `role` (perfil activo) y los `profiles` disponibles para que el front muestre u oculte herramientas y el selector de perfil; los permisos igual los controla el servidor.

El acceso tiene 30 días de vigencia por defecto, configurable con `MENTIA_JWT_TTL`. El front conserva la sesión en el dispositivo y la renueva mientras se usa la app. `POST /api/v1/auth/refresh` requiere un token vigente y no revocado, emite uno nuevo y revoca el anterior. Un token vencido requiere ingresar nuevamente. Las suscripciones de notificaciones no dependen de la vigencia del JWT; el cierre manual de sesión las desvincula desde el front.
