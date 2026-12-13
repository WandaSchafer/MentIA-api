package com.mentia.gamification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

/**
 * {@code mentia.leagues.*} (E2-10): si una persona aparece en el ranking mundial y en las ligas mientras no elija
 * otra cosa, cuántas posiciones muestra el ranking mundial, cuántas personas entran en un grupo de liga y qué parte
 * del grupo sube y baja al cerrar la semana.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.leagues")
public record LeagueProperties(boolean defaultVisible, @Min(1) int globalTop, @Min(2) int groupSize,
        @DecimalMin("0.0") @DecimalMax("0.5") double promoteShare,
        @DecimalMin("0.0") @DecimalMax("0.5") double demoteShare) {
}
