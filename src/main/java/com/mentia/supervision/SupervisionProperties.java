package com.mentia.supervision;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.supervision.*}: vigencia del código de invitación y tope de supervisados activos por supervisor.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.supervision")
public record SupervisionProperties(
        @NotNull Duration inviteTtl,
        @Min(1) int maxSupervised) {
}
