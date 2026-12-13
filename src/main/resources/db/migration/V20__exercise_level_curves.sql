-- E2-04: niveles sin tope. Cada ejercicio tiene una curva que calcula sus parámetros para cualquier nivel.
--  * Una fila de exercise_levels, si existe, manda sobre la curva (sirve para ajustar un nivel a mano). Las filas
--    1 a 10 de V3 quedan como están; la curva reproduce esos mismos valores y extiende la progresión.
--  * Formato de cada valor: {"base": valor en el nivel 1, "step": cambio, "every": cada cuántos niveles cambia
--    (default 1), "min"/"max": límites, "decimals": decimales (default 0, entero)}.
--    valor(nivel) = acotar(base + step × piso((nivel − 1) / every), min, max)
--  * Claves del JSON: "params" (un valor por parámetro), "estimatedSeconds" y, si la velocidad cuenta,
--    "targetResponseMs".
--  * Los límites son una propuesta inicial: al llegar a un límite, la dificultad sigue creciendo por los otros
--    parámetros y, más adelante, por modificadores y formatos de nivel (E2-11).

CREATE TABLE exercise_level_curves (
    exercise_id UUID  PRIMARY KEY REFERENCES exercises (id) ON DELETE CASCADE,
    curve       JSONB NOT NULL
);

INSERT INTO exercise_level_curves (exercise_id, curve)
SELECT e.id,
       CASE e.type
           WHEN 'VISUAL_RECOGNITION' THEN '{
               "params": {
                   "itemsToMemorize":   {"base": 3, "step": 1, "max": 20},
                   "distractors":       {"base": 3, "step": 1, "max": 20},
                   "exposureMsPerItem": {"base": 1500, "step": -100, "min": 500}},
               "estimatedSeconds": {"base": 50, "step": 5, "max": 180}}'
           WHEN 'SPATIAL_GRID' THEN '{
               "params": {
                   "gridSize":        {"base": 3, "step": 1, "every": 3, "max": 7},
                   "cellsToRemember": {"base": 3, "step": 1, "max": 20},
                   "exposureMs":      {"base": 2500, "step": -100, "min": 800}},
               "estimatedSeconds": {"base": 45, "step": 5, "max": 180}}'
           WHEN 'ODD_ONE_OUT' THEN '{
               "params": {
                   "items":       {"base": 8, "step": 2, "max": 40},
                   "similarity":  {"base": 0.1, "step": 0.1, "max": 1.0, "decimals": 2},
                   "timeLimitMs": {"base": 7600, "step": -400, "min": 2000}},
               "estimatedSeconds": {"base": 48, "step": 3, "max": 180},
               "targetResponseMs": {"base": 3800, "step": -200, "min": 1000}}'
           WHEN 'STROOP' THEN '{
               "params": {
                   "trials":           {"base": 11, "step": 1, "max": 30},
                   "incongruentRatio": {"base": 0.3, "step": 0.05, "max": 0.75, "decimals": 2},
                   "responseLimitMs":  {"base": 2850, "step": -150, "min": 900}},
               "estimatedSeconds": {"base": 54, "step": 4, "max": 180},
               "targetResponseMs": {"base": 1440, "step": -60, "min": 600}}'
           WHEN 'REVERSE_SEQUENCE' THEN '{
               "params": {
                   "sequenceLength": {"base": 3, "step": 1, "max": 14},
                   "itemDisplayMs":  {"base": 960, "step": -40, "min": 400}},
               "estimatedSeconds": {"base": 46, "step": 6, "max": 180}}'
           WHEN 'N_BACK' THEN '{
               "params": {
                   "n":          {"base": 1, "step": 1, "every": 3, "max": 4},
                   "trials":     {"base": 20, "step": 0},
                   "matchRatio": {"base": 0.3, "step": 0, "decimals": 1},
                   "stimulusMs": {"base": 2400, "step": -100, "min": 1000}},
               "estimatedSeconds": {"base": 65, "step": 5, "max": 180},
               "targetResponseMs": {"base": 1450, "step": -50, "min": 700}}'
           WHEN 'AUDITORY_SEQUENCE' THEN '{
               "params": {
                   "sequenceLength": {"base": 3, "step": 1, "max": 14},
                   "itemIntervalMs": {"base": 960, "step": -40, "min": 400}},
               "estimatedSeconds": {"base": 46, "step": 6, "max": 180}}'
       END::jsonb
FROM exercises e
WHERE e.type IN ('VISUAL_RECOGNITION', 'SPATIAL_GRID', 'ODD_ONE_OUT', 'STROOP', 'REVERSE_SEQUENCE', 'N_BACK',
                 'AUDITORY_SEQUENCE');
