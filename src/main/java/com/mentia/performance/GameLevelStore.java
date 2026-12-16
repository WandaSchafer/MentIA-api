package com.mentia.performance;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.mentia.performance.dto.GameLevel;

/** Nivel real por juego (E2-22). Una fila por juego jugado; un juego sin fila arranca en el nivel de su área. */
@Repository
class GameLevelStore {

    private final JdbcTemplate jdbc;

    GameLevelStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Los juegos que la persona ya jugó, por juego. */
    Map<UUID, GameLevel> byExercise(UUID userId) {
        Map<UUID, GameLevel> levels = new LinkedHashMap<>();
        jdbc.query("""
                SELECT exercise_id, category_id, level, level_progress, plays FROM game_levels WHERE user_id = ?""",
                rs -> {
                    UUID exerciseId = rs.getObject("exercise_id", UUID.class);
                    levels.put(exerciseId, new GameLevel(exerciseId, rs.getObject("category_id", UUID.class),
                            rs.getInt("level"), rs.getInt("level_progress"), rs.getInt("plays")));
                }, userId);
        return levels;
    }

    /** Guarda el nivel y el progreso con los que sigue el juego y suma las rondas jugadas. */
    void save(UUID userId, UUID exerciseId, UUID categoryId, int level, int progress, int rounds, Instant now) {
        jdbc.update("""
                INSERT INTO game_levels (user_id, exercise_id, category_id, level, level_progress, plays, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, exercise_id) DO UPDATE SET level = EXCLUDED.level,
                    level_progress = EXCLUDED.level_progress, plays = game_levels.plays + EXCLUDED.plays,
                    updated_at = EXCLUDED.updated_at""",
                userId, exerciseId, categoryId, level, progress, rounds, Timestamp.from(now));
    }

    /** Lleva todos los juegos ya jugados de un área a un nivel (por ejemplo, al repetir la evaluación inicial). */
    void resetCategory(UUID userId, UUID categoryId, int level, int progress, Instant now) {
        jdbc.update("""
                UPDATE game_levels SET level = ?, level_progress = ?, updated_at = ?
                WHERE user_id = ? AND category_id = ?""", level, progress, Timestamp.from(now), userId, categoryId);
    }
}
