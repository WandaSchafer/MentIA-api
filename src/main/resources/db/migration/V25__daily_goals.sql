-- E2-08: meta diaria elegida por cada persona. Se guarda con la fecha desde la que rige, así cambiar la meta no
-- cambia cómo se contaron los días anteriores de la racha.
CREATE TABLE daily_goals (
    user_id        UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    effective_from DATE        NOT NULL,
    goal           VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, effective_from),
    CONSTRAINT ck_daily_goals_goal CHECK (goal IN ('SOFT', 'NORMAL', 'INTENSE'))
);
