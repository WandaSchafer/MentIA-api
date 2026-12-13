-- E2-04: etapas con nombre. Cada etapa agrupa mentia.engine.stage-size niveles (10). Sumar una etapa es una fila.
-- Después de la última, se repite su nombre con un número ("Abismo 2", "Abismo 3"...).
-- visual_key: clave que usa el front para el fondo, el color o la ilustración de la etapa.
CREATE TABLE stages (
    number     INTEGER     PRIMARY KEY,
    name       VARCHAR(40) NOT NULL,
    visual_key VARCHAR(40) NOT NULL,
    CONSTRAINT ck_stages_number CHECK (number >= 1),
    CONSTRAINT uk_stages_visual_key UNIQUE (visual_key)
);

-- Propuesta: un viaje del pulpito desde la orilla hasta el fondo del mar.
INSERT INTO stages (number, name, visual_key) VALUES
    (1, 'Orilla', 'orilla'),
    (2, 'Bahía', 'bahia'),
    (3, 'Arrecife', 'arrecife'),
    (4, 'Mar abierto', 'mar-abierto'),
    (5, 'Corriente', 'corriente'),
    (6, 'Profundidad', 'profundidad'),
    (7, 'Fosa', 'fosa'),
    (8, 'Abismo', 'abismo');
