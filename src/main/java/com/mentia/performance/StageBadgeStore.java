package com.mentia.performance;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Insignias de etapa por área (E2-11): una por cada etapa que la persona cerró pasando su desafío. */
@Repository
class StageBadgeStore {

    private final JdbcTemplate jdbc;

    StageBadgeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true si la insignia es nueva */
    boolean award(UUID userId, UUID categoryId, int stage, Instant now) {
        return jdbc.update("""
                INSERT INTO stage_badges (user_id, category_id, stage_number, earned_at) VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING""", userId, categoryId, stage, Timestamp.from(now)) > 0;
    }

    /** Etapas cerradas por área, de menor a mayor. */
    Map<UUID, List<Integer>> byCategory(UUID userId) {
        Map<UUID, List<Integer>> badges = new LinkedHashMap<>();
        jdbc.query("SELECT category_id, stage_number FROM stage_badges WHERE user_id = ? ORDER BY stage_number",
                rs -> {
                    badges.computeIfAbsent(rs.getObject("category_id", UUID.class), c -> new ArrayList<>())
                            .add(rs.getInt("stage_number"));
                }, userId);
        return badges;
    }
}
