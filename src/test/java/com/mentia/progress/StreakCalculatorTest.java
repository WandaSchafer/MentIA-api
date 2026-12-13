package com.mentia.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class StreakCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private final StreakCalculator calculator = new StreakCalculator(new ProgressProperties.Streak(7, 2, 2));

    /** Sesiones completadas: el índice 0 es hoy, el 1 ayer, etc. */
    private static Map<LocalDate, Integer> days(int... sessionsFromToday) {
        Map<LocalDate, Integer> completed = new HashMap<>();
        for (int i = 0; i < sessionsFromToday.length; i++) {
            if (sessionsFromToday[i] > 0) {
                completed.put(TODAY.minusDays(i), sessionsFromToday[i]);
            }
        }
        return completed;
    }

    private StreakCalculator.Result evaluate(int goal, int... sessionsFromToday) {
        return calculator.evaluate(days(sessionsFromToday), d -> goal, TODAY);
    }

    @Test
    void cuentaLosDiasSeguidosConLaMetaCumplida() {
        assertThat(evaluate(1, 1, 1, 1, 0, 1).streakDays()).isEqualTo(3);
    }

    @Test
    void siHoyTodaviaNoCumplioLaRachaSigueDesdeAyer() {
        assertThat(evaluate(1, 0, 1, 1).streakDays()).isEqualTo(2);
    }

    @Test
    void unDiaQueNoLlegaALaMetaCortaLaRacha() {
        // Meta 2: anteayer hizo 1 sola sesión y no tenía comodines ni reparó ayer.
        StreakCalculator.Result result = evaluate(2, 2, 2, 1, 2);
        assertThat(result.streakDays()).isEqualTo(2);
        assertThat(result.repair()).isNull();
    }

    @Test
    void cadaSieteDiasCumplidosSeGanaUnComodinHastaDos() {
        assertThat(evaluate(1, 1, 1, 1, 1, 1, 1, 1).freezes()).isEqualTo(1);
        assertThat(evaluate(1, new int[] { 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1 }).freezes()).isEqualTo(2);
        assertThat(evaluate(1, new int[21]).freezes()).isZero();
        int[] threeWeeks = new int[21];
        java.util.Arrays.fill(threeWeeks, 1);
        assertThat(evaluate(1, threeWeeks).freezes()).isEqualTo(2);
    }

    @Test
    void elComodinSalvaUnDiaSinEntrenarQueNoSuma() {
        // 7 días cumplidos (gana un comodín), un día sin entrenar, y ayer y hoy cumplidos.
        StreakCalculator.Result result = evaluate(1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1);
        assertThat(result.streakDays()).isEqualTo(9);
        assertThat(result.freezes()).isZero();
    }

    @Test
    void ayerSinCumplirSeReparaHoyConElDobleDeLaMeta() {
        // Racha de 3, ayer nada, hoy 2 sesiones con meta 1: se recupera y hoy suma.
        assertThat(evaluate(1, 2, 0, 1, 1, 1).streakDays()).isEqualTo(4);
    }

    @Test
    void siHoyTodaviaNoReparoDiceCuantoFalta() {
        StreakCalculator.Result result = evaluate(1, 1, 0, 1, 1, 1);
        assertThat(result.streakDays()).isEqualTo(1);
        assertThat(result.repair()).isEqualTo(new StreakCalculator.Repair(3, 2));

        StreakCalculator.Result nothingToday = evaluate(1, 0, 0, 1, 1, 1);
        assertThat(nothingToday.streakDays()).isZero();
        assertThat(nothingToday.repair()).isEqualTo(new StreakCalculator.Repair(3, 2));
    }

    @Test
    void despuesDeDosDiasSinEntrenarYaNoSeRepara() {
        StreakCalculator.Result result = evaluate(1, 0, 0, 0, 1, 1, 1);
        assertThat(result.streakDays()).isZero();
        assertThat(result.repair()).isNull();
    }

    @Test
    void cadaDiaSeMideConLaMetaQueRegia() {
        // Hasta anteayer la meta era 1; desde ayer, 2.
        Map<LocalDate, Integer> completed = days(2, 2, 1, 1);
        StreakCalculator.Result result = calculator.evaluate(completed,
                d -> d.isBefore(TODAY.minusDays(1)) ? 1 : 2, TODAY);
        assertThat(result.streakDays()).isEqualTo(4);
    }

    @Test
    void sinActividadNoHayRacha() {
        StreakCalculator.Result result = calculator.evaluate(Map.of(), d -> 1, TODAY);
        assertThat(result.streakDays()).isZero();
        assertThat(result.freezes()).isZero();
        assertThat(result.repair()).isNull();
    }
}
