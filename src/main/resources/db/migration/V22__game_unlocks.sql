-- E2-06: desbloqueo de juegos por nivel del área.
-- Una fila por juego: se desbloquea al llegar a min_level en su área. Un juego sin fila está abierto para todos,
-- así un juego nuevo no queda trabado por olvidarse la regla. choice_group queda para la segunda parte de E2-06
-- (elegir 1 de 2): en esta versión solo se usan reglas sin grupo.
CREATE TABLE unlock_rules (
    exercise_id  UUID        PRIMARY KEY REFERENCES exercises (id),
    min_level    INTEGER     NOT NULL,
    choice_group VARCHAR(40),
    CONSTRAINT ck_unlock_rules_min_level CHECK (min_level >= 1)
);

-- source: START (juego de arranque), LEVEL (llegó al nivel), CHOICE (lo eligió), MANUAL (lo habilitó el supervisor),
-- HISTORY (ya lo había jugado antes de que existieran los desbloqueos).
CREATE TABLE user_unlocks (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    exercise_id UUID        NOT NULL REFERENCES exercises (id),
    source      VARCHAR(20) NOT NULL,
    unlocked_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, exercise_id),
    CONSTRAINT ck_user_unlocks_source CHECK (source IN ('START', 'LEVEL', 'CHOICE', 'MANUAL', 'HISTORY'))
);

-- Un juego de arranque por área y el segundo en el nivel 3. Los juegos de color (Color y palabra) no van de arranque
-- (ver E2-13).
INSERT INTO unlock_rules (exercise_id, min_level)
SELECT e.id, v.min_level
FROM (VALUES
    ('ODD_ONE_OUT', 1),
    ('STROOP', 3),
    ('VISUAL_RECOGNITION', 1),
    ('SPATIAL_GRID', 3),
    ('REVERSE_SEQUENCE', 1),
    ('N_BACK', 3),
    ('AUDITORY_SEQUENCE', 1)
) AS v(code, min_level)
JOIN exercises e ON e.code = v.code;

-- A nadie se le quita un juego que ya jugó.
INSERT INTO user_unlocks (user_id, exercise_id, source, unlocked_at)
SELECT a.user_id, a.exercise_id, 'HISTORY', min(a.created_at)
FROM attempts a
GROUP BY a.user_id, a.exercise_id;
