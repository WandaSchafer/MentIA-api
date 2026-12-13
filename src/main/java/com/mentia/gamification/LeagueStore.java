package com.mentia.gamification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Ligas, grupos semanales y miembros (E2-10). Solo tablas de gamificación. */
@Repository
class LeagueStore {

    private final JdbcTemplate jdbc;

    LeagueStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record League(int tier, String name, String visualKey) {
    }

    record UserLeague(int tier, LocalDate lastWeekApplied, Integer lastFromTier) {
    }

    record Group(UUID id, LocalDate weekStart, int tier) {
    }

    List<League> leagues() {
        return jdbc.query("SELECT tier, name, visual_key FROM leagues ORDER BY tier",
                (rs, i) -> new League(rs.getInt("tier"), rs.getString("name"), rs.getString("visual_key")));
    }

    Optional<UserLeague> userLeague(UUID userId) {
        return jdbc.query("SELECT tier, last_week_applied, last_from_tier FROM user_leagues WHERE user_id = ?",
                (rs, i) -> new UserLeague(rs.getInt("tier"), rs.getObject("last_week_applied", LocalDate.class),
                        (Integer) rs.getObject("last_from_tier")),
                userId).stream().findFirst();
    }

    void saveUserLeague(UUID userId, UserLeague league, Instant now) {
        jdbc.update("""
                INSERT INTO user_leagues (user_id, tier, last_week_applied, last_from_tier, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET tier = EXCLUDED.tier,
                    last_week_applied = EXCLUDED.last_week_applied, last_from_tier = EXCLUDED.last_from_tier,
                    updated_at = EXCLUDED.updated_at""",
                userId, league.tier(), league.lastWeekApplied(), league.lastFromTier(), Timestamp.from(now));
    }

    Optional<Group> membership(UUID userId, LocalDate weekStart) {
        return jdbc.query("""
                SELECT g.id, g.week_start, g.tier FROM league_members m JOIN league_groups g ON g.id = m.group_id
                WHERE m.user_id = ? AND m.week_start = ?""",
                (rs, i) -> group(rs), userId, weekStart).stream().findFirst();
    }

    /** El grupo de la semana más reciente anterior a {@code weekStart} en el que estuvo. */
    Optional<Group> lastMembershipBefore(UUID userId, LocalDate weekStart) {
        return jdbc.query("""
                SELECT g.id, g.week_start, g.tier FROM league_members m JOIN league_groups g ON g.id = m.group_id
                WHERE m.user_id = ? AND m.week_start < ?
                ORDER BY m.week_start DESC LIMIT 1""",
                (rs, i) -> group(rs), userId, weekStart).stream().findFirst();
    }

    /** Un grupo de esa semana y liga con lugar, el más lleno primero para que los grupos no queden chicos. */
    Optional<Group> openGroup(LocalDate weekStart, int tier, int size) {
        return jdbc.query("""
                SELECT g.id, g.week_start, g.tier FROM league_groups g
                LEFT JOIN league_members m ON m.group_id = g.id
                WHERE g.week_start = ? AND g.tier = ?
                GROUP BY g.id
                HAVING count(m.user_id) < ?
                ORDER BY count(m.user_id) DESC, g.created_at
                LIMIT 1""",
                (rs, i) -> group(rs), weekStart, tier, size).stream().findFirst();
    }

    Group createGroup(LocalDate weekStart, int tier, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO league_groups (id, week_start, tier, created_at) VALUES (?, ?, ?, ?)",
                id, weekStart, tier, Timestamp.from(now));
        return new Group(id, weekStart, tier);
    }

    void addMember(Group group, UUID userId, Instant now) {
        jdbc.update("""
                INSERT INTO league_members (group_id, user_id, week_start, joined_at) VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING""", group.id(), userId, group.weekStart(), Timestamp.from(now));
    }

    /** Miembros del grupo con su XP y días con actividad de la semana, de mayor a menor. */
    List<LeagueStandings.Member> members(Group group, ZoneId zone) {
        Instant from = group.weekStart().atStartOfDay(zone).toInstant();
        Instant to = group.weekStart().plusWeeks(1).atStartOfDay(zone).toInstant();
        return jdbc.query("""
                SELECT m.user_id, coalesce(sum(r.xp_earned), 0) AS xp,
                       count(DISTINCT (r.created_at AT TIME ZONE ?)::date) AS days
                FROM league_members m
                LEFT JOIN session_rewards r ON r.user_id = m.user_id AND r.created_at >= ? AND r.created_at < ?
                WHERE m.group_id = ?
                GROUP BY m.user_id, m.joined_at
                ORDER BY xp DESC, days DESC, m.joined_at, m.user_id""",
                (rs, i) -> new LeagueStandings.Member(rs.getObject("user_id", UUID.class), rs.getInt("xp"),
                        rs.getInt("days")),
                zone.getId(), Timestamp.from(from), Timestamp.from(to), group.id());
    }

    private static Group group(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Group(rs.getObject("id", UUID.class), rs.getObject("week_start", LocalDate.class),
                rs.getInt("tier"));
    }
}
