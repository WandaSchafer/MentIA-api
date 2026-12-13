-- E2-06: "probar una vez" un juego bloqueado. Es una sesión de un solo ítem que no mueve el nivel, el ritmo, la XP
-- ni la racha.
ALTER TABLE training_sessions DROP CONSTRAINT ck_training_sessions_type;
ALTER TABLE training_sessions
    ADD CONSTRAINT ck_training_sessions_type CHECK (type IN ('INITIAL_ASSESSMENT', 'TRAINING', 'TRIAL'));
