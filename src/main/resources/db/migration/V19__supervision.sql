-- E2-03: vínculo entre supervisor y supervisado.
--  * supervision_invites: código de invitación que genera el supervisado. Se guarda solo su hash (SHA-256, porque el
--    código es aleatorio y hay que buscarlo por valor), vence y se usa una sola vez.
--  * supervision_links: vínculo activo o cortado. Un par tiene como mucho un vínculo activo.

CREATE TABLE supervision_invites (
    id            UUID        PRIMARY KEY,
    supervised_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code_hash     VARCHAR(64) NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    used_at       TIMESTAMPTZ,
    CONSTRAINT ck_supervision_invites_expiry CHECK (expires_at > created_at)
);

CREATE INDEX ix_supervision_invites_supervised ON supervision_invites (supervised_id);

CREATE TABLE supervision_links (
    id            UUID        PRIMARY KEY,
    supervisor_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    supervised_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status        VARCHAR(10) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    revoked_at    TIMESTAMPTZ,
    revoked_by    UUID,
    CONSTRAINT ck_supervision_links_status CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT ck_supervision_links_distinct CHECK (supervisor_id <> supervised_id),
    CONSTRAINT ck_supervision_links_revoked CHECK ((status = 'REVOKED') = (revoked_at IS NOT NULL))
);

CREATE UNIQUE INDEX ux_supervision_links_active_pair
    ON supervision_links (supervisor_id, supervised_id) WHERE status = 'ACTIVE';
CREATE INDEX ix_supervision_links_supervisor ON supervision_links (supervisor_id) WHERE status = 'ACTIVE';
CREATE INDEX ix_supervision_links_supervised ON supervision_links (supervised_id) WHERE status = 'ACTIVE';
