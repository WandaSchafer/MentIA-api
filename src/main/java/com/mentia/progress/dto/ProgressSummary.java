package com.mentia.progress.dto;

import java.time.Instant;

import com.mentia.gamification.dto.GamificationState;

/**
 * Schema {@code ProgressSummary} del contrato. {@code currentStreakDays}, {@code streakFreezes} y
 * {@code streakRepair} son null si las rachas no están habilitadas; {@code streakRepair} también si no hay una racha
 * para recuperar hoy.
 */
public record ProgressSummary(
        int sessionsCompleted,
        int sessionsAbandoned,
        int activeDaysLast30,
        Instant lastSessionAt,
        Integer currentStreakDays,
        DailyGoal dailyGoal,
        GamificationState gamification,
        Integer streakFreezes,
        StreakRepair streakRepair) {

    /** Meta de hoy: la elegida, cuántas sesiones pide y cuántas lleva. */
    public record DailyGoal(DailyGoalLevel goal, int target, int completedToday, boolean met) {
    }

    /** Racha cortada ayer que se recupera si hoy se llega a {@code sessionsNeeded} sesiones completadas. */
    public record StreakRepair(int streakDays, int sessionsNeeded, int completedToday) {
    }
}
