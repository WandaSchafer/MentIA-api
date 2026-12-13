package com.mentia.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class PaceCalibratorTest {

    private static final PaceProperties PACE = new PaceProperties(1.0, 0.5, 3.0,
            new PaceProperties.Calibration(2, 1.0, 0.10, 0.5, 0.2, 0.8));

    private final PaceCalibrator calibrator = new PaceCalibrator(PACE);

    @Test
    void laEvaluacionTomaLaMedianaDeLosTiempos() {
        // Mediana 1.6: un intento muy lento suelto no la mueve.
        assertThat(calibrator.initial(List.of(1.5, 1.6, 4.0))).contains(1.6);
    }

    @Test
    void laEvaluacionNoArrancaConTiemposMasCortosQueLosDeReferencia() {
        assertThat(calibrator.initial(List.of(0.6, 0.7))).contains(1.0);
    }

    @Test
    void laEvaluacionQuedaDentroDelRango() {
        assertThat(calibrator.initial(List.of(5.0, 6.0))).contains(3.0);
    }

    @Test
    void sinIntentosSuficientesNoSeCalibra() {
        assertThat(calibrator.initial(List.of(1.8))).isEmpty();
        assertThat(calibrator.initial(Arrays.asList(1.8, null))).isEmpty();
    }

    @Test
    void siTardaMasQueElObjetivoElRitmoSubeDeAPoco() {
        // Observado 1.0 × 1.3 = 1.3; se acerca la mitad: 1.15.
        assertThat(calibrator.adjust(1.0, List.of(1.3, 1.3), 0.9)).isCloseTo(1.15, within(1e-9));
    }

    @Test
    void elCambioPorSesionTieneTope() {
        // Observado 2.0: la mitad sería +0.5, el tope es 0.2.
        assertThat(calibrator.adjust(1.0, List.of(2.0, 2.0), 0.9)).isCloseTo(1.2, within(1e-9));
    }

    @Test
    void siVaMasRapidoYAciertaSeAcortanLosTiempos() {
        // Ritmo 1.5, tarda 0.7 del objetivo ya escalado: observado 1.05; se acerca la mitad, con tope 0.2 → 1.3.
        assertThat(calibrator.adjust(1.5, List.of(0.7, 0.7), 0.9)).isCloseTo(1.3, within(1e-9));
    }

    @Test
    void siVaRapidoPeroFallaNoSeAcortanLosTiempos() {
        assertThat(calibrator.adjust(1.5, List.of(0.6, 0.6), 0.5)).isEqualTo(1.5);
    }

    @Test
    void dentroDeLaToleranciaNoCambia() {
        assertThat(calibrator.adjust(1.2, List.of(1.05, 0.95), 0.9)).isEqualTo(1.2);
    }

    @Test
    void sinIntentosConTiempoObjetivoNoCambia() {
        assertThat(calibrator.adjust(1.2, Arrays.asList(null, null, 2.0), 0.9)).isEqualTo(1.2);
    }

    @Test
    void elAjusteNuncaSaleDelRango() {
        assertThat(calibrator.adjust(2.9, List.of(3.0, 3.0), 0.9)).isEqualTo(3.0);
        assertThat(calibrator.adjust(0.55, List.of(0.2, 0.2), 1.0)).isEqualTo(0.5);
    }
}
