package com.mentia.attempt;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.mentia.attempt.domain.Attempt;

public interface AttemptRepository extends JpaRepository<Attempt, UUID> {

    Optional<Attempt> findByUserIdAndClientAttemptId(UUID userId, UUID clientAttemptId);

    boolean existsBySessionItemId(UUID sessionItemId);

    List<Attempt> findBySessionId(UUID sessionId);

    /**
     * Fila {@code [mediana, cantidad]} del tiempo de respuesta de los últimos {@code limit} intentos de la persona en
     * ese juego y nivel, sin contar los de esa sesión (E2-19).
     */
    @Query(value = """
            SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY t.response_time_ms), count(*)
            FROM (SELECT response_time_ms FROM attempts
                  WHERE user_id = :userId AND exercise_id = :exerciseId AND difficulty_level = :level
                    AND session_id <> :sessionId
                  ORDER BY created_at DESC LIMIT :limit) t""", nativeQuery = true)
    List<Object[]> responseTimeBaseline(@Param("userId") UUID userId, @Param("exerciseId") UUID exerciseId,
            @Param("level") int level, @Param("sessionId") UUID sessionId, @Param("limit") int limit);
}
