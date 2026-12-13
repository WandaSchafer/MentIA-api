package com.mentia.performance;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mentia.engine.PaceCalibrator;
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
    private final PaceCalibrator calibrator;
    private final Clock clock;

    public PaceService(PaceProfileRepository repository, PaceProperties properties, PaceCalibrator calibrator,
            Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.calibrator = calibrator;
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

    /**
     * Ritmo inicial por área desde la evaluación (que se juega al ritmo de referencia). Un área sin intentos
     * suficientes queda con el ritmo que tenía.
     *
     * @param timeRatios cocientes tiempo de respuesta / tiempo objetivo por área
     */
    @Transactional
    public Map<UUID, Change> calibrate(UUID userId, Map<UUID, List<Double>> timeRatios) {
        Map<UUID, Double> current = multipliers(userId);
        Map<UUID, Change> changes = new LinkedHashMap<>();
        timeRatios.forEach((categoryId, ratios) -> {
            double before = multiplier(current, categoryId);
            double after = calibrator.initial(ratios).map(value -> set(userId, categoryId, value)).orElse(before);
            changes.put(categoryId, new Change(before, after));
        });
        return changes;
    }

    /**
     * Ajusta el ritmo de cada área después de una sesión de entrenamiento (ver {@link PaceCalibrator#adjust}).
     * Solo se guarda si cambió.
     */
    @Transactional
    public Map<UUID, Change> adjust(UUID userId, Map<UUID, SessionSample> samples) {
        Map<UUID, Double> current = multipliers(userId);
        Map<UUID, Change> changes = new LinkedHashMap<>();
        samples.forEach((categoryId, sample) -> {
            double before = multiplier(current, categoryId);
            double proposed = round(calibrator.adjust(before, sample.timeRatios(), sample.accuracy()));
            double after = proposed == before ? before : set(userId, categoryId, proposed);
            changes.put(categoryId, new Change(before, after));
        });
        return changes;
    }

    /** Fija el ritmo de un área, acotado al rango permitido y redondeado a dos decimales (como se guarda). */
    @Transactional
    public double set(UUID userId, UUID categoryId, double multiplier) {
        double value = round(properties.clamp(multiplier));
        repository.findById(new PaceProfile.Key(userId, categoryId)).ifPresentOrElse(
                p -> p.change(value, clock.instant()),
                () -> repository.save(new PaceProfile(userId, categoryId, value, clock.instant())));
        return value;
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    /** Ritmo de un área antes y después de calibrar o ajustar. */
    public record Change(double before, double after) {
    }

    /** Lo que dejó una sesión en un área para ajustar el ritmo: los cocientes de tiempo y la precisión media. */
    public record SessionSample(List<Double> timeRatios, double accuracy) {
    }
}
