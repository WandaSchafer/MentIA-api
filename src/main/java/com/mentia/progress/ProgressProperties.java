package com.mentia.progress;

import java.time.ZoneId;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import com.mentia.progress.dto.DailyGoalLevel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.progress.*}. Con {@code streaksEnabled = false} el resumen no devuelve racha ni comodines.
 *
 * @param dailyGoals       sesiones completadas por día que pide cada meta (E2-08)
 * @param defaultDailyGoal meta de quien todavía no eligió una
 */
@Validated
@ConfigurationProperties(prefix = "mentia.progress")
public record ProgressProperties(
        @NotNull ZoneId timeZone,
        boolean streaksEnabled,
        @NotNull Map<DailyGoalLevel, Integer> dailyGoals,
        @NotNull DailyGoalLevel defaultDailyGoal,
        @NotNull @Valid Streak streak) {

    @AssertTrue(message = "daily-goals necesita un valor de al menos 1 sesión para SOFT, NORMAL e INTENSE")
    public boolean isDailyGoalsComplete() {
        return dailyGoals != null && dailyGoals.keySet().containsAll(java.util.EnumSet.allOf(DailyGoalLevel.class))
                && dailyGoals.values().stream().allMatch(v -> v != null && v >= 1);
    }

    public int sessionsFor(DailyGoalLevel goal) {
        return dailyGoals.get(goal);
    }

    /**
     * @param freezeEveryDays  días con la meta cumplida que hacen ganar un comodín
     * @param maxFreezes       comodines que se pueden guardar
     * @param repairMultiplier al día siguiente de cortar la racha, entrenar esta cantidad de veces la meta la recupera
     */
    public record Streak(
            @Min(1) int freezeEveryDays,
            @Min(0) int maxFreezes,
            @Min(1) int repairMultiplier) {
    }
}
