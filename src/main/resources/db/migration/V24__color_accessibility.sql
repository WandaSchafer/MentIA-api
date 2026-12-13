-- E2-13: accesibilidad de colores. Son preferencias de juego, no un dato de salud.

-- Juegos que dependen de distinguir colores. Con hide_color_games no aparecen en sesiones, desbloqueos ni evaluación.
ALTER TABLE exercises ADD COLUMN color_dependent BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE exercises SET color_dependent = TRUE WHERE code = 'STROOP';

-- Paletas para las que sirve una variante (lista JSON). NULL: sirve para cualquiera, porque no depende del color.
ALTER TABLE exercise_variants ADD COLUMN palettes JSONB;
UPDATE exercise_variants SET palettes = '["DEFAULT"]'::jsonb
WHERE exercise_id = (SELECT id FROM exercises WHERE code = 'STROOP');

-- Variantes de Color y palabra con colores que se distinguen bien en cada paleta. Propuesta inicial basada en la
-- paleta Okabe-Ito; validar con un simulador de visión de colores antes de publicarlas.
INSERT INTO exercise_variants (id, exercise_id, variant_key, content, active, palettes)
SELECT gen_random_uuid(), e.id, v.variant_key, v.content::jsonb, TRUE, v.palettes::jsonb
FROM (VALUES
    ('colores-sin-rojo-verde',
     '{"colors": [{"name": "azul", "hex": "#0072B2"}, {"name": "naranja", "hex": "#E69F00"}, {"name": "amarillo", "hex": "#F0E442"}, {"name": "rosa", "hex": "#CC79A7"}]}',
     '["RED_GREEN_SAFE"]'),
    ('colores-sin-azul-amarillo',
     '{"colors": [{"name": "rojo", "hex": "#D55E00"}, {"name": "azul", "hex": "#0072B2"}, {"name": "rosa", "hex": "#CC79A7"}, {"name": "gris", "hex": "#999999"}]}',
     '["BLUE_YELLOW_SAFE"]'),
    ('colores-alto-contraste',
     '{"colors": [{"name": "amarillo", "hex": "#FFD600"}, {"name": "celeste", "hex": "#00B0FF"}, {"name": "magenta", "hex": "#FF2BD6"}, {"name": "blanco", "hex": "#FFFFFF"}]}',
     '["HIGH_CONTRAST"]')
) AS v(variant_key, content, palettes)
JOIN exercises e ON e.code = 'STROOP';

ALTER TABLE training_profiles
    ADD COLUMN color_palette VARCHAR(20) NOT NULL DEFAULT 'DEFAULT',
    ADD COLUMN hide_color_games BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_training_profiles_color_palette
        CHECK (color_palette IN ('DEFAULT', 'RED_GREEN_SAFE', 'BLUE_YELLOW_SAFE', 'HIGH_CONTRAST'));
