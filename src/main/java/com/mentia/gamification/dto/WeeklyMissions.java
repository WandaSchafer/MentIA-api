package com.mentia.gamification.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Schema {@code WeeklyMissions} del contrato (E2-09): las misiones de la semana y cuánto avanzó en cada una. */
public record WeeklyMissions(LocalDate weekStart, LocalDate weekEnd, List<Mission> missions) {

    /** {@code progress} no pasa de {@code target}. {@code completedAt} es null mientras no la cumpla. */
    public record Mission(String code, String title, String description, int progress, int target,
            boolean completed, Instant completedAt) {
    }
}
