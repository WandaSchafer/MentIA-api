package com.mentia.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

/**
 * {@code mentia.engine.untimed.*} (E2-19): tiempo de respuesta en los juegos sin tiempo para responder
 * (reconocimiento visual, cuadrícula y secuencias sin contrarreloj). No hay tiempo objetivo del juego: se compara con
 * el tiempo típico de la misma persona en ese juego y nivel, con más margen que en los juegos con tiempo.
 *
 * @param enabled     si está apagado, en estos juegos solo cuenta la precisión, como antes
 * @param tolerance   si tarda más que su tiempo típico × esto, suma los puntos de "bien pero lento"
 * @param lookback    intentos anteriores que se miran para el tiempo típico
 * @param minSamples  intentos que hacen falta para tener un tiempo típico; con menos, no cuenta el tiempo
 */
@Validated
@ConfigurationProperties(prefix = "mentia.engine.untimed")
public record UntimedProperties(
        boolean enabled,
        @DecimalMin("1.0") double tolerance,
        @Min(1) int lookback,
        @Min(1) int minSamples) {
}
