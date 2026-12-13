package com.mentia.notification;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * {@code mentia.notification.*}. Las claves VAPID y el subject vienen del entorno y solo hacen falta con
 * {@code enabled = true}. La clave privada nunca se loguea ni sale en una respuesta.
 */
@Validated
@ConfigurationProperties(prefix = "mentia.notification")
public record NotificationProperties(
        boolean enabled,
        String vapidPublicKey,
        String vapidPrivateKey,
        String subject,
        @NotBlank String reminderCron,
        @Min(0) int minStreak,
        @Min(1) int maxSubscriptionsPerUser,
        @NotNull Duration ttl,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout,
        @NotEmpty List<String> allowedHostSuffixes,
        @NotNull @Valid Reminder reminder) {

    /**
     * Recordatorio a la hora de cada persona (E2-14). El job corre cada hora y avisa en la primera corrida a partir de
     * la hora en que la persona suele entrenar.
     *
     * @param defaultHour hora (0 a 23, en {@code mentia.progress.time-zone}) para quien no tiene historia suficiente
     * @param lookbackDays días hacia atrás que se miran para calcular la hora habitual
     * @param minSessions  sesiones en ese período que hacen falta para usar la hora habitual
     */
    public record Reminder(
            @Min(0) @Max(23) int defaultHour,
            @Min(1) int lookbackDays,
            @Min(1) int minSessions) {
    }

    @Override
    public String toString() {
        return "NotificationProperties[enabled=" + enabled + "]";
    }
}
