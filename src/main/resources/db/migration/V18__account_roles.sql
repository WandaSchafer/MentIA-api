-- E2-02: cuatro tipos de usuario.
--  * users.role guarda el tipo de cuenta: USER, ADMIN o SUPERVISED. SUPERVISOR no es un tipo de cuenta sino un
--    perfil que una cuenta USER o ADMIN activa (users.supervisor_enabled); el perfil activo viaja en el JWT.
--  * La columna se amplía para que entren los nombres nuevos con margen.

ALTER TABLE users ALTER COLUMN role TYPE VARCHAR(20);
ALTER TABLE users DROP CONSTRAINT ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN', 'SUPERVISED'));

ALTER TABLE users ADD COLUMN supervisor_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD CONSTRAINT ck_users_supervisor_enabled
    CHECK (NOT supervisor_enabled OR role IN ('USER', 'ADMIN'));
