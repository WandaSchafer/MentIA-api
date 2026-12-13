-- E2-18: grupos de amigos con meta común. Se entra con un código de invitación (guardado con SHA-256, se muestra
-- una sola vez a quien lo genera). Dentro del grupo hay un ranking de la semana que siempre se ve: si te sumaste
-- a un grupo es para competir. Solo usuarios comunes; el supervisado nunca entra.

CREATE TABLE friend_groups (
    id               UUID        PRIMARY KEY,
    name             VARCHAR(40) NOT NULL,
    weekly_goal      SMALLINT    NOT NULL,
    invite_code_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_friend_groups_goal CHECK (weekly_goal >= 1)
);

CREATE TABLE friend_group_members (
    group_id  UUID        NOT NULL REFERENCES friend_groups (id) ON DELETE CASCADE,
    user_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    owner     BOOLEAN     NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (group_id, user_id)
);

CREATE INDEX ix_friend_group_members_user ON friend_group_members (user_id);
