package com.mentia.session;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mentia.attempt.AttemptService;
import com.mentia.auth.AuthService;
import com.mentia.attempt.dto.AttemptOutcome;
import com.mentia.catalog.CatalogService;
import com.mentia.engine.AdaptationProperties;
import com.mentia.engine.DifficultyEngine;
import com.mentia.engine.ModifierPicker;
import com.mentia.engine.StageChallengeRules;
import com.mentia.engine.UntimedProperties;
import com.mentia.performance.PaceService;
import com.mentia.performance.PerformanceService;
import com.mentia.performance.dto.CategoryOutcome;
import com.mentia.performance.dto.PerformanceSnapshot;
import com.mentia.session.domain.SessionItem;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.domain.TrainingSession;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.Adaptation;
import com.mentia.session.dto.SessionResultResponse.CategoryResult;

/**
 * Cierre y abandono de sesiones (BACK-13). Al completar consolida los intentos, ajusta niveles (evaluación inicial:
 * nivel de partida; entrenamiento: motor adaptativo), actualiza el desempeño, compara con la sesión anterior,
 * guarda el snapshot del resultado y publica {@link SessionCompletedEvent}.
 */
@Service
public class SessionLifecycleService {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final SessionRepository repository;
    private final ObjectProvider<SessionRewardsQuery> rewardsQuery;
    private final SessionService sessionService;
    private final AttemptService attemptService;
    private final PerformanceService performanceService;
    private final CatalogService catalogService;
    private final DifficultyEngine difficultyEngine;
    private final AdaptationProperties adaptation;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final PaceService paceService;
    private final SessionFeedbackService feedbackService;
    private final StageChallengeRules challengeRules;
    private final AuthService authService;
    private final UntimedProperties untimed;

    public SessionLifecycleService(SessionRepository repository, ObjectProvider<SessionRewardsQuery> rewardsQuery,
            SessionService sessionService, AttemptService attemptService,
            PerformanceService performanceService, CatalogService catalogService, DifficultyEngine difficultyEngine,
            AdaptationProperties adaptation, ApplicationEventPublisher events, ObjectMapper objectMapper, Clock clock,
            PaceService paceService, SessionFeedbackService feedbackService, StageChallengeRules challengeRules,
            AuthService authService, UntimedProperties untimed) {
        this.untimed = untimed;
        this.challengeRules = challengeRules;
        this.authService = authService;
        this.feedbackService = feedbackService;
        this.paceService = paceService;
        this.repository = repository;
        this.rewardsQuery = rewardsQuery;
        this.sessionService = sessionService;
        this.attemptService = attemptService;
        this.performanceService = performanceService;
        this.catalogService = catalogService;
        this.difficultyEngine = difficultyEngine;
        this.adaptation = adaptation;
        this.events = events;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public SessionResultResponse complete(UUID userId, UUID sessionId) {
        TrainingSession session = sessionService.load(userId, sessionId);
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw SessionService.stateInvalid("Solo se puede cerrar una sesión en curso.");
        }
        Instant now = Instant.now(clock);
        List<AttemptOutcome> outcomes = attemptService.outcomes(sessionId);

        // Categorías en el orden en que aparecen en la sesión, con el nivel con el que se jugaron.
        Map<UUID, Integer> levelBefore = new LinkedHashMap<>();
        Set<UUID> challenged = new LinkedHashSet<>();
        for (SessionItem item : session.getItems()) {
            boolean challenge = item.getParams() != null
                    && item.getParams().containsKey(StageChallengeRules.CHALLENGE_PARAM);
            if (challenge) {
                // El desafío de etapa (E2-11) se juega un nivel más arriba que el del área.
                challenged.add(item.getCategoryId());
            }
            levelBefore.putIfAbsent(item.getCategoryId(),
                    challenge ? item.getDifficultyLevel() - 1 : item.getDifficultyLevel());
        }
        Map<UUID, List<AttemptOutcome>> byCategory = new LinkedHashMap<>();
        levelBefore.keySet().forEach(category -> byCategory.put(category, new ArrayList<>()));
        outcomes.forEach(o -> byCategory.computeIfAbsent(o.categoryId(), c -> new ArrayList<>()).add(o));

        Map<UUID, List<Double>> timeRatios = timeRatios(session, byCategory);
        boolean assessment = session.getType() == SessionType.INITIAL_ASSESSMENT;
        // Probar una vez un juego bloqueado (E2-06) no mueve nivel, progreso ni ritmo.
        boolean trial = session.getType() == SessionType.TRIAL;
        Map<UUID, PaceService.Change> pace;
        Map<UUID, Integer> levelAfter = new LinkedHashMap<>();
        Map<UUID, Integer> progressBefore = new HashMap<>();
        Map<UUID, Integer> progressAfter = new HashMap<>();
        Map<UUID, SessionResultResponse.StageChallenge> challengeResults = new HashMap<>();
        if (assessment) {
            levelAfter.putAll(performanceService.applyInitialAssessment(userId, accuracies(byCategory)));
            performanceService.current(userId).forEach((category, snapshot) ->
                    progressAfter.put(category, snapshot.levelProgress()));
            pace = paceService.calibrate(userId, timeRatios);
        } else if (trial) {
            pace = Map.of();
        } else {
            Map<UUID, PerformanceSnapshot> current = performanceService.current(userId);
            Map<UUID, DifficultyEngine.Decision> decisions = adaptLevels(levelBefore, current, byCategory, timeRatios,
                    untimedRatios(userId, session, byCategory));
            boolean supervised = authService.isSupervised(userId);
            decisions.replaceAll((category, decision) -> {
                int before = levelBefore.get(category);
                if (challenged.contains(category) && !byCategory.get(category).isEmpty()) {
                    StageChallengeRules.Result outcome = challengeRules.resolve(before,
                            meanAccuracy(byCategory.get(category)), decision.points());
                    challengeResults.put(category,
                            new SessionResultResponse.StageChallenge(outcome.stage(), outcome.passed()));
                    if (outcome.passed()) {
                        performanceService.awardStageBadge(userId, category, outcome.stage());
                    }
                    return outcome.decision();
                }
                // Sin desafío, el último nivel de una etapa no se pasa por puntos. El supervisado sube como siempre.
                return supervised ? decision : challengeRules.gate(before, decision);
            });
            Map<UUID, CategoryOutcome> sessionOutcomes = new LinkedHashMap<>();
            decisions.forEach((category, decision) -> {
                levelAfter.put(category, decision.level());
                progressAfter.put(category, decision.progress());
                if (current.containsKey(category)) {
                    progressBefore.put(category, current.get(category).levelProgress());
                }
                sessionOutcomes.put(category, new CategoryOutcome(accuracies(byCategory).get(category),
                        decision.level(), decision.progress()));
            });
            performanceService.recordSession(userId, sessionOutcomes);
            Map<UUID, PaceService.SessionSample> samples = new LinkedHashMap<>();
            byCategory.forEach((category, list) -> samples.put(category,
                    new PaceService.SessionSample(timeRatios.get(category), meanAccuracy(list))));
            pace = paceService.adjust(userId, samples);
        }

        List<CategoryResult> categories = new ArrayList<>();
        List<Adaptation> adaptations = new ArrayList<>();
        byCategory.forEach((categoryId, categoryOutcomes) -> {
            String code = catalogService.categoryCode(categoryId);
            int before = levelBefore.getOrDefault(categoryId, levelAfter.get(categoryId));
            int after = levelAfter.getOrDefault(categoryId, before);
            PaceService.Change paceChange = pace.get(categoryId);
            categories.add(new CategoryResult(code, categoryOutcomes.size(), meanAccuracy(categoryOutcomes),
                    meanResponseTime(categoryOutcomes), before, after, progressBefore.get(categoryId),
                    progressAfter.get(categoryId), paceChange != null ? paceChange.before() : null,
                    paceChange != null ? paceChange.after() : null, challengeResults.get(categoryId)));
            adaptations.add(Adaptation.between(code, before, after));
        });

        int correct = (int) outcomes.stream().filter(AttemptOutcome::correct).count();
        double accuracy = meanAccuracy(outcomes);
        SessionResultResponse result = new SessionResultResponse(session.getId(), session.getType(),
                SessionStatus.COMPLETED, session.getItems().size(), outcomes.size(), correct,
                outcomes.size() - correct, accuracy,
                outcomes.stream().mapToLong(AttemptOutcome::responseTimeMs).sum(), categories, adaptations,
                comparison(userId, session.getType(), accuracy), null, null);

        // Primero se cierra la sesión y se avisa; después se leen las recompensas que dejaron los listeners.
        session.complete(now, objectMapper.convertValue(result, MAP));
        Set<String> practiced = new LinkedHashSet<>();
        categories.stream().filter(c -> c.itemsCompleted() > 0).forEach(c -> practiced.add(c.category()));
        events.publishEvent(new SessionCompletedEvent(userId, sessionId, session.getType(), outcomes.size(), accuracy,
                practiced, now));
        if (assessment) {
            events.publishEvent(new AssessmentCompletedEvent(userId, sessionId, now));
        }

        SessionRewardsQuery rewards = rewardsQuery.getIfAvailable();
        if (rewards != null) {
            Optional<SessionResultResponse.Rewards> earned = rewards.rewardsFor(sessionId);
            if (earned.isPresent()) {
                result = result.withGamification(earned.get());
            }
        }
        // E2-17: la sesión ya está cerrada, así que la IA se llama entre sesiones. Nunca cambia el entrenamiento.
        result = result.withFeedback(feedbackService.feedback(userId, result));
        session.replaceResult(objectMapper.convertValue(result, MAP));
        return result;
    }

    /** Abandona una sesión abierta. No actualiza el desempeño; los intentos ya registrados quedan en el historial. */
    @Transactional
    public void abandon(UUID userId, UUID sessionId) {
        TrainingSession session = sessionService.load(userId, sessionId);
        if (!session.isOpen()) {
            throw SessionService.stateInvalid("Esta sesión ya está cerrada.");
        }
        Instant now = Instant.now(clock);
        session.abandon(now);
        events.publishEvent(new SessionAbandonedEvent(userId, sessionId, session.getType(), now));
    }

    /** El resultado guardado al completar la sesión. */
    @Transactional(readOnly = true)
    public Map<String, Object> result(UUID userId, UUID sessionId) {
        TrainingSession session = sessionService.load(userId, sessionId);
        if (session.getStatus() != SessionStatus.COMPLETED) {
            throw SessionService.stateInvalid("La sesión todavía no tiene resultado: no está completada.");
        }
        return session.getResult();
    }

    /** Contra la última sesión completada del mismo tipo; null si es la primera. */
    private SessionResultResponse.Comparison comparison(UUID userId, SessionType type, double accuracy) {
        return repository.findFirstByUserIdAndTypeAndStatusOrderByFinishedAtDesc(userId, type, SessionStatus.COMPLETED)
                .map(TrainingSession::getResult)
                .map(previous -> previous.get("accuracy"))
                .filter(Number.class::isInstance)
                .map(previous -> {
                    double previousAccuracy = ((Number) previous).doubleValue();
                    return new SessionResultResponse.Comparison(previousAccuracy, accuracy - previousAccuracy);
                })
                .orElse(null);
    }

    /**
     * Nivel y progreso con los que sigue cada categoría según el motor adaptativo (BACK-10): cada actividad suma o
     * resta puntos sobre el progreso con el que la categoría llegó a la sesión.
     */
    private Map<UUID, DifficultyEngine.Decision> adaptLevels(Map<UUID, Integer> levelBefore,
            Map<UUID, PerformanceSnapshot> current, Map<UUID, List<AttemptOutcome>> byCategory,
            Map<UUID, List<Double>> timeRatios, Map<UUID, List<Double>> untimedRatios) {
        Map<UUID, DifficultyEngine.Decision> decisions = new LinkedHashMap<>();
        byCategory.forEach((categoryId, list) -> {
            List<Double> ratios = timeRatios.get(categoryId);
            List<Double> personal = untimedRatios.get(categoryId);
            List<DifficultyEngine.Activity> activities = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                double accuracy = list.get(i).accuracy();
                if (ratios.get(i) == null && personal.get(i) != null) {
                    activities.add(new DifficultyEngine.Activity(accuracy, personal.get(i), untimed.tolerance()));
                } else {
                    activities.add(new DifficultyEngine.Activity(accuracy, ratios.get(i)));
                }
            }
            PerformanceSnapshot snapshot = current.get(categoryId);
            // Si la sesión se jugó en otro nivel que el del área (propuesta del agente, E2-07), arranca de cero en
            // ese nivel, como al subir o bajar.
            int progress = snapshot != null && snapshot.level() == levelBefore.get(categoryId)
                    ? snapshot.levelProgress() : adaptation.levelProgress().start();
            decisions.put(categoryId, difficultyEngine.next(levelBefore.get(categoryId), progress, activities));
        });
        return decisions;
    }

    /**
     * Por categoría, el cociente tiempo de respuesta / tiempo objetivo de cada intento, en el mismo orden que los
     * intentos (null si el ítem no define tiempo objetivo). Lo usan el motor (nivel) y el ritmo.
     */
    private static Map<UUID, List<Double>> timeRatios(TrainingSession session,
            Map<UUID, List<AttemptOutcome>> byCategory) {
        Map<UUID, Integer> targetByItem = new HashMap<>();
        session.getItems().forEach(item -> {
            if (item.getTargetResponseMs() != null && item.getTargetResponseMs() > 0) {
                targetByItem.put(item.getId(), item.getTargetResponseMs());
            }
        });
        Map<UUID, List<Double>> ratios = new LinkedHashMap<>();
        byCategory.forEach((category, list) -> {
            List<Double> values = new ArrayList<>();
            for (AttemptOutcome o : list) {
                Integer target = targetByItem.get(o.sessionItemId());
                values.add(target != null ? (double) o.responseTimeMs() / target : null);
            }
            ratios.put(category, values);
        });
        return ratios;
    }

    /**
     * Juegos sin tiempo para responder (E2-19): por categoría, el cociente tiempo de respuesta / tiempo típico de la
     * misma persona en ese juego y nivel, en el mismo orden que los intentos. Null si el ítem tiene tiempo objetivo o
     * contrarreloj, o si la persona todavía no tiene un tiempo típico. Lo usa solo el motor: el ritmo (E2-05) sigue
     * saliendo de los juegos con tiempo objetivo.
     */
    private Map<UUID, List<Double>> untimedRatios(UUID userId, TrainingSession session,
            Map<UUID, List<AttemptOutcome>> byCategory) {
        Map<UUID, Double> baselineByItem = new HashMap<>();
        if (untimed.enabled()) {
            session.getItems().forEach(item -> {
                boolean timed = item.getTargetResponseMs() != null && item.getTargetResponseMs() > 0;
                boolean countdown = item.getParams() != null
                        && item.getParams().containsKey(ModifierPicker.ROUND_LIMIT_PARAM);
                if (!timed && !countdown) {
                    attemptService.responseTimeBaseline(userId, item.getExerciseId(), item.getDifficultyLevel(),
                            session.getId(), untimed.lookback(), untimed.minSamples())
                            .filter(baseline -> baseline > 0)
                            .ifPresent(baseline -> baselineByItem.put(item.getId(), baseline));
                }
            });
        }
        Map<UUID, List<Double>> ratios = new LinkedHashMap<>();
        byCategory.forEach((category, list) -> {
            List<Double> values = new ArrayList<>();
            for (AttemptOutcome o : list) {
                Double baseline = baselineByItem.get(o.sessionItemId());
                values.add(baseline != null ? o.responseTimeMs() / baseline : null);
            }
            ratios.put(category, values);
        });
        return ratios;
    }

    private static Map<UUID, List<Double>> accuracies(Map<UUID, List<AttemptOutcome>> byCategory) {
        Map<UUID, List<Double>> accuracies = new LinkedHashMap<>();
        byCategory.forEach((category, list) -> accuracies.put(category,
                list.stream().map(AttemptOutcome::accuracy).toList()));
        return accuracies;
    }

    private static double meanAccuracy(List<AttemptOutcome> outcomes) {
        return outcomes.stream().mapToDouble(AttemptOutcome::accuracy).average().orElse(0.0);
    }

    private static Integer meanResponseTime(List<AttemptOutcome> outcomes) {
        return outcomes.isEmpty() ? null
                : (int) Math.round(outcomes.stream().mapToInt(AttemptOutcome::responseTimeMs).average().orElseThrow());
    }
}
