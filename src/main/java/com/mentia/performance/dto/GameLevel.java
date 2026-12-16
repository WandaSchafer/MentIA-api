package com.mentia.performance.dto;

import java.util.UUID;

/**
 * Nivel real de un juego (E2-22): sube y baja solo con sus rondas. {@code plays}: rondas jugadas en evaluación y
 * entrenamiento (las pruebas no cuentan).
 */
public record GameLevel(UUID exerciseId, UUID categoryId, int level, int levelProgress, int plays) {
}
