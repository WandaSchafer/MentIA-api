package com.mentia.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mentia.catalog.dto.LevelDefinition;

/**
 * Curva de un ejercicio (E2-04): calcula sus parámetros para cualquier nivel, sin tope. Viene de
 * {@code exercise_level_curves.curve}; el formato está documentado en la migración V20. Función pura.
 * <p>
 * Un valor también puede ir por tramos (E2-23): {@code {"tiers": [{"from": 1, "value": …}, {"from": 6, "value": …}]}}.
 * En cada tramo, {@code value} es una constante (número, texto o booleano, para reglas que se encienden en un nivel)
 * o un valor con {@code base}/{@code step}, que se cuenta desde el primer nivel del tramo.
 */
public final class LevelCurve {

    private final Map<String, Spec> params;
    private final Spec estimatedSeconds;
    private final Spec targetResponseMs;

    private LevelCurve(Map<String, Spec> params, Spec estimatedSeconds, Spec targetResponseMs) {
        this.params = params;
        this.estimatedSeconds = estimatedSeconds;
        this.targetResponseMs = targetResponseMs;
    }

    @SuppressWarnings("unchecked")
    public static LevelCurve from(Map<String, Object> json) {
        Map<String, Object> rawParams = (Map<String, Object>) require(json, "params");
        Map<String, Spec> params = new LinkedHashMap<>();
        rawParams.forEach((name, spec) -> params.put(name, Spec.from(name, (Map<String, Object>) spec)));
        Spec estimated = Spec.from("estimatedSeconds", (Map<String, Object>) require(json, "estimatedSeconds"));
        Object target = json.get("targetResponseMs");
        return new LevelCurve(params, estimated,
                target == null ? null : Spec.from("targetResponseMs", (Map<String, Object>) target));
    }

    public LevelDefinition at(int level) {
        if (level < 1) {
            throw new IllegalArgumentException("El nivel arranca en 1: " + level);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        params.forEach((name, value) -> values.put(name, value.at(level)));
        return new LevelDefinition(level, Map.copyOf(values), number("estimatedSeconds", estimatedSeconds.at(level)),
                targetResponseMs == null ? null : number("targetResponseMs", targetResponseMs.at(level)));
    }

    private static int number(String name, Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        throw new IllegalArgumentException("\"" + name + "\" tiene que ser un número");
    }

    private static Object require(Map<String, Object> json, String key) {
        Object value = json.get(key);
        if (value == null) {
            throw new IllegalArgumentException("A la curva le falta \"" + key + "\"");
        }
        return value;
    }

    /** Un valor de la curva en función del nivel. */
    sealed interface Spec permits Value, Tiers, Constant {

        Object at(int level);

        @SuppressWarnings("unchecked")
        static Spec from(String name, Map<String, Object> spec) {
            if (spec != null && spec.get("tiers") != null) {
                return Tiers.from(name, (List<Object>) spec.get("tiers"));
            }
            return Value.from(name, spec);
        }
    }

    record Constant(Object value) implements Spec {
        @Override
        public Object at(int level) {
            return value;
        }
    }

    /** Tramos de niveles: cada uno con su constante o su propio valor, contado desde el primer nivel del tramo. */
    record Tiers(List<Integer> starts, List<Spec> specs) implements Spec {

        @SuppressWarnings("unchecked")
        static Tiers from(String name, List<Object> raw) {
            if (raw.isEmpty()) {
                throw new IllegalArgumentException("Los tramos de \"" + name + "\" están vacíos");
            }
            List<Map<String, Object>> tiers = new ArrayList<>();
            raw.forEach(t -> tiers.add((Map<String, Object>) t));
            tiers.sort(Comparator.comparingInt(t -> ((Number) t.get("from")).intValue()));
            List<Integer> starts = new ArrayList<>();
            List<Spec> specs = new ArrayList<>();
            for (Map<String, Object> tier : tiers) {
                if (!(tier.get("from") instanceof Number from) || !tier.containsKey("value")) {
                    throw new IllegalArgumentException("Cada tramo de \"" + name + "\" necesita \"from\" y \"value\"");
                }
                Object value = tier.get("value");
                starts.add(from.intValue());
                specs.add(value instanceof Map<?, ?> map ? Value.from(name, (Map<String, Object>) map)
                        : new Constant(value));
            }
            if (starts.getFirst() != 1) {
                throw new IllegalArgumentException("El primer tramo de \"" + name + "\" tiene que empezar en el nivel 1");
            }
            return new Tiers(List.copyOf(starts), List.copyOf(specs));
        }

        @Override
        public Object at(int level) {
            int index = 0;
            for (int i = 0; i < starts.size(); i++) {
                if (level >= starts.get(i)) {
                    index = i;
                }
            }
            return specs.get(index).at(level - starts.get(index) + 1);
        }
    }

    /** {@code acotar(base + step × piso((nivel − 1) / every), min, max)}, redondeado a {@code decimals}. */
    record Value(BigDecimal base, BigDecimal step, int every, BigDecimal min, BigDecimal max, int decimals)
            implements Spec {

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

        @Override
        public Number at(int level) {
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
