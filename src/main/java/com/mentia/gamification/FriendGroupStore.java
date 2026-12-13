package com.mentia.gamification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Grupos de amigos y sus miembros (E2-18). Solo tablas de gamificación. */
@Repository
class FriendGroupStore {

    private final JdbcTemplate jdbc;

    FriendGroupStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Group(UUID id, String name, int weeklyGoal) {
    }

    record Membership(Group group, boolean owner) {
    }

    record MemberWeek(UUID userId, int xp, int sessions, Instant joinedAt) {
    }

    void create(UUID id, String name, int weeklyGoal, String codeHash, UUID ownerId, Instant now) {
        jdbc.update("""
                INSERT INTO friend_groups (id, name, weekly_goal, invite_code_hash, created_at) VALUES (?, ?, ?, ?, ?)""",
                id, name, weeklyGoal, codeHash, Timestamp.from(now));
        addMember(id, ownerId, true, now);
    }

    void addMember(UUID groupId, UUID userId, boolean owner, Instant now) {
        jdbc.update("""
                INSERT INTO friend_group_members (group_id, user_id, owner, joined_at) VALUES (?, ?, ?, ?)""",
                groupId, userId, owner, Timestamp.from(now));
    }

    Optional<Group> findByCodeHash(String codeHash) {
        return jdbc.query("SELECT id, name, weekly_goal FROM friend_groups WHERE invite_code_hash = ?",
                (rs, i) -> group(rs), codeHash).stream().findFirst();
    }

    void replaceCode(UUID groupId, String codeHash) {
        jdbc.update("UPDATE friend_groups SET invite_code_hash = ? WHERE id = ?", codeHash, groupId);
    }

    List<Membership> memberships(UUID userId) {
        return jdbc.query("""
                SELECT g.id, g.name, g.weekly_goal, m.owner
                FROM friend_group_members m JOIN friend_groups g ON g.id = m.group_id
                WHERE m.user_id = ? ORDER BY m.joined_at, g.id""",
                (rs, i) -> new Membership(group(rs), rs.getBoolean("owner")), userId);
    }

    Optional<Membership> membership(UUID groupId, UUID userId) {
        return jdbc.query("""
                SELECT g.id, g.name, g.weekly_goal, m.owner
                FROM friend_group_members m JOIN friend_groups g ON g.id = m.group_id
                WHERE m.group_id = ? AND m.user_id = ?""",
                (rs, i) -> new Membership(group(rs), rs.getBoolean("owner")), groupId, userId)
                .stream().findFirst();
    }

    int countMembers(UUID groupId) {
        return jdbc.queryForObject("SELECT count(*) FROM friend_group_members WHERE group_id = ?", Integer.class,
                groupId);
    }

    /** Miembros con su XP y sesiones de la semana, de mayor a menor XP. */
    List<MemberWeek> week(UUID groupId, LocalDate weekStart, ZoneId zone) {
        Instant from = weekStart.atStartOfDay(zone).toInstant();
        Instant to = weekStart.plusWeeks(1).atStartOfDay(zone).toInstant();
        return jdbc.query("""
                SELECT m.user_id, m.joined_at, coalesce(sum(r.xp_earned), 0) AS xp, count(r.session_id) AS sessions
                FROM friend_group_members m
                LEFT JOIN session_rewards r ON r.user_id = m.user_id AND r.created_at >= ? AND r.created_at < ?
                WHERE m.group_id = ?
                GROUP BY m.user_id, m.joined_at
                ORDER BY xp DESC, sessions DESC, m.joined_at, m.user_id""",
                (rs, i) -> new MemberWeek(rs.getObject("user_id", UUID.class), rs.getInt("xp"),
                        rs.getInt("sessions"), rs.getTimestamp("joined_at").toInstant()),
                Timestamp.from(from), Timestamp.from(to), groupId);
    }

    void removeMember(UUID groupId, UUID userId) {
        jdbc.update("DELETE FROM friend_group_members WHERE group_id = ? AND user_id = ?", groupId, userId);
    }

    /** Si el grupo se quedó sin dueño, pasa a quien está hace más tiempo. Si se quedó vacío, se borra. */
    void fixOwnership(UUID groupId) {
        if (countMembers(groupId) == 0) {
            jdbc.update("DELETE FROM friend_groups WHERE id = ?", groupId);
            return;
        }
        jdbc.update("""
                UPDATE friend_group_members SET owner = TRUE
                WHERE group_id = ? AND NOT EXISTS (
                    SELECT 1 FROM friend_group_members WHERE group_id = ? AND owner)
                  AND user_id = (SELECT user_id FROM friend_group_members WHERE group_id = ?
                                 ORDER BY joined_at, user_id LIMIT 1)""", groupId, groupId, groupId);
    }

    private static Group group(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Group(rs.getObject("id", UUID.class), rs.getString("name"), rs.getInt("weekly_goal"));
    }
}
