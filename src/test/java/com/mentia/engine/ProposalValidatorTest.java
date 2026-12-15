package com.mentia.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ProposalValidatorTest {

    private static final AgentProperties AGENT = new AgentProperties(true, Duration.ofDays(1), Duration.ofHours(24),
            140, 600, new AgentProperties.Profiles(
                    new AgentProperties.Profile(1, 0, 0, 0.2, 0.5, 99),
                    new AgentProperties.Profile(1, 2, 2, 0.1, 1.0, 1)));
    private static final AdaptationProperties ADAPTATION = new AdaptationProperties(0.85, 0.60, 1.25,
            new AdaptationProperties.LevelProgress(50, 25, 10, 25));
    private static final PaceProperties PACE = new PaceProperties(1.0, 0.5, 3.0,
            new PaceProperties.Calibration(2, 1.0, 0.10, 0.5, 0.2, 0.8));
    private static final EngineProperties ENGINE = new EngineProperties(3, 1, 999, 0.3, 10);

    private final ProposalValidator validator = new ProposalValidator(AGENT, ADAPTATION, PACE, ENGINE);

    private static ProposalValidator.Context context(boolean supervised, List<Double> recent, boolean gate) {
        return new ProposalValidator.Context(
                Map.of("ATENCION", new ProposalValidator.Area(5, 1.0, gate, recent),
                        "MEMORIA_VISUAL", new ProposalValidator.Area(3, 1.2, false, List.of())),
                Map.of("STROOP", new ProposalValidator.Game("ATENCION", true),
                        "ODD_ONE_OUT", new ProposalValidator.Game("ATENCION", false),
                        "SPATIAL_GRID", new ProposalValidator.Game("MEMORIA_VISUAL", false)),
                supervised, 3, 12);
    }

    private static AgentProposal proposal(List<String> games, Map<String, Integer> steps, Map<String, Double> pace,
            String reason) {
        return new AgentProposal(games, steps, pace, reason);
    }

    @Test
    void unaPropuestaDentroDeLosLimitesSeUsa() {
        ProposalValidator.Result result = validator.validate(proposal(List.of("STROOP", "SPATIAL_GRID", "STROOP"),
                Map.of("ATENCION", 1), Map.of("MEMORIA_VISUAL", 1.1), "Subimos un poco atención."),
                context(false, List.of(), false));
        assertThat(result.accepted()).isTrue();
        assertThat(result.levels()).containsEntry("ATENCION", 6).containsEntry("MEMORIA_VISUAL", 3);
        assertThat(result.pace()).containsExactly(Map.entry("MEMORIA_VISUAL", 1.1));
        assertThat(result.reason()).isEqualTo("Subimos un poco atención.");
    }

    @Test
    void juegosNoPermitidosORepetidosDeMasDescartanTodo() {
        assertThat(validator.validate(proposal(List.of("N_BACK"), Map.of(), Map.of(), null),
                context(false, List.of(), false)).accepted()).isFalse();
        assertThat(validator.validate(proposal(List.of("STROOP", "STROOP", "STROOP", "STROOP"), Map.of(), Map.of(),
                null), context(false, List.of(), false)).accepted()).isFalse();
        assertThat(validator.validate(proposal(List.of(), Map.of(), Map.of(), null),
                context(false, List.of(), false)).accepted()).isFalse();
    }

    @Test
    void elSaltoDeNivelEsDeUnoComoMaximoYNoPasaLaPuertaDeEtapa() {
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of("ATENCION", 2), Map.of(), null),
                context(false, List.of(), false)).accepted()).isFalse();
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of("ATENCION", 1), Map.of(), null),
                context(false, List.of(), true)).accepted()).isFalse();
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of("ATENCION", -1), Map.of(), null),
                context(false, List.of(), true)).accepted()).isTrue();
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of("OTRA", 1), Map.of(), null),
                context(false, List.of(), false)).accepted()).isFalse();
    }

    @Test
    void elSupervisadoSubeOBajaSoloConDosSesionesSeguidas() {
        AgentProposal up = proposal(List.of("STROOP"), Map.of("ATENCION", 1), Map.of(), null);
        assertThat(validator.validate(up, context(true, List.of(0.9), false)).accepted()).isFalse();
        assertThat(validator.validate(up, context(true, List.of(0.9, 0.7), false)).accepted()).isFalse();
        assertThat(validator.validate(up, context(true, List.of(0.9, 0.95, 0.5), false)).accepted()).isTrue();

        AgentProposal down = proposal(List.of("STROOP"), Map.of("ATENCION", -1), Map.of(), null);
        assertThat(validator.validate(down, context(true, List.of(0.5, 0.9), false)).accepted()).isFalse();
        assertThat(validator.validate(down, context(true, List.of(0.5, 0.4), false)).accepted()).isTrue();
    }

    @Test
    void elSupervisadoTraeComoMuchoUnJuegoNuevo() {
        assertThat(validator.validate(proposal(List.of("STROOP", "ODD_ONE_OUT"), Map.of(), Map.of(), null),
                context(true, List.of(), false)).accepted()).isTrue();
        assertThat(validator.validate(proposal(List.of("ODD_ONE_OUT", "SPATIAL_GRID"), Map.of(), Map.of(), null),
                context(true, List.of(), false)).accepted()).isFalse();
    }

    @Test
    void unRitmoFueraDeLimitesSeIgnoraYElRestoSeUsa() {
        ProposalValidator.Result common = validator.validate(proposal(List.of("STROOP"), Map.of(),
                Map.of("ATENCION", 1.5), null), context(false, List.of(), false));
        assertThat(common.accepted()).isTrue();
        assertThat(common.pace()).isEmpty();
        assertThat(common.notes()).hasSize(1);

        // El supervisado: cambio de hasta 0,1 y nunca más rápido que 1,0.
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of(), Map.of("ATENCION", 0.9), null),
                context(true, List.of(), false)).pace()).isEmpty();
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of(), Map.of("ATENCION", 1.1), null),
                context(true, List.of(), false)).pace()).containsEntry("ATENCION", 1.1);
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of(), Map.of("ATENCION", 1.2), null),
                context(true, List.of(), false)).pace()).isEmpty();
    }

    @Test
    void unMotivoConTerminosProhibidosOLargoSeReemplaza() {
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of(), Map.of(),
                "Vas mejor que otras personas."), context(false, List.of(), false)).reason()).isNull();
        assertThat(validator.validate(proposal(List.of("STROOP"), Map.of(), Map.of(), "x".repeat(141)),
                context(false, List.of(), false)).reason()).isNull();
    }
}
