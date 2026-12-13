package com.mentia.gamification;

import java.util.Map;

/**
 * Evalúa la condición de un logro (función pura). Tipos soportados:
 * <ul>
 *   <li>{@code sessions_completed}: al menos {@code min} sesiones completadas.</li>
 *   <li>{@code level_reached}: nivel general de MentIA al menos {@code min}.</li>
 *   <li>{@code categories_practiced}: actividades completadas en al menos {@code min} categorías distintas.</li>
 *   <li>{@code streak_days}: racha vigente de al menos {@code min} días (E2-16).</li>
 *   <li>{@code perfect_sessions}: al menos {@code min} sesiones de entrenamiento sin errores (E2-16).</li>
 *   <li>{@code games_unlocked}: al menos {@code min} juegos desbloqueados (E2-16).</li>
 *   <li>{@code goal_days_met}: al menos {@code min} días con la meta diaria cumplida (E2-16).</li>
 * </ul>
 * Un tipo desconocido nunca se cumple: sumar un tipo nuevo requiere código acá.
 */
final class AchievementRules {

    private AchievementRules() {
    }

    record Stats(int sessionsCompleted, int level, int categoriesPracticed, int streakDays, int perfectSessions,
            int gamesUnlocked, int goalDaysMet) {
    }

    static boolean isMet(Map<String, Object> condition, Stats stats) {
        Object min = condition.get("min");
        if (!(min instanceof Number threshold)) {
            return false;
        }
        int value = switch (String.valueOf(condition.get("type"))) {
            case "sessions_completed" -> stats.sessionsCompleted();
            case "level_reached" -> stats.level();
            case "categories_practiced" -> stats.categoriesPracticed();
            case "streak_days" -> stats.streakDays();
            case "perfect_sessions" -> stats.perfectSessions();
            case "games_unlocked" -> stats.gamesUnlocked();
            case "goal_days_met" -> stats.goalDaysMet();
            default -> Integer.MIN_VALUE;
        };
        return value >= threshold.intValue();
    }

    static boolean isKnown(Map<String, Object> condition) {
        return switch (String.valueOf(condition.get("type"))) {
            case "sessions_completed", "level_reached", "categories_practiced", "streak_days", "perfect_sessions",
                    "games_unlocked", "goal_days_met" -> true;
            default -> false;
        };
    }
}
