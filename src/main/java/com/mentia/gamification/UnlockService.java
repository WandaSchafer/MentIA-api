package com.mentia.gamification;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.catalog.CatalogService;
import com.mentia.catalog.dto.CategoryRef;
import com.mentia.catalog.dto.ExerciseDefinition;
import com.mentia.engine.EngineProperties;
import com.mentia.gamification.domain.UnlockRule;
import com.mentia.gamification.domain.UnlockSource;
import com.mentia.gamification.domain.UserUnlock;
import com.mentia.gamification.dto.UnlocksResponse;
import com.mentia.performance.PerformanceService;
import com.mentia.session.PlayableExercisesQuery;

/**
 * Desbloqueo de juegos por nivel del área (E2-06). Las reglas son filas de {@code unlock_rules}: un juego se
 * desbloquea al llegar a su {@code min_level} y no se pierde aunque la persona baje de nivel. Un juego sin regla está
 * abierto para todos. Los desbloqueos se ponen al día cada vez que se consultan, así no hace falta escuchar eventos.
 */
@Service
public class UnlockService implements PlayableExercisesQuery {

    private final UnlockRuleRepository rules;
    private final UserUnlockRepository unlocks;
    private final PerformanceService performanceService;
    private final CatalogService catalogService;
    private final EngineProperties engine;
    private final Clock clock;

    public UnlockService(UnlockRuleRepository rules, UserUnlockRepository unlocks,
            PerformanceService performanceService, CatalogService catalogService, EngineProperties engine,
            Clock clock) {
        this.rules = rules;
        this.unlocks = unlocks;
        this.performanceService = performanceService;
        this.catalogService = catalogService;
        this.engine = engine;
        this.clock = clock;
    }

    /** Juegos que puede jugar: los desbloqueados más los que no tienen regla. */
    @Override
    @Transactional
    public Set<UUID> playableExercises(UUID userId) {
        Map<UUID, UnlockRule> byExercise = rulesByExercise();
        Map<UUID, Integer> levels = levels(userId);
        Map<UUID, UserUnlock> unlocked = sync(userId, byExercise, levels);
        Set<UUID> playable = new HashSet<>(unlocked.keySet());
        for (CategoryRef category : catalogService.activeMvpCategories()) {
            catalogService.activeExercises(category.code()).stream()
                    .map(ExerciseDefinition::id)
                    .filter(id -> !byExercise.containsKey(id))
                    .forEach(playable::add);
        }
        return playable;
    }

    /** Vista para {@code GET /unlocks}, en el orden de las áreas y de los juegos del catálogo. */
    @Transactional
    public UnlocksResponse overview(UUID userId) {
        Map<UUID, UnlockRule> byExercise = rulesByExercise();
        Map<UUID, Integer> levels = levels(userId);
        Map<UUID, UserUnlock> unlocked = sync(userId, byExercise, levels);
        List<UnlocksResponse.Area> areas = new ArrayList<>();
        for (CategoryRef category : catalogService.activeMvpCategories()) {
            List<UnlocksResponse.Game> games = new ArrayList<>();
            for (ExerciseDefinition exercise : catalogService.activeExercises(category.code())) {
                UnlockRule rule = byExercise.get(exercise.id());
                UserUnlock unlock = unlocked.get(exercise.id());
                games.add(new UnlocksResponse.Game(exercise.code(), exercise.name(), rule == null || unlock != null,
                        rule != null ? rule.getMinLevel() : null, unlock != null ? unlock.getSource() : null,
                        unlock != null ? unlock.getUnlockedAt() : null));
            }
            areas.add(new UnlocksResponse.Area(category.code(),
                    levels.getOrDefault(category.id(), engine.levelMin()), games));
        }
        return new UnlocksResponse(areas);
    }

    /** Desbloquea los juegos cuyo nivel ya alcanzó en su área y devuelve todos sus desbloqueos por juego. */
    private Map<UUID, UserUnlock> sync(UUID userId, Map<UUID, UnlockRule> byExercise, Map<UUID, Integer> levels) {
        Map<UUID, UserUnlock> unlocked = unlocks.findByIdUserId(userId).stream()
                .collect(Collectors.toMap(UserUnlock::getExerciseId, Function.identity()));
        Instant now = clock.instant();
        for (CategoryRef category : catalogService.activeMvpCategories()) {
            int level = levels.getOrDefault(category.id(), engine.levelMin());
            for (ExerciseDefinition exercise : catalogService.activeExercises(category.code())) {
                UnlockRule rule = byExercise.get(exercise.id());
                if (rule == null || rule.getChoiceGroup() != null || unlocked.containsKey(exercise.id())
                        || level < rule.getMinLevel()) {
                    continue;
                }
                UnlockSource source = rule.getMinLevel() <= engine.levelMin() ? UnlockSource.START : UnlockSource.LEVEL;
                unlocked.put(exercise.id(), unlocks.save(new UserUnlock(userId, exercise.id(), source, now)));
            }
        }
        return unlocked;
    }

    private Map<UUID, UnlockRule> rulesByExercise() {
        Map<UUID, UnlockRule> byExercise = new HashMap<>();
        rules.findAll().forEach(rule -> byExercise.put(rule.getExerciseId(), rule));
        return byExercise;
    }

    private Map<UUID, Integer> levels(UUID userId) {
        Map<UUID, Integer> levels = new HashMap<>();
        performanceService.current(userId).forEach((category, snapshot) -> levels.put(category, snapshot.level()));
        return levels;
    }
}
