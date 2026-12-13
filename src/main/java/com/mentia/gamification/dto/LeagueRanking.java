package com.mentia.gamification.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Schema {@code LeagueRanking} del contrato (E2-10): el grupo de liga de la semana. Ordena por XP de la semana,
 * nunca por nivel ni score. {@code league}, {@code me} y {@code entries} vienen vacíos si no participa.
 * {@code lastWeek} es el resultado de su semana anterior en las ligas, o null si no hubo.
 */
public record LeagueRanking(LocalDate weekStart, LocalDate weekEnd, boolean participating, League league,
        Integer promoteCount, Integer demoteCount, Entry me, List<Entry> entries, LastWeek lastWeek) {

    public record League(int tier, String name, String visualKey) {
    }

    /** {@code zone}: PROMOTE si hoy subiría, DEMOTE si bajaría, STAY si se queda. */
    public record Entry(int position, String username, int xp, int activeDays, boolean me, String zone) {
    }

    /** {@code change}: UP, DOWN o SAME. */
    public record LastWeek(League from, League to, String change) {
    }
}
