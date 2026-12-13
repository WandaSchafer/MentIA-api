package com.mentia.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * {@code mentia.modifiers.stage-challenge.*} (E2-11): desafío de etapa al llegar al último nivel de una etapa.
 *
 * @param enabled       si está apagado, los niveles suben como antes, sin desafío
 * @param passAccuracy  precisión promedio de los ítems del desafío para pasarlo
 * @param retryProgress progreso con el que queda el área si no lo pasa (al llegar a 100 se vuelve a ofrecer)
 */
@Validated
@ConfigurationProperties(prefix = "mentia.modifiers.stage-challenge")
public record StageChallengeProperties(
        boolean enabled,
        @DecimalMin("0.0") @DecimalMax("1.0") double passAccuracy,
        @Min(0) @Max(AdaptationProperties.MAX - 1) int retryProgress) {
}
