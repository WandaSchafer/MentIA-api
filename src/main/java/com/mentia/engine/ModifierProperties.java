package com.mentia.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

/**
 * {@code mentia.modifiers.*} (E2-11): si se usan modificadores y la probabilidad de que una sesión lleve uno.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.modifiers")
public record ModifierProperties(boolean enabled, @DecimalMin("0.0") @DecimalMax("1.0") double sessionChance) {
}
