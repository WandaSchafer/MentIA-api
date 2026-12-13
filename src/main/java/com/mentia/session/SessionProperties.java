package com.mentia.session;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.session.*}: una sesión abierta más vieja que {@code staleAfter} se abandona al pedir una nueva.
 * {@code feedback}: feedback de una línea al terminar la sesión (E2-17).
 */
@Validated
@ConfigurationProperties(prefix = "mentia.session")
public record SessionProperties(@NotNull Duration staleAfter, @NotNull @Valid Feedback feedback) {

    /**
     * @param useAi            si pide el texto a la IA (además hace falta {@code mentia.ai.enabled})
     * @param aiTimeout        cuánto espera a la IA antes de quedarse con el texto de las reglas
     * @param maxChars         largo máximo de la línea
     * @param maxTokens        tope de tokens de la respuesta de la IA
     * @param accuracyDeltaMin cuánto más tiene que acertar que en su sesión anterior para decírselo
     */
    public record Feedback(boolean useAi, @NotNull Duration aiTimeout, @Min(20) int maxChars, @Min(1) int maxTokens,
            @DecimalMin("0.0") double accuracyDeltaMin) {
    }
}
