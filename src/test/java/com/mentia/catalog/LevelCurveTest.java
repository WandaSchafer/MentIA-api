package com.mentia.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mentia.catalog.dto.LevelDefinition;

class LevelCurveTest {

    private static final LevelCurve CURVE = LevelCurve.from(Map.of(
            "params", Map.of(
                    "length", Map.of("base", 3, "step", 1, "max", 14),
                    "grid", Map.of("base", 3, "step", 1, "every", 3, "max", 7),
                    "displayMs", Map.of("base", 960, "step", -40, "min", 400),
                    "ratio", Map.of("base", 0.3, "step", 0.05, "max", 0.75, "decimals", 2)),
            "estimatedSeconds", Map.of("base", 46, "step", 6, "max", 180),
            "targetResponseMs", Map.of("base", 1440, "step", -60, "min", 600)));

    @Test
    void enElNivel1DevuelveLaBase() {
        LevelDefinition level = CURVE.at(1);

        assertThat(level.level()).isEqualTo(1);
        assertThat(level.params()).containsEntry("length", 3).containsEntry("grid", 3)
                .containsEntry("displayMs", 960).containsEntry("ratio", 0.3);
        assertThat(level.estimatedSeconds()).isEqualTo(46);
        assertThat(level.targetResponseMs()).isEqualTo(1440);
    }

    @Test
    void avanzaPorPasosYCadaTantosNiveles() {
        assertThat(CURVE.at(3).params()).containsEntry("length", 5).containsEntry("grid", 3).containsEntry("ratio", 0.4);
        assertThat(CURVE.at(4).params()).containsEntry("grid", 4);
        assertThat(CURVE.at(10).params()).containsEntry("length", 12).containsEntry("grid", 6);
    }

    @Test
    void enNivelesAltosRespetaLosLimites() {
        LevelDefinition level = CURVE.at(60);

        assertThat(level.params()).containsEntry("length", 14).containsEntry("grid", 7)
                .containsEntry("displayMs", 400).containsEntry("ratio", 0.75);
        assertThat(level.estimatedSeconds()).isEqualTo(180);
        assertThat(level.targetResponseMs()).isEqualTo(600);
    }

    @Test
    void losDecimalesNoAcumulanErrores() {
        assertThat(CURVE.at(2).params().get("ratio")).isEqualTo(0.35);
    }

    @Test
    void sinTiempoObjetivoQuedaNull() {
        LevelCurve curve = LevelCurve.from(Map.of(
                "params", Map.of("n", Map.of("base", 1)),
                "estimatedSeconds", Map.of("base", 60)));

        assertThat(curve.at(5).targetResponseMs()).isNull();
        assertThat(curve.at(5).params()).containsEntry("n", 1);
    }

    @Test
    void rechazaCurvasMalArmadasYNivelesInvalidos() {
        assertThatThrownBy(() -> LevelCurve.from(Map.of("estimatedSeconds", Map.of("base", 1))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LevelCurve.from(Map.of("params", Map.of("x", Map.of("step", 1)),
                "estimatedSeconds", Map.of("base", 1)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CURVE.at(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
