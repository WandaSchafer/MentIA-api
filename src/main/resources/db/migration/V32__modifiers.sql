-- E2-11 parte 1: modificadores de nivel. Cambian cómo se juega una ronda sin tocar sus parámetros de dificultad.
-- Son dato: sumar uno es una fila (más el componente en el front). El motor elige como máximo uno por sesión, nunca
-- para el supervisado. Decidido con Wanda (13/12/2026): espejo desde el nivel 10 y contrarreloj desde el 15, este
-- último solo en los juegos de memoria que hoy no tienen tiempo para responder.

CREATE TABLE modifiers (
    code           VARCHAR(30) PRIMARY KEY,
    name           VARCHAR(40) NOT NULL,
    description    TEXT        NOT NULL,
    min_level      SMALLINT    NOT NULL,
    exercise_codes JSONB       NOT NULL,
    params         JSONB       NOT NULL DEFAULT '{}'::jsonb,
    active         BOOLEAN     NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_modifiers_min_level CHECK (min_level >= 1)
);

INSERT INTO modifiers (code, name, description, min_level, exercise_codes, params) VALUES
    ('MIRROR', 'Espejo', 'La ronda se responde al revés: la secuencia en el orden contrario o la grilla reflejada.',
     10, '["REVERSE_SEQUENCE", "AUDITORY_SEQUENCE", "SPATIAL_GRID"]', '{}'),
    ('COUNTDOWN', 'Contrarreloj', 'Hay un tiempo límite para responder toda la ronda.',
     15, '["VISUAL_RECOGNITION", "SPATIAL_GRID", "REVERSE_SEQUENCE", "AUDITORY_SEQUENCE"]',
     '{"roundLimitFactor": 0.6, "minRoundLimitMs": 8000}');
