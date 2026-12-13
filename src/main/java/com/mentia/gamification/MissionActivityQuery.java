package com.mentia.gamification;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Actividad de una persona en un rango de días, para el progreso de las misiones semanales (E2-09). La implementa
 * progreso, que es quien lee sesiones e intentos. Cuenta solo sesiones completadas que no sean de probar un juego.
 */
public interface MissionActivityQuery {

    /** Zona en la que se cuentan los días y las semanas. */
    ZoneId zone();

    /** Sesiones completadas, días distintos con actividad y sesiones de entrenamiento sin errores. */
    Activity activity(UUID userId, LocalDate from, LocalDate to);

    /** Intentos de un área con precisión al menos {@code minAccuracy}. */
    int categoryItems(UUID userId, LocalDate from, LocalDate to, String category, double minAccuracy);

    record Activity(int sessions, int activeDays, int perfectSessions) {
    }
}
