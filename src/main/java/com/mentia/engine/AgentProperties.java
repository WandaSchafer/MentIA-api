package com.mentia.engine;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.engine.agent.*} (E2-07): límites con los que el motor revisa las propuestas del agente. Hay un perfil
 * para el usuario común y otro, más cuidadoso, para el supervisado (decidido con Wanda el 13/12/2026).
 *
 * @param enabled     si está apagado, el motor nunca usa propuestas y arma todas las sesiones como en el MVP
 * @param trialPeriod modo prueba: desde la primera propuesta de una persona, durante este tiempo se guardan las
 *                    propuestas pero las sesiones las sigue armando el motor
 * @param maxAge      una propuesta más vieja que esto ya no se usa
 * @param maxReasonChars largo máximo del motivo del agente
 * @param aiMaxTokens    tokens de salida máximos de la llamada que pide la propuesta (parte 2)
 */
@Validated
@ConfigurationProperties(prefix = "mentia.engine.agent")
public record AgentProperties(
        boolean enabled,
        @NotNull Duration trialPeriod,
        @NotNull Duration maxAge,
        @Min(20) int maxReasonChars,
        @Min(100) int aiMaxTokens,
        @Valid @NotNull Profiles profiles) {

    public Profile profile(boolean supervised) {
        return supervised ? profiles.supervised() : profiles.common();
    }

    public record Profiles(@Valid @NotNull Profile common, @Valid @NotNull Profile supervised) {
    }

    /**
     * @param maxLevelStep        niveles que puede subir o bajar un área en una sesión
     * @param levelUpAfter        sesiones seguidas con precisión {@code >= accuracy-up} en el área para poder subir
     *                            (0: sin condición)
     * @param levelDownAfter      sesiones seguidas con precisión {@code < accuracy-down} en el área para poder bajar
     *                            (0: sin condición)
     * @param maxPaceStep         cambio máximo del ritmo de un área en una sesión
     * @param minPace             ritmo más rápido (multiplicador más bajo) que puede proponer el agente
     * @param maxNewGames         juegos que la persona nunca jugó que puede traer una sesión
     */
    public record Profile(
            @Min(0) @Max(3) int maxLevelStep,
            @Min(0) int levelUpAfter,
            @Min(0) int levelDownAfter,
            @DecimalMin("0.0") double maxPaceStep,
            @DecimalMin(value = "0.0", inclusive = false) double minPace,
            @Min(0) int maxNewGames) {
    }
}
