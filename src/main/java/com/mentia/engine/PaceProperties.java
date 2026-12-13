package com.mentia.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.pace.*} (E2-05): ritmo de juego. {@code default-multiplier} se usa si la persona todavía no tiene
 * ritmo propio en un área; {@code min} y {@code max} acotan cualquier ritmo que se aplique. {@code calibration}
 * dice cómo se calcula el ritmo en la evaluación inicial y cómo se ajusta después de cada sesión.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.pace")
public record PaceProperties(
        @DecimalMin(value = "0.0", inclusive = false) double defaultMultiplier,
        @DecimalMin(value = "0.0", inclusive = false) double min,
        @DecimalMin(value = "0.0", inclusive = false) double max,
        @NotNull @Valid Calibration calibration) {

    @AssertTrue(message = "Se necesita min <= default-multiplier <= max")
    public boolean isConsistent() {
        return min <= defaultMultiplier && defaultMultiplier <= max;
    }

    public double clamp(double multiplier) {
        return Math.max(min, Math.min(max, multiplier));
    }

    /**
     * @param minSamples          intentos con tiempo objetivo que hacen falta en un área para calibrar o ajustar
     * @param initialMin          piso del ritmo que sale de la evaluación inicial (con pocos intentos no se acortan
     *                            los tiempos de entrada; las sesiones lo pueden bajar después)
     * @param tolerance           si el tiempo típico queda a menos de esta fracción del objetivo, el ritmo no cambia
     * @param rate                cuánto se acerca el ritmo, en cada sesión, al ritmo observado (0 a 1)
     * @param maxStep             cambio máximo del ritmo en una sesión, hacia arriba o hacia abajo
     * @param speedUpMinAccuracy  precisión mínima del área en la sesión para acortar los tiempos
     */
    public record Calibration(
            @Min(1) int minSamples,
            @DecimalMin(value = "0.0", inclusive = false) double initialMin,
            @DecimalMin("0.0") @DecimalMax("1.0") double tolerance,
            @DecimalMin(value = "0.0", inclusive = false) @DecimalMax("1.0") double rate,
            @DecimalMin(value = "0.0", inclusive = false) double maxStep,
            @DecimalMin("0.0") @DecimalMax("1.0") double speedUpMinAccuracy) {
    }
}
