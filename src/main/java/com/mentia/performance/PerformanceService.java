package com.mentia.performance;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    public PerformanceService(PerformanceRepository repository, InitialLevelPolicy initialLevelPolicy,
            CatalogService catalogService, EngineProperties engine, AdaptationProperties adaptation, Clock clock,
            PaceService paceService, StageService stageService, StageBadgeStore badgeStore,
            StageChallengeRules challengeRules, AuthService authService) {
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
        List<PerformanceProfileResponse.Entry> entries = new ArrayList<>();
        for (CategoryRef category : catalogService.activeCategoryRefs()) {
            PerformanceSnapshot snapshot = current.get(category.id());
            if (snapshot != null) {
                StageResponse stage = stages.apply(snapshot.level());
                entries.add(new PerformanceProfileResponse.Entry(category.code(),
                        Math.round(snapshot.score() * 10) / 10.0, snapshot.level(), stage.number(), stage.name(),
                        stage.visualKey(), snapshot.levelProgress(), paceService.multiplier(pace, category.id()),
                        snapshot.updatedAt(),
                        !supervised && challengeRules.ready(snapshot.level(), snapshot.levelProgress()),
                        badges.getOrDefault(category.id(), List.of())));
            }
        }
        return new PerformanceProfileResponse(entries);
    }

    /**
     * Insignia de la etapa que la persona cerró en un área al pasar el desafío de etapa (E2-11).
     *
     * @return true si es nueva
     */
    @Transactional
    public boolean awardStageBadge(UUID userId, UUID categoryId, int stage) {
        return badgeStore.award(userId, categoryId, stage, Instant.now(clock));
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
