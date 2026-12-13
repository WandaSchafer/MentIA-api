package com.mentia.progress;

import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;

/**
 * Racha con meta diaria, comodines y reparación (E2-08). Función pura: recorre los días desde la primera actividad.
 * <ul>
 * <li>Un día cuenta si se completaron al menos las sesiones de la meta que regía ese día.</li>
 * <li>Cada {@code freeze-every-days} días cumplidos se gana un comodín (hasta {@code max-freezes}). Un día sin cumplir
 * dentro de una racha usa un comodín si hay: la racha sigue, pero ese día no suma.</li>
 * <li>Sin comodín, la racha se puede reparar al día siguiente completando {@code repair-multiplier} veces la meta.
 * Si ese día es hoy y todavía no se llegó, la racha figura cortada y {@link Result#repair()} dice cuánto falta.</li>
 * <li>Hoy suma si ya se cumplió; si no, todavía no corta nada.</li>
 * </ul>
 */
final class StreakCalculator {

    private final ProgressProperties.Streak rules;

    StreakCalculator(ProgressProperties.Streak rules) {
        this.rules = rules;
    }

    /**
     * @param completed sesiones completadas por día (los días sin sesiones pueden faltar)
     * @param goalFor   sesiones que pedía la meta cada día
     */
    Result evaluate(Map<LocalDate, Integer> completed, Function<LocalDate, Integer> goalFor, LocalDate today) {
        LocalDate first = completed.keySet().stream().filter(d -> !d.isAfter(today)).min(LocalDate::compareTo)
                .orElse(today);
        int streak = 0;
        int freezes = 0;
        int metInStreak = 0;
        Repair repair = null;
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            boolean met = count(completed, day) >= goalFor.apply(day);
            if (met) {
                streak++;
                metInStreak++;
                if (metInStreak % rules.freezeEveryDays() == 0) {
                    freezes = Math.min(rules.maxFreezes(), freezes + 1);
                }
                continue;
            }
            if (day.equals(today) || streak == 0) {
                continue;
            }
            if (freezes > 0) {
                freezes--;
                continue;
            }
            LocalDate next = day.plusDays(1);
            int repairTarget = rules.repairMultiplier() * goalFor.apply(next);
            if (count(completed, next) >= repairTarget) {
                continue; // Reparada: el día perdido no suma, pero la racha sigue.
            }
            if (next.equals(today)) {
                repair = new Repair(streak, repairTarget);
            }
            streak = 0;
            metInStreak = 0;
        }
        return new Result(streak, freezes, repair);
    }

    private static int count(Map<LocalDate, Integer> completed, LocalDate day) {
        return completed.getOrDefault(day, 0);
    }

    /**
     * @param repair null si no hay una racha cortada ayer que se pueda recuperar hoy
     */
    record Result(int streakDays, int freezes, Repair repair) {
    }

    /** Racha cortada ayer que se recupera si hoy se completan {@code sessionsNeeded} sesiones. */
    record Repair(int streakDays, int sessionsNeeded) {
    }
}
