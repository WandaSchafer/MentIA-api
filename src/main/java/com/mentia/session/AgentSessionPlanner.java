package com.mentia.session;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.mentia.ai.AgentProposalService;
import com.mentia.ai.AgentProposalService.Pending;
import com.mentia.ai.AgentProposalService.Status;
import com.mentia.catalog.Audience;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.VariantSelector;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.engine.AgentProperties;
import com.mentia.engine.PaceScaler;
import com.mentia.engine.ProposalValidator;
import com.mentia.engine.SelectionProperties;
import com.mentia.engine.StageChallengeRules;
import com.mentia.performance.PaceService;
import com.mentia.performance.dto.PerformanceSnapshot;
import com.mentia.session.domain.PlannedItem;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.domain.TrainingSession;

/**
 * Usa la propuesta pendiente del agente para armar la sesión, si pasa la revisión del motor (E2-07). Nunca llama a
 * la IA: la propuesta se hizo entre sesiones. Si no hay propuesta, está en modo prueba, quedó vieja o no pasa la
 * revisión, devuelve una decisión sin ítems y la sesión la arma el motor con sus reglas.
 */
@Component
class AgentSessionPlanner {

    private static final Logger log = LoggerFactory.getLogger(AgentSessionPlanner.class);

    /** Sesiones hacia atrás que se miran para las rachas por área del perfil del supervisado. */
    private static final int HISTORY_SESSIONS = 10;

    private final AgentProposalService proposals;
    private final AgentProperties agent;
    private final ProposalValidator validator;
    private final StageChallengeRules challengeRules;
    private final SelectionProperties selection;
    private final CatalogService catalogService;
    private final VariantSelector variantSelector;
    private final PaceService paceService;
    private final SessionRepository repository;
    private final RandomGenerator random;
    private final Clock clock;

    AgentSessionPlanner(AgentProposalService proposals, AgentProperties agent, ProposalValidator validator,
            StageChallengeRules challengeRules, SelectionProperties selection, CatalogService catalogService,
            VariantSelector variantSelector, PaceService paceService, SessionRepository repository,
            RandomGenerator random, Clock clock) {
        this.proposals = proposals;
        this.agent = agent;
        this.validator = validator;
        this.challengeRules = challengeRules;
        this.selection = selection;
        this.catalogService = catalogService;
        this.variantSelector = variantSelector;
        this.paceService = paceService;
        this.repository = repository;
        this.random = random;
        this.clock = clock;
    }

    /**
     * Qué pasó con la propuesta. {@code items} vacío: la sesión la arma el motor. {@code proposalId} null: no había
     * propuesta para revisar.
     */
    record Decision(UUID proposalId, Status status, String note, List<PlannedItem> items, String reason) {

        static Decision none() {
            return new Decision(null, null, null, List.of(), null);
        }

        boolean used() {
            return status == Status.USED;
        }
    }

    /** Lo que la generación ya calculó para esta sesión. */
    record Inputs(UUID userId, boolean supervised, int budgetSeconds, Map<UUID, PerformanceSnapshot> performance,
            Map<UUID, Double> pace, Map<String, UUID> categoryIdByCode, Map<String, ExerciseDefinition> allowedGames,
            Map<UUID, Integer> gameLevels, String palette) {
    }

    Decision plan(Inputs in) {
        if (!agent.enabled()) {
            return Decision.none();
        }
        Optional<Pending> found;
        try {
            found = proposals.pending(in.userId());
        } catch (RuntimeException e) {
            log.warn("No se pudo leer la propuesta del agente: {}", e.getClass().getSimpleName());
            return Decision.none();
        }
        if (found.isEmpty()) {
            return Decision.none();
        }
        Pending pending = found.get();
        Instant now = Instant.now(clock);

        Optional<Instant> first = proposals.firstProposalAt(in.userId());
        if (first.isPresent() && first.get().plus(agent.trialPeriod()).isAfter(now)) {
            return fallback(pending, Status.TRIAL, "Modo prueba: la sesión la arma el motor.");
        }
        if (pending.createdAt().plus(agent.maxAge()).isBefore(now)) {
            return fallback(pending, Status.EXPIRED, "La propuesta es más vieja que el máximo.");
        }
        if ((pending.profile() == AgentProposalService.Profile.SUPERVISED) != in.supervised()) {
            return fallback(pending, Status.EXPIRED, "Cambió el tipo de usuario desde la propuesta.");
        }
        Map<String, Integer> levelsNow = new HashMap<>();
        in.categoryIdByCode().forEach((code, id) -> {
            PerformanceSnapshot snapshot = in.performance().get(id);
            if (snapshot != null) {
                levelsNow.put(code, snapshot.level());
            }
        });
        for (Map.Entry<String, Integer> entry : levelsNow.entrySet()) {
            Integer before = pending.basedOnLevels().get(entry.getKey());
            if (before != null && !before.equals(entry.getValue())) {
                return fallback(pending, Status.EXPIRED, "Cambió el nivel de " + entry.getKey()
                        + " desde la propuesta.");
            }
        }

        ProposalValidator.Result result = validator.validate(pending.proposal(), context(in, levelsNow));
        if (!result.accepted()) {
            return fallback(pending, Status.REJECTED, result.rejection());
        }
        List<PlannedItem> items = items(in, result, levelsNow);
        if (items.isEmpty()) {
            return fallback(pending, Status.REJECTED, "Ningún juego de la propuesta entra en el tiempo de la sesión.");
        }
        // El ritmo que pasó la revisión queda como el ritmo del área, igual que el que ajusta el motor (E2-05).
        result.pace().forEach((code, value) -> paceService.set(in.userId(), in.categoryIdByCode().get(code), value));
        String note = result.notes().isEmpty() ? "Propuesta usada." : String.join(" ", result.notes());
        return new Decision(pending.id(), Status.USED, note, items, result.reason());
    }

    /** Registra lo que decidió el motor, con la sesión que salió (si salió de la propuesta). */
    void record(Decision decision, UUID sessionId) {
        if (decision.proposalId() != null) {
            proposals.decide(decision.proposalId(), decision.status(), decision.note(),
                    decision.used() ? sessionId : null);
        }
    }

    private static Decision fallback(Pending pending, Status status, String note) {
        return new Decision(pending.id(), status, note, List.of(), null);
    }

    private ProposalValidator.Context context(Inputs in, Map<String, Integer> levelsNow) {
        Map<String, List<Double>> recent = recentAccuracies(in.userId());
        Map<String, ProposalValidator.Area> areas = new LinkedHashMap<>();
        in.categoryIdByCode().forEach((code, id) -> {
            PerformanceSnapshot snapshot = in.performance().get(id);
            int level = levelsNow.getOrDefault(code, snapshot != null ? snapshot.level() : 1);
            boolean gate = !in.supervised() && challengeRules.enabled() && challengeRules.atStageEnd(level);
            areas.put(code, new ProposalValidator.Area(level, paceService.multiplier(in.pace(), id), gate,
                    recent.getOrDefault(code, List.of())));
        });
        Set<UUID> played = new HashSet<>(repository.findPlayedExerciseIds(in.userId()));
        Map<String, ProposalValidator.Game> games = new LinkedHashMap<>();
        in.allowedGames().forEach((code, exercise) -> games.put(code,
                new ProposalValidator.Game(exercise.categoryCode(), played.contains(exercise.id()))));
        return new ProposalValidator.Context(areas, games, in.supervised(), selection.maxPerExercise(),
                selection.maxItems());
    }

    /**
     * Ítems en el orden propuesto, con el nivel y el ritmo revisados. El paso de nivel que pasó la revisión es por área
     * y se aplica al nivel real de cada juego (E2-22); un juego en el último nivel de su etapa no sube (lo pasa el
     * desafío), salvo para el supervisado. Deja afuera los que no entran en el tiempo.
     */
    private List<PlannedItem> items(Inputs in, ProposalValidator.Result result, Map<String, Integer> levelsNow) {
        List<PlannedItem> items = new ArrayList<>();
        int used = 0;
        for (String code : result.games()) {
            ExerciseDefinition exercise = in.allowedGames().get(code);
            UUID categoryId = exercise.categoryId();
            int areaLevel = levelsNow.getOrDefault(exercise.categoryCode(), result.levels().get(exercise.categoryCode()));
            int step = result.levels().get(exercise.categoryCode()) - areaLevel;
            int gameLevel = in.gameLevels().getOrDefault(exercise.id(), areaLevel);
            if (step > 0 && !in.supervised() && challengeRules.enabled() && challengeRules.atStageEnd(gameLevel)) {
                step = 0;
            }
            int level = Math.max(1, gameLevel + step);
            double pace = result.pace().getOrDefault(exercise.categoryCode(),
                    paceService.multiplier(in.pace(), categoryId));
            LevelDefinition definition = PaceScaler.apply(catalogService.level(exercise.id(), level,
                    Audience.of(in.supervised())), pace);
            if (!items.isEmpty() && used + definition.estimatedSeconds() > in.budgetSeconds()) {
                continue;
            }
            used += definition.estimatedSeconds();
            UUID variantId = variantSelector.pick(in.userId(), exercise.id(), level, in.palette(),
                    Audience.of(in.supervised())).id();
            items.add(new PlannedItem(exercise.id(), variantId, categoryId, level, random.nextLong(),
                    definition.params(), definition.estimatedSeconds(), definition.targetResponseMs()));
        }
        return items;
    }

    /** Precisión de cada área en las últimas sesiones de entrenamiento en que se jugó, de la más reciente a la más vieja. */
    Map<String, List<Double>> recentAccuracies(UUID userId) {
        Map<String, List<Double>> byArea = new HashMap<>();
        List<TrainingSession> sessions = repository.findByUserIdAndTypeAndStatusOrderByFinishedAtDesc(userId,
                SessionType.TRAINING, SessionStatus.COMPLETED, PageRequest.of(0, HISTORY_SESSIONS));
        for (TrainingSession session : sessions) {
            Object categories = session.getResult() == null ? null : session.getResult().get("categories");
            if (!(categories instanceof List<?> list)) {
                continue;
            }
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> map && map.get("accuracy") instanceof Number accuracy
                        && map.get("itemsCompleted") instanceof Number done && done.intValue() > 0) {
                    byArea.computeIfAbsent(String.valueOf(map.get("category")), c -> new ArrayList<>())
                            .add(accuracy.doubleValue());
                }
            }
        }
        return byArea;
    }
}
