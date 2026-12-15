-- E2-20: tres juegos nuevos, acordados con el front (15/12/2026) a partir del pedido de Wanda de más variedad.
-- Solo filas: ejercicio, curva de niveles, variantes y regla de desbloqueo. No llevan filas en exercise_levels: los
-- parámetros de cada nivel salen de la curva (E2-04).
--  * MEMORY_PAIRS (Memoria visual): pares de cartas. Sin tiempo para responder: cuenta el tiempo típico (E2-19).
--    params pairs, flipMs. content symbols (al menos 12, el máximo de pares).
--    metrics {pairs, turns, mismatches}; accuracy = pairs / turns.
--  * SYMBOL_SEARCH (Atención): buscar todas las apariciones de un símbolo en una grilla.
--    params gridSize, targets, timeLimitMs. content target (el objetivo) y symbols (solo distractores).
--    metrics {hits, misses, falseAlarms}; accuracy = max(0, (hits − falseAlarms) / targets).
--  * SPEED_MATCH (Memoria de trabajo): ¿es igual al anterior? sí o no, con tiempo por estímulo.
--    params trials (solo los comparables: el front muestra trials + 1), stimulusMs, matchRatio. content symbols (4 a 6).
--    metrics {hits, misses, falseAlarms, correctRejections}; accuracy = (hits + correctRejections) / trials.
-- Los tres se desbloquean en el nivel 6 de su área.
-- Quedan con active = FALSE hasta que el front tenga las tres mecánicas: si no, una sesión podría traer un juego que el
-- front no sabe mostrar. Se activan con una migración de una línea cuando se mergee el front.

INSERT INTO exercises (id, code, name, type, category_id, modality, instructions, active, post_mvp)
SELECT gen_random_uuid(), v.code, v.name, v.code, c.id, 'VISUAL', v.instructions, FALSE, FALSE
FROM (VALUES
    ('MEMORY_PAIRS', 'Pares', 'MEMORIA_VISUAL',
     'Las cartas están boca abajo. Dá vuelta dos por turno y encontrá todos los pares con la menor cantidad de turnos.'),
    ('SYMBOL_SEARCH', 'Buscar el símbolo', 'ATENCION',
     'Mirá el símbolo de arriba y tocá todas las veces que aparece en la grilla antes de que se termine el tiempo.'),
    ('SPEED_MATCH', '¿Igual al anterior?', 'MEMORIA_TRABAJO',
     'Van a ir apareciendo símbolos de a uno. Decí si cada uno es igual al anterior o distinto.')
) AS v(code, name, category_code, instructions)
JOIN categories c ON c.code = v.category_code;

INSERT INTO exercise_level_curves (exercise_id, curve)
SELECT e.id,
       CASE e.code
           WHEN 'MEMORY_PAIRS' THEN '{
               "params": {
                   "pairs":  {"base": 3, "step": 1, "every": 2, "max": 12},
                   "flipMs": {"base": 1200, "step": -50, "min": 500}},
               "estimatedSeconds": {"base": 40, "step": 4, "max": 180}}'
           WHEN 'SYMBOL_SEARCH' THEN '{
               "params": {
                   "gridSize":    {"base": 4, "step": 1, "every": 3, "max": 8},
                   "targets":     {"base": 3, "step": 1, "max": 15},
                   "timeLimitMs": {"base": 20000, "step": -500, "min": 8000}},
               "estimatedSeconds": {"base": 30, "step": 0},
               "targetResponseMs": {"base": 12000, "step": -300, "min": 5000}}'
           WHEN 'SPEED_MATCH' THEN '{
               "params": {
                   "trials":     {"base": 20, "step": 1, "max": 40},
                   "stimulusMs": {"base": 2000, "step": -75, "min": 700},
                   "matchRatio": {"base": 0.4, "step": 0, "decimals": 1}},
               "estimatedSeconds": {"base": 50, "step": 2, "max": 120},
               "targetResponseMs": {"base": 1300, "step": -40, "min": 600}}'
       END::jsonb
FROM exercises e
WHERE e.code IN ('MEMORY_PAIRS', 'SYMBOL_SEARCH', 'SPEED_MATCH');

INSERT INTO exercise_variants (id, exercise_id, variant_key, content, active)
SELECT gen_random_uuid(), e.id, v.variant_key, v.content::jsonb, TRUE
FROM (VALUES
    ('MEMORY_PAIRS', 'animales', '{"symbols": ["🐶","🐱","🐭","🐰","🦊","🐻","🐼","🐨","🐯","🦁","🐸","🐧","🦉","🐢"]}'),
    ('MEMORY_PAIRS', 'frutas', '{"symbols": ["🍎","🍐","🍊","🍋","🍌","🍉","🍇","🍓","🍒","🍑","🍍","🥝","🥥","🥭"]}'),
    ('MEMORY_PAIRS', 'mar', '{"symbols": ["🐙","🐠","🐟","🐡","🦀","🦞","🦐","🐚","🐳","🐬","🦭","🪸","⚓","🌊"]}'),

    ('SYMBOL_SEARCH', 'letras', '{"target": "E", "symbols": ["F","B","P","R","L","H","T"]}'),
    ('SYMBOL_SEARCH', 'numeros', '{"target": "6", "symbols": ["9","8","0","5","3","2"]}'),
    ('SYMBOL_SEARCH', 'figuras', '{"target": "★", "symbols": ["☆","✦","✧","✶","✩","✪"]}'),

    ('SPEED_MATCH', 'figuras', '{"symbols": ["●","■","▲","◆","★"]}'),
    ('SPEED_MATCH', 'letras', '{"symbols": ["B","D","P","R","K","H"]}'),
    ('SPEED_MATCH', 'animales', '{"symbols": ["🐶","🐱","🐰","🦊"]}')
) AS v(exercise_code, variant_key, content)
JOIN exercises e ON e.code = v.exercise_code;

INSERT INTO unlock_rules (exercise_id, min_level)
SELECT e.id, 6 FROM exercises e WHERE e.code IN ('MEMORY_PAIRS', 'SYMBOL_SEARCH', 'SPEED_MATCH');
