package com.mentia.progress.dto;

import jakarta.validation.constraints.NotNull;

public record DailyGoalRequest(@NotNull(message = "Elegí una meta") DailyGoalLevel goal) {
}
