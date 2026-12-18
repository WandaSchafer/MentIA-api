-- E2-24: N-Back del catálogo de juegos nuevos, con escala por público (E2-23) y tramos de niveles.
-- Tramos: Inicial = niveles 1 a 5, Intermedio = 6 a 12, Avanzado = 13 en adelante.
--
-- Usuario común: crece en carga y velocidad.
--   Inicial: 2-Back, de 2,5 s a 1,8 s por estímulo. Intermedio: 3-Back, de 2,5 s a 1,8 s.
--   Avanzado: 4-Back, de 2,2 s hacia 1,2 s. (El Dual N-Back queda para más adelante.)
--   Las filas 1 a 10 de exercise_levels del N-Back se borran: mandaban sobre la curva y eran la escala vieja
--   (1-Back al principio). El 1-Back para el usuario común ya lo cubre «¿Igual al anterior?».
--
-- Supervisado: crece en precisión y en la regla, sin apuro (sin tiempo objetivo: cuenta su propio tiempo típico).
--   Inicial: 1-Back con objetos cotidianos, 4 s por estímulo.
--   Intermedio: 1-Back por categoría (¿es de la misma categoría que el anterior?), 3,5 s.
--   Avanzado: 2-Back con objetos cotidianos, 3,5 s y botón de ayuda que muestra los anteriores.
--
-- Parámetros nuevos: matchBy ("item" o "category") y help (true muestra el botón de ayuda). Las variantes del
-- supervisado traen, además de symbols, categories (símbolo → categoría) y names (símbolo → nombre, para la voz).

DELETE FROM exercise_levels
WHERE exercise_id = (SELECT id FROM exercises WHERE code = 'N_BACK');

UPDATE exercise_level_curves
SET curve = '{
    "params": {
        "n":          {"tiers": [{"from": 1, "value": 2}, {"from": 6, "value": 3}, {"from": 13, "value": 4}]},
        "trials":     {"base": 20, "step": 1, "every": 4, "max": 30},
        "matchRatio": {"base": 0.3, "decimals": 1},
        "matchBy":    {"tiers": [{"from": 1, "value": "item"}]},
        "help":       {"tiers": [{"from": 1, "value": false}]},
        "stimulusMs": {"tiers": [
            {"from": 1,  "value": {"base": 2500, "step": -175, "min": 1800}},
            {"from": 6,  "value": {"base": 2500, "step": -120, "min": 1800}},
            {"from": 13, "value": {"base": 2200, "step": -50,  "min": 1200}}]}},
    "estimatedSeconds": {"base": 70, "step": 3, "max": 120},
    "targetResponseMs": {"tiers": [
        {"from": 1,  "value": {"base": 1500, "step": -100, "min": 1100}},
        {"from": 6,  "value": {"base": 1500, "step": -70,  "min": 1100}},
        {"from": 13, "value": {"base": 1300, "step": -30,  "min": 800}}]}
}'::jsonb
WHERE audience = 'GENERAL' AND exercise_id = (SELECT id FROM exercises WHERE code = 'N_BACK');

INSERT INTO exercise_level_curves (exercise_id, audience, curve)
SELECT e.id, 'SUPERVISED', '{
    "params": {
        "n":          {"tiers": [{"from": 1, "value": 1}, {"from": 13, "value": 2}]},
        "trials":     {"base": 12, "step": 1, "every": 3, "max": 16},
        "matchRatio": {"base": 0.4, "decimals": 1},
        "matchBy":    {"tiers": [{"from": 1, "value": "item"}, {"from": 6, "value": "category"},
                                 {"from": 13, "value": "item"}]},
        "help":       {"tiers": [{"from": 1, "value": false}, {"from": 13, "value": true}]},
        "stimulusMs": {"tiers": [{"from": 1, "value": 4000}, {"from": 6, "value": 3500}]}},
    "estimatedSeconds": {"base": 60, "step": 2, "max": 90}
}'::jsonb
FROM exercises e WHERE e.code = 'N_BACK';

-- Objetos cotidianos, tres categorías de tres, solo para el supervisado. Se distinguen por forma, no por color.
INSERT INTO exercise_variants (id, exercise_id, variant_key, content, active, audience)
SELECT gen_random_uuid(), e.id, v.variant_key, v.content::jsonb, TRUE, 'SUPERVISED'
FROM (VALUES
    ('cotidianos-comida-animales-ropa', '{
        "symbols": ["🍎", "🍌", "🍐", "🐶", "🐱", "🐦", "👕", "👖", "🧦"],
        "categories": {"🍎": "fruta", "🍌": "fruta", "🍐": "fruta",
                       "🐶": "animal", "🐱": "animal", "🐦": "animal",
                       "👕": "ropa", "👖": "ropa", "🧦": "ropa"},
        "names": {"🍎": "manzana", "🍌": "banana", "🍐": "pera", "🐶": "perro", "🐱": "gato", "🐦": "pájaro",
                  "👕": "remera", "👖": "pantalón", "🧦": "medias"}}'),
    ('cotidianos-casa', '{
        "symbols": ["🍞", "🧀", "🥛", "🔑", "⌚", "👓", "🌻", "🌳", "🌵"],
        "categories": {"🍞": "comida", "🧀": "comida", "🥛": "comida",
                       "🔑": "objeto", "⌚": "objeto", "👓": "objeto",
                       "🌻": "planta", "🌳": "planta", "🌵": "planta"},
        "names": {"🍞": "pan", "🧀": "queso", "🥛": "leche", "🔑": "llave", "⌚": "reloj", "👓": "anteojos",
                  "🌻": "girasol", "🌳": "árbol", "🌵": "cactus"}}')
) AS v(variant_key, content)
CROSS JOIN exercises e WHERE e.code = 'N_BACK';
