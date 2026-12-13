package com.mentia.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import com.mentia.catalog.dto.ModifierDefinition;

/**
 * Elige si una sesión lleva un modificador y en qué ítem (E2-11). Como máximo uno por sesión: con probabilidad
 * {@code sessionChance}, uno al azar entre los pares ítem y modificador posibles (el juego está en la lista del
 * modificador y el nivel del ítem llega al mínimo). Función pura salvo por el generador que recibe.
 */
public final class ModifierPicker {

    /** Parámetro que le dice al front qué modificador aplicar. */
    public static final String MODIFIER_PARAM = "modifier";
    /** Tiempo límite de la ronda con contrarreloj. */
    public static final String ROUND_LIMIT_PARAM = "roundLimitMs";

    private ModifierPicker() {
    }

    public record Candidate(String exerciseCode, int level, int estimatedSeconds) {
    }

    public record Pick(int itemIndex, ModifierDefinition modifier) {
    }

    public static Optional<Pick> pick(List<Candidate> items, List<ModifierDefinition> modifiers, double sessionChance,
            RandomGenerator random) {
        if (modifiers.isEmpty() || items.isEmpty() || random.nextDouble() >= sessionChance) {
            return Optional.empty();
        }
        List<Pick> options = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Candidate item = items.get(i);
            for (ModifierDefinition modifier : modifiers) {
                if (modifier.exerciseCodes().contains(item.exerciseCode()) && item.level() >= modifier.minLevel()) {
                    options.add(new Pick(i, modifier));
                }
            }
        }
        return options.isEmpty() ? Optional.empty() : Optional.of(options.get(random.nextInt(options.size())));
    }

    /**
     * Parámetros del ítem con el modificador: suma {@code modifier} y, para el contrarreloj, {@code roundLimitMs} a
     * partir de la duración estimada del ítem (que ya trae el ritmo de la persona).
     */
    public static Map<String, Object> apply(Map<String, Object> params, ModifierDefinition modifier,
            int estimatedSeconds) {
        Map<String, Object> result = new LinkedHashMap<>(params);
        result.put(MODIFIER_PARAM, modifier.code());
        if (modifier.params().get("roundLimitFactor") instanceof Number factor) {
            long limit = Math.round(estimatedSeconds * 1000.0 * factor.doubleValue());
            long min = modifier.params().get("minRoundLimitMs") instanceof Number m ? m.longValue() : 0;
            result.put(ROUND_LIMIT_PARAM, Math.max(limit, min));
        }
        return result;
    }
}
