package com.mentia.gamification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Catálogo de misiones y misiones asignadas por semana (E2-09). Solo tablas de gamificación. */
@Repository
class MissionStore {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    MissionStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    record Template(String code, String title, String description, Map<String, Object> condition) {
    }

    record Assigned(String code, Instant completedAt) {
    }

    List<Template> activeTemplates() {
        return jdbc.query("""
                SELECT code, title, description, condition::text AS condition
                FROM mission_templates WHERE active ORDER BY position, code""",
                (rs, i) -> new Template(rs.getString("code"), rs.getString("title"), rs.getString("description"),
                        parse(rs.getString("condition"))));
    }

    /** Todas las plantillas por código, activas o no: una misión ya asignada se sigue mostrando. */
    Map<String, Template> templatesByCode() {
        Map<String, Template> byCode = new java.util.HashMap<>();
        jdbc.query("SELECT code, title, description, condition::text AS condition FROM mission_templates",
                rs -> {
                    byCode.put(rs.getString("code"), new Template(rs.getString("code"), rs.getString("title"),
                            rs.getString("description"), parse(rs.getString("condition"))));
                });
        return byCode;
    }

    List<Assigned> assigned(UUID userId, LocalDate weekStart) {
        return jdbc.query("""
                SELECT m.mission_code, m.completed_at
                FROM user_missions m JOIN mission_templates t ON t.code = m.mission_code
                WHERE m.user_id = ? AND m.week_start = ?
                ORDER BY t.position, m.mission_code""",
                (rs, i) -> new Assigned(rs.getString("mission_code"), instant(rs.getTimestamp("completed_at"))),
                userId, weekStart);
    }

    void assign(UUID userId, LocalDate weekStart, List<String> codes, Instant now) {
        for (String code : codes) {
            jdbc.update("""
                    INSERT INTO user_missions (user_id, week_start, mission_code, assigned_at) VALUES (?, ?, ?, ?)
                    ON CONFLICT DO NOTHING""", userId, weekStart, code, Timestamp.from(now));
        }
    }

    void complete(UUID userId, LocalDate weekStart, String code, Instant now) {
        jdbc.update("""
                UPDATE user_missions SET completed_at = ?
                WHERE user_id = ? AND week_start = ? AND mission_code = ? AND completed_at IS NULL""",
                Timestamp.from(now), userId, weekStart, code);
    }

    private Map<String, Object> parse(String json) {
        try {
            return objectMapper.readValue(json, MAP);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
