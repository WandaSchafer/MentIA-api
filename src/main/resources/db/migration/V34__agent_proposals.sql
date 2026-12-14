-- E2-07 parte 1: propuestas del agente. El agente propone la próxima sesión entre sesiones y la propuesta queda
-- pendiente; al pedir la sesión, el motor la revisa con los datos de ese momento y la usa o la descarta.
--  * profile: COMMON o SUPERVISED, el perfil con el que se pidió y se revisa.
--  * proposal: juegos, cambio de nivel y ritmo por área, y motivo. Solo códigos de juego y de área.
--  * based_on_levels: nivel de cada área cuando se hizo la propuesta; si cambió, la propuesta quedó vieja.
--  * status: PENDING hasta que se pide una sesión; después USED, REJECTED, EXPIRED o TRIAL (modo prueba: se guardó
--    pero la sesión la armó el motor). decision_note dice por qué.
CREATE TABLE agent_proposals (
    id              UUID         PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    profile         VARCHAR(12)  NOT NULL,
    proposal        JSONB        NOT NULL,
    based_on_levels JSONB        NOT NULL,
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    decision_note   VARCHAR(300),
    session_id      UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    decided_at      TIMESTAMPTZ,
    CONSTRAINT ck_agent_proposals_profile CHECK (profile IN ('COMMON', 'SUPERVISED')),
    CONSTRAINT ck_agent_proposals_status CHECK (status IN ('PENDING', 'USED', 'REJECTED', 'EXPIRED', 'TRIAL'))
);

-- Como mucho una pendiente por persona: una propuesta nueva reemplaza a la anterior.
CREATE UNIQUE INDEX ux_agent_proposals_pending ON agent_proposals (user_id) WHERE status = 'PENDING';
CREATE INDEX ix_agent_proposals_user_created ON agent_proposals (user_id, created_at);
