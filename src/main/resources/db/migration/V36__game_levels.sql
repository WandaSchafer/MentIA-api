-- E2-22: nivel real por juego. Cada juego tiene su propio nivel y progreso, que suben y bajan solo con sus rondas.
-- El nivel del área (performance_profiles.level) pasa a ser el más bajo de los juegos jugados del área, y es el que
-- usan los desbloqueos y las etapas. Un juego sin fila todavía no se jugó: arranca en el nivel del área.
CREATE TABLE game_levels (
    user_id        UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    exercise_id    UUID        NOT NULL REFERENCES exercises (id),
    category_id    UUID        NOT NULL REFERENCES categories (id),
    level          SMALLINT    NOT NULL,
    level_progress SMALLINT    NOT NULL,
    plays          INTEGER     NOT NULL DEFAULT 0,
    updated_at     TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, exercise_id),
    CONSTRAINT ck_game_levels_level CHECK (level >= 1),
    CONSTRAINT ck_game_levels_progress CHECK (level_progress BETWEEN 0 AND 100),
    CONSTRAINT ck_game_levels_plays CHECK (plays >= 0)
);

CREATE INDEX ix_game_levels_user_category ON game_levels (user_id, category_id);

-- Los juegos que ya se jugaron arrancan con el nivel y el progreso que hoy tiene su área, así nadie cambia de nivel
-- con la migración. Las rondas cuentan los intentos de evaluación y entrenamiento (las pruebas no cuentan).
INSERT INTO game_levels (user_id, exercise_id, category_id, level, level_progress, plays, updated_at)
SELECT a.user_id, a.exercise_id, a.category_id, p.level, p.level_progress, COUNT(*), MAX(a.created_at)
FROM attempts a
JOIN training_sessions s ON s.id = a.session_id
JOIN performance_profiles p ON p.user_id = a.user_id AND p.category_id = a.category_id
WHERE s.type IN ('INITIAL_ASSESSMENT', 'TRAINING')
GROUP BY a.user_id, a.exercise_id, a.category_id, p.level, p.level_progress;
