package com.mentia.gamification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Preferencias del ranking y XP de la semana, sobre tablas de gamificación (E2-10). */
@Repository
class RankingStore {

    private final JdbcTemplate jdbc;

    RankingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Preferences(boolean global, boolean leagues) {
    }

    record WeeklyXp(UUID userId, int xp, int activeDays) {
    }

    Optional<Preferences> preferences(UUID userId) {
        return jdbc.query("SELECT global_visible, leagues_visible FROM ranking_preferences WHERE user_id = ?",
                (rs, i) -> new Preferences(rs.getBoolean("global_visible"), rs.getBoolean("leagues_visible")),
                userId).stream().findFirst();
    }

    void save(UUID userId, Preferences preferences, Instant now) {
        jdbc.update("""
                INSERT INTO ranking_preferences (user_id, global_visible, leagues_visible, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET global_visible = EXCLUDED.global_visible,
                    leagues_visible = EXCLUDED.leagues_visible, updated_at = EXCLUDED.updated_at""",
                userId, preferences.global(), preferences.leagues(), Timestamp.from(now));
    }

    /**
     * XP ganado entre {@code from} y {@code to} (sin incluir) por quienes aparecen en el ranking mundial, de mayor a
     * menor. {@code defaultVisible} se usa para quien no eligió.
     */
    List<WeeklyXp> globalWeeklyXp(Instant from, Instant to, ZoneId zone, boolean defaultVisible) {
        return jdbc.query("""
                SELECT r.user_id, sum(r.xp_earned) AS xp,
                       count(DISTINCT (r.created_at AT TIME ZONE ?)::date) AS days
                FROM session_rewards r
                LEFT JOIN ranking_preferences p ON p.user_id = r.user_id
                WHERE r.created_at >= ? AND r.created_at < ? AND coalesce(p.global_visible, ?)
                GROUP BY r.user_id
                HAVING sum(r.xp_earned) > 0
                ORDER BY xp DESC, days DESC, r.user_id""",
                (rs, i) -> new WeeklyXp(rs.getObject("user_id", UUID.class), rs.getInt("xp"), rs.getInt("days")),
                zone.getId(), Timestamp.from(from), Timestamp.from(to), defaultVisible);
    }
}
