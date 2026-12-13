package com.mentia.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;

/**
 * {@code mentia.pace.*} (E2-05): ritmo de juego. {@code default-multiplier} se usa si la persona todavía no tiene
 * ritmo propio en un área; {@code min} y {@code max} acotan cualquier ritmo que se aplique.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.pace")
public record PaceProperties(
        @DecimalMin(value = "0.0", inclusive = false) double defaultMultiplier,
        @DecimalMin(value = "0.0", inclusive = false) double min,
        @DecimalMin(value = "0.0", inclusive = false) double max) {

    @AssertTrue(message = "Se necesita min <= default-multiplier <= max")
    public boolean isConsistent() {
        return min <= defaultMultiplier && defaultMultiplier <= max;
    }

    public double clamp(double multiplier) {
        return Math.max(min, Math.min(max, multiplier));
    }
}
