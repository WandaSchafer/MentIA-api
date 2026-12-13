package com.mentia.gamification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;

/** {@code mentia.missions.*}: cuántas misiones se asignan por semana (E2-09). */
@Validated
@ConfigurationProperties(prefix = "mentia.missions")
public record MissionProperties(@Min(1) int perWeek) {
}
