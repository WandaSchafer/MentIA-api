package com.mentia.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mentia.catalog.dto.LevelDefinition;

class PaceScalerTest {

    private static final LevelDefinition LEVEL = new LevelDefinition(4,
            Map.of("trials", 14, "incongruentRatio", 0.45, "responseLimitMs", 2400), 70, 1260);

    @Test
    void conRitmoMasLentoEscalaSoloLosTiempos() {
        LevelDefinition slower = PaceScaler.apply(LEVEL, 1.5);

        assertThat(slower.level()).isEqualTo(4);
        assertThat(slower.params()).containsEntry("trials", 14).containsEntry("incongruentRatio", 0.45)
                .containsEntry("responseLimitMs", 3600);
        assertThat(slower.estimatedSeconds()).isEqualTo(105);
        assertThat(slower.targetResponseMs()).isEqualTo(1890);
    }

    @Test
    void conRitmoMasRapidoAcortaLosTiempos() {
        LevelDefinition faster = PaceScaler.apply(LEVEL, 0.8);

        assertThat(faster.params()).containsEntry("responseLimitMs", 1920);
        assertThat(faster.estimatedSeconds()).isEqualTo(56);
        assertThat(faster.targetResponseMs()).isEqualTo(1008);
    }

    @Test
    void elRitmoDeReferenciaNoCambiaNadaYSinTiempoObjetivoSigueNull() {
        assertThat(PaceScaler.apply(LEVEL, 1.0)).isSameAs(LEVEL);
        LevelDefinition noTarget = new LevelDefinition(1, Map.of("itemDisplayMs", 960), 46, null);
        assertThat(PaceScaler.apply(noTarget, 2.0).targetResponseMs()).isNull();
        assertThat(PaceScaler.apply(noTarget, 2.0).params()).containsEntry("itemDisplayMs", 1920);
    }

    @Test
    void rechazaUnRitmoNoPositivo() {
        assertThatThrownBy(() -> PaceScaler.apply(LEVEL, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
