-- E2-20: el front ya tiene las mecánicas de los tres juegos nuevos (V35), así que se encienden.
UPDATE exercises SET active = TRUE WHERE code IN ('MEMORY_PAIRS', 'SYMBOL_SEARCH', 'SPEED_MATCH');
