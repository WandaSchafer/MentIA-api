package com.mentia.gamification.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Schema {@code GlobalRanking} del contrato (E2-10): XP y constancia de la semana, nunca nivel ni score (regla 5).
 * {@code me} es la posición de quien pregunta, o null si no participa o todavía no sumó XP esta semana.
 */
public record GlobalRanking(LocalDate weekStart, LocalDate weekEnd, boolean participating, Entry me,
        List<Entry> entries) {

    public record Entry(int position, String username, int xp, int activeDays, boolean me) {
    }
}
