package com.mentia.session;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.mentia.ai.AgentProposalService;
import com.mentia.ai.AgentSummary;
import com.mentia.ai.SessionAgent;
import com.mentia.attempt.AttemptService;
import com.mentia.auth.AuthService;
import com.mentia.catalog.Audience;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.engine.AgentProperties;
import com.mentia.engine.AgentProposal;
import com.mentia.engine.EngineProperties;
import com.mentia.engine.PaceScaler;
import com.mentia.engine.SelectionProperties;
import com.mentia.engine.StageChallengeRules;
import com.mentia.engine.UntimedProperties;
import com.mentia.performance.PaceService;
import com.mentia.performance.PerformanceService;
import com.mentia.performance.dto.PerformanceSnapshot;
import com.mentia.profile.ProfileService;
import com.mentia.profile.dto.ColorPreferences;
import com.mentia.session.domain.SessionItem;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.domain.TrainingSession;

import jakarta.annotation.PreDestroy;

/**
 * Pide la propuesta de la próxima sesión al agente (E2-07 parte 2). Corre después de que se confirma el cierre de una
 * sesión de entrenamiento, fuera del request y en segundo plano: la persona nunca espera a la IA y la IA nunca se
 * llama durante una sesión. Arma un resumen solo con datos de juego ({@link AgentSummary}) y guarda la propuesta como
 * pendiente; el motor la revisa cuando se pide la sesión.
 */
@Component
class AgentProposalTrigger {

    private static final Logger log = LoggerFactory.getLogger(AgentProposalTrigger.class);

    /** Sesiones hacia atrás que se resumen por juego. */
    private static final int SUMMARY_SESSIONS = 5;

    private final SessionAgent agent;
    private final AgentProposalService proposals;
    private final AgentProperties agentProperties;
    private final AgentSessionPlanner planner;
    private final SessionRepository repository;
    private final PerformanceService performanceService;
    private final PaceService paceService;
    private final CatalogService catalogService;
    private final ProfileService profileService;
    private final AttemptService attemptService;
    private final AuthService authService;
    private final ObjectProvider<PlayableExercisesQuery> playableQuery;
    private final StageChallengeRules challengeRules;
    private final SelectionProperties selection;
    private final UntimedProperties untimed;
    private final EngineProperties engine;
    private final TransactionTemplate transactions;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    AgentProposalTrigger(SessionAgent agent, AgentProposalService proposals, AgentProperties agentProperties,
            AgentSessionPlanner planner, SessionRepository repository, PerformanceService performanceService,
            PaceService paceService, CatalogService catalogService, ProfileService profileService,
            AttemptService attemptService, AuthService authService, ObjectProvider<PlayableExercisesQuery> playableQuery,
            StageChallengeRules challengeRules, SelectionProperties selection, UntimedProperties untimed,
            EngineProperties engine, TransactionTemplate transactions) {
        this.agent = agent;
        this.proposals = proposals;
        this.agentProperties = agentProperties;
        this.planner = planner;
        this.repository = repository;
        this.performanceService = performanceService;
        this.paceService = paceService;
        this.catalogService = catalogService;
        this.profileService = profileService;
        this.attemptService = attemptService;
        this.authService = authService;
        this.playableQuery = playableQuery;
        this.challengeRules = challengeRules;
        this.selection = selection;
        this.untimed = untimed;
        this.engine = engine;
        this.transactions = transactions;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSessionCompleted(SessionCompletedEvent event) {
        if (event.type() != SessionType.TRAINING || !agent.active()) {
            return;
        }
        executor.submit(() -> {
            try {
                proposeNow(event.userId());
            } catch (RuntimeException e) {
                log.warn("No se pudo pedir la propuesta del agente: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** Arma el resumen, pide la propuesta y la guarda como pendiente. Devuelve si quedó una propuesta guardada. */
    boolean proposeNow(UUID userId) {
        boolean supervised = authService.isSupervised(userId);
        Prepared prepared = transactions.execute(status -> prepare(userId, supervised));
        if (prepared == null) {
            return false;
        }
        Optional<AgentProposal> proposal = agent.propose(userId, supervised, prepared.summary());
        proposal.ifPresent(p -> proposals.save(userId,
                supervised ? AgentProposalService.Profile.SUPERVISED : AgentProposalService.Profile.COMMON, p,
                prepared.levels()));
        return proposal.isPresent();
    }

    private record Prepared(AgentSummary summary, Map<String, Integer> levels) {
    }

    private Prepared prepare(UUID userId, boolean supervised) {
        Map<UUID, PerformanceSnapshot> performance = performanceService.current(userId);
        if (performance.isEmpty()) {
            return null;
        }
        Map<UUID, Double> pace = paceService.multipliers(userId);
        ColorPreferences colors = profileService.colorPreferences(userId);
        PlayableExercisesQuery playableSource = playableQuery.getIfAvailable();
        Set<UUID> playable = playableSource != null ? playableSource.playableExercises(userId) : null;
        Set<UUID> played = new HashSet<>(repository.findPlayedExerciseIds(userId));
        Map<String, List<Double>> recent = planner.recentAccuracies(userId);

        List<TrainingSession> sessions = repository.findByUserIdAndTypeAndStatusOrderByFinishedAtDesc(userId,
                SessionType.TRAINING, SessionStatus.COMPLETED, PageRequest.of(0, SUMMARY_SESSIONS));
        Map<UUID, AttemptService.GameStats> stats = attemptService.gameStats(userId,
                sessions.stream().map(TrainingSession::getId).toList());
        List<String> lastGames = sessions.isEmpty() ? List.of() : sessions.get(0).getItems().stream()
                .sorted(Comparator.comparingInt(SessionItem::getPosition))
                .map(item -> catalogService.exercise(item.getExerciseId()).code())
                .toList();

        List<AgentSummary.Area> areas = new ArrayList<>();
        List<AgentSummary.Game> games = new ArrayList<>();
        Map<String, Integer> levels = new LinkedHashMap<>();
        for (CategoryRef category : catalogService.activeMvpCategories()) {
            PerformanceSnapshot snapshot = performance.get(category.id());
            int level = snapshot != null ? snapshot.level() : engine.initialLevel();
            double areaPace = paceService.multiplier(pace, category.id());
            levels.put(category.code(), level);
            List<Double> accuracies = recent.getOrDefault(category.code(), List.of());
            areas.add(new AgentSummary.Area(category.code(), level,
                    snapshot != null ? snapshot.levelProgress() : 50, areaPace,
                    !supervised && challengeRules.enabled() && challengeRules.atStageEnd(level),
                    accuracies.subList(0, Math.min(accuracies.size(), SUMMARY_SESSIONS))));
            for (ExerciseDefinition exercise : catalogService.activeExercises(category.code())) {
                if ((playable != null && !playable.contains(exercise.id()))
                        || (colors.hideColorGames() && exercise.colorDependent())) {
                    continue;
                }
                AttemptService.GameStats game = stats.get(exercise.id());
                games.add(new AgentSummary.Game(exercise.code(), category.code(), played.contains(exercise.id()),
                        game != null ? game.attempts() : 0, game != null ? round(game.avgAccuracy()) : null,
                        game != null ? game.avgResponseMs() : null, referenceMs(userId, exercise, level, areaPace, supervised),
                        game != null ? game.errors() : Map.of()));
            }
        }
        AgentSummary summary = new AgentSummary(profileService.sessionMinutes(userId), selection.maxItems(),
                selection.maxPerExercise(), agentProperties.profile(supervised).maxLevelStep(), areas, games,
                lastGames);
        return new Prepared(summary, levels);
    }

    /** Tiempo objetivo del juego con el ritmo del área o, en los juegos sin tiempo, el tiempo típico de la persona. */
    private Integer referenceMs(UUID userId, ExerciseDefinition exercise, int level, double pace,
            boolean supervised) {
        LevelDefinition definition = PaceScaler.apply(
                catalogService.level(exercise.id(), level, Audience.of(supervised)), pace);
        if (definition.targetResponseMs() != null) {
            return definition.targetResponseMs();
        }
        return attemptService.responseTimeBaseline(userId, exercise.id(), level, new UUID(0, 0), untimed.lookback(),
                untimed.minSamples()).map(v -> (int) Math.round(v)).orElse(null);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
