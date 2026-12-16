package com.mentia.performance;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.StageService;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.StageResponse;
import com.mentia.engine.AdaptationProperties;
import com.mentia.engine.EngineProperties;
import com.mentia.engine.StageChallengeRules;
import com.mentia.performance.domain.PerformanceProfile;
import com.mentia.performance.dto.CategoryOutcome;
import com.mentia.performance.dto.GameLevel;
import com.mentia.performance.dto.GameOutcome;
import com.mentia.performance.dto.PerformanceProfileResponse;
import com.mentia.performance.dto.PerformanceSnapshot;

/**
 * Perfil de desempeño por categoría. En BACK-07 fija el punto de partida; BACK-08 suma la actualización
 * después de cada sesión y la consulta.
 */
@Service
public class PerformanceService {

    private final PerformanceRepository repository;
    private final InitialLevelPolicy initialLevelPolicy;
    private final CatalogService catalogService;
    private final EngineProperties engine;
    private final AdaptationProperties adaptation;
    private final Clock clock;
    private final PaceService paceService;
    private final StageService stageService;
    private final StageBadgeStore badgeStore;
    private final StageChallengeRules challengeRules;
    private final AuthService authService;
    private final GameLevelStore gameLevels;

    public PerformanceService(PerformanceRepository repository, InitialLevelPolicy initialLevelPolicy,
            CatalogService catalogService, EngineProperties engine, AdaptationProperties adaptation, Clock clock,
            PaceService paceService, StageService stageService, StageBadgeStore badgeStore,
            StageChallengeRules challengeRules, AuthService authService, GameLevelStore gameLevels) {
        this.gameLevels = gameLevels;
        this.badgeStore = badgeStore;
        this.challengeRules = challengeRules;
        this.authService = authService;
        this.stageService = stageService;
        this.paceService = paceService;
        this.repository = repository;
        this.initialLevelPolicy = initialLevelPolicy;
        this.catalogService = catalogService;
        this.engine = engine;
        this.adaptation = adaptation;
        this.clock = clock;
    }

    /**
     * Nivel y score iniciales (con el progreso en el medio del nivel) a partir de las precisiones de la evaluación. Una categoría sin intentos
     * se toma como precisión 0. Reemplaza cualquier punto de partida anterior (por ejemplo, si se repite).
     *
     * @return nivel inicial por categoría
     */
    @Transactional
    public Map<UUID, Integer> applyInitialAssessment(UUID userId, Map<UUID, List<Double>> accuraciesByCategory) {
        Instant now = Instant.now(clock);
        Map<UUID, Integer> levels = new LinkedHashMap<>();
        accuraciesByCategory.forEach((categoryId, accuracies) -> {
            double accuracy = accuracies.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            int level = initialLevelPolicy.levelFor(accuracy);
            setStartingPoint(userId, categoryId, initialLevelPolicy.scoreFor(accuracy), level, accuracies.size(), now);
            // Si repite la evaluación, los juegos que ya jugó vuelven al nivel del área (E2-22).
            gameLevels.resetCategory(userId, categoryId, level, adaptation.levelProgress().start(), now);
            levels.put(categoryId, level);
        });
        return levels;
    }

    /** Punto de partida sin evaluación (herramienta de debug para admins): nivel mínimo y score 0. */
    @Transactional
    public void applyDefaultLevels(UUID userId, Collection<UUID> categoryIds) {
        Instant now = Instant.now(clock);
        categoryIds.forEach(categoryId -> setStartingPoint(userId, categoryId, 0.0, engine.levelMin(), 0, now));
    }

    /**
     * Actualiza score (media móvil con {@code ema-alpha}), nivel y progreso de cada categoría después de una sesión.
     * Una categoría sin intentos no cambia. Si todavía no tenía perfil (por ejemplo, una categoría agregada
     * después de la evaluación), arranca con el score de esta sesión.
     */
    @Transactional
    public void recordSession(UUID userId, Map<UUID, CategoryOutcome> outcomes) {
        Instant now = Instant.now(clock);
        outcomes.forEach((categoryId, outcome) -> {
            if (outcome.accuracies().isEmpty()) {
                return;
            }
            double sessionScore = initialLevelPolicy.scoreFor(
                    outcome.accuracies().stream().mapToDouble(Double::doubleValue).average().orElseThrow());
            int level = engine.clamp(outcome.newLevel());
            repository.findById(new PerformanceProfile.Key(userId, categoryId)).ifPresentOrElse(
                    profile -> profile.recordSession(sessionScore, outcome.accuracies().size(), level,
                            outcome.newProgress(), engine.emaAlpha(), now),
                    () -> repository.save(new PerformanceProfile(userId, categoryId, sessionScore, level,
                            outcome.newProgress(), outcome.accuracies().size(), now)));
        });
    }

    /** Nivel real de los juegos que la persona ya jugó (E2-22), por juego. */
    @Transactional(readOnly = true)
    public Map<UUID, GameLevel> gameLevels(UUID userId) {
        return gameLevels.byExercise(userId);
    }

    /**
     * Guarda el nivel y el progreso con los que sigue cada juego y suma sus rondas (E2-22), sin tocar el área. Lo usa
     * la evaluación inicial, que fija el nivel del área por su cuenta.
     */
    @Transactional
    public void saveGames(UUID userId, Map<UUID, GameOutcome> outcomes) {
        Instant now = Instant.now(clock);
        outcomes.forEach((exerciseId, outcome) -> gameLevels.save(userId, exerciseId, outcome.categoryId(),
                engine.clamp(outcome.newLevel()), outcome.newProgress(), outcome.rounds(), now));
    }

    /**
     * Cierra una sesión de entrenamiento con nivel real por juego (E2-22): guarda cada juego y recalcula sus áreas.
     * El nivel del área es el más bajo de sus juegos activos ya jugados, con el progreso de ese juego; el score sigue
     * siendo la media móvil del área ({@link #recordSession}). Si el área pasa el último nivel de una etapa, gana la
     * insignia de esa etapa ({@code awardBadges}; nunca el supervisado).
     *
     * @param accuracies precisiones de la sesión por área
     * @return cómo quedó cada área que se jugó
     */
    @Transactional
    public Map<UUID, AreaChange> recordGames(UUID userId, Map<UUID, GameOutcome> outcomes,
            Map<UUID, List<Double>> accuracies, boolean awardBadges) {
        Map<UUID, PerformanceSnapshot> before = current(userId);
        saveGames(userId, outcomes);
        Map<UUID, GameLevel> games = gameLevels.byExercise(userId);
        Instant now = Instant.now(clock);
        Map<UUID, CategoryOutcome> areaOutcomes = new LinkedHashMap<>();
        Map<UUID, AreaChange> changes = new LinkedHashMap<>();
        accuracies.forEach((categoryId, list) -> {
            if (list.isEmpty()) {
                return;
            }
            PerformanceSnapshot snapshot = before.get(categoryId);
            Set<UUID> active = activeExerciseIds(categoryId);
            Optional<GameLevel> lowest = games.values().stream()
                    .filter(g -> g.categoryId().equals(categoryId) && active.contains(g.exerciseId()))
                    .min(Comparator.comparingInt(GameLevel::level).thenComparingInt(GameLevel::levelProgress));
            int level = lowest.map(GameLevel::level)
                    .orElse(snapshot != null ? snapshot.level() : engine.initialLevel());
            int progress = lowest.map(GameLevel::levelProgress)
                    .orElse(snapshot != null ? snapshot.levelProgress() : adaptation.levelProgress().start());
            areaOutcomes.put(categoryId, new CategoryOutcome(list, level, progress));
            int levelBefore = snapshot != null ? snapshot.level() : level;
            changes.put(categoryId, new AreaChange(levelBefore, level,
                    snapshot != null ? snapshot.levelProgress() : null, progress));
            if (awardBadges) {
                for (int l = levelBefore; l < level; l++) {
                    if (challengeRules.atStageEnd(l)) {
                        badgeStore.award(userId, categoryId, engine.stage(l), now);
                    }
                }
            }
        });
        recordSession(userId, areaOutcomes);
        return changes;
    }

    /** Nivel y progreso de un área antes y después de una sesión. {@code progressBefore}: null si no tenía perfil. */
    public record AreaChange(int levelBefore, int levelAfter, Integer progressBefore, int progressAfter) {
    }

    private Set<UUID> activeExerciseIds(UUID categoryId) {
        Set<UUID> ids = new HashSet<>();
        catalogService.activeExercises(catalogService.categoryCode(categoryId))
                .forEach(e -> ids.add(e.id()));
        return ids;
    }

    /** Score, nivel y progreso actuales por categoría. */
    @Transactional(readOnly = true)
    public Map<UUID, PerformanceSnapshot> current(UUID userId) {
        Map<UUID, PerformanceSnapshot> snapshots = new LinkedHashMap<>();
        repository.findByIdUserId(userId).forEach(p -> snapshots.put(p.getCategoryId(), PerformanceSnapshot.from(p)));
        return snapshots;
    }

    /**
     * Vista para {@code GET /profile/performance}, en el orden de las categorías activas. El score se redondea
     * a un decimal: es una referencia de desempeño dentro de MentIA, no una medición.
     */
    @Transactional(readOnly = true)
    public PerformanceProfileResponse profile(UUID userId) {
        Map<UUID, PerformanceSnapshot> current = current(userId);
        Map<UUID, Double> pace = paceService.multipliers(userId);
        IntFunction<StageResponse> stages = stageService.resolver();
        Map<UUID, List<Integer>> badges = badgeStore.byCategory(userId);
        boolean supervised = authService.isSupervised(userId);
        // El desafío de etapa es por juego (E2-22): el área lo tiene listo si alguno de sus juegos lo tiene.
        Set<UUID> challengeReady = new HashSet<>();
        gameLevels.byExercise(userId).values().stream()
                .filter(g -> challengeRules.ready(g.level(), g.levelProgress()))
                .forEach(g -> challengeReady.add(g.categoryId()));
        List<PerformanceProfileResponse.Entry> entries = new ArrayList<>();
        for (CategoryRef category : catalogService.activeCategoryRefs()) {
            PerformanceSnapshot snapshot = current.get(category.id());
            if (snapshot != null) {
                StageResponse stage = stages.apply(snapshot.level());
                entries.add(new PerformanceProfileResponse.Entry(category.code(),
                        Math.round(snapshot.score() * 10) / 10.0, snapshot.level(), stage.number(), stage.name(),
                        stage.visualKey(), snapshot.levelProgress(), paceService.multiplier(pace, category.id()),
                        snapshot.updatedAt(),
                        !supervised && challengeReady.contains(category.id()),
                        badges.getOrDefault(category.id(), List.of())));
            }
        }
        return new PerformanceProfileResponse(entries);
    }

    /** Si el usuario ya tiene un punto de partida (evaluación completada o salteada por un admin). */
    @Transactional(readOnly = true)
    public boolean hasInitialLevels(UUID userId) {
        return repository.existsByIdUserId(userId);
    }

    private void setStartingPoint(UUID userId, UUID categoryId, double score, int level, int samples, Instant now) {
        int start = adaptation.levelProgress().start();
        repository.findById(new PerformanceProfile.Key(userId, categoryId)).ifPresentOrElse(
                existing -> existing.reset(score, level, start, samples, now),
                () -> repository.save(new PerformanceProfile(userId, categoryId, score, level, start, samples, now)));
    }
}
