package com.mentia.engine;

import java.util.List;
import java.util.Optional;

/**
 * Calcula el ritmo de juego a partir de los tiempos de respuesta (E2-05). Trabaja con el cociente
 * {@code tiempo de respuesta / tiempo objetivo} de cada intento: 1 es justo el objetivo, más de 1 es más lento.
 * Se usa la mediana para que un intento suelto (una distracción, un toque apurado) no mueva el ritmo.
 * Función pura: todos los valores vienen de {@code mentia.pace.*}.
 */
public class PaceCalibrator {

    private final PaceProperties properties;

    public PaceCalibrator(PaceProperties properties) {
        this.properties = properties;
    }

    /**
     * Ritmo inicial de un área desde la evaluación, que se juega al ritmo de referencia: es la mediana de los
     * cocientes, con piso {@code initial-min} y acotada a {@code [min, max]}. Vacío si no hay intentos suficientes.
     */
    public Optional<Double> initial(List<Double> timeRatios) {
        List<Double> valid = valid(timeRatios);
        if (valid.size() < properties.calibration().minSamples()) {
            return Optional.empty();
        }
        double observed = median(valid);
        if (Math.abs(observed - 1.0) <= properties.calibration().tolerance()) {
            observed = 1.0;
        }
        return Optional.of(properties.clamp(Math.max(properties.calibration().initialMin(), observed)));
    }

    /**
     * Ritmo con el que sigue un área después de una sesión. Los tiempos objetivo de la sesión ya venían escalados
     * por {@code current}, así que el ritmo observado es {@code current × mediana}. El ritmo se acerca a ese valor
     * de a poco ({@code rate}, con tope {@code max-step}) y no cambia si:
     * <ul>
     * <li>no hay intentos suficientes,</li>
     * <li>el tiempo típico está dentro de la tolerancia del objetivo, o</li>
     * <li>habría que acortar los tiempos pero la precisión del área no llega a {@code speed-up-min-accuracy}.</li>
     * </ul>
     */
    public double adjust(double current, List<Double> timeRatios, double accuracy) {
        PaceProperties.Calibration calibration = properties.calibration();
        List<Double> valid = valid(timeRatios);
        if (valid.size() < calibration.minSamples()) {
            return current;
        }
        double ratio = median(valid);
        if (Math.abs(ratio - 1.0) <= calibration.tolerance()) {
            return current;
        }
        if (ratio < 1.0 && accuracy < calibration.speedUpMinAccuracy()) {
            return current;
        }
        double observed = current * ratio;
        double step = calibration.rate() * (observed - current);
        step = Math.max(-calibration.maxStep(), Math.min(calibration.maxStep(), step));
        return properties.clamp(current + step);
    }

    private static List<Double> valid(List<Double> ratios) {
        return ratios.stream().filter(r -> r != null && r > 0 && Double.isFinite(r)).sorted().toList();
    }

    private static double median(List<Double> sorted) {
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }
}
