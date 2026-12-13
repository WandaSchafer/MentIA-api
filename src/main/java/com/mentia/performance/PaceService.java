package com.mentia.performance;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.engine.PaceProperties;
import com.mentia.performance.domain.PaceProfile;

/**
 * Ritmo de juego por persona y área (E2-05). Sin ritmo propio en un área se usa {@code mentia.pace.default-multiplier}.
 * Todo ritmo que sale de acá ya está acotado a {@code [mentia.pace.min, mentia.pace.max]}.
 */
@Service
public class PaceService {

    private final PaceProfileRepository repository;
    private final PaceProperties properties;
    private final Clock clock;

    public PaceService(PaceProfileRepository repository, PaceProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Ritmo propio por área. Las áreas que no aparecen usan {@link #defaultMultiplier()}. */
    @Transactional(readOnly = true)
    public Map<UUID, Double> multipliers(UUID userId) {
        Map<UUID, Double> result = new HashMap<>();
        repository.findByIdUserId(userId)
                .forEach(p -> result.put(p.getCategoryId(), properties.clamp(p.getMultiplier())));
        return result;
    }

    public double multiplier(Map<UUID, Double> multipliers, UUID categoryId) {
        return multipliers.getOrDefault(categoryId, defaultMultiplier());
    }

    public double defaultMultiplier() {
        return properties.defaultMultiplier();
    }

    /** Fija el ritmo de un área, acotado al rango permitido. Lo van a usar la evaluación inicial y el motor. */
    @Transactional
    public double set(UUID userId, UUID categoryId, double multiplier) {
        double value = properties.clamp(multiplier);
        repository.findById(new PaceProfile.Key(userId, categoryId)).ifPresentOrElse(
                p -> p.change(value, clock.instant()),
                () -> repository.save(new PaceProfile(userId, categoryId, value, clock.instant())));
        return value;
    }
}
