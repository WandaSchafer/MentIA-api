package com.mentia.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.mentia.catalog.dto.ModifierDefinition;

class ModifierPickerTest {

    private static final ModifierDefinition MIRROR = new ModifierDefinition("MIRROR", "Espejo", "", 10,
            Set.of("REVERSE_SEQUENCE", "SPATIAL_GRID"), Map.of());
    private static final ModifierDefinition COUNTDOWN = new ModifierDefinition("COUNTDOWN", "Contrarreloj", "", 15,
            Set.of("SPATIAL_GRID"), Map.of("roundLimitFactor", 0.6, "minRoundLimitMs", 8000));

    @Test
    void soloEligeJuegosDeLaListaQueLleganAlNivel() {
        List<ModifierPicker.Candidate> items = List.of(
                new ModifierPicker.Candidate("STROOP", 30, 60),
                new ModifierPicker.Candidate("REVERSE_SEQUENCE", 9, 60),
                new ModifierPicker.Candidate("SPATIAL_GRID", 12, 60));
        for (int seed = 0; seed < 50; seed++) {
            Optional<ModifierPicker.Pick> pick = ModifierPicker.pick(items, List.of(MIRROR, COUNTDOWN), 1.0,
                    new Random(seed));
            assertThat(pick).isPresent();
            assertThat(pick.get().itemIndex()).isEqualTo(2);
            assertThat(pick.get().modifier().code()).isEqualTo("MIRROR");
        }
    }

    @Test
    void sinProbabilidadOSinOpcionesNoHayModificador() {
        List<ModifierPicker.Candidate> items = List.of(new ModifierPicker.Candidate("SPATIAL_GRID", 20, 60));
        assertThat(ModifierPicker.pick(items, List.of(MIRROR), 0.0, new Random(1))).isEmpty();
        assertThat(ModifierPicker.pick(List.of(new ModifierPicker.Candidate("STROOP", 20, 60)), List.of(MIRROR), 1.0,
                new Random(1))).isEmpty();
    }

    @Test
    void elContrarrelojCalculaElTiempoDeLaRondaConUnMinimo() {
        Map<String, Object> params = ModifierPicker.apply(Map.of("gridSize", 4), COUNTDOWN, 60);
        assertThat(params).containsEntry("modifier", "COUNTDOWN").containsEntry("roundLimitMs", 36000L)
                .containsEntry("gridSize", 4);
        assertThat(ModifierPicker.apply(Map.of(), COUNTDOWN, 10)).containsEntry("roundLimitMs", 8000L);
        assertThat(ModifierPicker.apply(Map.of(), MIRROR, 60)).containsOnlyKeys("modifier");
    }
}
