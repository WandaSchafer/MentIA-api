package com.mentia.gamification;

import java.util.Map;
import java.util.function.BiFunction;

/**
 * Condiciones de las misiones semanales (E2-09). Tipos soportados:
 * <ul>
 *   <li>{@code sessions_completed}: sesiones completadas en la semana.</li>
 *   <li>{@code active_days}: días distintos con al menos una sesión.</li>
 *   <li>{@code perfect_sessions}: sesiones de entrenamiento sin errores.</li>
 *   <li>{@code category_items}: juegos de {@code category} con precisión al menos {@code minAccuracy}.</li>
 * </ul>
 * Un tipo desconocido nunca avanza. Funciones puras.
 */
final class MissionRules {

    private MissionRules() {
    }

    static String type(Map<String, Object> condition) {
        return String.valueOf(condition.get("type"));
    }

    static int target(Map<String, Object> condition) {
        return condition.get("min") instanceof Number min ? min.intValue() : Integer.MAX_VALUE;
    }

    /**
     * @param categoryItems intentos de un área con una precisión mínima, para {@code category_items}
     */
    static int progress(Map<String, Object> condition, MissionActivityQuery.Activity activity,
            BiFunction<String, Double, Integer> categoryItems) {
        return switch (type(condition)) {
            case "sessions_completed" -> activity.sessions();
            case "active_days" -> activity.activeDays();
            case "perfect_sessions" -> activity.perfectSessions();
            case "category_items" -> condition.get("category") instanceof String category
                    ? categoryItems.apply(category, condition.get("minAccuracy") instanceof Number n
                            ? n.doubleValue() : 1.0)
                    : 0;
            default -> 0;
        };
    }

    static boolean isKnown(Map<String, Object> condition) {
        return switch (type(condition)) {
            case "sessions_completed", "active_days", "perfect_sessions", "category_items" -> true;
            default -> false;
        };
    }
}
