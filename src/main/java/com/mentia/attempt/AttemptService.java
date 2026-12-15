package com.mentia.attempt;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.attempt.domain.Attempt;
import com.mentia.attempt.dto.AttemptOutcome;
import com.mentia.attempt.dto.AttemptRequest;
import com.mentia.attempt.dto.AttemptResponse;
import com.mentia.catalog.CatalogService;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.session.SessionService;
import com.mentia.session.dto.AttemptTarget;

/**
 * Registro de intentos, idempotente por {@code clientAttemptId}: el cliente puede reintentar sin duplicar.
 * <p>
 * No abre una transacción propia a propósito: si dos reintentos llegan a la vez, el segundo choca con la
 * restricción única en la base y, como el insert falló en su propia transacción, todavía se puede leer el
 * intento original y devolverlo.
 */
@Service
public class AttemptService {

    private final AttemptRepository repository;
    private final SessionService sessionService;
    private final Clock clock;
    private final CatalogService catalogService;
    private final PartialScoreValidator partialScore;

    public AttemptService(AttemptRepository repository, SessionService sessionService, Clock clock,
            CatalogService catalogService, PartialScoreValidator partialScore) {
        this.repository = repository;
        this.sessionService = sessionService;
        this.clock = clock;
        this.catalogService = catalogService;
        this.partialScore = partialScore;
    }

    public Recorded record(UUID userId, UUID sessionId, AttemptRequest request) {
        sessionService.requireOwned(userId, sessionId);

        // Un reintento devuelve el original aunque la sesión ya no esté en curso.
        Optional<Recorded> retry = previous(userId, sessionId, request);
        if (retry.isPresent()) {
            return retry.get();
        }

        AttemptTarget target = sessionService.attemptTarget(userId, sessionId, request.sessionItemId());
        if (repository.existsBySessionItemId(target.sessionItemId())) {
            throw conflict("Ese ejercicio ya tiene un resultado registrado.");
        }
        // Puntaje parcial (E2-12): la precisión tiene que cerrar con los errores informados.
        partialScore.validate(catalogService.exercise(target.exerciseId()).type(), request.accuracy(),
                request.metrics());

        Attempt attempt = Attempt.record(userId, request.clientAttemptId(), target, request.response(),
                request.isCorrect(), request.accuracy(), request.responseTimeMs(), request.metrics(),
                Instant.now(clock));
        try {
            return new Recorded(AttemptResponse.from(repository.saveAndFlush(attempt)), true);
        } catch (DataIntegrityViolationException e) {
            return previous(userId, sessionId, request)
                    .orElseThrow(() -> conflict("Ese ejercicio ya tiene un resultado registrado."));
        }
    }

    @Transactional(readOnly = true)
    public List<AttemptOutcome> outcomes(UUID sessionId) {
        return repository.findBySessionId(sessionId).stream().map(AttemptOutcome::from).toList();
    }

    /**
     * Tiempo de respuesta típico de la persona en ese juego y nivel: la mediana de sus últimos {@code lookback}
     * intentos anteriores a esta sesión. Vacío si tiene menos de {@code minSamples}. Solo se compara con la misma
     * persona (regla 5).
     */
    @Transactional(readOnly = true)
    public Optional<Double> responseTimeBaseline(UUID userId, UUID exerciseId, int level, UUID currentSessionId,
            int lookback, int minSamples) {
        List<Object[]> rows = repository.responseTimeBaseline(userId, exerciseId, level, currentSessionId, lookback);
        if (rows.isEmpty() || rows.get(0)[0] == null) {
            return Optional.empty();
        }
        Object[] row = rows.get(0);
        long count = ((Number) row[1]).longValue();
        return count >= minSamples ? Optional.of(((Number) row[0]).doubleValue()) : Optional.empty();
    }

    /**
     * Cómo le fue a la persona en cada juego en esas sesiones (E2-07). Los errores son los totales del puntaje parcial
     * (E2-12); solo los juegos de secuencia los informan.
     */
    @Transactional(readOnly = true)
    public Map<UUID, GameStats> gameStats(UUID userId, List<UUID> sessionIds) {
        Map<UUID, GameStats> stats = new HashMap<>();
        if (sessionIds.isEmpty()) {
            return stats;
        }
        for (Object[] row : repository.gameStats(userId, sessionIds)) {
            Map<String, Integer> errors = new LinkedHashMap<>();
            String[] names = { "substitutions", "omissions", "insertions", "transpositions" };
            for (int i = 0; i < names.length; i++) {
                int value = ((Number) row[4 + i]).intValue();
                if (value > 0) {
                    errors.put(names[i], value);
                }
            }
            stats.put((UUID) row[0], new GameStats(((Number) row[1]).intValue(), ((Number) row[2]).doubleValue(),
                    (int) Math.round(((Number) row[3]).doubleValue()), errors));
        }
        return stats;
    }

    /** Intentos, precisión y tiempo promedio, y errores por tipo de un juego en un grupo de sesiones. */
    public record GameStats(int attempts, double avgAccuracy, int avgResponseMs, Map<String, Integer> errors) {
    }

    private Optional<Recorded> previous(UUID userId, UUID sessionId, AttemptRequest request) {
        return repository.findByUserIdAndClientAttemptId(userId, request.clientAttemptId())
                .map(existing -> {
                    if (!existing.isRetryOf(sessionId, request.sessionItemId())) {
                        throw conflict("Ese identificador de intento ya se usó para otro ejercicio.");
                    }
                    return new Recorded(AttemptResponse.from(existing), false);
                });
    }

    private static ApiException conflict(String detail) {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.ATTEMPT_CONFLICT, detail);
    }

    /** {@code created = false} cuando es un reintento de un intento ya registrado. */
    public record Recorded(AttemptResponse attempt, boolean created) {
    }
}
