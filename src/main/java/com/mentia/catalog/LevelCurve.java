package com.mentia.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

import com.mentia.catalog.dto.LevelDefinition;

/**
 * Curva de un ejercicio (E2-04): calcula sus parámetros para cualquier nivel, sin tope. Viene de
 * {@code exercise_level_curves.curve}; el formato está documentado en la migración V20. Función pura.
 */
public final class LevelCurve {

    private final Map<String, Value> params;
    private final Value estimatedSeconds;
    private final Value targetResponseMs;

    private LevelCurve(Map<String, Value> params, Value estimatedSeconds, Value targetResponseMs) {
        this.params = params;
        this.estimatedSeconds = estimatedSeconds;
        this.targetResponseMs = targetResponseMs;
    }

    @SuppressWarnings("unchecked")
    public static LevelCurve from(Map<String, Object> json) {
        Map<String, Object> rawParams = (Map<String, Object>) require(json, "params");
        Map<String, Value> params = new LinkedHashMap<>();
        rawParams.forEach((name, spec) -> params.put(name, Value.from(name, (Map<String, Object>) spec)));
        Value estimated = Value.from("estimatedSeconds", (Map<String, Object>) require(json, "estimatedSeconds"));
        Object target = json.get("targetResponseMs");
        return new LevelCurve(params, estimated,
                target == null ? null : Value.from("targetResponseMs", (Map<String, Object>) target));
    }

    public LevelDefinition at(int level) {
        if (level < 1) {
            throw new IllegalArgumentException("El nivel arranca en 1: " + level);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        params.forEach((name, value) -> values.put(name, value.at(level)));
        return new LevelDefinition(level, Map.copyOf(values), estimatedSeconds.at(level).intValue(),
                targetResponseMs == null ? null : targetResponseMs.at(level).intValue());
    }

    private static Object require(Map<String, Object> json, String key) {
        Object value = json.get(key);
        if (value == null) {
            throw new IllegalArgumentException("A la curva le falta \"" + key + "\"");
        }
        return value;
    }

    /** {@code acotar(base + step × piso((nivel − 1) / every), min, max)}, redondeado a {@code decimals}. */
    record Value(BigDecimal base, BigDecimal step, int every, BigDecimal min, BigDecimal max, int decimals) {

        static Value from(String name, Map<String, Object> spec) {
            if (spec == null || spec.get("base") == null) {
                throw new IllegalArgumentException("Al valor \"" + name + "\" de la curva le falta \"base\"");
            }
            int every = spec.get("every") == null ? 1 : ((Number) spec.get("every")).intValue();
            if (every < 1) {
                throw new IllegalArgumentException("\"every\" tiene que ser al menos 1 en \"" + name + "\"");
            }
            return new Value(decimal(spec.get("base")), spec.get("step") == null ? BigDecimal.ZERO
                    : decimal(spec.get("step")), every, decimal(spec.get("min")), decimal(spec.get("max")),
                    spec.get("decimals") == null ? 0 : ((Number) spec.get("decimals")).intValue());
        }

        Number at(int level) {
            BigDecimal value = base.add(step.multiply(BigDecimal.valueOf((level - 1) / every)));
            if (min != null && value.compareTo(min) < 0) {
                value = min;
            }
            if (max != null && value.compareTo(max) > 0) {
                value = max;
            }
            BigDecimal rounded = value.setScale(decimals, RoundingMode.HALF_UP);
            return decimals == 0 ? (Number) rounded.intValueExact() : (Number) rounded.doubleValue();
        }

        private static BigDecimal decimal(Object number) {
            return number == null ? null : new BigDecimal(number.toString());
        }
    }
}
