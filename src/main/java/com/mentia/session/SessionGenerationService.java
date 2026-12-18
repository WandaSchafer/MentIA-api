package com.mentia.session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.auth.AuthService;
import com.mentia.catalog.ModifierCatalog;
import com.mentia.engine.ModifierPicker;
import com.mentia.engine.ModifierProperties;
import com.mentia.catalog.Audience;
import com.mentia.catalog.CatalogService;
import com.mentia.catalog.VariantSelector;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.catalog.dto.LevelDefinition;
import com.mentia.common.error.ApiException;
import com.mentia.common.error.ErrorCode;
import com.mentia.common.error.FieldValidationException;
import com.mentia.engine.EngineProperties;
import com.mentia.engine.PaceScaler;
import com.mentia.engine.RotationProperties;
import com.mentia.engine.SessionPlanner;
import com.mentia.engine.SessionPlanner.CategoryOption;
import com.mentia.engine.SessionPlanner.Choice;
import com.mentia.engine.SessionPlanner.ExerciseOption;
import com.mentia.engine.StageChallengeRules;
import com.mentia.performance.PaceService;
import com.mentia.performance.PerformanceService;
import com.mentia.performance.dto.GameLevel;
import com.mentia.performance.dto.PerformanceSnapshot;
import com.mentia.profile.ProfileService;
import com.mentia.profile.dto.ColorPreferences;
import com.mentia.session.domain.PlannedItem;
import com.mentia.session.domain.SessionStatus;
import com.mentia.session.domain.SessionType;
import com.mentia.session.dto.SessionResponse;

/**
 * Generación de sesiones de entrenamiento (BACK-09): llena el tiempo pedido con ejercicios de las categorías
 * del MVP (o de una sola, si se pide), priorizando las de menor desempeño, al nivel real de cada juego (E2-22) y con rotación de
 * ejercicios y variantes. Solo usa juegos desbloqueados (E2-06), aplica el ritmo de cada área (E2-05) y respeta las preferencias de colores
 * (E2-13).
 */
@Service
public class SessionGenerationService {

    private final SessionService sessionService;
    private final SessionRepository repository;
    private final SessionHistoryService historyService;
    private final PerformanceService performanceService;
    private final ProfileService profileService;
    private final CatalogService catalogService;
    private final VariantSelector variantSelector;
    private final SessionPlanner planner;
    private final EngineProperties engine;
    private final RotationProperties rotation;
    private final RandomGenerator random;
    private final PaceService paceService;
    private final ObjectProvider<PlayableExercisesQuery> playableQuery;
    private final ModifierCatalog modifierCatalog;
    private final ModifierProperties modifierProperties;
    private final AuthService authService;
    private final StageChallengeRules challengeRules;
    private final AgentSessionPlanner agentPlanner;

    public SessionGenerationService(SessionService sessionService, SessionRepository repository,
            SessionHistoryService historyService, PerformanceService performanceService, ProfileService profileService,
            CatalogService catalogService, VariantSelector variantSelector, SessionPlanner planner,
            EngineProperties engine, RotationProperties rotation, RandomGenerator random, PaceService paceService,
            ObjectProvider<PlayableExercisesQuery> playableQuery, ModifierCatalog modifierCatalog,
            ModifierProperties modifierProperties, AuthService authService, StageChallengeRules challengeRules,
            AgentSessionPlanner agentPlanner) {
        this.agentPlanner = agentPlanner;
        this.challengeRules = challengeRules;
        this.modifierCatalog = modifierCatalog;
        this.modifierProperties = modifierProperties;
        this.authService = authService;
        this.playableQuery = playableQuery;
        this.paceService = paceService;
        this.sessionService = sessionService;
        this.repository = repository;
        this.historyService = historyService;
        this.performanceService = performanceService;
        this.profileService = profileService;
        this.catalogService = catalogService;
        this.variantSelector = variantSelector;
        this.planner = planner;
        this.engine = engine;
        this.rotation = rotation;
        this.random = random;
    }

    /**
     * Requiere un punto de partida (evaluación completada, o salteada por un admin). Si hay una sesión de
     * entrenamiento abierta y no vencida, la devuelve para retomarla, salvo que se pida una categoría y la
     * abierta tenga ejercicios de otras: en ese caso se abandona y se genera una nueva.
     *
     * @param category código de una categoría activa del MVP, o null para todas
     */
    @Transactional
    public Generated create(UUID userId, Integer durationMinutes, String category) {
        return generate(userId, durationMinutes, category, null);
    }

    /**
     * Sesión de entrenamiento con un solo juego, elegido desde la biblioteca (E2-21): hasta {@code max-per-exercise}
     * rondas, en su nivel y con el ritmo de su área. Suma XP, nivel y racha como cualquier sesión.
     *
     * @throws ApiException 404 {@code GAME_NOT_FOUND} si el juego no existe o no está activo; 409 {@code GAME_LOCKED}
     *                      si está bloqueado o es de color y la persona los ocultó
     */
    @Transactional
    public Generated createForGame(UUID userId, Integer durationMinutes, String exerciseCode) {
        ExerciseDefinition exercise = catalogService.activeMvpCategories().stream()
                .flatMap(c -> catalogService.activeExercises(c.code()).stream())
                .filter(e -> e.code().equals(exerciseCode))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.GAME_NOT_FOUND,
                        "No encontramos ese juego."));
        PlayableExercisesQuery playableSource = playableQuery.getIfAvailable();
        boolean locked = playableSource != null && !playableSource.playableExercises(userId).contains(exercise.id());
        if (locked || (exercise.colorDependent() && profileService.colorPreferences(userId).hideColorGames())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.GAME_LOCKED,
                    "Ese juego todavía está bloqueado. Podés probarlo una vez desde la biblioteca.");
        }
        return generate(userId, durationMinutes, exercise.categoryCode(), exercise.code());
    }

    private Generated generate(UUID userId, Integer durationMinutes, String category, String exerciseCode) {
        if (category != null && catalogService.activeMvpCategories().stream()
                .noneMatch(c -> c.code().equals(category))) {
            throw new FieldValidationException("category", "Categoría desconocida: " + category);
        }
        if (!performanceService.hasInitialLevels(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ASSESSMENT_REQUIRED,
                    "Antes de entrenar necesitás completar la evaluación inicial.");
        }
        Optional<SessionResponse> open = sessionService.resumable(userId, SessionType.TRAINING);
        if (open.isPresent()) {
            boolean fits = exerciseCode != null
                    ? open.get().items().stream().allMatch(i -> i.exerciseCode().equals(exerciseCode))
                    : category == null || open.get().items().stream().allMatch(i -> i.category().equals(category));
            if (fits) {
                return new Generated(open.get(), false);
            }
            sessionService.abandonOpen(userId, SessionType.TRAINING);
        }

        int minutes = durationMinutes != null ? durationMinutes : profileService.sessionMinutes(userId);
        Map<UUID, PerformanceSnapshot> performance = performanceService.current(userId);
        Map<UUID, Double> pace = paceService.multipliers(userId);
        ColorPreferences colors = profileService.colorPreferences(userId);
        PlayableExercisesQuery playableSource = playableQuery.getIfAvailable();
        Set<UUID> playable = playableSource != null ? playableSource.playableExercises(userId) : null;
        Map<UUID, GameLevel> known = performanceService.gameLevels(userId);
        Map<UUID, Integer> gameLevel = new HashMap<>();
        Map<UUID, LevelDefinition> levelByExercise = new HashMap<>();
        Map<UUID, String> codeByCategory = new HashMap<>();
        List<CategoryOption> options = new ArrayList<>();
        boolean supervised = authService.isSupervised(userId);
        // Desafío de etapa (E2-11): como mucho un juego por sesión, nunca para el supervisado.
        UUID challengeGame = null;
        // Para la propuesta del agente (E2-07): todas las áreas y los juegos que se pueden jugar hoy.
        Map<String, UUID> categoryIdByCode = new LinkedHashMap<>();
        Map<String, ExerciseDefinition> allowedGames = new LinkedHashMap<>();

        for (CategoryRef ref : catalogService.activeMvpCategories()) {
            categoryIdByCode.put(ref.code(), ref.id());
            if (category != null && !category.equals(ref.code())) {
                continue;
            }
            PerformanceSnapshot snapshot = performance.get(ref.id());
            int areaLevel = snapshot != null ? snapshot.level() : engine.initialLevel();
            codeByCategory.put(ref.id(), ref.code());
            List<ExerciseOption> exercises = new ArrayList<>();
            for (ExerciseDefinition exercise : catalogService.activeExercises(ref.code())) {
                // Un solo juego si se eligió desde la biblioteca (E2-21).
                if (exerciseCode != null && !exercise.code().equals(exerciseCode)) {
                    continue;
                }
                // Solo juegos desbloqueados (E2-06).
                if (playable != null && !playable.contains(exercise.id())) {
                    continue;
                }
                // Sin juegos de colores si la persona lo eligió (E2-13).
                if (colors.hideColorGames() && exercise.colorDependent()) {
                    continue;
                }
                // Nivel real del juego (E2-22); un juego que todavía no se jugó arranca en el nivel del área.
                GameLevel game = known.get(exercise.id());
                int level = game != null ? game.level() : areaLevel;
                if (challengeGame == null && !supervised && game != null
                        && challengeRules.ready(game.level(), game.levelProgress())) {
                    // El juego se juega un nivel más arriba: el primero de la etapa siguiente.
                    challengeGame = exercise.id();
                    level = level + 1;
                }
                gameLevel.put(exercise.id(), level);
                // El ritmo escala los tiempos del nivel sin cambiar su dificultad (E2-05).
                LevelDefinition definition = PaceScaler.apply(catalogService.level(exercise.id(), level, Audience.of(supervised)),
                        paceService.multiplier(pace, ref.id()));
                levelByExercise.put(exercise.id(), definition);
                allowedGames.put(exercise.code(), exercise);
                exercises.add(new ExerciseOption(exercise.id(), definition.estimatedSeconds()));
            }
            if (!exercises.isEmpty()) {
                options.add(new CategoryOption(ref.id(), snapshot != null ? snapshot.score() : 0.0, exercises));
            }
        }
        if (options.isEmpty()) {
            throw new IllegalStateException("No hay ejercicios activos en las categorías del MVP");
        }

        // Primero la propuesta del agente, si hay y pasa la revisión. Con desafío de etapa arma el motor.
        // Con un juego elegido desde la biblioteca, también: la propuesta queda para la próxima.
        AgentSessionPlanner.Decision agentDecision = challengeGame != null || exerciseCode != null
                ? AgentSessionPlanner.Decision.none()
                : agentPlanner.plan(new AgentSessionPlanner.Inputs(userId, supervised, minutes * 60, performance, pace,
                        categoryIdByCode, allowedGames, gameLevel, colors.paletteCode()));
        List<PlannedItem> items = new ArrayList<>();
        Map<String, Integer> itemsByCategory = new LinkedHashMap<>();
        if (agentDecision.used()) {
            for (PlannedItem item : agentDecision.items()) {
                items.add(item);
                codeByCategory.putIfAbsent(item.categoryId(), catalogService.categoryCode(item.categoryId()));
                itemsByCategory.merge(codeByCategory.get(item.categoryId()), 1, Integer::sum);
            }
        }
        List<Choice> choices = agentDecision.used() ? List.of()
                : planner.plan(minutes * 60, options, historyService.recentUsage(userId, rotation.lookbackSessions())
                        .exercisesSessionsAgo());
        for (Choice choice : choices) {
            int level = gameLevel.get(choice.exerciseId());
            LevelDefinition definition = levelByExercise.get(choice.exerciseId());
            UUID variantId = variantSelector.pick(userId, choice.exerciseId(), level, colors.paletteCode(),
                    Audience.of(supervised)).id();
            items.add(new PlannedItem(choice.exerciseId(), variantId, choice.categoryId(), level, random.nextLong(),
                    definition.params(), definition.estimatedSeconds(), definition.targetResponseMs()));
            itemsByCategory.merge(codeByCategory.get(choice.categoryId()), 1, Integer::sum);
        }

        Integer challengeStage = null;
        UUID challengeCategory = null;
        if (challengeGame != null) {
            challengeStage = engine.stage(gameLevel.get(challengeGame) - 1);
            for (int i = 0; i < items.size(); i++) {
                PlannedItem item = items.get(i);
                if (item.exerciseId().equals(challengeGame)) {
                    challengeCategory = item.categoryId();
                    Map<String, Object> params = new LinkedHashMap<>(item.params());
                    params.put(StageChallengeRules.CHALLENGE_PARAM, Map.of("stage", challengeStage));
                    items.set(i, new PlannedItem(item.exerciseId(), item.variantId(), item.categoryId(),
                            item.difficultyLevel(), item.seed(), params, item.estimatedSeconds(),
                            item.targetResponseMs()));
                }
            }
            if (challengeCategory == null) {
                challengeStage = null;
            }
        }

        // Como máximo un desafío por sesión: si hay desafío de etapa, no hay otro modificador.
        Optional<ModifierPicker.Pick> modifier = challengeStage != null || supervised ? Optional.empty()
                : pickModifier(items);
        modifier.ifPresent(pick -> {
            PlannedItem item = items.get(pick.itemIndex());
            items.set(pick.itemIndex(), new PlannedItem(item.exerciseId(), item.variantId(), item.categoryId(),
                    item.difficultyLevel(), item.seed(),
                    ModifierPicker.apply(item.params(), pick.modifier(), item.estimatedSeconds()),
                    item.estimatedSeconds(), item.targetResponseMs()));
        });

        List<Map<String, Object>> rationale = RationaleBuilder.build(itemsByCategory, scoresByCode(performance,
                codeByCategory), namesByCode(), lastAdaptations(userId));
        if (challengeStage != null) {
            RationaleBuilder.addStageChallenge(rationale, codeByCategory.get(challengeCategory),
                    catalogService.exercise(challengeGame).name());
        }
        if (agentDecision.used()) {
            RationaleBuilder.addAgent(rationale, agentDecision.reason());
        } else if (agentDecision.proposalId() != null) {
            RationaleBuilder.addEngine(rationale);
        }
        modifier.ifPresent(pick -> RationaleBuilder.addModifier(rationale,
                codeByCategory.get(items.get(pick.itemIndex()).categoryId()), pick.modifier().name(),
                catalogService.exercise(items.get(pick.itemIndex()).exerciseId()).name()));
        SessionResponse created = sessionService.create(userId, SessionType.TRAINING, minutes, items, rationale);
        agentPlanner.record(agentDecision, created.id());
        return new Generated(created, true);
    }

    /** Como máximo un modificador por sesión, nunca para el supervisado (E2-11; el llamador lo excluye). */
    private Optional<ModifierPicker.Pick> pickModifier(List<PlannedItem> items) {
        if (!modifierProperties.enabled()) {
            return Optional.empty();
        }
        List<ModifierPicker.Candidate> candidates = items.stream()
                .map(i -> new ModifierPicker.Candidate(catalogService.exercise(i.exerciseId()).code(),
                        i.difficultyLevel(), i.estimatedSeconds()))
                .toList();
        return ModifierPicker.pick(candidates, modifierCatalog.active(), modifierProperties.sessionChance(), random);
    }

    private static Map<String, Double> scoresByCode(Map<UUID, PerformanceSnapshot> performance,
            Map<UUID, String> codeByCategory) {
        Map<String, Double> scores = new HashMap<>();
        codeByCategory.forEach((id, code) -> scores.put(code,
                performance.containsKey(id) ? performance.get(id).score() : 0.0));
        return scores;
    }

    private Map<String, String> namesByCode() {
        Map<String, String> names = new HashMap<>();
        catalogService.activeCategories().forEach(c -> names.put(c.code(), c.name()));
        return names;
    }

    /** Dirección del último ajuste de nivel por categoría, tomada del resultado de la última sesión completada. */
    @SuppressWarnings("unchecked")
    private Map<String, String> lastAdaptations(UUID userId) {
        Map<String, String> directions = new LinkedHashMap<>();
        repository.findFirstByUserIdAndTypeAndStatusOrderByFinishedAtDesc(userId, SessionType.TRAINING,
                        SessionStatus.COMPLETED)
                .map(s -> s.getResult() == null ? null : s.getResult().get("adaptations"))
                .filter(List.class::isInstance)
                .ifPresent(list -> ((List<Object>) list).stream()
                        .filter(Map.class::isInstance)
                        .map(a -> (Map<String, Object>) a)
                        .forEach(a -> directions.put(String.valueOf(a.get("category")),
                                String.valueOf(a.get("direction")))));
        return directions;
    }

    /** {@code created = false} cuando se devuelve una sesión abierta para retomarla. */
    public record Generated(SessionResponse session, boolean created) {
    }
}
