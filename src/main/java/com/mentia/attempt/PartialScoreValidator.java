package com.mentia.attempt;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mentia.catalog.domain.ExerciseType;
import com.mentia.common.error.FieldValidationException;

/**
 * Valida las métricas de puntaje parcial (E2-12, docs/contenido.md). En los juegos de secuencias la precisión es
 * {@code max(0, 1 − distancia / largo)}, con la distancia de Damerau-Levenshtein restringida (OSA: sustituciones,
 * omisiones, inserciones y transposiciones de dos elementos vecinos, cada una vale 1). La calcula el front, que es
 * el que conoce la secuencia; el back controla que la precisión cierre con las métricas. Función pura.
 */
public class PartialScoreValidator {

    static final List<String> ERROR_KEYS = List.of("substitutions", "omissions", "insertions", "transpositions");
    /** Claves del front anterior a E2-12: se siguen aceptando mientras se despliega. */
    static final List<String> LEGACY_KEYS = List.of("length", "correctPositions");
    private static final Set<ExerciseType> SEQUENCES = Set.of(ExerciseType.REVERSE_SEQUENCE,
            ExerciseType.AUDITORY_SEQUENCE);

    private final double tolerance;

    public PartialScoreValidator(double tolerance) {
        this.tolerance = tolerance;
    }

    public void validate(ExerciseType type, double accuracy, Map<String, Object> metrics) {
        if (!SEQUENCES.contains(type) || metrics == null || metrics.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> entry : metrics.entrySet()) {
            if (!ERROR_KEYS.contains(entry.getKey()) && !LEGACY_KEYS.contains(entry.getKey())) {
                throw invalid("Métrica desconocida para una secuencia: " + entry.getKey());
            }
            if (!(entry.getValue() instanceof Integer || entry.getValue() instanceof Long)
                    || ((Number) entry.getValue()).longValue() < 0) {
                throw invalid("La métrica " + entry.getKey() + " tiene que ser un entero mayor o igual a 0");
            }
        }
        if (ERROR_KEYS.stream().noneMatch(metrics::containsKey)) {
            return; // Front anterior a E2-12: precisión por posición, sin errores detallados.
        }
        if (!metrics.keySet().containsAll(ERROR_KEYS) || !metrics.containsKey("length")) {
            throw invalid("Con errores detallados hacen falta length, substitutions, omissions, insertions y "
                    + "transpositions");
        }
        long length = number(metrics, "length");
        if (length < 1) {
            throw invalid("length tiene que ser al menos 1");
        }
        long distance = ERROR_KEYS.stream().mapToLong(key -> number(metrics, key)).sum();
        double expected = Math.max(0.0, 1.0 - (double) distance / length);
        if (Math.abs(expected - accuracy) > tolerance) {
            throw new FieldValidationException("accuracy",
                    "La precisión no coincide con los errores informados (esperada " + Math.round(expected * 100)
                            / 100.0 + ")");
        }
    }

    private static long number(Map<String, Object> metrics, String key) {
        return ((Number) metrics.get(key)).longValue();
    }

    private static FieldValidationException invalid(String message) {
        return new FieldValidationException("metrics", message);
    }
}
