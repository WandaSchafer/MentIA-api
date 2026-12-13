-- E2-05: ritmo de juego por persona y área, separado del nivel.
--  * multiplier multiplica todos los tiempos del juego: 1.00 es el ritmo de referencia, más de 1 da más tiempo y
--    menos de 1, menos. Sin fila se usa mentia.pace.default-multiplier.
--  * El nivel y el ritmo se mueven por separado: se puede subir de nivel jugando lento.

CREATE TABLE pace_profiles (
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category_id UUID         NOT NULL REFERENCES categories (id),
    multiplier  NUMERIC(4,2) NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, category_id),
    CONSTRAINT ck_pace_profiles_multiplier CHECK (multiplier > 0 AND multiplier <= 10)
);
