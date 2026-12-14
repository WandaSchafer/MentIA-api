package com.mentia.ai;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.engine.AgentProposal;

/**
 * Propuestas del agente (E2-07): se guardan como pendientes y el motor las usa o las descarta al armar la próxima
 * sesión. Como mucho una pendiente por persona: guardar una nueva marca la anterior como vieja.
 */
@Service
public class AgentProposalService {

    private static final TypeReference<Map<String, Integer>> LEVELS = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AgentProposalService(JdbcTemplate jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public enum Profile {
        COMMON,
        SUPERVISED
    }

    public enum Status {
        USED,
        REJECTED,
        EXPIRED,
        TRIAL
    }

    /**
     * @param basedOnLevels nivel de cada área (por código) cuando se hizo la propuesta
     */
    public record Pending(UUID id, Profile profile, AgentProposal proposal, Map<String, Integer> basedOnLevels,
            Instant createdAt) {
    }

    @Transactional
    public UUID save(UUID userId, Profile profile, AgentProposal proposal, Map<String, Integer> basedOnLevels) {
        Instant now = Instant.now(clock);
        jdbc.update("""
                UPDATE agent_proposals SET status = 'EXPIRED', decided_at = ?,
                       decision_note = 'Reemplazada por una propuesta nueva.'
                WHERE user_id = ? AND status = 'PENDING'""", Timestamp.from(now), userId);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO agent_proposals (id, user_id, profile, proposal, based_on_levels, created_at)
                VALUES (?, ?, ?, ?::jsonb, ?::jsonb, ?)""", id, userId, profile.name(), write(proposal),
                write(basedOnLevels), Timestamp.from(now));
        return id;
    }

    @Transactional(readOnly = true)
    public Optional<Pending> pending(UUID userId) {
        List<Pending> rows = jdbc.query("""
                SELECT id, profile, proposal::text AS proposal, based_on_levels::text AS levels, created_at
                FROM agent_proposals WHERE user_id = ? AND status = 'PENDING'""",
                (rs, i) -> new Pending(rs.getObject("id", UUID.class), Profile.valueOf(rs.getString("profile")),
                        read(rs.getString("proposal"), AgentProposal.class), readLevels(rs.getString("levels")),
                        rs.getTimestamp("created_at").toInstant()), userId);
        return rows.stream().findFirst();
    }

    /** Cuándo se hizo la primera propuesta para esta persona, para el modo prueba. */
    @Transactional(readOnly = true)
    public Optional<Instant> firstProposalAt(UUID userId) {
        Timestamp first = jdbc.queryForObject("SELECT min(created_at) FROM agent_proposals WHERE user_id = ?",
                Timestamp.class, userId);
        return Optional.ofNullable(first).map(Timestamp::toInstant);
    }

    /** Cierra una propuesta pendiente con lo que decidió el motor. */
    @Transactional
    public void decide(UUID proposalId, Status status, String note, UUID sessionId) {
        jdbc.update("""
                UPDATE agent_proposals SET status = ?, decision_note = ?, session_id = ?, decided_at = ?
                WHERE id = ? AND status = 'PENDING'""", status.name(),
                note == null ? null : note.substring(0, Math.min(note.length(), 300)), sessionId,
                Timestamp.from(Instant.now(clock)), proposalId);
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo guardar la propuesta", e);
        }
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Propuesta guardada ilegible", e);
        }
    }

    private Map<String, Integer> readLevels(String json) {
        try {
            return objectMapper.readValue(json, LEVELS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Propuesta guardada ilegible", e);
        }
    }
}
