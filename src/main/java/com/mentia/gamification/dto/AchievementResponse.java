package com.mentia.gamification.dto;

import java.time.Instant;

/**
 * Schema {@code Achievement} del contrato. {@code unlockedAt} es null si todavía no se obtuvo. {@code family} y
 * {@code tier} son null en los logros que no van por escalones (E2-16).
 */
public record AchievementResponse(String code, String name, String description, boolean unlocked, Instant unlockedAt,
        String family, String tier) {
}
