package com.mentia.session;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.domain.TrainingSession;

public interface SessionRepository extends JpaRepository<TrainingSession, UUID> {

    /** Ids de las sesiones más recientes del usuario, de la más nueva a la más vieja. */
    @Query("select s.id from TrainingSession s where s.userId = :userId order by s.createdAt desc, s.id")
    List<UUID> findRecentIds(@Param("userId") UUID userId, Pageable page);

    /** Filas {@code [sessionId, exerciseId, variantId]} de los ítems de esas sesiones. */
    @Query("select i.session.id, i.exerciseId, i.variantId from SessionItem i where i.session.id in :sessionIds")
    List<Object[]> findItemUsage(@Param("sessionIds") List<UUID> sessionIds);

    List<TrainingSession> findByUserIdAndTypeAndStatusInOrderByCreatedAtDesc(UUID userId, SessionType type,
            Collection<SessionStatus> statuses);

    /** Si ya completó una sesión de ese tipo con ese ejercicio. */
    @Query("""
            select count(i) > 0 from SessionItem i
            where i.session.userId = :userId and i.session.type = :type
              and i.session.status = com.mentia.session.domain.SessionStatus.COMPLETED
              and i.exerciseId = :exerciseId""")
    boolean existsCompletedWithExercise(@Param("userId") UUID userId, @Param("type") SessionType type,
            @Param("exerciseId") UUID exerciseId);

    /** Juegos que la persona ya jugó en alguna sesión completada, de cualquier tipo (E2-07). */
    @Query("""
            select distinct i.exerciseId from SessionItem i
            where i.session.userId = :userId
              and i.session.status = com.mentia.session.domain.SessionStatus.COMPLETED""")
    List<UUID> findPlayedExerciseIds(@Param("userId") UUID userId);

    /** Últimas sesiones de un tipo y estado, de la más nueva a la más vieja. */
    List<TrainingSession> findByUserIdAndTypeAndStatusOrderByFinishedAtDesc(UUID userId, SessionType type,
            SessionStatus status, Pageable page);

    default Optional<TrainingSession> findLatestOpen(UUID userId, SessionType type) {
        return findByUserIdAndTypeAndStatusInOrderByCreatedAtDesc(userId, type,
                List.of(SessionStatus.GENERATED, SessionStatus.IN_PROGRESS)).stream().findFirst();
    }

    boolean existsByUserIdAndTypeAndStatus(UUID userId, SessionType type, SessionStatus status);

    Optional<TrainingSession> findFirstByUserIdAndTypeAndStatusOrderByFinishedAtDesc(UUID userId, SessionType type,
            SessionStatus status);
}
