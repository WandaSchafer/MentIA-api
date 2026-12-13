-- E2-11 parte 2: desafío de etapa. El último nivel de cada etapa se pasa con un desafío; al pasarlo, el área cambia
-- de etapa y la persona gana la insignia de la etapa que cerró en esa área. Una fila por insignia.
CREATE TABLE stage_badges (
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category_id  UUID        NOT NULL REFERENCES categories (id),
    stage_number INTEGER     NOT NULL,
    earned_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, category_id, stage_number),
    CONSTRAINT ck_stage_badges_stage CHECK (stage_number >= 1)
);
