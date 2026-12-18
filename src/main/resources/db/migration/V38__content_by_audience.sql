-- E2-23: escala y contenido por perfil. El catálogo de juegos nuevos pide, para un mismo juego, una progresión
-- distinta para el usuario común y para el supervisado (otras grillas, otras reglas, objetos cotidianos).
--  * exercise_level_curves pasa a tener una curva por público: GENERAL (la de siempre) y, si hace falta,
--    SUPERVISED. Un juego sin curva SUPERVISED usa la GENERAL para todos, como hasta ahora.
--  * La curva SUPERVISED manda también sobre las filas de exercise_levels, que se escribieron para el público
--    general.
--  * exercise_variants.audience: GENERAL o SUPERVISED = variante propia de ese público; NULL = común. Si un juego
--    tiene variantes propias de un público, ese público juega solo con esas; si no, con las comunes.

ALTER TABLE exercise_level_curves ADD COLUMN audience VARCHAR(20) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE exercise_level_curves DROP CONSTRAINT exercise_level_curves_pkey;
ALTER TABLE exercise_level_curves ADD PRIMARY KEY (exercise_id, audience);
ALTER TABLE exercise_level_curves ADD CONSTRAINT exercise_level_curves_audience_check
    CHECK (audience IN ('GENERAL', 'SUPERVISED'));

ALTER TABLE exercise_variants ADD COLUMN audience VARCHAR(20);
ALTER TABLE exercise_variants ADD CONSTRAINT exercise_variants_audience_check
    CHECK (audience IS NULL OR audience IN ('GENERAL', 'SUPERVISED'));
