-- E2-09: misiones semanales con reglas. El catálogo es dato: sumar una misión es una fila con una condición de un
-- tipo conocido (sessions_completed, active_days, perfect_sessions, category_items). Cada semana (lunes a domingo)
-- se asignan algunas a cada persona y quedan fijas hasta el domingo.

CREATE TABLE mission_templates (
    code        VARCHAR(40) PRIMARY KEY,
    title       VARCHAR(80) NOT NULL,
    description TEXT        NOT NULL,
    condition   JSONB       NOT NULL,
    position    SMALLINT    NOT NULL,
    active      BOOLEAN     NOT NULL DEFAULT TRUE
);

CREATE TABLE user_missions (
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    week_start   DATE        NOT NULL,
    mission_code VARCHAR(40) NOT NULL REFERENCES mission_templates (code),
    assigned_at  TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    PRIMARY KEY (user_id, week_start, mission_code)
);

INSERT INTO mission_templates (code, title, description, condition, position) VALUES
    ('SESSIONS_3', 'Tres sesiones', 'Completá 3 sesiones esta semana.',
     '{"type": "sessions_completed", "min": 3}', 1),
    ('SESSIONS_5', 'Cinco sesiones', 'Completá 5 sesiones esta semana.',
     '{"type": "sessions_completed", "min": 5}', 2),
    ('ACTIVE_DAYS_3', 'Tres días', 'Entrená 3 días distintos esta semana.',
     '{"type": "active_days", "min": 3}', 3),
    ('PERFECT_1', 'Sin errores', 'Terminá una sesión sin errores.',
     '{"type": "perfect_sessions", "min": 1}', 4),
    ('ATENCION_PERFECT_2', 'Atención fina', 'Jugá 2 juegos de atención sin errores.',
     '{"type": "category_items", "category": "ATENCION", "min": 2, "minAccuracy": 1.0}', 5),
    ('MEMORIA_VISUAL_PERFECT_2', 'Ojo atento', 'Jugá 2 juegos de memoria visual sin errores.',
     '{"type": "category_items", "category": "MEMORIA_VISUAL", "min": 2, "minAccuracy": 1.0}', 6),
    ('MEMORIA_TRABAJO_PERFECT_2', 'Cabeza en orden', 'Jugá 2 juegos de memoria de trabajo sin errores.',
     '{"type": "category_items", "category": "MEMORIA_TRABAJO", "min": 2, "minAccuracy": 1.0}', 7);
