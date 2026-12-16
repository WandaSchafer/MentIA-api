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
import com.mentia.performance.dto.GameLevel;
import com.mentia.performance.dto.GameOutcome;
import com.mentia.performance.dto.PerformanceSnapshot;
import com.mentia.session.domain.SessionItem;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.domain.TrainingSession;
import com.mentia.session.dto.SessionResultResponse;
import com.mentia.session.dto.SessionResultResponse.Adaptation;
import com.mentia.session.dto.SessionResultResponse.CategoryResult;
import com.mentia.session.dto.SessionResultResponse.GameResult;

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

        // Categorías y juegos en el orden en que aparecen en la sesión, con el nivel con el que se jugaron.
        Map<UUID, Integer> levelBefore = new LinkedHashMap<>();
        Map<UUID, Integer> gameLevelBefore = new LinkedHashMap<>();
        Map<UUID, UUID> categoryByGame = new HashMap<>();
        Map<UUID, UUID> gameByItem = new HashMap<>();
        Set<UUID> challenged = new LinkedHashSet<>();
        for (SessionItem item : session.getItems()) {
            boolean challenge = item.getParams() != null
                    && item.getParams().containsKey(StageChallengeRules.CHALLENGE_PARAM);
            if (challenge) {
                // El desafío de etapa (E2-11) se juega un nivel más arriba que el del juego.
                challenged.add(item.getExerciseId());
            }
            int played = challenge ? item.getDifficultyLevel() - 1 : item.getDifficultyLevel();
            levelBefore.putIfAbsent(item.getCategoryId(), played);
            gameLevelBefore.putIfAbsent(item.getExerciseId(), played);
            categoryByGame.put(item.getExerciseId(), item.getCategoryId());
            gameByItem.put(item.getId(), item.getExerciseId());
        }
        Map<UUID, List<AttemptOutcome>> byCategory = new LinkedHashMap<>();
        levelBefore.keySet().forEach(category -> byCategory.put(category, new ArrayList<>()));
        outcomes.forEach(o -> byCategory.computeIfAbsent(o.categoryId(), c -> new ArrayList<>()).add(o));
        Map<UUID, List<AttemptOutcome>> byGame = new LinkedHashMap<>();
        gameLevelBefore.keySet().forEach(game -> byGame.put(game, new ArrayList<>()));
        outcomes.forEach(o -> byGame.get(gameByItem.get(o.sessionItemId())).add(o));

        Map<UUID, List<Double>> timeRatios = timeRatios(session, byCategory);
        boolean assessment = session.getType() == SessionType.INITIAL_ASSESSMENT;
        // Probar una vez un juego bloqueado (E2-06) no mueve nivel, progreso ni ritmo.
        boolean trial = session.getType() == SessionType.TRIAL;
        Map<UUID, PaceService.Change> pace;
        Map<UUID, Integer> levelAfter = new LinkedHashMap<>();
        Map<UUID, Integer> progressBefore = new HashMap<>();
        Map<UUID, Integer> progressAfter = new HashMap<>();
        Map<UUID, SessionResultResponse.StageChallenge> challengeResults = new HashMap<>();
        Map<UUID, Integer> gameLevelAfter = new HashMap<>();
        Map<UUID, Integer> gameProgressBefore = new HashMap<>();
        Map<UUID, Integer> gameProgressAfter = new HashMap<>();
        Map<UUID, SessionResultResponse.StageChallenge> gameChallenges = new HashMap<>();
        if (assessment) {
            levelAfter.putAll(performanceService.applyInitialAssessment(userId, accuracies(byCategory)));
            performanceService.current(userId).forEach((category, snapshot) ->
                    progressAfter.put(category, snapshot.levelProgress()));
            // Cada juego de la evaluación arranca en el nivel de su área (E2-22).
            Map<UUID, GameOutcome> games = new LinkedHashMap<>();
            byGame.forEach((game, list) -> {
                UUID category = categoryByGame.get(game);
                if (!list.isEmpty() && levelAfter.containsKey(category)) {
                    games.put(game, new GameOutcome(category, levelAfter.get(category), progressAfter.get(category),
                            list.size()));
                    gameLevelAfter.put(game, levelAfter.get(category));
                    gameProgressAfter.put(game, progressAfter.get(category));
                }
            });
            performanceService.saveGames(userId, games);
            pace = paceService.calibrate(userId, timeRatios);
        } else if (trial) {
            pace = Map.of();
        } else {
            boolean supervised = authService.isSupervised(userId);
            Map<UUID, PerformanceSnapshot> current = performanceService.current(userId);
            Map<UUID, GameLevel> known = performanceService.gameLevels(userId);
            Map<UUID, List<Double>> gameRatios = timeRatios(session, byGame);
            Map<UUID, List<Double>> gameUntimed = untimedRatios(userId, session, byGame);
            // Nivel real por juego (E2-22): cada juego sube o baja solo con sus rondas.
            Map<UUID, GameOutcome> gameOutcomes = new LinkedHashMap<>();
            byGame.forEach((game, list) -> {
                if (list.isEmpty()) {
                    return;
                }
                int before = gameLevelBefore.get(game);
                UUID category = categoryByGame.get(game);
                Integer progressNow = progressAt(known.get(game), current.get(category), before);
                if (progressNow != null) {
                    gameProgressBefore.put(game, progressNow);
                }
                int progress = progressNow != null ? progressNow : adaptation.levelProgress().start();
                DifficultyEngine.Decision decision = difficultyEngine.next(before, progress,
                        activities(list, gameRatios.get(game), gameUntimed.get(game)));
                if (challenged.contains(game)) {
                    StageChallengeRules.Result outcome = challengeRules.resolve(before, meanAccuracy(list),
                            decision.points());
                    SessionResultResponse.StageChallenge result =
                            new SessionResultResponse.StageChallenge(outcome.stage(), outcome.passed());
                    gameChallenges.put(game, result);
                    challengeResults.put(category, result);
                    decision = outcome.decision();
                } else if (!supervised) {
                    // Sin desafío, el último nivel de una etapa no se pasa por puntos. El supervisado sube como siempre.
                    decision = challengeRules.gate(before, decision);
                }
                gameLevelAfter.put(game, decision.level());
                gameProgressAfter.put(game, decision.progress());
                gameOutcomes.put(game, new GameOutcome(category, decision.level(), decision.progress(), list.size()));
            });
            // El área toma el nivel más bajo de sus juegos; pasa de etapa (con su insignia) cuando pasan todos.
            Map<UUID, PerformanceService.AreaChange> areas = performanceService.recordGames(userId, gameOutcomes,
                    accuracies(byCategory), !supervised);
            byCategory.keySet().forEach(category -> {
                PerformanceService.AreaChange change = areas.get(category);
                PerformanceSnapshot snapshot = current.get(category);
                if (change != null) {
                    levelBefore.put(category, change.levelBefore());
                    levelAfter.put(category, change.levelAfter());
                    progressAfter.put(category, change.progressAfter());
                    if (change.progressBefore() != null) {
                        progressBefore.put(category, change.progressBefore());
                    }
                } else if (snapshot != null) {
                    levelBefore.put(category, snapshot.level());
                    progressBefore.put(category, snapshot.levelProgress());
                    progressAfter.put(category, snapshot.levelProgress());
                }
            });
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
        List<GameResult> games = new ArrayList<>();
        byGame.forEach((game, list) -> {
            int before = gameLevelBefore.get(game);
            games.add(new GameResult(catalogService.exercise(game).code(),
                    catalogService.categoryCode(categoryByGame.get(game)), list.size(), meanAccuracy(list),
                    before, gameLevelAfter.getOrDefault(game, before), gameProgressBefore.get(game),
                    gameProgressAfter.get(game), gameChallenges.get(game)));
        });

        int correct = (int) outcomes.stream().filter(AttemptOutcome::correct).count();
        double accuracy = meanAccuracy(outcomes);
        SessionResultResponse result = new SessionResultResponse(session.getId(), session.getType(),
                SessionStatus.COMPLETED, session.getItems().size(), outcomes.size(), correct,
                outcomes.size() - correct, accuracy,
                outcomes.stream().mapToLong(AttemptOutcome::responseTimeMs).sum(), categories, adaptations, games,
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
     * Las actividades de un juego para el motor adaptativo (BACK-10): precisión y, si hay, tiempo contra el objetivo
     * del nivel o, en juegos sin tiempo, contra el tiempo típico de la persona (E2-19).
     */
    private List<DifficultyEngine.Activity> activities(List<AttemptOutcome> list, List<Double> ratios,
            List<Double> personal) {
        List<DifficultyEngine.Activity> activities = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            double accuracy = list.get(i).accuracy();
            if (ratios.get(i) == null && personal.get(i) != null) {
                activities.add(new DifficultyEngine.Activity(accuracy, personal.get(i), untimed.tolerance()));
            } else {
                activities.add(new DifficultyEngine.Activity(accuracy, ratios.get(i)));
            }
        }
        return activities;
    }

    /**
     * Progreso con el que el juego llegó a la sesión, si se jugó en su nivel. Un juego que todavía no se jugó toma el
     * progreso de su área. Null si se jugó en otro nivel (propuesta del agente, E2-07): arranca de cero en ese nivel,
     * como al subir o bajar.
     */
    private static Integer progressAt(GameLevel game, PerformanceSnapshot area, int level) {
        if (game != null) {
            return game.level() == level ? game.levelProgress() : null;
        }
        return area != null && area.level() == level ? area.levelProgress() : null;
    }

    /**
     * Por categoría, el cociente tiempo de respuesta / tiempo objetivo de cada intento, en el mismo orden que los
     * intentos (null si el ítem no define tiempo objetivo). Por juego lo usa el motor (nivel) y por área el ritmo.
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
