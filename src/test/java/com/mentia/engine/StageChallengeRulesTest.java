package com.mentia.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.mentia.engine.DifficultyEngine.Adjustment;
import com.mentia.engine.DifficultyEngine.Decision;

class StageChallengeRulesTest {

    private static final EngineProperties ENGINE = new EngineProperties(3, 1, 999, 0.3, 10);
    private static final AdaptationProperties ADAPTATION = new AdaptationProperties(0.85, 0.60, 1.25,
            new AdaptationProperties.LevelProgress(50, 25, 10, 25));

    private final StageChallengeRules rules = new StageChallengeRules(new StageChallengeProperties(true, 0.8, 75),
            ENGINE, ADAPTATION);

    @Test
    void elUltimoNivelDeCadaEtapaEsLaPuerta() {
        assertThat(rules.atStageEnd(10)).isTrue();
        assertThat(rules.atStageEnd(20)).isTrue();
        assertThat(rules.atStageEnd(9)).isFalse();
        assertThat(rules.atStageEnd(11)).isFalse();
        assertThat(rules.ready(10, 100)).isTrue();
        assertThat(rules.ready(10, 99)).isFalse();
        assertThat(rules.ready(19, 100)).isFalse();
    }

    @Test
    void desdeElUltimoNivelNoSeSubePorPuntos() {
        Decision gated = rules.gate(10, new Decision(11, 50, 25, Adjustment.UP));
        assertThat(gated).isEqualTo(new Decision(10, AdaptationProperties.MAX, 25, Adjustment.KEEP));
        Decision normal = new Decision(10, 50, 25, Adjustment.UP);
        assertThat(rules.gate(9, normal)).isEqualTo(normal);
        Decision down = new Decision(9, 50, -25, Adjustment.DOWN);
        assertThat(rules.gate(10, down)).isEqualTo(down);
    }

    @Test
    void pasarloSubeAlPrimerNivelDeLaEtapaSiguiente() {
        StageChallengeRules.Result passed = rules.resolve(20, 0.8, 50);
        assertThat(passed.passed()).isTrue();
        assertThat(passed.stage()).isEqualTo(2);
        assertThat(passed.decision()).isEqualTo(new Decision(21, 50, 50, Adjustment.UP));

        StageChallengeRules.Result failed = rules.resolve(20, 0.79, 0);
        assertThat(failed.passed()).isFalse();
        assertThat(failed.decision()).isEqualTo(new Decision(20, 75, 0, Adjustment.KEEP));
    }

    @Test
    void apagadoNoHayPuerta() {
        StageChallengeRules off = new StageChallengeRules(new StageChallengeProperties(false, 0.8, 75), ENGINE,
                ADAPTATION);
        Decision up = new Decision(11, 50, 25, Adjustment.UP);
        assertThat(off.gate(10, up)).isEqualTo(up);
        assertThat(off.ready(10, 100)).isFalse();
    }
}
