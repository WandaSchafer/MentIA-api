package com.mentia.performance.dto;

import java.time.Instant;
import java.util.List;

/**
 * Schema {@code PerformanceProfile} del contrato: desempeño dentro de MentIA, no una medición de capacidades.
 */
public record PerformanceProfileResponse(List<Entry> categories) {

    /**
     * {@code progress}: puntos dentro del nivel, de 0 (piso) a 100 (techo). {@code stage}: etapa del nivel
     * (cada {@code mentia.engine.stage-size} niveles), con su nombre y su clave visual (E2-04). {@code pace}: ritmo de juego del área, que multiplica los
     * tiempos (1.0 es el de referencia). {@code challengeReady}: la próxima sesión del área trae el desafío de etapa
     * (E2-11). {@code stageBadges}: etapas que la persona cerró en el área pasando su desafío.
     */
    public record Entry(String category, double score, int level, int stage, String stageName, String stageKey,
            int progress, double pace, Instant updatedAt, boolean challengeReady, List<Integer> stageBadges) {
    }
}
