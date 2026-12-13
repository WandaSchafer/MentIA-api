package com.mentia.attempt;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mentia.catalog.domain.ExerciseType;
import com.mentia.common.error.FieldValidationException;

class PartialScoreValidatorTest {

    private final PartialScoreValidator validator = new PartialScoreValidator(0.01);

    private static Map<String, Object> errors(int length, int substitutions, int omissions, int insertions,
            int transpositions) {
        return Map.of("length", length, "substitutions", substitutions, "omissions", omissions,
                "insertions", insertions, "transpositions", transpositions);
    }

    @Test
    void unElementoCambiadoEstaCasiBien() {
        // 123456 → 123856: una sustitución en 6.
        assertThatCode(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.83, errors(6, 1, 0, 0, 0)))
                .doesNotThrowAnyException();
    }

    @Test
    void unElementoSaltadoTambienEstaCerca() {
        // 123456 → 123567 (mismo largo): una omisión y una inserción al final.
        assertThatCode(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.67, errors(6, 0, 1, 1, 0)))
                .doesNotThrowAnyException();
    }

    @Test
    void unParDeVecinosInvertidoCuentaUnSoloError() {
        assertThatCode(() -> validator.validate(ExerciseType.AUDITORY_SEQUENCE, 0.83, errors(6, 0, 0, 0, 1)))
                .doesNotThrowAnyException();
    }

    @Test
    void laPrecisionNuncaBajaDeCero() {
        assertThatCode(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.0, errors(3, 3, 1, 1, 0)))
                .doesNotThrowAnyException();
    }

    @Test
    void rechazaUnaPrecisionQueNoCierraConLosErrores() {
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.5, errors(6, 1, 0, 0, 0)))
                .isInstanceOf(FieldValidationException.class)
                .hasMessageContaining("0.83");
    }

    @Test
    void aceptaElFormatoDelFrontAnterior() {
        assertThatCode(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.5,
                Map.of("length", 6, "correctPositions", 3))).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.5, null))
                .doesNotThrowAnyException();
    }

    @Test
    void rechazaMetricasIncompletasODesconocidas() {
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.83,
                Map.of("length", 6, "substitutions", 1))).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 0.83,
                Map.of("substitutions", 1, "omissions", 0, "insertions", 0, "transpositions", 0)))
                .isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 1.0, Map.of("otra", 1)))
                .isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 1.0, Map.of("length", -1)))
                .isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> validator.validate(ExerciseType.REVERSE_SEQUENCE, 1.0, Map.of("length", 1.5)))
                .isInstanceOf(FieldValidationException.class);
    }

    @Test
    void losDemasJuegosNoSeValidanTodavia() {
        assertThatCode(() -> validator.validate(ExerciseType.STROOP, 0.9, Map.of("cualquier", "cosa")))
                .doesNotThrowAnyException();
    }
}
