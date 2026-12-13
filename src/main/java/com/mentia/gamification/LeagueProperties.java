package com.mentia.gamification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;

/**
 * {@code mentia.leagues.*} (E2-10): si una persona aparece en el ranking mundial y en las ligas mientras no elija
 * otra cosa, y cuántas posiciones muestra el ranking mundial.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.leagues")
public record LeagueProperties(boolean defaultVisible, @Min(1) int globalTop) {
}
