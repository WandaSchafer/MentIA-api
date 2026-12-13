-- E2-10 parte 2: ligas semanales. Cada semana las personas que participan quedan en un grupo de hasta
-- mentia.leagues.group-size de su misma liga; al cerrar la semana, las primeras suben y las últimas bajan, por XP
-- de la semana (nunca por nivel ni score). Las ligas son dato: sumar una es una fila.

CREATE TABLE leagues (
    tier       SMALLINT    PRIMARY KEY,
    name       VARCHAR(40) NOT NULL,
    visual_key VARCHAR(40) NOT NULL,
    CONSTRAINT ck_leagues_tier CHECK (tier >= 1)
);

INSERT INTO leagues (tier, name, visual_key) VALUES
    (1, 'Caracol', 'caracol'),
    (2, 'Estrella de mar', 'estrella'),
    (3, 'Caballito de mar', 'caballito'),
    (4, 'Tortuga', 'tortuga'),
    (5, 'Delfín', 'delfin'),
    (6, 'Ballena', 'ballena');

-- Liga actual de cada persona y el resultado de la última semana que se le aplicó.
CREATE TABLE user_leagues (
    user_id           UUID        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    tier              SMALLINT    NOT NULL REFERENCES leagues (tier),
    last_week_applied DATE,
    last_from_tier    SMALLINT,
    updated_at        TIMESTAMPTZ NOT NULL
);

CREATE TABLE league_groups (
    id         UUID        PRIMARY KEY,
    week_start DATE        NOT NULL,
    tier       SMALLINT    NOT NULL REFERENCES leagues (tier),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_league_groups_week_tier ON league_groups (week_start, tier);

CREATE TABLE league_members (
    group_id   UUID        NOT NULL REFERENCES league_groups (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    week_start DATE        NOT NULL,
    joined_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (group_id, user_id),
    CONSTRAINT uq_league_members_user_week UNIQUE (user_id, week_start)
);
