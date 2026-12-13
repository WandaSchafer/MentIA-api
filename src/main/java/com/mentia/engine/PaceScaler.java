package com.mentia.engine;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mentia.catalog.dto.LevelDefinition;

/**
 * Aplica el ritmo a los parámetros de un nivel (E2-05). Escala todos los tiempos: los parámetros cuyo nombre termina
 * en {@code Ms}, la duración estimada y el tiempo objetivo. El resto (cantidades, proporciones) no cambia, así el
 * ritmo no toca la dificultad del nivel. Función pura.
 */
public final class PaceScaler {

    private static final String TIME_SUFFIX = "Ms";

    private PaceScaler() {
    }

    public static LevelDefinition apply(LevelDefinition level, double multiplier) {
        if (multiplier <= 0) {
            throw new IllegalArgumentException("El ritmo tiene que ser positivo: " + multiplier);
        }
        if (multiplier == 1.0) {
            return level;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        level.params().forEach((name, value) -> params.put(name,
                name.endsWith(TIME_SUFFIX) && value instanceof Number number ? scale(number, multiplier) : value));
        return new LevelDefinition(level.level(), Map.copyOf(params), scale(level.estimatedSeconds(), multiplier),
                level.targetResponseMs() == null ? null : scale(level.targetResponseMs(), multiplier));
    }

    private static int scale(Number value, double multiplier) {
        return (int) Math.round(value.doubleValue() * multiplier);
    }
}
