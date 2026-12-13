-- E2-10: preferencias del ranking. El ranking mundial y las ligas son opcionales: cada persona elige si aparece.
-- Sin fila se usa mentia.leagues.default-visible. El ranking de grupo (E2-18) no se puede ocultar.

CREATE TABLE ranking_preferences (
    user_id         UUID        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    global_visible  BOOLEAN     NOT NULL,
    leagues_visible BOOLEAN     NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_session_rewards_created ON session_rewards (created_at);
