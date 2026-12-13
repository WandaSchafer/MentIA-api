-- E2-16: logros por escalones. Cada familia (racha, sesiones perfectas, juegos desbloqueados, metas cumplidas)
-- tiene un logro de bronce, uno de plata y uno de oro. Los logros del MVP quedan sin familia ni escalón.

ALTER TABLE achievements
    ADD COLUMN family VARCHAR(40),
    ADD COLUMN tier   VARCHAR(10),
    ADD CONSTRAINT ck_achievements_tier CHECK (tier IN ('BRONZE', 'SILVER', 'GOLD')),
    ADD CONSTRAINT ck_achievements_family_tier CHECK ((family IS NULL) = (tier IS NULL));

INSERT INTO achievements (code, name, description, condition, position, family, tier) VALUES
    ('STREAK_BRONZE', 'Racha de 3 días', 'Cumpliste tu meta 3 días seguidos.',
     '{"type": "streak_days", "min": 3}', 6, 'STREAK', 'BRONZE'),
    ('STREAK_SILVER', 'Racha de 7 días', 'Cumpliste tu meta 7 días seguidos.',
     '{"type": "streak_days", "min": 7}', 7, 'STREAK', 'SILVER'),
    ('STREAK_GOLD', 'Racha de 30 días', 'Cumpliste tu meta 30 días seguidos.',
     '{"type": "streak_days", "min": 30}', 8, 'STREAK', 'GOLD'),
    ('PERFECT_BRONZE', 'Sesión perfecta', 'Terminaste una sesión sin errores.',
     '{"type": "perfect_sessions", "min": 1}', 9, 'PERFECT_SESSIONS', 'BRONZE'),
    ('PERFECT_SILVER', '5 sesiones perfectas', 'Terminaste 5 sesiones sin errores.',
     '{"type": "perfect_sessions", "min": 5}', 10, 'PERFECT_SESSIONS', 'SILVER'),
    ('PERFECT_GOLD', '20 sesiones perfectas', 'Terminaste 20 sesiones sin errores.',
     '{"type": "perfect_sessions", "min": 20}', 11, 'PERFECT_SESSIONS', 'GOLD'),
    ('GAMES_BRONZE', '5 juegos', 'Tenés 5 juegos desbloqueados.',
     '{"type": "games_unlocked", "min": 5}', 12, 'GAMES_UNLOCKED', 'BRONZE'),
    ('GAMES_SILVER', '6 juegos', 'Tenés 6 juegos desbloqueados.',
     '{"type": "games_unlocked", "min": 6}', 13, 'GAMES_UNLOCKED', 'SILVER'),
    ('GAMES_GOLD', '7 juegos', 'Tenés 7 juegos desbloqueados.',
     '{"type": "games_unlocked", "min": 7}', 14, 'GAMES_UNLOCKED', 'GOLD'),
    ('GOALS_BRONZE', 'Meta cumplida 7 días', 'Cumpliste tu meta diaria 7 días, seguidos o no.',
     '{"type": "goal_days_met", "min": 7}', 15, 'GOALS_MET', 'BRONZE'),
    ('GOALS_SILVER', 'Meta cumplida 30 días', 'Cumpliste tu meta diaria 30 días, seguidos o no.',
     '{"type": "goal_days_met", "min": 30}', 16, 'GOALS_MET', 'SILVER'),
    ('GOALS_GOLD', 'Meta cumplida 100 días', 'Cumpliste tu meta diaria 100 días, seguidos o no.',
     '{"type": "goal_days_met", "min": 100}', 17, 'GOALS_MET', 'GOLD');
