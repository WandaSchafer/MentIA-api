package com.mentia.progress.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Schema {@code WeeklySummary} del contrato (E2-15): la semana de la persona contra su propia semana anterior.
 * Nunca se compara con otras personas (regla 5).
 */
public record WeeklySummary(LocalDate weekStart, LocalDate weekEnd, Week current, Week previous,
        List<CategoryWeek> categories) {

    /**
     * Totales de una semana. {@code minutes} es el tiempo jugado (suma de los tiempos de respuesta), redondeado.
     * {@code accuracy} es null si no hubo intentos.
     */
    public record Week(int sessions, int minutes, int activeDays, int goalDaysMet, Double accuracy) {
    }

    /** Un área en las dos semanas. */
    public record CategoryWeek(String category, Area current, Area previous) {
    }

    /**
     * Un área en una semana. {@code level} es el nivel del último intento de la semana; {@code accuracy} y
     * {@code level} son null si no jugó esa área.
     */
    public record Area(int sessions, Double accuracy, Integer level) {

        public static final Area EMPTY = new Area(0, null, null);
    }
}
