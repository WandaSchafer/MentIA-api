package com.mentia.attempt;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

/**
 * {@code mentia.attempt.*}.
 *
 * @param accuracyTolerance diferencia permitida entre la precisión que manda el cliente y la que dan sus métricas
 *                          (E2-12), por redondeo
 */
@Validated
@ConfigurationProperties(prefix = "mentia.attempt")
public record AttemptProperties(
        @DecimalMin("0.0") @DecimalMax("0.5") double accuracyTolerance) {
}
